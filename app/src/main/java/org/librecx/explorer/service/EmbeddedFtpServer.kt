package org.librecx.explorer.service

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight, standards-compliant RFC 959 Wi-Fi FTP server for CX-style "Access from PC".
 * Supports PASV/EPSV mode, UTF-8, anonymous or credential login, read-only toggle, peer-IP check, and chroot safety.
 */
class EmbeddedFtpServer(
    private val rootDir: File,
    private val port: Int = 2121,
    private val anonymous: Boolean = true,
    private val username: String = "librecx",
    private val password: String = "1234",
    private val readOnly: Boolean = false,
    private val bindAddress: InetAddress? = null,
    private val onConnectionCountChanged: (Int) -> Unit = {}
) {
    private val running = AtomicBoolean(false)
    private val activeConnections = AtomicInteger(0)
    private val activeCloseables = ConcurrentHashMap.newKeySet<Closeable>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var executor: ExecutorService? = null

    val actualPort: Int
        get() = serverSocket?.localPort ?: port

    val isRunning: Boolean
        get() = running.get()

    fun start() {
        if (running.getAndSet(true)) return
        val ss = try {
            if (bindAddress != null) ServerSocket(port, 50, bindAddress) else ServerSocket(port)
        } catch (t: Throwable) {
            running.set(false)
            throw t
        }
        serverSocket = ss
        val pool = ThreadPoolExecutor(
            2,
            MAX_WORKERS,
            60L,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(32),
            ThreadPoolExecutor.AbortPolicy()
        )
        executor = pool
        pool.execute {
            while (running.get() && !ss.isClosed) {
                try {
                    val client = ss.accept()
                    try {
                        pool.execute { handleClient(client) }
                    } catch (_: Exception) {
                        runCatching { client.close() }
                    }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeCloseables.forEach { c -> runCatching { c.close() } }
        activeCloseables.clear()
        executor?.shutdownNow()
        executor = null
        activeConnections.set(0)
        onConnectionCountChanged(0)
    }

    private fun readBoundedLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString(StandardCharsets.UTF_8.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                if (baos.size() >= MAX_CMD_LINE_BYTES) return null
                baos.write(b)
            }
        }
        return baos.toString(StandardCharsets.UTF_8.name())
    }

    private fun acceptFromPeer(ds: ServerSocket, expectedPeer: InetAddress): Socket {
        ds.soTimeout = 15_000
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (true) {
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()).coerceAtLeast(1L).toInt()
            ds.soTimeout = remainingMs
            val candidate = ds.accept()
            if (candidate.inetAddress == expectedPeer) {
                candidate.soTimeout = 30_000
                return candidate
            }
            // Reject PASV hijacking attempts from other LAN peers
            runCatching { candidate.close() }
        }
    }

    private fun handleClient(socket: Socket) {
        activeCloseables.add(socket)
        val count = activeConnections.incrementAndGet()
        if (running.get()) onConnectionCountChanged(count)
        var dataServerSocket: ServerSocket? = null
        fun closeDataServer() {
            dataServerSocket?.let { ds ->
                activeCloseables.remove(ds)
                runCatching { ds.close() }
            }
            dataServerSocket = null
        }
        try {
            socket.soTimeout = 120_000
            val input = BufferedInputStream(socket.getInputStream())
            val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)

            fun send(code: Int, message: String) {
                writer.print("$code $message\r\n")
                writer.flush()
            }

            var currentDir = rootDir.canonicalFile
            var pendingUser: String? = null
            var authenticated = false
            var failedAttempts = 0
            var renameFrom: File? = null
            var restartOffset = 0L

            send(220, "LibreCX FTP Server Ready")

            while (running.get() && !socket.isClosed) {
                val line = readBoundedLine(input) ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val spaceIdx = trimmed.indexOf(' ')
                val cmd = (if (spaceIdx == -1) trimmed else trimmed.substring(0, spaceIdx)).uppercase(Locale.ROOT)
                val arg = if (spaceIdx == -1) "" else trimmed.substring(spaceIdx + 1)

                when (cmd) {
                    "USER" -> {
                        // Reset auth state on every new USER command
                        authenticated = false
                        renameFrom = null
                        pendingUser = arg
                        if (anonymous && (arg.equals("anonymous", true) || arg.equals("ftp", true) || arg.isBlank())) {
                            authenticated = true
                            send(230, "Anonymous login ok")
                        } else {
                            send(331, "Password required for $arg")
                        }
                    }

                    "PASS" -> {
                        if (pendingUser == null && !anonymous) {
                            send(503, "Login with USER first")
                        } else {
                            val userOk = pendingUser != null && MessageDigest.isEqual(
                                pendingUser.toByteArray(StandardCharsets.UTF_8),
                                username.toByteArray(StandardCharsets.UTF_8)
                            )
                            val passOk = MessageDigest.isEqual(
                                arg.toByteArray(StandardCharsets.UTF_8),
                                password.toByteArray(StandardCharsets.UTF_8)
                            )
                            if (anonymous || (userOk && passOk)) {
                                authenticated = true
                                failedAttempts = 0
                                send(230, "User logged in")
                            } else {
                                failedAttempts++
                                send(530, "Login incorrect")
                                if (failedAttempts >= MAX_AUTH_FAILURES) break
                            }
                        }
                    }

                    "SYST" -> send(215, "UNIX Type: L8")
                    "FEAT" -> {
                        writer.print("211-Features:\r\n UTF8\r\n SIZE\r\n PASV\r\n EPSV\r\n REST STREAM\r\n211 End\r\n")
                        writer.flush()
                    }

                    "OPTS" -> send(200, "OPTS accepted")
                    "TYPE" -> send(200, "Type set to $arg")
                    "NOOP" -> send(200, "NOOP ok")
                    "QUIT" -> {
                        send(221, "Goodbye")
                        break
                    }

                    "PWD", "XPWD" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val escaped = virtualPath(currentDir).replace("\"", "\"\"")
                            send(257, "\"$escaped\" is current directory")
                        }
                    }

                    "CWD", "XCWD" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.exists() && target.isDirectory) {
                                currentDir = target
                                send(250, "Directory changed to ${virtualPath(currentDir)}")
                            } else {
                                send(550, "Failed to change directory")
                            }
                        }
                    }

                    "CDUP", "XCUP" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val rootCanonical = rootDir.canonicalFile
                            if (currentDir != rootCanonical) {
                                val parent = currentDir.parentFile?.canonicalFile
                                if (parent != null && isInsideRoot(parent)) {
                                    currentDir = parent
                                }
                            }
                            send(250, "Directory changed to ${virtualPath(currentDir)}")
                        }
                    }

                    "PASV" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val ipBytes = socket.localAddress.address
                            if (ipBytes.size != 4) {
                                send(522, "Network protocol not supported, use EPSV")
                            } else {
                                closeDataServer()
                                val ds = ServerSocket(0, 1, socket.localAddress)
                                dataServerSocket = ds
                                activeCloseables.add(ds)
                                val p = ds.localPort
                                val p1 = p / 256
                                val p2 = p % 256
                                val hostStr = ipBytes.joinToString(",") { (it.toInt() and 0xFF).toString() }
                                send(227, "Entering Passive Mode ($hostStr,$p1,$p2)")
                            }
                        }
                    }

                    "EPSV" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            closeDataServer()
                            val ds = ServerSocket(0, 1, socket.localAddress)
                            dataServerSocket = ds
                            activeCloseables.add(ds)
                            send(229, "Entering Extended Passive Mode (|||${ds.localPort}|)")
                        }
                    }

                    "LIST", "NLST" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            // Strip leading RFC/client flags like "-la" while keeping any trailing path
                            val pathArg = if (arg.startsWith("-")) arg.substringAfter(' ', "").trim() else arg
                            val target = if (pathArg.isBlank()) currentDir else resolveSafe(currentDir, pathArg)
                            val ds = dataServerSocket
                            if (ds == null) {
                                send(425, "Use PASV first")
                            } else if (target == null || !target.exists()) {
                                closeDataServer()
                                send(550, "Directory not found")
                            } else {
                                send(150, "Opening data connection")
                                try {
                                    acceptFromPeer(ds, socket.inetAddress).use { dataSocket ->
                                        val out = OutputStreamWriter(dataSocket.getOutputStream(), StandardCharsets.UTF_8)
                                        val files = if (target.isDirectory) target.listFiles().orEmpty() else arrayOf(target)
                                        val sdfRecent = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                        val sdfOld = SimpleDateFormat("MMM dd  yyyy", Locale.US)
                                        val sixMonthsMs = TimeUnit.DAYS.toMillis(180)
                                        val nowMs = System.currentTimeMillis()
                                        for (f in files.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name })) {
                                            if (cmd == "NLST") {
                                                out.write("${f.name}\r\n")
                                            } else {
                                                val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                                                val size = if (f.isDirectory) 0L else f.length()
                                                val mod = f.lastModified()
                                                val dateStr = if (kotlin.math.abs(nowMs - mod) > sixMonthsMs) {
                                                    sdfOld.format(Date(mod))
                                                } else {
                                                    sdfRecent.format(Date(mod))
                                                }
                                                out.write("$perms 1 owner group $size $dateStr ${f.name}\r\n")
                                            }
                                        }
                                        out.flush()
                                    }
                                    send(226, "Transfer complete")
                                } catch (e: Exception) {
                                    send(426, "Data connection error: ${e.message}")
                                } finally {
                                    closeDataServer()
                                }
                            }
                        }
                    }

                    "SIZE" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val target = if (arg.isBlank()) null else resolveSafe(currentDir, arg)
                            if (target != null && target.exists() && target.isFile) {
                                send(213, target.length().toString())
                            } else {
                                send(550, "File not found")
                            }
                        }
                    }

                    "REST" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val off = arg.trim().toLongOrNull()
                            if (off != null && off >= 0L) {
                                restartOffset = off
                                send(350, "Restarting at $off")
                            } else {
                                send(501, "Invalid REST offset")
                            }
                        }
                    }

                    "RETR" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val target = if (arg.isBlank()) null else resolveSafe(currentDir, arg)
                            val ds = dataServerSocket
                            val offsetToUse = restartOffset
                            restartOffset = 0L
                            if (ds == null) {
                                send(425, "Use PASV first")
                            } else if (target == null || !target.exists() || !target.isFile) {
                                closeDataServer()
                                send(550, "File not found")
                            } else {
                                send(150, "Opening binary data connection for ${target.name}")
                                try {
                                    acceptFromPeer(ds, socket.inetAddress).use { dataSocket ->
                                        RandomAccessFile(target, "r").use { raf ->
                                            if (offsetToUse > 0L) {
                                                raf.seek(offsetToUse.coerceAtMost(raf.length()))
                                            }
                                            val out = dataSocket.getOutputStream()
                                            val buf = ByteArray(65_536)
                                            while (true) {
                                                val r = raf.read(buf)
                                                if (r <= 0) break
                                                out.write(buf, 0, r)
                                            }
                                            out.flush()
                                        }
                                    }
                                    send(226, "Transfer complete")
                                } catch (e: Exception) {
                                    send(426, "Transfer aborted: ${e.message}")
                                } finally {
                                    closeDataServer()
                                }
                            }
                        }
                    }

                    "STOR" -> {
                        restartOffset = 0L
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Server is in read-only mode")
                        } else {
                            val target = if (arg.isBlank()) null else resolveSafe(currentDir, arg)
                            val ds = dataServerSocket
                            if (ds == null) {
                                send(425, "Use PASV first")
                            } else if (target == null || target.isDirectory) {
                                closeDataServer()
                                send(550, "Invalid destination path")
                            } else {
                                send(150, "Ready to receive ${target.name}")
                                try {
                                    target.parentFile?.mkdirs()
                                    acceptFromPeer(ds, socket.inetAddress).use { dataSocket ->
                                        BufferedOutputStream(FileOutputStream(target)).use { fos ->
                                            dataSocket.getInputStream().copyTo(fos)
                                            fos.flush()
                                        }
                                    }
                                    send(226, "Transfer complete")
                                } catch (e: Exception) {
                                    send(426, "Upload failed: ${e.message}")
                                } finally {
                                    closeDataServer()
                                }
                            }
                        }
                    }

                    "MKD", "XMKD" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else if (arg.isBlank()) {
                            send(501, "Missing directory name")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.mkdirs()) {
                                val escaped = virtualPath(target).replace("\"", "\"\"")
                                send(257, "\"$escaped\" created")
                            } else {
                                send(550, "Could not create directory")
                            }
                        }
                    }

                    "DELE" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else if (arg.isBlank()) {
                            send(501, "Missing filename")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.exists() && target.isFile) {
                                if (target.delete()) send(250, "Deleted") else send(550, "Delete failed")
                            } else {
                                send(550, "File not found")
                            }
                        }
                    }

                    "RMD", "XRMD" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else if (arg.isBlank()) {
                            send(501, "Missing directory name")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.exists() && target.isDirectory && target != rootDir.canonicalFile) {
                                // RFC 959: RMD only deletes empty directories (never wipes non-empty trees!)
                                if (target.delete()) send(250, "Directory removed") else send(550, "Directory not empty or delete failed")
                            } else {
                                send(550, "Directory not found")
                            }
                        }
                    }

                    "RNFR" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else if (arg.isBlank()) {
                            send(501, "Missing path")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.exists() && target != rootDir.canonicalFile) {
                                renameFrom = target
                                send(350, "Ready for RNTO")
                            } else {
                                send(550, "File not found")
                            }
                        }
                    }

                    "RNTO" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else if (arg.isBlank()) {
                            renameFrom = null
                            send(501, "Missing target path")
                        } else {
                            val src = renameFrom
                            val dst = resolveSafe(currentDir, arg)
                            renameFrom = null
                            if (src != null && dst != null && src.renameTo(dst)) {
                                send(250, "Renamed successfully")
                            } else {
                                send(550, "Rename failed")
                            }
                        }
                    }

                    else -> send(502, "Command $cmd not implemented")
                }
            }
        } catch (_: Exception) {
            // Client disconnected or timed out
        } finally {
            closeDataServer()
            activeCloseables.remove(socket)
            runCatching { socket.close() }
            val count = activeConnections.decrementAndGet().coerceAtLeast(0)
            if (running.get()) onConnectionCountChanged(count)
        }
    }

    private fun isInsideRoot(file: File): Boolean {
        val rootPath = rootDir.canonicalPath
        val targetPath = file.canonicalPath
        val prefix = if (rootPath == File.separator) File.separator else rootPath + File.separator
        return targetPath == rootPath || targetPath.startsWith(prefix)
    }

    private fun resolveSafe(currentDir: File, pathArg: String): File? {
        if (pathArg.isBlank()) return currentDir
        val raw = if (pathArg.startsWith("/")) {
            File(rootDir, pathArg.trimStart('/'))
        } else {
            File(currentDir, pathArg)
        }
        val canonical = runCatching { raw.canonicalFile }.getOrNull() ?: return null
        return if (isInsideRoot(canonical)) canonical else null
    }

    private fun virtualPath(dir: File): String {
        val rootPath = rootDir.canonicalPath.trimEnd(File.separatorChar)
        val rel = dir.canonicalPath.removePrefix(rootPath).replace(File.separatorChar, '/')
        return if (rel.isEmpty()) "/" else if (rel.startsWith("/")) rel else "/$rel"
    }

    companion object {
        private const val MAX_WORKERS = 32
        private const val MAX_CMD_LINE_BYTES = 4 * 1024
        private const val MAX_AUTH_FAILURES = 5

        fun getLocalIpv4Address(): String {
            return runCatching {
                val candidates = mutableListOf<Pair<Int, String>>()
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val name = iface.name.lowercase(Locale.ROOT)
                    val priority = when {
                        name.startsWith("wlan") || name.startsWith("wifi") -> 0
                        name.startsWith("eth") || name.startsWith("en") -> 1
                        name.startsWith("ap") || name.startsWith("swlan") -> 2
                        name.startsWith("tun") || name.startsWith("rmnet") || name.startsWith("ccmni") -> 4
                        else -> 3
                    }
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            addr.hostAddress?.let { ip -> candidates.add(priority to ip) }
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second ?: "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }
    }
}
