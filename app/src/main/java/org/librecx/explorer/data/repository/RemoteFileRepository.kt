package org.librecx.explorer.data.repository

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ImpersonationLevel
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.PipeShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.librecx.explorer.data.model.DiscoveredHost
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.service.EmbeddedFtpServer
import org.xml.sax.InputSource
import java.io.BufferedReader
import javax.xml.parsers.DocumentBuilderFactory
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.StringReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.EnumSet
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class ParsedRemoteHost(
    val host: String,
    val shareName: String = "",
    val basePath: String = "/",
    val port: Int? = null,
    val useHttps: Boolean? = null
)

/**
 * Opened remote stream supporting byte-offset ranged reads for direct Media3 video/audio streaming.
 */
class RemoteSeekableStream(
    val inputStream: InputStream,
    val totalLength: Long,
    private val onClose: () -> Unit
) : Closeable {
    override fun close() {
        runCatching { inputStream.close() }
        runCatching { onClose() }
    }
}

/**
 * Full-parity remote file repository supporting every CX File Explorer protocol natively:
 * - SMB2 / SMB3 (Windows, macOS, Samba, NAS) via SMBJ with persistent Connection/Session/DiskShare
 *   pooling + multi-protocol negotiate + automatic IPC$/srvsvc share enumeration!
 * - Direct ranged streaming (SMB, WebDAV Range, SFTP offset, FTP REST) for instant Media3 playback!
 * - SFTP (SSH File Transfer with password or private key + passphrase) via modern JSch
 * - FTP & FTPS (Explicit AUTH TLS & Implicit TLS, selectable charset encoding, self-signed certs)
 * - WebDAV (HTTP/HTTPS with optional self-signed certificate trust) via OkHttp 5
 * - Local Wi-Fi LAN scanner discovering SMB / FTP / WebDAV / SFTP hosts
 */
class RemoteFileRepository {

    private class PooledSmbConnection(
        val signature: String,
        val client: SMBClient,
        val connection: Connection,
        val session: Session,
        val shares: ConcurrentHashMap<String, DiskShare> = ConcurrentHashMap(),
        @Volatile var lastUsedMs: Long = System.currentTimeMillis(),
        val activeStreams: java.util.concurrent.atomic.AtomicInteger = java.util.concurrent.atomic.AtomicInteger(0)
    ) {
        fun isHealthy(): Boolean =
            runCatching { connection.isConnected }.getOrDefault(false)

        fun closeQuietly() {
            shares.values.forEach { runCatching { it.close() } }
            shares.clear()
            runCatching { session.close() }
            runCatching { connection.close() }
            runCatching { client.close() }
        }
    }

    private val smbPool = ConcurrentHashMap<String, PooledSmbConnection>()
    private val smbPoolLock = Any()

    fun invalidateSmbPool(locationId: String? = null) {
        synchronized(smbPoolLock) {
            if (locationId == null) {
                smbPool.values.forEach { it.closeQuietly() }
                smbPool.clear()
            } else {
                smbPool.remove(locationId)?.closeQuietly()
            }
        }
    }

    private fun smbSignature(location: NetworkLocation): String =
        "${location.host}|${location.port}|${location.domain}|${location.username}|${location.password.hashCode()}|${location.anonymous}"

    private fun getOrCreatePooledSmb(location: NetworkLocation): PooledSmbConnection {
        val poolKey = location.id.ifBlank { "${location.host}:${location.port}" }
        val sig = smbSignature(location)
        val now = System.currentTimeMillis()
        synchronized(smbPoolLock) {
            // Evict idle connections (> 90s) that have NO active media streams reading from them
            val staleKeys = smbPool.entries
                .filter { it.value.activeStreams.get() <= 0 && now - it.value.lastUsedMs > 90_000L }
                .map { it.key }
            staleKeys.forEach { k -> smbPool.remove(k)?.closeQuietly() }

            val existing = smbPool[poolKey]
            if (existing != null && existing.signature == sig && existing.isHealthy()) {
                existing.lastUsedMs = now
                return existing
            }
            existing?.closeQuietly()
            smbPool.remove(poolKey)

            val cleanHost = parseHostInput(location.host, NetworkProtocol.SMB).host
            val (client, conn, session) = openFreshSmbSession(cleanHost, location.port, location, preferAnonymous = false)
            val pooled = PooledSmbConnection(sig, client, conn, session, lastUsedMs = now)
            smbPool[poolKey] = pooled
            return pooled
        }
    }

    private fun buildSmbConfig(multiProtocolNegotiate: Boolean): SmbConfig =
        SmbConfig.builder()
            .withSocketFactory(com.hierynomus.protocol.commons.socket.ProxySocketFactory(10_000))
            .withTimeout(20, TimeUnit.SECONDS)
            .withSoTimeout(30, TimeUnit.SECONDS)
            .withMultiProtocolNegotiate(multiProtocolNegotiate)
            .build()

    /**
     * Connects via pure SMB2/SMB3 negotiate first (required by modern Samba & Windows 10/11
     * with SMB1 disabled), falling back to multi-protocol negotiate only if needed.
     * For anonymous/guest logins, tries Guest first (required by Samba `map to guest = bad user`
     * and Windows guest shares), then falls back to null/anonymous session on a fresh TCP connection.
     */
    private fun isUnreachableNetworkError(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is java.net.SocketTimeoutException ||
                cur is java.net.ConnectException ||
                cur is java.net.UnknownHostException ||
                cur is java.net.NoRouteToHostException
            ) return true
            cur = cur.cause
        }
        return false
    }

    private fun openFreshSmbSession(
        cleanHost: String,
        port: Int,
        location: NetworkLocation,
        preferAnonymous: Boolean
    ): Triple<SMBClient, Connection, Session> {
        fun connectWith(multiProto: Boolean, auth: AuthenticationContext): Triple<SMBClient, Connection, Session> {
            val client = SMBClient(buildSmbConfig(multiProto))
            try {
                val conn = client.connect(cleanHost, port)
                val session = conn.authenticate(auth)
                return Triple(client, conn, session)
            } catch (t: Throwable) {
                runCatching { client.close() }
                throw t
            }
        }

        val authCandidates: List<AuthenticationContext> = if (location.anonymous || location.username.isBlank()) {
            if (preferAnonymous) {
                listOf(AuthenticationContext.anonymous(), AuthenticationContext.guest())
            } else {
                listOf(AuthenticationContext.guest(), AuthenticationContext.anonymous())
            }
        } else {
            listOf(
                AuthenticationContext(
                    location.username,
                    location.password.toCharArray(),
                    location.domain.ifBlank { null }
                )
            )
        }

        var lastError: Throwable? = null
        // Try pure SMB2/SMB3 first, then multi-protocol negotiate fallback for legacy servers
        for (multiProto in listOf(false, true)) {
            for (auth in authCandidates) {
                try {
                    return connectWith(multiProto, auth)
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    lastError = t
                    // If TCP connect itself failed (timeout/unreachable/refused), retrying another auth/dialect won't help
                    if (isUnreachableNetworkError(t)) throw t
                }
            }
        }
        throw lastError ?: IOException("No se pudo conectar al servidor SMB $cleanHost")
    }

    private val defaultHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val trustAllHttpClient: OkHttpClient by lazy {
        val trustAll = trustAllManager()
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        }
        defaultHttpClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    private fun httpClientFor(location: NetworkLocation): OkHttpClient =
        if (location.acceptSelfSigned) trustAllHttpClient else defaultHttpClient

    private fun trustAllManager(): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    suspend fun listRemoteDirectory(
        location: NetworkLocation,
        remotePath: String = location.basePath
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            when (location.protocol) {
                NetworkProtocol.SMB -> listSmbDirectory(location, remotePath)
                NetworkProtocol.SFTP -> listSftpDirectory(location, remotePath)
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> listFtpDirectory(location, remotePath)
                NetworkProtocol.WEBDAV -> listWebDavDirectory(location, remotePath)
                NetworkProtocol.SAF_CLOUD -> error("Las ubicaciones SAF se abren mediante el árbol de documentos.")
            }
        }
    }

    suspend fun downloadRemoteFile(
        location: NetworkLocation,
        remotePath: String,
        destinationFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            destinationFile.parentFile?.mkdirs()
            try {
                when (location.protocol) {
                    NetworkProtocol.SMB -> downloadSmbFile(location, remotePath, destinationFile)
                    NetworkProtocol.SFTP -> downloadSftpFile(location, remotePath, destinationFile)
                    NetworkProtocol.FTP, NetworkProtocol.FTPS -> downloadFtpFile(location, remotePath, destinationFile)
                    NetworkProtocol.WEBDAV -> downloadWebDavFile(location, remotePath, destinationFile)
                    NetworkProtocol.SAF_CLOUD -> error("Operación no soportada para SAF")
                }
                destinationFile
            } catch (t: Throwable) {
                runCatching { destinationFile.delete() }
                throw t
            }
        }
    }

    suspend fun uploadRemoteFile(
        location: NetworkLocation,
        remoteDir: String,
        localFile: File
    ): Result<Unit> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            when (location.protocol) {
                NetworkProtocol.SMB -> uploadSmbFile(location, remoteDir, localFile)
                NetworkProtocol.SFTP -> uploadSftpFile(location, remoteDir, localFile)
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> uploadFtpFile(location, remoteDir, localFile)
                NetworkProtocol.WEBDAV -> uploadWebDavFile(location, remoteDir, localFile)
                NetworkProtocol.SAF_CLOUD -> error("Operación no soportada para SAF")
            }
        }
    }

    suspend fun createRemoteFolder(
        location: NetworkLocation,
        parentRemotePath: String,
        folderName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            val cleanName = folderName.trim()
            require(
                cleanName.isNotEmpty() &&
                    cleanName != "." &&
                    cleanName != ".." &&
                    !cleanName.contains('/') &&
                    !cleanName.contains('\\') &&
                    !cleanName.contains('\r') &&
                    !cleanName.contains('\n') &&
                    !cleanName.contains('\u0000')
            ) { "Nombre de carpeta no válido" }
            val full = joinRemotePath(parentRemotePath, cleanName)
            when (location.protocol) {
                NetworkProtocol.SMB -> {
                    val (shareName, smbRel) = resolveSmbShareAndRelPath(location, full)
                    require(shareName.isNotBlank() && smbRel.isNotBlank()) {
                        "Abre primero una carpeta compartida para crear subcarpetas"
                    }
                    withSmbShare(location, shareName) { share -> share.mkdir(smbRel) }
                }
                NetworkProtocol.SFTP -> withSftpChannel(location) { ch -> ch.mkdir(full) }
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtpSession(location) {
                    val reply = sendCommand("MKD $full")
                    check(reply.startsWith("2")) { "Error FTP al crear carpeta: $reply" }
                }
                NetworkProtocol.WEBDAV -> {
                    val req = webDavRequestBuilder(location, full)
                        .method("MKCOL", ByteArray(0).toRequestBody(null))
                        .build()
                    httpClientFor(location).newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "MKCOL falló (${resp.code})" }
                    }
                }
                NetworkProtocol.SAF_CLOUD -> error("Operación no soportada para SAF")
            }
            Unit
        }
    }

    suspend fun renameRemoteItem(
        location: NetworkLocation,
        oldRemotePath: String,
        newName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            val cleanName = newName.trim()
            require(
                cleanName.isNotEmpty() &&
                    cleanName != "." &&
                    cleanName != ".." &&
                    !cleanName.contains('/') &&
                    !cleanName.contains('\\') &&
                    !cleanName.contains('\u0000')
            ) { "Nombre remoto no válido" }

            val cleanOld = oldRemotePath.trimEnd('/')
            val parent = cleanOld.substringBeforeLast('/', "").ifEmpty { "/" }
            val newRemotePath = joinRemotePath(parent, cleanName)
            if (cleanOld == newRemotePath) return@runCatchingCancellable newRemotePath

            when (location.protocol) {
                NetworkProtocol.SMB -> {
                    val (shareName, oldSmbRel) = resolveSmbShareAndRelPath(location, cleanOld)
                    val (_, newSmbRel) = resolveSmbShareAndRelPath(location, newRemotePath)
                    require(shareName.isNotBlank() && oldSmbRel.isNotBlank() && newSmbRel.isNotBlank()) {
                        "No se puede renombrar el recurso compartido raíz"
                    }
                    withSmbShare(location, shareName) { share ->
                        share.open(
                            oldSmbRel,
                            EnumSet.of(AccessMask.DELETE),
                            null,
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OPEN,
                            null
                        ).use { entry ->
                            entry.rename(newSmbRel, false)
                        }
                    }
                }
                NetworkProtocol.SFTP -> withSftpChannel(location) { ch ->
                    ch.rename(cleanOld, newRemotePath)
                }
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> withFtpSession(location) {
                    val rnfr = sendCommand("RNFR $cleanOld")
                    check(rnfr.startsWith("3")) { "Error FTP RNFR: $rnfr" }
                    val rnto = sendCommand("RNTO $newRemotePath")
                    check(rnto.startsWith("2")) { "Error FTP RNTO: $rnto" }
                }
                NetworkProtocol.WEBDAV -> {
                    val destUrl = buildWebDavUrl(location, newRemotePath)
                    val req = webDavRequestBuilder(location, cleanOld)
                        .header("Destination", destUrl)
                        .header("Overwrite", "F")
                        .method("MOVE", ByteArray(0).toRequestBody(null))
                        .build()
                    httpClientFor(location).newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "MOVE WebDAV falló (${resp.code})" }
                    }
                }
                NetworkProtocol.SAF_CLOUD -> error("Operación no soportada para SAF")
            }
            newRemotePath
        }
    }

    /**
     * Downloads a remote file OR an entire remote folder tree recursively into [targetParentDir].
     * Cooperative with coroutine cancellation; reports each item name via [onItemProgress].
     */
    suspend fun downloadRemoteItemRecursive(
        location: NetworkLocation,
        item: FileItem,
        targetParentDir: File,
        onItemProgress: (String) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            if (!targetParentDir.exists()) targetParentDir.mkdirs()
            val parentCanon = targetParentDir.canonicalPath
            val parentPrefix = if (parentCanon == File.separator) File.separator else parentCanon + File.separator

            fun safeChildFile(dir: File, rawName: String, unique: Boolean): File {
                val safeName = IncomingContent.sanitizeFileName(rawName, fallback = "remote_item")
                val candidate = if (unique) FileUtils.uniqueTargetFile(dir, safeName) else File(dir, safeName)
                val candCanon = candidate.canonicalPath
                check(candCanon.startsWith(parentPrefix)) { "Ruta remota insegura detectada: $rawName" }
                return candidate
            }

            if (!item.isDirectory) {
                coroutineContext.ensureActive()
                onItemProgress(item.name)
                val destFile = safeChildFile(targetParentDir, item.name, unique = true)
                downloadRemoteFile(location, item.path, destFile).getOrThrow()
                return@runCatchingCancellable 1
            }

            val rootLocalDir = safeChildFile(targetParentDir, item.name, unique = true).apply { mkdirs() }
            val visitedRemote = HashSet<String>(64).apply { add(item.path.trimEnd('/')) }
            val queue = ArrayDeque<Pair<String, File>>()
            queue.add(item.path to rootLocalDir)
            var count = 0
            while (queue.isNotEmpty()) {
                coroutineContext.ensureActive()
                val (remoteDir, localDir) = queue.removeFirst()
                val children = listRemoteDirectory(location, remoteDir).getOrThrow()
                for (child in children) {
                    coroutineContext.ensureActive()
                    onItemProgress(child.name)
                    if (child.isDirectory) {
                        val normChild = child.path.trimEnd('/')
                        if (visitedRemote.add(normChild)) {
                            val subLocal = safeChildFile(localDir, child.name, unique = false).apply { mkdirs() }
                            queue.add(child.path to subLocal)
                        }
                    } else {
                        val dst = safeChildFile(localDir, child.name, unique = true)
                        downloadRemoteFile(location, child.path, dst).getOrThrow()
                        count++
                    }
                }
            }
            count.coerceAtLeast(1)
        }
    }

    /**
     * Uploads a local file OR an entire local directory tree recursively into [remoteParentDir].
     * Skips symlink directories to avoid infinite loops and checks cooperative cancellation.
     */
    suspend fun uploadLocalItemRecursive(
        location: NetworkLocation,
        remoteParentDir: String,
        localFile: File,
        onItemProgress: (String) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        FileUtils.runCatchingCancellable {
            check(localFile.exists()) { "El archivo local ya no existe" }
            if (localFile.isFile) {
                coroutineContext.ensureActive()
                onItemProgress(localFile.name)
                uploadRemoteFile(location, remoteParentDir, localFile).getOrThrow()
                return@runCatchingCancellable 1
            }

            val targetRemoteRoot = joinRemotePath(remoteParentDir, localFile.name)
            createRemoteFolder(location, remoteParentDir, localFile.name) // Ignore if already exists
            val visited = HashSet<String>()
            runCatching { localFile.canonicalPath }.getOrNull()?.let { visited.add(it) }
            val queue = ArrayDeque<Pair<File, String>>()
            queue.add(localFile to targetRemoteRoot)
            var count = 0

            while (queue.isNotEmpty()) {
                coroutineContext.ensureActive()
                val (localDir, remoteDir) = queue.removeFirst()
                val children = localDir.listFiles() ?: continue
                for (child in children) {
                    coroutineContext.ensureActive()
                    onItemProgress(child.name)
                    if (child.isDirectory) {
                        val isSymlink = runCatching { java.nio.file.Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                        if (isSymlink) continue
                        val canon = runCatching { child.canonicalPath }.getOrNull()
                        if (canon != null && visited.add(canon)) {
                            val subRemote = joinRemotePath(remoteDir, child.name)
                            createRemoteFolder(location, remoteDir, child.name)
                            queue.add(child to subRemote)
                        }
                    } else if (child.isFile) {
                        uploadRemoteFile(location, remoteDir, child).getOrThrow()
                        count++
                    }
                }
            }
            count.coerceAtLeast(1)
        }
    }

    suspend fun deleteRemoteItem(
        location: NetworkLocation,
        remotePath: String,
        isDirectory: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            when (location.protocol) {
                NetworkProtocol.SMB -> {
                    val (shareName, smbRel) = resolveSmbShareAndRelPath(location, remotePath)
                    require(shareName.isNotBlank() && smbRel.isNotBlank()) {
                        "No se puede eliminar un recurso compartido raíz desde aquí"
                    }
                    withSmbShare(location, shareName) { share ->
                        if (isDirectory) share.rmdir(smbRel, true) else share.rm(smbRel)
                    }
                }
                NetworkProtocol.SFTP -> withSftpChannel(location) { ch ->
                    if (isDirectory) deleteSftpRecursive(ch, remotePath) else ch.rm(remotePath)
                }
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> {
                    if (isDirectory) {
                        deleteFtpRecursive(location, remotePath)
                    } else {
                        withFtpSession(location) {
                            val reply = sendCommand("DELE $remotePath")
                            check(reply.startsWith("2")) { "Error FTP al eliminar: $reply" }
                        }
                    }
                }
                NetworkProtocol.WEBDAV -> {
                    val req = webDavRequestBuilder(location, remotePath).delete().build()
                    httpClientFor(location).newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "DELETE falló (${resp.code})" }
                    }
                }
                NetworkProtocol.SAF_CLOUD -> error("Operación no soportada para SAF")
            }
            Unit
        }
    }

    private fun deleteSftpRecursive(ch: ChannelSftp, dirPath: String) {
        @Suppress("UNCHECKED_CAST")
        val entries = ch.ls(dirPath) as java.util.Vector<ChannelSftp.LsEntry>
        for (entry in entries) {
            val name = entry.filename
            if (name == "." || name == "..") continue
            val childPath = joinRemotePath(dirPath, name)
            if (entry.attrs.isDir) deleteSftpRecursive(ch, childPath) else ch.rm(childPath)
        }
        ch.rmdir(dirPath)
    }

    private fun deleteFtpRecursive(location: NetworkLocation, dirPath: String) {
        val children = runCatching { listFtpDirectory(location, dirPath) }.getOrDefault(emptyList())
        for (child in children) {
            if (child.isDirectory) {
                deleteFtpRecursive(location, child.path)
            } else {
                withFtpSession(location) {
                    val reply = sendCommand("DELE ${child.path}")
                    check(reply.startsWith("2")) { "Error FTP al eliminar: $reply" }
                }
            }
        }
        withFtpSession(location) {
            val reply = sendCommand("RMD $dirPath")
            check(reply.startsWith("2")) { "Error FTP al eliminar carpeta: $reply" }
        }
    }

    suspend fun scanLocalNetwork(): List<DiscoveredHost> = withContext(Dispatchers.IO) {
        val localIp = EmbeddedFtpServer.getLocalIpv4Address()
        val parts = localIp.split(".")
        if (parts.size != 4 || localIp == "127.0.0.1") return@withContext emptyList()
        val prefix = "${parts[0]}.${parts[1]}.${parts[2]}"
        val portsToProbe = listOf(445, 21, 2121, 80, 443, 8080, 22)

        coroutineScope {
            (1..254).chunked(48).flatMap { batch ->
                coroutineContext.ensureActive()
                batch.map { hostIdx ->
                    async(Dispatchers.IO) {
                        val ip = "$prefix.$hostIdx"
                        if (ip == localIp) return@async null
                        val openPorts = mutableListOf<Int>()
                        for (port in portsToProbe) {
                            coroutineContext.ensureActive()
                            val open = runCatching {
                                Socket().use { s ->
                                    s.connect(InetSocketAddress(ip, port), 160)
                                }
                                true
                            }.getOrDefault(false)
                            if (open) openPorts.add(port)
                        }
                        if (openPorts.isEmpty()) return@async null
                        // Cap reverse-DNS lookup so routers without PTR records never stall LAN scan for 5s/host!
                        val hostName = kotlinx.coroutines.withTimeoutOrNull(350L) {
                            runCatching { InetAddress.getByName(ip).hostName }.getOrNull()
                        }?.takeIf { it.isNotBlank() } ?: ip
                        DiscoveredHost(ip, hostName, openPorts)
                    }
                }.awaitAll().filterNotNull()
            }.sortedBy { host ->
                // Prefer SMB hosts first (CX Explorer LAN discovery order), then by IP
                val priority = if (445 in host.openPorts) 0 else 1
                "$priority:${host.ipAddress}"
            }
        }
    }

    // ---- Real SMB2 / SMB3 Client (SMBJ) + Automatic Share Enumeration via IPC$/srvsvc ----

    private fun resolveSmbShareAndRelPath(location: NetworkLocation, remotePath: String): Pair<String, String> {
        val cleanRemote = remotePath.replace('\\', '/').trim('/')
        val configuredShare = location.shareName.trim('/')
        if (cleanRemote.isNotEmpty()) {
            val firstSegment = cleanRemote.substringBefore('/')
            val rest = cleanRemote.substringAfter('/', "")
            return if (configuredShare.isNotEmpty() && !firstSegment.equals(configuredShare, ignoreCase = true)) {
                configuredShare to cleanRemote.replace('/', '\\')
            } else {
                firstSegment to rest.replace('/', '\\')
            }
        }
        val cleanBase = location.basePath.replace('\\', '/').trim('/')
        if (configuredShare.isNotEmpty()) {
            val baseRel = when {
                cleanBase.isEmpty() -> ""
                cleanBase.equals(configuredShare, ignoreCase = true) -> ""
                cleanBase.startsWith("$configuredShare/", ignoreCase = true) -> cleanBase.substring(configuredShare.length + 1)
                else -> cleanBase
            }
            return configuredShare to baseRel.replace('/', '\\')
        }
        val fallbackShare = cleanBase.substringBefore('/')
        val baseRest = cleanBase.substringAfter('/', "")
        return fallbackShare to baseRest.replace('/', '\\')
    }

    private fun <T> withSmbSession(location: NetworkLocation, block: (Session) -> T): T {
        val poolKey = location.id.ifBlank { "${location.host}:${location.port}" }
        return try {
            val pooled = getOrCreatePooledSmb(location)
            block(pooled.session)
        } catch (firstErr: Exception) {
            if (firstErr is kotlinx.coroutines.CancellationException ||
                firstErr is IllegalArgumentException ||
                firstErr is IllegalStateException ||
                isUnreachableNetworkError(firstErr)
            ) throw firstErr
            // Stale pooled TCP socket / server idle disconnect: evict & reconnect once cleanly!
            invalidateSmbPool(poolKey)
            val fresh = getOrCreatePooledSmb(location)
            block(fresh.session)
        }
    }

    private fun <T> withSmbShare(location: NetworkLocation, shareName: String, block: (DiskShare) -> T): T {
        val poolKey = location.id.ifBlank { "${location.host}:${location.port}" }
        fun execute(): T {
            val pooled = getOrCreatePooledSmb(location)
            val share = pooled.shares.computeIfAbsent(shareName) { name ->
                val connected = pooled.session.connectShare(name)
                if (connected !is DiskShare) {
                    runCatching { connected.close() }
                    error("El recurso '$name' no es una carpeta compartida")
                }
                connected
            }
            if (!share.isConnected) {
                pooled.shares.remove(shareName)
                runCatching { share.close() }
                val connected = pooled.session.connectShare(shareName)
                if (connected !is DiskShare) {
                    runCatching { connected.close() }
                    error("El recurso '$shareName' no es una carpeta compartida")
                }
                pooled.shares[shareName] = connected
                return block(connected)
            }
            pooled.lastUsedMs = System.currentTimeMillis()
            return block(share)
        }
        return try {
            execute()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException ||
                e is IllegalArgumentException ||
                e is IllegalStateException ||
                isUnreachableNetworkError(e)
            ) throw e
            invalidateSmbPool(poolKey)
            try {
                execute()
            } catch (secondErr: Exception) {
                // If guest session was rejected on this specific share, retry once with null/anonymous session
                if (location.anonymous || location.username.isBlank()) {
                    val cleanHost = parseHostInput(location.host, NetworkProtocol.SMB).host
                    val (client, conn, session) = openFreshSmbSession(cleanHost, location.port, location, preferAnonymous = true)
                    try {
                        val connected = session.connectShare(shareName)
                        if (connected !is DiskShare) {
                            runCatching { connected.close() }
                            error("El recurso '$shareName' no es una carpeta compartida")
                        }
                        return connected.use { block(it) }
                    } finally {
                        runCatching { session.close() }
                        runCatching { conn.close() }
                        runCatching { client.close() }
                    }
                }
                throw secondErr
            }
        }
    }

    /**
     * Opens a ranged, seekable remote InputStream for direct Media3 playback (no full download needed!).
     */
    fun openRemoteStream(
        location: NetworkLocation,
        remotePath: String,
        offsetBytes: Long = 0L
    ): RemoteSeekableStream {
        return when (location.protocol) {
            NetworkProtocol.SMB -> openSmbRangedStream(location, remotePath, offsetBytes)
            NetworkProtocol.WEBDAV -> openWebDavRangedStream(location, remotePath, offsetBytes)
            NetworkProtocol.SFTP -> openSftpRangedStream(location, remotePath, offsetBytes)
            NetworkProtocol.FTP, NetworkProtocol.FTPS -> openFtpRangedStream(location, remotePath, offsetBytes)
            NetworkProtocol.SAF_CLOUD -> error("SAF usa ContentResolver nativo")
        }
    }

    private fun openSmbRangedStream(
        location: NetworkLocation,
        remotePath: String,
        offsetBytes: Long
    ): RemoteSeekableStream {
        val (shareName, smbRel) = resolveSmbShareAndRelPath(location, remotePath)
        require(shareName.isNotBlank()) { "Ruta SMB no válida" }
        val pooled = getOrCreatePooledSmb(location)
        pooled.activeStreams.incrementAndGet()
        val smbFile = try {
            val share = pooled.shares.computeIfAbsent(shareName) { name ->
                val connected = pooled.session.connectShare(name)
                if (connected !is DiskShare) {
                    runCatching { connected.close() }
                    error("El recurso '$name' no es una carpeta compartida")
                }
                connected
            }
            share.openFile(
                smbRel,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
        } catch (t: Throwable) {
            pooled.activeStreams.decrementAndGet()
            throw t
        }
        val totalLen = runCatching { smbFile.fileInformation.standardInformation.endOfFile }.getOrDefault(-1L)
        val closed = java.util.concurrent.atomic.AtomicBoolean(false)
        fun releaseStream() {
            if (closed.compareAndSet(false, true)) {
                runCatching { smbFile.close() }
                pooled.lastUsedMs = System.currentTimeMillis()
                pooled.activeStreams.decrementAndGet()
            }
        }
        val stream = object : InputStream() {
            private var pos = offsetBytes.coerceAtLeast(0L)
            private val singleByte = ByteArray(1)

            override fun read(): Int {
                val n = read(singleByte, 0, 1)
                return if (n <= 0) -1 else (singleByte[0].toInt() and 0xFF)
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                if (totalLen >= 0L && pos >= totalLen) return -1
                val readCount = try {
                    smbFile.read(b, pos, off, len)
                } catch (e: Exception) {
                    throw IOException("Error leyendo flujo SMB: ${e.message}", e)
                }
                if (readCount <= 0) return -1
                pos += readCount
                pooled.lastUsedMs = System.currentTimeMillis()
                return readCount
            }

            override fun close() = releaseStream()
        }
        return RemoteSeekableStream(stream, totalLen) { releaseStream() }
    }

    private fun openWebDavRangedStream(
        location: NetworkLocation,
        remotePath: String,
        offsetBytes: Long
    ): RemoteSeekableStream {
        val reqBuilder = webDavRequestBuilder(location, remotePath).get()
        if (offsetBytes > 0L) {
            reqBuilder.header("Range", "bytes=$offsetBytes-")
        }
        val response = httpClientFor(location).newCall(reqBuilder.build()).execute()
        if (!response.isSuccessful && response.code != 206) {
            val code = response.code
            response.close()
            error("Error WebDAV al reproducir ($code)")
        }
        val contentLen = response.body.contentLength()
        val totalLen = if (contentLen >= 0L) {
            if (response.code == 206) offsetBytes + contentLen else contentLen
        } else -1L
        val rawStream = response.body.byteStream()
        if (offsetBytes > 0L && response.code != 206) {
            var remaining = offsetBytes
            val discard = ByteArray(8192)
            while (remaining > 0L) {
                val skipped = rawStream.skip(remaining)
                if (skipped > 0L) {
                    remaining -= skipped
                } else {
                    val r = rawStream.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
                    if (r < 0) break
                    remaining -= r
                }
            }
        }
        return RemoteSeekableStream(rawStream, totalLen) { response.close() }
    }

    private fun openSftpRangedStream(
        location: NetworkLocation,
        remotePath: String,
        offsetBytes: Long
    ): RemoteSeekableStream {
        val jsch = JSch()
        if (location.privateKeyPath.isNotBlank() && File(location.privateKeyPath).exists()) {
            if (location.privateKeyPassphrase.isNotBlank()) {
                jsch.addIdentity(location.privateKeyPath, location.privateKeyPassphrase)
            } else {
                jsch.addIdentity(location.privateKeyPath)
            }
        }
        val cleanHost = parseHostInput(location.host, NetworkProtocol.SFTP).host
        val session = jsch.getSession(location.username.ifBlank { "root" }, cleanHost, location.port)
        if (location.password.isNotEmpty()) session.setPassword(location.password)
        session.setConfig(Properties().apply { put("StrictHostKeyChecking", "no") })
        session.timeout = 30_000
        var channel: ChannelSftp? = null
        try {
            session.connect(12_000)
            channel = session.openChannel("sftp") as ChannelSftp
            channel.connect(12_000)
            val totalLen = runCatching { channel.stat(remotePath).size }.getOrDefault(-1L)
            val stream = channel.get(remotePath, null, offsetBytes.coerceAtLeast(0L))
            val openedChannel = channel
            return RemoteSeekableStream(stream, totalLen) {
                runCatching { openedChannel.disconnect() }
                runCatching { session.disconnect() }
            }
        } catch (t: Throwable) {
            runCatching { channel?.disconnect() }
            runCatching { session.disconnect() }
            throw t
        }
    }

    private fun openFtpRangedStream(
        location: NetworkLocation,
        remotePath: String,
        offsetBytes: Long
    ): RemoteSeekableStream {
        val useTls = location.protocol == NetworkProtocol.FTPS
        val cleanHost = parseHostInput(location.host, location.protocol).host
        val charset = runCatching { Charset.forName(location.encoding) }.getOrDefault(StandardCharsets.UTF_8)
        val socket = Socket()
        socket.connect(InetSocketAddress(cleanHost, location.port), 10_000)
        socket.soTimeout = 20_000
        val ftpSession = FtpSession(socket, useTls, location.acceptSelfSigned, charset)
        var dataSocket: Socket? = null
        try {
            if (useTls && location.ftpsImplicit) ftpSession.wrapImplicitTls(cleanHost, location.port)
            check(ftpSession.readReply().startsWith("2")) { "Error al conectar FTP" }
            if (useTls && !location.ftpsImplicit) ftpSession.upgradeToTls(cleanHost, location.port)
            else if (useTls && location.ftpsImplicit) {
                ftpSession.sendCommand("PBSZ 0")
                ftpSession.sendCommand("PROT P")
            }
            val user = if (location.anonymous) "anonymous" else location.username.ifBlank { "anonymous" }
            val pass = if (location.anonymous) "librecx@local" else location.password
            val userReply = ftpSession.sendCommand("USER $user")
            if (userReply.startsWith("331")) check(ftpSession.sendCommand("PASS $pass").startsWith("2"))
            ftpSession.sendCommand("TYPE I")
            val sizeReply = ftpSession.sendCommand("SIZE $remotePath")
            val totalLen = if (sizeReply.startsWith("213 ")) sizeReply.substring(4).trim().toLongOrNull() ?: -1L else -1L
            val (dataHost, dataPort) = ftpSession.enterPassiveMode(cleanHost)
            dataSocket = ftpSession.openDataSocket(dataHost, dataPort, deferHandshake = true)
            if (offsetBytes > 0L) {
                val restReply = ftpSession.sendCommand("REST $offsetBytes")
                check(restReply.startsWith("350")) { "El servidor FTP no soporta búsqueda (REST): $restReply" }
            }
            val retrReply = ftpSession.sendCommand("RETR $remotePath")
            check(retrReply.startsWith("1") || retrReply.startsWith("2")) { "Error RETR FTP: $retrReply" }
            ftpSession.completeDataHandshakeIfNeeded(dataSocket)
            val openedData = dataSocket
            return RemoteSeekableStream(openedData.getInputStream(), totalLen) {
                runCatching { openedData.close() }
                ftpSession.closeFast()
            }
        } catch (e: Throwable) {
            runCatching { dataSocket?.close() }
            ftpSession.closeFast()
            throw e
        }
    }

    private fun listSmbDirectory(location: NetworkLocation, remotePath: String): List<FileItem> {
        val (shareName, smbRel) = resolveSmbShareAndRelPath(location, remotePath)

        // CX Explorer parity: when connected to host without a share/directory, enumerate SMB shares via IPC$/srvsvc!
        if (shareName.isBlank()) {
            return enumerateSmbShares(location)
        }

        val normalizedParent = if (smbRel.isEmpty()) "/$shareName" else "/$shareName/${smbRel.replace('\\', '/')}"
        return withSmbShare(location, shareName) { share ->
            share.list(smbRel).mapNotNull { info ->
                val name = info.fileName
                if (name == "." || name == "..") return@mapNotNull null
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                val fullPath = joinRemotePath(normalizedParent, name)
                val size = if (isDir) 0L else info.endOfFile
                val modified = info.lastWriteTime.toEpochMillis()
                FileItem(
                    path = fullPath,
                    name = name,
                    isDirectory = isDir,
                    size = size,
                    lastModified = modified,
                    mimeType = FileUtils.guessMimeType(name, isDir),
                    category = FileUtils.classifyFile(name, isDir),
                    isRemote = true,
                    formattedSize = if (isDir) "" else FileUtils.formatSize(size),
                    formattedDate = FileUtils.formatDate(modified)
                )
            }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    /**
     * Pure-Kotlin SMB2/SMB3 share enumeration using SMBJ PipeShare ("IPC$" -> "srvsvc")
     * and DCE/RPC v5 NetrShareEnum (opnum 15, Level 1). Lists all non-admin disk shares!
     */
    private fun enumerateSmbShares(location: NetworkLocation): List<FileItem> {
        val cleanHost = parseHostInput(location.host, NetworkProtocol.SMB).host
        fun queryOnSession(session: Session): List<FileItem> {
            val ipc = session.connectShare("IPC$") as? PipeShare
                ?: error("El servidor no expone IPC$ para listar carpetas compartidas. Especifica host/carpeta.")
            return ipc.use { pipeShare ->
                val pipe = runCatching {
                    pipeShare.open(
                        "srvsvc",
                        SMB2ImpersonationLevel.Impersonation,
                        EnumSet.of(AccessMask.FILE_READ_DATA, AccessMask.FILE_WRITE_DATA),
                        null,
                        SMB2ShareAccess.ALL,
                        SMB2CreateDisposition.FILE_OPEN,
                        null
                    )
                }.getOrElse {
                    pipeShare.open(
                        "srvsvc",
                        SMB2ImpersonationLevel.Impersonation,
                        EnumSet.of(AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE),
                        null,
                        SMB2ShareAccess.ALL,
                        SMB2CreateDisposition.FILE_OPEN,
                        null
                    )
                }
                pipe.use { namedPipe ->
                    // 1. DCE/RPC Bind to srvsvc v3.0
                    val bindReq = buildSrvSvcBindPdu()
                    val bindResp = ByteArray(4096)
                    val bindRead = namedPipe.transact(bindReq, bindResp)
                    check(bindRead >= 24 && (bindResp[2].toInt() and 0xFF) == 12) {
                        "No se pudo enlazar con el servicio de recursos compartidos SMB (srvsvc)"
                    }

                    // 2. DCE/RPC Request: NetrShareEnum (opnum 15, level 1) via pipe transact + multi-fragment read
                    val enumReq = buildNetrShareEnumRequestPdu(cleanHost)
                    val stubOut = ByteArrayOutputStream()
                    val chunkBuf = ByteArray(65_536)
                    var lastFrag = false
                    var guard = 0

                    fun processDceRpcFragment(buf: ByteArray, bytesRead: Int): Boolean {
                        if (bytesRead < 24) return true
                        var offset = 0
                        var sawLast = false
                        while (offset + 24 <= bytesRead) {
                            val ptype = buf[offset + 2].toInt() and 0xFF
                            val flags = buf[offset + 3].toInt() and 0xFF
                            val fragLen = ((buf[offset + 8].toInt() and 0xFF) or
                                ((buf[offset + 9].toInt() and 0xFF) shl 8)).coerceIn(24, bytesRead - offset)
                            val authLen = (buf[offset + 10].toInt() and 0xFF) or
                                ((buf[offset + 11].toInt() and 0xFF) shl 8)
                            check(ptype == 2) { "El servidor SMB rechazó la enumeración de recursos (PDU $ptype)" }
                            val payloadEnd = (offset + fragLen - authLen).coerceIn(offset + 24, offset + fragLen)
                            if (payloadEnd > offset + 24) {
                                stubOut.write(buf, offset + 24, payloadEnd - (offset + 24))
                            }
                            if ((flags and 0x02) != 0) sawLast = true
                            offset += fragLen
                        }
                        return sawLast
                    }

                    // First attempt FSCTL_PIPE_TRANSCEIVE (standard Windows/Samba path); fall back to write+read if unsupported
                    val firstRead = runCatching { namedPipe.transact(enumReq, chunkBuf) }.getOrElse {
                        namedPipe.write(enumReq)
                        namedPipe.read(chunkBuf)
                    }
                    lastFrag = processDceRpcFragment(chunkBuf, firstRead)

                    while (!lastFrag && guard++ < 64) {
                        val n = namedPipe.read(chunkBuf)
                        if (n < 24) break
                        lastFrag = processDceRpcFragment(chunkBuf, n)
                    }

                    val shareNames = parseNetrShareEnumLevel1Response(stubOut.toByteArray())
                    shareNames.map { share ->
                        FileItem(
                            path = "/$share",
                            name = share,
                            isDirectory = true,
                            size = 0L,
                            lastModified = 0L,
                            mimeType = "inode/directory",
                            category = FileCategory.FOLDER,
                            isRemote = true
                        )
                    }.sortedBy { it.name.lowercase(java.util.Locale.ROOT) }
                }
            }
        }

        return try {
            withSmbSession(location) { session -> queryOnSession(session) }
        } catch (firstErr: Exception) {
            if (isUnreachableNetworkError(firstErr)) throw firstErr
            // Some servers allow IPC$/srvsvc only on a null/anonymous session while disk shares use Guest
            if (location.anonymous || location.username.isBlank()) {
                val (client, conn, altSession) = openFreshSmbSession(cleanHost, location.port, location, preferAnonymous = true)
                try {
                    return queryOnSession(altSession)
                } finally {
                    runCatching { altSession.close() }
                    runCatching { conn.close() }
                    runCatching { client.close() }
                }
            }
            throw firstErr
        }
    }

    private fun downloadSmbFile(location: NetworkLocation, remotePath: String, destination: File) {
        val (shareName, smbRel) = resolveSmbShareAndRelPath(location, remotePath)
        require(shareName.isNotBlank()) { "Ruta SMB no válida" }
        withSmbShare(location, shareName) { share ->
            share.openFile(
                smbRel,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            ).use { smbFile ->
                smbFile.inputStream.use { input ->
                    FileOutputStream(destination).use { output ->
                        input.copyTo(output, bufferSize = 65_536)
                    }
                }
            }
        }
    }

    private fun uploadSmbFile(location: NetworkLocation, remoteDir: String, localFile: File) {
        val targetPath = joinRemotePath(remoteDir, localFile.name)
        val (shareName, smbRel) = resolveSmbShareAndRelPath(location, targetPath)
        require(shareName.isNotBlank() && smbRel.isNotBlank()) {
            "Abre primero una carpeta compartida para subir archivos"
        }
        withSmbShare(location, shareName) { share ->
            share.openFile(
                smbRel,
                EnumSet.of(AccessMask.GENERIC_WRITE),
                EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OVERWRITE_IF,
                null
            ).use { smbFile ->
                FileInputStream(localFile).use { input ->
                    smbFile.outputStream.use { output ->
                        input.copyTo(output, bufferSize = 65_536)
                    }
                }
            }
        }
    }

    // ---- Real SFTP Client (Modern JSch) ----

    private fun <T> withSftpChannel(location: NetworkLocation, block: (ChannelSftp) -> T): T {
        val jsch = JSch()
        if (location.privateKeyPath.isNotBlank() && File(location.privateKeyPath).exists()) {
            if (location.privateKeyPassphrase.isNotBlank()) {
                jsch.addIdentity(location.privateKeyPath, location.privateKeyPassphrase)
            } else {
                jsch.addIdentity(location.privateKeyPath)
            }
        }
        val cleanHost = parseHostInput(location.host, NetworkProtocol.SFTP).host
        val session = jsch.getSession(location.username.ifBlank { "root" }, cleanHost, location.port)
        if (location.password.isNotEmpty()) {
            session.setPassword(location.password)
        }
        val config = Properties().apply {
            put("StrictHostKeyChecking", "no")
        }
        session.setConfig(config)
        session.timeout = 30_000
        var channel: ChannelSftp? = null
        return try {
            session.connect(12_000)
            channel = session.openChannel("sftp") as ChannelSftp
            channel.connect(12_000)
            block(channel)
        } finally {
            runCatching { channel?.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun listSftpDirectory(location: NetworkLocation, remotePath: String): List<FileItem> {
        val dirPath = remotePath.ifBlank { "/" }
        return withSftpChannel(location) { ch ->
            @Suppress("UNCHECKED_CAST")
            val entries = ch.ls(dirPath) as java.util.Vector<ChannelSftp.LsEntry>
            entries.mapNotNull { entry ->
                val name = entry.filename
                if (name == "." || name == "..") return@mapNotNull null
                val fullPath = joinRemotePath(dirPath, name)
                val isDir = entry.attrs.isDir || (entry.attrs.isLink && runCatching { ch.stat(fullPath).isDir }.getOrDefault(false))
                val size = if (isDir) 0L else entry.attrs.size
                val modified = entry.attrs.mTime.toLong() * 1000L
                FileItem(
                    path = fullPath,
                    name = name,
                    isDirectory = isDir,
                    size = size,
                    lastModified = modified,
                    mimeType = FileUtils.guessMimeType(name, isDir),
                    category = FileUtils.classifyFile(name, isDir),
                    isRemote = true,
                    formattedSize = if (isDir) "" else FileUtils.formatSize(size),
                    formattedDate = FileUtils.formatDate(modified)
                )
            }.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    private fun downloadSftpFile(location: NetworkLocation, remotePath: String, destination: File) {
        withSftpChannel(location) { ch ->
            FileOutputStream(destination).use { fos ->
                ch.get(remotePath, fos)
            }
        }
    }

    private fun uploadSftpFile(location: NetworkLocation, remoteDir: String, localFile: File) {
        val targetPath = joinRemotePath(remoteDir, localFile.name)
        withSftpChannel(location) { ch ->
            FileInputStream(localFile).use { fis ->
                ch.put(fis, targetPath)
            }
        }
    }

    // ---- Pure-Kotlin FTP / FTPS (Explicit & Implicit TLS) Client ----

    private class FtpSession(
        private var socket: Socket,
        private val useTls: Boolean,
        private val acceptSelfSigned: Boolean,
        private val charset: Charset
    ) : AutoCloseable {
        private var reader = BufferedReader(InputStreamReader(socket.getInputStream(), charset))
        private var writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), charset), true)

        // Reuse a single SSLContext per session so FTPS data channels can resume the control TLS session
        private val sslContext: SSLContext by lazy {
            val ctx = SSLContext.getInstance("TLS")
            if (acceptSelfSigned) {
                val tm = object : X509TrustManager {
                    override fun checkClientTrusted(c: Array<X509Certificate>, a: String) = Unit
                    override fun checkServerTrusted(c: Array<X509Certificate>, a: String) = Unit
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                }
                ctx.init(null, arrayOf<TrustManager>(tm), SecureRandom())
            } else {
                ctx.init(null, null, null)
            }
            ctx
        }

        private fun configureHostnameVerification(sslSocket: SSLSocket) {
            if (!acceptSelfSigned) {
                val params = sslSocket.sslParameters
                params.endpointIdentificationAlgorithm = "HTTPS"
                sslSocket.sslParameters = params
            }
        }

        fun wrapImplicitTls(host: String, port: Int) {
            val sslSocket = sslContext.socketFactory.createSocket(socket, host, port, true) as SSLSocket
            configureHostnameVerification(sslSocket)
            sslSocket.startHandshake()
            socket = sslSocket
            reader = BufferedReader(InputStreamReader(socket.getInputStream(), charset))
            writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), charset), true)
        }

        fun upgradeToTls(host: String, port: Int) {
            val reply = sendCommand("AUTH TLS")
            check(reply.startsWith("234")) { "El servidor no soporta FTPS (AUTH TLS): $reply" }
            wrapImplicitTls(host, port)
            sendCommand("PBSZ 0")
            sendCommand("PROT P")
        }

        fun openDataSocket(host: String, port: Int, deferHandshake: Boolean = false): Socket {
            val raw = Socket()
            raw.connect(InetSocketAddress(host, port), 10_000)
            raw.soTimeout = 25_000
            if (!useTls) return raw
            val ssl = sslContext.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            configureHostnameVerification(ssl)
            if (!deferHandshake) ssl.startHandshake()
            return ssl
        }

        fun completeDataHandshakeIfNeeded(sock: Socket) {
            if (useTls && sock is SSLSocket) {
                sock.startHandshake()
            }
        }

        fun readReply(): String {
            val first = reader.readLine() ?: error("Conexión FTP cerrada por el servidor")
            if (first.length >= 4 && first[3] == '-') {
                val codePrefix = first.substring(0, 3) + " "
                val sb = StringBuilder(first)
                while (true) {
                    val next = reader.readLine() ?: break
                    sb.append('\n').append(next)
                    if (next.startsWith(codePrefix)) break
                }
                return sb.toString()
            }
            return first
        }

        fun sendCommand(cmd: String): String {
            require(!cmd.contains('\r') && !cmd.contains('\n') && !cmd.contains('\u0000')) {
                "Comando FTP inválido (caracteres de control prohibidos)"
            }
            writer.print("$cmd\r\n")
            writer.flush()
            return readReply()
        }

        fun enterPassiveMode(fallbackHost: String): Pair<String, Int> {
            val reply = sendCommand("PASV")
            val match = PASV_REGEX.find(reply)
                ?: error("Respuesta PASV inválida: $reply")
            val nums = match.groupValues.drop(1).map { it.toInt() }
            val pasvHost = "${nums[0]}.${nums[1]}.${nums[2]}.${nums[3]}"
            val resolvedHost = if (pasvHost == "0.0.0.0") fallbackHost else pasvHost
            val pasvPort = nums[4] * 256 + nums[5]
            return resolvedHost to pasvPort
        }

        fun enterActiveMode(): java.net.ServerSocket {
            val localAddr = socket.localAddress
            val ipBytes = localAddr.address
            check(ipBytes.size == 4) { "El modo activo FTP (PORT) requiere IPv4; cambia a modo Pasivo." }
            val dataServer = java.net.ServerSocket(0, 1, localAddr)
            dataServer.soTimeout = 15_000
            val p = dataServer.localPort
            val hostStr = ipBytes.joinToString(",") { (it.toInt() and 0xFF).toString() }
            val reply = try {
                sendCommand("PORT $hostStr,${p / 256},${p % 256}")
            } catch (t: Throwable) {
                runCatching { dataServer.close() }
                throw t
            }
            if (!reply.startsWith("2")) {
                runCatching { dataServer.close() }
                error("El servidor FTP rechazó el modo activo (PORT): $reply")
            }
            return dataServer
        }

        fun acceptActiveDataSocket(server: java.net.ServerSocket, host: String): Socket {
            val raw = server.accept()
            raw.soTimeout = 25_000
            if (!useTls) return raw
            val ssl = sslContext.socketFactory.createSocket(raw, host, raw.port, true) as SSLSocket
            configureHostnameVerification(ssl)
            ssl.startHandshake()
            return ssl
        }

        fun <T> withDataChannel(
            passive: Boolean,
            fallbackHost: String,
            command: String,
            block: (Socket) -> T
        ): T {
            return if (passive) {
                val (dataHost, dataPort) = enterPassiveMode(fallbackHost)
                val cmdReply: String
                val result = openDataSocket(dataHost, dataPort, deferHandshake = true).use { ds ->
                    cmdReply = sendCommand(command)
                    check(cmdReply.startsWith("1") || cmdReply.startsWith("2")) { "Error FTP ($command): $cmdReply" }
                    completeDataHandshakeIfNeeded(ds)
                    block(ds)
                }
                if (cmdReply.startsWith("1")) {
                    val doneReply = readReply()
                    check(doneReply.startsWith("2")) { "Transferencia FTP incompleta: $doneReply" }
                }
                result
            } else {
                val cmdReply: String
                val result = enterActiveMode().use { dataServer ->
                    cmdReply = sendCommand(command)
                    check(cmdReply.startsWith("1") || cmdReply.startsWith("2")) { "Error FTP ($command): $cmdReply" }
                    acceptActiveDataSocket(dataServer, fallbackHost).use { ds ->
                        block(ds)
                    }
                }
                if (cmdReply.startsWith("1")) {
                    val doneReply = readReply()
                    check(doneReply.startsWith("2")) { "Transferencia FTP incompleta: $doneReply" }
                }
                result
            }
        }

        fun closeFast() {
            runCatching { socket.close() }
        }

        override fun close() {
            runCatching { sendCommand("QUIT") }
            runCatching { socket.close() }
        }
    }

    private fun <T> withFtpSession(location: NetworkLocation, block: FtpSession.() -> T): T {
        val useTls = location.protocol == NetworkProtocol.FTPS
        val cleanHost = parseHostInput(location.host, location.protocol).host
        val charset = runCatching { Charset.forName(location.encoding) }.getOrDefault(StandardCharsets.UTF_8)
        val socket = Socket()
        socket.connect(InetSocketAddress(cleanHost, location.port), 10_000)
        socket.soTimeout = 15_000
        return FtpSession(socket, useTls, location.acceptSelfSigned, charset).use { session ->
            if (useTls && location.ftpsImplicit) {
                session.wrapImplicitTls(cleanHost, location.port)
            }
            val welcome = session.readReply()
            check(welcome.startsWith("2")) { "Error al conectar con FTP: $welcome" }
            if (useTls && !location.ftpsImplicit) {
                session.upgradeToTls(cleanHost, location.port)
            } else if (useTls && location.ftpsImplicit) {
                session.sendCommand("PBSZ 0")
                session.sendCommand("PROT P")
            }
            val user = if (location.anonymous) "anonymous" else location.username.ifBlank { "anonymous" }
            val pass = if (location.anonymous) "librecx@local" else location.password
            val userReply = session.sendCommand("USER $user")
            if (userReply.startsWith("331")) {
                val passReply = session.sendCommand("PASS $pass")
                check(passReply.startsWith("2")) { "Autenticación FTP fallida: $passReply" }
            } else {
                check(userReply.startsWith("2")) { "Usuario FTP rechazado: $userReply" }
            }
            if (charset == StandardCharsets.UTF_8) {
                runCatching { session.sendCommand("OPTS UTF8 ON") }
            }
            session.sendCommand("TYPE I")
            session.block()
        }
    }

    private fun listFtpDirectory(location: NetworkLocation, remotePath: String): List<FileItem> {
        val normalizedPath = remotePath.ifBlank { "/" }
        val cleanHost = parseHostInput(location.host, location.protocol).host
        val charset = runCatching { Charset.forName(location.encoding) }.getOrDefault(StandardCharsets.UTF_8)
        return withFtpSession(location) {
            if (normalizedPath != "/") {
                val cwdReply = sendCommand("CWD $normalizedPath")
                check(cwdReply.startsWith("2")) { "No se pudo abrir la ruta $normalizedPath: $cwdReply" }
            }

            // Try RFC 3659 MLSD first (exact dates, sizes, types on modern FTP servers like FileZilla/vsftpd/ProFTPD),
            // gracefully falling back to LIST (Unix 9-col + Windows/IIS 4-col) when MLSD isn't supported!
            val mlsdItems = runCatching {
                val lines = withDataChannel(location.ftpPassive, cleanHost, "MLSD") { ds ->
                    BufferedReader(InputStreamReader(ds.getInputStream(), charset)).readLines()
                }
                lines.mapNotNull { line -> parseMlsdLine(normalizedPath, line) }
            }.getOrNull()

            val items = mlsdItems ?: run {
                val lines = withDataChannel(location.ftpPassive, cleanHost, "LIST") { ds ->
                    BufferedReader(InputStreamReader(ds.getInputStream(), charset)).readLines()
                }
                lines.mapNotNull { line -> parseFtpListLine(normalizedPath, line) }
            }

            items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase(java.util.Locale.ROOT) })
        }
    }

    private fun downloadFtpFile(location: NetworkLocation, remotePath: String, destination: File) {
        val cleanHost = parseHostInput(location.host, location.protocol).host
        withFtpSession(location) {
            withDataChannel(location.ftpPassive, cleanHost, "RETR $remotePath") { ds ->
                FileOutputStream(destination).use { fos -> ds.getInputStream().copyTo(fos) }
            }
        }
    }

    private fun uploadFtpFile(location: NetworkLocation, remoteDir: String, localFile: File) {
        val targetPath = joinRemotePath(remoteDir, localFile.name)
        val cleanHost = parseHostInput(location.host, location.protocol).host
        withFtpSession(location) {
            withDataChannel(location.ftpPassive, cleanHost, "STOR $targetPath") { ds ->
                FileInputStream(localFile).use { fis ->
                    fis.copyTo(ds.getOutputStream())
                    ds.getOutputStream().flush()
                }
            }
        }
    }

    // ---- OkHttp WebDAV Client ----

    private fun buildWebDavUrl(location: NetworkLocation, remotePath: String): String {
        val scheme = if (location.useHttps) "https" else "http"
        val cleanHost = location.host.removePrefix("http://").removePrefix("https://").trimEnd('/')
        val hostPart = cleanHost.substringBefore('/')
        val parsed = parseHostInput(hostPart, NetworkProtocol.WEBDAV)
        val hostOnly = parsed.host
        val effectivePort = parsed.port ?: location.port
        val hostInlinePath = if ('/' in cleanHost) "/${cleanHost.substringAfter('/')}" else ""
        val portPart = when {
            location.useHttps && effectivePort == 443 -> ""
            !location.useHttps && effectivePort == 80 -> ""
            effectivePort > 0 -> ":$effectivePort"
            else -> ""
        }
        val cleanPath = if (remotePath.startsWith("/")) remotePath else "/$remotePath"
        val finalPath = if (hostInlinePath.isNotEmpty() && !cleanPath.startsWith(hostInlinePath)) {
            joinRemotePath(hostInlinePath, cleanPath)
        } else {
            cleanPath
        }
        val encodedPath = finalPath.split('/').joinToString("/") { seg ->
            if (seg.isEmpty()) "" else java.net.URLEncoder.encode(seg, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }
        return "$scheme://$hostOnly$portPart$encodedPath"
    }

    private fun webDavRequestBuilder(location: NetworkLocation, remotePath: String): Request.Builder {
        val builder = Request.Builder().url(buildWebDavUrl(location, remotePath))
        if (!location.anonymous && location.username.isNotBlank()) {
            builder.header("Authorization", Credentials.basic(location.username, location.password))
        }
        return builder
    }

    private fun listWebDavDirectory(location: NetworkLocation, remotePath: String): List<FileItem> {
        val dirPath = if (remotePath.endsWith("/")) remotePath else "$remotePath/"
        val propfindXml = """
            <?xml version="1.0" encoding="utf-8" ?>
            <D:propfind xmlns:D="DAV:">
              <D:prop>
                <D:displayname/>
                <D:resourcetype/>
                <D:getcontentlength/>
                <D:getcontenttype/>
                <D:getlastmodified/>
              </D:prop>
            </D:propfind>
        """.trimIndent()

        val request = webDavRequestBuilder(location, dirPath)
            .header("Depth", "1")
            .method("PROPFIND", propfindXml.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .build()

        val bodyXml = httpClientFor(location).newCall(request).execute().use { response ->
            check(response.code == 207 || response.isSuccessful) { "Error WebDAV (${response.code}): ${response.message}" }
            response.body.string()
        }
        return parseWebDavMultiStatus(bodyXml, dirPath)
    }

    internal fun parseWebDavMultiStatus(xml: String, currentDirPath: String): List<FileItem> {
        val items = mutableListOf<FileItem>()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val responseNodes = doc.getElementsByTagNameNS("*", "response")

        val normalizedCurrent = currentDirPath.trimEnd('/')
        var skippedSelf = false

        for (i in 0 until responseNodes.length) {
            val responseEl = responseNodes.item(i) as? org.w3c.dom.Element ?: continue
            val href = responseEl.getElementsByTagNameNS("*", "href").item(0)?.textContent?.trim().orEmpty()
            val displayName = responseEl.getElementsByTagNameNS("*", "displayname").item(0)?.textContent?.trim().orEmpty()
            val isCollection = responseEl.getElementsByTagNameNS("*", "collection").length > 0
            val contentLength = responseEl.getElementsByTagNameNS("*", "getcontentlength").item(0)?.textContent?.trim()?.toLongOrNull() ?: 0L
            val contentType = responseEl.getElementsByTagNameNS("*", "getcontenttype").item(0)?.textContent?.trim().orEmpty()
            val lastModRaw = responseEl.getElementsByTagNameNS("*", "getlastmodified").item(0)?.textContent?.trim().orEmpty()
            val lastModified = if (lastModRaw.isNotEmpty()) parseHttpDateMillis(lastModRaw) else 0L

            val rawPathOnly = runCatching {
                if (href.startsWith("http://", true) || href.startsWith("https://", true)) {
                    java.net.URI(href).rawPath ?: href
                } else href
            }.getOrDefault(href)
            val decodedPath = runCatching {
                URLDecoder.decode(rawPathOnly.replace("+", "%2B"), StandardCharsets.UTF_8.name())
            }.getOrDefault(rawPathOnly).trimEnd('/')

            // First response in WebDAV Depth:1 PROPFIND is the collection itself; never skip child folders with same suffix!
            val isSelf = when {
                decodedPath == normalizedCurrent -> true
                i == 0 && !skippedSelf && isCollection &&
                    (normalizedCurrent.isEmpty() || decodedPath.endsWith(normalizedCurrent)) -> true
                else -> false
            }
            if (isSelf) {
                skippedSelf = true
            } else if (decodedPath.isNotEmpty()) {
                val name = displayName.ifBlank { decodedPath.substringAfterLast('/') }
                if (name.isNotBlank()) {
                    val sz = if (isCollection) 0L else contentLength
                    items.add(
                        FileItem(
                            path = decodedPath,
                            name = name,
                            isDirectory = isCollection,
                            size = sz,
                            lastModified = lastModified,
                            mimeType = contentType.ifBlank { FileUtils.guessMimeType(name, isCollection) },
                            category = FileUtils.classifyFile(name, isCollection),
                            isRemote = true,
                            formattedSize = if (isCollection) "" else FileUtils.formatSize(sz),
                            formattedDate = if (lastModified > 0L) FileUtils.formatDate(lastModified) else ""
                        )
                    )
                }
            }
        }
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase(java.util.Locale.ROOT) })
    }

    private fun downloadWebDavFile(location: NetworkLocation, remotePath: String, destination: File) {
        val req = webDavRequestBuilder(location, remotePath).get().build()
        httpClientFor(location).newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "Descarga WebDAV falló (${resp.code})" }
            resp.body.byteStream().use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
        }
    }

    private fun uploadWebDavFile(location: NetworkLocation, remoteDir: String, localFile: File) {
        val targetPath = joinRemotePath(remoteDir, localFile.name)
        val mime = FileUtils.guessMimeType(localFile.name, false).toMediaTypeOrNull()
            ?: "application/octet-stream".toMediaType()
        val req = webDavRequestBuilder(location, targetPath)
            .put(localFile.asRequestBody(mime))
            .build()
        httpClientFor(location).newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "Subida WebDAV falló (${resp.code})" }
        }
    }

    private fun joinRemotePath(parent: String, child: String): String {
        val cleanParent = parent.trimEnd('/')
        val cleanChild = child.trimStart('/')
        return if (cleanParent.isEmpty()) "/$cleanChild" else "$cleanParent/$cleanChild"
    }

    companion object {
        const val REMOTE_MEDIA_SCHEME = "librecx-remote"
        private val PASV_REGEX = Regex("\\((\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)\\)")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val WIN_FTP_REGEX = Regex("""^(\d{2}-\d{2}-\d{2,4})\s+(\d{2}:\d{2}(?:[AP]M)?)\s+(<DIR>|\d+)\s+(.+)$""", RegexOption.IGNORE_CASE)

        internal fun parseHttpDateMillis(raw: String): Long = runCatching {
            java.time.ZonedDateTime.parse(raw, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli()
        }.getOrDefault(0L)

        internal fun parseMlsdLine(parentPath: String, line: String): FileItem? {
            val spaceIdx = line.indexOf(' ')
            if (spaceIdx <= 0 || spaceIdx >= line.length - 1) return null
            val factsRaw = line.substring(0, spaceIdx)
            val name = line.substring(spaceIdx + 1)
            if (name.isBlank() || name == "." || name == "..") return null

            var type = ""
            var size = 0L
            var modified = 0L
            for (fact in factsRaw.split(';')) {
                val eq = fact.indexOf('=')
                if (eq <= 0) continue
                val key = fact.substring(0, eq).lowercase(java.util.Locale.ROOT)
                val value = fact.substring(eq + 1)
                when (key) {
                    "type" -> type = value.lowercase(java.util.Locale.ROOT)
                    "size" -> size = value.toLongOrNull() ?: 0L
                    "modify" -> {
                        // RFC 3659 YYYYMMDDHHMMSS[.sss] in UTC
                        val digits = value.substringBefore('.')
                        if (digits.length >= 14) {
                            modified = runCatching {
                                val dt = java.time.LocalDateTime.parse(
                                    digits.substring(0, 14),
                                    java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                                )
                                dt.toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
                            }.getOrDefault(0L)
                        }
                    }
                }
            }
            if (type == "cdir" || type == "pdir") return null
            val isDir = type == "dir"
            val cleanParent = parentPath.trimEnd('/')
            val fullPath = if (cleanParent.isEmpty()) "/$name" else "$cleanParent/$name"
            return FileItem(
                path = fullPath,
                name = name,
                isDirectory = isDir,
                size = if (isDir) 0L else size,
                lastModified = modified,
                mimeType = FileUtils.guessMimeType(name, isDir),
                category = FileUtils.classifyFile(name, isDir),
                isRemote = true,
                formattedSize = if (isDir) "" else FileUtils.formatSize(size),
                formattedDate = if (modified > 0L) FileUtils.formatDate(modified) else ""
            )
        }

        internal fun parseFtpListLine(parentPath: String, line: String): FileItem? {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("total ", ignoreCase = true)) return null
            val cleanParent = parentPath.trimEnd('/')

            // 1. Windows / IIS 4-column FTP LIST: "05-12-26  03:45PM       <DIR>          Photos"
            WIN_FTP_REGEX.matchEntire(trimmed)?.let { m ->
                val sizeOrDir = m.groupValues[3]
                val name = m.groupValues[4].trim()
                if (name.isEmpty() || name == "." || name == "..") return null
                val isDir = sizeOrDir.equals("<DIR>", ignoreCase = true)
                val size = if (isDir) 0L else sizeOrDir.toLongOrNull() ?: 0L
                val fullPath = if (cleanParent.isEmpty()) "/$name" else "$cleanParent/$name"
                return FileItem(
                    path = fullPath,
                    name = name,
                    isDirectory = isDir,
                    size = size,
                    lastModified = 0L,
                    mimeType = FileUtils.guessMimeType(name, isDir),
                    category = FileUtils.classifyFile(name, isDir),
                    isRemote = true,
                    formattedSize = if (isDir) "" else FileUtils.formatSize(size)
                )
            }

            // 2. Unix 9-column FTP LIST (handles symlinks "name -> target")
            val parts = trimmed.split(WHITESPACE_REGEX, limit = 9)
            if (parts.size < 9) return null
            val perms = parts[0]
            val isSymlink = perms.startsWith("l")
            val size = parts[4].toLongOrNull() ?: 0L
            val rawName = parts[8]
            val name = if (isSymlink && rawName.contains(" -> ")) rawName.substringBefore(" -> ") else rawName
            val linkTarget = if (isSymlink && rawName.contains(" -> ")) rawName.substringAfter(" -> ") else ""
            val isDir = perms.startsWith("d") ||
                (isSymlink && !linkTarget.substringAfterLast('/').contains('.') && !name.contains('.'))
            if (name.isBlank() || name == "." || name == "..") return null
            val fullPath = if (cleanParent.isEmpty()) "/$name" else "$cleanParent/$name"
            return FileItem(
                path = fullPath,
                name = name,
                isDirectory = isDir,
                size = if (isDir) 0L else size,
                lastModified = 0L,
                mimeType = FileUtils.guessMimeType(name, isDir),
                category = FileUtils.classifyFile(name, isDir),
                isRemote = true,
                formattedSize = if (isDir) "" else FileUtils.formatSize(size)
            )
        }

        fun buildRemoteMediaUriString(locationId: String, remotePath: String): String {
            val encodedPath = URLEncoder.encode(remotePath, StandardCharsets.UTF_8.name())
            return "$REMOTE_MEDIA_SCHEME://$locationId?path=$encodedPath"
        }

        fun parseRemoteMediaUriString(uriString: String): Pair<String, String>? {
            if (!uriString.startsWith("$REMOTE_MEDIA_SCHEME://")) return null
            val withoutScheme = uriString.removePrefix("$REMOTE_MEDIA_SCHEME://")
            val locId = withoutScheme.substringBefore("?path=", "")
            val rawEncoded = withoutScheme.substringAfter("?path=", "")
            if (locId.isBlank() || rawEncoded.isBlank()) return null
            val decodedPath = runCatching { URLDecoder.decode(rawEncoded, StandardCharsets.UTF_8.name()) }.getOrNull() ?: return null
            return locId to decodedPath
        }

        /**
         * CX File Explorer-compatible Host input parser:
         * Accepts `192.168.1.101`, `192.168.1.101/folder`, `smb://192.168.1.101/folder/sub`,
         * `\\192.168.1.101\folder`, `https://example.com/webdav`, `host:port/path`.
         */
        fun parseHostInput(rawInput: String, protocol: NetworkProtocol): ParsedRemoteHost {
            var s = rawInput.trim().replace('\\', '/')
            var detectedHttps: Boolean? = null
            when {
                s.startsWith("https://", ignoreCase = true) -> {
                    detectedHttps = true
                    s = s.substring(8)
                }
                s.startsWith("http://", ignoreCase = true) -> {
                    detectedHttps = false
                    s = s.substring(7)
                }
                s.startsWith("smb://", ignoreCase = true) -> s = s.substring(6)
                s.startsWith("ftp://", ignoreCase = true) -> s = s.substring(6)
                s.startsWith("ftps://", ignoreCase = true) -> s = s.substring(7)
                s.startsWith("sftp://", ignoreCase = true) -> s = s.substring(7)
            }
            s = s.trimStart('/')

            val hostPort = s.substringBefore('/')
            val trailingPath = if ('/' in s) s.substringAfter('/').trim('/') else ""

            val parsedHost: String
            val parsedPort: Int?
            if (':' in hostPort && !hostPort.startsWith("[")) {
                parsedHost = hostPort.substringBefore(':').trim()
                parsedPort = hostPort.substringAfter(':').toIntOrNull()
            } else {
                parsedHost = hostPort.trim()
                parsedPort = null
            }

            return if (protocol == NetworkProtocol.SMB) {
                val share = trailingPath.substringBefore('/')
                val basePath = if (trailingPath.isNotEmpty()) "/$trailingPath" else "/"
                ParsedRemoteHost(
                    host = parsedHost,
                    shareName = share,
                    basePath = basePath,
                    port = parsedPort,
                    useHttps = detectedHttps
                )
            } else {
                val basePath = if (trailingPath.isNotEmpty()) "/$trailingPath" else "/"
                ParsedRemoteHost(
                    host = parsedHost,
                    shareName = "",
                    basePath = basePath,
                    port = parsedPort,
                    useHttps = detectedHttps
                )
            }
        }

        // ---- DCE/RPC v5 srvsvc (NetrShareEnum level 1) helpers ----

        internal fun buildSrvSvcBindPdu(): ByteArray {
            val buf = ByteBuffer.allocate(72).order(ByteOrder.LITTLE_ENDIAN)
            buf.put(5).put(0).put(11).put(0x03) // ver 5.0, BIND (11), FIRST|LAST
            buf.put(0x10).put(0).put(0).put(0)  // NDR little-endian, ASCII, IEEE float
            buf.putShort(72)                     // frag_length
            buf.putShort(0)                      // auth_length
            buf.putInt(1)                        // call_id
            buf.putShort(4280)                   // max_xmit_frag
            buf.putShort(4280)                   // max_recv_frag
            buf.putInt(0)                        // assoc_group_id
            buf.put(1).put(0).put(0).put(0)      // n_context_elem = 1 + pad
            buf.putShort(0)                      // context_id = 0
            buf.put(1).put(0)                    // n_transfer_syn = 1 + pad
            // Abstract syntax: srvsvc UUID 4b324fc8-1670-01d3-1278-5a47bf6ee188 v3.0
            buf.putInt(0x4b324fc8)
            buf.putShort(0x1670)
            buf.putShort(0x01d3)
            buf.put(byteArrayOf(0x12, 0x78, 0x5a, 0x47, 0xbf.toByte(), 0x6e, 0xe1.toByte(), 0x88.toByte()))
            buf.putInt(3)
            // Transfer syntax: NDR UUID 8a885d04-1ceb-11c9-9fe8-08002b104860 v2.0
            buf.putInt(0x8a885d04.toInt())
            buf.putShort(0x1ceb)
            buf.putShort(0x11c9)
            buf.put(byteArrayOf(0x9f.toByte(), 0xe8.toByte(), 0x08, 0x00, 0x2b, 0x10, 0x48, 0x60))
            buf.putInt(2)
            return buf.array()
        }

        internal fun buildNetrShareEnumRequestPdu(host: String): ByteArray {
            val serverUnc = "\\\\$host\u0000"
            val strBytes = serverUnc.toByteArray(StandardCharsets.UTF_16LE)
            val charCount = serverUnc.length
            val paddedStrLen = (strBytes.size + 3) and 3.inv()

            // 16 bytes (ServerName ptr + MaxCount/Offset/ActualCount) + paddedStrLen + 32 bytes (8 DWORDs below)
            val stubSize = 4 + 12 + paddedStrLen + 32
            val stub = ByteBuffer.allocate(stubSize).order(ByteOrder.LITTLE_ENDIAN)
            // ServerName unique pointer + conformant varying UTF-16LE string
            stub.putInt(0x00020000)
            stub.putInt(charCount)
            stub.putInt(0)
            stub.putInt(charCount)
            stub.put(strBytes)
            repeat(paddedStrLen - strBytes.size) { stub.put(0) }
            // InfoStruct: Level=1, Switch=1, Container ptr, EntriesRead=0, Buffer=NULL
            stub.putInt(1)
            stub.putInt(1)
            stub.putInt(0x00020004)
            stub.putInt(0)
            stub.putInt(0)
            // PreferredMaximumLength = 0xFFFFFFFF
            stub.putInt(-1)
            // ResumeHandle unique pointer -> 0
            stub.putInt(0x00020008)
            stub.putInt(0)

            val stubArr = stub.array()
            val totalLen = 24 + stubArr.size
            val pdu = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
            pdu.put(5).put(0).put(0).put(0x03)   // ver 5.0, REQUEST (0), FIRST|LAST
            pdu.put(0x10).put(0).put(0).put(0)   // NDR LE
            pdu.putShort(totalLen.toShort())     // frag_length
            pdu.putShort(0)                      // auth_length
            pdu.putInt(2)                        // call_id
            pdu.putInt(stubArr.size)             // alloc_hint
            pdu.putShort(0)                      // context_id
            pdu.putShort(15)                     // opnum = 15 (NetrShareEnum)
            pdu.put(stubArr)
            return pdu.array()
        }

        internal fun parseNetrShareEnumLevel1Response(stub: ByteArray): List<String> {
            if (stub.size < 24) return emptyList()
            val buf = ByteBuffer.wrap(stub).order(ByteOrder.LITTLE_ENDIAN)
            val level = buf.int
            val unionSwitch = buf.int
            val containerPtr = buf.int
            if (level != 1 || unionSwitch != 1 || containerPtr == 0) return emptyList()

            val entriesRead = buf.int
            val bufferPtr = buf.int
            if (entriesRead <= 0 || bufferPtr == 0 || buf.remaining() < 4) return emptyList()

            val rawMaxCount = buf.int
            if (rawMaxCount <= 0) return emptyList()
            val maxCount = rawMaxCount.coerceAtMost(entriesRead).coerceAtMost(512)
            if (buf.remaining().toLong() < maxCount.toLong() * 12L) return emptyList()

            data class RawEntry(val namePtr: Int, val type: Int, val remarkPtr: Int)
            val entries = ArrayList<RawEntry>(maxCount)
            repeat(maxCount) {
                entries.add(RawEntry(buf.int, buf.int, buf.int))
            }

            fun readNdrUnicodeString(): String {
                if (buf.remaining() < 12) return ""
                val alignedPos = (buf.position() + 3) and 3.inv()
                if (alignedPos > buf.limit() - 12) return ""
                buf.position(alignedPos)
                val maxChars = buf.int
                val offset = buf.int
                val actualChars = buf.int
                if (maxChars < 0 || offset < 0 || actualChars <= 0) return ""
                val byteCountLong = actualChars.toLong() * 2L
                if (byteCountLong > buf.remaining().toLong()) return ""
                val bytes = ByteArray(byteCountLong.toInt())
                buf.get(bytes)
                val nextAligned = (buf.position() + 3) and 3.inv()
                if (nextAligned <= buf.limit()) buf.position(nextAligned)
                return String(bytes, StandardCharsets.UTF_16LE).trimEnd('\u0000')
            }

            val result = mutableListOf<String>()
            for (e in entries) {
                val shareName = if (e.namePtr != 0) readNdrUnicodeString() else ""
                if (e.remarkPtr != 0) readNdrUnicodeString()
                val baseType = e.type and 0x0FFFFFFF
                // STYPE_DISKTREE == 0; exclude hidden/admin shares ending with '$' (IPC$, ADMIN$, C$, etc.)
                if (baseType == 0 && shareName.isNotBlank() && !shareName.endsWith("$")) {
                    result.add(shareName)
                }
            }
            return result
        }
    }
}
