package org.librecx.explorer

import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.data.preferences.SecretCipher
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.RemoteFileRepository
import org.librecx.explorer.data.repository.SplitApkInstaller
import org.librecx.explorer.service.EmbeddedHttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class NetworkAndStabilityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseHostInputSupportsSmbWithoutDirectoryAndWithInlineShare() {
        val hostOnly = RemoteFileRepository.parseHostInput("192.168.1.101", NetworkProtocol.SMB)
        assertEquals("192.168.1.101", hostOnly.host)
        assertEquals("", hostOnly.shareName)
        assertEquals("/", hostOnly.basePath)

        val hostWithShare = RemoteFileRepository.parseHostInput("192.168.1.101/Movies/2026", NetworkProtocol.SMB)
        assertEquals("192.168.1.101", hostWithShare.host)
        assertEquals("Movies", hostWithShare.shareName)
        assertEquals("/Movies/2026", hostWithShare.basePath)

        val uncStyle = RemoteFileRepository.parseHostInput("\\\\192.168.1.50\\Public", NetworkProtocol.SMB)
        assertEquals("192.168.1.50", uncStyle.host)
        assertEquals("Public", uncStyle.shareName)
        assertEquals("/Public", uncStyle.basePath)

        val smbScheme = RemoteFileRepository.parseHostInput("smb://nas.local:1445/Media", NetworkProtocol.SMB)
        assertEquals("nas.local", smbScheme.host)
        assertEquals(1445, smbScheme.port)
        assertEquals("Media", smbScheme.shareName)
        assertEquals("/Media", smbScheme.basePath)
    }

    @Test
    fun parseHostInputDetectsWebDavSchemePortAndPath() {
        val dav = RemoteFileRepository.parseHostInput("https://cloud.example.com:8443/remote.php/dav", NetworkProtocol.WEBDAV)
        assertEquals("cloud.example.com", dav.host)
        assertEquals(8443, dav.port)
        assertEquals(true, dav.useHttps)
        assertEquals("/remote.php/dav", dav.basePath)

        val plain = RemoteFileRepository.parseHostInput("http://192.168.1.20/webdav", NetworkProtocol.WEBDAV)
        assertEquals("192.168.1.20", plain.host)
        assertEquals(false, plain.useHttps)
        assertEquals("/webdav", plain.basePath)
    }

    @Test
    fun parseNetrShareEnumLevel1ResponseExtractsOnlyVisibleDiskShares() {
        val entries = listOf(
            Triple("Movies", 0, "Media share"),
            Triple("IPC$", 0x80000003.toInt(), "Remote IPC"),
            Triple("ADMIN$", 0x80000000.toInt(), "Remote Admin"),
            Triple("Documentos", 0, "Docs"),
            Triple("Printer1", 1, "Shared Printer")
        )
        val stub = buildSyntheticNetrShareEnumLevel1Stub(entries)
        val parsed = RemoteFileRepository.parseNetrShareEnumLevel1Response(stub)
        assertEquals(listOf("Movies", "Documentos"), parsed)
    }

    @Test
    fun smbClientInitializesEventBusAndHandlerInvocationCleanly() {
        val cfg = SmbConfig.builder().withMultiProtocolNegotiate(true).build()
        SMBClient(cfg).use { client ->
            // Instantiating SMBClient registers @Handler listeners on MBassador (net.engio.mbassy)
            assertTrue(client.serverList != null)
        }
    }

    @Test
    fun remoteMediaUriRoundTripPreservesSpacesAndUnicode() {
        val path = "/Películas 2026/Mi Vídeo (HD).mkv"
        val uri = RemoteFileRepository.buildRemoteMediaUriString("loc-42", path)
        val parsed = RemoteFileRepository.parseRemoteMediaUriString(uri)
        assertEquals("loc-42" to path, parsed)
    }

    @Test
    fun splitApkInstallerDetectsApkAndSplitBundles() {
        assertTrue(SplitApkInstaller.isInstallablePackage("app.apk"))
        assertTrue(SplitApkInstaller.isInstallablePackage("game.XAPK"))
        assertTrue(SplitApkInstaller.isSplitApkBundle("backup.apks"))
        assertTrue(SplitApkInstaller.isSplitApkBundle("bundle.apkm"))
        assertEquals(false, SplitApkInstaller.isSplitApkBundle("plain.apk"))
        assertEquals(false, SplitApkInstaller.isInstallablePackage("archive.zip"))
    }

    @Test
    fun secretCipherHandlesPlaintextLegacyValuesGracefully() {
        assertEquals("", SecretCipher.decrypt(""))
        assertEquals("legacy_plain_pw", SecretCipher.decrypt("legacy_plain_pw"))
    }

    @Test
    fun embeddedHttpServerServesListingRangeRequestsAndUploads() {
        val root = tempFolder.newFolder("http_root")
        val sample = File(root, "movie.bin").apply { writeBytes("0123456789ABCDEF".toByteArray()) }
        val server = EmbeddedHttpServer(
            rootDir = root,
            port = 0,
            anonymous = true,
            readOnly = false,
            bindAddress = InetAddress.getLoopbackAddress()
        )
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.actualPort}"
            // 1. Directory HTML listing
            val listConn = URL("$baseUrl/").openConnection() as HttpURLConnection
            assertEquals(200, listConn.responseCode)
            val html = listConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains(sample.name))

            // 2. HTTP Range 206 Partial Content streaming
            val rangeConn = URL("$baseUrl/movie.bin").openConnection() as HttpURLConnection
            rangeConn.setRequestProperty("Range", "bytes=4-9")
            assertEquals(206, rangeConn.responseCode)
            val slice = rangeConn.inputStream.readBytes().toString(Charsets.UTF_8)
            assertEquals("456789", slice)

            // 3. Upload via POST
            val postConn = URL("$baseUrl/upload?dir=%2F&name=uploaded.txt").openConnection() as HttpURLConnection
            postConn.requestMethod = "POST"
            postConn.doOutput = true
            postConn.outputStream.use { it.write("hola web".toByteArray()) }
            assertEquals(200, postConn.responseCode)
            assertEquals("hola web", File(root, "uploaded.txt").readText())
        } finally {
            server.stop()
        }
    }

    @Test
    fun calculateDirectorySizeCancellableHandlesSymlinkLoopsAndEmitsProgress() = runBlocking {
        val root = tempFolder.newFolder("symlink_test")
        val sub = File(root, "sub").apply { mkdirs() }
        File(root, "a.bin").writeBytes(ByteArray(1024))
        File(sub, "b.bin").writeBytes(ByteArray(2048))

        // Create a circular symlink back to root (would infinite-loop without symlink guard!)
        val loop = File(sub, "loop_to_root")
        runCatching { Files.createSymbolicLink(loop.toPath(), root.toPath()) }

        var progressCalls = 0
        val (totalSize, fileCount) = FileUtils.calculateDirectorySizeCancellable(root) { _, _ ->
            progressCalls++
        }

        assertEquals(3072L, totalSize)
        assertEquals(2, fileCount)
        assertTrue(progressCalls >= 1)
    }

    private fun buildSyntheticNetrShareEnumLevel1Stub(entries: List<Triple<String, Int, String>>): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeInt(v: Int) {
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
            out.write(b)
        }
        fun writeNdrString(text: String) {
            val withNull = "$text\u0000"
            val bytes = withNull.toByteArray(StandardCharsets.UTF_16LE)
            writeInt(withNull.length)
            writeInt(0)
            writeInt(withNull.length)
            out.write(bytes)
            val pad = (4 - (bytes.size % 4)) % 4
            repeat(pad) { out.write(0) }
        }

        writeInt(1) // level
        writeInt(1) // union switch
        writeInt(0x00020004) // container ptr
        writeInt(entries.size) // entriesRead
        writeInt(0x00020008) // buffer ptr
        writeInt(entries.size) // conformant array max_count

        var refId = 0x00020010
        for ((_, type, _) in entries) {
            writeInt(refId); refId += 4 // name ptr
            writeInt(type)
            writeInt(refId); refId += 4 // remark ptr
        }
        for ((name, _, remark) in entries) {
            writeNdrString(name)
            writeNdrString(remark)
        }
        return out.toByteArray()
    }
}
