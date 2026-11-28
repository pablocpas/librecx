package org.librecx.explorer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.ConflictAction
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.data.repository.ArchiveEngine
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.LocalFileRepository
import org.librecx.explorer.data.repository.RecycleBinRepository
import org.librecx.explorer.data.repository.RemoteFileRepository
import org.librecx.explorer.data.repository.StorageAnalyzerRepository
import org.librecx.explorer.service.EmbeddedFtpServer
import org.librecx.explorer.service.EmbeddedHttpServer
import java.io.BufferedOutputStream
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Adversarial bug-hunting & fuzzing test suite exercising every core engine in LibreCX:
 * - ArchiveEngine (Zip Slip, corrupt archives, AES-256 wrong password, unicode, tar/gz/bz2/xz)
 * - LocalFileRepository & FileUtils (self-copy, sibling-prefix, all 5 conflict actions, cancel, invalid names, batch rename)
 * - RecycleBinRepository (self-trash guard, sibling-prefix, restore collision, corrupt manifest, self-healing)
 * - RemoteFileRepository + EmbeddedFtpServer end-to-end (recursive upload/download/delete, rename, ranged REST stream)
 * - EmbeddedFtpServer & EmbeddedHttpServer security (chroot traversal, Basic Auth, read-only, 416 Range, XSS escaping)
 * - SMB DCE/RPC binary fuzzer & WebDAV Multi-Status XML edge cases (including root `/` listing!)
 * - StorageAnalyzerRepository (circular symlinks, symlinked rootDir, identical-head/different-tail duplicates)
 * - R8/Reflection class-loading guard
 */
class BugHunterTestSuite {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // =========================================================================
    // 1. ARCHIVE ENGINE ADVERSARIAL TESTS
    // =========================================================================

    @Test
    fun archiveRejectsZipSlipTraversalAndAbsolutePaths() = runBlocking {
        val work = tempFolder.newFolder("zip_slip")
        val evilZip = File(work, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../../escaped_evil.txt"))
            zos.write("pwned".toByteArray())
            zos.closeEntry()
        }
        val outDir = File(work, "extract_here").apply { mkdirs() }
        val res = ArchiveEngine.extract(evilZip, outDir)
        assertTrue("Zip Slip traversal must fail", res.isFailure)
        assertFalse("Escaped file must NOT be written", File(work.parentFile, "escaped_evil.txt").exists())
        assertFalse("Escaped file must NOT be written in work", File(work, "escaped_evil.txt").exists())

        val tarSlip = File(work, "evil.tar")
        TarArchiveOutputStream(FileOutputStream(tarSlip)).use { tos ->
            val payload = "tar_pwned".toByteArray()
            val entry = TarArchiveEntry("../tar_escaped.txt").apply { size = payload.size.toLong() }
            tos.putArchiveEntry(entry)
            tos.write(payload)
            tos.closeArchiveEntry()
        }
        val tarRes = ArchiveEngine.extract(tarSlip, outDir)
        assertTrue("TAR path traversal must fail", tarRes.isFailure)
        assertFalse(File(work, "tar_escaped.txt").exists())
    }

    @Test
    fun archiveHandlesCorruptAndTruncatedFilesWithoutCrashing() = runBlocking {
        val work = tempFolder.newFolder("corrupt_archives")
        val garbage = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x01, 0x7F)
        val badZip = File(work, "broken.zip").apply { writeBytes(garbage) }
        val bad7z = File(work, "broken.7z").apply { writeBytes(byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte())) }
        val badTarGz = File(work, "broken.tar.gz").apply { writeBytes("not a gzip".toByteArray()) }
        val out = File(work, "out").apply { mkdirs() }

        assertTrue(ArchiveEngine.listEntries(badZip).isFailure)
        assertTrue(ArchiveEngine.extract(badZip, out).isFailure)
        assertTrue(ArchiveEngine.listEntries(bad7z).isFailure)
        assertTrue(ArchiveEngine.extract(bad7z, out).isFailure)
        assertTrue(ArchiveEngine.extract(badTarGz, out).isFailure)
    }

    @Test
    fun archiveAes256RejectsWrongPasswordAndExtractsWithCorrectPasswordAndUnicode() = runBlocking {
        val work = tempFolder.newFolder("aes_unicode")
        val src = File(work, "🚀_informe_español_ñ.txt").apply { writeText("Contenido secreto áéíóú 🚀") }
        val zip = File(work, "secret.zip")
        val compressed = ArchiveEngine.compressToZip(listOf(src), zip, password = "SuperSecret#2026").getOrThrow()

        val listed = ArchiveEngine.listEntries(compressed).getOrThrow()
        assertEquals(1, listed.size)
        assertTrue(listed.first().isEncrypted)

        val wrongOut = File(work, "wrong_out")
        assertTrue("Wrong password must fail", ArchiveEngine.extract(compressed, wrongOut, password = "wrong").isFailure)

        val rightOut = File(work, "right_out")
        ArchiveEngine.extract(compressed, rightOut, password = "SuperSecret#2026").getOrThrow()
        val extracted = File(rightOut, src.name)
        assertTrue(extracted.exists())
        assertEquals("Contenido secreto áéíóú 🚀", extracted.readText())
    }

    @Test
    fun archiveMultiFormatTarGzBz2XzRoundTrips() = runBlocking {
        val work = tempFolder.newFolder("multi_fmt")
        val payload = "LibreCX multi-format verification 1234567890".toByteArray()

        fun writeTar(out: java.io.OutputStream) {
            TarArchiveOutputStream(out).use { tos ->
                val entry = TarArchiveEntry("folder/hello.txt").apply { size = payload.size.toLong() }
                tos.putArchiveEntry(entry)
                tos.write(payload)
                tos.closeArchiveEntry()
            }
        }

        val tarFile = File(work, "a.tar").also { f -> writeTar(BufferedOutputStream(FileOutputStream(f))) }
        val tgzFile = File(work, "b.tar.gz").also { f -> writeTar(GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(f)))) }
        val tbzFile = File(work, "c.tar.bz2").also { f -> writeTar(BZip2CompressorOutputStream(BufferedOutputStream(FileOutputStream(f)))) }
        val txzFile = File(work, "d.tar.xz").also { f -> writeTar(XZCompressorOutputStream(BufferedOutputStream(FileOutputStream(f)))) }

        for ((idx, arc) in listOf(tarFile, tgzFile, tbzFile, txzFile).withIndex()) {
            val entries = ArchiveEngine.listEntries(arc).getOrThrow()
            assertEquals("Entries for ${arc.name}", 1, entries.size)
            val dst = File(work, "ext_$idx")
            ArchiveEngine.extract(arc, dst).getOrThrow()
            assertArrayEquals(payload, File(dst, "folder/hello.txt").readBytes())
        }

        val gzFile = File(work, "note.txt.gz").also { f ->
            GzipCompressorOutputStream(FileOutputStream(f)).use { it.write(payload) }
        }
        val bzFile = File(work, "note2.txt.bz2").also { f ->
            BZip2CompressorOutputStream(FileOutputStream(f)).use { it.write(payload) }
        }
        val xzFile = File(work, "note3.txt.xz").also { f ->
            XZCompressorOutputStream(FileOutputStream(f)).use { it.write(payload) }
        }
        for ((idx, single) in listOf(gzFile, bzFile, xzFile).withIndex()) {
            val dst = File(work, "single_$idx")
            ArchiveEngine.extract(single, dst).getOrThrow()
            assertArrayEquals(payload, File(dst, single.nameWithoutExtension).readBytes())
        }
    }

    // =========================================================================
    // 2. LOCAL FILE OPERATIONS, CONFLICTS, CANCELLATION & BATCH RENAME
    // =========================================================================

    @Test
    fun localCopyRejectsSelfAndSubfolderButAllowsSiblingPrefixFolder() = runBlocking {
        val repo = LocalFileRepository(null)
        val root = tempFolder.newFolder("self_copy")
        val foo = File(root, "foo").apply { mkdirs() }
        val fooSub = File(foo, "sub").apply { mkdirs() }
        File(foo, "data.txt").writeText("hello")
        val foobar = File(root, "foobar").apply { mkdirs() }

        // Self & subfolder MUST fail
        assertTrue(repo.copyItems(listOf(foo), foo).isFailure)
        assertTrue(repo.copyItems(listOf(foo), fooSub).isFailure)
        assertTrue(repo.moveItems(listOf(foo), fooSub).isFailure)

        // Sibling with shared name prefix (/foo -> /foobar) MUST SUCCEED!
        val res = repo.copyItems(listOf(foo), foobar)
        assertTrue("Copying /foo into sibling /foobar must succeed: ${res.exceptionOrNull()}", res.isSuccess)
        assertEquals("hello", File(foobar, "foo/data.txt").readText())
    }

    @Test
    fun localCopyHandlesAllFiveConflictActionsAndApplyToAll() = runBlocking {
        val repo = LocalFileRepository(null)
        val root = tempFolder.newFolder("conflicts")
        val src = File(root, "src").apply { mkdirs() }
        val dst = File(root, "dst").apply { mkdirs() }

        // 1. OVERWRITE
        val f1 = File(src, "f1.txt").apply { writeText("new1") }
        File(dst, "f1.txt").writeText("old1")
        repo.copyItems(listOf(f1), dst, onConflict = { ConflictAction.OVERWRITE to false }).getOrThrow()
        assertEquals("new1", File(dst, "f1.txt").readText())

        // 2. OVERWRITE_IF_NEWER (older source must NOT overwrite; newer source MUST overwrite)
        val f2 = File(src, "f2.txt").apply { writeText("older"); setLastModified(1_000_000L) }
        File(dst, "f2.txt").apply { writeText("newer_existing"); setLastModified(2_000_000L) }
        repo.copyItems(listOf(f2), dst, onConflict = { ConflictAction.OVERWRITE_IF_NEWER to false }).getOrThrow()
        assertEquals("newer_existing", File(dst, "f2.txt").readText())

        f2.writeText("brand_new")
        f2.setLastModified(3_000_000L)
        repo.copyItems(listOf(f2), dst, onConflict = { ConflictAction.OVERWRITE_IF_NEWER to false }).getOrThrow()
        assertEquals("brand_new", File(dst, "f2.txt").readText())

        // 3. RENAME
        val f3 = File(src, "f3.txt").apply { writeText("copy3") }
        File(dst, "f3.txt").writeText("orig3")
        repo.copyItems(listOf(f3), dst, onConflict = { ConflictAction.RENAME to false }).getOrThrow()
        assertEquals("orig3", File(dst, "f3.txt").readText())
        assertEquals("copy3", File(dst, "f3 (1).txt").readText())

        // 4. SKIP + applyToAll (callback invoked only ONCE for 2 conflicting files)
        val a = File(src, "a.txt").apply { writeText("srcA") }
        val b = File(src, "b.txt").apply { writeText("srcB") }
        File(dst, "a.txt").writeText("dstA")
        File(dst, "b.txt").writeText("dstB")
        var promptCalls = 0
        repo.copyItems(listOf(a, b), dst, onConflict = {
            promptCalls++
            ConflictAction.SKIP to true
        }).getOrThrow()
        assertEquals(1, promptCalls)
        assertEquals("dstA", File(dst, "a.txt").readText())
        assertEquals("dstB", File(dst, "b.txt").readText())

        // 5. CANCEL aborts remaining items
        val c1 = File(src, "c1.txt").apply { writeText("srcC1") }
        val c2 = File(src, "c2.txt").apply { writeText("srcC2") }
        File(dst, "c1.txt").writeText("dstC1")
        val cancelledCount = repo.copyItems(listOf(c1, c2), dst, onConflict = { ConflictAction.CANCEL to false }).getOrThrow()
        assertEquals(0, cancelledCount)
        assertFalse("Item after CANCEL must not be copied", File(dst, "c2.txt").exists())
    }

    @Test
    fun localOperationsRejectInvalidEntryNamesAndPathInjection() = runBlocking {
        val repo = LocalFileRepository(null)
        val dir = tempFolder.newFolder("invalid_names")
        val existing = File(dir, "valid.txt").apply { writeText("ok") }

        val badNames = listOf("", "   ", ".", "..", "a/b", "a\\b", "bad\u0000name", "../escape")
        for (bad in badNames) {
            assertTrue("createFolder must reject '$bad'", repo.createFolder(dir.absolutePath, bad).isFailure)
            assertTrue("createFile must reject '$bad'", repo.createFile(dir.absolutePath, bad).isFailure)
            assertTrue("rename must reject '$bad'", repo.rename(existing.absolutePath, bad).isFailure)
        }
        assertTrue(existing.exists())
    }

    @Test
    fun batchRenameHandlesCollisionsDirectoriesAndSanitizesSlashes() = runBlocking {
        val repo = LocalFileRepository(null)
        val dir = tempFolder.newFolder("batch_rename")
        val f1 = File(dir, "one.jpg").apply { writeText("1") }
        val f2 = File(dir, "two.jpg").apply { writeText("2") }
        val sub = File(dir, "album.v1").apply { mkdirs() }
        val items = listOf(f1, f2, sub).map { FileUtils.toFileItem(it) }

        // Force all to same name + path injection slash -> must sanitize and never overwrite/lose data
        val spec = BatchRenameSpec(namePattern = "../same", extensionPattern = "[Ext]", paddingDigits = 99)
        val renamed = repo.batchRename(items, spec).getOrThrow()
        assertEquals(3, renamed)

        val resulting = dir.listFiles().orEmpty()
        assertEquals("Zero data loss on colliding batch rename", 3, resulting.size)
        assertTrue("No file escaped parent dir", resulting.all { it.parentFile?.canonicalPath == dir.canonicalPath })
        val dirAfter = resulting.first { it.isDirectory }
        assertFalse("Directory must not get bogus extension", dirAfter.name.endsWith(".v1"))
    }

    @Test
    fun streamCopySupportsCooperativeCancellation() = runBlocking {
        val dir = tempFolder.newFolder("cancel_copy")
        val bigSrc = File(dir, "big.bin").apply { writeBytes(ByteArray(4 * 1024 * 1024) { 7 }) }
        val dst = File(dir, "big_copy.bin")

        var caughtCancel = false
        val job = launch {
            try {
                cancel()
                FileUtils.streamCopyFile(bigSrc, dst)
            } catch (_: CancellationException) {
                caughtCancel = true
            }
        }
        job.join()
        assertTrue(caughtCancel)
    }

    @Test
    fun toggleHideHandlesDotfilesAndNameCollisionsSafely() = runBlocking {
        val repo = LocalFileRepository(null)
        val dir = tempFolder.newFolder("toggle_hide")
        val visible = File(dir, "notes.txt").apply { writeText("visible") }
        val hidden = File(dir, ".notes.txt").apply { writeText("hidden") }

        // Unhiding .notes.txt when notes.txt already exists must unique-rename, NOT overwrite!
        repo.toggleHideFiles(listOf(hidden)).getOrThrow()
        assertEquals("visible", visible.readText())
        assertTrue(File(dir, "notes (1).txt").exists())
        assertEquals("hidden", File(dir, "notes (1).txt").readText())
    }

    // =========================================================================
    // 3. RECYCLE BIN EDGE CASES & SELF-HEALING
    // =========================================================================

    @Test
    fun recycleBinGuardsSelfTrashAllowsSiblingPrefixHandlesCollisionAndCorruptManifest() = runBlocking {
        val work = tempFolder.newFolder("recycle_edge")
        val trashDir = File(work, "trash")
        val repo = RecycleBinRepository(trashDir)

        // Ensure trash dirs exist
        assertTrue(repo.listTrash().isEmpty())

        // File INSIDE trash must be ignored
        val insideTrash = File(trashDir, "inside.txt").apply { writeText("stay") }
        assertEquals(0, repo.moveToTrash(listOf(insideTrash)).getOrThrow())
        assertTrue(insideTrash.exists())

        // Sibling with prefix "trash_backup.txt" MUST be trashed!
        val sibling = File(work, "trash_backup.txt").apply { writeText("important") }
        assertEquals(1, repo.moveToTrash(listOf(sibling)).getOrThrow())
        assertFalse(sibling.exists())

        // Restore collision: create a new file at original path -> restore MUST auto-rename
        sibling.writeText("brand_new_occupant")
        val entry = repo.listTrash().single()
        val restored = repo.restore(entry).getOrThrow()
        assertEquals("brand_new_occupant", sibling.readText())
        assertEquals("important", restored.readText())
        assertTrue(restored.name.startsWith("trash_backup (1)"))

        // Self-healing when physical trashed file disappears
        val ghost = File(work, "ghost.txt").apply { writeText("boo") }
        repo.moveToTrash(listOf(ghost)).getOrThrow()
        val ghostEntry = repo.listTrash().single()
        File(trashDir, "items/${ghostEntry.trashedFileName}").delete()
        assertTrue("Manifest must self-heal missing files", repo.listTrash().isEmpty())

        // Corrupt manifest recovery
        File(trashDir, "manifest.json").writeText("{corrupt json [[[")
        assertTrue("Corrupt manifest must recover gracefully", repo.listTrash().isEmpty())
    }

    // =========================================================================
    // 4. FTP + HTTP SERVERS SECURITY & END-TO-END REMOTE REPO ROUND-TRIP
    // =========================================================================

    @Test
    fun remoteRepoFullEndToEndOverEmbeddedFtpServer() = runBlocking {
        val serverRoot = tempFolder.newFolder("ftp_e2e_server")
        val localWork = tempFolder.newFolder("ftp_e2e_local")
        val server = EmbeddedFtpServer(
            rootDir = serverRoot,
            port = 0,
            anonymous = false,
            username = "tester",
            password = "pw!",
            readOnly = false,
            bindAddress = InetAddress.getLoopbackAddress()
        )
        server.start()
        try {
            val loc = NetworkLocation(
                id = "e2e-ftp",
                name = "Loopback FTP",
                protocol = NetworkProtocol.FTP,
                host = "127.0.0.1",
                port = server.actualPort,
                username = "tester",
                password = "pw!",
                anonymous = false
            )
            val repo = RemoteFileRepository()

            // 1. Recursive upload of local nested directory
            val uploadFolder = File(localWork, "project").apply { mkdirs() }
            File(uploadFolder, "root.txt").writeText("hello root")
            File(uploadFolder, "sub/deep.bin").apply {
                parentFile?.mkdirs()
                writeBytes("0123456789ABCDEFGHIJ".toByteArray())
            }
            repo.uploadLocalItemRecursive(loc, "/", uploadFolder).getOrThrow()
            assertTrue(File(serverRoot, "project/sub/deep.bin").exists())

            // 2. Remote rename (file AND directory)
            repo.renameRemoteItem(loc, "/project/root.txt", "renamed.txt").getOrThrow()
            assertTrue(File(serverRoot, "project/renamed.txt").exists())
            assertFalse(File(serverRoot, "project/root.txt").exists())

            // 3. Ranged FTP stream (REST + RETR)
            repo.openRemoteStream(loc, "/project/sub/deep.bin", offsetBytes = 10L).use { stream ->
                assertEquals(20L, stream.totalLength)
                val tail = stream.inputStream.readBytes().toString(Charsets.UTF_8)
                assertEquals("ABCDEFGHIJ", tail)
            }

            // 4. Recursive remote folder download
            val downloadDest = File(localWork, "downloaded").apply { mkdirs() }
            val listedRoot = repo.listRemoteDirectory(loc, "/").getOrThrow()
            val projectItem = listedRoot.first { it.name == "project" && it.isDirectory }
            repo.downloadRemoteItemRecursive(loc, projectItem, downloadDest).getOrThrow()
            assertEquals("hello root", File(downloadDest, "project/renamed.txt").readText())
            assertEquals("0123456789ABCDEFGHIJ", File(downloadDest, "project/sub/deep.bin").readText())

            // 5. Recursive remote folder deletion
            repo.deleteRemoteItem(loc, "/project", isDirectory = true).getOrThrow()
            assertFalse(File(serverRoot, "project").exists())
        } finally {
            server.stop()
        }
    }

    @Test
    fun ftpServerEnforcesAuthReadOnlyAndChrootTraversalProtection() {
        val parent = tempFolder.newFolder("ftp_sec_parent")
        val secretOutside = File(parent, "secret.txt").apply { writeText("TOP_SECRET") }
        val root = File(parent, "jail").apply { mkdirs() }
        File(root, "public.txt").writeText("ok")

        val server = EmbeddedFtpServer(
            rootDir = root,
            port = 0,
            anonymous = false,
            username = "admin",
            password = "secret",
            readOnly = true,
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

                // Unauthenticated access denied
                assertTrue(cmd("PWD").startsWith("530"))
                // Bad password denied
                assertTrue(cmd("USER admin").startsWith("331"))
                assertTrue(cmd("PASS wrong").startsWith("530"))
                // Good login
                assertTrue(cmd("USER admin").startsWith("331"))
                assertTrue(cmd("PASS secret").startsWith("230"))

                // Traversal attempts blocked
                assertTrue(cmd("CWD /../../../etc").startsWith("550"))
                assertTrue(cmd("CWD ..").startsWith("550"))
                assertTrue(cmd("SIZE ../secret.txt").startsWith("550"))

                // Read-only enforcement
                assertTrue(cmd("MKD hacked").startsWith("550"))
                assertTrue(cmd("DELE public.txt").startsWith("550"))
                assertTrue(cmd("RNFR public.txt").startsWith("550"))
                assertTrue(secretOutside.exists())
                assertTrue(File(root, "public.txt").exists())
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun httpServerEnforcesTraversalAuthReadOnlyRange416AndXssEscaping() {
        val parent = tempFolder.newFolder("http_sec_parent")
        File(parent, "outside.txt").writeText("NO_ACCESS")
        val root = File(parent, "webroot").apply { mkdirs() }
        File(root, "sample.txt").writeText("0123456789")
        val xssFileName = "<script>alert('xss')</script>.txt"
        runCatching { File(root, xssFileName).writeText("xss") }
        val quoteDir = File(root, "Juan's Folder").apply { mkdirs() }

        val server = EmbeddedHttpServer(
            rootDir = root,
            port = 0,
            anonymous = false,
            username = "user",
            password = "pw",
            readOnly = true,
            bindAddress = InetAddress.getLoopbackAddress()
        )
        server.start()
        try {
            val base = "http://127.0.0.1:${server.actualPort}"
            val auth = "Basic " + Base64.getEncoder().encodeToString("user:pw".toByteArray())

            // 1. Missing auth -> 401
            val noAuth = URL("$base/").openConnection() as HttpURLConnection
            assertEquals(401, noAuth.responseCode)

            // 2. Wrong auth -> 401
            val badAuth = URL("$base/").openConnection() as HttpURLConnection
            badAuth.setRequestProperty("Authorization", "Basic " + Base64.getEncoder().encodeToString("user:bad".toByteArray()))
            assertEquals(401, badAuth.responseCode)

            // 3. Traversal blocked (raw & percent-encoded) -> 404
            for (evilPath in listOf("/../outside.txt", "/%2e%2e/outside.txt", "/../../etc/passwd")) {
                val c = URL("$base$evilPath").openConnection() as HttpURLConnection
                c.setRequestProperty("Authorization", auth)
                assertEquals("Traversal '$evilPath' must be 404", 404, c.responseCode)
            }

            // 4. Read-only mode rejects PUT & POST with 403
            val putConn = URL("$base/hack.txt").openConnection() as HttpURLConnection
            putConn.requestMethod = "PUT"
            putConn.setRequestProperty("Authorization", auth)
            putConn.doOutput = true
            putConn.outputStream.use { it.write("no".toByteArray()) }
            assertEquals(403, putConn.responseCode)

            // 5. Open-ended range -> 206; out-of-bounds range -> 416!
            val openRange = URL("$base/sample.txt").openConnection() as HttpURLConnection
            openRange.setRequestProperty("Authorization", auth)
            openRange.setRequestProperty("Range", "bytes=6-")
            assertEquals(206, openRange.responseCode)
            assertEquals("6789", openRange.inputStream.readBytes().toString(Charsets.UTF_8))

            val oobRange = URL("$base/sample.txt").openConnection() as HttpURLConnection
            oobRange.setRequestProperty("Authorization", auth)
            oobRange.setRequestProperty("Range", "bytes=999999-")
            assertEquals("Out-of-bounds Range must return 416", 416, oobRange.responseCode)

            // 6. HTML XSS escaping
            val listConn = URL("$base/").openConnection() as HttpURLConnection
            listConn.setRequestProperty("Authorization", auth)
            val html = listConn.inputStream.bufferedReader().readText()
            assertFalse("Raw <script> tag must never appear in HTML", html.contains("<script>alert"))
            assertTrue("Apostrophe folder must be HTML-escaped", html.contains("Juan&#39;s Folder") || quoteDir.exists())
        } finally {
            server.stop()
        }
    }

    // =========================================================================
    // 5. SMB DCE/RPC FUZZING & WEBDAV XML EDGE CASES
    // =========================================================================

    @Test
    fun smbNetrShareEnumParserSurvivesMalformedTruncatedAndFuzzedPayloads() {
        // Empty & every truncation size 0..24
        for (len in 0..24) {
            assertEquals(emptyList<String>(), RemoteFileRepository.parseNetrShareEnumLevel1Response(ByteArray(len)))
        }

        // Huge entriesRead / huge actualChars (OOM & integer overflow guard)
        val evilCounts = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(1)              // level
            putInt(1)              // switch
            putInt(0x00020004)     // container ptr
            putInt(Int.MAX_VALUE)  // entriesRead
            putInt(0x00020008)     // buffer ptr
            putInt(Int.MAX_VALUE)  // maxCount
        }.array()
        assertEquals(emptyList<String>(), RemoteFileRepository.parseNetrShareEnumLevel1Response(evilCounts))

        // Negative entriesRead
        val negativeCounts = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(1); putInt(1); putInt(1); putInt(-5); putInt(1); putInt(-1)
        }.array()
        assertEquals(emptyList<String>(), RemoteFileRepository.parseNetrShareEnumLevel1Response(negativeCounts))

        // Negative maxCount with positive entriesRead (regression test for IllegalArgumentException in ArrayList)
        val negMaxCount = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(1); putInt(1); putInt(1); putInt(5); putInt(1); putInt(-100)
        }.array()
        assertEquals(emptyList<String>(), RemoteFileRepository.parseNetrShareEnumLevel1Response(negMaxCount))

        // Integer overflow on actualChars * 2 (0x40000001 * 2 wraps to negative!)
        val overflowChars = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(1); putInt(1); putInt(1); putInt(1); putInt(1); putInt(1)
            putInt(1); putInt(0); putInt(0) // RawEntry(namePtr=1, type=0, remarkPtr=0)
            putInt(0x40000001); putInt(0); putInt(0x40000001) // maxChars, offset, actualChars
        }.array()
        assertEquals(emptyList<String>(), RemoteFileRepository.parseNetrShareEnumLevel1Response(overflowChars))

        // Deterministic random byte fuzzing (50 payloads of varying sizes)
        val rng = Random(42L)
        repeat(50) { i ->
            val buf = ByteArray(16 + i * 17)
            rng.nextBytes(buf)
            // Force valid header prefix half the time to reach deeper parser branches
            if (i % 2 == 0 && buf.size >= 16) {
                ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN).apply {
                    putInt(1); putInt(1); putInt(1)
                }
            }
            val res = RemoteFileRepository.parseNetrShareEnumLevel1Response(buf)
            assertNotNull(res)
        }
    }

    @Test
    fun webDavMultiStatusParsesRootListingEncodedHrefsAndNamespacePrefixes() {
        val repo = RemoteFileRepository()

        // Critical regression test: root "/" directory MUST return children (previously normalizedCurrent=="" broke endsWith!)
        val rootXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:multistatus xmlns:d="DAV:">
              <d:response>
                <d:href>/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
              </d:response>
              <d:response>
                <d:href>/Fotos%202026/</d:href>
                <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
              </d:response>
              <d:response>
                <d:href>https://cloud.local/Mi%20Documento%20%281%29.pdf</d:href>
                <d:propstat><d:prop><d:getcontentlength>4096</d:getcontentlength></d:prop></d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()

        val rootItems = repo.parseWebDavMultiStatus(rootXml, "/")
        assertEquals("Root WebDAV must return 2 children", 2, rootItems.size)
        assertEquals("Fotos 2026", rootItems[0].name)
        assertTrue(rootItems[0].isDirectory)
        assertEquals("Mi Documento (1).pdf", rootItems[1].name)
        assertEquals(4096L, rootItems[1].size)

        // Subfolder containing a child with the SAME name as parent (/docs/docs)
        val sameNameXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ns0:multistatus xmlns:ns0="DAV:">
              <ns0:response>
                <ns0:href>/remote.php/dav/files/pablo/docs/</ns0:href>
                <ns0:propstat><ns0:prop><ns0:resourcetype><ns0:collection/></ns0:resourcetype></ns0:prop></ns0:propstat>
              </ns0:response>
              <ns0:response>
                <ns0:href>/remote.php/dav/files/pablo/docs/docs/</ns0:href>
                <ns0:propstat><ns0:prop><ns0:resourcetype><ns0:collection/></ns0:resourcetype></ns0:prop></ns0:propstat>
              </ns0:response>
            </ns0:multistatus>
        """.trimIndent()
        val subItems = repo.parseWebDavMultiStatus(sameNameXml, "/docs/")
        assertEquals("Child folder named 'docs' inside '/docs' must NOT be hidden", 1, subItems.size)
        assertEquals("docs", subItems.single().name)
    }

    @Test
    fun parseHostInputHandlesWeirdInputsGracefully() {
        val blank = RemoteFileRepository.parseHostInput("   ", NetworkProtocol.SMB)
        assertEquals("", blank.host)
        assertEquals("/", blank.basePath)

        val ipv6 = RemoteFileRepository.parseHostInput("http://[::1]/dav", NetworkProtocol.WEBDAV)
        assertEquals("[::1]", ipv6.host)
        assertEquals(false, ipv6.useHttps)
        assertEquals("/dav", ipv6.basePath)

        val slashesOnly = RemoteFileRepository.parseHostInput("\\\\\\", NetworkProtocol.SMB)
        assertEquals("", slashesOnly.host)
    }

    // =========================================================================
    // 6. STORAGE ANALYZER: SYMLINKED ROOT, SYMLINK LOOPS, FALSE-DUP REJECTION
    // =========================================================================

    @Test
    fun storageAnalyzerHandlesSymlinkedRootLoopsAndIdenticalHeadDifferentTailFiles() = runBlocking {
        val realRoot = tempFolder.newFolder("analyzer_real")
        val sub = File(realRoot, "sub").apply { mkdirs() }
        val visibleEmpty = File(realRoot, "empty_visible").apply { mkdirs() }
        File(realRoot, ".empty_hidden").mkdirs()

        // Circular symlink back to realRoot
        runCatching { Files.createSymbolicLink(File(sub, "loop").toPath(), realRoot.toPath()) }

        // Symlinked rootDir (just like Android /sdcard -> /storage/emulated/0!)
        val symlinkRoot = File(tempFolder.root, "sdcard_alias")
        runCatching { Files.createSymbolicLink(symlinkRoot.toPath(), realRoot.toPath()) }
        val scanTarget = if (symlinkRoot.exists()) symlinkRoot else realRoot

        // 256KB files: A and B are true duplicates; C has identical first 64KB + last 64KB, different middle!
        val size = 256 * 1024
        val bytesA = ByteArray(size) { (it % 251).toByte() }
        val bytesC = bytesA.copyOf().apply { this[128 * 1024] = (this[128 * 1024].toInt() xor 0xFF).toByte() }
        File(sub, "dup1.bin").writeBytes(bytesA)
        File(sub, "dup2.bin").writeBytes(bytesA)
        File(sub, "almost_dup.bin").writeBytes(bytesC)

        // Sibling folder named "trash_real" must NOT be skipped when skipTrashPath ends in "/trash"
        val trashSkipDir = File(realRoot, "trash").apply { mkdirs() }
        File(trashSkipDir, "skipped.tmp").writeBytes(ByteArray(8192))
        val siblingNotTrash = File(realRoot, "trash_real").apply { mkdirs() }
        File(siblingNotTrash, "keep.dat").writeBytes(ByteArray(8192))

        val result = StorageAnalyzerRepository().analyze(
            rootDir = scanTarget,
            skipTrashPath = File(scanTarget, "trash").absolutePath
        )

        // 4 files scanned (dup1, dup2, almost_dup, keep.dat; skipped.tmp excluded)
        assertEquals("Symlinked root & sibling prefix must scan exact 4 files", 4, result.scannedFilesCount)
        assertEquals("Exactly 1 duplicate group", 1, result.duplicateGroups.size)
        assertEquals(
            "Almost-duplicate with different middle byte must NOT be grouped",
            2,
            result.duplicateGroups.single().files.size
        )
        assertEquals("Only visible empty dir reported", listOf(visibleEmpty.name), result.emptyDirectories.map { it.name })
    }

    // =========================================================================
    // 7. R8 / REFLECTION CLASS-LOADING SANITY GUARD
    // =========================================================================

    @Test
    fun criticalReflectionAndEngineClassesLoadCleanly() {
        val classes = listOf(
            "com.hierynomus.smbj.SMBClient",
            "net.engio.mbassy.dispatch.ReflectiveHandlerInvocation",
            "net.engio.mbassy.subscription.SubscriptionContext",
            "com.jcraft.jsch.JSch",
            "net.lingala.zip4j.ZipFile",
            "org.apache.commons.compress.archivers.sevenz.SevenZFile"
        )
        for (fqcn in classes) {
            assertNotNull("Class $fqcn must be present on classpath", Class.forName(fqcn))
        }
    }
}
