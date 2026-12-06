package org.librecx.explorer.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.BookmarkItem
import org.librecx.explorer.data.model.FolderViewPref
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.model.ThemeMode
import org.librecx.explorer.data.model.ViewMode
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "librecx_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

class SettingsRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val VIEW_MODE = stringPreferencesKey("view_mode")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val HIDE_GRID_FILENAME = booleanPreferencesKey("hide_grid_filename")
        val SHOW_THUMBNAILS = booleanPreferencesKey("show_thumbnails")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val USE_RECYCLE_BIN = booleanPreferencesKey("use_recycle_bin")
        val SHOW_RECYCLE_CONFIRM = booleanPreferencesKey("show_recycle_confirm")
        val FOLDERS_FIRST = booleanPreferencesKey("folders_first")
        val USE_INTERNAL_IMAGE = booleanPreferencesKey("use_internal_image")
        val USE_INTERNAL_VIDEO = booleanPreferencesKey("use_internal_video")
        val USE_INTERNAL_MUSIC = booleanPreferencesKey("use_internal_music")
        val USE_INTERNAL_TEXT = booleanPreferencesKey("use_internal_text")
        val TEXT_WORD_WRAP = booleanPreferencesKey("text_word_wrap")
        val TEXT_LINE_NUMBERS = booleanPreferencesKey("text_line_numbers")
        val TEXT_FONT_SIZE = intPreferencesKey("text_font_size")
        val FTP_PORT = intPreferencesKey("ftp_port")
        val FTP_ANONYMOUS = booleanPreferencesKey("ftp_anonymous")
        val FTP_USERNAME = stringPreferencesKey("ftp_username")
        val FTP_PASSWORD = stringPreferencesKey("ftp_password")
        val FTP_READ_ONLY = booleanPreferencesKey("ftp_read_only")
        val RECENT_PATHS = stringPreferencesKey("recent_paths_json")
        val BOOKMARKS = stringPreferencesKey("bookmarks_json")
        val NETWORK_LOCATIONS = stringPreferencesKey("network_locations_json")
        val FOLDER_VIEW_PREFS = stringPreferencesKey("folder_view_prefs_json")
        val PLAYBACK_POSITIONS = stringPreferencesKey("playback_positions_json")
    }

    private val safeData: Flow<Preferences> = context.dataStore.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    // Distinct raw settings snapshot prevents unrelated writes (e.g. playbackPositions)
    // from re-triggering Keystore decryption or downstream Compose recompositions.
    private data class RawSettingsSnapshot(
        val themeMode: String?,
        val dynamicColor: Boolean?,
        val viewMode: String?,
        val gridColumns: Int?,
        val hideGridFilename: Boolean?,
        val showThumbnails: Boolean?,
        val sortField: String?,
        val sortOrder: String?,
        val showHidden: Boolean?,
        val useRecycleBin: Boolean?,
        val showRecycleConfirm: Boolean?,
        val foldersFirst: Boolean?,
        val useInternalImage: Boolean?,
        val useInternalVideo: Boolean?,
        val useInternalMusic: Boolean?,
        val useInternalText: Boolean?,
        val textWordWrap: Boolean?,
        val textLineNumbers: Boolean?,
        val textFontSize: Int?,
        val ftpPort: Int?,
        val ftpAnonymous: Boolean?,
        val ftpUsername: String?,
        val ftpPasswordRaw: String?,
        val ftpReadOnly: Boolean?
    )

    val settingsFlow: Flow<AppSettings> = safeData.map { prefs ->
        RawSettingsSnapshot(
            themeMode = prefs[Keys.THEME_MODE],
            dynamicColor = prefs[Keys.DYNAMIC_COLOR],
            viewMode = prefs[Keys.VIEW_MODE],
            gridColumns = prefs[Keys.GRID_COLUMNS],
            hideGridFilename = prefs[Keys.HIDE_GRID_FILENAME],
            showThumbnails = prefs[Keys.SHOW_THUMBNAILS],
            sortField = prefs[Keys.SORT_FIELD],
            sortOrder = prefs[Keys.SORT_ORDER],
            showHidden = prefs[Keys.SHOW_HIDDEN],
            useRecycleBin = prefs[Keys.USE_RECYCLE_BIN],
            showRecycleConfirm = prefs[Keys.SHOW_RECYCLE_CONFIRM],
            foldersFirst = prefs[Keys.FOLDERS_FIRST],
            useInternalImage = prefs[Keys.USE_INTERNAL_IMAGE],
            useInternalVideo = prefs[Keys.USE_INTERNAL_VIDEO],
            useInternalMusic = prefs[Keys.USE_INTERNAL_MUSIC],
            useInternalText = prefs[Keys.USE_INTERNAL_TEXT],
            textWordWrap = prefs[Keys.TEXT_WORD_WRAP],
            textLineNumbers = prefs[Keys.TEXT_LINE_NUMBERS],
            textFontSize = prefs[Keys.TEXT_FONT_SIZE],
            ftpPort = prefs[Keys.FTP_PORT],
            ftpAnonymous = prefs[Keys.FTP_ANONYMOUS],
            ftpUsername = prefs[Keys.FTP_USERNAME],
            ftpPasswordRaw = prefs[Keys.FTP_PASSWORD],
            ftpReadOnly = prefs[Keys.FTP_READ_ONLY]
        )
    }.distinctUntilChanged().map { snap ->
        AppSettings(
            themeMode = snap.themeMode?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = snap.dynamicColor ?: true,
            viewMode = snap.viewMode?.let { runCatching { ViewMode.valueOf(it) }.getOrNull() }
                ?: ViewMode.LIST,
            gridColumns = (snap.gridColumns ?: 3).coerceIn(2, 4),
            hideGridFilename = snap.hideGridFilename ?: false,
            showThumbnails = snap.showThumbnails ?: true,
            sortField = snap.sortField?.let { runCatching { SortField.valueOf(it) }.getOrNull() }
                ?: SortField.NAME,
            sortOrder = snap.sortOrder?.let { runCatching { SortOrder.valueOf(it) }.getOrNull() }
                ?: SortOrder.ASCENDING,
            showHiddenFiles = snap.showHidden ?: false,
            useRecycleBin = snap.useRecycleBin ?: true,
            showRecycleConfirmation = snap.showRecycleConfirm ?: true,
            foldersFirst = snap.foldersFirst ?: true,
            useInternalImageViewer = snap.useInternalImage ?: true,
            useInternalVideoPlayer = snap.useInternalVideo ?: true,
            useInternalMusicPlayer = snap.useInternalMusic ?: true,
            useInternalTextEditor = snap.useInternalText ?: true,
            textEditorWordWrap = snap.textWordWrap ?: true,
            textEditorLineNumbers = snap.textLineNumbers ?: true,
            textEditorFontSize = (snap.textFontSize ?: 14).coerceIn(10, 24),
            ftpPort = (snap.ftpPort ?: 2121).coerceIn(1025, 65535),
            ftpAnonymous = snap.ftpAnonymous ?: true,
            ftpUsername = snap.ftpUsername ?: "librecx",
            ftpPassword = SecretCipher.decrypt(snap.ftpPasswordRaw ?: "1234"),
            ftpReadOnly = snap.ftpReadOnly ?: false
        )
    }

    val recentPathsFlow: Flow<List<String>> = safeData
        .map { it[Keys.RECENT_PATHS] }
        .distinctUntilChanged()
        .map { raw ->
            raw?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList()) }
                ?: emptyList()
        }

    val bookmarksFlow: Flow<List<BookmarkItem>> = safeData
        .map { it[Keys.BOOKMARKS] }
        .distinctUntilChanged()
        .map { raw ->
            raw?.let { runCatching { json.decodeFromString<List<BookmarkItem>>(it) }.getOrDefault(emptyList()) }
                ?: emptyList()
        }

    val networkLocationsFlow: Flow<List<NetworkLocation>> = safeData
        .map { it[Keys.NETWORK_LOCATIONS] }
        .distinctUntilChanged()
        .map { raw ->
            raw?.let {
                runCatching {
                    json.decodeFromString<List<NetworkLocation>>(it).map { loc ->
                        loc.copy(
                            password = SecretCipher.decrypt(loc.password),
                            privateKeyPassphrase = SecretCipher.decrypt(loc.privateKeyPassphrase)
                        )
                    }
                }.getOrDefault(emptyList())
            } ?: emptyList()
        }

    val folderViewPrefsFlow: Flow<Map<String, FolderViewPref>> = safeData
        .map { it[Keys.FOLDER_VIEW_PREFS] }
        .distinctUntilChanged()
        .map { raw ->
            raw?.let { runCatching { json.decodeFromString<Map<String, FolderViewPref>>(it) }.getOrDefault(emptyMap()) }
                ?: emptyMap()
        }

    val playbackPositionsFlow: Flow<Map<String, Long>> = safeData
        .map { it[Keys.PLAYBACK_POSITIONS] }
        .distinctUntilChanged()
        .map { raw ->
            raw?.let { runCatching { json.decodeFromString<Map<String, Long>>(it) }.getOrDefault(emptyMap()) }
                ?: emptyMap()
        }

    suspend fun updateThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun updateDynamicColor(enabled: Boolean) = context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    suspend fun updateViewMode(mode: ViewMode) = context.dataStore.edit { it[Keys.VIEW_MODE] = mode.name }
    suspend fun updateGridColumns(columns: Int) = context.dataStore.edit { it[Keys.GRID_COLUMNS] = columns.coerceIn(2, 4) }
    suspend fun updateHideGridFilename(hide: Boolean) = context.dataStore.edit { it[Keys.HIDE_GRID_FILENAME] = hide }
    suspend fun updateShowThumbnails(show: Boolean) = context.dataStore.edit { it[Keys.SHOW_THUMBNAILS] = show }
    suspend fun updateShowHidden(show: Boolean) = context.dataStore.edit { it[Keys.SHOW_HIDDEN] = show }
    suspend fun updateUseRecycleBin(enabled: Boolean) = context.dataStore.edit { it[Keys.USE_RECYCLE_BIN] = enabled }
    suspend fun updateShowRecycleConfirm(show: Boolean) = context.dataStore.edit { it[Keys.SHOW_RECYCLE_CONFIRM] = show }
    suspend fun updateFoldersFirst(enabled: Boolean) = context.dataStore.edit { it[Keys.FOLDERS_FIRST] = enabled }
    suspend fun updateInternalImageViewer(enabled: Boolean) = context.dataStore.edit { it[Keys.USE_INTERNAL_IMAGE] = enabled }
    suspend fun updateInternalVideoPlayer(enabled: Boolean) = context.dataStore.edit { it[Keys.USE_INTERNAL_VIDEO] = enabled }
    suspend fun updateInternalMusicPlayer(enabled: Boolean) = context.dataStore.edit { it[Keys.USE_INTERNAL_MUSIC] = enabled }
    suspend fun updateInternalTextEditor(enabled: Boolean) = context.dataStore.edit { it[Keys.USE_INTERNAL_TEXT] = enabled }
    suspend fun updateTextEditorPrefs(wordWrap: Boolean, lineNumbers: Boolean, fontSize: Int) {
        context.dataStore.edit {
            it[Keys.TEXT_WORD_WRAP] = wordWrap
            it[Keys.TEXT_LINE_NUMBERS] = lineNumbers
            it[Keys.TEXT_FONT_SIZE] = fontSize.coerceIn(10, 24)
        }
    }

    suspend fun updateSort(field: SortField, order: SortOrder) {
        context.dataStore.edit {
            it[Keys.SORT_FIELD] = field.name
            it[Keys.SORT_ORDER] = order.name
        }
    }

    suspend fun updateFtpConfig(
        port: Int,
        anonymous: Boolean,
        username: String,
        password: String,
        readOnly: Boolean
    ) {
        context.dataStore.edit {
            it[Keys.FTP_PORT] = port.coerceIn(1025, 65535)
            it[Keys.FTP_ANONYMOUS] = anonymous
            it[Keys.FTP_USERNAME] = username.ifBlank { "librecx" }
            it[Keys.FTP_PASSWORD] = SecretCipher.encrypt(password)
            it[Keys.FTP_READ_ONLY] = readOnly
        }
    }

    suspend fun addRecentPath(path: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_PATHS]?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = (listOf(path) + current.filterNot { it == path }).take(8)
            prefs[Keys.RECENT_PATHS] = json.encodeToString(updated)
        }
    }

    suspend fun toggleBookmark(bookmark: BookmarkItem) {
        context.dataStore.edit { prefs ->
            val raw = prefs[Keys.BOOKMARKS]
            val current = if (raw == null) emptyList() else {
                runCatching { json.decodeFromString<List<BookmarkItem>>(raw) }.getOrElse { return@edit }
            }
            val exists = current.any { it.path == bookmark.path }
            val updated = if (exists) {
                current.filterNot { it.path == bookmark.path }
            } else {
                listOf(bookmark) + current
            }
            prefs[Keys.BOOKMARKS] = json.encodeToString(updated)
        }
    }

    suspend fun saveNetworkLocation(location: NetworkLocation) {
        val secured = location.copy(
            password = SecretCipher.encrypt(location.password),
            privateKeyPassphrase = SecretCipher.encrypt(location.privateKeyPassphrase)
        )
        context.dataStore.edit { prefs ->
            val raw = prefs[Keys.NETWORK_LOCATIONS]
            val current = if (raw == null) emptyList() else {
                runCatching { json.decodeFromString<List<NetworkLocation>>(raw) }.getOrElse { return@edit }
            }
            val updated = current.filterNot { it.id == secured.id } + secured
            prefs[Keys.NETWORK_LOCATIONS] = json.encodeToString(updated)
        }
    }

    suspend fun deleteNetworkLocation(id: String) {
        context.dataStore.edit { prefs ->
            val raw = prefs[Keys.NETWORK_LOCATIONS]
            val current = if (raw == null) emptyList() else {
                runCatching { json.decodeFromString<List<NetworkLocation>>(raw) }.getOrElse { return@edit }
            }
            val updated = current.filterNot { it.id == id }
            prefs[Keys.NETWORK_LOCATIONS] = json.encodeToString(updated)
        }
    }

    suspend fun saveFolderViewPref(path: String, pref: FolderViewPref) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FOLDER_VIEW_PREFS]?.let {
                runCatching { json.decodeFromString<Map<String, FolderViewPref>>(it) }.getOrDefault(emptyMap())
            } ?: emptyMap()
            val updated = LinkedHashMap(current)
            updated.remove(path)
            updated[path] = pref
            while (updated.size > 100) {
                val oldest = updated.keys.firstOrNull() ?: break
                updated.remove(oldest)
            }
            prefs[Keys.FOLDER_VIEW_PREFS] = json.encodeToString(updated)
        }
    }

    suspend fun clearFolderViewPref(path: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FOLDER_VIEW_PREFS]?.let {
                runCatching { json.decodeFromString<Map<String, FolderViewPref>>(it) }.getOrDefault(emptyMap())
            } ?: emptyMap()
            if (path in current) {
                val updated = current - path
                prefs[Keys.FOLDER_VIEW_PREFS] = json.encodeToString(updated)
            }
        }
    }

    suspend fun savePlaybackPosition(mediaKey: String, positionMs: Long) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.PLAYBACK_POSITIONS]?.let {
                runCatching { json.decodeFromString<Map<String, Long>>(it) }.getOrDefault(emptyMap())
            } ?: emptyMap()
            val updated = LinkedHashMap(current)
            updated.remove(mediaKey)
            if (positionMs > 0L) {
                updated[mediaKey] = positionMs
            }
            while (updated.size > 100) {
                val oldest = updated.keys.firstOrNull() ?: break
                updated.remove(oldest)
            }
            prefs[Keys.PLAYBACK_POSITIONS] = json.encodeToString(updated)
        }
    }
}
