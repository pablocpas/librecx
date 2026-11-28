package org.librecx.explorer

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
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
        assertTrue(result.largestFolders.isNotEmpty())
    }
}
