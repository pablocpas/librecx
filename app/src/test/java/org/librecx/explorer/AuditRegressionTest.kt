package org.librecx.explorer

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.ConflictAction
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.TrashEntry
import org.librecx.explorer.data.repository.ArchiveEngine
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.LocalFileRepository
import org.librecx.explorer.data.repository.RecycleBinRepository
import org.librecx.explorer.data.repository.StorageAnalyzerRepository
import org.librecx.explorer.service.EmbeddedFtpServer
import org.librecx.explorer.service.EmbeddedHttpServer
import org.librecx.explorer.ui.state.PickRequest
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Regression tests for all critical data-loss, security, and CX-Explorer parity fixes from the audit.
 */
class AuditRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val localRepo = LocalFileRepository(context = null)

    @Test
    fun sameFolderCopyNeverSelfDeletesOnOverwrite() = runBlocking {
        val dir = tempFolder.newFolder("same_dir")
        val original = File(dir, "photo.jpg").apply { writeText("PRECIOUS_DATA") }

        var conflictCalled = false
        val count = localRepo.copyItems(
            sources = listOf(original),
            destinationDir = dir,
            onConflict = {
                conflictCalled = true
                ConflictAction.OVERWRITE to false
            }
        ).getOrThrow()

        assertEquals(1, count)
        assertFalse("CX Explorer parity: copying into same folder must auto-rename without overwrite prompt", conflictCalled)
        assertTrue(original.exists())
        assertEquals("PRECIOUS_DATA", original.readText())
        val copy = File(dir, "photo (1).jpg")
        assertTrue(copy.exists())
        assertEquals("PRECIOUS_DATA", copy.readText())
    }

    @Test
    fun caseOnlyRenameAndShiftedBatchRenameWorkCleanly() = runBlocking {
        val dir = tempFolder.newFolder("rename_dir")
        val f = File(dir, "photo.jpg").apply { writeText("img") }
        val renamed = localRepo.rename(f.absolutePath, "Photo.jpg").getOrThrow()
        assertEquals("Photo.jpg", renamed.name)
        assertTrue(renamed.exists())
        assertEquals("img", renamed.readText())

        // Shifted sequence: file_1.txt -> file_2.txt, file_2.txt -> file_3.txt
        val bDir = tempFolder.newFolder("batch_shift")
        val f1 = File(bDir, "file_1.txt").apply { writeText("one") }
        val f2 = File(bDir, "file_2.txt").apply { writeText("two") }
        val items = listOf(FileUtils.toFileItem(f1), FileUtils.toFileItem(f2))
        val spec = BatchRenameSpec(namePattern = "file_[Número]", extensionPattern = "[Ext]", startNumber = 2, paddingDigits = 1)
        val count = localRepo.batchRename(items, spec).getOrThrow()
        assertEquals(2, count)
        assertEquals("one", File(bDir, "file_2.txt").readText())
        assertEquals("two", File(bDir, "file_3.txt").readText())
        assertFalse(File(bDir, "file_2 (1).txt").exists())
    }

    @Test
    fun deleteAndCopyNeverFollowDirectorySymlinks() = runBlocking {
        val externalDir = tempFolder.newFolder("external_photos")
        val precious = File(externalDir, "family.jpg").apply { writeText("SAFE") }

        val workDir = tempFolder.newFolder("folder_with_symlink")
        File(workDir, "local.txt").writeText("ok")
        val link = File(workDir, "link_to_external")
        Files.createSymbolicLink(link.toPath(), externalDir.toPath())

        // Copy folder containing symlink -> must NOT copy external target or loop
        val copyDest = tempFolder.newFolder("copy_dest")
        localRepo.copyItems(listOf(workDir), copyDest).getOrThrow()
        assertTrue(File(copyDest, "${workDir.name}/local.txt").exists())
        assertFalse(File(copyDest, "${workDir.name}/link_to_external/family.jpg").exists())

        // Delete folder containing symlink -> must unlink symlink without deleting external_photos!
        localRepo.deletePermanently(listOf(workDir)).getOrThrow()
        assertFalse(workDir.exists())
        assertTrue("External symlink target must NEVER be deleted!", precious.exists())
        assertEquals("SAFE", precious.readText())
    }

    @Test
    fun recycleBinBlocksAncestorTrashHandlesLongNamesAndTamperedManifest() = runBlocking {
        val parent = tempFolder.newFolder("storage_sim")
        val trashDir = File(parent, "Android/data/org.librecx.explorer/files/.librecx_trash").apply { mkdirs() }
        val repo = RecycleBinRepository(trashDir)

        // Attempt to trash ancestor directory containing the recycle bin itself -> must be ignored safely
        val ancestor = File(parent, "Android")
        assertEquals(0, repo.moveToTrash(listOf(ancestor)).getOrThrow())
        assertTrue(ancestor.exists())
        assertTrue(trashDir.exists())

        // Very long filename (230 bytes) -> must succeed without ENAMETOOLONG
        val longName = "a".repeat(225) + ".txt"
        val longFile = File(parent, longName).apply { writeText("long_ok") }
        assertEquals(1, repo.moveToTrash(listOf(longFile)).getOrThrow())
        assertFalse(longFile.exists())
        val entry = repo.listTrash().single()
        val restored = repo.restore(entry).getOrThrow()
        assertEquals("long_ok", restored.readText())

        // Tampered trashedFileName traversal -> must be rejected
        val victim = File(parent, "victim.txt").apply { writeText("KEEP") }
        val evilEntry = TrashEntry(
            id = "evil",
            originalPath = victim.absolutePath,
            originalName = "victim.txt",
            trashedFileName = "../../../../../victim.txt",
            isDirectory = false,
            sizeBytes = 4,
            deletedAtMillis = 1L
        )
        assertTrue(repo.restore(evilEntry).isFailure)
        assertTrue(victim.exists())
    }

    @Test
    fun storageAnalyzerProtectsNomediaAndIgnoresFileSymlinksAsDuplicates() = runBlocking {
        val root = tempFolder.newFolder("analyzer_safe")
        val nomedia = File(root, ".nomedia").apply { createNewFile() }
        val emptyMarker = File(root, "empty_keep.txt").apply { createNewFile() }
        val realJunk = File(root, "old_cache.tmp").apply { writeText("junk") }

        val payload = ByteArray(8192) { (it % 97).toByte() }
        val realFile = File(root, "photo.jpg").apply { writeBytes(payload) }
        val fileSymlink = File(root, "photo_link.jpg")
        Files.createSymbolicLink(fileSymlink.toPath(), realFile.toPath())

        val result = StorageAnalyzerRepository().analyze(root)

        assertFalse(".nomedia must NEVER be flagged as junk", result.junkFiles.any { it.name == nomedia.name })
        assertFalse("Generic 0-byte files must not be flagged as junk", result.junkFiles.any { it.name == emptyMarker.name })
        assertTrue("Real .tmp junk must still be detected", result.junkFiles.any { it.name == realJunk.name })
        assertTrue("Symlink to a regular file must NOT create a false duplicate group", result.duplicateGroups.isEmpty())
    }

    @Test
    fun embeddedFtpServerBlocksBlankDeleRmdNonEmptyDirsAndAuthLeak() {
        val root = tempFolder.newFolder("ftp_hardened")
        val sub = File(root, "folder").apply { mkdirs() }
        File(sub, "keep.txt").writeText("important")

        val server = EmbeddedFtpServer(
            rootDir = root,
            port = 0,
            anonymous = false,
            username = "admin",
            password = "secret",
            readOnly = false,
            bindAddress = InetAddress.getLoopbackAddress()
        )
        server.start()
        try {
            Socket("127.0.0.1", server.actualPort).use { sock ->
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val writer = PrintWriter(OutputStreamWriter(sock.getOutputStream()), true)
                fun cmd(c: String): String {
                    writer.print("$c\r\n"); writer.flush()
                    return reader.readLine()
                }
                assertTrue(reader.readLine().startsWith("220"))
                assertTrue(cmd("USER admin").startsWith("331"))
                assertTrue(cmd("PASS secret").startsWith("230"))

                // Blank DELE / RMD inside subfolder must NOT wipe currentDir!
                assertTrue(cmd("CWD /folder").startsWith("250"))
                assertTrue(cmd("DELE").startsWith("501"))
                assertTrue(cmd("RMD").startsWith("501"))
                assertTrue(sub.exists() && File(sub, "keep.txt").exists())

                // DELE on directory and RMD on non-empty directory must fail
                assertTrue(cmd("CWD /").startsWith("250"))
                assertTrue(cmd("DELE folder").startsWith("550"))
                assertTrue(cmd("RMD folder").startsWith("550"))
                assertTrue(File(sub, "keep.txt").exists())

                // New USER must reset authentication state!
                assertTrue(cmd("USER intruder").startsWith("331"))
                assertTrue(cmd("PASS wrong").startsWith("530"))
                assertTrue(cmd("PWD").startsWith("530"))
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun embeddedHttpServerBlocksXssCsrfPlusPathsAndSuffixRange() {
        val root = tempFolder.newFolder("http_hardened")
        val evilDir = File(root, "</script><script>alert(1)</script>").apply { mkdirs() }
        File(root, "report.html").writeText("<html><script>alert(1)</script></html>")
        File(root, "C++.txt").writeText("0123456789")

        val server = EmbeddedHttpServer(
            rootDir = root,
            port = 0,
            anonymous = true,
            readOnly = false,
            bindAddress = InetAddress.getLoopbackAddress()
        )
        server.start()
        try {
            val base = "http://127.0.0.1:${server.actualPort}"

            // 1. HTML file served with sandbox CSP + nosniff + attachment
            val htmlConn = URL("$base/report.html").openConnection() as HttpURLConnection
            assertEquals(200, htmlConn.responseCode)
            assertEquals("nosniff", htmlConn.getHeaderField("X-Content-Type-Options"))
            assertEquals("sandbox", htmlConn.getHeaderField("Content-Security-Policy"))
            assertEquals("attachment", htmlConn.getHeaderField("Content-Disposition"))

            // 2. Literal '+' in URL path works + suffix Range bytes=-4
            val plusConn = URL("$base/C++.txt").openConnection() as HttpURLConnection
            plusConn.setRequestProperty("Range", "bytes=-4")
            assertEquals(206, plusConn.responseCode)
            assertEquals("6789", plusConn.inputStream.readBytes().toString(Charsets.UTF_8))

            // 3. Cross-origin CSRF POST rejected with 403 (raw socket because JDK HttpURLConnection strips Origin/Sec-Fetch-*)
            Socket("127.0.0.1", server.actualPort).use { sock ->
                val req = "POST /upload?dir=%2F&name=pwn.txt HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:${server.actualPort}\r\n" +
                    "Origin: https://evil.example\r\n" +
                    "Sec-Fetch-Site: cross-site\r\n" +
                    "Content-Length: 4\r\n" +
                    "Connection: close\r\n\r\nevil"
                sock.getOutputStream().write(req.toByteArray(Charsets.US_ASCII))
                sock.getOutputStream().flush()
                val statusLine = BufferedReader(InputStreamReader(sock.getInputStream())).readLine()
                assertTrue("Expected 403 Forbidden for cross-origin CSRF POST, got: $statusLine", statusLine.contains("403"))
            }
            assertFalse(File(root, "pwn.txt").exists())

            // 4. Directory named with </script> breakout does not inject raw tag into HTML
            if (evilDir.exists()) {
                val dirConn = URL("$base/%3C%2Fscript%3E%3Cscript%3Ealert(1)%3C%2Fscript%3E").openConnection() as HttpURLConnection
                if (dirConn.responseCode == 200) {
                    val body = dirConn.inputStream.bufferedReader().readText()
                    assertFalse(body.contains("<script>alert(1)</script>"))
                }
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun archiveEngineBlocksBackslashZipSlipAndDecompressesMultiMemberGzip() = runBlocking {
        val work = tempFolder.newFolder("archive_sec")
        val evilZip = File(work, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("..\\..\\escaped.txt"))
            zos.write("pwn".toByteArray())
            zos.closeEntry()
        }
        val outDir = File(work, "out")
        val res = ArchiveEngine.extract(evilZip, outDir)
        assertTrue("Backslash Zip Slip must be rejected", res.isFailure)
        assertFalse(File(work, "escaped.txt").exists())

        // Multi-member concatenated gzip
        val multiGz = File(work, "multi.txt.gz")
        FileOutputStream(multiGz).use { fos ->
            GZIPOutputStream(fos).apply { write("PART1-".toByteArray()); finish() }
            GZIPOutputStream(fos).apply { write("PART2".toByteArray()); finish() }
        }
        val gzOut = File(work, "gz_out")
        ArchiveEngine.extract(multiGz, gzOut).getOrThrow()
        assertEquals("PART1-PART2", File(gzOut, "multi.txt").readText())
    }

    @Test
    fun pickRequestHandlesParameterizedMimeTypes() {
        val req = PickRequest(listOf("text/plain; charset=utf-8"), allowMultiple = false)
        val item = FileItem(path = "/a.txt", name = "a.txt", isDirectory = false, size = 10, lastModified = 0, mimeType = "text/plain; charset=utf-8")
        assertTrue(req.accepts(item))
        val blankMime = FileItem(path = "/b.txt", name = "b.txt", isDirectory = false, size = 10, lastModified = 0, mimeType = "")
        assertTrue(req.accepts(blankMime))
    }

    @Test
    fun smbSrvSvcBindAndNetrShareEnumRequestPdusBuildWithoutOverflow() {
        val bind = org.librecx.explorer.data.repository.RemoteFileRepository.buildSrvSvcBindPdu()
        assertEquals(72, bind.size)
        assertEquals(11, bind[2].toInt() and 0xFF) // BIND PDU

        for (host in listOf("192.168.1.10", "10.0.0.1", "my-nas.local", "192.168.100.254")) {
            val req = org.librecx.explorer.data.repository.RemoteFileRepository.buildNetrShareEnumRequestPdu(host)
            assertTrue(req.size > 48)
            assertEquals(0, req[2].toInt() and 0xFF) // REQUEST PDU
            val fragLen = (req[8].toInt() and 0xFF) or ((req[9].toInt() and 0xFF) shl 8)
            assertEquals(req.size, fragLen)
            val opnum = (req[22].toInt() and 0xFF) or ((req[23].toInt() and 0xFF) shl 8)
            assertEquals(15, opnum) // NetrShareEnum
        }
    }

    @Test
    fun ftpMlsdAndWindowsUnixListParsersHandleEdgeCases() {
        val dir = org.librecx.explorer.data.repository.RemoteFileRepository.parseMlsdLine(
            "/media",
            "type=dir;modify=20260501123045; Películas 2026"
        )
        assertNotNull(dir)
        assertTrue(dir!!.isDirectory)
        assertEquals("Películas 2026", dir.name)
        assertEquals("/media/Películas 2026", dir.path)
        assertTrue(dir.lastModified > 0L)

        val file = org.librecx.explorer.data.repository.RemoteFileRepository.parseMlsdLine(
            "/",
            "type=file;size=4096;modify=20260501123045; notes.txt"
        )
        assertNotNull(file)
        assertFalse(file!!.isDirectory)
        assertEquals(4096L, file.size)
        assertEquals("/notes.txt", file.path)

        // cdir / pdir entries must be skipped
        assertNull(org.librecx.explorer.data.repository.RemoteFileRepository.parseMlsdLine("/", "type=cdir; ."))
        assertNull(org.librecx.explorer.data.repository.RemoteFileRepository.parseMlsdLine("/", "type=pdir; .."))

        // Windows / IIS LIST format
        val winDir = org.librecx.explorer.data.repository.RemoteFileRepository.parseFtpListLine(
            "/",
            "05-12-26  03:15PM       <DIR>          Shared Docs"
        )
        assertNotNull(winDir)
        assertTrue(winDir!!.isDirectory)
        assertEquals("Shared Docs", winDir.name)

        val winFile = org.librecx.explorer.data.repository.RemoteFileRepository.parseFtpListLine(
            "/Shared Docs",
            "05-12-26  03:15PM                12345 Report Final.pdf"
        )
        assertNotNull(winFile)
        assertFalse(winFile!!.isDirectory)
        assertEquals(12345L, winFile.size)
        assertEquals("Report Final.pdf", winFile.name)

        // Unix symlink LIST format ("name -> target")
        val sym = org.librecx.explorer.data.repository.RemoteFileRepository.parseFtpListLine(
            "/",
            "lrwxrwxrwx 1 root root 11 Jan 01 12:00 latest -> releases/v2"
        )
        assertNotNull(sym)
        assertEquals("latest", sym!!.name)
        assertTrue(sym.isDirectory)
    }

    @Test
    fun webDavMultiStatusParsesModifiedDateAndKeepsSameNameSubfolder() {
        val repo = org.librecx.explorer.data.repository.RemoteFileRepository()
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/dav/docs/</D:href>
                <D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/docs/docs/</D:href>
                <D:propstat><D:prop>
                  <D:resourcetype><D:collection/></D:resourcetype>
                  <D:getlastmodified>Tue, 05 May 2026 10:20:30 GMT</D:getlastmodified>
                </D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/dav/docs/readme.txt</D:href>
                <D:propstat><D:prop>
                  <D:resourcetype/>
                  <D:getcontentlength>512</D:getcontentlength>
                  <D:getlastmodified>Tue, 05 May 2026 10:20:30 GMT</D:getlastmodified>
                </D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val items = repo.parseWebDavMultiStatus(xml, "/dav/docs")
        assertEquals(2, items.size)
        assertTrue("Child folder /dav/docs/docs must NOT be skipped as self", items.any { it.isDirectory && it.name == "docs" })
        val readme = items.first { it.name == "readme.txt" }
        assertEquals(512L, readme.size)
        assertTrue("WebDAV getlastmodified should parse to non-zero epoch ms", readme.lastModified > 0L)
    }

    @Test
    fun ftpClientListsUtf8FilesViaPassiveFallbackOnEmbeddedServer() = runBlocking {
        val root = tempFolder.newFolder("ftp_client_root")
        File(root, "Música").mkdirs()
        File(root, "Canción.txt").writeText("hola")
        val port = java.net.ServerSocket(0).use { it.localPort }
        val server = EmbeddedFtpServer(
            rootDir = root,
            port = port,
            anonymous = true,
            username = "",
            password = "",
            readOnly = true
        )
        server.start()
        try {
            val repo = org.librecx.explorer.data.repository.RemoteFileRepository()
            val loc = org.librecx.explorer.data.model.NetworkLocation(
                id = "ftp-test",
                name = "Local FTP",
                protocol = org.librecx.explorer.data.model.NetworkProtocol.FTP,
                host = "127.0.0.1",
                port = port,
                anonymous = true,
                ftpPassive = true,
                encoding = "UTF-8"
            )
            val items = repo.listRemoteDirectory(loc, "/").getOrThrow()
            assertEquals(2, items.size)
            assertTrue(items.any { it.isDirectory && it.name == "Música" })
            assertTrue(items.any { !it.isDirectory && it.name == "Canción.txt" })
        } finally {
            server.stop()
        }
    }

    @Test
    fun fileTransferServiceComputesDeterminatePercentFromBytesOrCounts() {
        val byBytes = org.librecx.explorer.data.model.FileOperationProgress(
            title = "Copying",
            currentFileName = "movie.mkv",
            processedCount = 1,
            totalCount = 4,
            bytesProcessed = 500L,
            totalBytes = 1000L
        )
        assertEquals(50, org.librecx.explorer.service.FileTransferService.computePercent(byBytes))

        val byCount = org.librecx.explorer.data.model.FileOperationProgress(
            title = "Copying",
            currentFileName = "doc.pdf",
            processedCount = 3,
            totalCount = 4,
            bytesProcessed = 0L,
            totalBytes = 0L
        )
        assertEquals(75, org.librecx.explorer.service.FileTransferService.computePercent(byCount))

        val keyA = org.librecx.explorer.data.repository.ThumbnailMemoryCache.remoteThumbKey("loc1", "/a.jpg", 100L, 50L)
        val keyB = org.librecx.explorer.data.repository.ThumbnailMemoryCache.remoteThumbKey("loc1", "/a.jpg", 200L, 50L)
        assertTrue(keyA != keyB)
    }
}
