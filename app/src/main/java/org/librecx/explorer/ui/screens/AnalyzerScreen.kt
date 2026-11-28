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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.StorageAnalysisResult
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
    val tabs = listOf("Resumen", "Grandes (${result.largeFiles.size})", "Duplicados (${result.duplicateGroups.size})", "Limpieza")
    val totalReclaimable = remember(result.duplicateGroups) { result.duplicateGroups.sumOf { it.reclaimableBytes } }
    val totalJunkBytes = remember(result.junkFiles) { result.junkFiles.sumOf { it.size } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Análisis de almacenamiento") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    IconButton(onClick = onRescan, enabled = !result.isScanning) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Volver a analizar")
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

            if (result.isScanning) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Analizando carpetas, duplicados y archivos grandes...")
                    }
                }
            } else {
                LazyColumn(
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
                                                    "${FileUtils.formatSize(result.breakdown.usedBytes)} usados",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    "${FileUtils.formatSize(result.breakdown.freeBytes)} libres · ${result.scannedFilesCount} archivos",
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
                                Text("Carpetas más grandes", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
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
                                                    "${folder.fileCount} archivos",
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
                                item { Text("No se detectaron archivos mayores de 10 MB.") }
                            } else {
                                items(result.largeFiles, key = { it.path }) { file ->
                                    AnalyzerFileCard(item = file, onDelete = { onCleanFiles(listOf(file), "Archivo grande") })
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
                                            Text("${result.duplicateGroups.size} grupos duplicados", style = MaterialTheme.typography.titleSmall)
                                            Text("Espacio recuperable: ${FileUtils.formatSize(totalReclaimable)}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (result.duplicateGroups.isNotEmpty()) {
                                            Button(onClick = {
                                                val extras = result.duplicateGroups.flatMap { it.files.drop(1) }
                                                onCleanFiles(extras, "Duplicados")
                                            }) { Text("Limpiar copias") }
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
                                            "${group.files.size} copias · ${FileUtils.formatSize(group.sizeBytes)} c/u",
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
                                                    IconButton(onClick = { onCleanFiles(listOf(file), "Copia duplicada") }) {
                                                        Icon(Icons.Rounded.Delete, contentDescription = "Eliminar copia", tint = MaterialTheme.colorScheme.error)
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
                                    title = "Archivos caché / temporales (${result.junkFiles.size})",
                                    subtitle = "Archivos .tmp, .bak, .log y de 0 bytes · ${FileUtils.formatSize(totalJunkBytes)}",
                                    enabled = result.junkFiles.isNotEmpty(),
                                    onClean = { onCleanFiles(result.junkFiles, "Archivos temporales") }
                                )
                            }
                            item {
                                CleanerSummaryCard(
                                    title = "Carpetas vacías (${result.emptyDirectories.size})",
                                    subtitle = "Directorios sin archivos ni subcarpetas",
                                    enabled = result.emptyDirectories.isNotEmpty(),
                                    onClean = { onCleanFiles(result.emptyDirectories, "Carpetas vacías") }
                                )
                            }
                        }
                    }
                }
            }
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
                Icon(Icons.Rounded.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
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
            FilledTonalButton(onClick = onClean, enabled = enabled) { Text("Limpiar") }
        }
    }
}
