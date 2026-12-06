package org.librecx.explorer.service

import org.librecx.explorer.data.repository.FileUtils
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ultra-lightweight pure-Kotlin HTTP/1.1 Web File Server (zero external dependencies):
 * - Responsive modern HTML5 directory browser with breadcrumbs
 * - Full HTTP Range (206 Partial Content, including suffix ranges) streaming
 * - Direct browser file upload with atomic temp-file writes, CSRF protection, and chroot safety
 * - Optional HTTP Basic Auth, CSP/nosniff XSS hardening, and bounded threads/headers
 */
class EmbeddedHttpServer(
    private val rootDir: File,
    private val port: Int = 8080,
    private val anonymous: Boolean = true,
    private val username: String = "librecx",
    private val password: String = "1234",
    private val readOnly: Boolean = false,
    private val bindAddress: InetAddress? = null,
    private val onConnectionCountChanged: (Int) -> Unit = {}
) {
    private companion object {
        const val MAX_LINE_BYTES = 8 * 1024
        const val MAX_HEADERS = 64
        const val MAX_WORKERS = 32
    }

    private val running = AtomicBoolean(false)
    private val activeConnections = AtomicInteger(0)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()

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
            LinkedBlockingQueue(64),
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
        activeSockets.forEach { sock -> runCatching { sock.close() } }
        activeSockets.clear()
        executor?.shutdownNow()
        executor = null
        activeConnections.set(0)
        onConnectionCountChanged(0)
    }

    private fun handleClient(socket: Socket) {
        activeSockets.add(socket)
        val count = activeConnections.incrementAndGet()
        if (running.get()) onConnectionCountChanged(count)
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.ROOT)
            val rawTarget = parts[1]

            val headers = HashMap<String, String>()
            var headerCount = 0
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                headerCount++
                if (headerCount > MAX_HEADERS) {
                    sendText(output, 431, "Request Header Fields Too Large", "Too many headers")
                    return
                }
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase(Locale.ROOT)] = line.substring(colon + 1).trim()
                }
            }

            if (!anonymous && !isAuthorized(headers["authorization"])) {
                sendAuthRequired(output)
                return
            }

            val rawPath = rawTarget.substringBefore('?')
            val query = rawTarget.substringAfter('?', "")
            val decodedPath = percentDecodePath(rawPath)

            when (method) {
                "GET", "HEAD" -> {
                    val target = resolveSafe(decodedPath)
                    if (target == null || !target.exists()) {
                        sendText(output, 404, "Not Found", "Not Found")
                    } else if (target.isDirectory) {
                        val html = renderDirectoryHtml(target)
                        sendHtml(output, html, headOnly = method == "HEAD")
                    } else {
                        serveFile(output, target, headers["range"], headOnly = method == "HEAD")
                    }
                }
                "PUT" -> {
                    if (readOnly) {
                        sendText(output, 403, "Forbidden", "Read-only mode")
                        return
                    }
                    if (!isSameOriginRequest(headers)) {
                        sendText(output, 403, "Forbidden", "Cross-origin request rejected")
                        return
                    }
                    val target = resolveSafe(decodedPath)
                    if (target == null || target.isDirectory) {
                        sendText(output, 400, "Bad Request", "Invalid upload path")
                        return
                    }
                    if (headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) {
                        sendText(output, 501, "Not Implemented", "Chunked upload not supported")
                        return
                    }
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                    if (contentLength < 0L) {
                        sendText(output, 411, "Length Required", "Content-Length required")
                        return
                    }
                    target.parentFile?.mkdirs()
                    writeUploadedFileAtomically(input, target, contentLength)
                    sendText(output, 201, "Created", "OK")
                }
                "POST" -> {
                    if (readOnly) {
                        sendText(output, 403, "Forbidden", "Read-only mode")
                        return
                    }
                    if (!isSameOriginRequest(headers)) {
                        sendText(output, 403, "Forbidden", "Cross-origin request rejected")
                        return
                    }
                    if (headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true) {
                        sendText(output, 501, "Not Implemented", "Chunked upload not supported")
                        return
                    }
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                    if (contentLength < 0L) {
                        sendText(output, 411, "Length Required", "Content-Length required")
                        return
                    }
                    val dirParam = query.split('&')
                        .firstOrNull { it.startsWith("dir=") }
                        ?.removePrefix("dir=")
                        ?.let { runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrDefault("/") }
                        ?: "/"
                    val nameParam = query.split('&')
                        .firstOrNull { it.startsWith("name=") }
                        ?.removePrefix("name=")
                        ?.let { runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrDefault("") }
                        ?.substringAfterLast('/')
                        ?.substringAfterLast('\\')
                        ?.filterNot { it.code < 32 || it.code == 127 }
                        ?.trim()
                        .orEmpty()
                    val targetDir = resolveSafe(dirParam)
                    if (targetDir == null || !targetDir.isDirectory ||
                        nameParam.isBlank() || nameParam == "." || nameParam == ".."
                    ) {
                        sendText(output, 400, "Bad Request", "Invalid filename or folder")
                        return
                    }
                    val outFile = FileUtils.uniqueTargetFile(targetDir, nameParam)
                    val outCanon = runCatching { outFile.canonicalPath }.getOrNull()
                    val dirCanon = runCatching { targetDir.canonicalPath }.getOrNull()
                    if (outCanon == null || dirCanon == null || !outCanon.startsWith(dirCanon + File.separator)) {
                        sendText(output, 400, "Bad Request", "Invalid upload destination")
                        return
                    }
                    writeUploadedFileAtomically(input, outFile, contentLength)
                    sendText(output, 200, "OK", "Uploaded: ${outFile.name}")
                }
                else -> sendText(output, 405, "Method Not Allowed", "Method Not Allowed")
            }
        } catch (_: Exception) {
            // Client disconnected, timed out, or sent malformed/oversized request
        } finally {
            activeSockets.remove(socket)
            runCatching { socket.close() }
            val c = activeConnections.decrementAndGet().coerceAtLeast(0)
            if (running.get()) onConnectionCountChanged(c)
        }
    }

    private fun isSameOriginRequest(headers: Map<String, String>): Boolean {
        val secFetchSite = headers["sec-fetch-site"]?.lowercase(Locale.ROOT)
        if (secFetchSite != null && secFetchSite != "same-origin" && secFetchSite != "none") {
            return false
        }
        val origin = headers["origin"]?.trim() ?: return true
        val host = headers["host"]?.trim() ?: return false
        return origin.equals("http://$host", ignoreCase = true) || origin.equals("https://$host", ignoreCase = true)
    }

    private fun writeUploadedFileAtomically(input: InputStream, target: File, contentLength: Long) {
        val parent = target.parentFile ?: rootDir
        val tempFile = File(parent, ".librecx_up_${UUID.randomUUID().toString().take(8)}")
        try {
            FileOutputStream(tempFile).use { fos -> copyFixed(input, fos, contentLength) }
            val moved = runCatching {
                Files.move(tempFile.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                true
            }.getOrDefault(false)
            if (!moved) {
                if (target.exists()) target.delete()
                if (!tempFile.renameTo(target)) {
                    throw EOFException("Failed to finalize uploaded file")
                }
            }
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        if (authHeader.isNullOrBlank() || !authHeader.startsWith("Basic ", ignoreCase = true)) return false
        val decoded = runCatching {
            String(Base64.getDecoder().decode(authHeader.substring(6).trim()), StandardCharsets.UTF_8)
        }.getOrNull() ?: return false
        val expected = "$username:$password".toByteArray(StandardCharsets.UTF_8)
        val actual = decoded.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun sendAuthRequired(output: OutputStream) {
        val resp = "HTTP/1.1 401 Unauthorized\r\n" +
            "WWW-Authenticate: Basic realm=\"LibreCX\"\r\n" +
            "Content-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(resp.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
    }

    private fun sendText(output: OutputStream, code: Int, reason: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val hdr = "HTTP/1.1 $code $reason\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun sendHtml(output: OutputStream, html: String, headOnly: Boolean) {
        val bytes = html.toByteArray(StandardCharsets.UTF_8)
        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
        if (!headOnly) output.write(bytes)
        output.flush()
    }

    private fun serveFile(output: OutputStream, file: File, rangeHeader: String?, headOnly: Boolean) {
        val total = file.length()
        val mime = FileUtils.guessMimeType(file.name, false)
        var start = 0L
        var end = (total - 1L).coerceAtLeast(0L)
        var partial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
            val spec = rangeHeader.substring(6).substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val startStr = spec.substring(0, dash).trim()
                val endStr = spec.substring(dash + 1).trim()
                val s = startStr.toLongOrNull()
                val e = endStr.toLongOrNull()
                if (startStr.isEmpty() && e != null && e > 0L) {
                    // RFC 9110 suffix-byte-range-spec: bytes=-500
                    if (total == 0L) {
                        sendRangeNotSatisfiable(output, total)
                        return
                    }
                    start = (total - e).coerceAtLeast(0L)
                    end = total - 1L
                    partial = true
                } else if (s != null && (endStr.isEmpty() || e != null)) {
                    if (total == 0L || s < 0L || s >= total || (e != null && e < s)) {
                        sendRangeNotSatisfiable(output, total)
                        return
                    }
                    start = s
                    end = (e ?: (total - 1L)).coerceIn(start, total - 1L)
                    partial = true
                }
            }
        }

        val length = if (total == 0L) 0L else (end - start + 1L).coerceAtLeast(0L)
        val statusLine = if (partial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
        val lowerMime = mime.lowercase(Locale.ROOT)
        val ext = file.extension.lowercase(Locale.ROOT)
        val isActiveWebContent = lowerMime.contains("html") || lowerMime.contains("svg") ||
            lowerMime.contains("javascript") || lowerMime.contains("xml") ||
            ext in setOf("html", "htm", "xhtml", "svg", "svgz", "js", "mjs", "xml")
        val headers = buildString {
            append(statusLine).append("\r\n")
            append("Content-Type: ").append(mime).append("\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            if (isActiveWebContent) {
                append("Content-Security-Policy: sandbox\r\n")
                append("Content-Disposition: attachment\r\n")
            }
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: ").append(length).append("\r\n")
            if (partial && total > 0L) {
                append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(total).append("\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (!headOnly && length > 0L) {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                val buf = ByteArray(65_536)
                var remaining = length
                while (remaining > 0L) {
                    val read = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                    if (read <= 0) break
                    output.write(buf, 0, read)
                    remaining -= read
                }
            }
        }
        output.flush()
    }

    private fun sendRangeNotSatisfiable(output: OutputStream, total: Long) {
        val hdr = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
            "Content-Range: bytes */$total\r\n" +
            "Content-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
    }

    private fun virtualPath(dir: File): String {
        val rootPath = rootDir.canonicalPath.trimEnd(File.separatorChar)
        val targetPath = dir.canonicalPath
        val rel = if (targetPath == rootPath) "" else targetPath.removePrefix(rootPath).replace(File.separatorChar, '/')
        return if (rel.isEmpty()) "/" else if (rel.startsWith("/")) rel else "/$rel"
    }

    private fun renderDirectoryHtml(dir: File): String {
        val cleanPath = virtualPath(dir)
        val entries = dir.listFiles().orEmpty()
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })

        val rows = buildString {
            if (cleanPath != "/") {
                val parent = cleanPath.substringBeforeLast('/').ifEmpty { "/" }
                append("<tr><td><a href=\"${encodeHref(parent)}\">⬆ ..</a></td><td>—</td></tr>")
            }
            for (f in entries) {
                val childPath = if (cleanPath == "/") "/${f.name}" else "$cleanPath/${f.name}"
                val icon = if (f.isDirectory) "📁" else "📄"
                val size = if (f.isDirectory) "DIR" else FileUtils.formatSize(f.length())
                append("<tr><td><a href=\"${encodeHref(childPath)}\">$icon ${escapeHtml(f.name)}</a></td><td>$size</td></tr>")
            }
        }

        // Pass directory path via HTML-escaped data attribute (never interpolated into <script>) to prevent XSS!
        val uploadBlock = if (!readOnly) {
            """
            <div class="upload" id="upbox" data-dir="${escapeHtml(cleanPath)}">
              <input type="file" id="f" multiple />
              <button onclick="up()">Upload files</button>
              <span id="st"></span>
            </div>
            <script>
            async function up(){
              const files=document.getElementById('f').files;
              const st=document.getElementById('st');
              const dir=document.getElementById('upbox').dataset.dir||'/';
              let failed=false;
              for(let i=0;i<files.length;i++){
                st.textContent='Uploading '+files[i].name+'...';
                const r=await fetch('/upload?dir='+encodeURIComponent(dir)+'&name='+encodeURIComponent(files[i].name),{method:'POST',headers:{'X-Requested-With':'LibreCX'},body:files[i]});
                if(!r.ok){ st.textContent='Error ('+r.status+'): '+files[i].name; failed=true; break; }
              }
              if(files.length>0 && !failed) location.reload();
            }
            </script>
            """.trimIndent()
        } else ""

        return """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>LibreCX · ${escapeHtml(cleanPath)}</title>
            <style>
            body{font-family:system-ui,-apple-system,sans-serif;max-width:920px;margin:0 auto;padding:18px;background:#f7f8fb;color:#1b1b1f}
            h2{margin:0 0 12px;font-size:20px} .path{color:#49454f;font-size:14px;margin-bottom:14px;word-break:break-all}
            .upload{background:#fff;padding:12px;border-radius:14px;margin-bottom:14px;display:flex;gap:10px;align-items:center;flex-wrap:wrap;box-shadow:0 1px 3px rgba(0,0,0,.06)}
            button{background:#1a73e8;color:#fff;border:none;padding:8px 14px;border-radius:10px;cursor:pointer;font-weight:600}
            table{width:100%;border-collapse:collapse;background:#fff;border-radius:14px;overflow:hidden;box-shadow:0 1px 3px rgba(0,0,0,.06)}
            td{padding:11px 14px;border-bottom:1px solid #eee;font-size:15px} td:last-child{text-align:right;color:#5f6368;white-space:nowrap}
            a{text-decoration:none;color:#1b1b1f;font-weight:500} a:hover{color:#1a73e8}
            </style></head><body>
            <h2>LibreCX · Web Access</h2><div class="path">${escapeHtml(cleanPath)}</div>
            $uploadBlock
            <table>$rows</table>
            </body></html>
        """.trimIndent()
    }

    private fun resolveSafe(pathArg: String): File? {
        val raw = File(rootDir, pathArg.trimStart('/'))
        val canonical = runCatching { raw.canonicalFile }.getOrNull() ?: return null
        val rootPath = rootDir.canonicalPath
        val prefix = if (rootPath == File.separator) File.separator else rootPath + File.separator
        val canonPath = canonical.path
        return if (canonPath == rootPath || canonPath.startsWith(prefix)) canonical else null
    }

    private fun percentDecodePath(rawPath: String): String =
        runCatching {
            URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(rawPath)

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString(StandardCharsets.US_ASCII.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) {
                if (baos.size() >= MAX_LINE_BYTES) throw EOFException("HTTP line too long")
                baos.write(b)
            }
        }
        return baos.toString(StandardCharsets.US_ASCII.name())
    }

    private fun copyFixed(input: InputStream, output: OutputStream, length: Long) {
        val buf = ByteArray(65_536)
        var remaining = length
        while (remaining > 0L) {
            val read = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (read <= 0) throw EOFException("Truncated upload body ($remaining bytes missing)")
            output.write(buf, 0, read)
            remaining -= read
        }
        output.flush()
    }

    private fun encodeHref(path: String): String =
        path.split('/').joinToString("/") { seg ->
            if (seg.isEmpty()) "" else URLEncoder.encode(seg, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }

    private fun escapeHtml(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
