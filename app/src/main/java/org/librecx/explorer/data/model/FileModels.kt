package org.librecx.explorer.data.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import org.librecx.explorer.R

enum class MainTab(val title: String, @StringRes val titleRes: Int) {
    LOCAL("Local", R.string.tab_local),
    LIBRARY("Library", R.string.tab_library),
    NETWORK("Network", R.string.tab_network)
}

enum class SortField(val label: String, @StringRes val labelRes: Int) {
    NAME("Name", R.string.sort_name),
    DATE("Date", R.string.sort_date),
    SIZE("Size", R.string.sort_size),
    TYPE("Type", R.string.sort_type)
}

enum class SortOrder(val label: String, @StringRes val labelRes: Int) {
    ASCENDING("Ascending", R.string.sort_ascending),
    DESCENDING("Descending", R.string.sort_descending)
}

enum class ViewMode(val label: String, @StringRes val labelRes: Int) {
    LIST("List", R.string.view_list),
    COMPACT_LIST("Compact", R.string.view_compact),
    GRID("Grid", R.string.view_grid)
}

enum class ThemeMode(val label: String, @StringRes val labelRes: Int) {
    SYSTEM("System", R.string.theme_system),
    LIGHT("Light", R.string.theme_light),
    DARK("Dark", R.string.theme_dark)
}

enum class FileCategory(val label: String, @StringRes val labelRes: Int) {
    IMAGE("Images", R.string.cat_images),
    VIDEO("Videos", R.string.cat_videos),
    AUDIO("Audio", R.string.cat_audio),
    DOCUMENT("Documents", R.string.cat_documents),
    ARCHIVE("Archives", R.string.cat_archives),
    APK("APKs", R.string.cat_apks),
    CODE("Code & text", R.string.cat_code),
    FOLDER("Folder", R.string.label_folder),
    OTHER("Other", R.string.cat_other)
}

enum class LibraryCategory(
    val title: String,
    val subtitle: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int
) {
    IMAGES("Images", "Photos & screenshots", R.string.cat_images, R.string.lib_images_sub),
    AUDIO("Audio", "Music & recordings", R.string.cat_audio, R.string.lib_audio_sub),
    VIDEOS("Videos", "Clips & movies", R.string.cat_videos, R.string.lib_videos_sub),
    DOCUMENTS("Documents", "PDF, Office & text", R.string.cat_documents, R.string.lib_documents_sub),
    NEW_FILES("New files", "Last 7 days", R.string.lib_new_files, R.string.lib_new_files_sub),
    APKS("APKs", "Installers", R.string.cat_apks, R.string.lib_apks_sub),
    ARCHIVES("Archives", "ZIP, 7Z, TAR, GZ", R.string.cat_archives, R.string.lib_archives_sub)
}

enum class ClipboardOperation {
    COPY,
    MOVE,

    /** Files shared from another app ("Save to LibreCX"), saved wherever the user taps Save here. */
    IMPORT
}

enum class ConflictAction {
    OVERWRITE,
    OVERWRITE_IF_NEWER,
    RENAME,
    SKIP,
    CANCEL
}

enum class SearchDateFilter(val label: String, @StringRes val labelRes: Int) {
    ANY("Any date", R.string.date_any),
    TODAY("Today", R.string.date_today),
    LAST_7_DAYS("Last 7 days", R.string.date_last_7_days),
    LAST_30_DAYS("Last 30 days", R.string.date_last_30_days),
    THIS_YEAR("This year", R.string.date_this_year)
}

enum class SearchSizeFilter(val label: String, @StringRes val labelRes: Int) {
    ANY("Any size", R.string.size_any),
    UNDER_1MB("< 1 MB", R.string.size_under_1mb),
    BETWEEN_1_10MB("1 MB – 10 MB", R.string.size_1_10mb),
    BETWEEN_10_100MB("10 MB – 100 MB", R.string.size_10_100mb),
    OVER_100MB("> 100 MB", R.string.size_over_100mb)
}

data class SearchFilter(
    val category: FileCategory? = null,
    val dateFilter: SearchDateFilter = SearchDateFilter.ANY,
    val sizeFilter: SearchSizeFilter = SearchSizeFilter.ANY
) {
    val isActive: Boolean
        get() = category != null || dateFilter != SearchDateFilter.ANY || sizeFilter != SearchSizeFilter.ANY
}

data class BatchRenameSpec(
    val namePattern: String = "[Nombre]",
    val extensionPattern: String = "[Ext]",
    val startNumber: Int = 1,
    val paddingDigits: Int = 2,
    val findText: String = "",
    val replaceWith: String = ""
)

data class FileOperationProgress(
    val title: String,
    val currentFileName: String,
    val processedCount: Int,
    val totalCount: Int,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = 0L
)

data class ConflictPrompt(
    val sourceFile: String,
    val destinationFile: String,
    val sourceSize: Long,
    val sourceModified: Long,
    val destSize: Long,
    val destModified: Long
)

data class ExifMetadata(
    val resolution: String? = null,
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val dateTaken: String? = null,
    val aperture: String? = null,
    val exposureTime: String? = null,
    val iso: String? = null,
    val focalLength: String? = null
)

@Immutable
data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    val mimeType: String = "*/*",
    val category: FileCategory = if (isDirectory) FileCategory.FOLDER else FileCategory.OTHER,
    val isHidden: Boolean = name.startsWith("."),
    val childCount: Int? = null,
    val contentUri: String? = null,
    val isRemote: Boolean = false,
    val canRead: Boolean = true,
    val canWrite: Boolean = true,
    val formattedSize: String = "",
    val formattedDate: String = ""
)

@Immutable
data class MediaFolderGroup(
    val folderPath: String,
    val folderName: String,
    val items: List<FileItem>,
    val totalBytes: Long,
    val latestModified: Long,
    val previewItem: FileItem?
)

@Immutable
data class StorageVolumeInfo(
    val id: String,
    val name: String,
    val path: String,
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val isPrimary: Boolean,
    val isRemovable: Boolean
) {
    val usageFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class StorageBreakdown(
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val imagesBytes: Long = 0L,
    val videosBytes: Long = 0L,
    val audioBytes: Long = 0L,
    val documentsBytes: Long = 0L,
    val archivesAndApksBytes: Long = 0L,
    val appsBytes: Long = 0L,
    val otherBytes: Long = 0L
)

@Immutable
data class LibraryCategorySummary(
    val category: LibraryCategory,
    val count: Int,
    val totalBytes: Long
)

@Immutable
data class InstalledAppInfo(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val apkPath: String,
    val apkSize: Long,
    val installedTime: Long,
    val updatedTime: Long,
    val isSystemApp: Boolean,
    val lastUsedTime: Long = 0L
)

@Immutable
@Serializable
data class FolderViewPref(
    val viewMode: ViewMode,
    val sortField: SortField,
    val sortOrder: SortOrder
)

@Immutable
data class SystemTrashItem(
    val contentUri: String,
    val name: String,
    val sizeBytes: Long,
    val dateExpiresMillis: Long,
    val mimeType: String
)

@Immutable
@Serializable
data class TrashEntry(
    val id: String,
    val originalPath: String,
    val originalName: String,
    val trashedFileName: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val deletedAtMillis: Long
)

@Serializable
enum class NetworkProtocol(val label: String, val defaultPort: Int, @StringRes val labelRes: Int) {
    SMB("Local network (SMB)", 445, R.string.proto_smb),
    FTP("FTP", 21, R.string.proto_ftp),
    FTPS("FTPS (TLS)", 21, R.string.proto_ftps),
    SFTP("SFTP (SSH)", 22, R.string.proto_sftp),
    WEBDAV("WebDAV", 443, R.string.proto_webdav),
    SAF_CLOUD("Cloud / SAF", 0, R.string.proto_saf_cloud)
}

@Immutable
@Serializable
data class NetworkLocation(
    val id: String,
    val name: String,
    val protocol: NetworkProtocol,
    val host: String = "",
    val port: Int = protocol.defaultPort,
    val domain: String = "",
    val shareName: String = "",
    val username: String = "",
    val password: String = "",
    val privateKeyPath: String = "",
    val privateKeyPassphrase: String = "",
    val basePath: String = "/",
    val useHttps: Boolean = true,
    val acceptSelfSigned: Boolean = false,
    val anonymous: Boolean = false,
    val encoding: String = "UTF-8",
    val ftpsImplicit: Boolean = false,
    val ftpPassive: Boolean = true,
    val treeUri: String? = null
) {
    override fun toString(): String =
        "NetworkLocation(id=$id, name=$name, protocol=$protocol, host=$host, port=$port, username=$username, anonymous=$anonymous)"
}

data class DiscoveredHost(
    val ipAddress: String,
    val hostName: String,
    val openPorts: List<Int>
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<FileItem>
) {
    val reclaimableBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class FolderSizeInfo(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val fileCount: Int
)

sealed interface StorageScanProgress {
    data class ScanningFiles(val scannedFiles: Int = 0) : StorageScanProgress

    data class CheckingDuplicates(
        val checkedFiles: Int,
        val totalFiles: Int,
        val fraction: Float,
        val verifyingContents: Boolean
    ) : StorageScanProgress
}

data class StorageAnalysisResult(
    val breakdown: StorageBreakdown = StorageBreakdown(),
    val largeFiles: List<FileItem> = emptyList(),
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val emptyDirectories: List<FileItem> = emptyList(),
    val junkFiles: List<FileItem> = emptyList(),
    val largestFolders: List<FolderSizeInfo> = emptyList(),
    val scannedFilesCount: Int = 0,
    val progress: StorageScanProgress? = null
)

data class ClipboardState(
    val items: List<FileItem>,
    val operation: ClipboardOperation,
    val remoteSourceLocation: NetworkLocation? = null
)

data class ArchiveEntryInfo(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val compressedSize: Long,
    val isEncrypted: Boolean = false
)

@Immutable
@Serializable
data class BookmarkItem(
    val name: String,
    val path: String
)

@Immutable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val viewMode: ViewMode = ViewMode.LIST,
    val gridColumns: Int = 3,
    val hideGridFilename: Boolean = false,
    val showThumbnails: Boolean = true,
    val sortField: SortField = SortField.NAME,
    val sortOrder: SortOrder = SortOrder.ASCENDING,
    val showHiddenFiles: Boolean = false,
    val useRecycleBin: Boolean = true,
    val showRecycleConfirmation: Boolean = true,
    val foldersFirst: Boolean = true,
    val useInternalImageViewer: Boolean = true,
    val useInternalVideoPlayer: Boolean = true,
    val useInternalMusicPlayer: Boolean = true,
    val useInternalTextEditor: Boolean = true,
    val textEditorWordWrap: Boolean = true,
    val textEditorLineNumbers: Boolean = true,
    val textEditorFontSize: Int = 14,
    val ftpPort: Int = 2121,
    val ftpAnonymous: Boolean = true,
    val ftpUsername: String = "librecx",
    val ftpPassword: String = "1234",
    val ftpReadOnly: Boolean = false
) {
    override fun toString(): String =
        "AppSettings(themeMode=$themeMode, viewMode=$viewMode, sortField=$sortField, sortOrder=$sortOrder, ftpPort=$ftpPort, ftpAnonymous=$ftpAnonymous, ftpReadOnly=$ftpReadOnly)"
}

enum class NetworkServerMode(val label: String, @StringRes val labelRes: Int) {
    FTP("FTP", R.string.server_mode_ftp),
    HTTP("Web (HTTP)", R.string.server_mode_http)
}

data class FtpServerState(
    val isRunning: Boolean = false,
    val mode: NetworkServerMode = NetworkServerMode.FTP,
    val url: String = "",
    val port: Int = 2121,
    val rootPath: String = "",
    val activeConnections: Int = 0,
    val anonymous: Boolean = true,
    val username: String = "librecx",
    val password: String = "1234",
    val readOnly: Boolean = false,
    val errorMessage: String? = null
) {
    override fun toString(): String =
        "FtpServerState(isRunning=$isRunning, mode=$mode, url=$url, port=$port, activeConnections=$activeConnections, anonymous=$anonymous, readOnly=$readOnly)"
}
