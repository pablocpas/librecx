package org.librecx.explorer.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.librecx.explorer.R
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.ClipboardOperation
import org.librecx.explorer.data.model.ClipboardState
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.MediaFolderGroup
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.model.ViewMode
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.RemoteFileRepository
import org.librecx.explorer.data.repository.ThumbnailMemoryCache
import org.librecx.explorer.ui.components.CxBatchRenameDialog
import org.librecx.explorer.ui.components.CxCompressDialog
import org.librecx.explorer.ui.components.CxGridFastScroller
import org.librecx.explorer.ui.components.CxIcons
import org.librecx.explorer.ui.components.CxListFastScroller
import org.librecx.explorer.ui.components.CxOpenAsDialog
import org.librecx.explorer.ui.components.CxOpenLocationsBottomSheet
import org.librecx.explorer.ui.components.CxPasteBottomBar
import org.librecx.explorer.ui.components.CxPathBar
import org.librecx.explorer.ui.components.CxPickConfirmBar
import org.librecx.explorer.ui.components.CxSearchFilterSheet
import org.librecx.explorer.ui.components.CxSelectionMoreBottomSheet
import org.librecx.explorer.ui.components.CxViewSortBottomSheet
import org.librecx.explorer.ui.components.FileGridItem
import org.librecx.explorer.ui.components.FileListItem
import org.librecx.explorer.ui.components.InputNameDialog
import org.librecx.explorer.ui.components.SelectionActionBottomBar
import org.librecx.explorer.ui.state.PickRequest
import org.librecx.explorer.ui.state.ScreenDestination
import org.librecx.explorer.ui.theme.CatFolderColor
import java.io.File

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

private enum class BrowserPageVisualState {
    LOADING,
    BLANK,
    ERROR,
    CONTENT
}

private data class BrowserPageSnapshot(
    val items: List<FileItem>,
    val mediaFolderGroups: List<MediaFolderGroup>,
    val showMediaFolderGroups: Boolean,
    val isLoading: Boolean,
    val hasLoaded: Boolean,
    val error: String?,
    val viewMode: ViewMode,
    val gridColumns: Int
)

private fun destinationDepthMeta(destination: ScreenDestination): Pair<String, Int> = when (destination) {
    is ScreenDestination.LocalBrowser -> {
        val depth = destination.path.trim('/').split('/').count { it.isNotEmpty() }
        "local" to depth
    }
    is ScreenDestination.RemoteBrowser -> {
        val depth = destination.currentPath.trim('/').split('/').count { it.isNotEmpty() }
        "remote:${destination.location.id}" to depth
    }
    is ScreenDestination.LibraryCategoryView -> {
        "lib:${destination.category.name}" to if (destination.folderPath == null) 0 else 1
    }
    is ScreenDestination.SafBrowser -> "saf" to 0
    else -> "other" to 0
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    destination: ScreenDestination,
    rootPath: String,
    items: List<FileItem>,
    mediaFolderGroups: List<MediaFolderGroup>,
    libraryGroupedByFolder: Boolean,
    currentPathSpace: Pair<Long, Long>?,
    isLoading: Boolean,
    error: String?,
    settings: AppSettings,
    selectedPaths: Set<String>,
    clipboard: ClipboardState?,
    isBookmarked: Boolean,
    isSearchActive: Boolean,
    searchQuery: String,
    searchFilter: SearchFilter,
    isRecursiveSearch: Boolean,
    searchResultsActive: Boolean,
    hasLoadedBrowserItems: Boolean = true,
    onNavigateBack: () -> Unit,
    onNavigateUp: () -> Unit,
    onGoHome: () -> Unit,
    onNavigateLocalPath: (String) -> Unit,
    onNavigateRemotePath: (String) -> Unit,
    onOpenMediaFolder: (MediaFolderGroup) -> Unit,
    onToggleLibraryGrouping: (Boolean) -> Unit,
    onFileClick: (FileItem) -> Unit,
    onFileLongClick: (FileItem) -> Unit,
    onFileProperties: (FileItem) -> Unit,
    onCurrentFolderProperties: () -> Unit,
    onAnalyzeCurrentFolder: (String) -> Unit,
    onSelectAll: () -> Unit,
    onSelectRange: () -> Unit,
    onClearSelection: () -> Unit,
    hasFolderViewOverride: Boolean = false,
    onUpdateViewMode: (ViewMode, applyToFolderOnly: Boolean) -> Unit,
    onUpdateGridColumns: (Int) -> Unit,
    onUpdateHideGridFilename: (Boolean) -> Unit,
    onUpdateShowThumbnails: (Boolean) -> Unit,
    onUpdateSort: (SortField, SortOrder, applyToFolderOnly: Boolean) -> Unit,
    onUpdateShowHidden: (Boolean) -> Unit,
    onUpdateFoldersFirst: (Boolean) -> Unit,
    onResetFolderViewOverride: () -> Unit = {},
    onToggleBookmarkCurrent: () -> Unit,
    onBookmarkFolder: (FileItem) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetSearchActive: (Boolean) -> Unit,
    onUpdateSearch: (String, Boolean, SearchFilter) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateFile: (String) -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onPaste: () -> Unit,
    onCancelClipboard: () -> Unit,
    onRenameSingle: (String) -> Unit,
    onBatchRename: (BatchRenameSpec) -> Unit,
    onDelete: (permanent: Boolean) -> Unit,
    onShare: () -> Unit,
    onCompressAndShare: () -> Unit,
    onOpenWith: (FileItem) -> Unit,
    onOpenAs: (FileItem, String) -> Unit,
    onEditAsText: (FileItem) -> Unit,
    onOpenParentLocation: (FileItem) -> Unit,
    onToggleHideSelected: () -> Unit,
    onCompress: (name: String, password: String?) -> Unit,
    onExtractArchive: (FileItem, createSubfolder: Boolean) -> Unit,
    onCopiedMessage: (String) -> Unit,
    openLocations: List<ScreenDestination> = emptyList(),
    onSwitchOpenLocation: (ScreenDestination) -> Unit = {},
    onRemoveOpenLocation: (ScreenDestination) -> Unit = {},
    onDownloadRemoteSelected: () -> Unit = {},
    pickRequest: PickRequest? = null,
    onConfirmPick: () -> Unit = {},
    onAddToHomeScreen: (String) -> Unit = {},
    remoteRepo: RemoteFileRepository? = null
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showCreateFabMenu by remember { mutableStateOf(false) }
    var showViewSortSheet by remember { mutableStateOf(false) }
    var showSelectionMoreSheet by remember { mutableStateOf(false) }
    var showSearchFilterSheet by remember { mutableStateOf(false) }
    var showOpenLocationsSheet by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showSingleRenameDialog by remember { mutableStateOf(false) }
    var showBatchRenameDialog by remember { mutableStateOf(false) }
    var showCompressDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var openAsItem by remember { mutableStateOf<FileItem?>(null) }

    val isLocal = destination is ScreenDestination.LocalBrowser
    val isRemote = destination is ScreenDestination.RemoteBrowser
    val isSaf = destination is ScreenDestination.SafBrowser
    val isPicking = pickRequest != null
    // Files shared from other apps can also be saved straight into cloud/SAF folders.
    val canReceiveClipboard = isLocal || isRemote || (isSaf && clipboard?.operation == ClipboardOperation.IMPORT)
    val isLibraryRoot = destination is ScreenDestination.LibraryCategoryView && destination.folderPath == null
    val showMediaFolderGroups = isLibraryRoot && libraryGroupedByFolder && !isSearchActive
    val selectionMode = selectedPaths.isNotEmpty()

    val storageLabel = stringResource(R.string.label_storage)
    val title = when (destination) {
        is ScreenDestination.LocalBrowser -> File(destination.path).name.ifBlank { storageLabel }
        is ScreenDestination.LibraryCategoryView -> destination.folderTitle ?: stringResource(destination.category.titleRes)
        is ScreenDestination.SafBrowser -> destination.title
        is ScreenDestination.RemoteBrowser -> destination.location.name
        else -> stringResource(R.string.browser_explorer)
    }

    val filteredItems = remember(items, searchQuery, searchFilter, searchResultsActive, pickRequest) {
        // Recursive results were already matched by the repository; anything else is the plain
        // folder listing and gets filtered here (same accent-insensitive, multi-word rules).
        val tokens = if (searchResultsActive) emptyList() else FileUtils.searchTokens(searchQuery)
        items.filter { item ->
            val qMatch = FileUtils.nameMatchesTokens(item.name, tokens)
            val fMatch = !searchFilter.isActive || searchResultsActive || FileUtils.matchesSearchFilter(item, searchFilter)
            val pickMatch = pickRequest?.accepts(item) ?: true
            qMatch && fMatch && pickMatch
        }
    }

    val selectedFileItems = remember(items, selectedPaths) { items.filter { it.path in selectedPaths } }

    // Remember exact scroll position, depth, and exiting snapshot per directory path
    // so folder transitions animate cleanly with zero empty-folder flash or scroll jump.
    val pathKey = when (destination) {
        is ScreenDestination.LocalBrowser -> destination.path
        is ScreenDestination.LibraryCategoryView -> "${destination.category.name}:${destination.folderPath}"
        is ScreenDestination.SafBrowser -> destination.treeUri
        is ScreenDestination.RemoteBrowser -> "${destination.location.id}:${destination.currentPath}"
        else -> "browser"
    }
    val scrollMemory = remember {
        object : LinkedHashMap<String, Pair<Int, Int>>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Int, Int>>?): Boolean = size > 64
        }
    }
    val pageMeta = remember {
        object : LinkedHashMap<String, Pair<String, Int>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, Int>>?): Boolean = size > 32
        }
    }
    val pageSnapshots = remember {
        object : LinkedHashMap<String, BrowserPageSnapshot>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BrowserPageSnapshot>?): Boolean = size > 8
        }
    }
    pageMeta[pathKey] = destinationDepthMeta(destination)

    val currentPage = BrowserPageSnapshot(
        items = filteredItems,
        mediaFolderGroups = mediaFolderGroups,
        showMediaFolderGroups = showMediaFolderGroups,
        isLoading = isLoading,
        hasLoaded = hasLoadedBrowserItems,
        error = error,
        viewMode = settings.viewMode,
        gridColumns = settings.gridColumns
    )
    pageSnapshots[pathKey] = currentPage

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("${selectedFileItems.size} / ${filteredItems.size}") },
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel_selection))
                        }
                    },
                    actions = {
                        IconButton(onClick = onSelectAll) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = stringResource(R.string.action_select_all))
                        }
                        IconButton(onClick = onSelectRange) {
                            Icon(Icons.Rounded.LinearScale, contentDescription = stringResource(R.string.action_select_range))
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = when {
                                    !hasLoadedBrowserItems && filteredItems.isEmpty() && error == null -> " "
                                    showMediaFolderGroups -> stringResource(R.string.browser_folders_count, mediaFolderGroups.size)
                                    else -> stringResource(R.string.browser_items_count, filteredItems.size)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    actions = {
                        if (openLocations.size > 1) {
                            IconButton(onClick = { showOpenLocationsSheet = true }) {
                                Icon(Icons.Rounded.Layers, contentDescription = stringResource(R.string.browser_open_folders))
                            }
                        }
                        IconButton(onClick = { onSetSearchActive(!isSearchActive) }) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.action_search))
                        }
                        IconButton(onClick = { showViewSortSheet = true }) {
                            Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.browser_view_and_sort))
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                if (isLocal || isRemote) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.browser_new_folder)) },
                                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                                        onClick = { showOverflowMenu = false; showNewFolderDialog = true }
                                    )
                                }
                                if (isLocal) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.browser_new_file)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, null) },
                                        onClick = { showOverflowMenu = false; showNewFileDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (isBookmarked) R.string.browser_remove_bookmark else R.string.browser_add_bookmark
                                                )
                                            )
                                        },
                                        leadingIcon = { Icon(if (isBookmarked) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd, null) },
                                        onClick = { showOverflowMenu = false; onToggleBookmarkCurrent() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_add_to_home)) },
                                        leadingIcon = { Icon(Icons.Rounded.AddToHomeScreen, null) },
                                        onClick = { showOverflowMenu = false; onAddToHomeScreen(destination.path) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.browser_analyze_folder)) },
                                        leadingIcon = { Icon(Icons.Rounded.Analytics, null) },
                                        onClick = { showOverflowMenu = false; onAnalyzeCurrentFolder(destination.path) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.browser_folder_properties)) },
                                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                        onClick = { showOverflowMenu = false; onCurrentFolderProperties() }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_refresh)) },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                    onClick = { showOverflowMenu = false; onRefresh() }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_settings)) },
                                    leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                    onClick = { showOverflowMenu = false; onOpenSettings() }
                                )
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            Column {
                if (isPicking) {
                    if (selectionMode) {
                        CxPickConfirmBar(
                            selectedCount = selectedPaths.size,
                            onConfirm = onConfirmPick,
                            onClear = onClearSelection
                        )
                    }
                    return@Column
                }
                if (clipboard != null && !selectionMode && canReceiveClipboard) {
                    CxPasteBottomBar(
                        clipboard = clipboard,
                        canCreateFolder = !isSaf,
                        onPaste = onPaste,
                        onNewFolder = { showNewFolderDialog = true },
                        onCancel = onCancelClipboard
                    )
                }
                val renameRemoteSingleMsg = stringResource(R.string.browser_rename_remote_single_only)
                SelectionActionBottomBar(
                    visible = selectionMode,
                    isRemote = isRemote,
                    onCopy = onCopy,
                    onMove = onMove,
                    onRename = {
                        when {
                            isRemote && selectedPaths.size > 1 -> onCopiedMessage(renameRemoteSingleMsg)
                            selectedPaths.size > 1 -> showBatchRenameDialog = true
                            else -> showSingleRenameDialog = true
                        }
                    },
                    onDelete = {
                        if (!isRemote && settings.useRecycleBin && !settings.showRecycleConfirmation) {
                            onDelete(false)
                        } else {
                            showDeleteConfirm = true
                        }
                    },
                    onMoreClick = { showSelectionMoreSheet = true }
                )
            }
        },
        floatingActionButton = {
            if (!selectionMode && clipboard == null && !isPicking && (isLocal || isRemote)) {
                Box {
                    FloatingActionButton(
                        onClick = {
                            if (isRemote) showNewFolderDialog = true else showCreateFabMenu = true
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.action_new))
                    }
                    DropdownMenu(expanded = showCreateFabMenu, onDismissRequest = { showCreateFabMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.browser_new_folder)) },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = { showCreateFabMenu = false; showNewFolderDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.browser_new_file)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, null) },
                            onClick = { showCreateFabMenu = false; showNewFileDialog = true }
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isSearchActive) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { onUpdateSearch(it, isRecursiveSearch, searchFilter) },
                        placeholder = { Text(stringResource(R.string.browser_search_hint)) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = {
                            Row {
                                IconButton(onClick = { showSearchFilterSheet = true }) {
                                    Icon(
                                        Icons.Rounded.FilterList,
                                        contentDescription = stringResource(R.string.browser_filters),
                                        tint = if (searchFilter.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onSetSearchActive(false) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close_search))
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isLocal) {
                            FilterChip(
                                selected = isRecursiveSearch,
                                onClick = { onUpdateSearch(searchQuery, !isRecursiveSearch, searchFilter) },
                                label = { Text(stringResource(R.string.browser_all_subfolders)) }
                            )
                        }
                        FilterChip(
                            selected = searchFilter.isActive,
                            onClick = { showSearchFilterSheet = true },
                            label = {
                                Text(
                                    stringResource(
                                        if (searchFilter.isActive) R.string.browser_filters_active else R.string.browser_filter
                                    )
                                )
                            }
                        )
                    }
                }
            }

            if (isLibraryRoot && !isSearchActive) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = libraryGroupedByFolder,
                        onClick = { onToggleLibraryGrouping(true) },
                        label = { Text(stringResource(R.string.browser_by_folders, mediaFolderGroups.size)) }
                    )
                    FilterChip(
                        selected = !libraryGroupedByFolder,
                        onClick = { onToggleLibraryGrouping(false) },
                        label = { Text(stringResource(R.string.browser_all_count, items.size)) }
                    )
                }
            }

            if (destination is ScreenDestination.LocalBrowser) {
                CxPathBar(
                    path = destination.path,
                    rootPath = rootPath,
                    storageSpace = currentPathSpace,
                    onGoHome = onGoHome,
                    onNavigateUp = onNavigateUp,
                    onNavigate = onNavigateLocalPath
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            } else if (destination is ScreenDestination.RemoteBrowser) {
                CxPathBar(
                    path = destination.currentPath,
                    rootPath = "/",
                    rootLabel = destination.location.name,
                    storageSpace = null,
                    onGoHome = onGoHome,
                    onNavigateUp = onNavigateUp,
                    onNavigate = onNavigateRemotePath
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }

            if (isLoading && filteredItems.isNotEmpty()) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }

            // Material 3 Shared Axis X (Google's recommended hierarchical folder transition):
            // subtle 24.dp directional glide + crisp non-overlapping fade over solid background.
            val sharedAxisSlidePx = with(LocalDensity.current) { 24.dp.roundToPx() }
            AnimatedContent(
                targetState = pathKey,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background),
                transitionSpec = {
                    val fromMeta = pageMeta[initialState]
                    val toMeta = pageMeta[targetState]
                    val sameGroup = fromMeta != null && toMeta != null && fromMeta.first == toMeta.first
                    val goingDeeper = sameGroup && toMeta.second > fromMeta.second
                    val goingUp = sameGroup && toMeta.second < fromMeta.second
                    when {
                        goingDeeper -> {
                            (fadeIn(tween(130, delayMillis = 45, easing = LinearOutSlowInEasing)) +
                                slideInHorizontally(tween(170, easing = EmphasizedDecelerate)) { sharedAxisSlidePx }) togetherWith
                                (fadeOut(tween(60, easing = FastOutLinearInEasing)) +
                                    slideOutHorizontally(tween(150, easing = EmphasizedDecelerate)) { -sharedAxisSlidePx })
                        }
                        goingUp -> {
                            (fadeIn(tween(130, delayMillis = 45, easing = LinearOutSlowInEasing)) +
                                slideInHorizontally(tween(170, easing = EmphasizedDecelerate)) { -sharedAxisSlidePx }) togetherWith
                                (fadeOut(tween(60, easing = FastOutLinearInEasing)) +
                                    slideOutHorizontally(tween(150, easing = EmphasizedDecelerate)) { sharedAxisSlidePx })
                        }
                        else -> {
                            fadeIn(tween(130, delayMillis = 40, easing = LinearOutSlowInEasing)) togetherWith
                                fadeOut(tween(60, easing = FastOutLinearInEasing))
                        }
                    }
                },
                label = "folder_transition"
            ) { pageKey ->
                val page = if (pageKey == pathKey) currentPage else (pageSnapshots[pageKey] ?: currentPage)
                val savedScroll = remember(pageKey) { scrollMemory[pageKey] }
                val listState = rememberLazyListState(
                    initialFirstVisibleItemIndex = savedScroll?.first ?: 0,
                    initialFirstVisibleItemScrollOffset = savedScroll?.second ?: 0
                )
                val gridState = rememberLazyGridState(
                    initialFirstVisibleItemIndex = savedScroll?.first ?: 0,
                    initialFirstVisibleItemScrollOffset = savedScroll?.second ?: 0
                )
                val latestPageViewMode by rememberUpdatedState(page.viewMode)

                DisposableEffect(pageKey) {
                    onDispose {
                        scrollMemory[pageKey] = if (latestPageViewMode == ViewMode.GRID) {
                            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
                        } else {
                            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                        }
                    }
                }

                // If a folder shrunk since last visit, clamp saved index safely once loaded.
                LaunchedEffect(pageKey, page.hasLoaded, page.items.size) {
                    if (page.hasLoaded && savedScroll != null && page.items.isNotEmpty() && savedScroll.first > page.items.lastIndex) {
                        val clamped = page.items.lastIndex
                        listState.scrollToItem(clamped, 0)
                        gridState.scrollToItem(clamped, 0)
                    }
                }

                var isPullRefreshing by remember(pageKey) { mutableStateOf(false) }
                LaunchedEffect(page.isLoading) {
                    if (!page.isLoading) isPullRefreshing = false
                }

                val visualState = when {
                    page.isLoading && page.items.isEmpty() -> BrowserPageVisualState.LOADING
                    !page.hasLoaded && page.error == null && page.items.isEmpty() -> BrowserPageVisualState.BLANK
                    page.error != null -> BrowserPageVisualState.ERROR
                    else -> BrowserPageVisualState.CONTENT
                }

                PullToRefreshBox(
                    isRefreshing = isPullRefreshing && page.isLoading,
                    onRefresh = {
                        isPullRefreshing = true
                        onRefresh()
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Crossfade(
                        targetState = visualState,
                        animationSpec = tween(150, easing = FastOutSlowInEasing),
                        modifier = Modifier.fillMaxSize(),
                        label = "folder_state_crossfade"
                    ) { state ->
                    when (state) {
                        BrowserPageVisualState.LOADING -> {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        BrowserPageVisualState.BLANK -> {
                            Box(modifier = Modifier.fillMaxSize())
                        }
                        BrowserPageVisualState.ERROR -> {
                            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(20.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(36.dp)
                                        )
                                        Text(
                                            text = page.error.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Button(onClick = onRefresh) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(stringResource(R.string.action_retry))
                                        }
                                    }
                                }
                            }
                        }
                        BrowserPageVisualState.CONTENT -> when {
                            page.showMediaFolderGroups -> {
                                if (page.mediaFolderGroups.isEmpty()) {
                                    EmptyFolderView(stringResource(R.string.browser_no_files_category))
                                } else {
                                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(page.mediaFolderGroups, key = { it.folderPath }) { group ->
                                            MediaFolderGroupRow(group = group, onClick = { onOpenMediaFolder(group) })
                                        }
                                    }
                                }
                            }
                            page.items.isEmpty() -> {
                                EmptyFolderView(
                                    stringResource(
                                        if (searchQuery.isNotBlank() || searchFilter.isActive) R.string.browser_no_results else R.string.browser_empty_folder
                                    )
                                )
                            }
                            page.viewMode == ViewMode.GRID -> {
                                val remoteLoc = (destination as? ScreenDestination.RemoteBrowser)?.location
                                val remoteThumbLoader: (suspend (FileItem) -> android.graphics.Bitmap?)? =
                                    remember(remoteLoc?.id, remoteRepo) {
                                        if (remoteLoc != null && remoteRepo != null) {
                                            { item ->
                                                ThumbnailMemoryCache.getOrLoadRemoteImageThumbnail(
                                                    context,
                                                    remoteRepo,
                                                    remoteLoc,
                                                    item
                                                )
                                            }
                                        } else null
                                    }
                                Box(modifier = Modifier.fillMaxSize()) {
                                    val cols = page.gridColumns.coerceIn(2, 4)
                                    LazyVerticalGrid(
                                        state = gridState,
                                        columns = GridCells.Fixed(cols),
                                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 84.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        items(
                                            items = page.items,
                                            key = { it.path },
                                            contentType = { if (it.isDirectory) "dir" else it.category.name }
                                        ) { item ->
                                            FileGridItem(
                                                item = item,
                                                isSelected = item.path in selectedPaths,
                                                hideFilename = settings.hideGridFilename,
                                                showThumbnails = settings.showThumbnails,
                                                remoteLocationId = remoteLoc?.id,
                                                remoteThumbLoader = remoteThumbLoader,
                                                onClick = { onFileClick(item) },
                                                onLongClick = { onFileLongClick(item) },
                                                onToggleCheck = { onFileLongClick(item) }
                                            )
                                        }
                                    }
                                    CxGridFastScroller(
                                        gridState = gridState,
                                        items = page.items,
                                        columns = cols,
                                        sortField = settings.sortField
                                    )
                                }
                            }
                            else -> {
                                val remoteLoc = (destination as? ScreenDestination.RemoteBrowser)?.location
                                val remoteThumbLoader: (suspend (FileItem) -> android.graphics.Bitmap?)? =
                                    remember(remoteLoc?.id, remoteRepo) {
                                        if (remoteLoc != null && remoteRepo != null) {
                                            { item ->
                                                ThumbnailMemoryCache.getOrLoadRemoteImageThumbnail(
                                                    context,
                                                    remoteRepo,
                                                    remoteLoc,
                                                    item
                                                )
                                            }
                                        } else null
                                    }
                                Box(modifier = Modifier.fillMaxSize()) {
                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(bottom = 84.dp)
                                    ) {
                                        items(
                                            items = page.items,
                                            key = { it.path },
                                            contentType = { if (it.isDirectory) "dir" else it.category.name }
                                        ) { item ->
                                            FileListItem(
                                                item = item,
                                                isSelected = item.path in selectedPaths,
                                                compact = page.viewMode == ViewMode.COMPACT_LIST,
                                                showThumbnails = settings.showThumbnails,
                                                remoteLocationId = remoteLoc?.id,
                                                remoteThumbLoader = remoteThumbLoader,
                                                onClick = { onFileClick(item) },
                                                onLongClick = { onFileLongClick(item) },
                                                onToggleCheck = { onFileLongClick(item) }
                                            )
                                        }
                                    }
                                    CxListFastScroller(
                                        listState = listState,
                                        items = page.items,
                                        sortField = settings.sortField
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    if (showViewSortSheet) {
        CxViewSortBottomSheet(
            settings = settings,
            canApplyPerFolder = isLocal,
            hasFolderOverride = hasFolderViewOverride,
            onViewModeChange = onUpdateViewMode,
            onGridColumnsChange = onUpdateGridColumns,
            onHideGridFilenameChange = onUpdateHideGridFilename,
            onShowThumbnailsChange = onUpdateShowThumbnails,
            onSortChange = onUpdateSort,
            onShowHiddenChange = onUpdateShowHidden,
            onFoldersFirstChange = onUpdateFoldersFirst,
            onResetFolderOverride = onResetFolderViewOverride,
            onDismiss = { showViewSortSheet = false }
        )
    }

    if (showSearchFilterSheet) {
        CxSearchFilterSheet(
            current = searchFilter,
            onApply = { onUpdateSearch(searchQuery, isRecursiveSearch, it) },
            onDismiss = { showSearchFilterSheet = false }
        )
    }

    if (showOpenLocationsSheet) {
        CxOpenLocationsBottomSheet(
            currentDestination = destination,
            openLocations = openLocations,
            onSelect = onSwitchOpenLocation,
            onRemove = onRemoveOpenLocation,
            onDismiss = { showOpenLocationsSheet = false }
        )
    }

    val pathCopiedClipboardMsg = stringResource(R.string.browser_path_copied)
    if (showSelectionMoreSheet) {
        CxSelectionMoreBottomSheet(
            selectedItems = selectedFileItems,
            showOpenParent = destination is ScreenDestination.LibraryCategoryView || isSearchActive,
            isRemote = isRemote,
            onDownloadToDownloads = onDownloadRemoteSelected,
            onShare = onShare,
            onCompressAndShare = onCompressAndShare,
            onOpenWith = onOpenWith,
            onOpenAs = { openAsItem = it },
            onEditAsText = onEditAsText,
            onOpenParent = onOpenParentLocation,
            onCompress = { showCompressDialog = true },
            onExtractHere = { onExtractArchive(it, false) },
            onExtractSubfolder = { onExtractArchive(it, true) },
            onToggleHide = onToggleHideSelected,
            onBookmarkFolder = onBookmarkFolder,
            onCopyPath = { path ->
                clipboardManager.setText(AnnotatedString(path))
                onCopiedMessage(pathCopiedClipboardMsg)
            },
            onProperties = onFileProperties,
            onDismiss = { showSelectionMoreSheet = false },
            onAddToHomeScreen = { onAddToHomeScreen(it.path) }
        )
    }

    openAsItem?.let { item ->
        CxOpenAsDialog(
            item = item,
            onPickMime = { mime -> onOpenAs(item, mime) },
            onDismiss = { openAsItem = null }
        )
    }

    if (showNewFolderDialog) {
        InputNameDialog(
            title = stringResource(R.string.browser_new_folder),
            label = stringResource(R.string.browser_folder_name_hint),
            confirmText = stringResource(R.string.action_create),
            onConfirm = { onCreateFolder(it); showNewFolderDialog = false },
            onDismiss = { showNewFolderDialog = false }
        )
    }

    if (showNewFileDialog) {
        InputNameDialog(
            title = stringResource(R.string.browser_new_file),
            label = stringResource(R.string.browser_file_name_hint),
            initialValue = "notes.txt",
            confirmText = stringResource(R.string.action_create),
            onConfirm = { onCreateFile(it); showNewFileDialog = false },
            onDismiss = { showNewFileDialog = false }
        )
    }

    if (showSingleRenameDialog) {
        InputNameDialog(
            title = stringResource(R.string.action_rename),
            label = stringResource(R.string.browser_new_name_hint),
            initialValue = selectedFileItems.firstOrNull()?.name.orEmpty(),
            confirmText = stringResource(R.string.action_rename),
            onConfirm = { onRenameSingle(it); showSingleRenameDialog = false },
            onDismiss = { showSingleRenameDialog = false }
        )
    }

    if (showBatchRenameDialog) {
        CxBatchRenameDialog(
            items = selectedFileItems,
            onConfirm = { spec -> onBatchRename(spec); showBatchRenameDialog = false },
            onDismiss = { showBatchRenameDialog = false }
        )
    }

    if (showCompressDialog) {
        val defaultZip = selectedFileItems.firstOrNull()?.name?.substringBeforeLast('.') ?: "archive"
        CxCompressDialog(
            initialName = "$defaultZip.zip",
            onConfirm = { name, pass -> onCompress(name, pass); showCompressDialog = false },
            onDismiss = { showCompressDialog = false }
        )
    }

    if (showDeleteConfirm) {
        val totalSize = selectedFileItems.sumOf { it.size }
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.browser_delete_title, selectedPaths.size)) },
            text = {
                Text(
                    if (isRemote || !settings.useRecycleBin) {
                        stringResource(R.string.browser_delete_permanent_msg, selectedPaths.size, FileUtils.formatSize(totalSize))
                    } else {
                        stringResource(R.string.browser_delete_trash_msg, selectedPaths.size, FileUtils.formatSize(totalSize))
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    onDelete(isRemote || !settings.useRecycleBin)
                }) {
                    Text(
                        stringResource(
                            if (isRemote || !settings.useRecycleBin) R.string.action_delete else R.string.browser_move_to_trash
                        )
                    )
                }
            },
            dismissButton = {
                Row {
                    if (!isRemote && settings.useRecycleBin) {
                        TextButton(onClick = { showDeleteConfirm = false; onDelete(true) }) {
                            Text(stringResource(R.string.action_delete_permanently))
                        }
                    }
                    TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            }
        )
    }
}

@Composable
private fun EmptyFolderView(message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(56.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MediaFolderGroupRow(group: MediaFolderGroup, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CatFolderColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                val preview = group.previewItem
                if (preview != null && preview.category == FileCategory.IMAGE) {
                    AsyncImage(
                        model = preview.contentUri ?: File(preview.path),
                        contentDescription = group.folderName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CxIcons.CustomFolderGlyph(size = 42.dp)
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(group.folderName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.browser_group_files_info, group.items.size, FileUtils.formatSize(group.totalBytes)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
