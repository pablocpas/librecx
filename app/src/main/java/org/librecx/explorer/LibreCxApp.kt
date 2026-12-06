package org.librecx.explorer

import android.app.Application
import android.content.ComponentCallbacks2
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import okio.Path.Companion.toOkioPath
import org.librecx.explorer.data.preferences.SettingsRepository
import org.librecx.explorer.data.repository.AppManagerRepository
import org.librecx.explorer.data.repository.LocalFileRepository
import org.librecx.explorer.data.repository.RecycleBinRepository
import org.librecx.explorer.data.repository.RemoteFileRepository
import org.librecx.explorer.data.repository.StorageAnalyzerRepository
import org.librecx.explorer.data.repository.ThumbnailMemoryCache
import java.io.File

/**
 * Application entry point tuned for fast cold-start:
 * - All repositories are lazily initialized so Frame 1 renders without waiting on OkHttp/Json/IO setup.
 * - Coil 3 SingletonImageLoader configured with bounded memory (20% RAM) and 64 MB disk cache.
 */
class LibreCxApp : Application(), SingletonImageLoader.Factory {

    val settingsRepository: SettingsRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SettingsRepository(this)
    }
    val localFileRepository: LocalFileRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LocalFileRepository(this)
    }
    val recycleBinRepository: RecycleBinRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val trashDir = File(getExternalFilesDir(null) ?: filesDir, ".librecx_trash")
        RecycleBinRepository(trashDir)
    }
    val storageAnalyzerRepository: StorageAnalyzerRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        StorageAnalyzerRepository()
    }
    val appManagerRepository: AppManagerRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppManagerRepository(this)
    }
    val remoteFileRepository: RemoteFileRepository by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RemoteFileRepository()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache").toOkioPath())
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            ThumbnailMemoryCache.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ThumbnailMemoryCache.clear()
    }
}
