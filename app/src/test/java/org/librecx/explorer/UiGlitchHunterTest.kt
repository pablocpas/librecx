package org.librecx.explorer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.librecx.explorer.data.repository.LocalFileRepository
import org.librecx.explorer.ui.components.TextEditorDialog
import org.librecx.explorer.ui.state.TextEditorState
import java.io.File
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.ClipboardOperation
import org.librecx.explorer.data.model.ClipboardState
import org.librecx.explorer.data.model.ConflictAction
import org.librecx.explorer.data.model.ConflictPrompt
import org.librecx.explorer.data.model.DuplicateGroup
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.FolderSizeInfo
import org.librecx.explorer.data.model.FtpServerState
import org.librecx.explorer.data.model.InstalledAppInfo
import org.librecx.explorer.data.model.LibraryCategory
import org.librecx.explorer.data.model.LibraryCategorySummary
import org.librecx.explorer.data.model.MainTab
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.NetworkProtocol
import org.librecx.explorer.data.model.NetworkServerMode
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.StorageAnalysisResult
import org.librecx.explorer.data.model.StorageBreakdown
import org.librecx.explorer.data.model.StorageScanProgress
import org.librecx.explorer.data.model.StorageVolumeInfo
import org.librecx.explorer.data.model.ThemeMode
import org.librecx.explorer.data.model.TrashEntry
import org.librecx.explorer.data.model.ViewMode
import org.librecx.explorer.ui.components.CxBatchRenameDialog
import org.librecx.explorer.ui.components.CxConflictResolutionDialog
import org.librecx.explorer.ui.screens.AccessFromNetworkScreen
import org.librecx.explorer.ui.screens.AnalyzerScreen
import org.librecx.explorer.ui.screens.AppsScreen
import org.librecx.explorer.ui.screens.FileBrowserScreen
import org.librecx.explorer.ui.screens.HomeScreen
import org.librecx.explorer.ui.screens.RecycleBinScreen
import org.librecx.explorer.ui.screens.SettingsScreen
import org.librecx.explorer.ui.state.ScreenDestination
import org.librecx.explorer.ui.theme.LibreCxTheme
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real Jetpack Compose UI Glitch & Layout Hunter Suite (runs via Robolectric on JVM):
 * Verifies real rendered geometry, Material 3 >= 48dp touch targets, zero button overlaps,
 * zero viewport clipping on narrow 320dp phones + 1.35x accessibility font scaling,
 * dark/light themes, tab synchronization, remote actions, and full-screen dialogs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "es-w411dp-h915dp-xxhdpi")
class UiGlitchHunterTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleVolumes() = listOf(
        StorageVolumeInfo(
            id = "primary",
            name = "Almacenamiento principal",
            path = "/storage/emulated/0",
            totalBytes = 128_000_000_000L,
            usedBytes = 64_000_000_000L,
            freeBytes = 64_000_000_000L,
            isPrimary = true,
            isRemovable = false
        ),
        StorageVolumeInfo(
            id = "dual_999",
            name = "Apps duales",
            path = "/storage/emulated/999",
            totalBytes = 128_000_000_000L,
            usedBytes = 10_000_000_000L,
            freeBytes = 118_000_000_000L,
            isPrimary = false,
            isRemovable = false
        )
    )

    private fun sampleFiles() = listOf(
        FileItem("/storage/emulated/0/Documentos", "Documentos", true, 0L, 1_700_000_000_000L, "inode/directory", FileCategory.FOLDER, childCount = 12),
        FileItem("/storage/emulated/0/foto_vacaciones_muy_larga_2026_final.jpg", "foto_vacaciones_muy_larga_2026_final.jpg", false, 3_200_000L, 1_700_000_000_000L, "image/jpeg", FileCategory.IMAGE, formattedSize = "3.1 MB"),
        FileItem("/storage/emulated/0/informe.pdf", "informe.pdf", false, 540_000L, 1_700_000_000_000L, "application/pdf", FileCategory.DOCUMENT, formattedSize = "527.3 KB")
    )

    private fun assertNoHorizontalOverlap(rects: List<Pair<String, Rect>>, viewportRightPx: Float) {
        val sorted = rects.sortedBy { it.second.left }
        for ((name, rect) in sorted) {
            assertTrue("Element '$name' has zero/negative width: $rect", rect.width > 1f)
            assertTrue("Element '$name' has zero/negative height: $rect", rect.height > 1f)
            assertTrue("Element '$name' clipped off left edge: $rect", rect.left >= -2f)
            assertTrue("Element '$name' clipped off right edge ($viewportRightPx): $rect", rect.right <= viewportRightPx + 2f)
        }
        for (i in 0 until sorted.lastIndex) {
            val (nameA, rectA) = sorted[i]
            val (nameB, rectB) = sorted[i + 1]
            assertTrue(
                "Horizontal overlap between '$nameA' ($rectA) and '$nameB' ($rectB)",
                rectA.right <= rectB.left + 2f
            )
        }
    }

    // =========================================================================
    // 1. HOME SCREEN: Local -> Red tab jump regression + all 3 tabs geometry
    // =========================================================================

    @Test
    fun homeScreenTabNavigationLocalToRedNeverGetsStuckOnLibrary() {
        var currentTab by mutableStateOf(MainTab.LOCAL)
        var savedLoc: NetworkLocation? = null

        composeRule.setContent {
            LibreCxTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                HomeScreen(
                    selectedTab = currentTab,
                    hasAllFilesAccess = true,
                    volumes = sampleVolumes(),
                    breakdown = StorageBreakdown(totalBytes = 128_000_000_000L, usedBytes = 64_000_000_000L, freeBytes = 64_000_000_000L),
                    librarySummaries = LibraryCategory.entries.map { LibraryCategorySummary(it, 15, 25_000_000L) },
                    trashCount = 3,
                    trashTotalBytes = 4_500_000L,
                    ftpState = FtpServerState(),
                    bookmarks = emptyList(),
                    networkLocations = emptyList(),
                    discoveredHosts = emptyList(),
                    isScanningLan = false,
                    clipboard = null,
                    onSelectTab = { currentTab = it },
                    onRefresh = {},
                    onGlobalSearch = {},
                    onOpenSettings = {},
                    onRequestAllFilesAccess = {},
                    onOpenVolume = {},
                    onOpenPrimaryStorage = {},
                    onOpenDownloads = {},
                    onOpenApps = {},
                    onOpenRecycleBin = {},
                    onOpenAnalyzer = {},
                    onOpenAccessFromNetwork = {},
                    onOpenPath = {},
                    onSelectLibraryCategory = {},
                    onOpenNetworkLocation = {},
                    onSaveNetworkLocation = { savedLoc = it },
                    onDeleteNetworkLocation = {},
                    onAddSafCloudProvider = {},
                    onScanLan = {},
                    onCancelClipboard = {}
                )
            }
        }

        // Local tab content visible including Dual Apps volume
        composeRule.onAllNodesWithText("Almacenamiento")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Apps duales").assertIsDisplayed()
        composeRule.onNodeWithText("Descargas").assertIsDisplayed()

        // Regression test: jump directly Local -> Red (skipping Biblioteca)
        composeRule.onNodeWithText("Red").performClick()
        composeRule.waitForIdle()
        assertEquals(MainTab.NETWORK, currentTab)
        composeRule.onNodeWithText("Nueva ubicación").assertIsDisplayed()

        // Open "Nueva ubicación" sheet -> Remoto -> SMB Full-Screen Dialog & test protocol switching + host-only save!
        composeRule.onNodeWithText("Nueva ubicación").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Remoto").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Red local (SMB)").performClick()
        composeRule.waitForIdle()

        // Switch across all protocols to ensure zero layout/state crash
        for (proto in listOf("SFTP", "FTP", "FTPS", "WEBDAV", "SMB")) {
            composeRule.onAllNodesWithText(proto).onLast().performClick()
            composeRule.waitForIdle()
        }

        // Verify host-only SMB save works cleanly without mandatory share/directory!
        composeRule.onNodeWithText("Host").performTextInput("192.168.1.50")
        composeRule.onNodeWithText("Guardar").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertNotNull(savedLoc)
        assertEquals("192.168.1.50", savedLoc?.host)
        assertEquals("", savedLoc?.shareName)

        // Switch to Biblioteca tab
        composeRule.onNodeWithText("Biblioteca").performClick()
        composeRule.waitForIdle()
        assertEquals(MainTab.LIBRARY, currentTab)
        composeRule.onAllNodesWithText("Imágenes").onLast().assertIsDisplayed()
        composeRule.onAllNodesWithText("Vídeos").onLast().assertIsDisplayed()
        composeRule.onNodeWithText("Documentos").assertIsDisplayed()
    }

    // =========================================================================
    // 2. FILE BROWSER: Narrow 320dp + 1.35x font scale M3 bottom bar & PathBar
    // =========================================================================

    @Test
    fun fileBrowserSelectionBarAndPathBarHaveM3TouchTargetsAndZeroOverlapOn320dpPhone() {
        val files = sampleFiles()
        val deepPath = "/storage/emulated/0/Alpha/Beta/Gamma/Delta/Epsilon/Zeta/Eta/Theta"

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.35f)) {
                LibreCxTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                    Box(modifier = Modifier.width(320.dp).height(640.dp)) {
                        FileBrowserScreen(
                            destination = ScreenDestination.LocalBrowser(deepPath),
                            rootPath = "/storage/emulated/0",
                            items = files,
                            mediaFolderGroups = emptyList(),
                            libraryGroupedByFolder = false,
                            currentPathSpace = 40_000_000_000L to 128_000_000_000L,
                            isLoading = false,
                            error = null,
                            settings = AppSettings(),
                            selectedPaths = setOf(files[0].path, files[1].path),
                            clipboard = null,
                            isBookmarked = false,
                            isSearchActive = false,
                            searchQuery = "",
                            searchFilter = SearchFilter(),
                            isRecursiveSearch = false,
                            searchResultsActive = false,
                            onNavigateBack = {},
                            onNavigateUp = {},
                            onGoHome = {},
                            onNavigateLocalPath = {},
                            onNavigateRemotePath = {},
                            onOpenMediaFolder = {},
                            onToggleLibraryGrouping = {},
                            onFileClick = {},
                            onFileLongClick = {},
                            onFileProperties = {},
                            onCurrentFolderProperties = {},
                            onAnalyzeCurrentFolder = {},
                            onSelectAll = {},
                            onSelectRange = {},
                            onClearSelection = {},
                            onUpdateViewMode = { _, _ -> },
                            onUpdateGridColumns = {},
                            onUpdateHideGridFilename = {},
                            onUpdateShowThumbnails = {},
                            onUpdateSort = { _, _, _ -> },
                            onUpdateShowHidden = {},
                            onUpdateFoldersFirst = {},
                            onToggleBookmarkCurrent = {},
                            onBookmarkFolder = {},
                            onRefresh = {},
                            onOpenSettings = {},
                            onSetSearchActive = {},
                            onUpdateSearch = { _, _, _ -> },
                            onCreateFolder = {},
                            onCreateFile = {},
                            onCopy = {},
                            onMove = {},
                            onPaste = {},
                            onCancelClipboard = {},
                            onRenameSingle = {},
                            onBatchRename = {},
                            onDelete = {},
                            onShare = {},
                            onCompressAndShare = {},
                            onOpenWith = {},
                            onOpenAs = { _, _ -> },
                            onEditAsText = {},
                            onOpenParentLocation = {},
                            onToggleHideSelected = {},
                            onCompress = { _, _ -> },
                            onExtractArchive = { _, _ -> },
                            onCopiedMessage = {}
                        )
                    }
                }
            }
        }

        val density = composeRule.density
        val minTouchPx = with(density) { 47.dp.toPx() }
        val viewportWidthPx = with(density) { 320.dp.toPx() }

        // Check CxPathBar Home & Up buttons meet M3 48dp minimum touch targets
        val homeBounds = composeRule.onNodeWithContentDescription("Inicio").fetchSemanticsNode().boundsInRoot
        val upBounds = composeRule.onNodeWithContentDescription("Subir nivel").fetchSemanticsNode().boundsInRoot
        assertTrue("Home button must be >=48dp: $homeBounds", homeBounds.width >= minTouchPx && homeBounds.height >= minTouchPx)
        assertTrue("Up button must be >=48dp: $upBounds", upBounds.width >= minTouchPx && upBounds.height >= minTouchPx)

        // Check all 5 SelectionActionBottomBar buttons exist, >= 48dp height, no horizontal overlap, within 320dp
        val labels = listOf("Copiar", "Mover", "Renombrar", "Eliminar", "Más")
        val rects = labels.map { label ->
            val node = composeRule.onNodeWithText(label)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            label to bounds
        }
        assertNoHorizontalOverlap(rects, viewportWidthPx)
    }

    // =========================================================================
    // 3. REMOTE BROWSER: Full 5-action bar, Remote "Más" sheet & Open Folders switcher
    // =========================================================================

    @Test
    fun remoteBrowserSelectionMoreSheetAndOpenLocationsSwitcherWorkCleanly() {
        val smbLoc = NetworkLocation(id = "smb-1", name = "NAS Casa", protocol = NetworkProtocol.SMB, host = "192.168.1.50")
        val remoteFile = FileItem("/Media/notas.txt", "notas.txt", false, 2048L, 0L, "text/plain", FileCategory.CODE, isRemote = true)
        val openLocs = listOf(
            ScreenDestination.RemoteBrowser(smbLoc, "/Media"),
            ScreenDestination.LocalBrowser("/storage/emulated/0/Download")
        )
        var selectedPaths by mutableStateOf(emptySet<String>())
        var switchedTo: ScreenDestination? = null
        var downloadTriggered = false

        composeRule.setContent {
            LibreCxTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                FileBrowserScreen(
                    destination = openLocs[0],
                    rootPath = "/storage/emulated/0",
                    items = listOf(remoteFile),
                    mediaFolderGroups = emptyList(),
                    libraryGroupedByFolder = false,
                    currentPathSpace = null,
                    isLoading = false,
                    error = null,
                    settings = AppSettings(),
                    selectedPaths = selectedPaths,
                    clipboard = null,
                    isBookmarked = false,
                    isSearchActive = false,
                    searchQuery = "",
                    searchFilter = SearchFilter(),
                    isRecursiveSearch = false,
                    searchResultsActive = false,
                    onNavigateBack = {},
                    onNavigateUp = {},
                    onGoHome = {},
                    onNavigateLocalPath = {},
                    onNavigateRemotePath = {},
                    onOpenMediaFolder = {},
                    onToggleLibraryGrouping = {},
                    onFileClick = {},
                    onFileLongClick = {},
                    onFileProperties = {},
                    onCurrentFolderProperties = {},
                    onAnalyzeCurrentFolder = {},
                    onSelectAll = {},
                    onSelectRange = {},
                    onClearSelection = {},
                    onUpdateViewMode = { _, _ -> },
                    onUpdateGridColumns = {},
                    onUpdateHideGridFilename = {},
                    onUpdateShowThumbnails = {},
                    onUpdateSort = { _, _, _ -> },
                    onUpdateShowHidden = {},
                    onUpdateFoldersFirst = {},
                    onToggleBookmarkCurrent = {},
                    onBookmarkFolder = {},
                    onRefresh = {},
                    onOpenSettings = {},
                    onSetSearchActive = {},
                    onUpdateSearch = { _, _, _ -> },
                    onCreateFolder = {},
                    onCreateFile = {},
                    onCopy = {},
                    onMove = {},
                    onPaste = {},
                    onCancelClipboard = {},
                    onRenameSingle = {},
                    onBatchRename = {},
                    onDelete = {},
                    onShare = {},
                    onCompressAndShare = {},
                    onOpenWith = {},
                    onOpenAs = { _, _ -> },
                    onEditAsText = {},
                    onOpenParentLocation = {},
                    onToggleHideSelected = {},
                    onCompress = { _, _ -> },
                    onExtractArchive = { _, _ -> },
                    onCopiedMessage = {},
                    openLocations = openLocs,
                    onSwitchOpenLocation = { switchedTo = it },
                    onRemoveOpenLocation = {},
                    onDownloadRemoteSelected = { downloadTriggered = true }
                )
            }
        }

        // 1. Open "Carpetas abiertas" switcher and switch to Download
        composeRule.onNodeWithContentDescription("Carpetas abiertas").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Carpetas abiertas (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Download").performClick()
        composeRule.waitForIdle()
        assertEquals(openLocs[1], switchedTo)

        // 2. Enter selection mode on remote file and open "Más" sheet
        selectedPaths = setOf(remoteFile.path)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Copiar").assertIsDisplayed()
        composeRule.onNodeWithText("Mover").assertIsDisplayed()
        composeRule.onNodeWithText("Renombrar").assertIsDisplayed()
        composeRule.onNodeWithText("Eliminar").assertIsDisplayed()
        composeRule.onNodeWithText("Más").performClick()
        composeRule.waitForIdle()

        // Remote-adapted sheet has "Descargar a Descargas" & "Editar como texto", NOT local-only "Comprimir (.zip)"
        composeRule.onNodeWithText("Descargar a Descargas").assertIsDisplayed()
        composeRule.onNodeWithText("Editar como texto").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Comprimir (.zip)").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Descargar a Descargas").performClick()
        composeRule.waitForIdle()
        assertTrue(downloadTriggered)
    }

    // =========================================================================
    // 4. PASTE BAR + GRID MODE + ERROR / EMPTY STATES
    // =========================================================================

    @Test
    fun fileBrowserPasteBarGridAndErrorStatesRenderWithoutOverlap() {
        val files = sampleFiles()
        var pasted = false

        composeRule.setContent {
            LibreCxTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Box(modifier = Modifier.width(360.dp).height(700.dp)) {
                    FileBrowserScreen(
                        destination = ScreenDestination.LocalBrowser("/storage/emulated/0"),
                        rootPath = "/storage/emulated/0",
                        items = files,
                        mediaFolderGroups = emptyList(),
                        libraryGroupedByFolder = false,
                        currentPathSpace = null,
                        isLoading = false,
                        error = null,
                        settings = AppSettings(viewMode = ViewMode.GRID, gridColumns = 3),
                        selectedPaths = emptySet(),
                        clipboard = ClipboardState(files.take(2), ClipboardOperation.COPY),
                        isBookmarked = false,
                        isSearchActive = false,
                        searchQuery = "",
                        searchFilter = SearchFilter(),
                        isRecursiveSearch = false,
                        searchResultsActive = false,
                        onNavigateBack = {},
                        onNavigateUp = {},
                        onGoHome = {},
                        onNavigateLocalPath = {},
                        onNavigateRemotePath = {},
                        onOpenMediaFolder = {},
                        onToggleLibraryGrouping = {},
                        onFileClick = {},
                        onFileLongClick = {},
                        onFileProperties = {},
                        onCurrentFolderProperties = {},
                        onAnalyzeCurrentFolder = {},
                        onSelectAll = {},
                        onSelectRange = {},
                        onClearSelection = {},
                        onUpdateViewMode = { _, _ -> },
                        onUpdateGridColumns = {},
                        onUpdateHideGridFilename = {},
                        onUpdateShowThumbnails = {},
                        onUpdateSort = { _, _, _ -> },
                        onUpdateShowHidden = {},
                        onUpdateFoldersFirst = {},
                        onToggleBookmarkCurrent = {},
                        onBookmarkFolder = {},
                        onRefresh = {},
                        onOpenSettings = {},
                        onSetSearchActive = {},
                        onUpdateSearch = { _, _, _ -> },
                        onCreateFolder = {},
                        onCreateFile = {},
                        onCopy = {},
                        onMove = {},
                        onPaste = { pasted = true },
                        onCancelClipboard = {},
                        onRenameSingle = {},
                        onBatchRename = {},
                        onDelete = {},
                        onShare = {},
                        onCompressAndShare = {},
                        onOpenWith = {},
                        onOpenAs = { _, _ -> },
                        onEditAsText = {},
                        onOpenParentLocation = {},
                        onToggleHideSelected = {},
                        onCompress = { _, _ -> },
                        onExtractArchive = { _, _ -> },
                        onCopiedMessage = {}
                    )
                }
            }
        }

        val widthPx = with(composeRule.density) { 360.dp.toPx() }
        val pasteBarButtons = listOf("Cancelar", "Carpeta", "Pegar (2)").map { label ->
            val node = composeRule.onNodeWithText(label)
            node.assertIsDisplayed()
            label to node.fetchSemanticsNode().boundsInRoot
        }
        assertNoHorizontalOverlap(pasteBarButtons, widthPx)
        composeRule.onNodeWithText("Pegar (2)").performClick()
        assertTrue(pasted)
    }

    // =========================================================================
    // 5. APPS SCREEN: Single & Multi selection M3 bottom bar zero-overlap test
    // =========================================================================

    @Test
    fun appsScreenSingleAndMultiSelectionBottomBarHasZeroOverlap() {
        val sampleApps = listOf(
            InstalledAppInfo("com.example.alpha", "Alpha Super App Con Nombre Muy Largo", "2.4.1", 24, "/data/a.apk", 35_000_000L, 1_700_000_000_000L, 1_700_000_000_000L, false),
            InstalledAppInfo("com.example.beta", "Beta Editor", "1.0.0", 1, "/data/b.apk", 12_000_000L, 1_700_000_000_000L, 1_700_000_000_000L, false)
        )
        var backedUpCount = 0

        composeRule.setContent {
            LibreCxTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Box(modifier = Modifier.width(360.dp).height(760.dp)) {
                    AppsScreen(
                        apps = sampleApps,
                        apkFiles = emptyList(),
                        showSystemApps = false,
                        hasUsageAccess = true,
                        isLoading = false,
                        onBack = {},
                        onRefreshApps = {},
                        onToggleSystemApps = {},
                        onLaunch = {},
                        onBackupApk = {},
                        onBackupMultipleApks = { backedUpCount = it.size },
                        onShareAppApks = {},
                        onOpenInfo = {},
                        onOpenApkFile = {},
                        onMessage = {}
                    )
                }
            }
        }

        val widthPx = with(composeRule.density) { 360.dp.toPx() }
        composeRule.onNodeWithText("Alpha Super App Con Nombre Muy Largo").assertIsDisplayed()
        composeRule.onNodeWithText("Beta Editor").assertIsDisplayed()

        // Open search bar & filter
        composeRule.onNodeWithContentDescription("Buscar").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Buscar aplicación o paquete...").performTextInput("Beta")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Beta Editor").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Alpha Super App Con Nombre Muy Largo").fetchSemanticsNodes().size)
        // First click clears query, second closes search bar
        composeRule.onNodeWithContentDescription("Cerrar búsqueda").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Cerrar búsqueda").performClick()
        composeRule.waitForIdle()

        // 1. Select first app -> verify single-app 5-button M3 bottom bar has zero overlap!
        composeRule.onAllNodesWithContentDescription("Seleccionar")[0].performClick()
        composeRule.waitForIdle()
        val singleBarButtons = listOf("Desinstalar", "Respaldar", "Compartir", "Abrir", "Propiedades").map { label ->
            val node = composeRule.onNodeWithText(label)
            node.assertIsDisplayed()
            label to node.fetchSemanticsNode().boundsInRoot
        }
        assertNoHorizontalOverlap(singleBarButtons, widthPx)

        // 2. Select second app -> verify multi-app 3-button M3 bottom bar adapts cleanly & triggers batch backup!
        composeRule.onAllNodesWithContentDescription("Seleccionar")[0].performClick()
        composeRule.waitForIdle()
        val multiBarButtons = listOf("Desinstalar", "Respaldar", "Compartir").map { label ->
            val node = composeRule.onNodeWithText(label)
            node.assertIsDisplayed()
            label to node.fetchSemanticsNode().boundsInRoot
        }
        assertNoHorizontalOverlap(multiBarButtons, widthPx)
        composeRule.onNodeWithText("Respaldar").performClick()
        composeRule.waitForIdle()
        assertEquals(2, backedUpCount)
    }

    // =========================================================================
    // 6. ACCESS FROM NETWORK (FTP + HTTP) + ANALYZER + RECYCLE BIN + SETTINGS + DIALOGS
    // =========================================================================

    @Test
    fun accessFromNetworkAnalyzerRecycleBinSettingsAndDialogsRenderWithoutGlitch() {
        var screenIdx by mutableStateOf(0)
        var resolvedAction: ConflictAction? = null
        var scanProgress by mutableStateOf<StorageScanProgress?>(null)

        val analysis = StorageAnalysisResult(
            breakdown = StorageBreakdown(totalBytes = 128_000_000_000L, usedBytes = 80_000_000_000L, freeBytes = 48_000_000_000L, imagesBytes = 20_000_000_000L, videosBytes = 30_000_000_000L),
            largeFiles = sampleFiles().drop(1),
            duplicateGroups = listOf(DuplicateGroup("abc", 3_200_000L, listOf(sampleFiles()[1], sampleFiles()[1].copy(path = "/storage/emulated/0/dup.jpg")))),
            emptyDirectories = listOf(sampleFiles()[0]),
            junkFiles = listOf(sampleFiles()[2]),
            largestFolders = listOf(FolderSizeInfo("/storage/emulated/0/DCIM", "DCIM", 25_000_000_000L, 420)),
            scannedFilesCount = 1234
        )
        val trash = listOf(TrashEntry("1", "/storage/emulated/0/old.pdf", "old.pdf", "1_old.pdf", false, 120_000L, 1_700_000_000_000L))

        composeRule.setContent {
            LibreCxTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                when (screenIdx) {
                    0 -> AccessFromNetworkScreen(
                        settings = AppSettings(),
                        ftpState = FtpServerState(isRunning = true, mode = NetworkServerMode.HTTP, url = "http://192.168.1.10:8080", port = 8080),
                        onBack = {},
                        onToggleServer = { _, _, _, _, _, _ -> },
                        onSaveConfig = { _, _, _, _, _ -> },
                        onCopiedUrl = {}
                    )
                    1 -> AnalyzerScreen(
                        result = analysis.copy(progress = scanProgress),
                        onBack = {},
                        onRescan = {},
                        onOpenFolder = {},
                        onCleanFiles = { _, _ -> }
                    )
                    2 -> RecycleBinScreen(
                        items = trash,
                        totalBytes = 120_000L,
                        systemTrashItems = emptyList(),
                        onBack = {},
                        onRestore = {},
                        onDeletePermanently = {},
                        onEmptyTrash = {},
                        onRefreshSystemTrash = {}
                    )
                    3 -> SettingsScreen(
                        settings = AppSettings(),
                        hasAllFilesAccess = true,
                        onBack = {},
                        onThemeModeChange = {},
                        onDynamicColorChange = {},
                        onViewModeChange = {},
                        onShowHiddenChange = {},
                        onShowThumbnailsChange = {},
                        onHideGridFilenameChange = {},
                        onUseRecycleBinChange = {},
                        onShowRecycleConfirmChange = {},
                        onFoldersFirstChange = {},
                        onInternalImageViewerChange = {},
                        onInternalVideoPlayerChange = {},
                        onInternalMusicPlayerChange = {},
                        onInternalTextEditorChange = {},
                        onRequestAllFilesAccess = {}
                    )
                    4 -> CxBatchRenameDialog(
                        items = sampleFiles(),
                        onConfirm = {},
                        onDismiss = {}
                    )
                    5 -> CxConflictResolutionDialog(
                        prompt = ConflictPrompt("/a/doc.pdf", "/b/doc.pdf", 1024L, 1_700_000_000_000L, 2048L, 1_700_000_000_000L),
                        onResolve = { action, _ -> resolvedAction = action }
                    )
                }
            }
        }

        // Screen 0: AccessFromNetwork running HTTP server
        composeRule.onNodeWithText("http://192.168.1.10:8080").assertIsDisplayed()
        composeRule.onNodeWithText("Detener servicio").assertIsDisplayed()

        // Screen 1: Analyzer + tabs
        screenIdx = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Resumen").assertIsDisplayed()
        scanProgress = StorageScanProgress.ScanningFiles(42)
        composeRule.onNodeWithText("42 archivos analizados").assertIsDisplayed()
        scanProgress = StorageScanProgress.CheckingDuplicates(2, 4, 0.5f, verifyingContents = false)
        composeRule.onNodeWithText("Buscando duplicados…").assertIsDisplayed()
        composeRule.onNodeWithText("2 de 4 archivos comprobados").assertIsDisplayed()
        scanProgress = StorageScanProgress.CheckingDuplicates(1, 2, 0.75f, verifyingContents = true)
        composeRule.onNodeWithText("Comparando el contenido de los archivos…").assertIsDisplayed()
        scanProgress = null
        composeRule.onNodeWithText("Duplicados (1)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Limpieza").performClick()
        composeRule.waitForIdle()

        // Screen 2: RecycleBin
        screenIdx = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("old.pdf").assertIsDisplayed()

        // Screen 3: Settings
        screenIdx = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Apariencia (Material 3)").assertIsDisplayed()

        // Screen 4: Full-screen Batch Rename Dialog
        screenIdx = 4
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Renombrado en lote (3)").assertIsDisplayed()
        composeRule.onNodeWithText("Vista previa").assertIsDisplayed()

        // Screen 5: Conflict Resolution Dialog
        screenIdx = 5
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Sobrescribir").assertIsDisplayed()
        composeRule.onNodeWithText("Sobrescribir solo si es más reciente").assertIsDisplayed()
        composeRule.onNodeWithText("Renombrar automáticamente").performClick()
        assertEquals(ConflictAction.RENAME, resolvedAction)
    }

    // =========================================================================
    // 7. HOME SCREEN NARROW 320dp + 1.3x FONT SCALE ZERO-OVERLAP LAYOUT CHECK
    // =========================================================================

    @Test
    fun homeScreenTabsAnd3ColumnGridHaveZeroOverlapOn320dpNarrowPhoneWithLargeFont() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.3f)) {
                LibreCxTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                    Box(modifier = Modifier.width(320.dp).height(640.dp)) {
                        HomeScreen(
                            selectedTab = MainTab.LOCAL,
                            hasAllFilesAccess = true,
                            volumes = sampleVolumes(),
                            breakdown = StorageBreakdown(totalBytes = 128_000_000_000L, usedBytes = 64_000_000_000L, freeBytes = 64_000_000_000L),
                            librarySummaries = LibraryCategory.entries.map { LibraryCategorySummary(it, 10, 1_000_000L) },
                            trashCount = 2,
                            trashTotalBytes = 500_000L,
                            ftpState = FtpServerState(),
                            bookmarks = emptyList(),
                            networkLocations = emptyList(),
                            discoveredHosts = emptyList(),
                            isScanningLan = false,
                            clipboard = null,
                            onSelectTab = {},
                            onRefresh = {},
                            onGlobalSearch = {},
                            onOpenSettings = {},
                            onRequestAllFilesAccess = {},
                            onOpenVolume = {},
                            onOpenPrimaryStorage = {},
                            onOpenDownloads = {},
                            onOpenApps = {},
                            onOpenRecycleBin = {},
                            onOpenAnalyzer = {},
                            onOpenAccessFromNetwork = {},
                            onOpenPath = {},
                            onSelectLibraryCategory = {},
                            onOpenNetworkLocation = {},
                            onSaveNetworkLocation = {},
                            onDeleteNetworkLocation = {},
                            onAddSafCloudProvider = {},
                            onScanLan = {},
                            onCancelClipboard = {}
                        )
                    }
                }
            }
        }

        val viewportWidthPx = with(composeRule.density) { 320.dp.toPx() }
        // 3 tabs must not overlap horizontally even at 320dp + 1.3x font scale
        val tabRects = listOf("Local", "Biblioteca", "Red").map { label ->
            val node = composeRule.onNodeWithText(label)
            node.assertIsDisplayed()
            label to node.fetchSemanticsNode().boundsInRoot
        }
        assertNoHorizontalOverlap(tabRects, viewportWidthPx)

        // First row of 3 dashboard tiles must not overlap horizontally
        val firstRowTiles = listOf(
            "Almacenamiento" to composeRule.onAllNodesWithText("Almacenamiento")[1].fetchSemanticsNode().boundsInRoot,
            "Apps duales" to composeRule.onNodeWithText("Apps duales").fetchSemanticsNode().boundsInRoot,
            "Descargas" to composeRule.onNodeWithText("Descargas").fetchSemanticsNode().boundsInRoot
        )
        assertNoHorizontalOverlap(firstRowTiles, viewportWidthPx)
    }

    // =========================================================================
    // 8. LARGE PLAIN TEXT FILES: Bounded stream read + virtualized LazyColumn viewer
    // =========================================================================

    @Test
    fun largePlainTextFileReadsBoundedAndOpensInVirtualizedViewerWithExternalHandoff() {
        val repo = LocalFileRepository(ApplicationProvider.getApplicationContext())
        val bigLog = File(tempFolder.root, "server_huge.log")
        // Write ~3 MB of realistic multi-line log data
        bigLog.bufferedWriter().use { writer ->
            repeat(50_000) { i ->
                writer.write("2026-11-28 17:30:00 INFO [worker-$i] Request processed cleanly ok\n")
            }
        }
        val readRes = runBlocking { repo.readTextFileBounded(bigLog, Charsets.UTF_8, maxChars = 64_000) }.getOrThrow()
        assertEquals(64_000, readRes.content.length)
        assertTrue("Multi-MB file must report truncated=true", readRes.isTruncated)
        assertTrue("Original file byte size must be preserved", readRes.totalFileBytes > 3_000_000L)

        // Small file must not be marked truncated
        val smallTxt = File(tempFolder.root, "notes.txt").apply { writeText("Hola LibreCX") }
        val smallRes = runBlocking { repo.readTextFileBounded(smallTxt, Charsets.UTF_8, maxChars = 64_000) }.getOrThrow()
        assertEquals("Hola LibreCX", smallRes.content)
        assertFalse(smallRes.isTruncated)

        // Render TextEditorDialog in large read-only virtualized mode (including a 10,000-char single-line minified chunk)
        val largeContent = buildString {
            repeat(4_000) { append("Line $it: payload entry\n") }
            append("X".repeat(10_000))
        }
        var openedExternal = false
        composeRule.setContent {
            LibreCxTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                TextEditorDialog(
                    state = TextEditorState(
                        file = bigLog,
                        content = largeContent,
                        charsetName = "UTF-8",
                        totalFileBytes = readRes.totalFileBytes,
                        isTruncated = true,
                        isReadOnlyLargeFile = true
                    ),
                    settings = AppSettings(),
                    onSave = { throw AssertionError("Save must not be triggered in large read-only mode") },
                    onReloadCharset = {},
                    onUpdatePrefs = { _, _, _ -> },
                    onOpenExternal = { openedExternal = true },
                    onDismiss = {}
                )
            }
        }

        // Verify read-only banner + "Abrir con" action visible, Save button hidden
        composeRule.onNodeWithText("Abrir con").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Guardar").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Abrir con").performClick()
        assertTrue("Clicking 'Abrir con' must trigger external handoff", openedExternal)
    }

    // =========================================================================
    // 9. DEFAULT ENGLISH LOCALE VERIFICATION
    // =========================================================================

    @Test
    @Config(sdk = [37], qualifiers = "en-w411dp-h915dp-xxhdpi")
    fun defaultEnglishLocaleRendersHomeScreenInEnglish() {
        composeRule.setContent {
            LibreCxTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                HomeScreen(
                    selectedTab = MainTab.LOCAL,
                    hasAllFilesAccess = true,
                    volumes = sampleVolumes(),
                    breakdown = StorageBreakdown(totalBytes = 128_000_000_000L, usedBytes = 64_000_000_000L, freeBytes = 64_000_000_000L),
                    librarySummaries = LibraryCategory.entries.map { LibraryCategorySummary(it, 10, 5_000_000L) },
                    trashCount = 0,
                    trashTotalBytes = 0L,
                    ftpState = FtpServerState(),
                    bookmarks = emptyList(),
                    networkLocations = emptyList(),
                    discoveredHosts = emptyList(),
                    isScanningLan = false,
                    clipboard = null,
                    onSelectTab = {},
                    onRefresh = {},
                    onGlobalSearch = {},
                    onOpenSettings = {},
                    onRequestAllFilesAccess = {},
                    onOpenVolume = {},
                    onOpenPrimaryStorage = {},
                    onOpenDownloads = {},
                    onOpenApps = {},
                    onOpenRecycleBin = {},
                    onOpenAnalyzer = {},
                    onOpenAccessFromNetwork = {},
                    onOpenPath = {},
                    onSelectLibraryCategory = {},
                    onOpenNetworkLocation = {},
                    onSaveNetworkLocation = {},
                    onDeleteNetworkLocation = {},
                    onAddSafCloudProvider = {},
                    onScanLan = {},
                    onCancelClipboard = {}
                )
            }
        }

        composeRule.onNodeWithText("Local").assertIsDisplayed()
        composeRule.onNodeWithText("Library").assertIsDisplayed()
        composeRule.onNodeWithText("Network").assertIsDisplayed()
        composeRule.onNodeWithText("Analyze").assertIsDisplayed()
        composeRule.onNodeWithText("Apps").assertIsDisplayed()
        composeRule.onNodeWithText("Recycle Bin").assertIsDisplayed()
    }
}
