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
        @Volatile var lastUsedMs: Long = System.currentTimeMillis()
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
            // Evict idle connections (> 90s)
            val staleKeys = smbPool.entries.filter { now - it.value.lastUsedMs > 90_000L }.map { it.key }
            staleKeys.forEach { k -> smbPool.remove(k)?.closeQuietly() }

            val existing = smbPool[poolKey]
            if (existing != null && existing.signature == sig && existing.isHealthy()) {
                existing.lastUsedMs = now
                return existing
            }
            existing?.closeQuietly()
            smbPool.remove(poolKey)

            val cfg = SmbConfig.builder()
                .withTimeout(20, TimeUnit.SECONDS)
                .withSoTimeout(30, TimeUnit.SECONDS)
                .withMultiProtocolNegotiate(true)
                .build()
            val cleanHost = parseHostInput(location.host, NetworkProtocol.SMB).host
            val client = SMBClient(cfg)
            try {
                val conn = client.connect(cleanHost, location.port)
                val session = authenticateSmbSession(conn, location)
                val pooled = PooledSmbConnection(sig, client, conn, session, lastUsedMs = now)
                smbPool[poolKey] = pooled
                return pooled
            } catch (e: Throwable) {
                runCatching { client.close() }
                throw e
            }
        }
    }

    private val defaultHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun httpClientFor(location: NetworkLocation): OkHttpClient {
        if (!location.acceptSelfSigned) return defaultHttpClient
        val trustAll = trustAllManager()
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        }
        return defaultHttpClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    private fun trustAllManager(): X509TrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    suspend fun listRemoteDirectory(
        location: NetworkLocation,
        remotePath: String = location.basePath
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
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
        runCatching {
            destinationFile.parentFile?.mkdirs()
            when (location.protocol) {
                NetworkProtocol.SMB -> downloadSmbFile(location, remotePath, destinationFile)
                NetworkProtocol.SFTP -> downloadSftpFile(location, remotePath, destinationFile)
                NetworkProtocol.FTP, NetworkProtocol.FTPS -> downloadFtpFile(location, remotePath, destinationFile)
                NetworkProtocol.WEBDAV -> downloadWebDavFile(location, remotePath, destinationFile)
                NetworkProtocol.SAF_CLOUD -> error("Operación no soportada para SAF")
            }
            destinationFile
        }
    }

    suspend fun uploadRemoteFile(
        location: NetworkLocation,
        remoteDir: String,
        localFile: File
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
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
        runCatching {
            val full = joinRemotePath(parentRemotePath, folderName)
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
        runCatching {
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
            if (cleanOld == newRemotePath) return@runCatching newRemotePath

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
        runCatching {
            if (!targetParentDir.exists()) targetParentDir.mkdirs()
            if (!item.isDirectory) {
                coroutineContext.ensureActive()
                onItemProgress(item.name)
                val destFile = FileUtils.uniqueTargetFile(targetParentDir, item.name)
                downloadRemoteFile(location, item.path, destFile).getOrThrow()
                return@runCatching 1
            }

            val rootLocalDir = FileUtils.uniqueTargetFile(targetParentDir, item.name).apply { mkdirs() }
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
                        val subLocal = File(localDir, child.name).apply { mkdirs() }
                        queue.add(child.path to subLocal)
                    } else {
                        val dst = FileUtils.uniqueTargetFile(localDir, child.name)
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
        runCatching {
            check(localFile.exists()) { "El archivo local ya no existe" }
            if (localFile.isFile) {
                coroutineContext.ensureActive()
                onItemProgress(localFile.name)
                uploadRemoteFile(location, remoteParentDir, localFile).getOrThrow()
                return@runCatching 1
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
            (1..254).chunked(32).flatMap { batch ->
                batch.map { hostIdx ->
                    async(Dispatchers.IO) {
                        val ip = "$prefix.$hostIdx"
                        if (ip == localIp) return@async null
                        val openPorts = mutableListOf<Int>()
                        for (port in portsToProbe) {
                            val open = runCatching {
                                Socket().use { s ->
                                    s.connect(InetSocketAddress(ip, port), 180)
                                }
                                true
                            }.getOrDefault(false)
                            if (open) openPorts.add(port)
                        }
                        if (openPorts.isEmpty()) return@async null
                        val hostName = runCatching {
                            InetAddress.getByName(ip).hostName
                        }.getOrDefault(ip)
                        DiscoveredHost(ip, hostName, openPorts)
                    }
                }.awaitAll().filterNotNull()
            }
        }
    }

    // ---- Real SMB2 / SMB3 Client (SMBJ) + Automatic Share Enumeration via IPC$/srvsvc ----

    private fun resolveSmbShareAndRelPath(location: NetworkLocation, remotePath: String): Pair<String, String> {
        val cleanRemote = remotePath.replace('\\', '/').trim('/')
        if (cleanRemote.isNotEmpty()) {
            val firstSegment = cleanRemote.substringBefore('/')
            val rest = cleanRemote.substringAfter('/', "")
            // If location has a fixed shareName and remotePath doesn't start with it, treat remotePath as inside shareName
            val configuredShare = location.shareName.trim('/')
            return if (configuredShare.isNotEmpty() && !firstSegment.equals(configuredShare, ignoreCase = true)) {
                configuredShare to cleanRemote.replace('/', '\\')
            } else {
                firstSegment to rest.replace('/', '\\')
            }
        }
        val fallbackShare = location.shareName.trim('/').ifEmpty {
            location.basePath.replace('\\', '/').trim('/').substringBefore('/')
        }
        val baseRest = location.basePath.replace('\\', '/').trim('/').substringAfter('/', "")
        return fallbackShare to baseRest.replace('/', '\\')
    }

    private fun authenticateSmbSession(conn: Connection, location: NetworkLocation): Session {
        return if (location.anonymous || location.username.isBlank()) {
            runCatching { conn.authenticate(AuthenticationContext.anonymous()) }
                .recoverCatching { conn.authenticate(AuthenticationContext.guest()) }
                .getOrThrow()
        } else {
            conn.authenticate(
                AuthenticationContext(
                    location.username,
                    location.password.toCharArray(),
                    location.domain.ifBlank { null }
                )
            )
        }
    }

    private fun <T> withSmbSession(location: NetworkLocation, block: (Session) -> T): T {
        val poolKey = location.id.ifBlank { "${location.host}:${location.port}" }
        return try {
            val pooled = getOrCreatePooledSmb(location)
            block(pooled.session)
        } catch (firstErr: Throwable) {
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
                connected as? DiskShare ?: error("El recurso '$name' no es una carpeta compartida")
            }
            if (!share.isConnected) {
                pooled.shares.remove(shareName)
                runCatching { share.close() }
                val reopened = pooled.session.connectShare(shareName) as? DiskShare
                    ?: error("El recurso '$shareName' no es una carpeta compartida")
                pooled.shares[shareName] = reopened
                return block(reopened)
            }
            pooled.lastUsedMs = System.currentTimeMillis()
            return block(share)
        }
        return try {
            execute()
        } catch (_: Throwable) {
            invalidateSmbPool(poolKey)
            execute()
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
        val share = pooled.shares.computeIfAbsent(shareName) { name ->
            pooled.session.connectShare(name) as? DiskShare
                ?: error("El recurso '$name' no es una carpeta compartida")
        }
        val smbFile = share.openFile(
            smbRel,
            EnumSet.of(AccessMask.GENERIC_READ),
            null,
            SMB2ShareAccess.ALL,
            SMB2CreateDisposition.FILE_OPEN,
            null
        )
        val totalLen = runCatching { smbFile.fileInformation.standardInformation.endOfFile }.getOrDefault(-1L)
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
                return readCount
            }

            override fun close() {
                runCatching { smbFile.close() }
            }
        }
        return RemoteSeekableStream(stream, totalLen) { runCatching { smbFile.close() } }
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
            while (remaining > 0L) {
                val skipped = rawStream.skip(remaining)
                if (skipped <= 0L) break
                remaining -= skipped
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
        session.connect(12_000)
        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(12_000)
        val totalLen = runCatching { channel.stat(remotePath).size }.getOrDefault(-1L)
        val stream = channel.get(remotePath, null, offsetBytes.coerceAtLeast(0L))
        return RemoteSeekableStream(stream, totalLen) {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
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
        try {
            if (useTls && location.ftpsImplicit) ftpSession.wrapImplicitTls(cleanHost, location.port)
            check(ftpSession.readReply().startsWith("2")) { "Error al conectar FTP" }
            if (useTls && !location.ftpsImplicit) ftpSession.upgradeToTls(cleanHost, location.port)
            else if (useTls && location.ftpsImplicit) {
                ftpSession.sendCommand("PBSZ 0"); ftpSession.sendCommand("PROT P")
            }
            val user = if (location.anonymous) "anonymous" else location.username.ifBlank { "anonymous" }
            val pass = if (location.anonymous) "librecx@local" else location.password
            val userReply = ftpSession.sendCommand("USER $user")
            if (userReply.startsWith("331")) check(ftpSession.sendCommand("PASS $pass").startsWith("2"))
            ftpSession.sendCommand("TYPE I")
            val sizeReply = ftpSession.sendCommand("SIZE $remotePath")
            val totalLen = if (sizeReply.startsWith("213 ")) sizeReply.substring(4).trim().toLongOrNull() ?: -1L else -1L
            val (dataHost, dataPort) = ftpSession.enterPassiveMode(cleanHost)
            val dataSocket = ftpSession.openDataSocket(dataHost, dataPort)
            if (offsetBytes > 0L) ftpSession.sendCommand("REST $offsetBytes")
            val retrReply = ftpSession.sendCommand("RETR $remotePath")
            check(retrReply.startsWith("1") || retrReply.startsWith("2")) { "Error RETR FTP: $retrReply" }
            return RemoteSeekableStream(dataSocket.getInputStream(), totalLen) {
                runCatching { dataSocket.close() }
                runCatching { ftpSession.close() }
            }
        } catch (e: Throwable) {
            runCatching { ftpSession.close() }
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
        return withSmbSession(location) { session ->
            val ipc = session.connectShare("IPC$") as? PipeShare
                ?: error("El servidor no expone IPC$ para listar carpetas compartidas. Especifica host/carpeta.")
            ipc.use { pipeShare ->
                val pipe = pipeShare.open(
                    "srvsvc",
                    SMB2ImpersonationLevel.Impersonation,
                    EnumSet.of(AccessMask.GENERIC_READ, AccessMask.GENERIC_WRITE),
                    null,
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OPEN,
                    null
                )
                pipe.use { namedPipe ->
                    // 1. DCE/RPC Bind to srvsvc v3.0
                    val bindReq = buildSrvSvcBindPdu()
                    val bindResp = ByteArray(4096)
                    val bindRead = namedPipe.transact(bindReq, bindResp)
                    check(bindRead >= 24 && bindResp[2].toInt() == 12) {
                        "No se pudo enlazar con el servicio de recursos compartidos SMB (srvsvc)"
                    }

                    // 2. DCE/RPC Request: NetrShareEnum (opnum 15, level 1)
                    val enumReq = buildNetrShareEnumRequestPdu(cleanHost)
                    namedPipe.write(enumReq)

                    // 3. Assemble potentially multi-fragment DCE/RPC Response PDUs
                    val stubOut = ByteArrayOutputStream()
                    val chunkBuf = ByteArray(16_384)
                    var lastFrag = false
                    var guard = 0
                    while (!lastFrag && guard++ < 32) {
                        val n = namedPipe.read(chunkBuf)
                        if (n < 24) break
                        val ptype = chunkBuf[2].toInt() and 0xFF
                        val flags = chunkBuf[3].toInt() and 0xFF
                        val fragLen = ((chunkBuf[8].toInt() and 0xFF) or ((chunkBuf[9].toInt() and 0xFF) shl 8)).coerceAtMost(n)
                        val authLen = (chunkBuf[10].toInt() and 0xFF) or ((chunkBuf[11].toInt() and 0xFF) shl 8)
                        check(ptype == 2) { "El servidor SMB rechazó la enumeración de recursos (PDU $ptype)" }
                        val payloadEnd = (fragLen - authLen).coerceIn(24, n)
                        if (payloadEnd > 24) {
                            stubOut.write(chunkBuf, 24, payloadEnd - 24)
                        }
                        lastFrag = (flags and 0x02) != 0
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
                    }.sortedBy { it.name.lowercase() }
                }
            }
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
        session.connect(12_000)
        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(12_000)
        return try {
            block(channel)
        } finally {
            runCatching { channel.disconnect() }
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
                val isDir = entry.attrs.isDir
                val fullPath = joinRemotePath(dirPath, name)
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

        private fun createSslContext(): SSLContext {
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
            return ctx
        }

        fun wrapImplicitTls(host: String, port: Int) {
            val sslSocket = createSslContext().socketFactory.createSocket(socket, host, port, true) as SSLSocket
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

        fun openDataSocket(host: String, port: Int): Socket {
            val raw = Socket()
            raw.connect(InetSocketAddress(host, port), 10_000)
            raw.soTimeout = 25_000
            if (!useTls) return raw
            val ssl = createSslContext().socketFactory.createSocket(raw, host, port, true) as SSLSocket
            ssl.startHandshake()
            return ssl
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
            val (dataHost, dataPort) = enterPassiveMode(cleanHost)
            val dataSocket = openDataSocket(dataHost, dataPort)

            val listReply = sendCommand("LIST")
            check(listReply.startsWith("1") || listReply.startsWith("2")) { "Error en LIST: $listReply" }

            val lines = dataSocket.use { ds ->
                BufferedReader(InputStreamReader(ds.getInputStream(), charset)).readLines()
            }
            if (listReply.startsWith("1")) readReply()

            lines.mapNotNull { line -> parseUnixListLine(normalizedPath, line) }
                .sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    private fun parseUnixListLine(parentPath: String, line: String): FileItem? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("total ")) return null
        val parts = trimmed.split(WHITESPACE_REGEX, limit = 9)
        if (parts.size < 9) return null
        val perms = parts[0]
        val isDir = perms.startsWith("d")
        val size = parts[4].toLongOrNull() ?: 0L
        val name = parts[8]
        if (name == "." || name == "..") return null
        val fullPath = joinRemotePath(parentPath, name)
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

    private fun downloadFtpFile(location: NetworkLocation, remotePath: String, destination: File) {
        val cleanHost = parseHostInput(location.host, location.protocol).host
        withFtpSession(location) {
            val (dataHost, dataPort) = enterPassiveMode(cleanHost)
            val dataSocket = openDataSocket(dataHost, dataPort)
            val retrReply = sendCommand("RETR $remotePath")
            check(retrReply.startsWith("1") || retrReply.startsWith("2")) { "Error al descargar: $retrReply" }
            dataSocket.use { ds ->
                FileOutputStream(destination).use { fos -> ds.getInputStream().copyTo(fos) }
            }
            if (retrReply.startsWith("1")) readReply()
        }
    }

    private fun uploadFtpFile(location: NetworkLocation, remoteDir: String, localFile: File) {
        val targetPath = joinRemotePath(remoteDir, localFile.name)
        val cleanHost = parseHostInput(location.host, location.protocol).host
        withFtpSession(location) {
            val (dataHost, dataPort) = enterPassiveMode(cleanHost)
            val dataSocket = openDataSocket(dataHost, dataPort)
            val storReply = sendCommand("STOR $targetPath")
            check(storReply.startsWith("1") || storReply.startsWith("2")) { "Error al subir: $storReply" }
            dataSocket.use { ds ->
                FileInputStream(localFile).use { fis ->
                    fis.copyTo(ds.getOutputStream())
                    ds.getOutputStream().flush()
                }
            }
            if (storReply.startsWith("1")) readReply()
        }
    }

    // ---- OkHttp WebDAV Client ----

    private fun buildWebDavUrl(location: NetworkLocation, remotePath: String): String {
        val scheme = if (location.useHttps) "https" else "http"
        val cleanHost = location.host.removePrefix("http://").removePrefix("https://").trimEnd('/')
        val hostOnly = cleanHost.substringBefore('/')
        val hostInlinePath = if ('/' in cleanHost) "/${cleanHost.substringAfter('/')}" else ""
        val portPart = when {
            location.useHttps && location.port == 443 -> ""
            !location.useHttps && location.port == 80 -> ""
            location.port > 0 -> ":${location.port}"
            else -> ""
        }
        val cleanPath = if (remotePath.startsWith("/")) remotePath else "/$remotePath"
        val finalPath = if (hostInlinePath.isNotEmpty() && !cleanPath.startsWith(hostInlinePath)) {
            joinRemotePath(hostInlinePath, cleanPath)
        } else {
            cleanPath
        }
        return "$scheme://$hostOnly$portPart$finalPath"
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

            val rawPathOnly = runCatching {
                if (href.startsWith("http://", true) || href.startsWith("https://", true)) {
                    java.net.URI(href).rawPath ?: href
                } else href
            }.getOrDefault(href)
            val decodedPath = runCatching {
                URLDecoder.decode(rawPathOnly, StandardCharsets.UTF_8.name())
            }.getOrDefault(rawPathOnly).trimEnd('/')

            val isSelf = when {
                decodedPath == normalizedCurrent -> true
                !skippedSelf && normalizedCurrent.isNotEmpty() && isCollection && decodedPath.endsWith(normalizedCurrent) -> true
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
                            lastModified = 0L,
                            mimeType = contentType.ifBlank { FileUtils.guessMimeType(name, isCollection) },
                            category = FileUtils.classifyFile(name, isCollection),
                            isRemote = true,
                            formattedSize = if (isCollection) "" else FileUtils.formatSize(sz)
                        )
                    )
                }
            }
        }
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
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
        val mime = FileUtils.guessMimeType(localFile.name, false).toMediaType()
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

        private fun buildSrvSvcBindPdu(): ByteArray {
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

        private fun buildNetrShareEnumRequestPdu(host: String): ByteArray {
            val serverUnc = "\\\\$host\u0000"
            val strBytes = serverUnc.toByteArray(StandardCharsets.UTF_16LE)
            val charCount = serverUnc.length
            val paddedStrLen = (strBytes.size + 3) and 3.inv()

            val stubSize = 4 + 12 + paddedStrLen + 28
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
