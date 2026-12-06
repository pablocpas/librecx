package org.librecx.explorer

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.repository.IncomingContent
import org.librecx.explorer.ui.state.PickRequest
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Share → Save to, file picker and Open with: the pure logic behind the external entry points. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class ExternalIntegrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun file(name: String, mime: String, dir: Boolean = false) =
        FileItem(path = "/storage/emulated/0/$name", name = name, isDirectory = dir, size = 1, lastModified = 0, mimeType = mime)

    @Test
    fun pickRequestFiltersByMimeWildcardsAndExactTypes() {
        val images = PickRequest(listOf("image/*"), allowMultiple = false)
        assertTrue(images.accepts(file("a.jpg", "image/jpeg")))
        assertFalse(images.accepts(file("a.pdf", "application/pdf")))
        // Folders are always navigable while picking.
        assertTrue(images.accepts(file("DCIM", "inode/directory", dir = true)))

        val docs = PickRequest(listOf("application/pdf", "text/plain"), allowMultiple = true)
        assertTrue(docs.accepts(file("a.pdf", "application/pdf")))
        assertTrue(docs.accepts(file("a.txt", "text/plain")))
        assertFalse(docs.accepts(file("a.png", "image/png")))

        assertTrue(PickRequest(emptyList(), false).accepts(file("x.bin", "application/octet-stream")))
        assertTrue(PickRequest(listOf("*/*"), false).accepts(file("x.bin", "application/octet-stream")))
    }

    @Test
    fun legacyPickCursorTypesAreNormalized() {
        assertEquals("image/*", PickRequest.normalizeMime("vnd.android.cursor.dir/image"))
        assertEquals("video/*", PickRequest.normalizeMime("vnd.android.cursor.dir/video"))
        assertEquals("audio/*", PickRequest.normalizeMime("vnd.android.cursor.dir/audio"))
        assertEquals("*/*", PickRequest.normalizeMime("vnd.android.cursor.dir/contact"))
        assertEquals("image/png", PickRequest.normalizeMime(" Image/PNG "))
        assertEquals(null, PickRequest.normalizeMime(""))
    }

    @Test
    fun hostileDisplayNamesCannotEscapeTheTargetFolder() {
        assertEquals("evil.sh", IncomingContent.sanitizeFileName("../../evil.sh"))
        assertEquals("c.txt", IncomingContent.sanitizeFileName("a/b\\c.txt"))
        assertEquals("file", IncomingContent.sanitizeFileName(".."))
        assertEquals("file", IncomingContent.sanitizeFileName(null))
        assertEquals("report.pdf", IncomingContent.sanitizeFileName("rep\u0000ort.pdf"))
        assertEquals("bashrc", IncomingContent.sanitizeFileName(".bashrc"))
    }

    @Test
    fun incomingUrisThatWouldExposePrivateDataAreRejected() {
        val ownProvider = Uri.parse("content://${context.packageName}.fileprovider/root/data/data/${context.packageName}/files/x")
        assertFalse(IncomingContent.isSafeIncomingUri(context, ownProvider))

        val privateFile = File(context.filesDir, "datastore/settings.preferences_pb")
        assertFalse(IncomingContent.isSafeIncomingUri(context, Uri.fromFile(privateFile)))
        assertFalse(IncomingContent.isSafeIncomingUri(context, Uri.parse("file:///data/system/users/0.xml")))
        assertFalse(IncomingContent.isSafeIncomingUri(context, Uri.parse("https://example.com/a.jpg")))

        assertTrue(IncomingContent.isSafeIncomingUri(context, Uri.parse("content://com.android.providers.downloads.documents/document/42")))
        assertTrue(IncomingContent.isSafeIncomingUri(context, Uri.parse("file:///storage/emulated/0/Download/a.jpg")))
    }

    @Test
    fun sharedTextIsStagedAsNamedTextFile() {
        val item = IncomingContent.stageSharedText(context, "https://example.com\nsecond line", "My / note", "Shared text")
        assertTrue(item.name.endsWith(".txt"))
        assertFalse(item.name.contains('/'))
        assertEquals("https://example.com\nsecond line", File(item.path).readText())
        assertTrue(IncomingContent.isInsideSessionCache(context, File(item.path)))
    }

    @Test
    fun incomingItemIsCopiedAndPartialFilesAreRemovedOnFailure() = runTest {
        val source = File(context.cacheDir, "incoming-src.bin").apply { writeBytes(ByteArray(700_000) { (it % 251).toByte() }) }
        val item = FileItem(path = source.absolutePath, name = source.name, isDirectory = false, size = source.length(), lastModified = 0)
        val target = File(context.cacheDir, "out/copied.bin")
        var reported = 0L
        IncomingContent.copyToFile(context, item, target) { reported += it }
        assertTrue(source.readBytes().contentEquals(target.readBytes()))
        assertEquals(source.length(), reported)

        val missing = item.copy(path = File(context.cacheDir, "does-not-exist").absolutePath)
        val failedTarget = File(context.cacheDir, "out/failed.bin")
        val failed = runCatching { IncomingContent.copyToFile(context, missing, failedTarget) }
        assertTrue(failed.isFailure)
        assertFalse(failedTarget.exists())
    }
}
