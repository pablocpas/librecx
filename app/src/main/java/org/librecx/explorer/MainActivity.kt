package org.librecx.explorer

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.librecx.explorer.data.model.ClipboardOperation
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.MediaFolderGroup
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.ui.components.ArchivePreviewDialog
import org.librecx.explorer.ui.components.BuiltInMediaPlayerDialog
import org.librecx.explorer.ui.components.CxConflictResolutionDialog
import org.librecx.explorer.ui.components.CxMinimizedTransferBanner
import org.librecx.explorer.ui.components.CxOperationProgressDialog
import org.librecx.explorer.ui.components.CxPickerBanner
import org.librecx.explorer.ui.components.ImageViewerDialog
import org.librecx.explorer.ui.components.PdfViewerDialog
import org.librecx.explorer.ui.components.PropertiesBottomSheet
import org.librecx.explorer.ui.components.TextEditorDialog
import org.librecx.explorer.ui.screens.AccessFromNetworkScreen
import org.librecx.explorer.ui.screens.AnalyzerScreen
import org.librecx.explorer.ui.screens.AppsScreen
import org.librecx.explorer.ui.screens.FileBrowserScreen
import org.librecx.explorer.ui.screens.HomeScreen
import org.librecx.explorer.ui.screens.RecycleBinScreen
import org.librecx.explorer.ui.screens.SettingsScreen
import org.librecx.explorer.ui.state.ExternalEvent
import org.librecx.explorer.ui.state.ExternalSessionMode
import org.librecx.explorer.ui.state.MainViewModel
import org.librecx.explorer.ui.state.ScreenDestination
import org.librecx.explorer.ui.theme.LibreCxTheme
import java.io.File

open class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    /** Entry points opened by other apps run as separate activities with their own session. */
    protected open val sessionMode: ExternalSessionMode = ExternalSessionMode.NORMAL

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        viewModel.startSession(sessionMode)
        viewModel.handleLaunchIntent(intent, callerAppLabel())

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.externalEvents.collect { event ->
                    when (event) {
                        is ExternalEvent.Finish -> {
                            event.message?.let { Toast.makeText(applicationContext, it, Toast.LENGTH_LONG).show() }
                            setResult(event.resultCode, event.data)
                            finish()
                        }
                    }
                }
            }
        }

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            LibreCxTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor
            ) {
                LibreCxRoot(
                    viewModel = viewModel,
                    onRequestAllFilesAccess = { launchAllFilesAccessSettings() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleIncomingIntent(intent, callerAppLabel())
    }

    /** Name of the app that asked us to pick a file, shown in the picker banner. */
    private fun callerAppLabel(): String? = runCatching {
        val pkg = callingActivity?.packageName ?: return null
        if (pkg == packageName) return null
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    override fun onResume() {
        super.onResume()
        viewModel.onPermissionStatusChanged()
    }

    private fun launchAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(intent) }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        }
    }
}

/** Share → "Save to LibreCX" (CX Explorer SaveToActivity). */
class SaveToActivity : MainActivity() {
    override val sessionMode = ExternalSessionMode.SAVE_TO
}

/** GET_CONTENT / OPEN_DOCUMENT / PICK file picker for other apps (CX Explorer PickerActivity). */
class PickerActivity : MainActivity() {
    override val sessionMode = ExternalSessionMode.PICKER
}

/** "Open with LibreCX" for files coming from other apps (CX Explorer file launcher and viewers). */
class OpenWithActivity : MainActivity() {
    override val sessionMode = ExternalSessionMode.VIEWER
}

@Composable
private fun LibreCxRoot(
    viewModel: MainViewModel,
    onRequestAllFilesAccess: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val networkLocations by viewModel.networkLocations.collectAsStateWithLifecycle()
    val folderViewPrefs by viewModel.folderViewPrefs.collectAsStateWithLifecycle()
    val playbackPositions by viewModel.playbackPositions.collectAsStateWithLifecycle()
    val ftpState by viewModel.ftpServerState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val appContext = viewModel.getApplication<LibreCxApp>()
    val primaryRootPath = remember { appContext.localFileRepository.primaryStorageRoot().absolutePath }

    // Android 17 (API 37+) enforces ACCESS_LOCAL_NETWORK at runtime for targetSdk 37 apps:
    // without it, LAN TCP connections (SMB/FTP/WebDAV/SFTP/LAN scan) are blocked by the OS and time out.
    var pendingLocalNetworkAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingLocalNetworkAction
        pendingLocalNetworkAction = null
        if (granted) {
            action?.invoke()
        } else {
            viewModel.emitMessage(appContext.getString(R.string.msg_local_network_permission_required))
        }
    }

    fun ensureLocalNetworkAccess(action: () -> Unit) {
        if (Build.VERSION.SDK_INT < 37) {
            action()
            return
        }
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_LOCAL_NETWORK
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingLocalNetworkAction = action
            localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionStatusChanged()
    }

    val hasRequestedPermissions = androidx.compose.runtime.saveable.rememberSaveable {
        androidx.compose.runtime.mutableStateOf(false)
    }

    LaunchedEffect(hasRequestedPermissions.value) {
        // Opening a single file shared by another app needs no storage permission prompt,
        // and rotating the screen must never re-pop a previously shown permission prompt.
        if (hasRequestedPermissions.value || uiState.sessionMode == ExternalSessionMode.VIEWER) return@LaunchedEffect
        hasRequestedPermissions.value = true
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                    add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }
        }.filter { perm ->
            androidx.core.content.ContextCompat.checkSelfPermission(appContext, perm) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
        if (perms.isNotEmpty()) {
            permissionsLauncher.launch(perms)
        }
    }

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            val persisted = runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                true
            }.getOrElse {
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                    true
                }.getOrDefault(false)
            }
            if (!persisted) {
                viewModel.emitMessage(appContext.getString(R.string.msg_folder_unavailable))
                return@rememberLauncherForActivityResult
            }
            val defaultSafLabel = appContext.getString(NetworkProtocol.SAF_CLOUD.labelRes)
            val label = uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { defaultSafLabel } ?: defaultSafLabel
            viewModel.saveNetworkLocation(
                NetworkLocation(
                    id = "",
                    name = label,
                    protocol = NetworkProtocol.SAF_CLOUD,
                    anonymous = true,
                    treeUri = uri.toString()
                )
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            if (uiState.sessionMode == ExternalSessionMode.VIEWER) {
                // The viewer window closes as soon as the file is closed, so a snackbar would vanish.
                Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
            } else {
                snackbarHostState.showSnackbar(message)
            }
        }
    }

    BackHandler(enabled = viewModel.canNavigateBack()) {
        viewModel.navigateBack()
    }

    val pickRequest = uiState.pickRequest
    val isViewerSession = uiState.sessionMode == ExternalSessionMode.VIEWER
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = if (pickRequest != null) Modifier.fillMaxSize().statusBarsPadding() else Modifier.fillMaxSize()) {
            if (pickRequest != null) {
                CxPickerBanner(request = pickRequest, onCancel = { viewModel.cancelExternalSession() })
            }
            Box(modifier = Modifier.weight(1f)) {
                val screenGroup = screenGroupOf(uiState.destination)
                val browserSnapshotHolder = remember { BrowserSnapshotHolder() }
                if (screenGroup == TopScreenGroup.BROWSER) {
                    browserSnapshotHolder.snapshot = BrowserExitSnapshot(
                        destination = uiState.destination,
                        items = uiState.browserItems,
                        mediaFolderGroups = uiState.mediaFolderGroups,
                        currentPathSpace = uiState.currentPathSpace,
                        isLoading = uiState.isBrowserLoading,
                        hasLoaded = uiState.hasLoadedBrowserItems,
                        error = uiState.browserError
                    )
                }

                // Google Material 3 Fade Through for top-level screen transitions (Home <-> Browser / Apps / Settings):
                // fast, sequential non-overlapping fade over solid background — zero colliding toolbars or sideways overlap.
                AnimatedContent(
                    targetState = screenGroup,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    transitionSpec = {
                        fadeIn(tween(140, delayMillis = 45, easing = LinearOutSlowInEasing)) togetherWith
                            fadeOut(tween(65, easing = FastOutLinearInEasing))
                    },
                    label = "screen_transition"
                ) { targetGroup ->
                    when (targetGroup) {
                        TopScreenGroup.HOME -> if (isViewerSession) {
                            Box(
                                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                                contentAlignment = Alignment.Center
                            ) {
                                if (uiState.isPreparingExternal && uiState.operationProgress == null) CircularProgressIndicator()
                            }
                        } else HomeScreen(
                            selectedTab = uiState.selectedTab,
                            hasAllFilesAccess = uiState.hasAllFilesAccess,
                            volumes = uiState.storageVolumes,
                            breakdown = uiState.quickBreakdown,
                            librarySummaries = uiState.librarySummaries,
                            trashCount = uiState.trashCount,
                            trashTotalBytes = uiState.trashTotalBytes,
                            ftpState = ftpState,
                            bookmarks = bookmarks,
                            networkLocations = networkLocations,
                            discoveredHosts = uiState.discoveredHosts,
                            isScanningLan = uiState.isScanningLan,
                            clipboard = uiState.clipboard,
                            isRefreshing = uiState.isRefreshingHome,
                            onSelectTab = { viewModel.selectTab(it) },
                            onRefresh = { viewModel.refreshDashboard(showPullRefresh = true, force = true) },
                            onGlobalSearch = { viewModel.openGlobalSearch() },
                            onOpenSettings = { viewModel.openSettings() },
                            onRequestAllFilesAccess = onRequestAllFilesAccess,
                            onOpenVolume = { viewModel.openLocalDirectory(it.path) },
                            onOpenPrimaryStorage = { viewModel.openPrimaryStorage() },
                            onOpenDownloads = { viewModel.openDownloads() },
                            onOpenApps = { viewModel.openApps() },
                            onOpenRecycleBin = { viewModel.openRecycleBin() },
                            onOpenAnalyzer = { viewModel.openAnalyzer() },
                            onOpenAccessFromNetwork = { ensureLocalNetworkAccess { viewModel.openAccessFromNetwork() } },
                            onOpenPath = { viewModel.openLocalDirectory(it) },
                            onSelectLibraryCategory = { viewModel.openLibraryCategory(it) },
                            onOpenNetworkLocation = { loc ->
                                if (loc.protocol == NetworkProtocol.SAF_CLOUD) {
                                    viewModel.openRemoteLocation(loc)
                                } else {
                                    ensureLocalNetworkAccess { viewModel.openRemoteLocation(loc) }
                                }
                            },
                            onSaveNetworkLocation = { viewModel.saveNetworkLocation(it) },
                            onDeleteNetworkLocation = { viewModel.deleteNetworkLocation(it) },
                            onAddSafCloudProvider = { safTreeLauncher.launch(null) },
                            onScanLan = { ensureLocalNetworkAccess { viewModel.scanLan() } },
                            onCancelClipboard = { viewModel.clearClipboard() }
                        )

                        TopScreenGroup.BROWSER -> {
                            val isActiveBrowser = screenGroup == TopScreenGroup.BROWSER
                            val snap = browserSnapshotHolder.snapshot
                            val dest = if (isActiveBrowser) uiState.destination else (snap?.destination ?: uiState.destination)
                            val browserItems = if (isActiveBrowser) uiState.browserItems else (snap?.items ?: emptyList())
                            val browserMediaGroups = if (isActiveBrowser) uiState.mediaFolderGroups else (snap?.mediaFolderGroups ?: emptyList())
                            val browserPathSpace = if (isActiveBrowser) uiState.currentPathSpace else snap?.currentPathSpace
                            val browserLoading = if (isActiveBrowser) uiState.isBrowserLoading else (snap?.isLoading ?: false)
                            val browserHasLoaded = if (isActiveBrowser) uiState.hasLoadedBrowserItems else (snap?.hasLoaded ?: true)
                            val browserError = if (isActiveBrowser) uiState.browserError else snap?.error

                            val isBookmarked = dest is ScreenDestination.LocalBrowser && bookmarks.any { it.path == dest.path }
                            val folderOverride = (dest as? ScreenDestination.LocalBrowser)?.let { folderViewPrefs[it.path] }
                            val effectiveSettings = if (folderOverride != null) {
                                settings.copy(
                                    viewMode = folderOverride.viewMode,
                                    sortField = folderOverride.sortField,
                                    sortOrder = folderOverride.sortOrder
                                )
                            } else settings
                            FileBrowserScreen(
                                destination = dest,
                                rootPath = primaryRootPath,
                                items = browserItems,
                                mediaFolderGroups = browserMediaGroups,
                                libraryGroupedByFolder = uiState.libraryGroupedByFolder,
                                currentPathSpace = browserPathSpace,
                                isLoading = browserLoading,
                                error = browserError,
                                settings = effectiveSettings,
                                selectedPaths = uiState.selectedPaths,
                                clipboard = uiState.clipboard,
                                isBookmarked = isBookmarked,
                                isSearchActive = uiState.isSearchActive,
                                searchQuery = uiState.searchQuery,
                                searchFilter = uiState.searchFilter,
                                isRecursiveSearch = uiState.isRecursiveSearch,
                                searchResultsActive = uiState.searchResultsActive,
                                hasLoadedBrowserItems = browserHasLoaded,
                                onNavigateBack = { viewModel.navigateBack() },
                                onNavigateUp = { viewModel.navigateUpOneLevel() },
                                onGoHome = { viewModel.goHome() },
                                onNavigateLocalPath = { viewModel.openLocalDirectory(it, pushToStack = false) },
                                onNavigateRemotePath = { path ->
                                    if (dest is ScreenDestination.RemoteBrowser) {
                                        viewModel.openRemoteLocation(dest.location, path, pushToStack = false)
                                    }
                                },
                                onOpenMediaFolder = { viewModel.openLibraryMediaFolder(it) },
                                onToggleLibraryGrouping = { viewModel.toggleLibraryGrouping(it) },
                                onFileClick = { viewModel.onFileClick(it) },
                                onFileLongClick = { viewModel.onFileLongClick(it) },
                                onFileProperties = { viewModel.showProperties(it) },
                                onCurrentFolderProperties = { viewModel.showCurrentFolderProperties() },
                                onAnalyzeCurrentFolder = { viewModel.openAnalyzer(it) },
                                onSelectAll = { viewModel.selectAll() },
                                onSelectRange = { viewModel.selectRange() },
                                onClearSelection = { viewModel.clearSelection() },
                                hasFolderViewOverride = folderOverride != null,
                                onUpdateViewMode = { mode, folderOnly -> viewModel.updateViewMode(mode, folderOnly) },
                                onUpdateGridColumns = { viewModel.updateGridColumns(it) },
                                onUpdateHideGridFilename = { viewModel.updateHideGridFilename(it) },
                                onUpdateShowThumbnails = { viewModel.updateShowThumbnails(it) },
                                onUpdateSort = { f, o, folderOnly -> viewModel.updateSort(f, o, folderOnly) },
                                onUpdateShowHidden = { viewModel.updateShowHidden(it) },
                                onUpdateFoldersFirst = { viewModel.updateFoldersFirst(it) },
                                onResetFolderViewOverride = { viewModel.resetCurrentFolderViewOverride() },
                                onToggleBookmarkCurrent = { viewModel.toggleBookmarkCurrentFolder() },
                                onBookmarkFolder = { viewModel.toggleBookmarkFolder(it.path) },
                                onRefresh = {
                                    if (dest is ScreenDestination.RemoteBrowser) {
                                        ensureLocalNetworkAccess { viewModel.refreshCurrentBrowser() }
                                    } else {
                                        viewModel.refreshCurrentBrowser()
                                    }
                                },
                                onOpenSettings = { viewModel.openSettings() },
                                onSetSearchActive = { viewModel.setSearchActive(it) },
                                onUpdateSearch = { q, rec, filter -> viewModel.updateSearch(q, rec, filter) },
                                onCreateFolder = { viewModel.createNewFolder(it) },
                                onCreateFile = { viewModel.createNewFile(it) },
                                onCopy = { viewModel.copySelectedToClipboard(ClipboardOperation.COPY) },
                                onMove = { viewModel.copySelectedToClipboard(ClipboardOperation.MOVE) },
                                onPaste = { viewModel.pasteClipboardHere() },
                                onCancelClipboard = { viewModel.clearClipboard() },
                                onRenameSingle = { viewModel.renameSingleSelected(it) },
                                onBatchRename = { viewModel.batchRenameSelected(it) },
                                onDelete = { permanent -> viewModel.deleteSelected(permanent) },
                                onShare = { viewModel.shareSelectedItems() },
                                onCompressAndShare = { viewModel.compressAndShareSelected() },
                                onOpenWith = { viewModel.openItemWithExternalApp(it) },
                                onOpenAs = { item, mime -> viewModel.openItemWithExternalApp(item, mime) },
                                onEditAsText = { viewModel.editItemAsText(it) },
                                onOpenParentLocation = { viewModel.openParentLocation(it) },
                                onToggleHideSelected = { viewModel.toggleHideSelected() },
                                onCompress = { name, pass -> viewModel.compressSelected(name, pass) },
                                onExtractArchive = { item, sub -> viewModel.extractArchiveFile(File(item.path), sub) },
                                onCopiedMessage = { viewModel.emitMessage(it) },
                                openLocations = uiState.openLocations,
                                onSwitchOpenLocation = { viewModel.switchToOpenLocation(it) },
                                onRemoveOpenLocation = { viewModel.removeOpenLocation(it) },
                                onDownloadRemoteSelected = { viewModel.downloadSelectedRemoteToDownloads() },
                                pickRequest = pickRequest,
                                onConfirmPick = { viewModel.confirmPickSelection() },
                                onAddToHomeScreen = { viewModel.pinFolderShortcut(it) },
                                remoteRepo = appContext.remoteFileRepository
                            )
                        }

                        TopScreenGroup.ACCESS_FROM_NETWORK -> AccessFromNetworkScreen(
                            settings = settings,
                            ftpState = ftpState,
                            onBack = { viewModel.navigateBack() },
                            onToggleServer = { mode, port, anon, user, pass, ro ->
                                ensureLocalNetworkAccess {
                                    viewModel.startOrStopFtpServer(mode, port, anon, user, pass, ro)
                                }
                            },
                            onSaveConfig = { port, anon, user, pass, ro -> viewModel.updateFtpSettings(port, anon, user, pass, ro) },
                            onCopiedUrl = { viewModel.emitMessage(it) }
                        )

                        TopScreenGroup.APPS -> AppsScreen(
                            apps = uiState.apps,
                            apkFiles = uiState.apkFiles,
                            showSystemApps = uiState.showSystemApps,
                            hasUsageAccess = uiState.hasUsageAccess,
                            isLoading = uiState.isAppsLoading,
                            onBack = { viewModel.navigateBack() },
                            onRefreshApps = { viewModel.loadInstalledApps() },
                            onToggleSystemApps = { viewModel.toggleShowSystemApps(it) },
                            onLaunch = { viewModel.launchApp(it) },
                            onBackupApk = { viewModel.backupAppApk(it) },
                            onBackupMultipleApks = { viewModel.backupMultipleApks(it) },
                            onShareAppApks = { viewModel.shareAppApks(it) },
                            onOpenInfo = { viewModel.openAppSystemInfo(it) },
                            onOpenApkFile = { viewModel.installOrOpenApk(it) },
                            onMessage = { viewModel.emitMessage(it) }
                        )

                        TopScreenGroup.RECYCLE_BIN -> RecycleBinScreen(
                            items = uiState.trashItems,
                            totalBytes = uiState.trashTotalBytes,
                            systemTrashItems = uiState.systemTrashItems,
                            onBack = { viewModel.navigateBack() },
                            onRestore = { viewModel.restoreTrashItem(it) },
                            onDeletePermanently = { viewModel.deleteTrashItemPermanently(it) },
                            onEmptyTrash = { viewModel.emptyTrash() },
                            onRefreshSystemTrash = { viewModel.loadSystemTrash() }
                        )

                        TopScreenGroup.ANALYZER -> AnalyzerScreen(
                            result = uiState.analysis,
                            onBack = { viewModel.navigateBack() },
                            onRescan = { viewModel.runStorageAnalysis() },
                            onOpenFolder = { viewModel.openLocalDirectory(it) },
                            onCleanFiles = { files, label -> viewModel.cleanFilesFromAnalyzer(files, label) }
                        )

                        TopScreenGroup.SETTINGS -> SettingsScreen(
                            settings = settings,
                            hasAllFilesAccess = uiState.hasAllFilesAccess,
                            onBack = { viewModel.navigateBack() },
                            onThemeModeChange = { viewModel.updateThemeMode(it) },
                            onDynamicColorChange = { viewModel.updateDynamicColor(it) },
                            onViewModeChange = { viewModel.updateViewMode(it) },
                            onShowHiddenChange = { viewModel.updateShowHidden(it) },
                            onShowThumbnailsChange = { viewModel.updateShowThumbnails(it) },
                            onHideGridFilenameChange = { viewModel.updateHideGridFilename(it) },
                            onUseRecycleBinChange = { viewModel.updateUseRecycleBin(it) },
                            onShowRecycleConfirmChange = { viewModel.updateShowRecycleConfirm(it) },
                            onFoldersFirstChange = { viewModel.updateFoldersFirst(it) },
                            onInternalImageViewerChange = { viewModel.updateInternalImageViewer(it) },
                            onInternalVideoPlayerChange = { viewModel.updateInternalVideoPlayer(it) },
                            onInternalMusicPlayerChange = { viewModel.updateInternalMusicPlayer(it) },
                            onInternalTextEditorChange = { viewModel.updateInternalTextEditor(it) },
                            onRequestAllFilesAccess = onRequestAllFilesAccess
                        )
                    }
                }
            }
        }

        // Global overlays, viewers, conflict resolution & progress dialogs
        uiState.properties?.let { props ->
            PropertiesBottomSheet(
                state = props,
                onCopied = { viewModel.emitMessage(it) },
                onDismiss = { viewModel.closeProperties() }
            )
        }
        uiState.archivePreview?.let { arc ->
            ArchivePreviewDialog(
                state = arc,
                onExtract = { subfolder, pass -> viewModel.extractArchiveFile(arc.archiveFile, subfolder, pass) },
                onDismiss = { viewModel.closeArchivePreview() }
            )
        }
        uiState.pdfViewer?.let { pdf ->
            PdfViewerDialog(
                state = pdf,
                onShare = { viewModel.shareItems(listOf(it)) },
                onOpenExternal = { viewModel.openWithExternalApp(it) },
                onDismiss = { viewModel.closePdfViewer() }
            )
        }
        uiState.textEditor?.let { editor ->
            TextEditorDialog(
                state = editor,
                settings = settings,
                onSave = { viewModel.saveTextEditorContent(it) },
                onReloadCharset = { viewModel.reloadTextEditorCharset(it) },
                onUpdatePrefs = { wrap, lines, font -> viewModel.updateTextEditorPrefs(wrap, lines, font) },
                onOpenExternal = { viewModel.openTextEditorFileExternally() },
                onDismiss = { viewModel.closeTextEditor() }
            )
        }
        uiState.imageViewer?.let { viewer ->
            ImageViewerDialog(
                state = viewer,
                onIndexChange = { viewModel.setImageViewerIndex(it) },
                onSetWallpaper = { viewModel.setImageAsWallpaper(it) },
                onShare = { viewModel.shareItems(listOf(it)) },
                onOpenExternal = { viewModel.openWithExternalApp(it) },
                onDismiss = { viewModel.closeImageViewer() }
            )
        }
        uiState.mediaPlayer?.let { mp ->
            BuiltInMediaPlayerDialog(
                state = mp,
                remoteRepo = appContext.remoteFileRepository,
                locationLookup = { locId -> viewModel.lookupNetworkLocation(locId) },
                playbackPositions = playbackPositions,
                onSavePlaybackPosition = { key, pos, dur -> viewModel.saveVideoPlaybackPosition(key, pos, dur) },
                onIndexChange = { viewModel.setMediaPlayerIndex(it) },
                onShare = { viewModel.shareItems(listOf(it)) },
                onOpenExternal = { viewModel.openWithExternalApp(it) },
                onDismiss = { viewModel.closeMediaPlayer() }
            )
        }
        uiState.conflictPrompt?.let { prompt ->
            CxConflictResolutionDialog(
                prompt = prompt,
                onResolve = { action, applyAll -> viewModel.resolveConflict(action, applyAll) }
            )
        }
        uiState.operationProgress?.let { prog ->
            if (uiState.isTransferMinimized) {
                CxMinimizedTransferBanner(
                    progress = prog,
                    onExpand = { viewModel.expandActiveTransfer() },
                    onCancel = { viewModel.cancelActiveOperation() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 80.dp)
                )
            } else {
                CxOperationProgressDialog(
                    progress = prog,
                    onCancel = { viewModel.cancelActiveOperation() },
                    onBackground = { viewModel.minimizeActiveTransfer() }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        )
    }
}

private enum class TopScreenGroup {
    HOME,
    BROWSER,
    ACCESS_FROM_NETWORK,
    APPS,
    RECYCLE_BIN,
    ANALYZER,
    SETTINGS
}

private fun screenGroupOf(destination: ScreenDestination): TopScreenGroup = when (destination) {
    ScreenDestination.Home -> TopScreenGroup.HOME
    is ScreenDestination.LocalBrowser,
    is ScreenDestination.LibraryCategoryView,
    is ScreenDestination.SafBrowser,
    is ScreenDestination.RemoteBrowser -> TopScreenGroup.BROWSER
    ScreenDestination.AccessFromNetwork -> TopScreenGroup.ACCESS_FROM_NETWORK
    ScreenDestination.Apps -> TopScreenGroup.APPS
    ScreenDestination.RecycleBin -> TopScreenGroup.RECYCLE_BIN
    ScreenDestination.Analyzer -> TopScreenGroup.ANALYZER
    ScreenDestination.Settings -> TopScreenGroup.SETTINGS
}

private class BrowserSnapshotHolder {
    var snapshot: BrowserExitSnapshot? = null
}

private data class BrowserExitSnapshot(
    val destination: ScreenDestination,
    val items: List<FileItem>,
    val mediaFolderGroups: List<MediaFolderGroup>,
    val currentPathSpace: Pair<Long, Long>?,
    val isLoading: Boolean,
    val hasLoaded: Boolean,
    val error: String?
)
