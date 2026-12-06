package org.librecx.explorer.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.librecx.explorer.R
import org.librecx.explorer.data.model.SystemTrashItem
import org.librecx.explorer.data.model.TrashEntry
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.SystemTrashRepository
import org.librecx.explorer.ui.components.CxIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecycleBinScreen(
    items: List<TrashEntry>,
    totalBytes: Long,
    systemTrashItems: List<SystemTrashItem>,
    onBack: () -> Unit,
    onRestore: (TrashEntry) -> Unit,
    onDeletePermanently: (TrashEntry) -> Unit,
    onEmptyTrash: () -> Unit,
    onRefreshSystemTrash: () -> Unit
) {
    val context = LocalContext.current
    val supportsSystemTrash = remember { SystemTrashRepository.isSupported() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showEmptyConfirm by remember { mutableStateOf(false) }
    var pendingDeleteEntry by remember { mutableStateOf<TrashEntry?>(null) }

    val systemTrashTotalBytes = remember(systemTrashItems) { systemTrashItems.sumOf { it.sizeBytes } }

    val systemIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) {
        onRefreshSystemTrash()
    }

    fun launchSystemRestore(targets: List<SystemTrashItem>) {
        val pi = SystemTrashRepository.createRestorePendingIntent(context, targets) ?: return
        runCatching {
            systemIntentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        }
    }

    fun launchSystemDelete(targets: List<SystemTrashItem>) {
        val pi = SystemTrashRepository.createDeletePendingIntent(context, targets) ?: return
        runCatching {
            systemIntentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
        }
    }

    val activeCount = if (selectedTab == 0) items.size else systemTrashItems.size
    val activeBytes = if (selectedTab == 0) totalBytes else systemTrashTotalBytes

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.local_recycle_bin))
                        Text(
                            stringResource(R.string.trash_summary, activeCount, FileUtils.formatSize(activeBytes)),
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
                    if (selectedTab == 0 && items.isNotEmpty()) {
                        TextButton(onClick = { showEmptyConfirm = true }) { Text(stringResource(R.string.action_empty)) }
                    } else if (selectedTab == 1 && systemTrashItems.isNotEmpty()) {
                        TextButton(onClick = { launchSystemDelete(systemTrashItems) }) { Text(stringResource(R.string.action_empty)) }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (supportsSystemTrash) {
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text(stringResource(R.string.trash_tab_librecx, items.size)) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            onRefreshSystemTrash()
                        },
                        text = { Text(stringResource(R.string.trash_tab_system, systemTrashItems.size)) }
                    )
                }
            }

            if (selectedTab == 0) {
                if (items.isEmpty()) {
                    EmptyTrashPlaceholder(
                        title = stringResource(R.string.trash_empty_title),
                        subtitle = stringResource(R.string.trash_empty_desc)
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(items, key = { it.id }) { entry ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (entry.isDirectory) {
                                        CxIcons.CustomFolderGlyph(size = 42.dp)
                                    } else {
                                        CxIcons.CustomFileGlyph(
                                            fileName = entry.originalName,
                                            category = FileUtils.classifyFile(entry.originalName, false),
                                            size = 42.dp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.originalName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(entry.originalPath, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${FileUtils.formatSize(entry.sizeBytes)} · ${FileUtils.formatDate(entry.deletedAtMillis)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { onRestore(entry) }) {
                                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = stringResource(R.string.action_restore), tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { pendingDeleteEntry = entry }) {
                                        Icon(Icons.Rounded.DeleteForever, contentDescription = stringResource(R.string.action_delete_permanently), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (systemTrashItems.isEmpty()) {
                    EmptyTrashPlaceholder(
                        title = stringResource(R.string.trash_system_empty_title),
                        subtitle = stringResource(R.string.trash_system_empty_desc)
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(systemTrashItems, key = { it.contentUri }) { sysItem ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CxIcons.CustomFileGlyph(
                                        fileName = sysItem.name,
                                        category = FileUtils.classifyFile(sysItem.name, false),
                                        size = 42.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sysItem.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val expiresSuffix = if (sysItem.dateExpiresMillis > 0L) {
                                            stringResource(R.string.trash_expires, FileUtils.formatDate(sysItem.dateExpiresMillis))
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = FileUtils.formatSize(sysItem.sizeBytes) + expiresSuffix,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(onClick = { launchSystemRestore(listOf(sysItem)) }) {
                                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = stringResource(R.string.action_restore), tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { launchSystemDelete(listOf(sysItem)) }) {
                                        Icon(Icons.Rounded.DeleteForever, contentDescription = stringResource(R.string.action_delete_permanently), tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            title = { Text(stringResource(R.string.action_delete_permanently)) },
            text = { Text(entry.originalName) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteEntry = null
                        onDeletePermanently(entry)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.action_delete_permanently)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntry = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text(stringResource(R.string.trash_empty_dialog_title)) },
            text = { Text(stringResource(R.string.trash_empty_dialog_msg, items.size, FileUtils.formatSize(totalBytes))) },
            confirmButton = {
                Button(onClick = { showEmptyConfirm = false; onEmptyTrash() }) { Text(stringResource(R.string.action_empty)) }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
private fun EmptyTrashPlaceholder(title: String, subtitle: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CxIcons.RecycleBinIcon(size = 76.dp)
            Spacer(modifier = Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
