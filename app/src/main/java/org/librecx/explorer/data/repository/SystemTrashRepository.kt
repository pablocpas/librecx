package org.librecx.explorer.data.repository

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.librecx.explorer.data.model.SystemTrashItem

/**
 * Android 11+ (API 30+) System Recycle Bin integration using official MediaStore Scoped Storage APIs:
 * Lists files trashed by other apps (e.g., Google Photos, Gallery) and builds official system
 * confirmation requests for restore (`createTrashRequest`) and permanent deletion (`createDeleteRequest`).
 */
object SystemTrashRepository {

    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    suspend fun listSystemTrash(context: Context): List<SystemTrashItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext emptyList()
        val resolver = context.contentResolver
        val uri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_EXPIRES,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        )
        val queryArgs = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(MediaStore.MediaColumns.DATE_EXPIRES))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(ContentResolver.QUERY_ARG_LIMIT, 300)
        }

        val items = mutableListOf<SystemTrashItem>()
        FileUtils.runCatchingCancellable {
            resolver.query(uri, projection, queryArgs, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val expIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val typeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)

                while (cursor.moveToNext() && items.size < 300) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val mediaType = if (typeIdx >= 0) cursor.getInt(typeIdx) else MediaStore.Files.FileColumns.MEDIA_TYPE_NONE
                    val collectionUri = when (mediaType) {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                        MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                        else -> continue // createTrashRequest / createDeleteRequest only accept valid media items
                    }
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null).orEmpty().ifBlank { "#$id" }
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val expiresSec = if (expIdx >= 0) cursor.getLong(expIdx) else 0L
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: FileUtils.guessMimeType(name, false)
                    val itemUri = ContentUris.withAppendedId(collectionUri, id).toString()
                    items.add(
                        SystemTrashItem(
                            contentUri = itemUri,
                            name = name,
                            sizeBytes = size,
                            dateExpiresMillis = expiresSec * 1000L,
                            mimeType = mime
                        )
                    )
                }
            }
        }
        items
    }

    fun createRestorePendingIntent(context: Context, items: List<SystemTrashItem>): PendingIntent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || items.isEmpty()) return null
        return runCatching {
            val uris = items.map { Uri.parse(it.contentUri) }
            MediaStore.createTrashRequest(context.contentResolver, uris, false)
        }.getOrNull()
    }

    fun createDeletePendingIntent(context: Context, items: List<SystemTrashItem>): PendingIntent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || items.isEmpty()) return null
        return runCatching {
            val uris = items.map { Uri.parse(it.contentUri) }
            MediaStore.createDeleteRequest(context.contentResolver, uris)
        }.getOrNull()
    }
}
