package org.librecx.explorer.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.librecx.explorer.R
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.InstalledAppInfo
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.ThumbnailMemoryCache
import org.librecx.explorer.ui.components.FileListItem
import org.librecx.explorer.ui.theme.CatApksColor

private enum class AppSortOption(@StringRes val labelRes: Int) {
    NAME(R.string.apps_sort_name),
    SIZE_DESC(R.string.apps_sort_size),
    UPDATED_DESC(R.string.apps_sort_updated),
    LEAST_USED(R.string.apps_sort_least_used)
}

/**
 * Exact CX File Explorer Apps Manager (`fragment_app_tabs.xml` + `context_app_single/multi.xml`)
 * modernized to Google Material 3 standards:
 * - Clean single-line list rows (48dp real app icon, name, version · size · date, 48dp checkbox)
 * - 80dp Material 3 Bottom Action Bar on selection: Desinstalar (multi-app sequential queue!),
 *   Respaldar APK(s), Compartir, Abrir / Info / Propiedades
 * - On-demand search bar + sort menu in TopAppBar (maximum screen real estate for the app list!)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(
    apps: List<InstalledAppInfo>,
    apkFiles: List<FileItem>,
    showSystemApps: Boolean,
    hasUsageAccess: Boolean,
    isLoading: Boolean,
    onBack: () -> Unit,
    onRefreshApps: () -> Unit,
    onToggleSystemApps: (Boolean) -> Unit,
    onLaunch: (String) -> Unit,
    onBackupApk: (InstalledAppInfo) -> Unit,
    onBackupMultipleApks: (List<InstalledAppInfo>) -> Unit,
    onShareAppApks: (List<InstalledAppInfo>) -> Unit,
    onOpenInfo: (String) -> Unit,
    onOpenApkFile: (FileItem) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(if (showSystemApps) 1 else 0) }
    var isSearchActive by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var sortOption by remember { mutableStateOf(AppSortOption.NAME) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedPackages by remember { mutableStateOf(setOf<String>()) }
    var detailSheetApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    // Sequential multi-app uninstall queue: survives rotation while Android's system uninstall dialog is open!
    var pendingUninstallQueue by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf<List<String>>(emptyList())
    }

    val uninstallLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val remaining = pendingUninstallQueue.drop(1)
        if (remaining.isNotEmpty()) {
            pendingUninstallQueue = remaining
        } else {
            pendingUninstallQueue = emptyList()
            selectedPackages = emptySet()
            onRefreshApps()
        }
    }

    val resources = LocalResources.current
    val uninstallErrorMsg = stringResource(R.string.msg_uninstall_error)
    val systemCannotUninstallMsg = stringResource(R.string.apps_system_cannot_uninstall)
    val selectRangeHintMsg = stringResource(R.string.apps_select_range_hint)

    LaunchedEffect(pendingUninstallQueue) {
        val nextPkg = pendingUninstallQueue.firstOrNull() ?: return@LaunchedEffect
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.fromParts("package", nextPkg, null)
        }
        runCatching { uninstallLauncher.launch(intent) }.onFailure {
            pendingUninstallQueue = emptyList()
            onMessage(uninstallErrorMsg)
        }
    }

    fun startUninstallQueue(targets: List<InstalledAppInfo>) {
        val removable = targets.filterNot { it.isSystemApp }.map { it.packageName }
        if (removable.isEmpty()) {
            onMessage(systemCannotUninstallMsg)
            return
        }
        val skipped = targets.size - removable.size
        if (skipped > 0) {
            onMessage(resources.getString(R.string.apps_skipping_system, skipped, removable.size))
        }
        pendingUninstallQueue = removable
    }

    val filteredApps = remember(apps, query, sortOption) {
        val base = if (query.isBlank()) apps else apps.filter {
            it.name.contains(query.trim(), ignoreCase = true) ||
                it.packageName.contains(query.trim(), ignoreCase = true)
        }
        when (sortOption) {
            AppSortOption.NAME -> base.sortedBy { it.name.lowercase() }
            AppSortOption.SIZE_DESC -> base.sortedByDescending { it.apkSize }
            AppSortOption.UPDATED_DESC -> base.sortedByDescending { it.updatedTime }
            AppSortOption.LEAST_USED -> base.sortedWith(compareBy<InstalledAppInfo> { it.lastUsedTime }.thenBy { it.name.lowercase() })
        }
    }

    val filteredApks = remember(apkFiles, query) {
        if (query.isBlank()) apkFiles else apkFiles.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    val selectedApps = remember(filteredApps, selectedPackages) {
        filteredApps.filter { it.packageName in selectedPackages }
    }
    val selectionMode = selectedPackages.isNotEmpty() && selectedTab != 2
    val hasUninstallable = remember(selectedApps) { selectedApps.any { !it.isSystemApp } }
    val singleSelected = selectedApps.singleOrNull()

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("${selectedPackages.size} / ${filteredApps.size}") },
                    navigationIcon = {
                        IconButton(onClick = { selectedPackages = emptySet() }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel_selection))
                        }
                    },
                    actions = {
                        IconButton(onClick = { selectedPackages = filteredApps.map { it.packageName }.toSet() }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = stringResource(R.string.action_select_all))
                        }
                        IconButton(onClick = {
                            val indices = filteredApps.mapIndexedNotNull { i, a -> if (a.packageName in selectedPackages) i else null }
                            if (indices.size >= 2) {
                                selectedPackages = selectedPackages + filteredApps
                                    .subList(indices.first(), indices.last() + 1)
                                    .map { it.packageName }
                            } else {
                                onMessage(selectRangeHintMsg)
                            }
                        }) {
                            Icon(Icons.Rounded.LinearScale, contentDescription = stringResource(R.string.action_select_range))
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.local_apps), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = if (selectedTab == 2) {
                                    stringResource(R.string.apps_apk_files_count, filteredApks.size)
                                } else {
                                    stringResource(R.string.apps_count, filteredApps.size)
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            isSearchActive = !isSearchActive
                            if (!isSearchActive) query = ""
                        }) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.action_search))
                        }
                        if (selectedTab != 2) {
                            Box {
                                IconButton(onClick = { showSortMenu = true }) {
                                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = stringResource(R.string.action_sort))
                                }
                                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    AppSortOption.entries.forEach { opt ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(opt.labelRes),
                                                    fontWeight = if (sortOption == opt) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (sortOption == opt) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = { sortOption = opt; showSortMenu = false }
                                        )
                                    }
                                }
                            }
                        }
                        IconButton(onClick = onRefreshApps) {
                            Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_refresh))
                        }
                    }
                )
            }
        },
        bottomBar = {
            // Material 3 standard 80dp Bottom Action Bar matching CX Explorer (`context_app_single` / `context_app_multi`)
            AnimatedVisibility(
                visible = selectionMode,
                enter = slideInVertically { it },
                exit = slideOutVertically { it }
            ) {
                Surface(
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 80.dp)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppBottomBarButton(
                                icon = Icons.Rounded.DeleteOutline,
                                label = stringResource(R.string.apps_uninstall),
                                enabled = hasUninstallable && pendingUninstallQueue.isEmpty(),
                                tint = if (hasUninstallable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                                onClick = { startUninstallQueue(selectedApps) },
                                modifier = Modifier.weight(1f)
                            )
                            AppBottomBarButton(
                                icon = Icons.Rounded.Archive,
                                label = stringResource(R.string.apps_backup),
                                onClick = {
                                    onBackupMultipleApks(selectedApps)
                                    selectedPackages = emptySet()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AppBottomBarButton(
                                icon = Icons.Rounded.Share,
                                label = stringResource(R.string.action_share),
                                onClick = {
                                    onShareAppApks(selectedApps)
                                    selectedPackages = emptySet()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (singleSelected != null) {
                                AppBottomBarButton(
                                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                    label = stringResource(R.string.action_open),
                                    onClick = {
                                        onLaunch(singleSelected.packageName)
                                        selectedPackages = emptySet()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                AppBottomBarButton(
                                    icon = Icons.Rounded.Info,
                                    label = stringResource(R.string.action_properties),
                                    onClick = { detailSheetApp = singleSelected },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = {
                        selectedTab = 0
                        selectedPackages = emptySet()
                        if (showSystemApps) onToggleSystemApps(false)
                    },
                    text = { Text(stringResource(R.string.apps_tab_installed)) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = {
                        selectedTab = 1
                        selectedPackages = emptySet()
                        if (!showSystemApps) onToggleSystemApps(true)
                    },
                    text = { Text(stringResource(R.string.apps_tab_all)) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = {
                        selectedTab = 2
                        selectedPackages = emptySet()
                    },
                    text = { Text(stringResource(R.string.apps_tab_apks, apkFiles.size)) }
                )
            }

            if (isSearchActive) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            stringResource(
                                if (selectedTab == 2) R.string.apps_search_apks_hint else R.string.apps_search_apps_hint
                            )
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            if (query.isNotEmpty()) query = "" else isSearchActive = false
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close_search))
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            if (sortOption == AppSortOption.LEAST_USED && !hasUsageAccess && selectedTab != 2) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.apps_usage_access_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        androidx.compose.material3.TextButton(onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        }) {
                            Text(stringResource(R.string.action_allow), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (selectedTab == 2) {
                if (filteredApks.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.apps_no_apks_found), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(filteredApks, key = { it.path }) { apk ->
                            FileListItem(
                                item = apk,
                                isSelected = false,
                                onClick = { onOpenApkFile(apk) },
                                onLongClick = { onOpenApkFile(apk) },
                                onToggleCheck = { onOpenApkFile(apk) }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = if (selectionMode) 96.dp else 20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredApps, key = { it.packageName }, contentType = { "app" }) { app ->
                        val isSelected = app.packageName in selectedPackages
                        val toggle = {
                            selectedPackages = if (isSelected) selectedPackages - app.packageName else selectedPackages + app.packageName
                        }
                        AppListRow(
                            app = app,
                            isSelected = isSelected,
                            showLastUsed = sortOption == AppSortOption.LEAST_USED && hasUsageAccess,
                            onClick = { if (selectionMode) toggle() else detailSheetApp = app },
                            onLongClick = toggle,
                            onToggleCheck = toggle
                        )
                    }
                }
            }
        }
    }

    detailSheetApp?.let { app ->
        AppActionsAndPropertiesSheet(
            app = app,
            onLaunch = { detailSheetApp = null; onLaunch(app.packageName) },
            onUninstall = { detailSheetApp = null; startUninstallQueue(listOf(app)) },
            onBackupApk = { detailSheetApp = null; onBackupApk(app) },
            onShareApk = { detailSheetApp = null; onShareAppApks(listOf(app)) },
            onOpenSystemInfo = { detailSheetApp = null; onOpenInfo(app.packageName) },
            onCopied = onMessage,
            onDismiss = { detailSheetApp = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppListRow(
    app: InstalledAppInfo,
    isSelected: Boolean,
    showLastUsed: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleCheck: () -> Unit
) {
    val context = LocalContext.current
    val cacheKey = "app:${app.packageName}"
    val lastUsedText = if (showLastUsed) {
        if (app.lastUsedTime > 0L) {
            stringResource(R.string.apps_last_used, FileUtils.formatDate(app.lastUsedTime))
        } else {
            stringResource(R.string.apps_no_recent_usage)
        }
    } else null
    val subtitle = remember(app.versionName, app.apkSize, app.updatedTime, lastUsedText) {
        buildString {
            append("v").append(app.versionName)
            append("  ·  ")
            append(FileUtils.formatSize(app.apkSize))
            if (lastUsedText != null) {
                append("  ·  ")
                append(lastUsedText)
            } else if (app.updatedTime > 0L) {
                append("  ·  ")
                append(FileUtils.formatDate(app.updatedTime))
            }
        }
    }
    var iconBitmap by remember(cacheKey) { mutableStateOf<Bitmap?>(ThumbnailMemoryCache.get(cacheKey)) }

    LaunchedEffect(cacheKey) {
        if (iconBitmap == null) {
            iconBitmap = ThumbnailMemoryCache.getOrLoadAppIcon(context, app.packageName)
        }
    }

    val bgColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CatApksColor.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            if (iconBitmap != null) {
                Image(bitmap = iconBitmap!!.asImageBitmap(), contentDescription = app.name, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.Android, contentDescription = null, tint = CatApksColor, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = app.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (app.isSystemApp) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = stringResource(R.string.label_system),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        AppFastCheckbox(checked = isSelected, onClick = onToggleCheck)
    }
}

@Composable
private fun AppFastCheckbox(checked: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val outline = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    val checkboxDesc = stringResource(if (checked) R.string.action_deselect else R.string.action_select)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics {
                role = Role.Checkbox
                selected = checked
                contentDescription = checkboxDesc
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(5.dp))
                .then(
                    if (checked) Modifier.background(primary)
                    else Modifier.border(1.75.dp, outline, RoundedCornerShape(5.dp))
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.action_selected), tint = onPrimary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun AppBottomBarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) tint else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppActionsAndPropertiesSheet(
    app: InstalledAppInfo,
    onLaunch: () -> Unit,
    onUninstall: () -> Unit,
    onBackupApk: () -> Unit,
    onShareApk: () -> Unit,
    onOpenSystemInfo: () -> Unit,
    onCopied: (String) -> Unit,
    onDismiss: () -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val packageCopiedMsg = stringResource(R.string.apps_package_copied)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 28.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(app.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "${app.packageName} · v${app.versionName} (${app.versionCode})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.apps_installed_date, FileUtils.formatSize(app.apkSize), FileUtils.formatDate(app.installedTime)),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider()
            ListItem(
                headlineContent = { Text(stringResource(R.string.apps_open_app)) },
                leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                modifier = Modifier.clickable(onClick = onLaunch)
            )
            if (!app.isSystemApp) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.apps_uninstall), color = MaterialTheme.colorScheme.error) },
                    leadingContent = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable(onClick = onUninstall)
                )
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.apps_backup_apk)) },
                supportingContent = { Text(stringResource(R.string.apps_backup_apk_sub)) },
                leadingContent = { Icon(Icons.Rounded.Archive, null) },
                modifier = Modifier.clickable(onClick = onBackupApk)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.apps_share_apk)) },
                leadingContent = { Icon(Icons.Rounded.Share, null) },
                modifier = Modifier.clickable(onClick = onShareApk)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.apps_system_info)) },
                leadingContent = { Icon(Icons.Rounded.SettingsApplications, null) },
                modifier = Modifier.clickable(onClick = onOpenSystemInfo)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.apps_copy_package)) },
                supportingContent = { Text(app.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { Icon(Icons.Rounded.Info, null) },
                modifier = Modifier.clickable {
                    clipboard.setText(AnnotatedString(app.packageName))
                    onCopied(packageCopiedMsg)
                    onDismiss()
                }
            )
        }
    }
}
