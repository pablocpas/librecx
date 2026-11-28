package org.librecx.explorer.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class MainTab(val title: String) {
    LOCAL("Local"),
    LIBRARY("Biblioteca"),
    NETWORK("Red")
}

enum class SortField(val label: String) {
    NAME("Nombre"),
    DATE("Fecha"),
    SIZE("Tamaño"),
    TYPE("Tipo")
}

enum class SortOrder(val label: String) {
    ASCENDING("Ascendente"),
    DESCENDING("Descendente")
}

enum class ViewMode(val label: String) {
    LIST("Lista"),
    COMPACT_LIST("Compacta"),
    GRID("Cuadrícula")
}

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Oscuro")
}

enum class FileCategory(val label: String) {
    IMAGE("Imágenes"),
    VIDEO("Vídeos"),
    AUDIO("Audio"),
    DOCUMENT("Documentos"),
    ARCHIVE("Comprimidos"),
    APK("APKs"),
    CODE("Código y texto"),
    FOLDER("Carpeta"),
    OTHER("Otros")
}

enum class LibraryCategory(val title: String, val subtitle: String) {
    IMAGES("Imágenes", "Fotos y capturas"),
    AUDIO("Audio", "Música y grabaciones"),
    VIDEOS("Vídeos", "Clips y películas"),
    DOCUMENTS("Documentos", "PDF, Office y texto"),
    NEW_FILES("Archivos nuevos", "Últimos 7 días"),
    APKS("APKs", "Instaladores"),
    ARCHIVES("Comprimidos", "ZIP, 7Z, TAR, GZ")
}

enum class ClipboardOperation {
    COPY,
    MOVE
}

enum class ConflictAction {
    OVERWRITE,
    OVERWRITE_IF_NEWER,
    RENAME,
    SKIP,
    CANCEL
}

enum class SearchDateFilter(val label: String) {
    ANY("Cualquier fecha"),
    TODAY("Hoy"),
    LAST_7_DAYS("Últimos 7 días"),
    LAST_30_DAYS("Últimos 30 días"),
    THIS_YEAR("Este año")
}

enum class SearchSizeFilter(val label: String) {
    ANY("Cualquier tamaño"),
    UNDER_1MB("< 1 MB"),
    BETWEEN_1_10MB("1 MB – 10 MB"),
    BETWEEN_10_100MB("10 MB – 100 MB"),
    OVER_100MB("> 100 MB")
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
enum class NetworkProtocol(val label: String, val defaultPort: Int) {
    SMB("Red local (SMB)", 445),
    FTP("FTP", 21),
    FTPS("FTPS (TLS)", 21),
    SFTP("SFTP (SSH)", 22),
    WEBDAV("WebDAV", 443),
    SAF_CLOUD("Nube / SAF", 0)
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
)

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

data class StorageAnalysisResult(
    val breakdown: StorageBreakdown = StorageBreakdown(),
    val largeFiles: List<FileItem> = emptyList(),
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val emptyDirectories: List<FileItem> = emptyList(),
    val junkFiles: List<FileItem> = emptyList(),
    val largestFolders: List<FolderSizeInfo> = emptyList(),
    val scannedFilesCount: Int = 0,
    val isScanning: Boolean = false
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
)

enum class NetworkServerMode(val label: String) {
    FTP("FTP"),
    HTTP("Web (HTTP)")
}

data class FtpServerState(
    val isRunning: Boolean = false,
    val mode: NetworkServerMode = NetworkServerMode.FTP,
    val url: String = "",
    val port: Int = 2121,
    val rootPath: String = "",
    val activeConnections: Int = 0,
    val errorMessage: String? = null
)
