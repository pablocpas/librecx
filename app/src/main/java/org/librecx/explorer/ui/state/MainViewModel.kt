package org.librecx.explorer.ui.state

import android.app.Activity
import android.app.Application
import android.app.DownloadManager
import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.librecx.explorer.LibreCxApp
import org.librecx.explorer.MainActivity
import org.librecx.explorer.R
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.ArchiveEntryInfo
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.BookmarkItem
import org.librecx.explorer.data.model.ClipboardOperation
import org.librecx.explorer.data.model.ClipboardState
import org.librecx.explorer.data.model.ConflictAction
import org.librecx.explorer.data.model.ConflictPrompt
import org.librecx.explorer.data.model.DiscoveredHost
import org.librecx.explorer.data.model.ExifMetadata
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.FileOperationProgress
import org.librecx.explorer.data.model.FolderViewPref
import org.librecx.explorer.data.model.FtpServerState
import org.librecx.explorer.data.model.InstalledAppInfo
import org.librecx.explorer.data.model.LibraryCategory
import org.librecx.explorer.data.model.LibraryCategorySummary
import org.librecx.explorer.data.model.MainTab
import org.librecx.explorer.data.model.MediaFolderGroup
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.data.model.NetworkServerMode
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.model.StorageAnalysisResult
import org.librecx.explorer.data.model.StorageBreakdown
import org.librecx.explorer.data.model.StorageScanProgress
import org.librecx.explorer.data.model.StorageVolumeInfo
import org.librecx.explorer.data.model.SystemTrashItem
import org.librecx.explorer.data.model.ThemeMode
import org.librecx.explorer.data.model.TrashEntry
import org.librecx.explorer.data.model.ViewMode
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.IncomingContent
import org.librecx.explorer.data.repository.MediaScannerHelper
import org.librecx.explorer.data.repository.RemoteFileRepository
import org.librecx.explorer.data.repository.SplitApkInstaller
import org.librecx.explorer.data.repository.SystemTrashRepository
import org.librecx.explorer.service.FileTransferService
import org.librecx.explorer.service.FtpServerService
import java.io.File
import java.nio.charset.Charset
import java.util.UUID

sealed interface ScreenDestination {
    data object Home : ScreenDestination
    data class LocalBrowser(val path: String, val rootLabel: String? = null) : ScreenDestination
    data class LibraryCategoryView(
        val category: LibraryCategory,
        val folderPath: String? = null,
        val folderTitle: String? = null
    ) : ScreenDestination
    data class SafBrowser(val title: String, val treeUri: String) : ScreenDestination
    data class RemoteBrowser(val location: NetworkLocation, val currentPath: String) : ScreenDestination
    data object AccessFromNetwork : ScreenDestination
    data object Apps : ScreenDestination
    data object RecycleBin : ScreenDestination
    data object Analyzer : ScreenDestination
    data object Settings : ScreenDestination
}

data class TextEditorState(
    val file: File,
    val content: String,
    val charsetName: String = "UTF-8",
    val isSaving: Boolean = false,
    val remoteTarget: Pair<NetworkLocation, String>? = null,
    val totalFileBytes: Long = file.length(),
    val isTruncated: Boolean = false,
    val isReadOnlyLargeFile: Boolean = false,
    /** URI of the document another app asked us to open; edits are written back there when allowed. */
    val externalTarget: String? = null,
    val externalTargetWritable: Boolean = false
)

data class ImageViewerState(
    val items: List<FileItem>,
    val currentIndex: Int,
    val exif: ExifMetadata? = null,
    val remoteLocation: NetworkLocation? = null,
    val resolvedLocalPath: String? = null,
    val isLoadingRemote: Boolean = false
)

data class MediaPlayerState(
    val items: List<FileItem>,
    val currentIndex: Int,
    val isVideo: Boolean
)

data class ArchivePreviewState(
    val archiveFile: File,
    val entries: List<ArchiveEntryInfo>,
    val archiveSizeBytes: Long = 0L,
    val isEncrypted: Boolean = entries.any { it.isEncrypted }
)

data class PdfViewerState(
    val file: File,
    val item: FileItem,
    val displayName: String = item.name
)

data class PropertiesState(
    val item: FileItem,
    val computedSize: Long,
    val childFileCount: Int?,
    val md5: String?,
    val sha1: String?,
    val sha256: String?,
    val exif: ExifMetadata? = null,
    val isComputingHash: Boolean = false,
    val isCalculatingSize: Boolean = false
)

data class MainUiState(
    val selectedTab: MainTab = MainTab.LOCAL,
    val destination: ScreenDestination = ScreenDestination.Home,
    val hasAllFilesAccess: Boolean = false,
    val isRefreshingHome: Boolean = false,
    val storageVolumes: List<StorageVolumeInfo> = emptyList(),
    val quickBreakdown: StorageBreakdown = StorageBreakdown(),
    val librarySummaries: List<LibraryCategorySummary> = emptyList(),
    val libraryGroupedByFolder: Boolean = true,
    val mediaFolderGroups: List<MediaFolderGroup> = emptyList(),
    val trashCount: Int = 0,
    val trashTotalBytes: Long = 0L,
    val trashItems: List<TrashEntry> = emptyList(),
    val systemTrashItems: List<SystemTrashItem> = emptyList(),
    val browserItems: List<FileItem> = emptyList(),
    val openLocations: List<ScreenDestination> = emptyList(),
    val currentPathSpace: Pair<Long, Long>? = null,
    val isBrowserLoading: Boolean = false,
    val hasLoadedBrowserItems: Boolean = true,
    val browserError: String? = null,
    val selectedPaths: Set<String> = emptySet(),
    val searchQuery: String = "",
    val searchFilter: SearchFilter = SearchFilter(),
    val isSearchActive: Boolean = false,
    val isRecursiveSearch: Boolean = false,
    /** True while [browserItems] holds recursive search results instead of the folder listing. */
    val searchResultsActive: Boolean = false,
    val clipboard: ClipboardState? = null,
    val operationProgress: FileOperationProgress? = null,
    val isTransferMinimized: Boolean = false,
    val conflictPrompt: ConflictPrompt? = null,
    val apps: List<InstalledAppInfo> = emptyList(),
    val apkFiles: List<FileItem> = emptyList(),
    val showSystemApps: Boolean = false,
    val hasUsageAccess: Boolean = false,
    val isAppsLoading: Boolean = false,
    val analysis: StorageAnalysisResult = StorageAnalysisResult(),
    val discoveredHosts: List<DiscoveredHost> = emptyList(),
    val isScanningLan: Boolean = false,
    val textEditor: TextEditorState? = null,
    val imageViewer: ImageViewerState? = null,
    val mediaPlayer: MediaPlayerState? = null,
    val archivePreview: ArchivePreviewState? = null,
    val pdfViewer: PdfViewerState? = null,
    val properties: PropertiesState? = null,
    val sessionMode: ExternalSessionMode = ExternalSessionMode.NORMAL,
    val pickRequest: PickRequest? = null,
    val isPreparingExternal: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as LibreCxApp
    private val settingsRepo = app.settingsRepository
    private val localRepo = app.localFileRepository
    private val trashRepo = app.recycleBinRepository
    private val analyzerRepo = app.storageAnalyzerRepository
    private val appRepo = app.appManagerRepository
    private val remoteRepo = app.remoteFileRepository

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val bookmarks: StateFlow<List<BookmarkItem>> = settingsRepo.bookmarksFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val networkLocations: StateFlow<List<NetworkLocation>> = settingsRepo.networkLocationsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val folderViewPrefs: StateFlow<Map<String, FolderViewPref>> = settingsRepo.folderViewPrefsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val playbackPositions: StateFlow<Map<String, Long>> = settingsRepo.playbackPositionsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val ftpServerState: StateFlow<FtpServerState> = FtpServerService.state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    // Buffered so a result produced while the activity is stopped (e.g. a slow download) is never lost.
    private val _externalEvents = Channel<ExternalEvent>(Channel.BUFFERED)
    val externalEvents: Flow<ExternalEvent> = _externalEvents.receiveAsFlow()
    private var sessionStarted = false
    private var launchIntentHandled = false

    private data class CachedDir(
        val items: List<FileItem>,
        val dirLastModified: Long,
        val sortSignature: String
    )

    private val backStack = ArrayDeque<ScreenDestination>()
    private var browserLoadJob: Job? = null
    private var childCountJob: Job? = null
    private var activeTransferJob: Job? = null
    private var propertiesJob: Job? = null
    private var analyzerJob: Job? = null
    private var appsLoadJob: Job? = null
    private var trashLoadJob: Job? = null
    private var lanScanJob: Job? = null
    private val analyzerMutex = Mutex()
    private var analysisTargetPath: String? = null
    private val cachedLibraryItemsByCategory = HashMap<LibraryCategory, List<FileItem>>()
    private var pendingConflictDeferred: CompletableDeferred<Pair<ConflictAction, Boolean>>? = null
    private var lastDashboardRefreshMs: Long = 0L

    private val directoryCache = object : LinkedHashMap<String, CachedDir>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedDir>?): Boolean = size > 40
    }

    private fun effectiveSettingsForPath(path: String): AppSettings {
        val base = settings.value
        val override = folderViewPrefs.value[path] ?: return base
        return base.copy(
            viewMode = override.viewMode,
            sortField = override.sortField,
            sortOrder = override.sortOrder
        )
    }

    private fun currentSortSignature(s: AppSettings): String =
        "${s.showHiddenFiles}|${s.sortField.name}|${s.sortOrder.name}|${s.foldersFirst}"

    private fun invalidateDirCache(path: String? = null) {
        if (path == null) directoryCache.clear() else directoryCache.remove(path)
    }

    init {
        refreshDashboard(force = true)
        viewModelScope.launch {
            _uiState.map { it.operationProgress }.distinctUntilChanged().collect { progress ->
                if (progress != null) {
                    FileTransferService.startOrUpdate(app, progress) { cancelActiveOperation() }
                } else {
                    FileTransferService.stop(app)
                    if (_uiState.value.isTransferMinimized) {
                        _uiState.update { it.copy(isTransferMinimized = false) }
                    }
                }
            }
        }
    }

    fun minimizeActiveTransfer() {
        _uiState.update { it.copy(isTransferMinimized = true) }
    }

    fun expandActiveTransfer() {
        _uiState.update { it.copy(isTransferMinimized = false) }
    }

    private fun openPdfViewer(file: File, item: FileItem) {
        _uiState.update { it.copy(pdfViewer = PdfViewerState(file = file, item = item)) }
    }

    fun closePdfViewer() {
        _uiState.update { it.copy(pdfViewer = null) }
    }

    fun emitMessage(msg: String) {
        _messages.tryEmit(msg)
    }

    fun onPermissionStatusChanged() {
        val currentAccess = localRepo.hasAllFilesAccess()
        val accessChanged = currentAccess != _uiState.value.hasAllFilesAccess
        val stale = System.currentTimeMillis() - lastDashboardRefreshMs > 25_000L
        if (accessChanged || stale) {
            refreshDashboard(force = true)
            if (accessChanged) reloadDestination(_uiState.value.destination)
        }
    }

    fun refreshDashboard(showPullRefresh: Boolean = false, force: Boolean = true) {
        if (!force && System.currentTimeMillis() - lastDashboardRefreshMs < 10_000L) return
        lastDashboardRefreshMs = System.currentTimeMillis()
        viewModelScope.launch {
            if (showPullRefresh) _uiState.update { it.copy(isRefreshingHome = true) }

            // Phase 1 (< 5ms): StatFs volumes + trash metadata paint Storage Ring immediately on Frame 1
            val hasAccess = localRepo.hasAllFilesAccess()
            val volumes = localRepo.getStorageVolumes()
            val trash = trashRepo.listTrash()
            val primary = volumes.firstOrNull { it.isPrimary } ?: volumes.firstOrNull()

            _uiState.update {
                it.copy(
                    hasAllFilesAccess = hasAccess,
                    storageVolumes = volumes,
                    trashCount = trash.size,
                    trashTotalBytes = trash.sumOf { t -> t.sizeBytes },
                    trashItems = trash,
                    quickBreakdown = it.quickBreakdown.copy(
                        totalBytes = primary?.totalBytes ?: 0L,
                        usedBytes = primary?.usedBytes ?: 0L,
                        freeBytes = primary?.freeBytes ?: 0L
                    )
                )
            }

            // Phase 2: Parallel zero-allocation MediaStore summary aggregation
            val summaries = localRepo.getLibrarySummaries()
            val imgBytes = summaries.firstOrNull { it.category == LibraryCategory.IMAGES }?.totalBytes ?: 0L
            val vidBytes = summaries.firstOrNull { it.category == LibraryCategory.VIDEOS }?.totalBytes ?: 0L
            val audBytes = summaries.firstOrNull { it.category == LibraryCategory.AUDIO }?.totalBytes ?: 0L
            val docBytes = summaries.firstOrNull { it.category == LibraryCategory.DOCUMENTS }?.totalBytes ?: 0L
            val arcBytes = (summaries.firstOrNull { it.category == LibraryCategory.ARCHIVES }?.totalBytes ?: 0L) +
                (summaries.firstOrNull { it.category == LibraryCategory.APKS }?.totalBytes ?: 0L)
            val used = primary?.usedBytes ?: 0L
            val known = imgBytes + vidBytes + audBytes + docBytes + arcBytes
            val appsAndOther = (used - known).coerceAtLeast(0L)

            _uiState.update {
                it.copy(
                    isRefreshingHome = false,
                    librarySummaries = summaries,
                    quickBreakdown = StorageBreakdown(
                        totalBytes = primary?.totalBytes ?: 0L,
                        usedBytes = used,
                        freeBytes = primary?.freeBytes ?: 0L,
                        imagesBytes = imgBytes,
                        videosBytes = vidBytes,
                        audioBytes = audBytes,
                        documentsBytes = docBytes,
                        archivesAndApksBytes = arcBytes,
                        appsBytes = appsAndOther,
                        otherBytes = 0L
                    )
                )
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun goHome() {
        backStack.clear()
        browserLoadJob?.cancel()
        childCountJob?.cancel()
        analyzerJob?.cancel()
        _uiState.update {
            it.copy(
                destination = ScreenDestination.Home,
                browserItems = emptyList(),
                mediaFolderGroups = emptyList(),
                isBrowserLoading = false,
                hasLoadedBrowserItems = true,
                currentPathSpace = null,
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
                searchFilter = SearchFilter(),
                isRecursiveSearch = false,
                searchResultsActive = false,
                browserError = null
            )
        }
        refreshDashboard()
    }

    private fun navigateTo(dest: ScreenDestination, pushCurrent: Boolean = true) {
        val current = _uiState.value.destination
        if (current is ScreenDestination.Analyzer && dest !is ScreenDestination.Analyzer) {
            analyzerJob?.cancel()
        }
        if (dest != current) {
            browserLoadJob?.cancel()
            childCountJob?.cancel()
        }
        if (pushCurrent && current != dest) backStack.addLast(current)
        val expectsAsyncLoad = dest is ScreenDestination.RemoteBrowser ||
            dest is ScreenDestination.SafBrowser ||
            dest is ScreenDestination.LibraryCategoryView
        val isBrowserDest = expectsAsyncLoad || dest is ScreenDestination.LocalBrowser
        _uiState.update {
            it.copy(
                destination = dest,
                browserItems = if (dest != current) emptyList() else it.browserItems,
                mediaFolderGroups = if (dest != current) emptyList() else it.mediaFolderGroups,
                isBrowserLoading = if (dest != current && expectsAsyncLoad) true else false,
                hasLoadedBrowserItems = if (dest != current && isBrowserDest) false else it.hasLoadedBrowserItems,
                currentPathSpace = if (dest != current) null else it.currentPathSpace,
                selectedPaths = emptySet(),
                isSearchActive = false,
                searchQuery = "",
                searchFilter = SearchFilter(),
                isRecursiveSearch = false,
                searchResultsActive = false,
                browserError = null
            )
        }
    }

    private fun isAtVolumeRoot(path: String): Boolean {
        val clean = path.trimEnd('/')
        if (clean.isEmpty() || clean == "/") return true
        val primary = localRepo.primaryStorageRoot().absolutePath.trimEnd('/')
        if (clean == primary) return true
        return _uiState.value.storageVolumes.any { it.path.trimEnd('/') == clean }
    }

    private fun reloadIfCurrent(dest: ScreenDestination) {
        if (_uiState.value.destination == dest) {
            reloadDestination(dest)
        }
    }

    fun canNavigateBack(): Boolean {
        val state = _uiState.value
        return state.selectedPaths.isNotEmpty() ||
            state.isSearchActive ||
            state.destination != ScreenDestination.Home ||
            backStack.isNotEmpty()
    }

    fun navigateUpOneLevel(): Boolean {
        return when (val dest = _uiState.value.destination) {
            is ScreenDestination.LocalBrowser -> {
                val parent = File(dest.path).parentFile
                if (parent != null && !isAtVolumeRoot(dest.path) && parent.canRead()) {
                    openLocalDirectory(parent.absolutePath, pushToStack = false)
                    true
                } else {
                    navigateBack()
                }
            }
            is ScreenDestination.RemoteBrowser -> {
                val clean = dest.currentPath.trimEnd('/')
                if (clean.isNotEmpty() && clean != "/" && clean != dest.location.basePath.trimEnd('/')) {
                    val parent = clean.substringBeforeLast('/', "").ifEmpty { "/" }
                    openRemoteLocation(dest.location, parent, pushToStack = false)
                    true
                } else {
                    navigateBack()
                }
            }
            else -> navigateBack()
        }
    }

    fun navigateBack(): Boolean {
        val state = _uiState.value
        if (state.selectedPaths.isNotEmpty()) {
            clearSelection()
            return true
        }
        if (state.isSearchActive) {
            closeSearch()
            return true
        }
        when (val dest = state.destination) {
            is ScreenDestination.LocalBrowser -> {
                val parent = File(dest.path).parentFile
                if (parent != null && !isAtVolumeRoot(dest.path) && parent.canRead()) {
                    openLocalDirectory(parent.absolutePath, pushToStack = false)
                    return true
                }
            }
            is ScreenDestination.LibraryCategoryView -> {
                if (dest.folderPath != null) {
                    val cached = cachedLibraryItemsByCategory[dest.category]
                    _uiState.update {
                        it.copy(
                            destination = ScreenDestination.LibraryCategoryView(dest.category),
                            browserItems = cached ?: emptyList(),
                            hasLoadedBrowserItems = cached != null,
                            selectedPaths = emptySet()
                        )
                    }
                    if (cached == null) loadLibraryCategory(dest.category, null)
                    return true
                }
            }
            is ScreenDestination.RemoteBrowser -> {
                val clean = dest.currentPath.trimEnd('/')
                if (clean.isNotEmpty() && clean != "/" && clean != dest.location.basePath.trimEnd('/')) {
                    val parent = clean.substringBeforeLast('/', "").ifEmpty { "/" }
                    openRemoteLocation(dest.location, parent, pushToStack = false)
                    return true
                }
            }
            else -> Unit
        }

        if (backStack.isNotEmpty()) {
            val prev = backStack.removeLast()
            browserLoadJob?.cancel()
            childCountJob?.cancel()
            if (state.destination is ScreenDestination.Analyzer && prev !is ScreenDestination.Analyzer) {
                analyzerJob?.cancel()
            }
            val cachedItems = if (prev is ScreenDestination.LocalBrowser) {
                val s = effectiveSettingsForPath(prev.path)
                val sig = currentSortSignature(s)
                directoryCache[prev.path]?.takeIf { it.sortSignature == sig }?.items
            } else null
            val expectsAsyncLoad = prev is ScreenDestination.RemoteBrowser ||
                prev is ScreenDestination.SafBrowser ||
                prev is ScreenDestination.LibraryCategoryView
            _uiState.update {
                it.copy(
                    destination = prev,
                    browserItems = cachedItems ?: emptyList(),
                    mediaFolderGroups = emptyList(),
                    isBrowserLoading = expectsAsyncLoad,
                    hasLoadedBrowserItems = if (prev is ScreenDestination.LocalBrowser) cachedItems != null else !expectsAsyncLoad,
                    currentPathSpace = null,
                    selectedPaths = emptySet(),
                    isSearchActive = false,
                    searchQuery = "",
                    searchFilter = SearchFilter(),
                    isRecursiveSearch = false,
                    searchResultsActive = false,
                    browserError = null
                )
            }
            if (prev is ScreenDestination.LocalBrowser) {
                val s = effectiveSettingsForPath(prev.path)
                val sig = currentSortSignature(s)
                loadLocalDirectory(prev.path, directoryCache[prev.path]?.takeIf { it.sortSignature == sig })
            } else {
                reloadDestination(prev)
            }
            return true
        }
        if (state.destination != ScreenDestination.Home) {
            goHome()
            return true
        }
        return false
    }

    fun refreshCurrentBrowser() {
        val dest = _uiState.value.destination
        if (dest is ScreenDestination.LocalBrowser) invalidateDirCache(dest.path)
        reloadDestination(dest)
    }

    private fun reloadDestination(dest: ScreenDestination) {
        when (dest) {
            ScreenDestination.Home -> refreshDashboard()
            is ScreenDestination.LocalBrowser -> loadLocalDirectory(dest.path)
            is ScreenDestination.LibraryCategoryView -> loadLibraryCategory(dest.category, dest.folderPath)
            is ScreenDestination.SafBrowser -> loadSafTree(dest.treeUri)
            is ScreenDestination.RemoteBrowser -> loadRemoteDirectory(dest.location, dest.currentPath)
            ScreenDestination.AccessFromNetwork -> Unit
            ScreenDestination.Apps -> loadInstalledApps()
            ScreenDestination.RecycleBin -> loadTrash()
            ScreenDestination.Analyzer -> Unit
            ScreenDestination.Settings -> Unit
        }
    }

    fun openGlobalSearch() {
        val root = localRepo.primaryStorageRoot().absolutePath
        navigateTo(ScreenDestination.LocalBrowser(root))
        loadLocalDirectory(root)
        _uiState.update { it.copy(isSearchActive = true, isRecursiveSearch = true) }
    }

    fun openPrimaryStorage() = openLocalDirectory(localRepo.primaryStorageRoot().absolutePath)
    fun openDownloads() = openLocalDirectory(localRepo.downloadsDirectory().absolutePath)
    fun openAccessFromNetwork() = navigateTo(ScreenDestination.AccessFromNetwork)

    private fun openLocationKey(dest: ScreenDestination): String? = when (dest) {
        is ScreenDestination.LocalBrowser -> "local:${dest.path}"
        is ScreenDestination.RemoteBrowser -> "remote:${dest.location.id}:${dest.currentPath}"
        else -> null
    }

    private fun trackOpenLocation(dest: ScreenDestination) {
        val key = openLocationKey(dest) ?: return
        _uiState.update { st ->
            val updated = buildList {
                add(dest)
                for (existing in st.openLocations) {
                    if (openLocationKey(existing) != key && size < 8) {
                        add(existing)
                    }
                }
            }
            st.copy(openLocations = updated)
        }
    }

    fun switchToOpenLocation(dest: ScreenDestination) {
        when (dest) {
            is ScreenDestination.LocalBrowser -> openLocalDirectory(dest.path, pushToStack = true)
            is ScreenDestination.RemoteBrowser -> openRemoteLocation(dest.location, dest.currentPath, pushToStack = true)
            else -> Unit
        }
    }

    fun removeOpenLocation(dest: ScreenDestination) {
        val key = openLocationKey(dest) ?: return
        _uiState.update { st ->
            st.copy(openLocations = st.openLocations.filterNot { openLocationKey(it) == key })
        }
    }

    fun openLocalDirectory(path: String, pushToStack: Boolean = true) {
        val current = _uiState.value.destination
        val shouldPush = pushToStack && current !is ScreenDestination.LocalBrowser
        val newDest = ScreenDestination.LocalBrowser(path)

        val s = effectiveSettingsForPath(path)
        val sig = currentSortSignature(s)
        val cached = directoryCache[path]?.takeIf { it.sortSignature == sig }

        // Fast path: folder is already cached -> switch immediately with populated items
        if (cached != null) {
            if (shouldPush && current != newDest) {
                backStack.addLast(current)
            }
            _uiState.update {
                it.copy(
                    destination = newDest,
                    browserItems = cached.items,
                    isBrowserLoading = false,
                    hasLoadedBrowserItems = true,
                    selectedPaths = emptySet(),
                    isSearchActive = false,
                    searchQuery = "",
                    searchFilter = SearchFilter(),
                    isRecursiveSearch = false,
                    searchResultsActive = false,
                    browserError = null
                )
            }
            trackOpenLocation(newDest)
            loadLocalDirectory(path, cached)
            return
        }

        // Uncached local folder: read on IO first (typically 3-15ms) so destination + items commit
        // atomically on the exact same frame and the folder slides in ALREADY populated instead of
        // entering an empty screen where folders suddenly pop in.
        // If disk IO is slow (>110ms on a huge directory or slow SD card), transition with a spinner.
        browserLoadJob?.cancel()
        childCountJob?.cancel()
        browserLoadJob = viewModelScope.launch {
            var committed = false
            fun commitTransition(
                items: List<FileItem>,
                pathSpace: Pair<Long, Long>?,
                loading: Boolean,
                hasLoaded: Boolean
            ) {
                if (!committed) {
                    committed = true
                    if (shouldPush && current != newDest) {
                        backStack.addLast(current)
                    }
                    trackOpenLocation(newDest)
                }
                _uiState.update {
                    it.copy(
                        destination = newDest,
                        browserItems = items,
                        currentPathSpace = pathSpace ?: it.currentPathSpace,
                        isBrowserLoading = loading,
                        hasLoadedBrowserItems = hasLoaded,
                        selectedPaths = emptySet(),
                        isSearchActive = false,
                        searchQuery = "",
                        searchFilter = SearchFilter(),
                        isRecursiveSearch = false,
                        searchResultsActive = false,
                        browserError = null
                    )
                }
            }

            val slowFallbackJob = launch {
                delay(110L)
                if (!committed) {
                    commitTransition(
                        items = emptyList(),
                        pathSpace = null,
                        loading = true,
                        hasLoaded = false
                    )
                }
            }

            val (dirModified, pathSpace) = withContext(Dispatchers.IO) {
                File(path).lastModified() to localRepo.getPathStorageSpace(path)
            }
            val rawItems = localRepo.listDirectory(path, s.showHiddenFiles, s.sortField, s.sortOrder, s.foldersFirst)

            // Enrich visible subfolder counts within a tiny 35ms budget so item counts are already
            // shown on Frame 1 without jumping from "Folder" -> "12 items" right after entry.
            val subDirs = rawItems.asSequence().filter { it.isDirectory }.map { it.path }.take(40).toList()
            val fastCounts = if (subDirs.isNotEmpty()) {
                withTimeoutOrNull(35L) { localRepo.countImmediateChildrenFast(subDirs) }
            } else emptyMap()

            val initialItems = if (!fastCounts.isNullOrEmpty()) {
                rawItems.map { item ->
                    if (item.isDirectory) {
                        val c = fastCounts[item.path]
                        if (c != null) item.copy(childCount = c) else item
                    } else item
                }
            } else rawItems

            slowFallbackJob.cancel()
            directoryCache[path] = CachedDir(initialItems, dirModified, sig)

            if (committed) {
                _uiState.update { st ->
                    if ((st.destination as? ScreenDestination.LocalBrowser)?.path == path) {
                        st.copy(
                            browserItems = initialItems,
                            currentPathSpace = pathSpace,
                            isBrowserLoading = false,
                            hasLoadedBrowserItems = true,
                            browserError = null
                        )
                    } else st
                }
            } else {
                commitTransition(
                    items = initialItems,
                    pathSpace = pathSpace,
                    loading = false,
                    hasLoaded = true
                )
            }

            if (subDirs.isNotEmpty() && fastCounts == null) {
                enrichSubdirCountsAsync(path, rawItems, subDirs, dirModified, sig)
            }
        }
    }

    private fun enrichSubdirCountsAsync(
        path: String,
        items: List<FileItem>,
        subDirs: List<String>,
        dirModified: Long,
        sig: String
    ) {
        childCountJob?.cancel()
        childCountJob = viewModelScope.launch {
            val counts = localRepo.countImmediateChildrenFast(subDirs)
            if (counts.isEmpty()) return@launch
            val enriched = items.map { item ->
                if (item.isDirectory) {
                    val c = counts[item.path]
                    if (c != null) item.copy(childCount = c) else item
                } else item
            }
            directoryCache[path] = CachedDir(enriched, dirModified, sig)
            _uiState.update { state ->
                if ((state.destination as? ScreenDestination.LocalBrowser)?.path == path) {
                    state.copy(browserItems = enriched)
                } else state
            }
        }
    }

    private fun loadLocalDirectory(path: String, cached: CachedDir? = null) {
        val state = _uiState.value
        if (state.searchResultsActive && (state.destination as? ScreenDestination.LocalBrowser)?.path == path) {
            // A refresh after delete/rename/paste must not swap search results for the raw folder.
            runRecursiveSearch(path, state.searchQuery, state.searchFilter, debounce = false)
            return
        }
        browserLoadJob?.cancel()
        childCountJob?.cancel()
        browserLoadJob = viewModelScope.launch {
            val s = effectiveSettingsForPath(path)
            val sig = currentSortSignature(s)

            // Only show a spinner if disk read actually takes >140ms (never flashes on normal folders!)
            val spinnerJob = if (cached == null) {
                launch {
                    delay(140L)
                    _uiState.update { st ->
                        if ((st.destination as? ScreenDestination.LocalBrowser)?.path == path) {
                            st.copy(isBrowserLoading = true)
                        } else st
                    }
                }
            } else null

            val (dirModified, pathSpace) = withContext(Dispatchers.IO) {
                File(path).lastModified() to localRepo.getPathStorageSpace(path)
            }

            if (cached != null && cached.dirLastModified == dirModified && dirModified > 0L) {
                spinnerJob?.cancel()
                _uiState.update { st ->
                    if ((st.destination as? ScreenDestination.LocalBrowser)?.path == path) {
                        st.copy(currentPathSpace = pathSpace, isBrowserLoading = false, hasLoadedBrowserItems = true)
                    } else st
                }
                return@launch
            }

            val items = localRepo.listDirectory(path, s.showHiddenFiles, s.sortField, s.sortOrder, s.foldersFirst)
            spinnerJob?.cancel()
            directoryCache[path] = CachedDir(items, dirModified, sig)

            _uiState.update { st ->
                if ((st.destination as? ScreenDestination.LocalBrowser)?.path == path) {
                    st.copy(
                        browserItems = items,
                        currentPathSpace = pathSpace,
                        isBrowserLoading = false,
                        hasLoadedBrowserItems = true,
                        browserError = null
                    )
                } else st
            }

            // Enrich visible subfolder counts asynchronously AFTER directory is already rendered!
            val subDirs = items.asSequence().filter { it.isDirectory }.map { it.path }.take(40).toList()
            if (subDirs.isNotEmpty()) {
                enrichSubdirCountsAsync(path, items, subDirs, dirModified, sig)
            }
        }
    }

    fun openLibraryCategory(category: LibraryCategory) {
        val defaultGroup = category in setOf(
            LibraryCategory.IMAGES, LibraryCategory.VIDEOS, LibraryCategory.AUDIO, LibraryCategory.DOCUMENTS
        )
        navigateTo(ScreenDestination.LibraryCategoryView(category))
        _uiState.update { it.copy(libraryGroupedByFolder = defaultGroup) }
        loadLibraryCategory(category, null)
    }

    fun toggleLibraryGrouping(grouped: Boolean) = _uiState.update { it.copy(libraryGroupedByFolder = grouped) }

    fun openLibraryMediaFolder(group: MediaFolderGroup) {
        val dest = _uiState.value.destination as? ScreenDestination.LibraryCategoryView ?: return
        _uiState.update {
            it.copy(
                destination = ScreenDestination.LibraryCategoryView(dest.category, group.folderPath, group.folderName),
                browserItems = group.items,
                hasLoadedBrowserItems = true,
                selectedPaths = emptySet()
            )
        }
    }

    private fun loadLibraryCategory(category: LibraryCategory, folderPath: String?) {
        browserLoadJob?.cancel()
        browserLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isBrowserLoading = true, browserError = null) }
            val allItems = localRepo.queryLibraryCategory(category)
            cachedLibraryItemsByCategory[category] = allItems
            val (groups, visibleItems) = withContext(Dispatchers.Default) {
                val g = allItems
                    .groupBy { item -> File(item.path).parentFile?.absolutePath ?: "/" }
                    .map { (parentPath, groupItems) ->
                        MediaFolderGroup(
                            folderPath = parentPath,
                            folderName = File(parentPath).name.ifBlank { app.getString(R.string.label_storage) },
                            items = groupItems,
                            totalBytes = groupItems.sumOf { it.size },
                            latestModified = groupItems.maxOfOrNull { it.lastModified } ?: 0L,
                            previewItem = groupItems.firstOrNull()
                        )
                    }
                    .sortedByDescending { it.latestModified }

                val vis = if (folderPath != null) {
                    allItems.filter { File(it.path).parentFile?.absolutePath == folderPath }
                } else {
                    allItems
                }
                g to vis
            }
            _uiState.update { st ->
                val cur = st.destination as? ScreenDestination.LibraryCategoryView
                if (cur?.category == category && cur.folderPath == folderPath) {
                    st.copy(browserItems = visibleItems, mediaFolderGroups = groups, isBrowserLoading = false, hasLoadedBrowserItems = true)
                } else st
            }
        }
    }

    fun openSafTree(title: String, treeUri: String) {
        navigateTo(ScreenDestination.SafBrowser(title, treeUri))
        loadSafTree(treeUri)
    }

    private fun loadSafTree(treeUri: String) {
        browserLoadJob?.cancel()
        browserLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isBrowserLoading = true, browserError = null) }
            val items = localRepo.listSafTree(treeUri)
            _uiState.update { st ->
                if ((st.destination as? ScreenDestination.SafBrowser)?.treeUri == treeUri) {
                    st.copy(browserItems = items, isBrowserLoading = false, hasLoadedBrowserItems = true)
                } else st
            }
        }
    }

    fun openRemoteLocation(location: NetworkLocation, path: String = location.basePath, pushToStack: Boolean = true) {
        if (location.protocol == NetworkProtocol.SAF_CLOUD && !location.treeUri.isNullOrBlank()) {
            openSafTree(location.name, location.treeUri)
            return
        }
        val current = _uiState.value.destination
        val shouldPush = pushToStack && current !is ScreenDestination.RemoteBrowser
        val remoteDest = ScreenDestination.RemoteBrowser(location, path)
        navigateTo(remoteDest, pushCurrent = shouldPush)
        trackOpenLocation(remoteDest)
        loadRemoteDirectory(location, path)
    }

    private fun loadRemoteDirectory(location: NetworkLocation, path: String) {
        browserLoadJob?.cancel()
        browserLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(isBrowserLoading = true, browserError = null) }
            remoteRepo.listRemoteDirectory(location, path).fold(
                onSuccess = { items ->
                    _uiState.update { st ->
                        val cur = st.destination as? ScreenDestination.RemoteBrowser
                        if (cur?.location?.id == location.id && cur.currentPath == path) {
                            st.copy(browserItems = items, isBrowserLoading = false, hasLoadedBrowserItems = true)
                        } else st
                    }
                },
                onFailure = { err ->
                    _uiState.update { st ->
                        val cur = st.destination as? ScreenDestination.RemoteBrowser
                        if (cur?.location?.id == location.id && cur.currentPath == path) {
                            st.copy(
                                browserItems = emptyList(),
                                isBrowserLoading = false,
                                hasLoadedBrowserItems = true,
                                browserError = err.message ?: app.getString(R.string.msg_connect_error, location.name)
                            )
                        } else st
                    }
                }
            )
        }
    }

    fun openApps() {
        navigateTo(ScreenDestination.Apps)
        loadInstalledApps()
    }

    fun toggleShowSystemApps(show: Boolean) {
        _uiState.update { it.copy(showSystemApps = show) }
        loadInstalledApps()
    }

    fun loadInstalledApps() {
        appsLoadJob?.cancel()
        appsLoadJob = viewModelScope.launch {
            val includeSystem = _uiState.value.showSystemApps
            _uiState.update { it.copy(isAppsLoading = true, hasUsageAccess = appRepo.hasUsageStatsAccess()) }
            val list = appRepo.getInstalledApps(includeSystem)
            val apks = localRepo.queryLibraryCategory(LibraryCategory.APKS)
            _uiState.update { it.copy(apps = list, apkFiles = apks, isAppsLoading = false, hasUsageAccess = appRepo.hasUsageStatsAccess()) }
        }
    }

    fun backupAppApk(appInfo: InstalledAppInfo) {
        viewModelScope.launch {
            appRepo.backupApk(appInfo).fold(
                onSuccess = { file -> emitMessage(app.getString(R.string.msg_apk_saved, file.name)) },
                onFailure = { emitMessage(app.getString(R.string.msg_apk_extract_error, it.message.orEmpty())) }
            )
        }
    }

    fun backupMultipleApks(appsToBackup: List<InstalledAppInfo>) {
        viewModelScope.launch {
            var count = 0
            for (appInfo in appsToBackup) {
                appRepo.backupApk(appInfo).onSuccess { count++ }
            }
            emitMessage(app.getString(R.string.msg_apks_saved, count))
        }
    }

    fun shareAppApks(appsToShare: List<InstalledAppInfo>) {
        if (appsToShare.isEmpty()) return
        viewModelScope.launch {
            val sharedFiles = withContext(Dispatchers.IO) {
                val shareDir = File(app.cacheDir, "shared_apks").apply { mkdirs() }
                appsToShare.mapNotNull { info ->
                    runCatching {
                        val src = File(info.apkPath)
                        if (!src.exists()) return@runCatching null
                        val safe = info.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        val dst = File(shareDir, "${safe}_v${info.versionName}.apk")
                        src.copyTo(dst, overwrite = true)
                        FileUtils.toFileItem(dst, includeChildCount = false)
                    }.getOrNull()
                }
            }
            if (sharedFiles.isEmpty()) {
                emitMessage(app.getString(R.string.msg_apk_share_error))
            } else {
                shareItems(sharedFiles)
            }
        }
    }

    fun openRecycleBin() {
        navigateTo(ScreenDestination.RecycleBin)
        loadTrash()
    }

    fun loadTrash() {
        trashLoadJob?.cancel()
        trashLoadJob = viewModelScope.launch {
            val items = trashRepo.listTrash()
            val sysItems = SystemTrashRepository.listSystemTrash(app)
            _uiState.update {
                it.copy(
                    trashItems = items,
                    trashCount = items.size,
                    trashTotalBytes = items.sumOf { t -> t.sizeBytes },
                    systemTrashItems = sysItems
                )
            }
        }
    }

    fun loadSystemTrash() {
        viewModelScope.launch {
            val sysItems = SystemTrashRepository.listSystemTrash(app)
            _uiState.update { it.copy(systemTrashItems = sysItems) }
        }
    }

    fun restoreTrashItem(entry: TrashEntry) {
        viewModelScope.launch {
            trashRepo.restore(entry).fold(
                onSuccess = { restored ->
                    invalidateDirCache(restored.parent)
                    MediaScannerHelper.scanFile(app, restored)
                    emitMessage(app.getString(R.string.msg_restored, restored.name))
                    loadTrash()
                },
                onFailure = { emitMessage(app.getString(R.string.msg_restore_error, it.message.orEmpty())) }
            )
        }
    }

    fun deleteTrashItemPermanently(entry: TrashEntry) {
        viewModelScope.launch {
            trashRepo.deletePermanently(entry).fold(
                onSuccess = { emitMessage(app.getString(R.string.msg_deleted_permanently)); loadTrash() },
                onFailure = { emitMessage(app.getString(R.string.msg_error_generic, it.message.orEmpty())) }
            )
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            trashRepo.emptyTrash().fold(
                onSuccess = { count -> emitMessage(app.getString(R.string.msg_trash_emptied, count)); loadTrash() },
                onFailure = { emitMessage(app.getString(R.string.msg_trash_empty_error, it.message.orEmpty())) }
            )
        }
    }

    fun openAnalyzer(targetPath: String? = null) {
        navigateTo(ScreenDestination.Analyzer)
        analysisTargetPath = targetPath
        runStorageAnalysis()
    }

    fun runStorageAnalysis() {
        val targetPath = analysisTargetPath
        analyzerJob?.cancel()
        analyzerJob = viewModelScope.launch {
            analyzerMutex.withLock {
                _uiState.update {
                    it.copy(analysis = StorageAnalysisResult(progress = StorageScanProgress.ScanningFiles()))
                }
                try {
                    val trashPath = File(app.getExternalFilesDir(null) ?: app.filesDir, ".librecx_trash").absolutePath
                    val root = targetPath?.let(::File) ?: localRepo.primaryStorageRoot()
                    val result = analyzerRepo.analyze(rootDir = root, skipTrashPath = trashPath) { progress ->
                        _uiState.update { it.copy(analysis = it.analysis.copy(progress = progress)) }
                    }
                    _uiState.update {
                        it.copy(
                            analysis = result,
                            quickBreakdown = if (targetPath == null) result.breakdown else it.quickBreakdown
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _uiState.update { it.copy(analysis = it.analysis.copy(progress = null)) }
                    emitMessage(app.getString(R.string.msg_error_generic, error.localizedMessage.orEmpty()))
                }
            }
        }
    }

    fun cleanFilesFromAnalyzer(items: List<FileItem>, label: String) {
        val targetPath = analysisTargetPath
        viewModelScope.launch {
            val files = items.map { File(it.path) }
            val result = if (settings.value.useRecycleBin) trashRepo.moveToTrash(files) else localRepo.deletePermanently(files)
            result.fold(
                onSuccess = { count ->
                    invalidateDirCache()
                    MediaScannerHelper.scanFiles(app, files)
                    emitMessage(app.getString(R.string.msg_cleaned_items, label, count))
                    if (_uiState.value.destination == ScreenDestination.Analyzer && analysisTargetPath == targetPath) {
                        runStorageAnalysis()
                    }
                    refreshDashboard(force = true)
                },
                onFailure = { emitMessage(app.getString(R.string.msg_clean_error, it.message.orEmpty())) }
            )
        }
    }

    fun openSettings() = navigateTo(ScreenDestination.Settings)

    // ---- Selection & Search ----

    fun toggleSelection(path: String) {
        _uiState.update { state ->
            val updated = state.selectedPaths.toMutableSet()
            if (!updated.add(path)) updated.remove(path)
            state.copy(selectedPaths = updated)
        }
    }

    /**
     * Exact items currently visible in FileBrowserScreen (honoring local search query & SearchFilter).
     * CX Explorer parity: Select All / Select Range NEVER select hidden non-matching files!
     */
    private fun visibleBrowserItems(state: MainUiState): List<FileItem> {
        if (state.searchResultsActive) return state.browserItems
        val tokens = FileUtils.searchTokens(state.searchQuery)
        if (tokens.isEmpty() && !state.searchFilter.isActive) return state.browserItems
        val now = System.currentTimeMillis()
        return state.browserItems.filter { item ->
            FileUtils.nameMatchesTokens(item.name, tokens) &&
                FileUtils.matchesSearchFilter(item, state.searchFilter, now)
        }
    }

    fun selectAll() {
        _uiState.update { state ->
            val visible = visibleBrowserItems(state)
            state.copy(selectedPaths = visible.filter { isSelectableForPick(state, it) }.map { it.path }.toSet())
        }
    }

    /** In picker mode only files the calling app accepts can be selected. */
    private fun isSelectableForPick(state: MainUiState, item: FileItem): Boolean {
        val pick = state.pickRequest ?: return true
        return !item.isDirectory && pick.accepts(item)
    }

    fun onFileLongClick(item: FileItem) {
        val pick = _uiState.value.pickRequest
        when {
            pick == null -> toggleSelection(item.path)
            item.isDirectory -> Unit
            !pick.allowMultiple -> deliverPickedItems(listOf(item))
            else -> toggleSelection(item.path)
        }
    }

    /** Exact CX Explorer `menu_select_range`: selects everything visible between first and last selected item! */
    fun selectRange() {
        var showHint = false
        _uiState.update { state ->
            val list = visibleBrowserItems(state)
            val firstIdx = list.indexOfFirst { it.path in state.selectedPaths }
            val lastIdx = list.indexOfLast { it.path in state.selectedPaths }
            if (firstIdx < 0 || lastIdx <= firstIdx) {
                showHint = true
                return@update state
            }
            val ranged = list.subList(firstIdx, lastIdx + 1).filter { isSelectableForPick(state, it) }.map { it.path }.toSet()
            state.copy(selectedPaths = state.selectedPaths + ranged)
        }
        if (showHint) emitMessage(app.getString(R.string.msg_select_range_hint))
    }

    fun clearSelection() = _uiState.update { it.copy(selectedPaths = emptySet()) }

    fun setSearchActive(active: Boolean) {
        if (!active) closeSearch() else _uiState.update { it.copy(isSearchActive = true) }
    }

    fun closeSearch() {
        val wasRecursiveResults = _uiState.value.searchResultsActive
        val dest = _uiState.value.destination
        _uiState.update {
            it.copy(
                isSearchActive = false,
                searchQuery = "",
                searchFilter = SearchFilter(),
                isRecursiveSearch = false,
                searchResultsActive = false
            )
        }
        if (wasRecursiveResults) {
            reloadDestination(dest)
        }
    }

    fun updateSearch(query: String, recursive: Boolean = _uiState.value.isRecursiveSearch, filter: SearchFilter = _uiState.value.searchFilter) {
        val previous = _uiState.value
        _uiState.update { state ->
            val next = state.copy(searchQuery = query, isRecursiveSearch = recursive, searchFilter = filter)
            if (next.selectedPaths.isEmpty()) next
            else {
                val visiblePaths = visibleBrowserItems(next).mapTo(HashSet()) { it.path }
                next.copy(selectedPaths = next.selectedPaths.intersect(visiblePaths))
            }
        }
        val dest = previous.destination as? ScreenDestination.LocalBrowser ?: return

        val wantsRecursive = recursive && (query.trim().length >= MIN_RECURSIVE_QUERY_LENGTH || filter.isActive)
        if (wantsRecursive) {
            val unchanged = previous.searchResultsActive &&
                previous.isRecursiveSearch &&
                FileUtils.searchTokens(previous.searchQuery) == FileUtils.searchTokens(query) &&
                previous.searchFilter == filter
            if (!unchanged) runRecursiveSearch(dest.path, query, filter, debounce = true)
        } else if (previous.searchResultsActive) {
            // Back to plain folder filtering (recursive switched off, or query too short):
            // drop the stale recursive results and show this folder again, filtered in the UI.
            browserLoadJob?.cancel()
            val cached = directoryCache[dest.path]
            _uiState.update {
                it.copy(
                    searchResultsActive = false,
                    isBrowserLoading = false,
                    hasLoadedBrowserItems = cached != null,
                    browserItems = cached?.items ?: emptyList()
                )
            }
            loadLocalDirectory(dest.path, cached)
        }
    }

    private fun runRecursiveSearch(rootPath: String, query: String, filter: SearchFilter, debounce: Boolean) {
        browserLoadJob?.cancel()
        childCountJob?.cancel()
        browserLoadJob = viewModelScope.launch {
            if (debounce) delay(SEARCH_DEBOUNCE_MS)
            _uiState.update {
                it.copy(
                    browserItems = emptyList(),
                    searchResultsActive = true,
                    isBrowserLoading = true,
                    hasLoadedBrowserItems = false,
                    browserError = null
                )
            }
            val job = coroutineContext[Job]
            val matches = localRepo.searchDirectory(rootPath, query, settings.value.showHiddenFiles, filter) { partial ->
                if (job?.isActive == true) _uiState.update { it.copy(browserItems = partial, hasLoadedBrowserItems = true) }
            }
            _uiState.update { it.copy(browserItems = matches, isBrowserLoading = false, hasLoadedBrowserItems = true) }
        }
    }

    // ---- File Open / Built-in Apps ----

    fun onFileClick(item: FileItem) {
        val pick = _uiState.value.pickRequest
        if (_uiState.value.selectedPaths.isNotEmpty()) {
            if (pick == null || !item.isDirectory) toggleSelection(item.path)
            return
        }
        if (pick != null && !item.isDirectory) {
            deliverPickedItems(listOf(item))
            return
        }
        val dest = _uiState.value.destination
        if (item.isDirectory) {
            when (dest) {
                is ScreenDestination.LocalBrowser -> openLocalDirectory(item.path)
                is ScreenDestination.SafBrowser -> openSafTree(item.name, item.path)
                is ScreenDestination.RemoteBrowser -> openRemoteLocation(dest.location, item.path)
                else -> openLocalDirectory(item.path)
            }
            return
        }

        if (dest is ScreenDestination.RemoteBrowser) {
            val s = settings.value
            val isRemoteVideo = item.category == FileCategory.VIDEO && s.useInternalVideoPlayer
            val isRemoteAudio = item.category == FileCategory.AUDIO && s.useInternalMusicPlayer
            val isRemoteImage = item.category == FileCategory.IMAGE && s.useInternalImageViewer
            when {
                isRemoteVideo || isRemoteAudio -> openRemoteMediaPlayer(dest.location, item, isVideo = isRemoteVideo)
                isRemoteImage -> openRemoteImageViewer(dest.location, item)
                else -> openRemoteFileOnTheFly(dest.location, item)
            }
            return
        }

        val s = settings.value
        val file = File(item.path)
        when {
            SplitApkInstaller.isInstallablePackage(item.name) && item.contentUri == null -> installPackageFile(file)
            FileUtils.isArchiveFile(item.name) && item.contentUri == null -> openArchivePreview(file)
            item.name.endsWith(".pdf", ignoreCase = true) && item.contentUri == null -> openPdfViewer(file, item)
            item.category == FileCategory.IMAGE && s.useInternalImageViewer -> openInternalImageViewer(item)
            item.category == FileCategory.VIDEO && s.useInternalVideoPlayer -> openInternalMediaPlayer(item, isVideo = true)
            item.category == FileCategory.AUDIO && s.useInternalMusicPlayer -> openInternalMediaPlayer(item, isVideo = false)
            FileUtils.isEditableTextFile(item.name) && s.useInternalTextEditor && item.contentUri == null -> {
                openTextEditor(file)
            }
            else -> openWithExternalApp(item)
        }
    }

    fun installOrOpenApk(item: FileItem) {
        if (SplitApkInstaller.isInstallablePackage(item.name) && item.contentUri == null) {
            installPackageFile(File(item.path))
        } else {
            openWithExternalApp(item)
        }
    }

    fun installPackageFile(file: File) {
        viewModelScope.launch {
            emitMessage(app.getString(R.string.msg_preparing_install, file.name))
            SplitApkInstaller.installPackage(app, file).onFailure { err ->
                emitMessage(app.getString(R.string.msg_install_error, err.message.orEmpty()))
            }
        }
    }

    private fun openRemoteMediaPlayer(location: NetworkLocation, item: FileItem, isVideo: Boolean) {
        val targetCat = if (isVideo) FileCategory.VIDEO else FileCategory.AUDIO
        val rawPlaylist = _uiState.value.browserItems
            .filter { !it.isDirectory && it.category == targetCat }
            .ifEmpty { listOf(item) }
        val streamingList = rawPlaylist.map { entry ->
            entry.copy(contentUri = RemoteFileRepository.buildRemoteMediaUriString(location.id, entry.path))
        }
        val idx = rawPlaylist.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        _uiState.update { it.copy(mediaPlayer = MediaPlayerState(items = streamingList, currentIndex = idx, isVideo = isVideo)) }
    }

    fun lookupNetworkLocation(locationId: String): NetworkLocation? {
        val fromSaved = networkLocations.value.firstOrNull { it.id == locationId }
        if (fromSaved != null) return fromSaved
        return (_uiState.value.destination as? ScreenDestination.RemoteBrowser)
            ?.location
            ?.takeIf { it.id == locationId }
    }

    // ---- External sessions: Share → Save to, file picker, Open with, shortcuts ----

    private val sessionMode: ExternalSessionMode get() = _uiState.value.sessionMode

    /** Called by the hosting activity before its launch intent is handled; survives configuration changes. */
    fun startSession(mode: ExternalSessionMode) {
        if (sessionStarted) return
        sessionStarted = true
        _uiState.update { it.copy(sessionMode = mode) }
        if (mode != ExternalSessionMode.NORMAL) {
            viewModelScope.launch(Dispatchers.IO) { IncomingContent.cleanupStaleSessions(app) }
        }
        when (mode) {
            ExternalSessionMode.NORMAL -> publishFolderShareTargets()
            ExternalSessionMode.VIEWER -> watchViewerSession()
            else -> Unit
        }
    }

    /** Handles the intent that created the activity exactly once (not again after rotation). */
    fun handleLaunchIntent(intent: Intent?, callerLabel: String? = null) {
        if (launchIntentHandled) return
        launchIntentHandled = true
        handleIncomingIntent(intent, callerLabel)
    }

    fun cancelExternalSession() = finishExternal()

    private fun finishExternal(
        resultCode: Int = Activity.RESULT_CANCELED,
        data: Intent? = null,
        message: String? = null
    ) {
        _externalEvents.trySend(ExternalEvent.Finish(resultCode, data, message))
    }

    fun handleIncomingIntent(intent: Intent?, callerLabel: String? = null) {
        if (intent == null) return
        when (intent.action) {
            ACTION_OPEN_SECTION -> {
                when (intent.getStringExtra(EXTRA_SECTION)) {
                    "downloads" -> openDownloads()
                    "ftp" -> openAccessFromNetwork()
                    "analyzer" -> openAnalyzer()
                }
            }
            ACTION_OPEN_FOLDER -> {
                val dir = intent.getStringExtra(EXTRA_PATH)?.let(::File) ?: return
                if (isBrowsableExternalFolder(dir)) {
                    openLocalDirectory(dir.absolutePath)
                } else {
                    emitMessage(app.getString(R.string.msg_folder_unavailable))
                }
            }
            DownloadManager.ACTION_VIEW_DOWNLOADS -> openDownloads()
            Intent.ACTION_APPLICATION_PREFERENCES -> openSettings()
            Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> handleShareIntent(intent)
            Intent.ACTION_GET_CONTENT, Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_PICK -> handlePickIntent(intent, callerLabel)
            Intent.ACTION_VIEW -> handleViewIntent(intent)
        }
    }

    private fun isBrowsableExternalFolder(dir: File): Boolean =
        dir.isDirectory && IncomingContent.isUnderExternalStorage(dir) && !IncomingContent.isAppPrivateFile(app, dir)

    // -- Share → "Save to LibreCX" (CX Explorer SaveToActivity) --

    private fun handleShareIntent(intent: Intent) {
        val streams = buildList {
            if (intent.action == Intent.ACTION_SEND) {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(::add)
            } else {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(::addAll)
            }
            if (isEmpty()) {
                intent.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(::add)
                }
            }
        }.distinct()
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        // Direct Share: the user tapped one of their bookmarked folders right in the share sheet.
        val directShareFolder = intent.getStringExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID)
            ?.takeIf { it.startsWith(SHARE_FOLDER_SHORTCUT_PREFIX) }
            ?.removePrefix(SHARE_FOLDER_SHORTCUT_PREFIX)
            ?.let(::File)

        _uiState.update { it.copy(isPreparingExternal = true) }
        viewModelScope.launch {
            val safe = streams.filter { IncomingContent.isSafeIncomingUri(app, it) }
            val items = withContext(Dispatchers.IO) {
                val described = safe.mapNotNull { uri ->
                    runCatching { IncomingContent.describeUri(app, uri, intent.type) }.getOrNull()
                }
                if (described.isEmpty() && streams.isEmpty() && !text.isNullOrBlank()) {
                    listOfNotNull(
                        runCatching {
                            IncomingContent.stageSharedText(app, text, subject, app.getString(R.string.shared_text_name))
                        }.getOrNull()
                    )
                } else {
                    described
                }
            }
            _uiState.update { it.copy(isPreparingExternal = false) }
            if (items.isEmpty()) {
                val msg = app.getString(
                    if (safe.size < streams.size) R.string.msg_blocked_uri else R.string.msg_nothing_to_save
                )
                if (sessionMode == ExternalSessionMode.SAVE_TO) finishExternal(message = msg) else emitMessage(msg)
                return@launch
            }
            _uiState.update {
                it.copy(clipboard = ClipboardState(items = items, operation = ClipboardOperation.IMPORT))
            }
            val target = directShareFolder?.takeIf { withContext(Dispatchers.IO) { isBrowsableExternalFolder(it) } }
            if (target != null) openLocalDirectory(target.absolutePath)
        }
    }

    private fun importClipboardHere(clip: ClipboardState) {
        val dest = _uiState.value.destination
        val destLabel = when (dest) {
            is ScreenDestination.LocalBrowser -> File(dest.path).name.ifBlank { app.getString(R.string.label_storage) }
            is ScreenDestination.RemoteBrowser -> dest.location.name
            is ScreenDestination.SafBrowser -> dest.title
            else -> {
                emitMessage(app.getString(R.string.msg_open_folder_to_paste))
                return
            }
        }
        activeTransferJob = viewModelScope.launch {
            val items = clip.items
            val title = app.getString(R.string.msg_saving_to, destLabel)
            val totalBytes = items.sumOf { it.size.coerceAtLeast(0L) }
            var bytesDone = 0L
            var saved = 0
            var rememberedAction: ConflictAction? = null
            fun progress(index: Int, name: String) = _uiState.update {
                it.copy(operationProgress = FileOperationProgress(title, name, index, items.size, bytesDone, totalBytes))
            }
            val askConflict: suspend (ConflictPrompt) -> Pair<ConflictAction, Boolean> = { prompt ->
                val deferred = CompletableDeferred<Pair<ConflictAction, Boolean>>()
                pendingConflictDeferred = deferred
                _uiState.update { it.copy(conflictPrompt = prompt) }
                deferred.await()
            }
            try {
                for ((index, item) in items.withIndex()) {
                    ensureActive()
                    progress(index, item.name)
                    val onBytes: (Long) -> Unit = { delta ->
                        bytesDone += delta
                        progress(index, item.name)
                    }
                    try {
                        when (dest) {
                            is ScreenDestination.LocalBrowser -> {
                                val dir = File(dest.path)
                                check(!IncomingContent.isAppPrivateFile(app, dir)) { dir.path }
                                var target = File(dir, item.name)
                                if (withContext(Dispatchers.IO) { target.exists() }) {
                                    val action = rememberedAction ?: run {
                                        val (chosen, applyAll) = askConflict(
                                            ConflictPrompt(
                                                sourceFile = item.name,
                                                destinationFile = target.absolutePath,
                                                sourceSize = item.size,
                                                sourceModified = item.lastModified,
                                                destSize = target.length(),
                                                destModified = target.lastModified()
                                            )
                                        )
                                        if (applyAll && chosen != ConflictAction.CANCEL) rememberedAction = chosen
                                        chosen
                                    }
                                    when (action) {
                                        ConflictAction.CANCEL -> break
                                        ConflictAction.SKIP -> continue
                                        ConflictAction.OVERWRITE_IF_NEWER ->
                                            if (item.lastModified <= target.lastModified()) continue
                                        ConflictAction.OVERWRITE -> Unit
                                        ConflictAction.RENAME -> target = FileUtils.uniqueTargetFile(dir, item.name)
                                    }
                                    // Never replace a folder with a file.
                                    if (target.isDirectory) target = FileUtils.uniqueTargetFile(dir, item.name)
                                }
                                withContext(Dispatchers.IO) { IncomingContent.copyToFile(app, item, target, onBytes) }
                                MediaScannerHelper.scanFile(app, target)
                            }
                            is ScreenDestination.RemoteBrowser -> withContext(Dispatchers.IO) {
                                // Remote protocols upload from a file, so stage the stream in cache first.
                                val stagingDir = IncomingContent.sessionDir(app, "upload")
                                try {
                                    val staged = IncomingContent.copyToFile(app, item, File(stagingDir, item.name), onBytes)
                                    remoteRepo.uploadRemoteFile(dest.location, dest.currentPath, staged).getOrThrow()
                                } finally {
                                    stagingDir.deleteRecursively()
                                }
                            }
                            is ScreenDestination.SafBrowser -> withContext(Dispatchers.IO) {
                                importIntoDocumentTree(item, dest.treeUri, onBytes)
                            }
                            else -> Unit
                        }
                        saved++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        emitMessage(app.getString(R.string.msg_item_error, item.name, e.message.orEmpty()))
                    }
                }
                _uiState.update { it.copy(operationProgress = null, conflictPrompt = null) }
                if (saved > 0) {
                    val msg = app.getString(R.string.msg_saved_items_to, saved, destLabel)
                    _uiState.update { it.copy(clipboard = null) }
                    if (sessionMode == ExternalSessionMode.SAVE_TO) {
                        finishExternal(Activity.RESULT_OK, message = msg)
                        return@launch
                    }
                    emitMessage(msg)
                }
                invalidateDirCache()
                reloadDestination(dest)
            } catch (e: CancellationException) {
                _uiState.update { it.copy(operationProgress = null, conflictPrompt = null) }
                invalidateDirCache()
                reloadDestination(dest)
                throw e
            }
        }
    }

    /** Writes an incoming item into a Storage Access Framework folder (Drive, Nextcloud, SD card…). */
    private suspend fun importIntoDocumentTree(item: FileItem, treeUri: String, onBytes: (Long) -> Unit) {
        val parent = DocumentFile.fromTreeUri(app, Uri.parse(treeUri))
            ?: error(app.getString(R.string.msg_saf_write_error))
        val mime = item.mimeType.takeIf { it.isNotBlank() && !it.contains('*') } ?: "application/octet-stream"
        val doc = parent.createFile(mime, item.name) ?: error(app.getString(R.string.msg_saf_write_error))
        try {
            IncomingContent.openInput(app, item).use { input ->
                val output = app.contentResolver.openOutputStream(doc.uri, "w")
                    ?: error(app.getString(R.string.msg_saf_write_error))
                output.use { IncomingContent.copyStream(input, it, onBytes) }
            }
        } catch (t: Throwable) {
            runCatching { doc.delete() }
            throw t
        }
    }

    // -- File picker for other apps (CX Explorer PickerActivity) --

    private fun handlePickIntent(intent: Intent, callerLabel: String?) {
        val extraMimes = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
            ?.mapNotNull { PickRequest.normalizeMime(it) }
            .orEmpty()
        val baseType = PickRequest.normalizeMime(
            intent.type ?: intent.data?.let { runCatching { app.contentResolver.getType(it) }.getOrNull() }
        )
        val request = PickRequest(
            mimeTypes = extraMimes.ifEmpty { listOfNotNull(baseType) },
            allowMultiple = intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false),
            callerLabel = callerLabel
        )
        _uiState.update { it.copy(pickRequest = request) }
    }

    fun confirmPickSelection() = deliverPickedItems(selectedFileItems())

    private fun deliverPickedItems(items: List<FileItem>) {
        val request = _uiState.value.pickRequest ?: return
        val files = items.filter { !it.isDirectory && request.accepts(it) }
            .let { if (request.allowMultiple) it else it.take(1) }
        if (files.isEmpty()) return
        val remote = (_uiState.value.destination as? ScreenDestination.RemoteBrowser)?.location
        activeTransferJob = viewModelScope.launch {
            val title = app.getString(R.string.msg_preparing_files)
            try {
                val uris = ArrayList<Uri>(files.size)
                files.forEachIndexed { index, item ->
                    ensureActive()
                    _uiState.update {
                        it.copy(operationProgress = FileOperationProgress(title, item.name, index, files.size))
                    }
                    uris += resolvePickedUri(item, remote)
                }
                _uiState.update { it.copy(operationProgress = null) }
                val result = Intent().apply {
                    data = uris.first()
                    clipData = ClipData.newRawUri(files.first().name, uris.first()).also { clip ->
                        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                finishExternal(Activity.RESULT_OK, result)
            } catch (e: CancellationException) {
                _uiState.update { it.copy(operationProgress = null) }
                throw e
            } catch (e: Throwable) {
                _uiState.update { it.copy(operationProgress = null) }
                emitMessage(app.getString(R.string.msg_pick_error, e.message.orEmpty()))
            }
        }
    }

    private suspend fun resolvePickedUri(item: FileItem, remote: NetworkLocation?): Uri = withContext(Dispatchers.IO) {
        if (remote != null) {
            val target = File(IncomingContent.sessionDir(app, "picked"), IncomingContent.sanitizeFileName(item.name))
            remoteRepo.downloadRemoteFile(remote, item.path, target).getOrThrow()
            return@withContext fileProviderUri(target)
        }
        val local = File(item.path)
        if (local.isFile && local.canRead()) {
            check(!IncomingContent.isAppPrivateFile(app, local)) { item.name }
            fileProviderUri(local)
        } else {
            // Storage Access Framework documents: hand our grant over to the caller.
            Uri.parse(requireNotNull(item.contentUri) { item.name })
        }
    }

    private fun fileProviderUri(file: File): Uri =
        FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)

    // -- Open with LibreCX: built-in viewers for files from other apps (CX Explorer file launcher) --

    private fun handleViewIntent(intent: Intent) {
        val uri = intent.data ?: run {
            if (sessionMode == ExternalSessionMode.VIEWER) finishExternal()
            return
        }
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val dir = File(uri.path.orEmpty())
            if (dir.isDirectory) {
                if (isBrowsableExternalFolder(dir)) openLocalDirectory(dir.absolutePath)
                return
            }
        }
        if (!IncomingContent.isSafeIncomingUri(app, uri)) {
            val msg = app.getString(R.string.msg_blocked_uri)
            if (sessionMode == ExternalSessionMode.VIEWER) finishExternal(message = msg) else emitMessage(msg)
            return
        }
        val writable = intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0
        _uiState.update { it.copy(isPreparingExternal = true) }
        activeTransferJob = viewModelScope.launch {
            try {
                val item = withContext(Dispatchers.IO) { IncomingContent.describeUri(app, uri, intent.type) }
                val mime = PickRequest.normalizeMime(intent.type)?.takeUnless { it.contains('*') } ?: item.mimeType
                val directFile = if (uri.scheme == ContentResolver.SCHEME_FILE) {
                    File(uri.path.orEmpty()).takeIf { withContext(Dispatchers.IO) { it.isFile && it.canRead() } }
                } else null
                val isVideo = item.category == FileCategory.VIDEO ||
                    (item.category != FileCategory.AUDIO && mime.startsWith("video/"))
                val isAudio = !isVideo && (item.category == FileCategory.AUDIO || mime.startsWith("audio/"))
                if (isVideo || isAudio) {
                    // Media streams straight from the other app's URI: no copy needed.
                    _uiState.update {
                        it.copy(mediaPlayer = MediaPlayerState(items = listOf(item), currentIndex = 0, isVideo = isVideo))
                    }
                    return@launch
                }
                val local = directFile ?: stageForViewer(item)
                when {
                    SplitApkInstaller.isInstallablePackage(local.name) || mime == APK_MIME -> {
                        emitMessage(app.getString(R.string.msg_preparing_install, local.name))
                        SplitApkInstaller.installPackage(app, local).onFailure { err ->
                            emitMessage(app.getString(R.string.msg_install_error, err.message.orEmpty()))
                        }
                    }
                    FileUtils.isArchiveFile(local.name) -> openArchivePreview(local).join()
                    mime == "application/pdf" || local.name.endsWith(".pdf", ignoreCase = true) -> {
                        val localItem = withContext(Dispatchers.IO) { FileUtils.toFileItem(local, includeChildCount = false) }
                        openPdfViewer(local, localItem)
                    }
                    item.category == FileCategory.IMAGE || mime.startsWith("image/") -> {
                        val localItem = withContext(Dispatchers.IO) { FileUtils.toFileItem(local, includeChildCount = false) }
                        _uiState.update {
                            it.copy(
                                imageViewer = ImageViewerState(
                                    items = listOf(localItem),
                                    currentIndex = 0,
                                    resolvedLocalPath = local.absolutePath
                                )
                            )
                        }
                        loadExifForImageViewer(localItem, remoteLocation = null)
                    }
                    mime.startsWith("text/") || FileUtils.isEditableTextFile(local.name) || mime in TEXT_LIKE_MIMES ->
                        openTextEditor(
                            file = local,
                            externalTarget = if (directFile == null) uri.toString() else null,
                            externalTargetWritable = writable
                        ).join()
                    else -> emitMessage(app.getString(R.string.msg_unsupported_file))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                emitMessage(app.getString(R.string.msg_file_open_error, e.message.orEmpty()))
            } finally {
                _uiState.update { it.copy(isPreparingExternal = false) }
            }
        }
    }

    /** Copies a document from another app into cache so archive, image and text tools can use it as a file. */
    private suspend fun stageForViewer(item: FileItem): File {
        val title = app.getString(R.string.msg_preparing_files)
        var done = 0L
        _uiState.update {
            it.copy(operationProgress = FileOperationProgress(title, item.name, 0, 1, 0L, item.size))
        }
        try {
            return withContext(Dispatchers.IO) {
                IncomingContent.copyToFile(app, item, File(IncomingContent.sessionDir(app, "view"), item.name)) { delta ->
                    done += delta
                    _uiState.update {
                        it.copy(operationProgress = FileOperationProgress(title, item.name, 0, 1, done, item.size))
                    }
                }
            }
        } finally {
            _uiState.update { it.copy(operationProgress = null) }
        }
    }

    /** Finishes a VIEWER session as soon as the opened file has been closed (back to the calling app). */
    private fun watchViewerSession() {
        viewModelScope.launch {
            var sawContent = false
            uiState.map { s ->
                s.isPreparingExternal || s.operationProgress != null || s.conflictPrompt != null ||
                    s.textEditor != null || s.imageViewer != null || s.mediaPlayer != null ||
                    s.archivePreview != null || s.pdfViewer != null || s.properties != null ||
                    s.destination != ScreenDestination.Home
            }.distinctUntilChanged().collect { busy ->
                if (busy) sawContent = true else if (sawContent) finishExternal(Activity.RESULT_OK)
            }
        }
    }

    private suspend fun saveTextBackToExternalSource(current: TextEditorState) {
        val target = Uri.parse(current.externalTarget ?: return)
        val written = withContext(Dispatchers.IO) {
            runCatching {
                check(current.externalTargetWritable) { "read-only" }
                val resolver = app.contentResolver
                val output = listOf("wt", "rwt", "w").firstNotNullOfOrNull { mode ->
                    runCatching { resolver.openOutputStream(target, mode) }.getOrNull()
                } ?: error("read-only")
                output.use { out -> current.file.inputStream().use { it.copyTo(out) } }
            }
        }
        if (written.isSuccess) {
            emitMessage(app.getString(R.string.msg_saved_local, current.file.name))
            _uiState.update { it.copy(textEditor = null) }
            return
        }
        // The other app shared it read-only: keep the edit as a copy in Downloads instead of losing it.
        val copy = withContext(Dispatchers.IO) {
            runCatching {
                FileUtils.uniqueTargetFile(localRepo.downloadsDirectory(), current.file.name)
                    .also { current.file.copyTo(it) }
            }.getOrNull()
        }
        if (copy != null) {
            MediaScannerHelper.scanFile(app, copy)
            emitMessage(app.getString(R.string.msg_saved_copy_downloads, copy.name))
            _uiState.update { it.copy(textEditor = null) }
        } else {
            emitMessage(app.getString(R.string.msg_save_error, written.exceptionOrNull()?.message.orEmpty()))
            _uiState.update { it.copy(textEditor = current.copy(isSaving = false)) }
        }
    }

    // -- Home screen and Direct Share shortcuts to folders --

    fun pinFolderShortcut(path: String) {
        val dir = File(path)
        if (!isBrowsableExternalFolder(dir)) {
            emitMessage(app.getString(R.string.msg_folder_unavailable))
            return
        }
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(app)) {
            emitMessage(app.getString(R.string.msg_shortcut_unsupported))
            return
        }
        val label = dir.name.ifBlank { app.getString(R.string.label_storage) }
        runCatching {
            ShortcutManagerCompat.requestPinShortcut(app, folderShortcut("folder:${dir.absolutePath}", dir, label), null)
        }.onFailure { emitMessage(app.getString(R.string.msg_shortcut_unsupported)) }
    }

    private fun folderShortcut(
        id: String,
        dir: File,
        label: String,
        shareCategories: Set<String> = emptySet(),
        rank: Int = 0
    ): ShortcutInfoCompat {
        val intent = Intent(app, MainActivity::class.java).apply {
            action = ACTION_OPEN_FOLDER
            putExtra(EXTRA_PATH, dir.absolutePath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return ShortcutInfoCompat.Builder(app, id)
            .setShortLabel(label)
            .setLongLabel(dir.absolutePath)
            .setIcon(IconCompat.createWithResource(app, R.mipmap.ic_shortcut_folder))
            .setIntent(intent)
            .setRank(rank)
            .apply {
                if (shareCategories.isNotEmpty()) {
                    setCategories(shareCategories)
                    setLongLived(true)
                }
            }
            .build()
    }

    /**
     * Publishes bookmarked folders as Direct Share targets ("Save to → Camera backup" straight from the
     * share sheet) and as launcher long-press shortcuts.
     */
    private fun publishFolderShareTargets() {
        viewModelScope.launch {
            settingsRepo.bookmarksFlow
                .map { list -> list.map { it.name to it.path } }
                .distinctUntilChanged()
                .collect { bookmarked ->
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val shortcuts = bookmarked
                                .map { (name, path) -> name to File(path) }
                                .filter { (_, dir) -> dir.isDirectory }
                                .take(MAX_SHARE_TARGETS)
                                .mapIndexed { rank, (name, dir) ->
                                    folderShortcut(
                                        id = SHARE_FOLDER_SHORTCUT_PREFIX + dir.absolutePath,
                                        dir = dir,
                                        label = name.ifBlank { dir.name },
                                        shareCategories = setOf(SHARE_TARGET_CATEGORY),
                                        rank = rank
                                    )
                                }
                            val keep = shortcuts.map { it.id }.toSet()
                            val stale = ShortcutManagerCompat.getDynamicShortcuts(app)
                                .map { it.id }
                                .filter { it.startsWith(SHARE_FOLDER_SHORTCUT_PREFIX) && it !in keep }
                            if (stale.isNotEmpty()) ShortcutManagerCompat.removeLongLivedShortcuts(app, stale)
                            ShortcutManagerCompat.setDynamicShortcuts(app, shortcuts)
                        }
                    }
                }
        }
    }

    private fun openInternalImageViewer(item: FileItem) {
        val images = _uiState.value.browserItems.filter { !it.isDirectory && it.category == FileCategory.IMAGE }
        val list = images.ifEmpty { listOf(item) }
        val idx = list.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        _uiState.update { it.copy(imageViewer = ImageViewerState(items = list, currentIndex = idx, resolvedLocalPath = item.path)) }
        loadExifForImageViewer(list[idx], remoteLocation = null)
    }

    private fun openRemoteImageViewer(location: NetworkLocation, item: FileItem) {
        val images = _uiState.value.browserItems.filter { !it.isDirectory && it.category == FileCategory.IMAGE }
        val list = images.ifEmpty { listOf(item) }
        val idx = list.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        _uiState.update {
            it.copy(
                imageViewer = ImageViewerState(
                    items = list,
                    currentIndex = idx,
                    remoteLocation = location,
                    isLoadingRemote = true
                )
            )
        }
        loadExifForImageViewer(list[idx], remoteLocation = location)
    }

    private fun loadExifForImageViewer(item: FileItem, remoteLocation: NetworkLocation?) {
        viewModelScope.launch {
            if (remoteLocation != null) {
                val cachedFile = withContext(Dispatchers.IO) {
                    val cacheDir = File(app.cacheDir, "remote_img_cache").apply { mkdirs() }
                    val ext = item.name.substringAfterLast('.', "jpg").take(6)
                    val target = File(cacheDir, "${(remoteLocation.id + item.path).hashCode().toUInt()}.$ext")
                    if (!target.exists() || target.length() == 0L) {
                        remoteRepo.downloadRemoteFile(remoteLocation, item.path, target).getOrNull()
                    } else target
                }
                val exif = if (cachedFile != null) withContext(Dispatchers.IO) { FileUtils.readExifMetadata(cachedFile) } else null
                _uiState.update { st ->
                    val cur = st.imageViewer ?: return@update st
                    if (cur.items.getOrNull(cur.currentIndex)?.path == item.path) {
                        st.copy(
                            imageViewer = cur.copy(
                                exif = exif,
                                resolvedLocalPath = cachedFile?.absolutePath,
                                isLoadingRemote = false
                            )
                        )
                    } else st
                }
            } else {
                val exif = withContext(Dispatchers.IO) { FileUtils.readExifMetadata(File(item.path)) }
                _uiState.update { st ->
                    val cur = st.imageViewer ?: return@update st
                    if (cur.items.getOrNull(cur.currentIndex)?.path == item.path) {
                        st.copy(imageViewer = cur.copy(exif = exif, resolvedLocalPath = item.path, isLoadingRemote = false))
                    } else st
                }
            }
        }
    }

    fun setImageViewerIndex(index: Int) {
        val viewer = _uiState.value.imageViewer ?: return
        val clamped = index.coerceIn(0, viewer.items.lastIndex)
        val nextItem = viewer.items[clamped]
        _uiState.update {
            it.copy(
                imageViewer = viewer.copy(
                    currentIndex = clamped,
                    exif = null,
                    resolvedLocalPath = if (viewer.remoteLocation == null) nextItem.path else null,
                    isLoadingRemote = viewer.remoteLocation != null
                )
            )
        }
        loadExifForImageViewer(nextItem, viewer.remoteLocation)
    }

    fun setImageAsWallpaper(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_ATTACH_DATA).apply {
                setDataAndType(uri, "image/*")
                putExtra("mimeType", "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, app.getString(R.string.msg_set_wallpaper)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            emitMessage(app.getString(R.string.msg_wallpaper_error))
        }
    }

    fun saveVideoPlaybackPosition(mediaKey: String, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            val shouldClear = durationMs > 0L && (positionMs < 5_000L || positionMs > (durationMs * 0.94).toLong())
            settingsRepo.savePlaybackPosition(mediaKey, if (shouldClear) 0L else positionMs)
        }
    }

    fun closeImageViewer() = _uiState.update { it.copy(imageViewer = null) }

    fun openInternalMediaPlayer(item: FileItem, isVideo: Boolean) {
        val targetCat = if (isVideo) FileCategory.VIDEO else FileCategory.AUDIO
        val playlist = _uiState.value.browserItems.filter { !it.isDirectory && it.category == targetCat }
        val list = playlist.ifEmpty { listOf(item) }
        val idx = list.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        _uiState.update { it.copy(mediaPlayer = MediaPlayerState(items = list, currentIndex = idx, isVideo = isVideo)) }
    }

    fun setMediaPlayerIndex(index: Int) {
        _uiState.update { st ->
            val mp = st.mediaPlayer ?: return@update st
            st.copy(mediaPlayer = mp.copy(currentIndex = index.coerceIn(0, mp.items.lastIndex)))
        }
    }

    fun closeMediaPlayer() = _uiState.update { it.copy(mediaPlayer = null) }

    fun openWithExternalApp(item: FileItem, overrideMimeType: String? = null) {
        runCatching {
            val uri = if (!item.contentUri.isNullOrBlank()) {
                Uri.parse(item.contentUri)
            } else {
                FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", File(item.path))
            }
            val mime = overrideMimeType ?: item.mimeType.ifBlank { FileUtils.guessMimeType(item.name, item.isDirectory) }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, app.getString(R.string.action_open_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            emitMessage(app.getString(R.string.msg_no_app_to_open, item.name))
        }
    }

    fun openParentLocation(item: FileItem) {
        val parent = File(item.path).parentFile?.absolutePath ?: return
        clearSelection()
        openLocalDirectory(parent)
    }

    fun shareItems(items: List<FileItem>) {
        val filesOnly = items.filterNot { it.isDirectory }
        if (filesOnly.isEmpty()) {
            emitMessage(app.getString(R.string.msg_select_file_to_share))
            return
        }
        runCatching {
            val uris = ArrayList<Uri>()
            for (item in filesOnly) {
                val uri = if (!item.contentUri.isNullOrBlank()) {
                    Uri.parse(item.contentUri)
                } else {
                    FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", File(item.path))
                }
                uris.add(uri)
            }
            val intent = if (uris.size == 1) {
                val first = filesOnly.first()
                Intent(Intent.ACTION_SEND).apply {
                    type = first.mimeType.ifBlank { FileUtils.guessMimeType(first.name, false) }
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "*/*"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }.apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, app.getString(R.string.action_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            clearSelection()
        }.onFailure {
            emitMessage(app.getString(R.string.msg_share_error, it.message.orEmpty()))
        }
    }

    fun shareSelectedItems() = shareItems(selectedFileItems())

    /** Exact CX Explorer `menu_compress_and_share`: zips selected files into cache & opens Share sheet! */
    fun compressAndShareSelected() {
        val items = selectedFileItems()
        if (items.isEmpty()) return
        viewModelScope.launch {
            val zipTarget = withContext(Dispatchers.IO) {
                val tempDir = File(app.cacheDir, "shared_zips").apply { mkdirs() }
                val name = items.singleOrNull()?.name?.substringBeforeLast('.') ?: "LibreCX_files"
                File(tempDir, "${name}_${System.currentTimeMillis() % 10000}.zip")
            }
            localRepo.compressToZip(items.map { File(it.path) }, zipTarget).fold(
                onSuccess = { zipFile ->
                    val zipItem = withContext(Dispatchers.IO) {
                        FileUtils.toFileItem(zipFile, includeChildCount = false)
                    }
                    shareItems(listOf(zipItem))
                },
                onFailure = { emitMessage(app.getString(R.string.msg_compress_share_error, it.message.orEmpty())) }
            )
        }
    }

    // ---- Clipboard, Conflict Resolution & Progress ----

    fun copySelectedToClipboard(operation: ClipboardOperation) {
        val items = selectedFileItems()
        if (items.isEmpty()) return
        val remoteLoc = (_uiState.value.destination as? ScreenDestination.RemoteBrowser)?.location
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(
                    items = items,
                    operation = operation,
                    remoteSourceLocation = remoteLoc
                ),
                selectedPaths = emptySet()
            )
        }
        val verb = app.getString(
            if (operation == ClipboardOperation.COPY) R.string.msg_clipboard_copied
            else R.string.msg_clipboard_ready_move
        )
        emitMessage(app.getString(R.string.msg_clipboard_queued, items.size, verb))
    }

    fun clearClipboard() {
        val clip = _uiState.value.clipboard
        if (clip?.operation == ClipboardOperation.IMPORT && sessionMode == ExternalSessionMode.SAVE_TO) {
            finishExternal()
            return
        }
        _uiState.update { it.copy(clipboard = null) }
    }

    fun resolveConflict(action: ConflictAction, applyToAll: Boolean) {
        _uiState.update { it.copy(conflictPrompt = null) }
        pendingConflictDeferred?.complete(action to applyToAll)
        pendingConflictDeferred = null
    }

    fun cancelActiveOperation() {
        activeTransferJob?.cancel()
        pendingConflictDeferred?.complete(ConflictAction.CANCEL to false)
        pendingConflictDeferred = null
        _uiState.update { it.copy(operationProgress = null, conflictPrompt = null) }
        emitMessage(app.getString(R.string.msg_operation_cancelled))
    }

    fun pasteClipboardHere() {
        if (activeTransferJob?.isActive == true) return
        val clip = _uiState.value.clipboard ?: return
        if (clip.operation == ClipboardOperation.IMPORT) {
            importClipboardHere(clip)
            return
        }
        val dest = _uiState.value.destination
        val remoteSource = clip.remoteSourceLocation

        // Case 1: Destination is RemoteBrowser (Local -> Remote OR Remote -> Remote)
        if (dest is ScreenDestination.RemoteBrowser) {
            activeTransferJob = viewModelScope.launch {
                var transferred = 0
                val total = clip.items.size
                val isMove = clip.operation == ClipboardOperation.MOVE
                val title = app.getString(
                    if (isMove) R.string.msg_moving_to else R.string.msg_uploading_to,
                    dest.location.name
                )
                try {
                    clip.items.forEachIndexed { idx, item ->
                        ensureActive()
                        _uiState.update {
                            it.copy(operationProgress = FileOperationProgress(title, item.name, idx, total))
                        }
                        if (remoteSource != null) {
                            // Remote -> Remote transfer via temporary cache directory
                            val tmpDir = withContext(Dispatchers.IO) {
                                File(app.cacheDir, "remote_xfer_${UUID.randomUUID()}").apply { mkdirs() }
                            }
                            try {
                                remoteRepo.downloadRemoteItemRecursive(remoteSource, item, tmpDir) { name ->
                                    _uiState.update {
                                        it.copy(operationProgress = FileOperationProgress(title, name, idx, total))
                                    }
                                }.getOrThrow()
                                val localTemp = withContext(Dispatchers.IO) {
                                    tmpDir.listFiles()?.firstOrNull()
                                }
                                if (localTemp != null) {
                                    remoteRepo.uploadLocalItemRecursive(dest.location, dest.currentPath, localTemp) { name ->
                                        _uiState.update {
                                            it.copy(operationProgress = FileOperationProgress(title, name, idx, total))
                                        }
                                    }.onSuccess {
                                        transferred++
                                        if (isMove) {
                                            remoteRepo.deleteRemoteItem(remoteSource, item.path, item.isDirectory).onFailure { err ->
                                                emitMessage(app.getString(R.string.msg_item_error, item.name, err.message.orEmpty()))
                                            }
                                        }
                                    }.onFailure { err ->
                                        emitMessage(app.getString(R.string.msg_item_error, item.name, err.message.orEmpty()))
                                    }
                                }
                            } finally {
                                withContext(Dispatchers.IO) { runCatching { FileUtils.deleteRecursivelyNoFollow(tmpDir) } }
                            }
                        } else {
                            // Local -> Remote (files AND folders recursively!)
                            val localFile = File(item.path)
                            val exists = withContext(Dispatchers.IO) { localFile.exists() }
                            if (exists) {
                                remoteRepo.uploadLocalItemRecursive(dest.location, dest.currentPath, localFile) { name ->
                                    _uiState.update {
                                        it.copy(operationProgress = FileOperationProgress(title, name, idx, total))
                                    }
                                }.onSuccess {
                                    transferred++
                                    if (isMove) {
                                        localRepo.deletePermanently(listOf(localFile)).onFailure { err ->
                                            emitMessage(app.getString(R.string.msg_item_error, item.name, err.message.orEmpty()))
                                        }
                                        invalidateDirCache()
                                    }
                                }.onFailure { err ->
                                    emitMessage(app.getString(R.string.msg_item_error, item.name, err.message.orEmpty()))
                                }
                            }
                        }
                    }
                    _uiState.update { it.copy(operationProgress = null, clipboard = if (transferred > 0) null else it.clipboard) }
                    if (transferred > 0) {
                        emitMessage(
                            app.getString(
                                if (isMove) R.string.msg_moved_to else R.string.msg_uploaded_to,
                                transferred,
                                dest.location.name
                            )
                        )
                    }
                    reloadIfCurrent(dest)
                } catch (e: CancellationException) {
                    _uiState.update { it.copy(operationProgress = null) }
                    reloadIfCurrent(dest)
                    throw e
                } catch (e: Throwable) {
                    _uiState.update { it.copy(operationProgress = null) }
                    emitMessage(app.getString(R.string.msg_transfer_error, e.message.orEmpty()))
                    reloadIfCurrent(dest)
                }
            }
            return
        }

        if (dest !is ScreenDestination.LocalBrowser) {
            emitMessage(app.getString(R.string.msg_open_folder_to_paste))
            return
        }

        // Case 2: Remote -> Local (files AND folders recursively!)
        if (remoteSource != null) {
            activeTransferJob = viewModelScope.launch {
                var downloaded = 0
                val total = clip.items.size
                val isMove = clip.operation == ClipboardOperation.MOVE
                val title = app.getString(
                    if (isMove) R.string.msg_moving_from else R.string.msg_downloading_from,
                    remoteSource.name
                )
                val targetDir = File(dest.path)
                try {
                    clip.items.forEachIndexed { idx, item ->
                        ensureActive()
                        _uiState.update {
                            it.copy(operationProgress = FileOperationProgress(title, item.name, idx, total))
                        }
                        remoteRepo.downloadRemoteItemRecursive(remoteSource, item, targetDir) { name ->
                            _uiState.update {
                                it.copy(operationProgress = FileOperationProgress(title, name, idx, total))
                            }
                        }.onSuccess {
                            downloaded++
                            if (isMove) {
                                remoteRepo.deleteRemoteItem(remoteSource, item.path, item.isDirectory).onFailure { err ->
                                    emitMessage(app.getString(R.string.msg_item_error, item.name, err.message.orEmpty()))
                                }
                            }
                        }.onFailure { err ->
                            emitMessage(app.getString(R.string.msg_item_error, item.name, err.message.orEmpty()))
                        }
                    }
                    MediaScannerHelper.scanFile(app, targetDir)
                    _uiState.update { it.copy(operationProgress = null, clipboard = if (downloaded > 0) null else it.clipboard) }
                    if (downloaded > 0) {
                        emitMessage(
                            app.getString(
                                if (isMove) R.string.msg_moved_to else R.string.msg_downloaded_to,
                                downloaded,
                                targetDir.name
                            )
                        )
                    }
                    invalidateDirCache()
                    reloadIfCurrent(dest)
                } catch (e: CancellationException) {
                    _uiState.update { it.copy(operationProgress = null) }
                    invalidateDirCache()
                    reloadIfCurrent(dest)
                    throw e
                }
            }
            return
        }

        // Case 3: Local -> Local
        activeTransferJob = viewModelScope.launch {
            val sources = clip.items.map { File(it.path) }
            val targetDir = File(dest.path)
            val conflictHandler: suspend (ConflictPrompt) -> Pair<ConflictAction, Boolean> = { prompt ->
                val deferred = CompletableDeferred<Pair<ConflictAction, Boolean>>()
                pendingConflictDeferred = deferred
                _uiState.update { it.copy(conflictPrompt = prompt) }
                deferred.await()
            }
            val progressHandler: (FileOperationProgress) -> Unit = { p ->
                _uiState.update { it.copy(operationProgress = p) }
            }
            try {
                val result = when (clip.operation) {
                    ClipboardOperation.COPY, ClipboardOperation.IMPORT ->
                        localRepo.copyItems(sources, targetDir, conflictHandler, progressHandler)
                    ClipboardOperation.MOVE -> localRepo.moveItems(sources, targetDir, conflictHandler, progressHandler)
                }
                _uiState.update { it.copy(operationProgress = null, conflictPrompt = null) }
                result.fold(
                    onSuccess = { count ->
                        if (count > 0) {
                            emitMessage(
                                app.getString(
                                    if (clip.operation == ClipboardOperation.COPY) R.string.msg_items_copied else R.string.msg_items_moved,
                                    count
                                )
                            )
                            _uiState.update { it.copy(clipboard = null) }
                        }
                        invalidateDirCache()
                        reloadIfCurrent(dest)
                    },
                    onFailure = { emitMessage(app.getString(R.string.msg_paste_error, it.message.orEmpty())) }
                )
            } catch (e: CancellationException) {
                _uiState.update { it.copy(operationProgress = null, conflictPrompt = null) }
                invalidateDirCache()
                reloadIfCurrent(dest)
                throw e
            }
        }
    }

    fun createNewFolder(name: String) {
        val dest = _uiState.value.destination
        viewModelScope.launch {
            when (dest) {
                is ScreenDestination.LocalBrowser -> localRepo.createFolder(dest.path, name).fold(
                    onSuccess = {
                        emitMessage(app.getString(R.string.msg_folder_created, it.name))
                        invalidateDirCache(dest.path)
                        loadLocalDirectory(dest.path)
                    },
                    onFailure = { emitMessage(it.message ?: app.getString(R.string.msg_folder_create_error)) }
                )
                is ScreenDestination.RemoteBrowser -> remoteRepo.createRemoteFolder(dest.location, dest.currentPath, name).fold(
                    onSuccess = { emitMessage(app.getString(R.string.msg_remote_folder_created, name)); loadRemoteDirectory(dest.location, dest.currentPath) },
                    onFailure = { emitMessage(it.message ?: app.getString(R.string.msg_remote_error)) }
                )
                else -> Unit
            }
        }
    }

    fun createNewFile(name: String) {
        val dest = _uiState.value.destination as? ScreenDestination.LocalBrowser ?: return
        viewModelScope.launch {
            localRepo.createFile(dest.path, name).fold(
                onSuccess = {
                    emitMessage(app.getString(R.string.msg_file_created, it.name))
                    invalidateDirCache(dest.path)
                    loadLocalDirectory(dest.path)
                },
                onFailure = { emitMessage(it.message ?: app.getString(R.string.msg_file_create_error)) }
            )
        }
    }

    fun renameSingleSelected(newName: String) {
        val target = selectedFileItems().firstOrNull() ?: return
        val dest = _uiState.value.destination
        viewModelScope.launch {
            if (dest is ScreenDestination.RemoteBrowser) {
                remoteRepo.renameRemoteItem(dest.location, target.path, newName).fold(
                    onSuccess = {
                        emitMessage(app.getString(R.string.msg_renamed_to, newName.trim()))
                        clearSelection()
                        loadRemoteDirectory(dest.location, dest.currentPath)
                    },
                    onFailure = { emitMessage(it.message ?: app.getString(R.string.msg_remote_rename_error)) }
                )
            } else {
                localRepo.rename(target.path, newName).fold(
                    onSuccess = {
                        emitMessage(app.getString(R.string.msg_renamed_to, it.name))
                        invalidateDirCache()
                        clearSelection()
                        reloadDestination(dest)
                    },
                    onFailure = { emitMessage(it.message ?: app.getString(R.string.msg_rename_error)) }
                )
            }
        }
    }

    fun batchRenameSelected(spec: BatchRenameSpec) {
        val items = selectedFileItems()
        if (items.isEmpty()) return
        val dest = _uiState.value.destination
        viewModelScope.launch {
            localRepo.batchRename(items, spec).fold(
                onSuccess = { count ->
                    emitMessage(app.getString(R.string.msg_batch_renamed, count))
                    invalidateDirCache()
                    clearSelection()
                    reloadDestination(dest)
                },
                onFailure = { emitMessage(app.getString(R.string.msg_batch_rename_error, it.message.orEmpty())) }
            )
        }
    }

    fun toggleHideSelected() {
        val items = selectedFileItems()
        if (items.isEmpty()) return
        val dest = _uiState.value.destination
        viewModelScope.launch {
            localRepo.toggleHideFiles(items.map { File(it.path) }).fold(
                onSuccess = { count ->
                    emitMessage(app.getString(R.string.msg_items_updated, count))
                    invalidateDirCache()
                    clearSelection()
                    reloadDestination(dest)
                },
                onFailure = { emitMessage(app.getString(R.string.msg_hide_error, it.message.orEmpty())) }
            )
        }
    }

    fun deleteSelected(permanent: Boolean = !settings.value.useRecycleBin) {
        val items = selectedFileItems()
        if (items.isEmpty()) return
        val dest = _uiState.value.destination

        if (dest is ScreenDestination.RemoteBrowser) {
            viewModelScope.launch {
                var deleted = 0
                for (item in items) {
                    remoteRepo.deleteRemoteItem(dest.location, item.path, item.isDirectory).onSuccess { deleted++ }
                }
                emitMessage(app.getString(R.string.msg_remote_deleted, deleted))
                clearSelection()
                loadRemoteDirectory(dest.location, dest.currentPath)
            }
            return
        }

        viewModelScope.launch {
            val files = items.map { File(it.path) }
            val result = if (permanent) localRepo.deletePermanently(files) else trashRepo.moveToTrash(files)
            result.fold(
                onSuccess = { count ->
                    if (!permanent) MediaScannerHelper.scanFiles(app, files)
                    emitMessage(
                        app.getString(
                            if (permanent) R.string.msg_deleted_count else R.string.msg_moved_to_trash_count,
                            count
                        )
                    )
                    invalidateDirCache()
                    clearSelection()
                    reloadDestination(dest)
                    refreshDashboard()
                },
                onFailure = { emitMessage(app.getString(R.string.msg_delete_error, it.message.orEmpty())) }
            )
        }
    }

    fun compressSelected(archiveName: String, password: String? = null) {
        val items = selectedFileItems()
        if (items.isEmpty()) return
        val dest = _uiState.value.destination
        val parentDir = when (dest) {
            is ScreenDestination.LocalBrowser -> File(dest.path)
            else -> File(items.first().path).parentFile ?: localRepo.downloadsDirectory()
        }
        val cleanName = archiveName.trim().ifBlank { "archive" }.let {
            if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
        }
        viewModelScope.launch {
            localRepo.compressToZip(items.map { File(it.path) }, File(parentDir, cleanName), password?.ifBlank { null }).fold(
                onSuccess = { zip ->
                    emitMessage(app.getString(R.string.msg_compressed, zip.name))
                    invalidateDirCache()
                    clearSelection()
                    reloadDestination(dest)
                },
                onFailure = { emitMessage(app.getString(R.string.msg_compress_error, it.message.orEmpty())) }
            )
        }
    }

    fun extractArchiveFile(archiveFile: File, createSubfolder: Boolean = true, password: String? = null) {
        val currentDest = _uiState.value.destination
        viewModelScope.launch {
            val destDir = withContext(Dispatchers.IO) {
                // Archives opened from another app are staged in cache: extract them to Downloads instead.
                val parent = archiveFile.parentFile
                    ?.takeUnless { IncomingContent.isInsideSessionCache(app, archiveFile) }
                    ?: localRepo.downloadsDirectory()
                val baseName = archiveFile.name
                    .removeSuffix(".tar.gz").removeSuffix(".tar.bz2").removeSuffix(".tar.xz")
                    .substringBeforeLast('.')
                if (createSubfolder) FileUtils.uniqueTargetFile(parent, baseName) else parent
            }
            localRepo.extractArchive(archiveFile, destDir, password?.ifBlank { null }).fold(
                onSuccess = { out ->
                    emitMessage(app.getString(R.string.msg_extracted_to, out.name))
                    invalidateDirCache()
                    closeArchivePreview()
                    clearSelection()
                    reloadDestination(currentDest)
                },
                onFailure = { emitMessage(app.getString(R.string.msg_extract_error, it.message.orEmpty())) }
            )
        }
    }

    fun openArchivePreview(archiveFile: File): Job =
        viewModelScope.launch {
            val sizeBytes = withContext(Dispatchers.IO) { runCatching { archiveFile.length() }.getOrDefault(0L) }
            localRepo.listArchiveEntries(archiveFile).fold(
                onSuccess = { entries ->
                    _uiState.update { it.copy(archivePreview = ArchivePreviewState(archiveFile, entries, sizeBytes)) }
                },
                onFailure = { emitMessage(app.getString(R.string.msg_archive_open_error, it.message.orEmpty())) }
            )
        }

    fun closeArchivePreview() = _uiState.update { it.copy(archivePreview = null) }

    fun openTextEditor(
        file: File,
        charsetName: String = "UTF-8",
        remoteTarget: Pair<NetworkLocation, String>? = null,
        externalTarget: String? = null,
        externalTargetWritable: Boolean = false
    ): Job =
        viewModelScope.launch {
            val cs = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
            localRepo.readTextFileBounded(file, cs, maxChars = TEXT_VIEW_MAX_CHARS).fold(
                onSuccess = { result ->
                    val lineBreaks = result.content.count { it == '\n' }
                    val readOnlyLarge = result.isTruncated ||
                        result.totalFileBytes > TEXT_EDIT_SAFE_BYTES ||
                        result.content.length > TEXT_EDIT_SAFE_CHARS ||
                        lineBreaks >= TEXT_EDIT_SAFE_LINES
                    _uiState.update {
                        it.copy(
                            textEditor = TextEditorState(
                                file = file,
                                content = result.content,
                                charsetName = charsetName,
                                remoteTarget = remoteTarget,
                                totalFileBytes = result.totalFileBytes,
                                isTruncated = result.isTruncated,
                                isReadOnlyLargeFile = readOnlyLarge,
                                externalTarget = externalTarget,
                                externalTargetWritable = externalTargetWritable
                            )
                        )
                    }
                },
                onFailure = { emitMessage(app.getString(R.string.msg_file_open_error, it.message.orEmpty())) }
            )
        }

    fun openTextEditorFileExternally() {
        val current = _uiState.value.textEditor ?: return
        val item = FileUtils.toFileItem(current.file, includeChildCount = false)
        openWithExternalApp(item, "text/plain")
    }

    fun reloadTextEditorCharset(charsetName: String) {
        val current = _uiState.value.textEditor ?: return
        openTextEditor(
            current.file,
            charsetName,
            current.remoteTarget,
            current.externalTarget,
            current.externalTargetWritable
        )
    }

    fun saveTextEditorContent(newContent: String) {
        val current = _uiState.value.textEditor ?: return
        if (current.isSaving) return
        if (current.isTruncated || current.isReadOnlyLargeFile) {
            emitMessage(app.getString(R.string.msg_readonly_save_blocked))
            return
        }
        val updated = current.copy(content = newContent, isSaving = true)
        viewModelScope.launch {
            _uiState.update { it.copy(textEditor = updated) }
            val cs = runCatching { Charset.forName(current.charsetName) }.getOrDefault(Charsets.UTF_8)
            localRepo.writeTextFile(current.file, newContent, cs).fold(
                onSuccess = {
                    if (current.externalTarget != null) {
                        saveTextBackToExternalSource(updated)
                        return@fold
                    }
                    val remote = current.remoteTarget
                    if (remote != null) {
                        val (location, remoteParentDir) = remote
                        remoteRepo.uploadRemoteFile(location, remoteParentDir, current.file).fold(
                            onSuccess = {
                                emitMessage(app.getString(R.string.msg_saved_remote, location.name, current.file.name))
                                _uiState.update { it.copy(textEditor = null) }
                                reloadDestination(_uiState.value.destination)
                            },
                            onFailure = { err ->
                                emitMessage(app.getString(R.string.msg_upload_changes_error, err.message.orEmpty()))
                                _uiState.update { st ->
                                    if (st.textEditor != null) st.copy(textEditor = updated.copy(isSaving = false)) else st
                                }
                            }
                        )
                    } else {
                        invalidateDirCache(current.file.parent)
                        emitMessage(app.getString(R.string.msg_saved_local, current.file.name))
                        _uiState.update { it.copy(textEditor = null) }
                        reloadDestination(_uiState.value.destination)
                    }
                },
                onFailure = {
                    emitMessage(app.getString(R.string.msg_save_error, it.message.orEmpty()))
                    _uiState.update { st ->
                        if (st.textEditor != null) st.copy(textEditor = updated.copy(isSaving = false)) else st
                    }
                }
            )
        }
    }

    fun closeTextEditor() = _uiState.update { it.copy(textEditor = null) }

    fun showProperties(item: FileItem) {
        propertiesJob?.cancel()
        val initialMime = item.mimeType.ifBlank { FileUtils.guessMimeType(item.name, item.isDirectory) }
        val initialItem = if (item.mimeType.isBlank()) item.copy(mimeType = initialMime) else item
        _uiState.update {
            it.copy(
                properties = PropertiesState(
                    item = initialItem,
                    computedSize = initialItem.size,
                    childFileCount = initialItem.childCount,
                    md5 = null,
                    sha1 = null,
                    sha256 = null,
                    exif = null,
                    isComputingHash = !initialItem.isDirectory && !initialItem.isRemote,
                    isCalculatingSize = initialItem.isDirectory && !initialItem.isRemote
                )
            )
        }
        if (item.isRemote) return

        propertiesJob = viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val file = File(item.path)
                if (!file.exists()) {
                    _uiState.update { st ->
                        st.copy(properties = st.properties?.copy(isCalculatingSize = false, isComputingHash = false))
                    }
                    return@withContext
                }
                val enrichedItem = initialItem.copy(
                    isDirectory = file.isDirectory,
                    size = if (file.isDirectory) 0L else file.length(),
                    lastModified = if (initialItem.lastModified > 0L) initialItem.lastModified else file.lastModified(),
                    canRead = file.canRead(),
                    canWrite = file.canWrite()
                )
                _uiState.update { st ->
                    val cur = st.properties ?: return@update st
                    if (cur.item.path == item.path) st.copy(properties = cur.copy(item = enrichedItem)) else st
                }

                if (file.isDirectory) {
                    val (size, count) = FileUtils.calculateDirectorySizeCancellable(file) { liveBytes, liveCount ->
                        _uiState.update { st ->
                            val cur = st.properties ?: return@update st
                            if (cur.item.path == item.path) {
                                st.copy(properties = cur.copy(computedSize = liveBytes, childFileCount = liveCount))
                            } else st
                        }
                    }
                    _uiState.update { st ->
                        val cur = st.properties ?: return@update st
                        if (cur.item.path == item.path) {
                            st.copy(
                                properties = cur.copy(
                                    computedSize = size,
                                    childFileCount = count,
                                    isCalculatingSize = false
                                )
                            )
                        } else st
                    }
                } else {
                    val exif = if (enrichedItem.category == FileCategory.IMAGE) {
                        FileUtils.readExifMetadata(file)
                    } else null
                    val computeHashes = file.length() <= 150L * 1024L * 1024L
                    // Compute MD5, SHA-1 and SHA-256 in a SINGLE streaming pass instead of reading the file 3 times!
                    val (md5, sha1, sha256) = if (computeHashes) {
                        runCatching {
                            val dMd5 = java.security.MessageDigest.getInstance("MD5")
                            val dSha1 = java.security.MessageDigest.getInstance("SHA-1")
                            val dSha256 = java.security.MessageDigest.getInstance("SHA-256")
                            val buf = ByteArray(65_536)
                            file.inputStream().use { ins ->
                                while (true) {
                                    ensureActive()
                                    val r = ins.read(buf)
                                    if (r <= 0) break
                                    dMd5.update(buf, 0, r)
                                    dSha1.update(buf, 0, r)
                                    dSha256.update(buf, 0, r)
                                }
                            }
                            Triple(dMd5.digest().toHexString(), dSha1.digest().toHexString(), dSha256.digest().toHexString())
                        }.getOrDefault(Triple(null, null, null))
                    } else Triple(null, null, null)
                    _uiState.update { st ->
                        val cur = st.properties ?: return@update st
                        if (cur.item.path == item.path) {
                            st.copy(
                                properties = cur.copy(
                                    computedSize = enrichedItem.size,
                                    md5 = md5,
                                    sha1 = sha1,
                                    sha256 = sha256,
                                    exif = exif,
                                    isComputingHash = false
                                )
                            )
                        } else st
                    }
                }
            }
        }
    }

    fun showCurrentFolderProperties() {
        val dest = _uiState.value.destination as? ScreenDestination.LocalBrowser ?: return
        val name = File(dest.path).name.ifBlank { app.getString(R.string.label_storage) }
        showProperties(
            FileItem(
                path = dest.path,
                name = name,
                isDirectory = true,
                size = 0L,
                lastModified = 0L,
                mimeType = "inode/directory",
                category = FileCategory.FOLDER
            )
        )
    }

    fun closeProperties() {
        propertiesJob?.cancel()
        propertiesJob = null
        _uiState.update { it.copy(properties = null) }
    }

    fun toggleBookmarkFolder(path: String) {
        val file = File(path)
        viewModelScope.launch {
            settingsRepo.toggleBookmark(BookmarkItem(name = file.name.ifBlank { path }, path = path))
            emitMessage(app.getString(R.string.msg_bookmarks_updated))
        }
    }

    fun toggleBookmarkCurrentFolder() {
        val dest = _uiState.value.destination as? ScreenDestination.LocalBrowser ?: return
        toggleBookmarkFolder(dest.path)
    }

    // ---- Network & FTP Server ----

    fun startOrStopFtpServer(
        mode: NetworkServerMode = NetworkServerMode.FTP,
        port: Int = settings.value.ftpPort,
        anonymous: Boolean = settings.value.ftpAnonymous,
        username: String = settings.value.ftpUsername,
        password: String = settings.value.ftpPassword,
        readOnly: Boolean = settings.value.ftpReadOnly
    ) {
        if (ftpServerState.value.isRunning) {
            FtpServerService.stop(app)
            emitMessage(app.getString(R.string.msg_server_stopped))
        } else {
            val safePort = port.coerceIn(1025, 65535)
            val safeUser = username.ifBlank { "librecx" }
            if (mode == NetworkServerMode.FTP) {
                viewModelScope.launch {
                    settingsRepo.updateFtpConfig(safePort, anonymous, safeUser, password, readOnly)
                }
            }
            FtpServerService.start(
                context = app,
                port = safePort,
                anonymous = anonymous,
                username = safeUser,
                password = password,
                readOnly = readOnly,
                rootPath = localRepo.primaryStorageRoot().absolutePath,
                mode = mode
            )
            emitMessage(app.getString(R.string.msg_starting_server, app.getString(mode.labelRes), safePort))
        }
    }

    fun updateFtpSettings(port: Int, anonymous: Boolean, username: String, password: String, readOnly: Boolean) {
        viewModelScope.launch {
            settingsRepo.updateFtpConfig(port.coerceIn(1025, 65535), anonymous, username.ifBlank { "librecx" }, password, readOnly)
            emitMessage(app.getString(R.string.msg_ftp_config_saved))
        }
    }

    fun saveNetworkLocation(location: NetworkLocation) {
        viewModelScope.launch {
            val finalLoc = location.copy(
                id = location.id.ifBlank { UUID.randomUUID().toString() },
                name = location.name.ifBlank { location.host.ifBlank { app.getString(location.protocol.labelRes) } }
            )
            remoteRepo.invalidateSmbPool(finalLoc.id)
            settingsRepo.saveNetworkLocation(finalLoc)
            emitMessage(app.getString(R.string.msg_location_saved, finalLoc.name))
        }
    }

    fun deleteNetworkLocation(id: String) {
        viewModelScope.launch {
            val existing = networkLocations.value.firstOrNull { it.id == id }
            remoteRepo.invalidateSmbPool(id)
            settingsRepo.deleteNetworkLocation(id)
            if (existing != null && existing.privateKeyPath.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    val keysDir = File(app.filesDir, "sftp_keys").canonicalFile
                    val keyFile = File(existing.privateKeyPath).canonicalFile
                    if (keyFile.path.startsWith(keysDir.path + File.separator)) {
                        runCatching { keyFile.delete() }
                    }
                }
            }
            emitMessage(app.getString(R.string.msg_location_deleted))
        }
    }

    fun scanLan() {
        lanScanJob?.cancel()
        lanScanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningLan = true, discoveredHosts = emptyList()) }
            val hosts = remoteRepo.scanLocalNetwork()
            _uiState.update { it.copy(isScanningLan = false, discoveredHosts = hosts) }
            if (hosts.isEmpty()) emitMessage(app.getString(R.string.msg_no_lan_devices))
        }
    }

    private fun openRemoteFileOnTheFly(
        location: NetworkLocation,
        item: FileItem,
        forceTextEditor: Boolean = false,
        overrideExternalMime: String? = null
    ) {
        if (activeTransferJob?.isActive == true) return
        activeTransferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(operationProgress = FileOperationProgress(app.getString(R.string.msg_opening_remote), item.name, 0, 1))
            }
            val cacheFile = withContext(Dispatchers.IO) {
                val dir = File(app.cacheDir, "remote_open").apply { mkdirs() }
                // Clean old cached entries if folder grows > 15 files
                val existing = dir.listFiles().orEmpty()
                if (existing.size > 15) {
                    existing.sortedBy { it.lastModified() }.take(existing.size - 10).forEach { runCatching { it.delete() } }
                }
                val safeName = IncomingContent.sanitizeFileName(item.name, fallback = "remote_file")
                val target = File(dir, safeName)
                check(target.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
                    "Unsafe remote filename"
                }
                target
            }
            val res = remoteRepo.downloadRemoteFile(location, item.path, cacheFile)
            _uiState.update { it.copy(operationProgress = null) }
            res.fold(
                onSuccess = { localFile ->
                    val s = settings.value
                    val remoteParent = item.path.trimEnd('/').substringBeforeLast('/', "").ifEmpty { "/" }
                    val localItem = withContext(Dispatchers.IO) {
                        FileUtils.toFileItem(localFile, includeChildCount = false)
                    }
                    when {
                        forceTextEditor -> openTextEditor(localFile, remoteTarget = location to remoteParent)
                        overrideExternalMime != null -> openWithExternalApp(localItem, overrideExternalMime)
                        SplitApkInstaller.isInstallablePackage(localFile.name) -> installPackageFile(localFile)
                        FileUtils.isArchiveFile(localFile.name) -> openArchivePreview(localFile)
                        localFile.name.endsWith(".pdf", ignoreCase = true) -> openPdfViewer(localFile, localItem)
                        FileUtils.isEditableTextFile(localFile.name) && s.useInternalTextEditor -> {
                            openTextEditor(localFile, remoteTarget = location to remoteParent)
                        }
                        else -> openWithExternalApp(localItem)
                    }
                },
                onFailure = { emitMessage(app.getString(R.string.msg_open_item_error, item.name, it.message.orEmpty())) }
            )
        }
    }

    fun openItemWithExternalApp(item: FileItem, overrideMimeType: String? = null) {
        val remoteDest = _uiState.value.destination as? ScreenDestination.RemoteBrowser
        if (item.isRemote && remoteDest != null) {
            openRemoteFileOnTheFly(remoteDest.location, item, overrideExternalMime = overrideMimeType ?: item.mimeType.ifBlank { "*/*" })
        } else {
            openWithExternalApp(item, overrideMimeType)
        }
    }

    fun editItemAsText(item: FileItem) {
        val remoteDest = _uiState.value.destination as? ScreenDestination.RemoteBrowser
        if (item.isRemote && remoteDest != null) {
            openRemoteFileOnTheFly(remoteDest.location, item, forceTextEditor = true)
        } else {
            openTextEditor(File(item.path))
        }
    }

    fun downloadSelectedRemoteToDownloads() {
        val remoteDest = _uiState.value.destination as? ScreenDestination.RemoteBrowser ?: return
        val items = selectedFileItems()
        if (items.isEmpty()) return
        clearSelection()
        activeTransferJob = viewModelScope.launch {
            val downloadsDir = withContext(Dispatchers.IO) { localRepo.downloadsDirectory().apply { mkdirs() } }
            var okCount = 0
            val total = items.size
            val progressTitle = app.getString(R.string.msg_downloading_to_downloads)
            try {
                items.forEachIndexed { idx, item ->
                    ensureActive()
                    _uiState.update {
                        it.copy(operationProgress = FileOperationProgress(progressTitle, item.name, idx, total))
                    }
                    remoteRepo.downloadRemoteItemRecursive(remoteDest.location, item, downloadsDir) { name ->
                        _uiState.update {
                            it.copy(operationProgress = FileOperationProgress(progressTitle, name, idx, total))
                        }
                    }.onSuccess { okCount++ }
                        .onFailure { err -> emitMessage(app.getString(R.string.msg_download_item_error, item.name, err.message.orEmpty())) }
                }
                MediaScannerHelper.scanFile(app, downloadsDir)
                _uiState.update { it.copy(operationProgress = null) }
                emitMessage(app.getString(R.string.msg_saved_to_downloads, okCount))
            } catch (e: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(operationProgress = null) }
                throw e
            }
        }
    }

    // ---- Settings ----

    fun updateThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepo.updateThemeMode(mode) }
    fun updateDynamicColor(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateDynamicColor(enabled) }
    fun updateViewMode(mode: ViewMode, applyToFolderOnly: Boolean = false) = viewModelScope.launch {
        val localDest = _uiState.value.destination as? ScreenDestination.LocalBrowser
        if (applyToFolderOnly && localDest != null) {
            val cur = effectiveSettingsForPath(localDest.path)
            settingsRepo.saveFolderViewPref(localDest.path, FolderViewPref(mode, cur.sortField, cur.sortOrder))
        } else {
            settingsRepo.updateViewMode(mode)
        }
    }
    fun updateGridColumns(columns: Int) = viewModelScope.launch { settingsRepo.updateGridColumns(columns) }
    fun updateHideGridFilename(hide: Boolean) = viewModelScope.launch { settingsRepo.updateHideGridFilename(hide) }
    fun updateShowThumbnails(show: Boolean) = viewModelScope.launch { settingsRepo.updateShowThumbnails(show) }
    fun updateUseRecycleBin(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateUseRecycleBin(enabled) }
    fun updateShowRecycleConfirm(show: Boolean) = viewModelScope.launch { settingsRepo.updateShowRecycleConfirm(show) }
    fun updateInternalImageViewer(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateInternalImageViewer(enabled) }
    fun updateInternalVideoPlayer(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateInternalVideoPlayer(enabled) }
    fun updateInternalMusicPlayer(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateInternalMusicPlayer(enabled) }
    fun updateInternalTextEditor(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateInternalTextEditor(enabled) }
    fun updateTextEditorPrefs(wordWrap: Boolean, lineNumbers: Boolean, fontSize: Int) =
        viewModelScope.launch { settingsRepo.updateTextEditorPrefs(wordWrap, lineNumbers, fontSize) }
    fun updateFoldersFirst(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.updateFoldersFirst(enabled)
        invalidateDirCache()
        reloadDestination(_uiState.value.destination)
    }
    fun updateShowHidden(show: Boolean) = viewModelScope.launch {
        settingsRepo.updateShowHidden(show)
        invalidateDirCache()
        reloadDestination(_uiState.value.destination)
    }
    fun updateSort(field: SortField, order: SortOrder, applyToFolderOnly: Boolean = false) = viewModelScope.launch {
        val localDest = _uiState.value.destination as? ScreenDestination.LocalBrowser
        if (applyToFolderOnly && localDest != null) {
            val cur = effectiveSettingsForPath(localDest.path)
            settingsRepo.saveFolderViewPref(localDest.path, FolderViewPref(cur.viewMode, field, order))
            invalidateDirCache(localDest.path)
        } else {
            settingsRepo.updateSort(field, order)
            invalidateDirCache()
        }
        reloadDestination(_uiState.value.destination)
    }
    fun resetCurrentFolderViewOverride() = viewModelScope.launch {
        val localDest = _uiState.value.destination as? ScreenDestination.LocalBrowser ?: return@launch
        settingsRepo.clearFolderViewPref(localDest.path)
        invalidateDirCache(localDest.path)
        reloadDestination(localDest)
    }

    // ---- External System Intents ----

    fun launchApp(packageName: String) {
        runCatching {
            val intent = app.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(intent)
            } else emitMessage(app.getString(R.string.msg_no_launcher_activity))
        }.onFailure { emitMessage(app.getString(R.string.msg_open_app_error)) }
    }

    fun openAppSystemInfo(packageName: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        }.onFailure { emitMessage(app.getString(R.string.msg_open_app_info_error)) }
    }

    fun requestUninstallApp(packageName: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        }.onFailure { emitMessage(app.getString(R.string.msg_uninstall_error)) }
    }

    fun selectedFileItems(): List<FileItem> {
        val paths = _uiState.value.selectedPaths
        return _uiState.value.browserItems.filter { it.path in paths }
    }

    override fun onCleared() {
        // Do NOT call remoteRepo.invalidateSmbPool() here: remoteRepo is process-wide,
        // and closing short-lived external activities (OpenWith/Picker/SaveTo) must not kill
        // active SMB streams or transfers in MainActivity.
        super.onCleared()
    }

    companion object {
        const val ACTION_OPEN_SECTION = "org.librecx.explorer.action.OPEN_SECTION"
        const val EXTRA_SECTION = "section"
        const val ACTION_OPEN_FOLDER = "org.librecx.explorer.action.OPEN_FOLDER"
        const val EXTRA_PATH = "path"
        const val SHARE_FOLDER_SHORTCUT_PREFIX = "share_folder:"
        const val SHARE_TARGET_CATEGORY = "org.librecx.explorer.category.SAVE_TO_FOLDER"
        const val MAX_SHARE_TARGETS = 4
        private const val APK_MIME = "application/vnd.android.package-archive"
        private const val MIN_RECURSIVE_QUERY_LENGTH = 2
        private const val SEARCH_DEBOUNCE_MS = 250L
        private val TEXT_LIKE_MIMES = setOf(
            "application/json", "application/xml", "application/javascript", "application/x-sh",
            "application/x-yaml", "application/yaml", "application/toml", "application/x-subrip"
        )
        const val TEXT_VIEW_MAX_CHARS = 2_000_000
        const val TEXT_EDIT_SAFE_BYTES = 128_000L
        const val TEXT_EDIT_SAFE_CHARS = 120_000
        const val TEXT_EDIT_SAFE_LINES = 2_500
    }
}
