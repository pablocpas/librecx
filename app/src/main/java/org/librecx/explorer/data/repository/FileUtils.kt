package org.librecx.explorer.data.repository

import android.webkit.MimeTypeMap
import androidx.exifinterface.media.ExifInterface
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.ExifMetadata
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.SearchDateFilter
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.SearchSizeFilter
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.log10
import kotlin.math.pow

object FileUtils {

    private val dateFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    }

    private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "ico")
    private val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "3gp", "m4v", "ts")
    private val audioExtensions = setOf("mp3", "wav", "flac", "aac", "ogg", "oga", "opus", "m4a", "wma", "mid")
    private val documentExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub", "csv")
    private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst")
    private val apkExtensions = setOf("apk", "apks", "xapk", "apkm", "aab")
    private val codeExtensions = setOf(
        "txt", "md", "markdown", "json", "xml", "yaml", "yml", "toml", "ini", "cfg", "conf",
        "log", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "c", "cpp", "h", "hpp",
        "rs", "go", "sh", "bash", "html", "htm", "css", "sql", "gradle", "properties", "env"
    )

    fun classifyFile(name: String, isDirectory: Boolean): FileCategory {
        if (isDirectory) return FileCategory.FOLDER
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            in imageExtensions -> FileCategory.IMAGE
            in videoExtensions -> FileCategory.VIDEO
            in audioExtensions -> FileCategory.AUDIO
            in documentExtensions -> FileCategory.DOCUMENT
            in archiveExtensions -> FileCategory.ARCHIVE
            in apkExtensions -> FileCategory.APK
            in codeExtensions -> FileCategory.CODE
            else -> FileCategory.OTHER
        }
    }

    fun isEditableTextFile(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in codeExtensions
    }

    fun isZipFile(name: String): Boolean = ArchiveEngine.isZip(name)

    fun isArchiveFile(name: String): Boolean = ArchiveEngine.isSupportedArchive(name)

    fun guessMimeType(name: String, isDirectory: Boolean): String {
        if (isDirectory) return "inode/directory"
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isEmpty()) return "application/octet-stream"
        val fromMap = runCatching {
            MimeTypeMap.getSingleton()?.getMimeTypeFromExtension(ext)
        }.getOrNull()
        if (!fromMap.isNullOrBlank()) return fromMap
        return when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "md", "markdown", "kt", "kts", "json", "yaml", "yml", "toml", "log" -> "text/plain"
            "webp" -> "image/webp"
            "mkv" -> "video/x-matroska"
            "flac" -> "audio/flac"
            "7z" -> "application/x-7z-compressed"
            "rar" -> "application/vnd.rar"
            else -> "application/octet-stream"
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) "$bytes B" else String.format(Locale.getDefault(), "%.1f %s", value, units[digitGroups])
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "—"
        return dateFormatter.get()?.format(Date(millis)) ?: "—"
    }

    fun formatDuration(millis: Long): String {
        val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }

    private val combiningMarks = Regex("\\p{Mn}+")

    /**
     * Lowercases and strips diacritics so "cancion" finds "Canción.mp3" and "ARBOL" finds "árbol".
     * Pure-ASCII names (the vast majority) skip the costly Unicode normalization.
     */
    fun normalizeForSearch(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
        if (lower.all { it.code < 0x80 }) return lower
        return combiningMarks.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
    }

    /** Splits a user query into normalized words; every word must appear in the name (any order). */
    fun searchTokens(query: String): List<String> =
        normalizeForSearch(query).split(' ', '\t').filter { it.isNotEmpty() }

    fun nameMatchesTokens(name: String, tokens: List<String>): Boolean {
        if (tokens.isEmpty()) return true
        val normalized = normalizeForSearch(name)
        return tokens.all { normalized.contains(it) }
    }

    fun matchesSearchFilter(item: FileItem, filter: SearchFilter, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (filter.category != null && item.category != filter.category) return false

        when (filter.sizeFilter) {
            SearchSizeFilter.ANY -> Unit
            SearchSizeFilter.UNDER_1MB -> if (item.isDirectory || item.size >= 1_048_576L) return false
            SearchSizeFilter.BETWEEN_1_10MB -> if (item.isDirectory || item.size < 1_048_576L || item.size > 10L * 1_048_576L) return false
            SearchSizeFilter.BETWEEN_10_100MB -> if (item.isDirectory || item.size < 10L * 1_048_576L || item.size > 100L * 1_048_576L) return false
            SearchSizeFilter.OVER_100MB -> if (item.isDirectory || item.size <= 100L * 1_048_576L) return false
        }

        if (filter.dateFilter != SearchDateFilter.ANY && item.lastModified > 0L) {
            val cutoff = when (filter.dateFilter) {
                SearchDateFilter.TODAY -> {
                    Calendar.getInstance().apply {
                        timeInMillis = nowMillis
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                }
                SearchDateFilter.LAST_7_DAYS -> nowMillis - TimeUnit.DAYS.toMillis(7)
                SearchDateFilter.LAST_30_DAYS -> nowMillis - TimeUnit.DAYS.toMillis(30)
                SearchDateFilter.THIS_YEAR -> {
                    Calendar.getInstance().apply {
                        timeInMillis = nowMillis
                        set(Calendar.DAY_OF_YEAR, 1)
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                    }.timeInMillis
                }
                SearchDateFilter.ANY -> 0L
            }
            if (item.lastModified < cutoff) return false
        }
        return true
    }

    /**
     * Exact CX File Explorer Batch Rename engine (dialog_batch_rename.xml parity):
     * Supports [Nombre], [Número], [Número fijo], separate extension pattern, padding, start number,
     * and Find/Replace.
     */
    fun computeBatchRenamePreview(items: List<FileItem>, spec: BatchRenameSpec): List<Pair<FileItem, String>> {
        val padWidth = spec.paddingDigits.coerceIn(1, 6)
        return items.mapIndexed { idx, item ->
            val dotIdx = if (!item.isDirectory) item.name.lastIndexOf('.') else -1
            val origBase = if (dotIdx > 0) item.name.substring(0, dotIdx) else item.name
            val origExt = if (dotIdx > 0) item.name.substring(dotIdx + 1) else ""

            val num = spec.startNumber + idx
            val numStr = num.toString()
            val paddedNumStr = numStr.padStart(padWidth, '0')

            var newBase = spec.namePattern
                .replace("[Nombre]", origBase)
                .replace("[Número fijo]", paddedNumStr)
                .replace("[Número]", numStr)

            if (spec.findText.isNotEmpty()) {
                newBase = newBase.replace(spec.findText, spec.replaceWith)
            }
            newBase = newBase.replace("/", "_").replace("\\", "_").replace("\u0000", "").trim().ifEmpty { origBase }

            val newExt = if (item.isDirectory) {
                ""
            } else {
                spec.extensionPattern
                    .replace("[Ext]", origExt)
                    .replace("/", "")
                    .replace("\\", "")
                    .replace("\u0000", "")
                    .trim()
                    .trimStart('.')
            }

            val finalName = if (newExt.isNotEmpty()) "$newBase.$newExt" else newBase
            item to finalName
        }
    }

    fun readExifMetadata(file: File): ExifMetadata? {
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val exif = ExifInterface(file.absolutePath)
            val width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
            val height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            val res = if (width > 0 && height > 0) "${width} × ${height}" else null
            ExifMetadata(
                resolution = res,
                cameraMake = exif.getAttribute(ExifInterface.TAG_MAKE),
                cameraModel = exif.getAttribute(ExifInterface.TAG_MODEL),
                dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
                aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" },
                exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { "${it}s" },
                iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" },
                focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
            )
        }.getOrNull()
    }

    fun sortFiles(
        items: List<FileItem>,
        field: SortField,
        order: SortOrder,
        foldersFirst: Boolean
    ): List<FileItem> {
        val baseComparator = when (field) {
            SortField.NAME -> compareBy<FileItem> { it.name.lowercase(Locale.ROOT) }
            SortField.DATE -> compareBy<FileItem> { it.lastModified }.thenBy { it.name.lowercase(Locale.ROOT) }
            SortField.SIZE -> compareBy<FileItem> { it.size }.thenBy { it.name.lowercase(Locale.ROOT) }
            SortField.TYPE -> compareBy<FileItem> {
                if (it.isDirectory) "" else it.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            }.thenBy { it.name.lowercase(Locale.ROOT) }
        }
        val directed = if (order == SortOrder.DESCENDING) baseComparator.reversed() else baseComparator
        val finalComparator = if (foldersFirst) {
            compareByDescending<FileItem> { it.isDirectory }.then(directed)
        } else {
            directed
        }
        return items.sortedWith(finalComparator)
    }

    fun uniqueTargetFile(parentDir: File, desiredName: String): File {
        var candidate = File(parentDir, desiredName)
        if (!candidate.exists()) return candidate
        val dotIndex = desiredName.lastIndexOf('.')
        val base = if (dotIndex > 0) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (dotIndex > 0) desiredName.substring(dotIndex) else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(parentDir, "$base ($index)$ext")
            index++
        }
        return candidate
    }

    fun computeDigest(file: File, algorithm: String = "SHA-256", maxBytes: Long = Long.MAX_VALUE): String {
        return computeDigest(file, algorithm, maxBytes, ByteArray(65_536))
    }

    internal fun computeDigest(
        file: File,
        algorithm: String = "SHA-256",
        maxBytes: Long = Long.MAX_VALUE,
        buffer: ByteArray,
        onBytesRead: ((Int) -> Unit)? = null
    ): String {
        if (!file.isFile) return ""
        val digest = MessageDigest.getInstance(algorithm)
        var remaining = maxBytes
        FileInputStream(file).use { input ->
            while (remaining > 0) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read <= 0) break
                digest.update(buffer, 0, read)
                remaining -= read
                onBytesRead?.invoke(read)
            }
        }
        return digest.digest().toHexString()
    }

    /**
     * Ultra-fast head+tail fingerprint (first 64KB + last 64KB) for duplicate file pre-filtering.
     * Eliminates false positives on large media files with identical headers in microseconds.
     */
    fun computeHeadTailFingerprint(file: File): String = computeHeadTailFingerprint(file, ByteArray(65_536))

    internal fun computeHeadTailFingerprint(file: File, buffer: ByteArray): String {
        if (!file.isFile) return ""
        val length = file.length()
        if (length <= 2L * buffer.size) return computeDigest(file, buffer = buffer)
        val digest = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file, "r").use { raf ->
            raf.readFully(buffer)
            digest.update(buffer)
            raf.seek(length - buffer.size)
            raf.readFully(buffer)
            digest.update(buffer)
        }
        return digest.digest().toHexString()
    }

    /**
     * High-throughput 256KB buffered streaming copy with cooperative cancellation & throttled progress.
     */
    suspend fun streamCopyFile(
        source: File,
        destination: File,
        onBytesCopied: (Long) -> Unit = {}
    ) {
        destination.parentFile?.mkdirs()
        val buffer = ByteArray(262_144)
        var lastEmit = 0L
        var accumulated = 0L
        FileInputStream(source).use { input ->
            FileOutputStream(destination).use { output ->
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    accumulated += read
                    val now = System.currentTimeMillis()
                    if (now - lastEmit >= 80L) {
                        onBytesCopied(accumulated)
                        accumulated = 0L
                        lastEmit = now
                    }
                }
                output.flush()
            }
        }
        if (accumulated > 0L) onBytesCopied(accumulated)
    }

    fun calculateDirectorySize(dir: File): Pair<Long, Int> {
        if (!dir.exists()) return 0L to 0
        if (dir.isFile) return dir.length() to 1
        var totalSize = 0L
        var count = 0
        val visited = HashSet<String>(64)
        val stack = ArrayDeque<File>(64)
        runCatching { dir.canonicalPath }.getOrNull()?.let { visited.add(it) }
        stack.add(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    val isSymlink = runCatching { java.nio.file.Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                    if (isSymlink) continue
                    val canonical = runCatching { child.canonicalPath }.getOrNull()
                    if (canonical != null && visited.add(canonical)) {
                        stack.add(child)
                    }
                } else {
                    totalSize += child.length()
                    count++
                }
            }
        }
        return totalSize to count
    }

    /**
     * Cooperative, cancellable, symlink-safe recursive directory size calculator with throttled
     * live progress updates for Properties & transfers. Must be invoked on Dispatchers.IO.
     */
    suspend fun calculateDirectorySizeCancellable(
        dir: File,
        onProgress: ((totalBytes: Long, fileCount: Int) -> Unit)? = null
    ): Pair<Long, Int> {
        if (!dir.exists()) return 0L to 0
        if (dir.isFile) return dir.length() to 1
        var totalSize = 0L
        var count = 0
        var lastEmit = 0L
        val visited = HashSet<String>(128)
        val stack = ArrayDeque<File>(128)
        runCatching { dir.canonicalPath }.getOrNull()?.let { visited.add(it) }
        stack.add(dir)
        while (stack.isNotEmpty()) {
            coroutineContext.ensureActive()
            val current = stack.removeLast()
            val children = current.listFiles() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    val isSymlink = runCatching { java.nio.file.Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                    if (isSymlink) continue
                    val canonical = runCatching { child.canonicalPath }.getOrNull()
                    if (canonical != null && visited.add(canonical)) {
                        stack.add(child)
                    }
                } else {
                    totalSize += child.length()
                    count++
                }
            }
            if (onProgress != null) {
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 120L) {
                    lastEmit = now
                    onProgress(totalSize, count)
                }
            }
        }
        onProgress?.invoke(totalSize, count)
        return totalSize to count
    }

    /**
     * Ultra-fast FileItem mapper for directory listing hot path:
     * Avoids redundant POSIX stat/access syscalls (canRead/canWrite/isHidden/MimeTypeMap/file.list)
     * and pre-formats size & date on IO thread so Compose rows do zero formatting work at 120Hz.
     */
    fun toFileItemFast(file: File): FileItem {
        val name = file.name.ifEmpty { file.absolutePath }
        val isDir = file.isDirectory
        val size = if (isDir) 0L else file.length()
        val modified = file.lastModified()
        return FileItem(
            path = file.absolutePath,
            name = name,
            isDirectory = isDir,
            size = size,
            lastModified = modified,
            mimeType = "",
            category = classifyFile(name, isDir),
            isHidden = name.startsWith("."),
            childCount = null,
            formattedSize = if (isDir) "" else formatSize(size),
            formattedDate = formatDate(modified)
        )
    }

    fun toFileItem(file: File, includeChildCount: Boolean = false): FileItem {
        val isDir = file.isDirectory
        val name = file.name.ifEmpty { file.absolutePath }
        val size = if (isDir) 0L else file.length()
        val modified = file.lastModified()
        val count = if (isDir && includeChildCount) file.list()?.size else null
        return FileItem(
            path = file.absolutePath,
            name = name,
            isDirectory = isDir,
            size = size,
            lastModified = modified,
            mimeType = guessMimeType(name, isDir),
            category = classifyFile(name, isDir),
            isHidden = name.startsWith("."),
            childCount = count,
            canRead = file.canRead(),
            canWrite = file.canWrite(),
            formattedSize = if (isDir) "" else formatSize(size),
            formattedDate = formatDate(modified)
        )
    }
}
