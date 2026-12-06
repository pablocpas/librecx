package org.librecx.explorer.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.os.Build
import android.os.CancellationSignal
import android.util.LruCache
import android.util.Size
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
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
}
