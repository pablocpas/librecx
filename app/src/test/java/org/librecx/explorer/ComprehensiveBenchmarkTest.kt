package org.librecx.explorer

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.repository.ArchiveEngine
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.LocalFileRepository
import org.librecx.explorer.data.repository.StorageAnalyzerRepository
import org.librecx.explorer.service.EmbeddedFtpServer
import org.librecx.explorer.service.EmbeddedHttpServer
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.nio.file.Files
import java.util.Locale
import kotlin.system.measureNanoTime

/**
 * Full-spectrum engine benchmark suite measuring real latency, throughput (MB/s),
 * and speedups across every core file-explorer workload.
 */
class ComprehensiveBenchmarkTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun ms(nanos: Long): Double = nanos / 1_000_000.0

    @Test
    fun runAllEngineBenchmarks() = runBlocking {
        val repo = LocalFileRepository(context = null)
        val analyzer = StorageAnalyzerRepository()
        val results = StringBuilder()
        results.appendLine("================ LIBRECX ENGINE BENCHMARKS ================")

        // 1. Directory Listing: 100 / 1,000 / 5,000 files (Fast path vs legacy toFileItem)
        for (count in listOf(100, 1000, 5000)) {
            val dir = tempFolder.newFolder("list_$count")
            repeat(count) { i ->
                if (i % 10 == 0) File(dir, "folder_%04d".format(i)).mkdir()
                else File(dir, "photo_%04d.jpg".format(i)).writeBytes(ByteArray(32))
            }
            // Warmup
            repo.listDirectory(dir.absolutePath, false, SortField.NAME, SortOrder.ASCENDING, true)

            val fastRuns = (1..5).map {
                measureNanoTime {
                    val items = repo.listDirectory(dir.absolutePath, false, SortField.NAME, SortOrder.ASCENDING, true)
                    assertEquals(count, items.size)
                }
            }.sorted()
            val fastMedianMs = ms(fastRuns[fastRuns.size / 2])

            val legacyNanos = measureNanoTime {
                val files = dir.listFiles().orEmpty()
                val legacyItems = files.map { FileUtils.toFileItem(it, includeChildCount = true) }
                FileUtils.sortFiles(legacyItems, SortField.NAME, SortOrder.ASCENDING, true)
            }
            val legacyMs = ms(legacyNanos)
            val speedup = if (fastMedianMs > 0.0) legacyMs / fastMedianMs else 1.0
            results.appendLine(
                String.format(
                    Locale.US,
                    "BENCH_LIST_%d: fast=%.2f ms | legacy=%.2f ms | speedup=%.2fx",
                    count, fastMedianMs, legacyMs, speedup
                )
            )
        }

        // 2. Async Subdirectory Child Count (40 dirs x 50 files = 2,000 entries via NIO DirectoryStream)
        val subRoot = tempFolder.newFolder("subcount_bench")
        val subPaths = (1..40).map { d ->
            val sd = File(subRoot, "sub_$d").apply { mkdir() }
            repeat(50) { f -> File(sd, "f_$f.txt").writeBytes(ByteArray(8)) }
            sd.absolutePath
        }
        val childCountMs = ms(measureNanoTime {
            val counts = repo.countImmediateChildrenFast(subPaths)
            assertEquals(40, counts.size)
            assertTrue(counts.values.all { it == 50 })
        })
        results.appendLine(String.format(Locale.US, "BENCH_CHILD_COUNT_40x50: %.2f ms", childCountMs))

        // 3. Recursive Search + Symlink-Safe Folder Properties on 3,000 nested files
        val treeRoot = tempFolder.newFolder("tree_3000")
        val folders = (1..30).map { i -> File(treeRoot, "dir_%02d/sub_%02d".format(i, i)).apply { mkdirs() } }
        var idx = 0
        for (f in folders) {
            repeat(100) { j ->
                val ext = when (j % 5) {
                    0 -> "jpg"
                    1 -> "mp4"
                    2 -> "pdf"
                    3 -> "tmp"
                    else -> "txt"
                }
                val prefix = if (idx % 250 == 0) "target_report_" else "item_"
                File(f, "${prefix}${idx}.$ext").writeBytes(ByteArray(if (ext == "tmp") 0 else 512))
                idx++
            }
        }
        // Add symlink loop to verify zero stall
        runCatching { Files.createSymbolicLink(File(folders.first(), "loop").toPath(), treeRoot.toPath()) }

        val searchMs = ms(measureNanoTime {
            val hits = repo.searchDirectory(treeRoot.absolutePath, "target_report", false, SearchFilter())
            assertTrue(hits.size >= 10)
        })
        val propsMs = ms(measureNanoTime {
            val (sz, cnt) = FileUtils.calculateDirectorySizeCancellable(treeRoot)
            assertEquals(3000, cnt)
            assertTrue(sz > 0L)
        })
        results.appendLine(String.format(Locale.US, "BENCH_SEARCH_3000: %.2f ms", searchMs))
        results.appendLine(String.format(Locale.US, "BENCH_PROPERTIES_3000: %.2f ms", propsMs))

        // 4. High-Throughput Streaming Copy (50 MB file, 256 KB buffer)
        val copyDir = tempFolder.newFolder("copy_bench")
        val bigFile = File(copyDir, "source_50mb.bin")
        val chunk1Mb = ByteArray(1024 * 1024) { (it % 251).toByte() }
        bigFile.outputStream().use { fos -> repeat(50) { fos.write(chunk1Mb) } }
        val destFile = File(copyDir, "dest_50mb.bin")
        val copyMs = ms(measureNanoTime {
            FileUtils.streamCopyFile(bigFile, destFile)
        })
        val copyMbps = 50.0 / (copyMs / 1000.0)
        assertEquals(bigFile.length(), destFile.length())
        results.appendLine(String.format(Locale.US, "BENCH_COPY_50MB: %.2f ms (%.1f MB/s)", copyMs, copyMbps))

        // 5. Archive Engine: ZIP Plain & AES-256 Encrypted (10 MB across 50 files)
        val arcSrc = tempFolder.newFolder("arc_src")
        val block200k = ByteArray(200 * 1024) { ((it * 31) % 256).toByte() }
        val arcFiles = (1..50).map { i -> File(arcSrc, "doc_$i.dat").apply { writeBytes(block200k) } }
        val plainZip = File(tempFolder.root, "bench_plain.zip")
        val encZip = File(tempFolder.root, "bench_aes256.zip")
        val outPlain = tempFolder.newFolder("out_plain")
        val outEnc = tempFolder.newFolder("out_enc")

        val zipCompMs = ms(measureNanoTime {
            assertTrue(ArchiveEngine.compressToZip(arcFiles, plainZip, null).isSuccess)
        })
        val zipExtMs = ms(measureNanoTime {
            assertTrue(ArchiveEngine.extract(plainZip, outPlain, null).isSuccess)
        })
        val aesCompMs = ms(measureNanoTime {
            assertTrue(ArchiveEngine.compressToZip(arcFiles, encZip, "LibreCX#2026").isSuccess)
        })
        val aesExtMs = ms(measureNanoTime {
            assertTrue(ArchiveEngine.extract(encZip, outEnc, "LibreCX#2026").isSuccess)
        })
        results.appendLine(
            String.format(
                Locale.US,
                "BENCH_ZIP_10MB: compress=%.2f ms (%.1f MB/s) | extract=%.2f ms (%.1f MB/s)",
                zipCompMs, 10.0 / (zipCompMs / 1000.0), zipExtMs, 10.0 / (zipExtMs / 1000.0)
            )
        )
        results.appendLine(
            String.format(
                Locale.US,
                "BENCH_ZIP_AES256_10MB: compress=%.2f ms (%.1f MB/s) | extract=%.2f ms (%.1f MB/s)",
                aesCompMs, 10.0 / (aesCompMs / 1000.0), aesExtMs, 10.0 / (aesExtMs / 1000.0)
            )
        )

        // 6. Storage Analyzer + 3-Stage Parallel Duplicate Detection (2,000 files + 200 duplicates)
        val anRoot = tempFolder.newFolder("analyzer_2200")
        val dupPayload = ByteArray(16_384) { (it % 199).toByte() }
        repeat(1000) { i ->
            val payload = ByteArray(5000 + i) { ((it + i) % 251).toByte() }
            File(anRoot, "u_$i.dat").writeBytes(payload)
        }
        repeat(200) { i ->
            val sub = File(anRoot, "dup_${i % 10}").apply { mkdirs() }
            File(sub, "dup_copy_$i.bin").writeBytes(dupPayload)
        }
        repeat(50) { i -> File(anRoot, "empty_$i").mkdir() }
        val anMs = ms(measureNanoTime {
            val res = analyzer.analyze(anRoot)
            assertEquals(1200, res.scannedFilesCount)
            assertTrue(res.duplicateGroups.isNotEmpty())
            assertEquals(50, res.emptyDirectories.size)
        })
        results.appendLine(
            String.format(
                Locale.US,
                "BENCH_ANALYZER_1200_DUPS: %.2f ms (%.0f files/s)",
                anMs, 1200.0 / (anMs / 1000.0)
            )
        )

        // 7. Batch Rename Preview + Execution (1,000 files)
        val brDir = tempFolder.newFolder("batch_rename_1000")
        repeat(1000) { i -> File(brDir, "IMG_$i.jpg").writeBytes(ByteArray(4)) }
        val brItems = repo.listDirectory(brDir.absolutePath, false, SortField.NAME, SortOrder.ASCENDING, true)
        val spec = BatchRenameSpec(namePattern = "Vacaciones_[Número fijo]", extensionPattern = "[Ext]", startNumber = 1, paddingDigits = 4)
        val brPreviewMs = ms(measureNanoTime {
            val prev = FileUtils.computeBatchRenamePreview(brItems, spec)
            assertEquals(1000, prev.size)
        })
        val brExecMs = ms(measureNanoTime {
            assertEquals(1000, repo.batchRename(brItems, spec).getOrThrow())
        })
        results.appendLine(
            String.format(Locale.US, "BENCH_BATCH_RENAME_1000: preview=%.2f ms | rename=%.2f ms", brPreviewMs, brExecMs)
        )

        // 8. Embedded HTTP & FTP Server Throughput (10 MB loopback transfer)
        val srvDir = tempFolder.newFolder("srv_bench")
        val srvFile = File(srvDir, "stream_10mb.bin")
        srvFile.outputStream().use { fos -> repeat(10) { fos.write(chunk1Mb) } }

        val httpServer = EmbeddedHttpServer(srvDir, port = 0, anonymous = true, bindAddress = InetAddress.getLoopbackAddress())
        httpServer.start()
        val httpMs = try {
            measureNanoTime {
                val conn = URL("http://127.0.0.1:${httpServer.actualPort}/stream_10mb.bin").openConnection() as HttpURLConnection
                assertEquals(200, conn.responseCode)
                val bytes = conn.inputStream.readBytes()
                assertEquals(10 * 1024 * 1024, bytes.size)
            }
        } finally {
            httpServer.stop()
        }
        val httpThroughput = 10.0 / (ms(httpMs) / 1000.0)

        val ftpServer = EmbeddedFtpServer(srvDir, port = 0, anonymous = true, bindAddress = InetAddress.getLoopbackAddress())
        ftpServer.start()
        val ftpMs = try {
            measureNanoTime {
                Socket("127.0.0.1", ftpServer.actualPort).use { ctrl ->
                    val reader = BufferedReader(InputStreamReader(ctrl.getInputStream()))
                    val writer = PrintWriter(OutputStreamWriter(ctrl.getOutputStream()), true)
                    reader.readLine() // 220
                    writer.print("USER anonymous\r\n"); writer.flush(); reader.readLine()
                    writer.print("TYPE I\r\n"); writer.flush(); reader.readLine()
                    writer.print("PASV\r\n"); writer.flush()
                    val pasv = reader.readLine()
                    val m = Regex("\\((\\d+),(\\d+),(\\d+),(\\d+),(\\d+),(\\d+)\\)").find(pasv)!!
                    val port = m.groupValues[5].toInt() * 256 + m.groupValues[6].toInt()
                    val dataSock = Socket("127.0.0.1", port)
                    writer.print("RETR stream_10mb.bin\r\n"); writer.flush()
                    reader.readLine() // 150
                    val total = dataSock.use { it.getInputStream().readBytes().size }
                    assertEquals(10 * 1024 * 1024, total)
                    reader.readLine() // 226
                    writer.print("QUIT\r\n"); writer.flush()
                }
            }
        } finally {
            ftpServer.stop()
        }
        val ftpThroughput = 10.0 / (ms(ftpMs) / 1000.0)

        results.appendLine(String.format(Locale.US, "BENCH_HTTP_SERVER_10MB: %.2f ms (%.1f MB/s)", ms(httpMs), httpThroughput))
        results.appendLine(String.format(Locale.US, "BENCH_FTP_SERVER_10MB: %.2f ms (%.1f MB/s)", ms(ftpMs), ftpThroughput))
        results.appendLine("===========================================================")
        println(results.toString())
    }
}
