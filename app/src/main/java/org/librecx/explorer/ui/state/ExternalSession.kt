package org.librecx.explorer.ui.state

import android.content.Intent
import org.librecx.explorer.data.model.FileItem
import java.util.Locale

/**
 * How the current activity was started. Each external entry point (CX Explorer's SaveToActivity,
 * PickerActivity and file launcher equivalents) gets its own activity instance and ViewModel, so the
 * user's normal browsing session is never disturbed.
 */
enum class ExternalSessionMode {
    /** Regular launcher session. */
    NORMAL,

    /** Share → "Save to LibreCX": incoming files wait in the paste bar until the user picks a folder. */
    SAVE_TO,

    /** GET_CONTENT / OPEN_DOCUMENT / PICK: LibreCX acts as a file picker and returns the chosen files. */
    PICKER,

    /** VIEW from another app: open the file in the built-in viewer and return when it is closed. */
    VIEWER
}

/** A file-picking request coming from another app. */
data class PickRequest(
    val mimeTypes: List<String>,
    val allowMultiple: Boolean,
    val callerLabel: String? = null
) {
    private val normalized = mimeTypes
        .map { it.substringBefore(';').lowercase(Locale.ROOT).trim() }
        .filter { it.isNotEmpty() }

    val acceptsEverything: Boolean = normalized.isEmpty() || normalized.any { it == "*/*" || it == "*" }

    fun accepts(item: FileItem): Boolean {
        if (item.isDirectory || acceptsEverything) return true
        val rawMime = item.mimeType.ifBlank {
            org.librecx.explorer.data.repository.FileUtils.guessMimeType(item.name, false)
        }
        val mime = rawMime.substringBefore(';').lowercase(Locale.ROOT).trim()
        return normalized.any { wanted ->
            when {
                wanted.endsWith("/*") -> mime.startsWith(wanted.removeSuffix("*"))
                else -> mime == wanted
            }
        }
    }

    companion object {
        /** Maps legacy PICK cursor types (vnd.android.cursor.dir/image) to regular MIME wildcards. */
        fun normalizeMime(type: String?): String? {
            val t = type?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            if (!t.startsWith("vnd.android.cursor")) return t
            return when {
                t.endsWith("/image") -> "image/*"
                t.endsWith("/video") -> "video/*"
                t.endsWith("/audio") -> "audio/*"
                else -> "*/*"
            }
        }
    }
}

/** One-shot events the hosting activity must act on. */
sealed interface ExternalEvent {
    data class Finish(val resultCode: Int, val data: Intent? = null, val message: String? = null) : ExternalEvent
}
