package org.librecx.explorer

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.StorageScanProgress
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.StorageAnalyzerRepository
import java.io.File

class StorageAnalyzerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detectsDuplicatesLargeFilesJunkAndEmptyFolders() = runTest {
        val root = tempFolder.root
        val payload = ByteArray(8192) { (it % 127).toByte() }

        val dir1 = File(root, "Photos").apply { mkdirs() }
        val dir2 = File(root, "Backups").apply { mkdirs() }
        val emptyDir = File(root, "UnusedEmpty").apply { mkdirs() }

        File(dir1, "pic1.jpg").writeBytes(payload)
        File(dir2, "pic1_copy.jpg").writeBytes(payload)
        File(dir1, "big.mp4").writeBytes(ByteArray(20_000) { 1 })
        File(root, "cache.tmp").writeText("temporary junk")

        val analyzer = StorageAnalyzerRepository()
        val result = analyzer.analyze(rootDir = root, largeFileThresholdBytes = 15_000L)

        assertEquals(4, result.scannedFilesCount)
        assertEquals(1, result.largeFiles.size)
        assertEquals("big.mp4", result.largeFiles.first().name)
        assertEquals(1, result.duplicateGroups.size)
        assertEquals(2, result.duplicateGroups.first().files.size)
        assertEquals(8192L, result.duplicateGroups.first().reclaimableBytes)
        assertTrue(result.emptyDirectories.any { it.path == emptyDir.absolutePath })
        assertTrue(result.junkFiles.any { it.name == "cache.tmp" })
        val photos = result.largestFolders.first()
        assertEquals(dir1.absolutePath, photos.path)
        assertEquals(28_192L, photos.sizeBytes)
        assertEquals(2, photos.fileCount)
    }

    @Test
    fun reportsProgressForScanningAndBothDuplicateChecks() = runTest {
        val root = tempFolder.root
        val bytes = ByteArray(256 * 1024) { (it % 251).toByte() }
        val original = File(root, "original.bin").apply { writeBytes(bytes) }
        File(root, "copy.bin").writeBytes(bytes)
        bytes[bytes.size / 2] = 0
        File(root, "different-middle.bin").writeBytes(bytes)
        File(root, "different-size.bin").writeBytes(ByteArray(8_192))

        val progress = mutableListOf<StorageScanProgress>()
        val result = StorageAnalyzerRepository().analyze(root, onProgress = { progress.add(it) })

        val scans = progress.filterIsInstance<StorageScanProgress.ScanningFiles>()
        assertEquals(0, scans.first().scannedFiles)
        assertEquals(4, scans.last().scannedFiles)

        val checks = progress.filterIsInstance<StorageScanProgress.CheckingDuplicates>()
        for (verifyingContents in listOf(false, true)) {
            val phase = checks.filter { it.verifyingContents == verifyingContents }
            assertEquals(StorageScanProgress.CheckingDuplicates(0, 3, 0f, verifyingContents), phase.first())
            assertEquals(StorageScanProgress.CheckingDuplicates(3, 3, 1f, verifyingContents), phase.last())
            assertTrue(phase.zipWithNext().all { (previous, next) ->
                previous.checkedFiles <= next.checkedFiles && previous.fraction <= next.fraction
            })
        }

        val duplicates = result.duplicateGroups.single()
        assertEquals(FileUtils.computeDigest(original), duplicates.sha256)
        assertEquals(setOf("original.bin", "copy.bin"), duplicates.files.map { it.name }.toSet())
        assertNull(result.progress)
    }
}
