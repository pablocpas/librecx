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
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlin.math.log10
import kotlin.math.pow

object FileUtils {

    @Volatile
    private var cachedDateFormatterKey: Pair<Locale, ZoneId>? = null

    @Volatile
    private var cachedDateFormatter: DateTimeFormatter? = null

    private fun currentDateFormatter(): DateTimeFormatter {
        val key = Locale.getDefault() to ZoneId.systemDefault()
        val existing = cachedDateFormatter
        if (existing != null && cachedDateFormatterKey == key) return existing
        val created = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", key.first).withZone(key.second)
        cachedDateFormatter = created
        cachedDateFormatterKey = key
        return created
    }

    /**
     * Like [runCatching], but never swallows coroutine [CancellationException].
     */
    inline fun <T> runCatchingCancellable(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }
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
            "txt", "md", "markdown", "kt", "kts", "java", "py", "c", "cpp", "h", "hpp",
            "yaml", "yml", "toml", "ini", "cfg", "conf", "log", "sh", "sql", "properties" -> "text/plain"
            "html", "htm" -> "text/html"
            "xhtml" -> "application/xhtml+xml"
            "css" -> "text/css"
            "csv" -> "text/csv"
            "js", "mjs" -> "text/javascript"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "svg" -> "image/svg+xml"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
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
        return runCatching { currentDateFormatter().format(Instant.ofEpochMilli(millis)) }.getOrDefault("—")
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
            SearchSizeFilter.BETWEEN_1_10MB -> if (item.isDirectory || item.size < 1_048_576L || item.size >= 10L * 1_048_576L) return false
            SearchSizeFilter.BETWEEN_10_100MB -> if (item.isDirectory || item.size < 10L * 1_048_576L || item.size > 100L * 1_048_576L) return false
            SearchSizeFilter.OVER_100MB -> if (item.isDirectory || item.size <= 100L * 1_048_576L) return false
        }

        if (filter.dateFilter != SearchDateFilter.ANY) {
            if (item.lastModified <= 0L) return false
            val cutoff = dateFilterCutoffMillis(filter.dateFilter, nowMillis)
            if (item.lastModified < cutoff) return false
        }
        return true
    }

    fun dateFilterCutoffMillis(dateFilter: SearchDateFilter, nowMillis: Long = System.currentTimeMillis()): Long {
        val zone = ZoneId.systemDefault()
        return when (dateFilter) {
            SearchDateFilter.TODAY -> Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
                .atStartOfDay(zone).toInstant().toEpochMilli()
            SearchDateFilter.LAST_7_DAYS -> nowMillis - TimeUnit.DAYS.toMillis(7)
            SearchDateFilter.LAST_30_DAYS -> nowMillis - TimeUnit.DAYS.toMillis(30)
            SearchDateFilter.THIS_YEAR -> Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
                .withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
            SearchDateFilter.ANY -> 0L
        }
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

            val num = spec.startNumber.toLong() + idx.toLong()
            val numStr = num.toString()
            val paddedNumStr = numStr.padStart(padWidth, '0')

            var newBase = spec.namePattern
                .replace("[Nombre]", origBase)
                .replace("[Name]", origBase)
                .replace("[Número fijo]", paddedNumStr)
                .replace("[Fixed Number]", paddedNumStr)
                .replace("[Número]", numStr)
                .replace("[Number]", numStr)

            if (spec.findText.isNotEmpty()) {
                newBase = newBase.replace(spec.findText, spec.replaceWith)
            }
            newBase = newBase.replace("/", "_").replace("\\", "_").replace("\u0000", "").trim()
            if (newBase.isEmpty() || newBase == "." || newBase == "..") {
                newBase = origBase
            }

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

            val rawFinal = if (newExt.isNotEmpty()) "$newBase.$newExt" else newBase
            val finalName = if (rawFinal == "." || rawFinal == "..") item.name else rawFinal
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

    private fun existsIncludingBrokenSymlink(file: File): Boolean =
        runCatching { Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrElse { file.exists() }

    fun uniqueTargetFile(parentDir: File, desiredName: String): File {
        var candidate = File(parentDir, desiredName)
        if (!existsIncludingBrokenSymlink(candidate)) return candidate
        val dotIndex = desiredName.lastIndexOf('.')
        val base = if (dotIndex > 0) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (dotIndex > 0) desiredName.substring(dotIndex) else ""
        var index = 1
        while (existsIncludingBrokenSymlink(candidate) && index <= 100_000) {
            candidate = File(parentDir, "$base ($index)$ext")
            index++
        }
        if (existsIncludingBrokenSymlink(candidate)) {
            candidate = File(parentDir, "${base}_${UUID.randomUUID().toString().take(8)}$ext")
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
        val digest = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file, "r").use { raf ->
            val length = raf.length()
            if (length <= 2L * buffer.size) {
                return computeDigest(file, buffer = buffer)
            }
            raf.readFully(buffer)
            digest.update(buffer)
            raf.seek(length - buffer.size)
            raf.readFully(buffer)
            digest.update(buffer)
        }
        return digest.digest().toHexString()
    }

    /**
     * Symlink-safe recursive delete using NOFOLLOW_LINKS:
     * Unlinks symlinks directly without descending into their target directories.
     */
    fun deleteRecursivelyNoFollow(target: File): Boolean {
        val rootPath = target.toPath()
        if (!Files.exists(rootPath, LinkOption.NOFOLLOW_LINKS)) return true
        val rootAttrs = runCatching {
            Files.readAttributes(rootPath, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        }.getOrNull() ?: return target.delete()

        if (rootAttrs.isSymbolicLink || !rootAttrs.isDirectory) {
            return runCatching { Files.deleteIfExists(rootPath) }.getOrDefault(false)
        }

        // Iterative post-order traversal without following symlinks
        val stack = ArrayDeque<Pair<java.nio.file.Path, Boolean>>(64)
        stack.addLast(rootPath to false)
        var allDeleted = true
        while (stack.isNotEmpty()) {
            val (current, visited) = stack.removeLast()
            if (visited) {
                if (!runCatching { Files.deleteIfExists(current) }.getOrDefault(false)) {
                    allDeleted = false
                }
                continue
            }
            stack.addLast(current to true)
            val stream = runCatching { Files.newDirectoryStream(current) }.getOrNull()
            if (stream == null) {
                allDeleted = false
                continue
            }
            stream.use { entries ->
                for (child in entries) {
                    val attrs = runCatching {
                        Files.readAttributes(child, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    }.getOrNull()
                    if (attrs != null && attrs.isDirectory && !attrs.isSymbolicLink) {
                        stack.addLast(child to false)
                    } else {
                        if (!runCatching { Files.deleteIfExists(child) }.getOrDefault(false)) {
                            allDeleted = false
                        }
                    }
                }
            }
        }
        return allDeleted
    }

    /**
     * High-throughput 256KB buffered streaming copy with cooperative cancellation,
     * partial-file cleanup on error/cancel, timestamp preservation, and throttled progress.
     */
    suspend fun streamCopyFile(
        source: File,
        destination: File,
        buffer: ByteArray = ByteArray(262_144),
        onBytesCopied: (Long) -> Unit = {}
    ) {
        destination.parentFile?.mkdirs()
        var lastEmitNs = System.nanoTime()
        var accumulated = 0L
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(destination).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        accumulated += read
                        val nowNs = System.nanoTime()
                        if (nowNs - lastEmitNs >= 80_000_000L) {
                            onBytesCopied(accumulated)
                            accumulated = 0L
                            lastEmitNs = nowNs
                        }
                    }
                    output.flush()
                }
            }
            if (accumulated > 0L) onBytesCopied(accumulated)
            val srcMod = source.lastModified()
            if (srcMod > 0L) runCatching { destination.setLastModified(srcMod) }
        } catch (t: Throwable) {
            runCatching { destination.delete() }
            throw t
        }
    }

    /**
     * Crash-safe overwrite: copies [source] to a hidden sibling temp file first and only
     * replaces [destination] once the copy completes cleanly.
     */
    suspend fun streamCopyToTempAndReplace(
        source: File,
        destination: File,
        buffer: ByteArray = ByteArray(262_144),
        onBytesCopied: (Long) -> Unit = {}
    ) {
        val parent = destination.parentFile ?: error("Missing parent directory for ${destination.path}")
        if (!parent.exists()) parent.mkdirs()
        val tempFile = File(parent, ".librecx_tmp_${UUID.randomUUID().toString().take(8)}")
        try {
            streamCopyFile(source, tempFile, buffer = buffer, onBytesCopied = onBytesCopied)
            val replaced = runCatching {
                Files.move(
                    tempFile.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
                true
            }.getOrDefault(false)
            if (!replaced) {
                if (destination.exists() && !destination.delete()) {
                    error("Could not replace ${destination.name}")
                }
                if (!tempFile.renameTo(destination)) {
                    error("Could not finalize ${destination.name}")
                }
            }
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    fun calculateDirectorySize(dir: File): Pair<Long, Int> {
        if (!dir.exists()) return 0L to 0
        if (dir.isFile) return dir.length() to 1
        val rootPath = runCatching { dir.canonicalFile.toPath() }.getOrElse { dir.toPath() }

        var totalSize = 0L
        var count = 0
        val stack = ArrayDeque<java.nio.file.Path>(64)
        stack.add(rootPath)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val stream = runCatching { Files.newDirectoryStream(current) }.getOrNull() ?: continue
            stream.use { entries ->
                for (child in entries) {
                    val attrs = runCatching {
                        Files.readAttributes(child, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    }.getOrNull() ?: continue
                    if (attrs.isSymbolicLink) continue
                    if (attrs.isDirectory) {
                        stack.add(child)
                    } else if (attrs.isRegularFile) {
                        totalSize += attrs.size()
                        count++
                    }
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
        val rootPath = runCatching { dir.canonicalFile.toPath() }.getOrElse { dir.toPath() }

        var totalSize = 0L
        var count = 0
        var lastEmitNs = System.nanoTime()
        val stack = ArrayDeque<java.nio.file.Path>(128)
        stack.add(rootPath)
        while (stack.isNotEmpty()) {
            coroutineContext.ensureActive()
            val current = stack.removeLast()
            val stream = runCatching { Files.newDirectoryStream(current) }.getOrNull() ?: continue
            stream.use { entries ->
                var steps = 0
                for (child in entries) {
                    if ((++steps and 63) == 0) coroutineContext.ensureActive()
                    val attrs = runCatching {
                        Files.readAttributes(child, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                    }.getOrNull() ?: continue
                    if (attrs.isSymbolicLink) continue
                    if (attrs.isDirectory) {
                        stack.add(child)
                    } else if (attrs.isRegularFile) {
                        totalSize += attrs.size()
                        count++
                    }
                }
            }
            if (onProgress != null) {
                val nowNs = System.nanoTime()
                if (nowNs - lastEmitNs >= 120_000_000L) {
                    lastEmitNs = nowNs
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
