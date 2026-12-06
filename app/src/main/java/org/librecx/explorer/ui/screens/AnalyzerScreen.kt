package org.librecx.explorer.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.librecx.explorer.R
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.StorageAnalysisResult
import org.librecx.explorer.data.model.StorageScanProgress
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.ui.components.CxIcons
import org.librecx.explorer.ui.components.FileThumbnail
import org.librecx.explorer.ui.components.PieProgressRing
import org.librecx.explorer.ui.components.SegmentedStorageBar
import org.librecx.explorer.ui.theme.CatFolderColor
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyzerScreen(
    result: StorageAnalysisResult,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onCleanFiles: (List<FileItem>, String) -> Unit
) {
    var selectedSection by remember { mutableIntStateOf(0) }
    var pendingClean by remember { mutableStateOf<Pair<List<FileItem>, String>?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(selectedSection) {
        listState.scrollToItem(0)
    }
    val tabs = listOf(
        stringResource(R.string.analyzer_tab_summary),
        stringResource(R.string.analyzer_tab_large, result.largeFiles.size),
        stringResource(R.string.analyzer_tab_duplicates, result.duplicateGroups.size),
        stringResource(R.string.analyzer_tab_cleanup)
    )
    val largeFileLabel = stringResource(R.string.analyzer_large_file)
    val duplicatesLabel = stringResource(R.string.analyzer_duplicates)
    val duplicateCopyLabel = stringResource(R.string.analyzer_duplicate_copy)
    val tempFilesLabel = stringResource(R.string.analyzer_temp_files)
    val emptyFoldersLabel = stringResource(R.string.analyzer_empty_folders)
    val totalReclaimable = remember(result.duplicateGroups) { result.duplicateGroups.sumOf { it.reclaimableBytes } }
    val totalJunkBytes = remember(result.junkFiles) { result.junkFiles.sumOf { it.size } }
    val progress = result.progress

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.analyzer_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onRescan, enabled = progress == null) {
                        Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.analyzer_rescan))
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = selectedSection, edgePadding = 16.dp) {
                tabs.forEachIndexed { idx, label ->
                    Tab(selected = selectedSection == idx, onClick = { selectedSection = idx }, text = { Text(label) })
                }
            }

            if (progress != null) {
                AnalyzerProgress(progress)
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    when (selectedSection) {
                        0 -> {
                            item {
                                val usedFraction = if (result.breakdown.totalBytes > 0L) {
                                    (result.breakdown.usedBytes.toFloat() / result.breakdown.totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            PieProgressRing(
                                                fraction = usedFraction,
                                                color = MaterialTheme.colorScheme.primary,
                                                size = 70.dp,
                                                strokeWidth = 7.dp
                                            ) {
                                                Text(
                                                    "${(usedFraction * 100f).roundToInt()}%",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(14.dp))
                                            Column {
                                                Text(
                                                    stringResource(R.string.analyzer_used_size, FileUtils.formatSize(result.breakdown.usedBytes)),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    stringResource(R.string.analyzer_free_and_files, FileUtils.formatSize(result.breakdown.freeBytes), result.scannedFilesCount),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(14.dp))
                                        SegmentedStorageBar(breakdown = result.breakdown)
                                    }
                                }
                            }

                            item {
                                Text(stringResource(R.string.analyzer_largest_folders), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            }

                            val maxFolderSize = (result.largestFolders.maxOfOrNull { it.sizeBytes } ?: 1L).coerceAtLeast(1L)
                            items(result.largestFolders, key = { it.path }) { folder ->
                                val barFraction = (folder.sizeBytes.toFloat() / maxFolderSize.toFloat()).coerceIn(0.02f, 1f)
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onOpenFolder(folder.path) }
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CxIcons.CustomFolderGlyph(size = 38.dp)
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(folder.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                                Text(
                                                    stringResource(R.string.analyzer_files_count, folder.fileCount),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                FileUtils.formatSize(folder.sizeBytes),
                                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { barFraction },
                                            color = CatFolderColor,
                                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                                        )
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (result.largeFiles.isEmpty()) {
                                item { Text(stringResource(R.string.analyzer_no_large_files)) }
                            } else {
                                items(result.largeFiles, key = { it.path }) { file ->
                                    AnalyzerFileCard(item = file, onDelete = { pendingClean = listOf(file) to largeFileLabel })
                                }
                            }
                        }

                        2 -> {
                            item {
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(stringResource(R.string.analyzer_duplicate_groups, result.duplicateGroups.size), style = MaterialTheme.typography.titleSmall)
                                            Text(stringResource(R.string.analyzer_reclaimable, FileUtils.formatSize(totalReclaimable)), style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (result.duplicateGroups.isNotEmpty()) {
                                            Button(onClick = {
                                                val extras = result.duplicateGroups.flatMap { it.files.drop(1) }
                                                pendingClean = extras to duplicatesLabel
                                            }) { Text(stringResource(R.string.analyzer_clean_copies)) }
                                        }
                                    }
                                }
                            }
                            items(result.duplicateGroups, key = { it.sha256 }) { group ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            stringResource(R.string.analyzer_copies_each, group.files.size, FileUtils.formatSize(group.sizeBytes)),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        group.files.forEachIndexed { idx, file ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(file.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                if (idx > 0) {
                                                    IconButton(onClick = { pendingClean = listOf(file) to duplicateCopyLabel }) {
                                                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.analyzer_delete_copy), tint = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        3 -> {
                            item {
                                CleanerSummaryCard(
                                    title = stringResource(R.string.analyzer_junk_files_title, result.junkFiles.size),
                                    subtitle = stringResource(R.string.analyzer_junk_files_sub, FileUtils.formatSize(totalJunkBytes)),
                                    enabled = result.junkFiles.isNotEmpty(),
                                    onClean = { pendingClean = result.junkFiles to tempFilesLabel }
                                )
                            }
                            item {
                                CleanerSummaryCard(
                                    title = stringResource(R.string.analyzer_empty_folders_title, result.emptyDirectories.size),
                                    subtitle = stringResource(R.string.analyzer_empty_folders_sub),
                                    enabled = result.emptyDirectories.isNotEmpty(),
                                    onClean = { pendingClean = result.emptyDirectories to emptyFoldersLabel }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // CX Explorer parity: always ask confirmation before cleaning files from Storage Analyzer!
    pendingClean?.let { (filesToClean, label) ->
        val cleanBytes = remember(filesToClean) { filesToClean.sumOf { it.size } }
        AlertDialog(
            onDismissRequest = { pendingClean = null },
            title = { Text(stringResource(R.string.action_delete)) },
            text = {
                Text(
                    "$label (${filesToClean.size} · ${FileUtils.formatSize(cleanBytes)})"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingClean = null
                        onCleanFiles(filesToClean, label)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingClean = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun AnalyzerProgress(progress: StorageScanProgress) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val (title, detail) = when (progress) {
                is StorageScanProgress.ScanningFiles -> {
                    CircularProgressIndicator()
                    stringResource(R.string.analyzer_scanning_files) to pluralStringResource(
                        R.plurals.analyzer_scanned_files, progress.scannedFiles, progress.scannedFiles
                    )
                }
                is StorageScanProgress.CheckingDuplicates -> {
                    LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.width(220.dp))
                    val titleRes = if (progress.verifyingContents) {
                        R.string.analyzer_verifying_duplicates
                    } else {
                        R.string.analyzer_checking_duplicates
                    }
                    stringResource(titleRes) to stringResource(
                        R.string.analyzer_checked_files, progress.checkedFiles, progress.totalFiles
                    )
                }
            }
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AnalyzerFileCard(item: FileItem, onDelete: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            FileThumbnail(item = item, sizeDp = 42)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    FileUtils.formatSize(item.size),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CleanerSummaryCard(title: String, subtitle: String, enabled: Boolean, onClean: () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(onClick = onClean, enabled = enabled) { Text(stringResource(R.string.action_clean)) }
        }
    }
}
