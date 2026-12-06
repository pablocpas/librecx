package org.librecx.explorer.data.repository

import android.content.Context
import android.media.MediaScannerConnection
import java.io.File

/**
 * Keeps Android's MediaStore (Gallery + LibreCX Library tab) instantaneously synchronized
 * after creating, copying, moving, renaming, deleting, extracting, or downloading local files.
 */
object MediaScannerHelper {

    fun scanPaths(context: Context?, paths: Collection<String>) {
        val ctx = context?.applicationContext ?: return
        val distinct = paths.asSequence().filter { it.isNotBlank() }.distinct().toList()
        if (distinct.isEmpty()) return
        distinct.chunked(200).forEach { chunk ->
            runCatching {
                MediaScannerConnection.scanFile(ctx, chunk.toTypedArray(), null, null)
            }
        }
    }

    fun scanFiles(context: Context?, files: Collection<File>) {
        scanPaths(context, files.map { it.absolutePath })
    }

    fun scanFile(context: Context?, file: File) {
        scanPaths(context, listOf(file.absolutePath))
    }
}
