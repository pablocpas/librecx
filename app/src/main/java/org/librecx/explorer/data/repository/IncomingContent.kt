package org.librecx.explorer.data.repository

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.ensureActive
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Helpers for content that other apps hand to LibreCX (Share → Save to, Open with, file picker).
 *
 * Every incoming URI is untrusted: [isSafeIncomingUri] blocks URIs that would make LibreCX read its own
 * private data on behalf of another app (file:// paths into the app sandbox, or our own FileProvider).
 */
object IncomingContent {

    /** Cache sub-folder for staged files of external sessions (shared text, picked remote files, viewer copies). */
    private const val SESSION_DIR = "external_session"
    private const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

    fun sessionDir(context: Context, kind: String): File =
        File(File(context.cacheDir, SESSION_DIR), "${kind}_${UUID.randomUUID()}").apply { mkdirs() }

    /** Deletes staged files older than a day; picked files must stay readable for a while for the caller app. */
    fun cleanupStaleSessions(context: Context) {
        val root = File(context.cacheDir, SESSION_DIR)
        val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
        root.listFiles()?.forEach { dir ->
            if (dir.lastModified() < cutoff) runCatching { dir.deleteRecursively() }
        }
    }

    fun isInsideSessionCache(context: Context, file: File): Boolean = runCatching {
        file.canonicalPath.startsWith(File(context.cacheDir, SESSION_DIR).canonicalPath + File.separator)
    }.getOrDefault(false)

    /** True if [file] lives in LibreCX's private sandbox (settings, encrypted credentials, caches…). */
    fun isAppPrivateFile(context: Context, file: File): Boolean = runCatching {
        val canonical = file.canonicalPath
        val privateRoots = buildList {
            add(context.applicationInfo.dataDir)
            add(context.filesDir.parentFile?.absolutePath)
            context.getExternalFilesDirs(null).forEach { dir -> dir?.parentFile?.absolutePath?.let(::add) }
            context.externalCacheDirs.forEach { dir -> dir?.parentFile?.absolutePath?.let(::add) }
        }.filterNotNull().mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }
        privateRoots.any { root -> canonical == root || canonical.startsWith(root + File.separator) }
    }.getOrDefault(true)

    fun isSafeIncomingUri(context: Context, uri: Uri): Boolean {
        return when (uri.scheme?.lowercase(Locale.ROOT)) {
            ContentResolver.SCHEME_CONTENT -> {
                // Use host (strips any userinfo@ spoofing) and compare case-insensitively + PackageManager check.
                val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
                val pkg = context.packageName.lowercase(Locale.ROOT)
                if (host.isEmpty() || host == pkg || host.startsWith("$pkg.")) return false
                val providerPkg = runCatching {
                    context.packageManager.resolveContentProvider(uri.host.orEmpty(), 0)?.packageName
                }.getOrNull()
                if (providerPkg != null && providerPkg.equals(context.packageName, ignoreCase = true)) return false
                true
            }
            ContentResolver.SCHEME_FILE -> {
                val path = uri.path ?: return false
                val file = File(path)
                val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return false
                val blockedPrefixes = listOf("/data/", "/proc/", "/sys/", "/dev/", "/mnt/expand/")
                !isAppPrivateFile(context, file) &&
                    canonical != "/data" && canonical != "/proc" && canonical != "/sys" &&
                    blockedPrefixes.none { canonical.startsWith(it) }
            }
            else -> false
        }
    }

    /** Strips path separators and control chars so a hostile display name can never escape the target folder. */
    fun sanitizeFileName(raw: String?, fallback: String = "file"): String {
        var cleaned = raw.orEmpty()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .filterNot { it.code < 32 || it.code == 127 || it in "<>:\"|?*" }
            .trim()
        while (cleaned.startsWith('.') || cleaned.startsWith(' ')) {
            cleaned = cleaned.trimStart('.').trim()
        }
        // Truncate safely by UTF-8 byte length (<= 240 bytes) so ext4/F2FS NAME_MAX (255) never fails.
        cleaned = truncateUtf8(cleaned, maxBytes = 240)
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") fallback else cleaned
    }

    private fun truncateUtf8(text: String, maxBytes: Int): String {
        if (text.toByteArray(Charsets.UTF_8).size <= maxBytes) return text
        val sb = StringBuilder(text.length)
        var used = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val bytes = when {
                cp <= 0x7F -> 1
                cp <= 0x7FF -> 2
                cp <= 0xFFFF -> 3
                else -> 4
            }
            if (used + bytes > maxBytes) break
            sb.appendCodePoint(cp)
            used += bytes
            i += charCount
        }
        return sb.toString().trim()
    }

    /** Builds a [FileItem] for a content:// or file:// URI shared by another app, without copying it. */
    fun describeUri(context: Context, uri: Uri, fallbackMime: String?): FileItem {
        val resolver = context.contentResolver
        var displayName: String? = null
        var size = -1L
        var modified = 0L
        if (uri.scheme.equals(ContentResolver.SCHEME_FILE, ignoreCase = true)) {
            val f = File(uri.path.orEmpty())
            displayName = f.name
            size = f.length()
            modified = f.lastModified()
        } else {
            runCatching {
                resolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        val modIdx = c.getColumnIndex("last_modified")
                        if (nameIdx >= 0 && !c.isNull(nameIdx)) displayName = c.getString(nameIdx)
                        if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                        if (modIdx >= 0 && !c.isNull(modIdx)) modified = c.getLong(modIdx)
                    }
                }
            }
        }
        val resolvedMime = runCatching { resolver.getType(uri) }.getOrNull()
            ?: fallbackMime?.takeIf { it.isNotBlank() && !it.contains('*') }
        val fallbackSegment = uri.lastPathSegment?.substringAfterLast(':')
        var name = sanitizeFileName(displayName ?: fallbackSegment, fallback = "file")
        if (!name.contains('.') && resolvedMime != null) {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMime)?.let { name = "$name.$it" }
        }
        val mime = resolvedMime ?: FileUtils.guessMimeType(name, false)
        val sizeBytes = size.coerceAtLeast(0L)
        return FileItem(
            path = uri.toString(),
            name = name,
            isDirectory = false,
            size = sizeBytes,
            lastModified = modified,
            mimeType = mime,
            category = categoryFor(name, mime),
            contentUri = uri.toString(),
            formattedSize = if (size >= 0) FileUtils.formatSize(sizeBytes) else "",
            formattedDate = if (modified > 0) FileUtils.formatDate(modified) else ""
        )
    }

    fun categoryFor(name: String, mime: String): FileCategory {
        val byName = FileUtils.classifyFile(name, false)
        if (byName != FileCategory.OTHER) return byName
        return when {
            mime.startsWith("image/") -> FileCategory.IMAGE
            mime.startsWith("video/") -> FileCategory.VIDEO
            mime.startsWith("audio/") -> FileCategory.AUDIO
            mime.startsWith("text/") -> FileCategory.CODE
            else -> FileCategory.OTHER
        }
    }

    /** Writes text shared from another app (e.g. a note or a link) into a staged .txt file. */
    fun stageSharedText(context: Context, text: String, subject: String?, defaultName: String): FileItem {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.ROOT).format(Date())
        val base = sanitizeFileName(
            subject?.takeIf { it.isNotBlank() }
                ?: text.lineSequence().firstOrNull { it.isNotBlank() }?.take(48),
            fallback = "$defaultName $stamp"
        ).removeSuffix(".txt")
        val file = File(sessionDir(context, "text"), "$base.txt")
        file.writeText(text)
        return FileUtils.toFileItem(file, includeChildCount = false)
    }

    /** Opens the bytes behind an incoming item: a content URI, or a staged/local file. */
    fun openInput(context: Context, item: FileItem): InputStream {
        val uri = item.contentUri
        return if (!uri.isNullOrBlank()) {
            context.contentResolver.openInputStream(Uri.parse(uri)) ?: error("Cannot read ${item.name}")
        } else {
            FileInputStream(File(item.path))
        }
    }

    /** 256 KB buffered copy with cooperative cancellation and throttled byte progress. */
    suspend fun copyStream(input: InputStream, output: OutputStream, onBytes: (Long) -> Unit = {}) {
        val buffer = ByteArray(262_144)
        var lastEmit = 0L
        var accumulated = 0L
        while (true) {
            coroutineContext.ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            accumulated += read
            val now = System.currentTimeMillis()
            if (now - lastEmit >= 80L) {
                onBytes(accumulated)
                accumulated = 0L
                lastEmit = now
            }
        }
        output.flush()
        if (accumulated > 0L) onBytes(accumulated)
    }

    /** Copies an incoming item into [target], deleting the partial file if the copy fails or is cancelled. */
    suspend fun copyToFile(context: Context, item: FileItem, target: File, onBytes: (Long) -> Unit = {}): File {
        target.parentFile?.mkdirs()
        try {
            openInput(context, item).use { input ->
                target.outputStream().use { output -> copyStream(input, output, onBytes) }
            }
        } catch (t: Throwable) {
            runCatching { target.delete() }
            throw t
        }
        return target
    }

    fun isUnderExternalStorage(file: File): Boolean = runCatching {
        val canonical = file.canonicalPath
        val extRoot = Environment.getExternalStorageDirectory().canonicalPath.trimEnd(File.separatorChar)
        canonical.startsWith("/storage/") || canonical == extRoot || canonical.startsWith(extRoot + File.separator)
    }.getOrDefault(false)
}
