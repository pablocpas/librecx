package org.librecx.explorer.ui.screens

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.ClipboardState
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.MediaFolderGroup
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.model.ViewMode
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.ui.components.CxBatchRenameDialog
import org.librecx.explorer.ui.components.CxCompressDialog
import org.librecx.explorer.ui.components.CxIcons
import org.librecx.explorer.ui.components.CxOpenAsDialog
import org.librecx.explorer.ui.components.CxOpenLocationsBottomSheet
import org.librecx.explorer.ui.components.CxPasteBottomBar
import org.librecx.explorer.ui.components.CxPathBar
import org.librecx.explorer.ui.components.CxSearchFilterSheet
import org.librecx.explorer.ui.components.CxSelectionMoreBottomSheet
import org.librecx.explorer.ui.components.CxViewSortBottomSheet
import org.librecx.explorer.ui.components.FileGridItem
import org.librecx.explorer.ui.components.FileListItem
import org.librecx.explorer.ui.components.InputNameDialog
import org.librecx.explorer.ui.components.SelectionActionBottomBar
import org.librecx.explorer.ui.state.ScreenDestination
import org.librecx.explorer.ui.theme.CatFolderColor
import java.io.File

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
    onDownloadRemoteSelected: () -> Unit = {}
) {
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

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
    val isLibraryRoot = destination is ScreenDestination.LibraryCategoryView && destination.folderPath == null
    val showMediaFolderGroups = isLibraryRoot && libraryGroupedByFolder && !isSearchActive
    val selectionMode = selectedPaths.isNotEmpty()

    val title = when (destination) {
        is ScreenDestination.LocalBrowser -> File(destination.path).name.ifBlank { "Almacenamiento" }
        is ScreenDestination.LibraryCategoryView -> destination.folderTitle ?: destination.category.title
        is ScreenDestination.SafBrowser -> destination.title
        is ScreenDestination.RemoteBrowser -> destination.location.name
        else -> "Explorador"
    }

    val filteredItems = remember(items, searchQuery, searchFilter, isRecursiveSearch) {
        items.filter { item ->
            val qMatch = searchQuery.isBlank() || isRecursiveSearch || item.name.contains(searchQuery.trim(), ignoreCase = true)
            val fMatch = !searchFilter.isActive || isRecursiveSearch || FileUtils.matchesSearchFilter(item, searchFilter)
            qMatch && fMatch
        }
    }

    val selectedFileItems = remember(items, selectedPaths) { items.filter { it.path in selectedPaths } }

    // Remember exact scroll position per directory path (instant CX-style Back navigation!)
    val pathKey = when (destination) {
        is ScreenDestination.LocalBrowser -> destination.path
        is ScreenDestination.LibraryCategoryView -> "${destination.category.name}:${destination.folderPath}"
        is ScreenDestination.SafBrowser -> destination.treeUri
        is ScreenDestination.RemoteBrowser -> "${destination.location.id}:${destination.currentPath}"
        else -> "browser"
    }
    val scrollMemory = remember { HashMap<String, Pair<Int, Int>>() }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    DisposableEffect(pathKey) {
        onDispose {
            scrollMemory[pathKey] = if (settings.viewMode == ViewMode.GRID) {
                gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
            } else {
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            }
        }
    }
    LaunchedEffect(pathKey) {
        val saved = scrollMemory[pathKey]
        if (saved != null) {
            listState.scrollToItem(saved.first, saved.second)
            gridState.scrollToItem(saved.first, saved.second)
        } else {
            listState.scrollToItem(0, 0)
            gridState.scrollToItem(0, 0)
        }
    }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("${selectedPaths.size} / ${filteredItems.size}") },
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancelar selección")
                        }
                    },
                    actions = {
                        IconButton(onClick = onSelectAll) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Seleccionar todo")
                        }
                        IconButton(onClick = onSelectRange) {
                            Icon(Icons.Rounded.LinearScale, contentDescription = "Seleccionar rango")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = if (showMediaFolderGroups) "${mediaFolderGroups.size} carpetas" else "${filteredItems.size} elementos",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                        }
                    },
                    actions = {
                        if (openLocations.size > 1) {
                            IconButton(onClick = { showOpenLocationsSheet = true }) {
                                Icon(Icons.Rounded.Layers, contentDescription = "Carpetas abiertas")
                            }
                        }
                        IconButton(onClick = { onSetSearchActive(!isSearchActive) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Buscar")
                        }
                        IconButton(onClick = { showViewSortSheet = true }) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Vista y ordenación")
                        }
                        Box {
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Más")
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                if (isLocal || isRemote) {
                                    DropdownMenuItem(
                                        text = { Text("Nueva carpeta") },
                                        leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                                        onClick = { showOverflowMenu = false; showNewFolderDialog = true }
                                    )
                                }
                                if (isLocal) {
                                    DropdownMenuItem(
                                        text = { Text("Nuevo archivo") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, null) },
                                        onClick = { showOverflowMenu = false; showNewFileDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (isBookmarked) "Quitar de favoritos" else "Añadir a favoritos") },
                                        leadingIcon = { Icon(if (isBookmarked) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd, null) },
                                        onClick = { showOverflowMenu = false; onToggleBookmarkCurrent() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Analizar esta carpeta") },
                                        leadingIcon = { Icon(Icons.Rounded.Analytics, null) },
                                        onClick = { showOverflowMenu = false; onAnalyzeCurrentFolder(destination.path) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Propiedades de carpeta") },
                                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                        onClick = { showOverflowMenu = false; onCurrentFolderProperties() }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Actualizar") },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                    onClick = { showOverflowMenu = false; onRefresh() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ajustes") },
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
                if (clipboard != null && !selectionMode && (isLocal || isRemote)) {
                    CxPasteBottomBar(
                        clipboard = clipboard,
                        canCreateFolder = true,
                        onPaste = onPaste,
                        onNewFolder = { showNewFolderDialog = true },
                        onCancel = onCancelClipboard
                    )
                }
                SelectionActionBottomBar(
                    visible = selectionMode,
                    isRemote = isRemote,
                    onCopy = onCopy,
                    onMove = onMove,
                    onRename = {
                        when {
                            isRemote && selectedPaths.size > 1 -> onCopiedMessage("Selecciona 1 elemento para renombrar en red")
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
            if (!selectionMode && clipboard == null && (isLocal || isRemote)) {
                Box {
                    FloatingActionButton(
                        onClick = {
                            if (isRemote) showNewFolderDialog = true else showCreateFabMenu = true
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Nuevo")
                    }
                    DropdownMenu(expanded = showCreateFabMenu, onDismissRequest = { showCreateFabMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Nueva carpeta") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = { showCreateFabMenu = false; showNewFolderDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Nuevo archivo") },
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
                        placeholder = { Text("Buscar archivos...") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = {
                            Row {
                                IconButton(onClick = { showSearchFilterSheet = true }) {
                                    Icon(
                                        Icons.Rounded.FilterList,
                                        contentDescription = "Filtros",
                                        tint = if (searchFilter.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onSetSearchActive(false) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Cerrar búsqueda")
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
                                label = { Text("Todas las subcarpetas") }
                            )
                        }
                        FilterChip(
                            selected = searchFilter.isActive,
                            onClick = { showSearchFilterSheet = true },
                            label = { Text(if (searchFilter.isActive) "Filtros activos" else "Filtrar") }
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
                        label = { Text("Por carpetas (${mediaFolderGroups.size})") }
                    )
                    FilterChip(
                        selected = !libraryGroupedByFolder,
                        onClick = { onToggleLibraryGrouping(false) },
                        label = { Text("Todos (${items.size})") }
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

            when {
                isLoading && filteredItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                error != null -> {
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
                                    text = error,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Button(onClick = onRefresh) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Reintentar")
                                }
                            }
                        }
                    }
                }
                showMediaFolderGroups -> {
                    if (mediaFolderGroups.isEmpty()) {
                        EmptyFolderView("No se encontraron archivos en esta categoría")
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(mediaFolderGroups, key = { it.folderPath }) { group ->
                                MediaFolderGroupRow(group = group, onClick = { onOpenMediaFolder(group) })
                            }
                        }
                    }
                }
                filteredItems.isEmpty() -> {
                    EmptyFolderView(if (searchQuery.isNotBlank() || searchFilter.isActive) "Sin resultados" else "Carpeta vacía")
                }
                settings.viewMode == ViewMode.GRID -> {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(settings.gridColumns.coerceIn(2, 4)),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 84.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items = filteredItems,
                            key = { it.path },
                            contentType = { if (it.isDirectory) "dir" else it.category.name }
                        ) { item ->
                            FileGridItem(
                                item = item,
                                isSelected = item.path in selectedPaths,
                                hideFilename = settings.hideGridFilename,
                                showThumbnails = settings.showThumbnails,
                                onClick = { onFileClick(item) },
                                onLongClick = { onFileLongClick(item) },
                                onToggleCheck = { onFileLongClick(item) }
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(
                            items = filteredItems,
                            key = { it.path },
                            contentType = { if (it.isDirectory) "dir" else it.category.name }
                        ) { item ->
                            FileListItem(
                                item = item,
                                isSelected = item.path in selectedPaths,
                                compact = settings.viewMode == ViewMode.COMPACT_LIST,
                                showThumbnails = settings.showThumbnails,
                                onClick = { onFileClick(item) },
                                onLongClick = { onFileLongClick(item) },
                                onToggleCheck = { onFileLongClick(item) }
                            )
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
                onCopiedMessage("Ruta copiada al portapapeles")
            },
            onProperties = onFileProperties,
            onDismiss = { showSelectionMoreSheet = false }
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
            title = "Nueva carpeta",
            label = "Nombre de la carpeta",
            confirmText = "Crear",
            onConfirm = { onCreateFolder(it); showNewFolderDialog = false },
            onDismiss = { showNewFolderDialog = false }
        )
    }

    if (showNewFileDialog) {
        InputNameDialog(
            title = "Nuevo archivo",
            label = "Nombre (ej. notas.txt)",
            initialValue = "notas.txt",
            confirmText = "Crear",
            onConfirm = { onCreateFile(it); showNewFileDialog = false },
            onDismiss = { showNewFileDialog = false }
        )
    }

    if (showSingleRenameDialog) {
        InputNameDialog(
            title = "Renombrar",
            label = "Nuevo nombre",
            initialValue = selectedFileItems.firstOrNull()?.name.orEmpty(),
            confirmText = "Renombrar",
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
        val defaultZip = selectedFileItems.firstOrNull()?.name?.substringBeforeLast('.') ?: "archivo"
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
            title = { Text("Eliminar ${selectedPaths.size} elemento(s)") },
            text = {
                Text(
                    if (isRemote || !settings.useRecycleBin) {
                        "Se eliminarán permanentemente ${selectedPaths.size} elemento(s) (${FileUtils.formatSize(totalSize)})."
                    } else {
                        "Mover ${selectedPaths.size} elemento(s) (${FileUtils.formatSize(totalSize)}) a la papelera de LibreCX."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    onDelete(isRemote || !settings.useRecycleBin)
                }) {
                    Text(if (isRemote || !settings.useRecycleBin) "Eliminar" else "A la papelera")
                }
            },
            dismissButton = {
                Row {
                    if (!isRemote && settings.useRecycleBin) {
                        TextButton(onClick = { showDeleteConfirm = false; onDelete(true) }) {
                            Text("Borrar definitivo")
                        }
                    }
                    TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancelar") }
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
                    "${group.items.size} archivos · ${FileUtils.formatSize(group.totalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
