package org.librecx.explorer

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.data.repository.RemoteFileRepository
import org.librecx.explorer.service.EmbeddedFtpServer
import java.io.File
import java.net.InetAddress

class EmbeddedFtpServerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun ftpServerAndClientListUploadDownloadMkdirAndDelete() = runTest {
        val serverRoot = tempFolder.newFolder("ftp_root")
        val clientWork = tempFolder.newFolder("client_work")
        File(serverRoot, "welcome.txt").writeText("Hello from LibreCX FTP!")

        val server = EmbeddedFtpServer(
            rootDir = serverRoot,
            port = 0, // Ephemeral free port
            anonymous = false,
            username = "pablo",
            password = "secret",
            readOnly = false,
            bindAddress = InetAddress.getByName("127.0.0.1")
        )
        server.start()

        try {
            val location = NetworkLocation(
                id = "test-ftp",
                name = "Loopback FTP",
                protocol = NetworkProtocol.FTP,
                host = "127.0.0.1",
                port = server.actualPort,
                username = "pablo",
                password = "secret",
                basePath = "/",
                anonymous = false
            )
            val remoteRepo = RemoteFileRepository()

            // List root
            val initial = remoteRepo.listRemoteDirectory(location, "/").getOrThrow()
            assertEquals(1, initial.size)
            assertEquals("welcome.txt", initial.first().name)

            // Download file
            val downloaded = File(clientWork, "downloaded.txt")
            remoteRepo.downloadRemoteFile(location, "/welcome.txt", downloaded).getOrThrow()
            assertEquals("Hello from LibreCX FTP!", downloaded.readText())

            // Create remote folder & upload file
            remoteRepo.createRemoteFolder(location, "/", "uploads").getOrThrow()
            val toUpload = File(clientWork, "notes.txt").apply { writeText("Uploaded via FTP") }
            remoteRepo.uploadRemoteFile(location, "/uploads", toUpload).getOrThrow()

            val uploadedOnServer = File(serverRoot, "uploads/notes.txt")
            assertTrue(uploadedOnServer.exists())
            assertEquals("Uploaded via FTP", uploadedOnServer.readText())

            // Delete remote file
            remoteRepo.deleteRemoteItem(location, "/uploads/notes.txt", isDirectory = false).getOrThrow()
            assertFalse(uploadedOnServer.exists())
        } finally {
            server.stop()
        }
    }
}
