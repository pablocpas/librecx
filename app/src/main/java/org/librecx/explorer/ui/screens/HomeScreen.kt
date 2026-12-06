package org.librecx.explorer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.librecx.explorer.R
import org.librecx.explorer.data.model.BookmarkItem
import org.librecx.explorer.data.model.ClipboardState
import org.librecx.explorer.data.model.DiscoveredHost
import org.librecx.explorer.data.model.FtpServerState
import org.librecx.explorer.data.model.LibraryCategory
import org.librecx.explorer.data.model.LibraryCategorySummary
import org.librecx.explorer.data.model.MainTab
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.model.StorageBreakdown
import org.librecx.explorer.data.model.StorageVolumeInfo
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.ui.components.CxPasteBottomBar
import org.librecx.explorer.ui.components.PieProgressRing
import org.librecx.explorer.ui.theme.CatAudioColor
import org.librecx.explorer.ui.theme.CatImagesColor
import org.librecx.explorer.ui.theme.CatVideosColor
import kotlin.math.roundToInt

/**
 * Refined CX File Explorer Home Layout:
 * - Spacious 212dp Storage Overview Hero at the top (matching CX Explorer's proportions so the
 *   3 tabs sit lower in the ergonomic thumb-reachable middle zone!)
 * - Clean Material 3 PrimaryTabRow (`Local` | `Biblioteca` | `Red`) synced with swipeable HorizontalPager
 * - Zero redundant widgets, large 62dp multi-tone icons
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    selectedTab: MainTab,
    hasAllFilesAccess: Boolean,
    volumes: List<StorageVolumeInfo>,
    breakdown: StorageBreakdown,
    librarySummaries: List<LibraryCategorySummary>,
    trashCount: Int,
    trashTotalBytes: Long,
    ftpState: FtpServerState,
    bookmarks: List<BookmarkItem>,
    networkLocations: List<NetworkLocation>,
    discoveredHosts: List<DiscoveredHost>,
    isScanningLan: Boolean,
    clipboard: ClipboardState?,
    isRefreshing: Boolean = false,
    onSelectTab: (MainTab) -> Unit,
    onRefresh: () -> Unit,
    onGlobalSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenVolume: (StorageVolumeInfo) -> Unit,
    onOpenPrimaryStorage: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenRecycleBin: () -> Unit,
    onOpenAnalyzer: () -> Unit,
    onOpenAccessFromNetwork: () -> Unit,
    onOpenPath: (String) -> Unit,
    onSelectLibraryCategory: (LibraryCategory) -> Unit,
    onOpenNetworkLocation: (NetworkLocation) -> Unit,
    onSaveNetworkLocation: (NetworkLocation) -> Unit,
    onDeleteNetworkLocation: (String) -> Unit,
    onAddSafCloudProvider: () -> Unit,
    onScanLan: () -> Unit,
    onCancelClipboard: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val tabsPagerState = rememberPagerState(initialPage = selectedTab.ordinal, pageCount = { MainTab.entries.size })
    var showOverflow by remember { mutableStateOf(false) }

    LaunchedEffect(tabsPagerState.settledPage) {
        val settled = MainTab.entries[tabsPagerState.settledPage]
        if (settled != selectedTab) onSelectTab(settled)
    }

    LaunchedEffect(selectedTab) {
        if (!tabsPagerState.isScrollInProgress && tabsPagerState.settledPage != selectedTab.ordinal) {
            tabsPagerState.animateScrollToPage(selectedTab.ordinal)
        }
    }

    val primary = volumes.firstOrNull { it.isPrimary } ?: volumes.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    IconButton(onClick = onGlobalSearch) {
                        Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.home_search_files))
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more_options))
                        }
                        DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_refresh)) },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                onClick = { showOverflow = false; onRefresh() }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_settings)) },
                                leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                onClick = { showOverflow = false; onOpenSettings() }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (clipboard != null) {
                CxPasteBottomBar(
                    clipboard = clipboard,
                    canCreateFolder = false,
                    onPaste = onOpenPrimaryStorage,
                    onNewFolder = {},
                    onCancel = onCancelClipboard,
                    isHome = true
                )
            }
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
            // Spacious CX-proportioned top Storage Hero (~224dp zone) so the 3 tabs sit lower like original CX Explorer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StorageOverviewHero(
                    primary = primary,
                    breakdown = breakdown,
                    onOpenPrimaryStorage = onOpenPrimaryStorage,
                    onAnalyze = onOpenAnalyzer
                )

                if (!hasAllFilesAccess) {
                    CompactStatusStrip(
                        icon = Icons.Rounded.Security,
                        text = stringResource(R.string.home_grant_all_files),
                        actionLabel = stringResource(R.string.action_allow),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        onClick = onRequestAllFilesAccess
                    )
                } else if (ftpState.isRunning) {
                    CompactStatusStrip(
                        icon = Icons.Rounded.WifiTethering,
                        text = stringResource(R.string.home_ftp_active_banner, ftpState.url),
                        actionLabel = stringResource(R.string.action_open),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        onClick = onOpenAccessFromNetwork
                    )
                }
            }

            // 3 Tabs positioned comfortably lower like CX Explorer's `fragment_desktop2.xml`
            PrimaryTabRow(selectedTabIndex = tabsPagerState.targetPage) {
                MainTab.entries.forEachIndexed { idx, tab ->
                    Tab(
                        selected = tabsPagerState.targetPage == idx,
                        onClick = {
                            scope.launch { tabsPagerState.animateScrollToPage(idx) }
                        },
                        text = {
                            Text(
                                text = stringResource(tab.titleRes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (tabsPagerState.targetPage == idx) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    )
                }
            }

            HorizontalPager(
                state = tabsPagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (MainTab.entries[page]) {
                    MainTab.LOCAL -> LocalTabScreen(
                        volumes = volumes,
                        trashCount = trashCount,
                        trashTotalBytes = trashTotalBytes,
                        bookmarks = bookmarks,
                        onOpenVolume = onOpenVolume,
                        onOpenPrimaryStorage = onOpenPrimaryStorage,
                        onOpenDownloads = onOpenDownloads,
                        onOpenApps = onOpenApps,
                        onOpenRecycleBin = onOpenRecycleBin,
                        onOpenPath = onOpenPath
                    )

                    MainTab.LIBRARY -> LibraryTabScreen(
                        summaries = librarySummaries,
                        onSelectCategory = onSelectLibraryCategory
                    )

                    MainTab.NETWORK -> NetworkTabScreen(
                        ftpState = ftpState,
                        locations = networkLocations,
                        discoveredHosts = discoveredHosts,
                        isScanningLan = isScanningLan,
                        onOpenAccessFromNetwork = onOpenAccessFromNetwork,
                        onOpenLocation = onOpenNetworkLocation,
                        onDeleteLocation = onDeleteNetworkLocation,
                        onSaveLocation = onSaveNetworkLocation,
                        onAddSafCloudProvider = onAddSafCloudProvider,
                        onScanLan = onScanLan
                    )
                }
            }
            }
        }
    }
}

@Composable
private fun StorageOverviewHero(
    primary: StorageVolumeInfo?,
    breakdown: StorageBreakdown,
    onOpenPrimaryStorage: () -> Unit,
    onAnalyze: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fraction = primary?.usageFraction ?: 0f
    val percent = (fraction * 100f).roundToInt()

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .height(206.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClick = onOpenPrimaryStorage)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Prominent CX-proportioned circular storage ring
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.width(128.dp)
            ) {
                PieProgressRing(
                    fraction = fraction,
                    color = MaterialTheme.colorScheme.primary,
                    size = 104.dp,
                    strokeWidth = 10.dp
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.home_used_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = primary?.let {
                        "${FileUtils.formatSize(it.usedBytes)} / ${FileUtils.formatSize(it.totalBytes)}"
                    } ?: stringResource(R.string.home_internal_storage),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(18.dp))

            // Right: Spacious breakdown + Analyze button
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_storage),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                StorageStatLine(stringResource(R.string.cat_images), FileUtils.formatSize(breakdown.imagesBytes), CatImagesColor)
                StorageStatLine(stringResource(R.string.cat_audio), FileUtils.formatSize(breakdown.audioBytes), CatAudioColor)
                StorageStatLine(stringResource(R.string.cat_videos), FileUtils.formatSize(breakdown.videosBytes), CatVideosColor)
                Spacer(modifier = Modifier.height(4.dp))
                FilledTonalButton(
                    onClick = onAnalyze,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(40.dp)
                ) {
                    Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.home_analyze), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun StorageStatLine(label: String, value: String, dotColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CompactStatusStrip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    actionLabel: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onClick) {
                Text(actionLabel, color = contentColor, fontWeight = FontWeight.Bold)
            }
        }
    }
}
