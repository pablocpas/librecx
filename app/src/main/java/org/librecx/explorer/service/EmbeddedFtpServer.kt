package org.librecx.explorer.service

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight, standards-compliant RFC 959 Wi-Fi FTP server for CX-style "Access from PC".
 * Supports PASV mode, UTF-8, anonymous or credential login, read-only toggle, and chroot safety.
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
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null

    val actualPort: Int
        get() = serverSocket?.localPort ?: port

    val isRunning: Boolean
        get() = running.get()

    fun start() {
        if (running.getAndSet(true)) return
        val ss = if (bindAddress != null) {
            ServerSocket(port, 50, bindAddress)
        } else {
            ServerSocket(port)
        }
        serverSocket = ss
        val pool = Executors.newCachedThreadPool()
        executor = pool
        pool.execute {
            while (running.get() && !ss.isClosed) {
                try {
                    val client = ss.accept()
                    pool.execute { handleClient(client) }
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
        executor?.shutdownNow()
        executor = null
        activeConnections.set(0)
        onConnectionCountChanged(0)
    }

    private fun handleClient(socket: Socket) {
        val count = activeConnections.incrementAndGet()
        onConnectionCountChanged(count)
        var dataServerSocket: ServerSocket? = null
        try {
            socket.soTimeout = 120_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)

            fun send(code: Int, message: String) {
                writer.print("$code $message\r\n")
                writer.flush()
            }

            var currentDir = rootDir.canonicalFile
            var pendingUser: String? = null
            var authenticated = false
            var renameFrom: File? = null
            var restartOffset = 0L

            send(220, "LibreCX FTP Server Ready")

            while (running.get() && !socket.isClosed) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                val spaceIdx = trimmed.indexOf(' ')
                val cmd = (if (spaceIdx == -1) trimmed else trimmed.substring(0, spaceIdx)).uppercase(Locale.ROOT)
                val arg = if (spaceIdx == -1) "" else trimmed.substring(spaceIdx + 1)

                when (cmd) {
                    "USER" -> {
                        pendingUser = arg
                        if (anonymous && (arg.equals("anonymous", true) || arg.equals("ftp", true) || arg.isBlank())) {
                            authenticated = true
                            send(230, "Anonymous login ok")
                        } else {
                            send(331, "Password required for $arg")
                        }
                    }

                    "PASS" -> {
                        if (anonymous || (pendingUser == username && arg == password)) {
                            authenticated = true
                            send(230, "User logged in")
                        } else {
                            send(530, "Login incorrect")
                        }
                    }

                    "SYST" -> send(215, "UNIX Type: L8")
                    "FEAT" -> {
                        writer.print("211-Features:\r\n UTF8\r\n SIZE\r\n PASV\r\n REST STREAM\r\n211 End\r\n")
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
                            send(257, "\"${virtualPath(currentDir)}\" is current directory")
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
                            runCatching { dataServerSocket?.close() }
                            val ds = ServerSocket(0, 1, socket.localAddress)
                            dataServerSocket = ds
                            val ipBytes = socket.localAddress.address
                            val p = ds.localPort
                            val p1 = p / 256
                            val p2 = p % 256
                            val hostStr = ipBytes.joinToString(",") { (it.toInt() and 0xFF).toString() }
                            send(227, "Entering Passive Mode ($hostStr,$p1,$p2)")
                        }
                    }

                    "LIST", "NLST" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val target = if (arg.isBlank() || arg.startsWith("-")) currentDir else resolveSafe(currentDir, arg)
                            val ds = dataServerSocket
                            if (ds == null) {
                                send(425, "Use PASV first")
                            } else if (target == null || !target.exists()) {
                                send(550, "Directory not found")
                            } else {
                                send(150, "Opening data connection")
                                try {
                                    ds.soTimeout = 15_000
                                    ds.accept().use { dataSocket ->
                                        val out = OutputStreamWriter(dataSocket.getOutputStream(), StandardCharsets.UTF_8)
                                        val files = if (target.isDirectory) target.listFiles().orEmpty() else arrayOf(target)
                                        val sdf = SimpleDateFormat("MMM dd HH:mm", Locale.US)
                                        for (f in files.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name })) {
                                            if (cmd == "NLST") {
                                                out.write("${f.name}\r\n")
                                            } else {
                                                val perms = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                                                val size = if (f.isDirectory) 0L else f.length()
                                                val dateStr = sdf.format(Date(f.lastModified()))
                                                out.write("$perms 1 owner group $size $dateStr ${f.name}\r\n")
                                            }
                                        }
                                        out.flush()
                                    }
                                    send(226, "Transfer complete")
                                } catch (e: Exception) {
                                    send(426, "Data connection error: ${e.message}")
                                } finally {
                                    runCatching { ds.close() }
                                    dataServerSocket = null
                                }
                            }
                        }
                    }

                    "SIZE" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else {
                            val target = resolveSafe(currentDir, arg)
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
                            val target = resolveSafe(currentDir, arg)
                            val ds = dataServerSocket
                            val offsetToUse = restartOffset
                            restartOffset = 0L
                            if (ds == null) {
                                send(425, "Use PASV first")
                            } else if (target == null || !target.exists() || !target.isFile) {
                                send(550, "File not found")
                            } else {
                                send(150, "Opening binary data connection for ${target.name}")
                                try {
                                    ds.soTimeout = 15_000
                                    ds.accept().use { dataSocket ->
                                        BufferedInputStream(FileInputStream(target)).use { fis ->
                                            if (offsetToUse > 0L) {
                                                var toSkip = offsetToUse
                                                while (toSkip > 0L) {
                                                    val skipped = fis.skip(toSkip)
                                                    if (skipped <= 0L) break
                                                    toSkip -= skipped
                                                }
                                            }
                                            fis.copyTo(dataSocket.getOutputStream())
                                            dataSocket.getOutputStream().flush()
                                        }
                                    }
                                    send(226, "Transfer complete")
                                } catch (e: Exception) {
                                    send(426, "Transfer aborted: ${e.message}")
                                } finally {
                                    runCatching { ds.close() }
                                    dataServerSocket = null
                                }
                            }
                        }
                    }

                    "STOR" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Server is in read-only mode")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            val ds = dataServerSocket
                            if (ds == null) {
                                send(425, "Use PASV first")
                            } else if (target == null) {
                                send(550, "Invalid destination path")
                            } else {
                                send(150, "Ready to receive ${target.name}")
                                try {
                                    ds.soTimeout = 15_000
                                    target.parentFile?.mkdirs()
                                    ds.accept().use { dataSocket ->
                                        BufferedOutputStream(FileOutputStream(target)).use { fos ->
                                            dataSocket.getInputStream().copyTo(fos)
                                            fos.flush()
                                        }
                                    }
                                    send(226, "Transfer complete")
                                } catch (e: Exception) {
                                    send(426, "Upload failed: ${e.message}")
                                } finally {
                                    runCatching { ds.close() }
                                    dataServerSocket = null
                                }
                            }
                        }
                    }

                    "MKD", "XMKD" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.mkdirs()) {
                                send(257, "\"${virtualPath(target)}\" created")
                            } else {
                                send(550, "Could not create directory")
                            }
                        }
                    }

                    "DELE", "RMD", "XRMD" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.exists() && target != rootDir.canonicalFile) {
                                val deleted = if (target.isDirectory) target.deleteRecursively() else target.delete()
                                if (deleted) send(250, "Deleted") else send(550, "Delete failed")
                            } else {
                                send(550, "Target not found")
                            }
                        }
                    }

                    "RNFR" -> {
                        if (!authenticated) {
                            send(530, "Not logged in")
                        } else if (readOnly) {
                            send(550, "Read-only mode")
                        } else {
                            val target = resolveSafe(currentDir, arg)
                            if (target != null && target.exists()) {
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
            runCatching { dataServerSocket?.close() }
            runCatching { socket.close() }
            val count = activeConnections.decrementAndGet().coerceAtLeast(0)
            onConnectionCountChanged(count)
        }
    }

    private fun isInsideRoot(file: File): Boolean {
        val rootPath = rootDir.canonicalPath
        val targetPath = file.canonicalPath
        return targetPath == rootPath || targetPath.startsWith(rootPath + File.separator)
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
        val rootPath = rootDir.canonicalPath
        val rel = dir.canonicalPath.removePrefix(rootPath).replace(File.separatorChar, '/')
        return if (rel.isEmpty()) "/" else if (rel.startsWith("/")) rel else "/$rel"
    }

    companion object {
        fun getLocalIpv4Address(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return@runCatching addr.hostAddress ?: "127.0.0.1"
                        }
                    }
                }
                "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }
    }
}
