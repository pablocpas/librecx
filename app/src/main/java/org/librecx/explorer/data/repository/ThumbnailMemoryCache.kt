package org.librecx.explorer.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import android.os.CancellationSignal
import android.util.LruCache
import android.util.Size
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.NetworkLocation
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * High-performance bounded in-memory LRU cache for video frame thumbnails and app icons.
 * Eliminates repeated disk/PackageManager decodes during fast 120Hz LazyColumn/LazyGrid scrolling,
 * cancels native video decode on scroll-away, caches negative results, and caps concurrent decode pressure.
 */
object ThumbnailMemoryCache {

    private val maxKb: Int = run {
        val maxMemoryKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        (maxMemoryKb / 12).coerceIn(8 * 1024, 32 * 1024)
    }

    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val failedKeys = LruCache<String, Boolean>(256)

    private val decodeSemaphore = Semaphore(permits = 3)
    private val remoteThumbSemaphore = Semaphore(permits = 3)
    private const val MAX_REMOTE_THUMB_SOURCE_BYTES = 24L * 1024L * 1024L
    private const val REMOTE_THUMB_TARGET_PX = 220
    private const val MAX_REMOTE_DISK_THUMBS = 250

    fun remoteThumbKey(locationId: String, path: String, lastModified: Long, size: Long): String =
        "rem:$locationId:$path:$lastModified:$size"

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        failedKeys.remove(key)
        cache.put(key, bitmap)
    }

    fun clear() {
        cache.evictAll()
        failedKeys.evictAll()
    }

    suspend fun getOrLoadVideoThumbnail(path: String, lastModified: Long): Bitmap? {
        val key = "vid:$path:$lastModified"
        cache.get(key)?.let { return it }
        if (failedKeys.get(key) == true) return null
        return decodeSemaphore.withPermit {
            cache.get(key)?.let { return@withPermit it }
            if (failedKeys.get(key) == true) return@withPermit null
            val signal = CancellationSignal()
            val reg = coroutineContext[Job]?.invokeOnCompletion { if (it != null) signal.cancel() }
            try {
                withContext(Dispatchers.IO) {
                    val bmp = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ThumbnailUtils.createVideoThumbnail(File(path), Size(192, 192), signal)
                        } else {
                            // API 26-28 fallback using MediaMetadataRetriever
                            val retriever = MediaMetadataRetriever()
                            try {
                                retriever.setDataSource(path)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                    retriever.getScaledFrameAtTime(
                                        -1L,
                                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                        192,
                                        192
                                    )
                                } else {
                                    retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { raw ->
                                        val scaled = Bitmap.createScaledBitmap(raw, 192, 192, true)
                                        if (scaled !== raw) raw.recycle()
                                        scaled
                                    }
                                }
                            } finally {
                                runCatching { retriever.release() }
                            }
                        }
                    }.getOrNull()
                    if (bmp != null) {
                        cache.put(key, bmp)
                    } else if (!signal.isCanceled) {
                        failedKeys.put(key, true)
                    }
                    bmp
                }
            } finally {
                reg?.dispose()
            }
        }
    }

    suspend fun getOrLoadAppIcon(context: Context, packageName: String): Bitmap? {
        val key = "app:$packageName"
        cache.get(key)?.let { return it }
        val appCtx = context.applicationContext
        return decodeSemaphore.withPermit {
            cache.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                runCatching {
                    appCtx.packageManager.getApplicationIcon(packageName).toBitmap(96, 96)
                }.getOrNull()?.also { bmp -> cache.put(key, bmp) }
            }
        }
    }

    /**
     * Loads and caches thumbnails for remote image files (SMB/WebDAV/FTP/SFTP) with:
     * - Bounded in-memory LRU + bounded disk cache (`cacheDir/remote_thumbs`)
     * - Max 3 concurrent remote fetches so fast scrolling never saturates NAS/Wi-Fi
     * - 24 MB source size cap so huge RAW images are never downloaded just for an icon
     */
    suspend fun getOrLoadRemoteImageThumbnail(
        context: Context,
        remoteRepo: RemoteFileRepository,
        location: NetworkLocation,
        item: FileItem
    ): Bitmap? {
        if (item.size > MAX_REMOTE_THUMB_SOURCE_BYTES) return null
        val key = remoteThumbKey(location.id, item.path, item.lastModified, item.size)
        cache.get(key)?.let { return it }
        if (failedKeys.get(key) == true) return null

        val appCtx = context.applicationContext
        val thumbDir = File(appCtx.cacheDir, "remote_thumbs")
        val diskFile = File(thumbDir, "${sha256Short(key)}.jpg")

        // Fast disk-cache hit without acquiring the network semaphore
        if (diskFile.isFile) {
            val fromDisk = withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            }
            if (fromDisk != null) {
                cache.put(key, fromDisk)
                return fromDisk
            }
        }

        return remoteThumbSemaphore.withPermit {
            cache.get(key)?.let { return@withPermit it }
            if (failedKeys.get(key) == true) return@withPermit null

            val tmpFile = File(appCtx.cacheDir, "rthumb_${sha256Short(key)}_${System.nanoTime()}.tmp")
            try {
                val downloaded = remoteRepo.downloadRemoteFile(location, item.path, tmpFile)
                if (downloaded.isFailure) {
                    failedKeys.put(key, true)
                    return@withPermit null
                }
                withContext(Dispatchers.IO) {
                    val bmp = decodeDownsampledBitmap(tmpFile, REMOTE_THUMB_TARGET_PX)
                    if (bmp != null) {
                        cache.put(key, bmp)
                        saveThumbToDisk(thumbDir, diskFile, bmp)
                    } else {
                        failedKeys.put(key, true)
                    }
                    bmp
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                failedKeys.put(key, true)
                null
            } finally {
                runCatching { tmpFile.delete() }
            }
        }
    }

    private fun decodeDownsampledBitmap(file: File, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (w / (sample * 2) >= maxDim && h / (sample * 2) >= maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
    }

    private fun saveThumbToDisk(dir: File, target: File, bmp: Bitmap) {
        runCatching {
            dir.mkdirs()
            val files = dir.listFiles()
            if (files != null && files.size > MAX_REMOTE_DISK_THUMBS) {
                files.sortedBy { it.lastModified() }
                    .take(files.size - (MAX_REMOTE_DISK_THUMBS - 40))
                    .forEach { runCatching { it.delete() } }
            }
            val tmp = File(dir, "${target.name}.part")
            FileOutputStream(tmp).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }
}
