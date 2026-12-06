package org.librecx.explorer

import kotlinx.coroutines.test.runTest
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.ConflictAction
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.SearchSizeFilter
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.LocalFileRepository
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

class FileOperationsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val repo = LocalFileRepository(context = null)

    @Test
    fun createCopyMoveRenameAndSearchFiles() = runTest {
        val root = tempFolder.root
        val dirA = repo.createFolder(root.absolutePath, "FolderA").getOrThrow()
        val dirB = repo.createFolder(root.absolutePath, "FolderB").getOrThrow()
        val file1 = repo.createFile(dirA.absolutePath, "notes.md", "# Hello LibreCX").getOrThrow()

        assertTrue(file1.exists())
        assertEquals(FileCategory.CODE, FileUtils.classifyFile(file1.name, false))

        // Copy file1 to dirB
        val copiedCount = repo.copyItems(listOf(file1), dirB).getOrThrow()
        assertEquals(1, copiedCount)
        assertTrue(File(dirB, "notes.md").exists())
        assertTrue(file1.exists())

        // Copy again with default RENAME conflict policy
        repo.copyItems(listOf(file1), dirB).getOrThrow()
        assertTrue(File(dirB, "notes (1).md").exists())

        // Rename
        val renamed = repo.rename(file1.absolutePath, "readme.md").getOrThrow()
        assertEquals("readme.md", renamed.name)
        assertFalse(file1.exists())

        // Move
        repo.moveItems(listOf(renamed), dirB).getOrThrow()
        assertFalse(renamed.exists())
        assertTrue(File(dirB, "readme.md").exists())

        // Filtered recursive search
        val matches = repo.searchDirectory(
            rootPath = root.absolutePath,
            query = "readme",
            showHidden = false,
            filter = SearchFilter(category = FileCategory.CODE, sizeFilter = SearchSizeFilter.UNDER_1MB)
        )
        assertEquals(1, matches.size)
        assertEquals("readme.md", matches.first().name)
    }

    @Test
    fun recursiveSearchIgnoresAccentsAndMatchesAllWords() = runTest {
        val root = tempFolder.root
        val music = File(root, "Música/Álbumes").apply { mkdirs() }
        File(music, "Canción de Verano.mp3").writeText("x")
        File(music, "verano_otra.txt").writeText("x")
        File(root, "Documentos").mkdirs()
        File(root, "Documentos/Factura Enero 2024.pdf").writeText("x")
        File(root, ".oculto").mkdirs()
        File(root, ".oculto/cancion secreta.mp3").writeText("x")

        val accentless = repo.searchDirectory(root.absolutePath, "cancion", showHidden = false)
        assertEquals(listOf("Canción de Verano.mp3"), accentless.map { it.name })

        val folder = repo.searchDirectory(root.absolutePath, "MUSICA", showHidden = false)
        assertEquals(listOf("Música"), folder.map { it.name })
        assertTrue(folder.single().isDirectory)

        val words = repo.searchDirectory(root.absolutePath, "  enero   factura ", showHidden = false)
        assertEquals(listOf("Factura Enero 2024.pdf"), words.map { it.name })

        val withHidden = repo.searchDirectory(root.absolutePath, "cancion", showHidden = true)
        assertEquals(2, withHidden.size)

        val audioOnly = repo.searchDirectory(
            root.absolutePath, "verano", showHidden = false,
            filter = SearchFilter(category = FileCategory.AUDIO)
        )
        assertEquals(listOf("Canción de Verano.mp3"), audioOnly.map { it.name })
    }

    @Test
    fun recursiveSearchSurvivesSymlinkLoopsAndHonoursLimit() = runTest {
        val root = tempFolder.newFolder("tree")
        repeat(30) { i ->
            val dir = File(root, "dir_$i").apply { mkdirs() }
            File(dir, "hit_$i.txt").writeText("x")
        }
        runCatching { java.nio.file.Files.createSymbolicLink(File(root, "dir_0/loop").toPath(), root.toPath()) }

        val all = repo.searchDirectory(root.absolutePath, "hit_", showHidden = false)
        assertEquals(30, all.size)
        assertEquals(30, all.map { it.path }.toSet().size)

        val limited = repo.searchDirectory(root.absolutePath, "hit_", showHidden = false, maxResults = 5)
        assertEquals(5, limited.size)
    }

    @Test
    fun searchTokensNormalizeQueries() {
        assertEquals(listOf("cancion", "ano"), FileUtils.searchTokens("  Canción   AÑO "))
        assertTrue(FileUtils.searchTokens("   ").isEmpty())
        assertTrue(FileUtils.nameMatchesTokens("Año Nuevo.JPG", FileUtils.searchTokens("nuevo ano")))
        assertFalse(FileUtils.nameMatchesTokens("Año Nuevo.JPG", FileUtils.searchTokens("nuevo viejo")))
    }

    @Test
    fun conflictResolutionOverwriteSkipAndRename() = runTest {
        val src = tempFolder.newFolder("src")
        val dst = tempFolder.newFolder("dst")
        val f1 = File(src, "doc.txt").apply { writeText("NEW_CONTENT") }
        val existing = File(dst, "doc.txt").apply { writeText("OLD_CONTENT") }

        // SKIP preserves existing
        repo.copyItems(listOf(f1), dst, onConflict = { ConflictAction.SKIP to false }).getOrThrow()
        assertEquals("OLD_CONTENT", existing.readText())

        // OVERWRITE replaces existing
        repo.copyItems(listOf(f1), dst, onConflict = { ConflictAction.OVERWRITE to false }).getOrThrow()
        assertEquals("NEW_CONTENT", existing.readText())
    }

    @Test
    fun batchRenameAndHideUnhideWorkAsExpected() = runTest {
        val dir = tempFolder.newFolder("photos")
        val a = File(dir, "IMG_old_a.jpg").apply { writeText("a") }
        val b = File(dir, "IMG_old_b.jpg").apply { writeText("b") }
        val items = listOf(FileUtils.toFileItem(a), FileUtils.toFileItem(b))

        val spec = BatchRenameSpec(
            namePattern = "Vacaciones_[Número fijo]",
            extensionPattern = "[Ext]",
            startNumber = 1,
            paddingDigits = 3
        )
        val preview = FileUtils.computeBatchRenamePreview(items, spec)
        assertEquals(listOf("Vacaciones_001.jpg", "Vacaciones_002.jpg"), preview.map { it.second })

        val renamed = repo.batchRename(items, spec).getOrThrow()
        assertEquals(2, renamed)
        val f1 = File(dir, "Vacaciones_001.jpg")
        assertTrue(f1.exists())

        // Hide -> adds leading dot
        repo.toggleHideFiles(listOf(f1)).getOrThrow()
        val hidden = File(dir, ".Vacaciones_001.jpg")
        assertTrue(hidden.exists())

        // Unhide -> removes leading dot
        repo.toggleHideFiles(listOf(hidden)).getOrThrow()
        assertTrue(f1.exists())
    }

    @Test
    fun zipPasswordProtectedAndTarGzRoundTrip() = runTest {
        val root = tempFolder.root
        val srcDir = File(root, "docs").apply { mkdirs() }
        File(srcDir, "secret.txt").writeText("AES-256 protected payload")

        // Password-protected AES-256 ZIP
        val zipFile = File(root, "protected.zip")
        repo.compressToZip(listOf(srcDir), zipFile, password = "cx-password-2026").getOrThrow()
        assertTrue(zipFile.exists() && zipFile.length() > 0L)

        val entries = repo.listArchiveEntries(zipFile, password = "cx-password-2026").getOrThrow()
        assertTrue(entries.any { it.name.endsWith("secret.txt") && it.isEncrypted })

        val outZip = File(root, "extracted_zip")
        repo.extractArchive(zipFile, outZip, password = "cx-password-2026").getOrThrow()
        assertEquals("AES-256 protected payload", File(outZip, "docs/secret.txt").readText())

        // TAR.GZ list & extract
        val tarGz = File(root, "bundle.tar.gz")
        val payloadBytes = "Hello TAR.GZ".toByteArray()
        TarArchiveOutputStream(GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(tarGz)))).use { tos ->
            val entry = TarArchiveEntry("hello.txt").apply { size = payloadBytes.size.toLong() }
            tos.putArchiveEntry(entry)
            tos.write(payloadBytes)
            tos.closeArchiveEntry()
        }
        val tarEntries = repo.listArchiveEntries(tarGz).getOrThrow()
        assertEquals(listOf("hello.txt"), tarEntries.map { it.name })
        val outTar = File(root, "extracted_tar")
        repo.extractArchive(tarGz, outTar).getOrThrow()
        assertEquals("Hello TAR.GZ", File(outTar, "hello.txt").readText())
    }

    @Test
    fun sortingRespectsFoldersFirstAndOrder() = runTest {
        val root = tempFolder.root
        File(root, "zeta.txt").writeText("1234567890")
        File(root, "alpha.txt").writeText("12")
        File(root, "beta_dir").mkdirs()
        File(root, ".hidden").writeText("secret")

        val listVisible = repo.listDirectory(
            path = root.absolutePath,
            showHidden = false,
            sortField = SortField.NAME,
            sortOrder = SortOrder.ASCENDING,
            foldersFirst = true
        )
        assertEquals(listOf("beta_dir", "alpha.txt", "zeta.txt"), listVisible.map { it.name })

        val bySizeDesc = repo.listDirectory(
            path = root.absolutePath,
            showHidden = true,
            sortField = SortField.SIZE,
            sortOrder = SortOrder.DESCENDING,
            foldersFirst = true
        )
        assertEquals("beta_dir", bySizeDesc.first().name)
        assertEquals("zeta.txt", bySizeDesc[1].name)
        assertTrue(bySizeDesc.any { it.name == ".hidden" })
    }
}
