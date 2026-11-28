package org.librecx.explorer

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.repository.RecycleBinRepository
import java.io.File

class RecycleBinTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun moveToTrashRestoreAndEmptyWorkReliably() = runTest {
        val workspace = tempFolder.newFolder("storage")
        val trashDir = tempFolder.newFolder("trash")
        val repo = RecycleBinRepository(trashDir)

        val doc = File(workspace, "important.txt").apply { writeText("Keep me safe") }
        val folder = File(workspace, "project").apply {
            mkdirs()
            File(this, "code.kt").writeText("fun main() {}")
        }

        // Move both to trash
        val moved = repo.moveToTrash(listOf(doc, folder)).getOrThrow()
        assertEquals(2, moved)
        assertFalse(doc.exists())
        assertFalse(folder.exists())

        val trashList = repo.listTrash()
        assertEquals(2, trashList.size)

        // Restore document even when a file with the same name was recreated
        doc.writeText("Newer file at same path")
        val docEntry = trashList.first { it.originalName == "important.txt" }
        val restored = repo.restore(docEntry).getOrThrow()
        assertTrue(restored.exists())
        assertEquals("Keep me safe", restored.readText())
        assertEquals("important (1).txt", restored.name)
        assertEquals(1, repo.listTrash().size)

        // Empty remaining items
        val emptied = repo.emptyTrash().getOrThrow()
        assertEquals(1, emptied)
        assertTrue(repo.listTrash().isEmpty())
    }
}
