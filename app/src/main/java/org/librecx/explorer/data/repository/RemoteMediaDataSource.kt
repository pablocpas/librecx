package org.librecx.explorer.data.repository

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import org.librecx.explorer.data.model.NetworkLocation
import java.io.IOException

/**
 * Custom Media3 DataSource that streams video and audio directly from SMB, WebDAV, SFTP, and FTP
 * with byte-offset ranged seeking — zero full-file download needed!
 */
@OptIn(UnstableApi::class)
class RemoteMediaDataSource(
    private val remoteRepo: RemoteFileRepository,
    private val locationLookup: (String) -> NetworkLocation?
) : BaseDataSource(/* isNetwork = */ true) {

    private var currentUri: Uri? = null
    private var activeStream: RemoteSeekableStream? = null
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        currentUri = dataSpec.uri
        transferInitializing(dataSpec)
        val parsed = RemoteFileRepository.parseRemoteMediaUriString(dataSpec.uri.toString())
            ?: throw IOException("URI remota no válida: ${dataSpec.uri}")
        val (locationId, remotePath) = parsed
        val location = locationLookup(locationId)
            ?: throw IOException("No se encontró la configuración de red ($locationId)")

        val opened = try {
            remoteRepo.openRemoteStream(location, remotePath, dataSpec.position.coerceAtLeast(0L))
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        }
        activeStream = opened

        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            opened.totalLength > 0L -> (opened.totalLength - dataSpec.position).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), bytesRemaining).toInt()
        }
        val read = try {
            activeStream?.inputStream?.read(buffer, offset, toRead) ?: -1
        } catch (e: IOException) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (read < 0) return C.RESULT_END_OF_INPUT
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= read
        }
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        try {
            activeStream?.close()
        } finally {
            activeStream = null
            if (currentUri != null) {
                currentUri = null
                transferEnded()
            }
        }
    }
}

/**
 * Routes `librecx-remote://` URIs to [RemoteMediaDataSource] and standard local/content URIs
 * to Media3's [DefaultDataSource].
 */
@OptIn(UnstableApi::class)
class HybridMediaDataSourceFactory(
    context: Context,
    private val remoteRepo: RemoteFileRepository,
    private val locationLookup: (String) -> NetworkLocation?
) : DataSource.Factory {

    private val defaultFactory = DefaultDataSource.Factory(context)

    override fun createDataSource(): DataSource = HybridDataSource(
        local = defaultFactory.createDataSource(),
        remote = RemoteMediaDataSource(remoteRepo, locationLookup)
    )

    private class HybridDataSource(
        private val local: DataSource,
        private val remote: DataSource
    ) : DataSource {
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            local.addTransferListener(transferListener)
            remote.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val target = if (dataSpec.uri.scheme == RemoteFileRepository.REMOTE_MEDIA_SCHEME) remote else local
            active = target
            return target.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

        override fun getUri(): Uri? = active?.uri

        override fun close() {
            active?.close()
            active = null
        }
    }
}
