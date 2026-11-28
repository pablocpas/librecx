package org.librecx.explorer.service

import org.librecx.explorer.data.repository.FileUtils
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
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
import java.util.Base64
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ultra-lightweight pure-Kotlin HTTP/1.1 Web File Server (zero external dependencies):
 * - Responsive modern HTML5 directory browser with breadcrumbs
 * - Full HTTP Range (206 Partial Content) video/audio streaming in any desktop browser
 * - Direct browser file upload (when readOnly = false)
 * - Optional HTTP Basic Auth & strict chroot path-traversal protection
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
        val ss = if (bindAddress != null) ServerSocket(port, 50, bindAddress) else ServerSocket(port)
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
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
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
            val decodedPath = runCatching { URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name()) }.getOrDefault(rawPath)

            when (method) {
                "GET", "HEAD" -> {
                    val target = resolveSafe(decodedPath)
                    if (target == null || !target.exists()) {
                        sendText(output, 404, "Not Found", "Archivo o carpeta no encontrada")
                    } else if (target.isDirectory) {
                        val html = renderDirectoryHtml(decodedPath, target)
                        sendHtml(output, html, headOnly = method == "HEAD")
                    } else {
                        serveFile(output, target, headers["range"], headOnly = method == "HEAD")
                    }
                }
                "PUT" -> {
                    if (readOnly) {
                        sendText(output, 403, "Forbidden", "Servidor en modo solo lectura")
                        return
                    }
                    val target = resolveSafe(decodedPath)
                    if (target == null || target.isDirectory) {
                        sendText(output, 400, "Bad Request", "Ruta de subida no válida")
                        return
                    }
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                    if (contentLength < 0L) {
                        sendText(output, 400, "Bad Request", "Content-Length requerido")
                        return
                    }
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { fos -> copyFixed(input, fos, contentLength) }
                    sendText(output, 201, "Created", "OK")
                }
                "POST" -> {
                    if (readOnly) {
                        sendText(output, 403, "Forbidden", "Servidor en modo solo lectura")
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
                        .orEmpty()
                    val targetDir = resolveSafe(dirParam)
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
                    if (targetDir == null || !targetDir.isDirectory || nameParam.isBlank()) {
                        sendText(output, 400, "Bad Request", "Nombre de archivo o carpeta no válidos")
                        return
                    }
                    val outFile = FileUtils.uniqueTargetFile(targetDir, nameParam)
                    FileOutputStream(outFile).use { fos -> copyFixed(input, fos, contentLength) }
                    sendText(output, 200, "OK", "Subido: ${outFile.name}")
                }
                else -> sendText(output, 405, "Method Not Allowed", "Método no soportado")
            }
        } catch (_: Exception) {
            // Client disconnected or timed out
        } finally {
            runCatching { socket.close() }
            val c = activeConnections.decrementAndGet().coerceAtLeast(0)
            onConnectionCountChanged(c)
        }
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        if (authHeader.isNullOrBlank() || !authHeader.startsWith("Basic ", ignoreCase = true)) return false
        val decoded = runCatching {
            String(Base64.getDecoder().decode(authHeader.substring(6).trim()), StandardCharsets.UTF_8)
        }.getOrNull() ?: return false
        return decoded == "$username:$password"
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

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val s = spec.substring(0, dash).toLongOrNull()
                val e = spec.substring(dash + 1).toLongOrNull()
                if (s != null) {
                    if (total == 0L || s < 0L || s >= total || (e != null && e < s)) {
                        val hdr = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                            "Content-Range: bytes */$total\r\n" +
                            "Content-Length: 0\r\nConnection: close\r\n\r\n"
                        output.write(hdr.toByteArray(StandardCharsets.US_ASCII))
                        output.flush()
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
        val headers = buildString {
            append(statusLine).append("\r\n")
            append("Content-Type: ").append(mime).append("\r\n")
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

    private fun renderDirectoryHtml(reqPath: String, dir: File): String {
        val cleanPath = "/" + reqPath.trim('/')
        val entries = dir.listFiles().orEmpty()
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })

        val rows = buildString {
            if (cleanPath != "/") {
                val parent = cleanPath.substringBeforeLast('/').ifEmpty { "/" }
                append("<tr><td><a href=\"${encodeHref(parent)}\">⬆ .. (Subir nivel)</a></td><td>—</td></tr>")
            }
            for (f in entries) {
                val childPath = if (cleanPath == "/") "/${f.name}" else "$cleanPath/${f.name}"
                val icon = if (f.isDirectory) "📁" else "📄"
                val size = if (f.isDirectory) "Carpeta" else FileUtils.formatSize(f.length())
                append("<tr><td><a href=\"${encodeHref(childPath)}\">$icon ${escapeHtml(f.name)}</a></td><td>$size</td></tr>")
            }
        }

        val jsCleanPath = cleanPath.replace("\\", "\\\\").replace("'", "\\'").replace("\r", "").replace("\n", "")
        val uploadBlock = if (!readOnly) {
            """
            <div class="upload">
              <input type="file" id="f" multiple />
              <button onclick="up()">Subir archivos aquí</button>
              <span id="st"></span>
            </div>
            <script>
            async function up(){
              const files=document.getElementById('f').files;
              const st=document.getElementById('st');
              for(let i=0;i<files.length;i++){
                st.textContent='Subiendo '+files[i].name+'...';
                await fetch('/upload?dir='+encodeURIComponent('$jsCleanPath')+'&name='+encodeURIComponent(files[i].name),{method:'POST',body:files[i]});
              }
              if(files.length>0) location.reload();
            }
            </script>
            """.trimIndent()
        } else ""

        return """
            <!doctype html><html lang="es"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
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
            <h2>LibreCX · Acceso Web</h2><div class="path">${escapeHtml(cleanPath)}</div>
            $uploadBlock
            <table>$rows</table>
            </body></html>
        """.trimIndent()
    }

    private fun resolveSafe(pathArg: String): File? {
        val raw = File(rootDir, pathArg.trimStart('/'))
        val canonical = runCatching { raw.canonicalFile }.getOrNull() ?: return null
        val rootPath = rootDir.canonicalPath
        return if (canonical.canonicalPath == rootPath || canonical.canonicalPath.startsWith(rootPath + File.separator)) {
            canonical
        } else null
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString(StandardCharsets.US_ASCII.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString(StandardCharsets.US_ASCII.name())
    }

    private fun copyFixed(input: InputStream, output: OutputStream, length: Long) {
        val buf = ByteArray(65_536)
        var remaining = length
        while (remaining > 0L) {
            val read = input.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (read <= 0) break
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
