package org.librecx.explorer

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.LocalFileRepository
import org.librecx.explorer.data.repository.StorageAnalyzerRepository
import java.io.File
import kotlin.system.measureTimeMillis

class PerformanceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun listAndSortTwoThousandFilesIsFast() = runTest {
        val dir = tempFolder.newFolder("many_files")
        for (i in 0 until 2000) {
            File(dir, "item_${String.format("%04d", i)}.txt").createNewFile()
        }
        val repo = LocalFileRepository(context = null)
        var count = 0
        val elapsedMs = measureTimeMillis {
            val list = repo.listDirectory(
                path = dir.absolutePath,
                showHidden = false,
                sortField = SortField.NAME,
                sortOrder = SortOrder.ASCENDING,
                foldersFirst = true
            )
            count = list.size
        }
        assertEquals(2000, count)
        assertTrue("Expected listing 2000 files < 1500ms, took ${elapsedMs}ms", elapsedMs < 1500L)
    }

    @Test
    fun threadLocalFormatDateAndHeadTailFingerprintAreFastAndAccurate() = runTest {
        val now = System.currentTimeMillis()
        val formatMs = measureTimeMillis {
            repeat(10_000) { FileUtils.formatDate(now) }
        }
        assertTrue("Expected 10k date formats < 1000ms, took ${formatMs}ms", formatMs < 1000L)

        // Two 300KB files with identical first 64KB header but different last 64KB tail
        val dir = tempFolder.newFolder("dupes")
        val sameHeader = ByteArray(300_000) { (it % 251).toByte() }
        val diffTail = sameHeader.copyOf().also { it[it.lastIndex - 10] = 0x5A }

        val f1 = File(dir, "video_a.mp4").apply { writeBytes(sameHeader) }
        val f2 = File(dir, "video_a_copy.mp4").apply { writeBytes(sameHeader) }
        val f3 = File(dir, "video_b.mp4").apply { writeBytes(diffTail) }

        assertEquals(FileUtils.computeHeadTailFingerprint(f1), FileUtils.computeHeadTailFingerprint(f2))
        assertNotEquals(FileUtils.computeHeadTailFingerprint(f1), FileUtils.computeHeadTailFingerprint(f3))

        val analysis = StorageAnalyzerRepository().analyze(dir)
        assertEquals(1, analysis.duplicateGroups.size)
        assertEquals(2, analysis.duplicateGroups.first().files.size)
    }

    @Test
    fun streamCopyFiveMegabyteFilePreservesExactHash() = runTest {
        val src = File(tempFolder.root, "large.bin")
        val dst = File(tempFolder.root, "large_copy.bin")
        val chunk = ByteArray(65_536) { (it * 31 % 256).toByte() }
        src.outputStream().use { out -> repeat(80) { out.write(chunk) } } // ~5.2 MB

        var reportedBytes = 0L
        FileUtils.streamCopyFile(src, dst) { delta -> reportedBytes += delta }

        assertEquals(src.length(), dst.length())
        assertEquals(src.length(), reportedBytes)
        assertEquals(FileUtils.computeDigest(src), FileUtils.computeDigest(dst))
    }
}
