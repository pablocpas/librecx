package org.librecx.explorer.data.repository

import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.librecx.explorer.data.model.DuplicateGroup
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.FolderSizeInfo
import org.librecx.explorer.data.model.StorageAnalysisResult
import org.librecx.explorer.data.model.StorageBreakdown
import java.io.File
import java.util.Locale

/**
 * High-performance storage analyzer:
 * - Single-pass iterative filesystem walk (zero recursion stack overflow, cooperative cancellation)
 * - 3-stage parallel duplicate detection (exact size -> head+tail 64KB fingerprint -> full 64KB-buffered SHA-256)
 *   running across up to 4 parallel I/O workers.
 */
class StorageAnalyzerRepository {

    private val junkExtensions = setOf("tmp", "temp", "bak", "old", "log", "dmp", "chk")

    @OptIn(ExperimentalCoroutinesApi::class)
    private val hashDispatcher = Dispatchers.IO.limitedParallelism(4)

    suspend fun analyze(
        rootDir: File,
        largeFileThresholdBytes: Long = 10L * 1024L * 1024L,
        skipTrashPath: String? = null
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

        val largeFiles = mutableListOf<FileItem>()
        val emptyDirs = mutableListOf<FileItem>()
        val junkFiles = mutableListOf<FileItem>()
        val filesBySize = HashMap<Long, MutableList<File>>(1024)
        val topLevelFolderSizes = HashMap<String, Pair<Long, Int>>(64)

        val rootPath = rootDir.absolutePath
        val visitedDirs = HashSet<String>(256)
        runCatching { rootDir.canonicalPath }.getOrNull()?.let { visitedDirs.add(it) }
        val stack = ArrayDeque<File>(256)
        stack.add(rootDir)

        fun isInsideSkipTrash(path: String): Boolean {
            if (skipTrashPath.isNullOrEmpty()) return false
            return path == skipTrashPath || path.startsWith(skipTrashPath + File.separator)
        }

        while (stack.isNotEmpty()) {
            ensureActive()
            val dir = stack.removeLast()
            if (isInsideSkipTrash(dir.absolutePath)) continue

            val children = dir.listFiles() ?: continue
            if (children.isEmpty() && dir != rootDir && !dir.name.startsWith(".")) {
                emptyDirs.add(FileUtils.toFileItem(dir, includeChildCount = false))
                continue
            }

            for (child in children) {
                val childPath = child.absolutePath
                if (isInsideSkipTrash(childPath)) continue
                if (child.isDirectory) {
                    val isSymlink = runCatching { java.nio.file.Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                    if (!isSymlink) {
                        val canonical = runCatching { child.canonicalPath }.getOrNull()
                        if (canonical != null && visitedDirs.add(canonical)) {
                            stack.add(child)
                        }
                    }
                } else {
                    scannedFilesCount++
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

                    val rel = childPath.removePrefix(rootPath).trimStart(File.separatorChar)
                    val sepIdx = rel.indexOf(File.separatorChar)
                    if (sepIdx > 0) {
                        val topName = rel.substring(0, sepIdx)
                        val topPath = "$rootPath${File.separator}$topName"
                        val prev = topLevelFolderSizes[topPath]
                        topLevelFolderSizes[topPath] = if (prev == null) size to 1 else (prev.first + size) to (prev.second + 1)
                    }

                    if (size >= largeFileThresholdBytes) {
                        largeFiles.add(FileUtils.toFileItem(child, includeChildCount = false))
                    }

                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext in junkExtensions || name.endsWith("~") || size == 0L) {
                        junkFiles.add(FileUtils.toFileItem(child, includeChildCount = false))
                    }

                    if (size >= 4096L) {
                        filesBySize.getOrPut(size) { ArrayList(2) }.add(child)
                    }
                }
            }
        }

        // 3-stage parallel duplicate detection: size -> head+tail 64KB fingerprint -> full SHA-256
        val duplicateGroups = coroutineScope {
            filesBySize.entries
                .asSequence()
                .filter { it.value.size >= 2 }
                .map { (size, candidates) ->
                    async(hashDispatcher) {
                        val groupsForSize = mutableListOf<DuplicateGroup>()
                        val byFingerprint = candidates.groupBy { file ->
                            runCatching { FileUtils.computeHeadTailFingerprint(file) }.getOrDefault("")
                        }
                        for ((fp, fpMatches) in byFingerprint) {
                            if (fp.isEmpty() || fpMatches.size < 2) continue
                            if (size <= 131_072L) {
                                // Already full SHA-256!
                                groupsForSize.add(
                                    DuplicateGroup(
                                        sha256 = fp,
                                        sizeBytes = size,
                                        files = fpMatches.map { FileUtils.toFileItem(it, includeChildCount = false) }
                                    )
                                )
                            } else {
                                val byFullHash = fpMatches.groupBy { file ->
                                    runCatching { FileUtils.computeDigest(file, "SHA-256") }.getOrDefault("")
                                }
                                for ((fullHash, exactMatches) in byFullHash) {
                                    if (fullHash.isNotEmpty() && exactMatches.size >= 2) {
                                        groupsForSize.add(
                                            DuplicateGroup(
                                                sha256 = fullHash,
                                                sizeBytes = size,
                                                files = exactMatches.map { FileUtils.toFileItem(it, includeChildCount = false) }
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        groupsForSize
                    }
                }
                .toList()
                .awaitAll()
                .flatten()
        }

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

        val largestFolders = topLevelFolderSizes.entries
            .map { (path, pair) ->
                FolderSizeInfo(
                    path = path,
                    name = File(path).name,
                    sizeBytes = pair.first,
                    fileCount = pair.second
                )
            }
            .sortedByDescending { it.sizeBytes }
            .take(15)

        StorageAnalysisResult(
            breakdown = breakdown,
            largeFiles = largeFiles.sortedByDescending { it.size }.take(100),
            duplicateGroups = duplicateGroups.sortedByDescending { it.reclaimableBytes }.take(60),
            emptyDirectories = emptyDirs.sortedBy { it.name.lowercase() }.take(100),
            junkFiles = junkFiles.sortedByDescending { it.size }.take(100),
            largestFolders = largestFolders,
            scannedFilesCount = scannedFilesCount,
            isScanning = false
        )
    }
}
