package org.librecx.explorer.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.media.ThumbnailUtils
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * High-performance bounded in-memory LRU cache for video frame thumbnails and app icons.
 * Eliminates repeated disk/PackageManager decodes during fast 120Hz LazyColumn/LazyGrid scrolling
 * and caps concurrent decode pressure with a Semaphore.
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

    private val decodeSemaphore = Semaphore(permits = 3)

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    fun clear() = cache.evictAll()

    suspend fun getOrLoadVideoThumbnail(path: String, lastModified: Long): Bitmap? {
        val key = "vid:$path:$lastModified"
        cache.get(key)?.let { return it }
        return decodeSemaphore.withPermit {
            cache.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ThumbnailUtils.createVideoThumbnail(File(path), Size(192, 192), null)
                    } else {
                        null
                    }
                }.getOrNull()?.also { bmp -> cache.put(key, bmp) }
            }
        }
    }

    suspend fun getOrLoadAppIcon(context: Context, packageName: String): Bitmap? {
        val key = "app:$packageName"
        cache.get(key)?.let { return it }
        return decodeSemaphore.withPermit {
            cache.get(key)?.let { return@withPermit it }
            withContext(Dispatchers.IO) {
                runCatching {
                    context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96)
                }.getOrNull()?.also { bmp -> cache.put(key, bmp) }
            }
        }
    }
}
