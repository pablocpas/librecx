package org.librecx.explorer.data.repository

import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.librecx.explorer.data.model.DuplicateGroup
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FolderSizeInfo
import org.librecx.explorer.data.model.StorageAnalysisResult
import org.librecx.explorer.data.model.StorageBreakdown
import org.librecx.explorer.data.model.StorageScanProgress
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * High-performance storage analyzer:
 * - Single-pass iterative filesystem walk (zero recursion stack overflow, cooperative cancellation)
 * - 3-stage parallel duplicate detection (exact size -> head+tail 64KB fingerprint -> full 64KB-buffered SHA-256)
 *   running across up to 4 parallel I/O workers.
 */
class StorageAnalyzerRepository {

    private data class SizedFile(val file: File, val size: Long)
    private data class PendingDirectory(val file: File, val topLevelFolder: FolderTotals?)

    private class FolderTotals(val directory: File) {
        var size = 0L
        var fileCount = 0
    }

    private companion object {
        const val HASH_WORKERS = 4
        const val HASH_BUFFER_SIZE = 65_536
        const val FULL_HASH_THRESHOLD = 2L * HASH_BUFFER_SIZE
        const val PROGRESS_INTERVAL_MS = 150L
    }

    private val junkExtensions = setOf("tmp", "temp", "bak", "old", "log", "dmp", "chk")

    @OptIn(ExperimentalCoroutinesApi::class)
    private val hashDispatcher = Dispatchers.IO.limitedParallelism(HASH_WORKERS)

    suspend fun analyze(
        rootDir: File,
        largeFileThresholdBytes: Long = 10L * 1024L * 1024L,
        skipTrashPath: String? = null,
        onProgress: (StorageScanProgress) -> Unit = {}
    ): StorageAnalysisResult = withContext(Dispatchers.IO) {
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return@withContext StorageAnalysisResult()
        }

        val (totalBytes, freeBytes) = runCatching {
            val stat = StatFs(rootDir.absolutePath)
            stat.totalBytes to stat.availableBytes
        }.getOrElse {
            rootDir.totalSpace to rootDir.usableSpace
        }
        val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

        var imagesBytes = 0L
        var videosBytes = 0L
        var audioBytes = 0L
        var documentsBytes = 0L
        var archivesAndApksBytes = 0L
        var otherScannedBytes = 0L
        var scannedFilesCount = 0

        val largeFiles = mutableListOf<SizedFile>()
        val emptyDirs = mutableListOf<File>()
        val junkFiles = mutableListOf<SizedFile>()
        val firstFileBySize = HashMap<Long, File>(1024)
        val filesWithSharedSize = HashMap<Long, MutableList<File>>()
        val topLevelFolders = mutableListOf<FolderTotals>()

        val visitedDirs = HashSet<String>(256)
        runCatching { rootDir.canonicalPath }.getOrNull()?.let { visitedDirs.add(it) }
        val stack = ArrayDeque<PendingDirectory>(256)
        stack.add(PendingDirectory(rootDir, null))

        val skippedDirectoryPrefix = skipTrashPath?.takeIf { it.isNotEmpty() }?.plus(File.separator)
        onProgress(StorageScanProgress.ScanningFiles())
        var lastReportedFiles = 0
        var lastProgressTime = System.nanoTime()

        fun isInsideSkipTrash(path: String): Boolean =
            skippedDirectoryPrefix != null && (path == skipTrashPath || path.startsWith(skippedDirectoryPrefix))

        while (stack.isNotEmpty()) {
            ensureActive()
            val (dir, topLevelFolder) = stack.removeLast()
            if (isInsideSkipTrash(dir.absolutePath)) continue

            val children = dir.listFiles() ?: continue
            if (children.isEmpty() && dir != rootDir && !dir.name.startsWith(".")) {
                emptyDirs.add(dir)
                continue
            }

            for (child in children) {
                ensureActive()
                val childPath = child.absolutePath
                if (isInsideSkipTrash(childPath)) continue
                if (child.isDirectory) {
                    val isSymlink = runCatching { java.nio.file.Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                    if (!isSymlink) {
                        val canonical = runCatching { child.canonicalPath }.getOrNull()
                        if (canonical != null && visitedDirs.add(canonical)) {
                            val folder = topLevelFolder ?: FolderTotals(child).also(topLevelFolders::add)
                            stack.add(PendingDirectory(child, folder))
                        }
                    }
                } else {
                    scannedFilesCount++
                    val now = System.nanoTime()
                    if (now - lastProgressTime >= PROGRESS_INTERVAL_MS * 1_000_000L) {
                        onProgress(StorageScanProgress.ScanningFiles(scannedFilesCount))
                        lastProgressTime = now
                        lastReportedFiles = scannedFilesCount
                    }
                    val size = child.length()
                    val name = child.name
                    val category = FileUtils.classifyFile(name, false)
                    when (category) {
                        FileCategory.IMAGE -> imagesBytes += size
                        FileCategory.VIDEO -> videosBytes += size
                        FileCategory.AUDIO -> audioBytes += size
                        FileCategory.DOCUMENT, FileCategory.CODE -> documentsBytes += size
                        FileCategory.ARCHIVE, FileCategory.APK -> archivesAndApksBytes += size
                        else -> otherScannedBytes += size
                    }

                    if (topLevelFolder != null) {
                        topLevelFolder.size += size
                        topLevelFolder.fileCount++
                    }

                    if (size >= largeFileThresholdBytes) {
                        largeFiles.add(SizedFile(child, size))
                    }

                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext in junkExtensions || name.endsWith("~") || size == 0L) {
                        junkFiles.add(SizedFile(child, size))
                    }

                    if (size >= 4096L) {
                        val first = firstFileBySize.putIfAbsent(size, child)
                        if (first != null) {
                            filesWithSharedSize.getOrPut(size) { mutableListOf(first) }.add(child)
                        }
                    }
                }
            }
        }

        if (lastReportedFiles != scannedFilesCount) {
            onProgress(StorageScanProgress.ScanningFiles(scannedFilesCount))
        }
        firstFileBySize.clear()
        val duplicateCandidates = buildList {
            for ((size, files) in filesWithSharedSize) {
                ensureActive()
                files.mapTo(this) { SizedFile(it, size) }
            }
        }
        filesWithSharedSize.clear()
        val duplicateGroups = findDuplicateGroups(duplicateCandidates, onProgress)

        val scannedSum = imagesBytes + videosBytes + audioBytes + documentsBytes + archivesAndApksBytes + otherScannedBytes
        val appsAndSystemBytes = (usedBytes - scannedSum).coerceAtLeast(0L)

        val breakdown = StorageBreakdown(
            totalBytes = totalBytes,
            usedBytes = usedBytes,
            freeBytes = freeBytes,
            imagesBytes = imagesBytes,
            videosBytes = videosBytes,
            audioBytes = audioBytes,
            documentsBytes = documentsBytes,
            archivesAndApksBytes = archivesAndApksBytes,
            appsBytes = appsAndSystemBytes,
            otherBytes = otherScannedBytes
        )

        val largestFolders = topLevelFolders.filter { it.fileCount > 0 }
            .sortedByDescending { it.size }
            .take(15)
            .map { folder ->
                FolderSizeInfo(
                    path = folder.directory.absolutePath,
                    name = folder.directory.name,
                    sizeBytes = folder.size,
                    fileCount = folder.fileCount
                )
            }

        StorageAnalysisResult(
            breakdown = breakdown,
            largeFiles = largeFiles.sortedByDescending { it.size }
                .take(100).map { FileUtils.toFileItem(it.file) },
            duplicateGroups = duplicateGroups,
            emptyDirectories = emptyDirs.sortedBy { it.name.lowercase() }
                .take(100).map { FileUtils.toFileItem(it) },
            junkFiles = junkFiles.sortedByDescending { it.size }
                .take(100).map { FileUtils.toFileItem(it.file) },
            largestFolders = largestFolders,
            scannedFilesCount = scannedFilesCount
        )
    }

    private suspend fun findDuplicateGroups(
        candidates: List<SizedFile>,
        onProgress: (StorageScanProgress) -> Unit
    ): List<DuplicateGroup> {
        val fingerprints = hashFiles(candidates, verifyContents = false, onProgress = onProgress)
        val smallGroups = fingerprints.filterKeys { (size, _) -> size <= FULL_HASH_THRESHOLD }
        val verificationCandidates = fingerprints.asSequence()
            .filter { (key, _) -> key.first > FULL_HASH_THRESHOLD }
            .flatMap { (_, files) -> files.asSequence() }
            .toList()
        val verifiedGroups = hashFiles(verificationCandidates, verifyContents = true, onProgress = onProgress)

        return (smallGroups.entries + verifiedGroups.entries)
            .sortedByDescending { (key, files) -> key.first * (files.size - 1) }
            .take(60)
            .map { (key, files) ->
                DuplicateGroup(key.second, key.first, files.map { FileUtils.toFileItem(it.file) })
            }
    }

    private suspend fun hashFiles(
        candidates: List<SizedFile>,
        verifyContents: Boolean,
        onProgress: (StorageScanProgress) -> Unit
    ): Map<Pair<Long, String>, List<SizedFile>> = coroutineScope {
        if (candidates.isEmpty()) return@coroutineScope emptyMap()

        val totalFiles = candidates.size
        val totalBytes = if (verifyContents) candidates.sumOf { it.size } else 0L
        val nextIndex = AtomicInteger()
        val checkedFiles = AtomicInteger()
        val checkedBytes = AtomicLong()
        val hashes = arrayOfNulls<String>(totalFiles)

        fun reportProgress() {
            val checked = checkedFiles.get()
            val fraction = if (verifyContents) {
                (checkedBytes.get().toDouble() / totalBytes).toFloat()
            } else {
                checked.toFloat() / totalFiles
            }
            onProgress(StorageScanProgress.CheckingDuplicates(checked, totalFiles, fraction, verifyContents))
        }

        reportProgress()
        val reporter = launch {
            while (true) {
                delay(PROGRESS_INTERVAL_MS)
                reportProgress()
            }
        }
        try {
            List(minOf(HASH_WORKERS, totalFiles)) {
                async(hashDispatcher) {
                    val buffer = ByteArray(HASH_BUFFER_SIZE)
                    while (true) {
                        ensureActive()
                        val index = nextIndex.getAndIncrement()
                        if (index >= totalFiles) break
                        val candidate = candidates[index]
                        var remainingBytes = candidate.size
                        hashes[index] = try {
                            if (verifyContents || candidate.size <= FULL_HASH_THRESHOLD) {
                                FileUtils.computeDigest(candidate.file, buffer = buffer) { read ->
                                    ensureActive()
                                    if (verifyContents) {
                                        val bytes = minOf(read.toLong(), remainingBytes)
                                        checkedBytes.addAndGet(bytes)
                                        remainingBytes -= bytes
                                    }
                                }
                            } else {
                                FileUtils.computeHeadTailFingerprint(candidate.file, buffer)
                            }
                        } catch (_: IOException) {
                            null
                        } catch (_: SecurityException) {
                            null
                        }
                        if (verifyContents) checkedBytes.addAndGet(remainingBytes)
                        checkedFiles.incrementAndGet()
                    }
                }
            }.awaitAll()
        } finally {
            reporter.cancelAndJoin()
        }
        reportProgress()

        val groups = mutableMapOf<Pair<Long, String>, MutableList<SizedFile>>()
        for ((index, candidate) in candidates.withIndex()) {
            ensureActive()
            val hash = hashes[index]?.takeIf { it.isNotEmpty() } ?: continue
            groups.getOrPut(candidate.size to hash) { mutableListOf() }.add(candidate)
        }
        groups.filterValues { it.size > 1 }
    }
}
