package org.librecx.explorer.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import org.librecx.explorer.data.repository.ThumbnailMemoryCache
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.BatchRenameSpec
import org.librecx.explorer.data.model.ClipboardOperation
import org.librecx.explorer.data.model.ClipboardState
import org.librecx.explorer.data.model.ConflictAction
import org.librecx.explorer.data.model.ConflictPrompt
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.FileOperationProgress
import org.librecx.explorer.data.model.SearchDateFilter
import org.librecx.explorer.data.model.SearchFilter
import org.librecx.explorer.data.model.SearchSizeFilter
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.model.SortOrder
import org.librecx.explorer.data.model.StorageBreakdown
import org.librecx.explorer.data.model.ViewMode
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.ui.state.ArchivePreviewState
import org.librecx.explorer.ui.state.PropertiesState
import org.librecx.explorer.ui.state.ScreenDestination
import org.librecx.explorer.ui.theme.CatApksColor
import org.librecx.explorer.ui.theme.CatAppsColor
import org.librecx.explorer.ui.theme.CatArchivesColor
import org.librecx.explorer.ui.theme.CatAudioColor
import org.librecx.explorer.ui.theme.CatDocumentsColor
import org.librecx.explorer.ui.theme.CatFolderColor
import org.librecx.explorer.ui.theme.CatImagesColor
import org.librecx.explorer.ui.theme.CatOtherColor
import org.librecx.explorer.ui.theme.CatVideosColor
import java.io.File
import kotlin.math.roundToInt

fun categoryIcon(category: FileCategory): ImageVector = when (category) {
    FileCategory.FOLDER -> Icons.Rounded.Folder
    FileCategory.IMAGE -> Icons.Rounded.Image
    FileCategory.VIDEO -> Icons.Rounded.VideoFile
    FileCategory.AUDIO -> Icons.Rounded.AudioFile
    FileCategory.DOCUMENT -> Icons.Rounded.Description
    FileCategory.ARCHIVE -> Icons.Rounded.FolderZip
    FileCategory.APK -> Icons.Rounded.Android
    FileCategory.CODE -> Icons.Rounded.Code
    FileCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

fun categoryColor(category: FileCategory): Color = when (category) {
    FileCategory.FOLDER -> CatFolderColor
    FileCategory.IMAGE -> CatImagesColor
    FileCategory.VIDEO -> CatVideosColor
    FileCategory.AUDIO -> CatAudioColor
    FileCategory.DOCUMENT -> CatDocumentsColor
    FileCategory.ARCHIVE -> CatArchivesColor
    FileCategory.APK -> CatApksColor
    FileCategory.CODE -> CatAppsColor
    FileCategory.OTHER -> CatOtherColor
}

/**
 * Signature CX Explorer circular storage donut ring (PieProgress) modernized in Material 3.
 */
@Composable
fun PieProgressRing(
    fraction: Float,
    color: Color,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    size: Dp = 88.dp,
    strokeWidth: Dp = 9.dp,
    centerContent: @Composable () -> Unit = {}
) {
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = (fraction.coerceIn(0f, 1f) * 360f),
                useCenter = false,
                style = stroke
            )
        }
        centerContent()
    }
}

/**
 * Clean, open-surface CX Explorer Home Tile modernized in Material 3 Expressive:
 * Large 62dp multi-tone icon as hero, crisp title, subtle tabular subtitle, and corner count badge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CxDashboardTile(
    title: String,
    iconContent: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badge: String? = null,
    onLongClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                }
            )
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            iconContent()
            if (!badge.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.error,
                    shadowElevation = 2.dp,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(9.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SegmentedStorageBar(
    breakdown: StorageBreakdown,
    modifier: Modifier = Modifier
) {
    val total = breakdown.totalBytes.coerceAtLeast(1L).toFloat()
    val segments = listOf(
        breakdown.imagesBytes to CatImagesColor,
        breakdown.videosBytes to CatVideosColor,
        breakdown.audioBytes to CatAudioColor,
        breakdown.documentsBytes to CatDocumentsColor,
        breakdown.archivesAndApksBytes to CatArchivesColor,
        breakdown.appsBytes to CatAppsColor,
        breakdown.otherBytes to CatOtherColor
    ).filter { it.first > 0L }

    val usedFraction = (breakdown.usedBytes.toFloat() / total).coerceIn(0f, 1f)

    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(11.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            if (segments.isNotEmpty()) {
                segments.forEach { (bytes, color) ->
                    val weight = (bytes.toFloat() / total).coerceAtLeast(0.01f)
                    Box(
                        modifier = Modifier
                            .weight(weight)
                            .fillMaxSize()
                            .background(color)
                    )
                }
                Spacer(modifier = Modifier.weight((1f - usedFraction).coerceAtLeast(0.001f)))
            } else if (usedFraction > 0f) {
                Box(
                    modifier = Modifier
                        .weight(usedFraction.coerceAtLeast(0.01f))
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.weight((1f - usedFraction).coerceAtLeast(0.001f)))
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LegendDot("Imágenes", CatImagesColor)
            LegendDot("Vídeos", CatVideosColor)
            LegendDot("Audio", CatAudioColor)
            LegendDot("Docs", CatDocumentsColor)
            LegendDot("Apps", CatAppsColor)
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Exact CX Explorer PathBar (`pathbar.xml` parity):
 * Up-level button (↑) + Horizontal scrollable Breadcrumbs + Free space & Mini PieProgress ring!
 */
@Composable
fun CxPathBar(
    path: String,
    rootPath: String,
    rootLabel: String = "Almacenamiento",
    storageSpace: Pair<Long, Long>? = null,
    onGoHome: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(path) {
        scrollState.scrollTo(scrollState.maxValue)
    }
    val segments = remember(path, rootPath) {
        val list = mutableListOf<Pair<String, String>>()
        if (path.startsWith(rootPath)) {
            list.add(rootLabel to rootPath)
            val relative = path.removePrefix(rootPath).trim('/')
            if (relative.isNotEmpty()) {
                var acc = rootPath.trimEnd('/')
                for (part in relative.split('/')) {
                    acc = "$acc/$part"
                    list.add(part to acc)
                }
            }
        } else {
            list.add("/" to "/")
            var acc = ""
            for (part in path.trim('/').split('/').filter { it.isNotBlank() }) {
                acc = "$acc/$part"
                list.add(part to acc)
            }
        }
        list
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onGoHome, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = "Inicio",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = onNavigateUp, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "Subir nivel",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(scrollState),
                verticalAlignment = Alignment.CenterVertically
            ) {
                segments.forEachIndexed { idx, (label, targetPath) ->
                    val isLast = idx == segments.lastIndex
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isLast) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onNavigate(targetPath) }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isLast) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    if (!isLast) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            if (storageSpace != null && storageSpace.second > 0L) {
                val (free, total) = storageSpace
                val usedFraction = ((total - free).toFloat() / total.toFloat()).coerceIn(0f, 1f)
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    PieProgressRing(
                        fraction = usedFraction,
                        color = MaterialTheme.colorScheme.primary,
                        size = 22.dp,
                        strokeWidth = 3.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = FileUtils.formatSize(free),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListItem(
    item: FileItem,
    isSelected: Boolean,
    compact: Boolean = false,
    showThumbnails: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleCheck: () -> Unit
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
    } else {
        Color.Transparent
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(
                start = 16.dp,
                end = 8.dp,
                top = if (compact) 6.dp else 10.dp,
                bottom = if (compact) 6.dp else 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileThumbnail(item = item, showThumbnails = showThumbnails, sizeDp = if (compact) 36 else 44)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!compact) {
                Spacer(modifier = Modifier.height(2.dp))
                val subtitle = remember(item.isDirectory, item.childCount, item.formattedSize, item.size, item.formattedDate, item.lastModified) {
                    buildString {
                        if (item.isDirectory) {
                            val c = item.childCount
                            append(
                                when {
                                    c == null -> "Carpeta"
                                    c >= 1000 -> "1000+ elementos"
                                    else -> "$c elementos"
                                }
                            )
                        } else {
                            append(item.formattedSize.ifEmpty { FileUtils.formatSize(item.size) })
                        }
                        val dateText = item.formattedDate.ifEmpty { if (item.lastModified > 0L) FileUtils.formatDate(item.lastModified) else "" }
                        if (dateText.isNotEmpty() && dateText != "—") {
                            append("  ·  ")
                            append(dateText)
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        CxFastRowCheckbox(checked = isSelected, onClick = onToggleCheck)
    }
}

/**
 * Lightweight 1-node Material 3 selection checkbox for 120Hz file list scrolling.
 * Avoids Material's multi-node TriStateCheckbox animation state overhead across hundreds of rows.
 */
@Composable
private fun CxFastRowCheckbox(
    checked: Boolean,
    onClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val outline = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics {
                role = Role.Checkbox
                selected = checked
                contentDescription = if (checked) "Quitar selección" else "Seleccionar"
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
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Seleccionado",
                    tint = onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridItem(
    item: FileItem,
    isSelected: Boolean,
    hideFilename: Boolean = false,
    showThumbnails: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleCheck: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(
            modifier = Modifier.padding(if (hideFilename) 4.dp else 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                FileThumbnailContent(item = item, showThumbnails = showThumbnails, iconSizeDp = 54)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.25f))
                        .clickable { onToggleCheck() },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Seleccionado",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            if (!hideFilename) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (item.isDirectory) {
                        val c = item.childCount
                        when {
                            c == null -> "Carpeta"
                            c >= 1000 -> "1000+ ítems"
                            else -> "$c ítems"
                        }
                    } else {
                        item.formattedSize.ifEmpty { FileUtils.formatSize(item.size) }
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FileThumbnail(item: FileItem, showThumbnails: Boolean = true, sizeDp: Int = 46) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        FileThumbnailContent(item = item, showThumbnails = showThumbnails, iconSizeDp = sizeDp)
    }
}

@Composable
private fun FileThumbnailContent(item: FileItem, showThumbnails: Boolean, iconSizeDp: Int) {
    when {
        showThumbnails && !item.isRemote && item.category == FileCategory.IMAGE -> {
            val context = LocalContext.current
            val request = remember(item.path, item.lastModified) {
                ImageRequest.Builder(context)
                    .data(item.contentUri ?: File(item.path))
                    .size(192, 192)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        showThumbnails && !item.isRemote && item.category == FileCategory.VIDEO -> {
            val cacheKey = "vid:${item.path}:${item.lastModified}"
            var videoThumb by remember(cacheKey) { mutableStateOf<Bitmap?>(ThumbnailMemoryCache.get(cacheKey)) }
            LaunchedEffect(cacheKey) {
                if (videoThumb == null) {
                    videoThumb = ThumbnailMemoryCache.getOrLoadVideoThumbnail(item.path, item.lastModified)
                }
            }
            if (videoThumb != null) {
                Image(
                    bitmap = videoThumb!!.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CxIcons.CustomFileGlyph(fileName = item.name, category = item.category, size = iconSizeDp.dp)
            }
        }
        else -> {
            CxIcons.CustomFileGlyph(fileName = item.name, category = item.category, size = iconSizeDp.dp)
        }
    }
}

@Composable
fun CxPasteBottomBar(
    clipboard: ClipboardState,
    canCreateFolder: Boolean,
    onPaste: () -> Unit,
    onNewFolder: () -> Unit,
    onCancel: () -> Unit
) {
    val verb = if (clipboard.operation == ClipboardOperation.COPY) "Copiar" else "Mover"
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.heightIn(min = 80.dp)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cancelar", style = MaterialTheme.typography.labelLarge)
                }
                if (canCreateFolder) {
                    TextButton(
                        onClick = onNewFolder,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Carpeta", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Button(
                    onClick = onPaste,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Pegar (${clipboard.items.size})", style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(
                text = "$verb ${clipboard.items.size} elemento(s) — navega al destino y pulsa Pegar",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            )
        }
    }
}

/**
 * Material 3 standard Bottom Action Bar for multi-selection (80dp container height,
 * >= 48dp x 64dp touch targets, 26dp icons, 12sp labelMedium typography).
 */
@Composable
fun SelectionActionBottomBar(
    visible: Boolean,
    isRemote: Boolean,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMoreClick: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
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
                    ActionBarButton(Icons.Rounded.ContentCopy, "Copiar", onCopy, Modifier.weight(1f))
                    ActionBarButton(Icons.AutoMirrored.Rounded.DriveFileMove, "Mover", onMove, Modifier.weight(1f))
                    ActionBarButton(Icons.Rounded.DriveFileRenameOutline, "Renombrar", onRename, Modifier.weight(1f))
                    ActionBarButton(Icons.Rounded.Delete, "Eliminar", onDelete, Modifier.weight(1f))
                    ActionBarButton(Icons.Rounded.MoreVert, "Más", onMoreClick, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ActionBarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxViewSortBottomSheet(
    settings: AppSettings,
    canApplyPerFolder: Boolean = false,
    hasFolderOverride: Boolean = false,
    onViewModeChange: (ViewMode, applyToFolderOnly: Boolean) -> Unit,
    onGridColumnsChange: (Int) -> Unit,
    onHideGridFilenameChange: (Boolean) -> Unit,
    onShowThumbnailsChange: (Boolean) -> Unit,
    onSortChange: (SortField, SortOrder, applyToFolderOnly: Boolean) -> Unit,
    onShowHiddenChange: (Boolean) -> Unit,
    onFoldersFirstChange: (Boolean) -> Unit,
    onResetFolderOverride: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var applyToFolderOnly by remember(hasFolderOverride) { mutableStateOf(hasFolderOverride) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vista y ordenación", style = MaterialTheme.typography.titleLarge)
                if (hasFolderOverride) {
                    TextButton(onClick = {
                        applyToFolderOnly = false
                        onResetFolderOverride()
                    }) { Text("Usar global") }
                }
            }

            if (canApplyPerFolder) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Aplicar solo a esta carpeta", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = "Recuerda la vista y ordenación de este directorio",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = applyToFolderOnly, onCheckedChange = { applyToFolderOnly = it })
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Diseño", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ViewMode.entries.forEachIndexed { idx, mode ->
                        val icon = when (mode) {
                            ViewMode.LIST -> Icons.AutoMirrored.Rounded.ViewList
                            ViewMode.COMPACT_LIST -> Icons.Rounded.ViewHeadline
                            ViewMode.GRID -> Icons.Rounded.GridView
                        }
                        SegmentedButton(
                            selected = settings.viewMode == mode,
                            onClick = { onViewModeChange(mode, canApplyPerFolder && applyToFolderOnly) },
                            shape = SegmentedButtonDefaults.itemShape(idx, ViewMode.entries.size),
                            icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        ) { Text(mode.label, maxLines = 1) }
                    }
                }
                if (settings.viewMode == ViewMode.GRID) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Columnas:", style = MaterialTheme.typography.bodyMedium)
                        listOf(2, 3, 4).forEach { col ->
                            FilterChip(
                                selected = settings.gridColumns == col,
                                onClick = { onGridColumnsChange(col) },
                                label = { Text("$col") }
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Ocultar nombres en cuadrícula", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = settings.hideGridFilename, onCheckedChange = onHideGridFilenameChange)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ordenar por", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SortField.entries.forEach { field ->
                        FilterChip(
                            selected = settings.sortField == field,
                            onClick = { onSortChange(field, settings.sortOrder, canApplyPerFolder && applyToFolderOnly) },
                            label = { Text(field.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SortOrder.entries.forEachIndexed { idx, order ->
                        SegmentedButton(
                            selected = settings.sortOrder == order,
                            onClick = { onSortChange(settings.sortField, order, canApplyPerFolder && applyToFolderOnly) },
                            shape = SegmentedButtonDefaults.itemShape(idx, SortOrder.entries.size)
                        ) { Text(if (order == SortOrder.ASCENDING) "Ascendente ▲" else "Descendente ▼") }
                    }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Mostrar archivos ocultos", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = settings.showHiddenFiles, onCheckedChange = onShowHiddenChange)
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Mostrar miniaturas", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = settings.showThumbnails, onCheckedChange = onShowThumbnailsChange)
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Carpetas primero", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = settings.foldersFirst, onCheckedChange = onFoldersFirstChange)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxSelectionMoreBottomSheet(
    selectedItems: List<FileItem>,
    showOpenParent: Boolean,
    isRemote: Boolean = false,
    onDownloadToDownloads: () -> Unit = {},
    onShare: () -> Unit,
    onCompressAndShare: () -> Unit,
    onOpenWith: (FileItem) -> Unit,
    onOpenAs: (FileItem) -> Unit,
    onEditAsText: (FileItem) -> Unit,
    onOpenParent: (FileItem) -> Unit,
    onCompress: () -> Unit,
    onExtractHere: (FileItem) -> Unit,
    onExtractSubfolder: (FileItem) -> Unit,
    onToggleHide: () -> Unit,
    onBookmarkFolder: (FileItem) -> Unit,
    onCopyPath: (String) -> Unit,
    onProperties: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    val single = selectedItems.singleOrNull()
    val isArchive = !isRemote && single != null && !single.isDirectory && FileUtils.isArchiveFile(single.name)
    val hasFiles = selectedItems.any { !it.isDirectory }
    val allHidden = selectedItems.isNotEmpty() && selectedItems.all { it.name.startsWith(".") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            item {
                Text(
                    text = single?.name ?: "${selectedItems.size} elementos seleccionados",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider()
            }
            if (isRemote) {
                item {
                    ListItem(
                        headlineContent = { Text("Descargar a Descargas") },
                        supportingContent = { Text("Guarda los elementos seleccionados en el dispositivo") },
                        leadingContent = { Icon(Icons.Rounded.Download, null) },
                        modifier = Modifier.clickable { onDismiss(); onDownloadToDownloads() }
                    )
                }
            } else {
                if (hasFiles) {
                    item {
                        ListItem(
                            headlineContent = { Text("Compartir") },
                            leadingContent = { Icon(Icons.Rounded.Share, null) },
                            modifier = Modifier.clickable { onDismiss(); onShare() }
                        )
                    }
                }
                item {
                    ListItem(
                        headlineContent = { Text("Comprimir y compartir") },
                        leadingContent = { Icon(Icons.Rounded.FolderZip, null) },
                        modifier = Modifier.clickable { onDismiss(); onCompressAndShare() }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("Comprimir (.zip)") },
                        leadingContent = { Icon(Icons.Rounded.FolderZip, null) },
                        modifier = Modifier.clickable { onDismiss(); onCompress() }
                    )
                }
                if (isArchive) {
                    item {
                        ListItem(
                            headlineContent = { Text("Extraer en subcarpeta") },
                            leadingContent = { Icon(Icons.Rounded.Unarchive, null) },
                            modifier = Modifier.clickable { onDismiss(); onExtractSubfolder(single) }
                        )
                    }
                    item {
                        ListItem(
                            headlineContent = { Text("Extraer aquí") },
                            leadingContent = { Icon(Icons.Rounded.Unarchive, null) },
                            modifier = Modifier.clickable { onDismiss(); onExtractHere(single) }
                        )
                    }
                }
                item {
                    ListItem(
                        headlineContent = { Text(if (allHidden) "Mostrar (quitar punto)" else "Ocultar") },
                        leadingContent = { Icon(Icons.Rounded.VisibilityOff, null) },
                        modifier = Modifier.clickable { onDismiss(); onToggleHide() }
                    )
                }
            }
            if (single != null && !single.isDirectory) {
                item {
                    ListItem(
                        headlineContent = { Text("Abrir con...") },
                        leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        modifier = Modifier.clickable { onDismiss(); onOpenWith(single) }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("Abrir como...") },
                        leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        modifier = Modifier.clickable { onDismiss(); onOpenAs(single) }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text("Editar como texto") },
                        leadingContent = { Icon(Icons.Rounded.Edit, null) },
                        modifier = Modifier.clickable { onDismiss(); onEditAsText(single) }
                    )
                }
            }
            if (!isRemote && showOpenParent && single != null) {
                item {
                    ListItem(
                        headlineContent = { Text("Abrir ubicación") },
                        leadingContent = { Icon(Icons.Rounded.FolderOpen, null) },
                        modifier = Modifier.clickable { onDismiss(); onOpenParent(single) }
                    )
                }
            }
            if (!isRemote && single != null && single.isDirectory) {
                item {
                    ListItem(
                        headlineContent = { Text("Añadir a favoritos") },
                        leadingContent = { Icon(Icons.Rounded.BookmarkAdd, null) },
                        modifier = Modifier.clickable { onDismiss(); onBookmarkFolder(single) }
                    )
                }
            }
            if (single != null) {
                item {
                    ListItem(
                        headlineContent = { Text("Copiar ruta") },
                        leadingContent = { Icon(Icons.Rounded.Link, null) },
                        modifier = Modifier.clickable { onDismiss(); onCopyPath(single.path) }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(if (isRemote) "Propiedades" else "Propiedades y checksums") },
                        leadingContent = { Icon(Icons.Rounded.Info, null) },
                        modifier = Modifier.clickable { onDismiss(); onProperties(single) }
                    )
                }
            }
        }
    }
}

/**
 * Quick multi-folder switcher sheet ("Carpetas abiertas" — CX Explorer `openwindows_menu.xml` parity).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxOpenLocationsBottomSheet(
    currentDestination: ScreenDestination,
    openLocations: List<ScreenDestination>,
    onSelect: (ScreenDestination) -> Unit,
    onRemove: (ScreenDestination) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Carpetas abiertas (${openLocations.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                HorizontalDivider()
            }
            items(openLocations) { loc ->
                val isCurrent = loc == currentDestination
                val (label, subtitle, isRemoteLoc) = when (loc) {
                    is ScreenDestination.LocalBrowser -> Triple(
                        File(loc.path).name.ifBlank { "Almacenamiento" },
                        loc.path,
                        false
                    )
                    is ScreenDestination.RemoteBrowser -> Triple(
                        loc.location.name,
                        "${loc.location.protocol.label} · ${loc.currentPath}",
                        true
                    )
                    else -> Triple("Carpeta", "", false)
                }
                ListItem(
                    headlineContent = {
                        Text(
                            text = label,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    supportingContent = {
                        Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    leadingContent = {
                        Icon(
                            imageVector = if (isRemoteLoc) Icons.Rounded.Dns else Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Activa",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                IconButton(onClick = { onRemove(loc) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Quitar", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    },
                    modifier = Modifier.clickable {
                        onDismiss()
                        if (!isCurrent) onSelect(loc)
                    }
                )
            }
        }
    }
}

/**
 * Exact CX Explorer `dialog_batch_rename.xml` modernized as a Material 3 Full-Screen Dialog
 * with stable Scaffold + LazyColumn + imePadding() (zero keyboard relayout wobble).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxBatchRenameDialog(
    items: List<FileItem>,
    onConfirm: (BatchRenameSpec) -> Unit,
    onDismiss: () -> Unit
) {
    var namePattern by remember { mutableStateOf("[Nombre]_[Número fijo]") }
    var extPattern by remember { mutableStateOf("[Ext]") }
    var startNumText by remember { mutableStateOf("1") }
    var paddingText by remember { mutableStateOf("2") }
    var findText by remember { mutableStateOf("") }
    var replaceWith by remember { mutableStateOf("") }

    val spec = BatchRenameSpec(
        namePattern = namePattern,
        extensionPattern = extPattern,
        startNumber = startNumText.toIntOrNull() ?: 1,
        paddingDigits = paddingText.toIntOrNull() ?: 2,
        findText = findText,
        replaceWith = replaceWith
    )
    val preview = remember(items, spec) { FileUtils.computeBatchRenamePreview(items, spec) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = { Text("Renombrado en lote (${items.size})") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancelar")
                        }
                    },
                    actions = {
                        FilledTonalButton(
                            onClick = { onConfirm(spec) },
                            modifier = Modifier.padding(end = 12.dp)
                        ) { Text("Renombrar") }
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "preview") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Vista previa", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            preview.take(6).forEach { (item, newName) ->
                                Text(
                                    text = "${item.name}  →  $newName",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (preview.size > 6) {
                                Text(
                                    text = "… y ${preview.size - 6} más",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item(key = "chips") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = false, onClick = { namePattern += "[Nombre]" }, label = { Text("Nombre") })
                        FilterChip(selected = false, onClick = { namePattern += "[Número]" }, label = { Text("Número") })
                        FilterChip(selected = false, onClick = { namePattern += "[Número fijo]" }, label = { Text("01") })
                    }
                }
                item(key = "pattern") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = namePattern,
                            onValueChange = { namePattern = it },
                            label = { Text("Patrón nombre") },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = extPattern,
                            onValueChange = { extPattern = it },
                            label = { Text("Ext.") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item(key = "numbers") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = startNumText,
                            onValueChange = { startNumText = it.filter(Char::isDigit) },
                            label = { Text("Inicio") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = paddingText,
                            onValueChange = { paddingText = it.filter(Char::isDigit) },
                            label = { Text("Dígitos") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item(key = "find_replace") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = findText,
                            onValueChange = { findText = it },
                            label = { Text("Buscar") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceWith,
                            onValueChange = { replaceWith = it },
                            label = { Text("Reemplazar") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/** Exact CX Explorer `dialog_overwrite_file.xml` conflict resolution dialog! */
@Composable
fun CxConflictResolutionDialog(
    prompt: ConflictPrompt,
    onResolve: (ConflictAction, applyToAll: Boolean) -> Unit
) {
    var applyToAll by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { onResolve(ConflictAction.CANCEL, false) },
        title = { Text("El archivo ya existe") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(File(prompt.destinationFile).name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Origen: ${FileUtils.formatSize(prompt.sourceSize)} · ${FileUtils.formatDate(prompt.sourceModified)}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "Destino: ${FileUtils.formatSize(prompt.destSize)} · ${FileUtils.formatDate(prompt.destModified)}",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = applyToAll, onCheckedChange = { applyToAll = it })
                    Text("Aplicar a todos", style = MaterialTheme.typography.bodyMedium)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onResolve(ConflictAction.OVERWRITE, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Sobrescribir")
                    }
                    OutlinedButton(onClick = { onResolve(ConflictAction.OVERWRITE_IF_NEWER, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Sobrescribir solo si es más reciente")
                    }
                    OutlinedButton(onClick = { onResolve(ConflictAction.RENAME, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Renombrar automáticamente")
                    }
                    OutlinedButton(onClick = { onResolve(ConflictAction.SKIP, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Omitir")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { onResolve(ConflictAction.CANCEL, false) }) { Text("Cancelar") }
        }
    )
}

@Composable
fun CxOperationProgressDialog(
    progress: FileOperationProgress,
    onCancel: () -> Unit
) {
    val fraction = if (progress.totalCount > 0) {
        (progress.processedCount.toFloat() / progress.totalCount.toFloat()).coerceIn(0f, 1f)
    } else 0f

    AlertDialog(
        onDismissRequest = {},
        title = { Text(progress.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(progress.currentFileName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${progress.processedCount} / ${progress.totalCount}", style = MaterialTheme.typography.labelSmall)
                    if (progress.totalBytes > 0L) {
                        Text(
                            "${FileUtils.formatSize(progress.bytesProcessed)} / ${FileUtils.formatSize(progress.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancelar") }
        }
    )
}

/** Exact CX Explorer `dialog_search_filter.xml` (Filter by Type, Date, Size)! */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxSearchFilterSheet(
    current: SearchFilter,
    onApply: (SearchFilter) -> Unit,
    onDismiss: () -> Unit
) {
    var category by remember(current) { mutableStateOf(current.category) }
    var dateFilter by remember(current) { mutableStateOf(current.dateFilter) }
    var sizeFilter by remember(current) { mutableStateOf(current.sizeFilter) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Filtros de búsqueda", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    onApply(SearchFilter())
                    onDismiss()
                }) { Text("Restablecer") }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Tipo de archivo", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = category == null, onClick = { category = null }, label = { Text("Todos") })
                    listOf(
                        FileCategory.IMAGE, FileCategory.VIDEO, FileCategory.AUDIO,
                        FileCategory.DOCUMENT, FileCategory.APK, FileCategory.ARCHIVE, FileCategory.CODE
                    ).forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat.label) })
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Fecha de modificación", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchDateFilter.entries.forEach { df ->
                        FilterChip(selected = dateFilter == df, onClick = { dateFilter = df }, label = { Text(df.label) })
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Tamaño", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchSizeFilter.entries.forEach { sf ->
                        FilterChip(selected = sizeFilter == sf, onClick = { sizeFilter = sf }, label = { Text(sf.label) })
                    }
                }
            }

            Button(
                onClick = {
                    onApply(SearchFilter(category, dateFilter, sizeFilter))
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Aplicar filtros") }
        }
    }
}

@Composable
fun CxCompressDialog(
    initialName: String,
    onConfirm: (name: String, password: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var usePassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Comprimir en ZIP") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre del archivo .zip") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Proteger con contraseña (AES-256)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = usePassword, onCheckedChange = { usePassword = it })
                }
                if (usePassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Contraseña") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim(), if (usePassword && password.isNotBlank()) password else null) },
                enabled = name.isNotBlank() && (!usePassword || password.isNotBlank())
            ) { Text("Comprimir") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun CxOpenAsDialog(
    item: FileItem,
    onPickMime: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Abrir como") },
        text = {
            Column {
                listOf(
                    "Texto" to "text/plain",
                    "Imagen" to "image/*",
                    "Audio" to "audio/*",
                    "Vídeo" to "video/*",
                    "Otro (*/*)" to "*/*"
                ).forEach { (label, mime) ->
                    ListItem(
                        headlineContent = { Text(label) },
                        modifier = Modifier.clickable { onDismiss(); onPickMime(mime) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun InputNameDialog(
    title: String,
    label: String,
    initialValue: String = "",
    supportingText: String? = null,
    confirmText: String = "Aceptar",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!supportingText.isNullOrBlank()) {
                    Text(supportingText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }, enabled = text.isNotBlank()) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertiesBottomSheet(
    state: PropertiesState,
    onCopied: (String) -> Unit,
    onDismiss: () -> Unit
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FileThumbnail(item = state.item, sizeDp = 42)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.item.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (state.item.isDirectory) "Carpeta" else state.item.mimeType,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
            }
            item {
                PropertyCopyRow("Ubicación", state.item.path) {
                    clipboard.setText(AnnotatedString(state.item.path))
                    onCopied("Ruta copiada")
                }
            }
            item {
                if (state.item.isDirectory && state.isCalculatingSize) {
                    Column {
                        Text("Tamaño", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Calculando… ${FileUtils.formatSize(state.computedSize)} (${state.childFileCount ?: 0} archivos)",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else {
                    PropertyRow(
                        "Tamaño",
                        if (state.item.isDirectory) {
                            "${FileUtils.formatSize(state.computedSize)} (${state.childFileCount ?: 0} archivos)"
                        } else {
                            "${FileUtils.formatSize(state.computedSize)} (${state.computedSize} bytes)"
                        }
                    )
                }
            }
            item { PropertyRow("Última modificación", FileUtils.formatDate(state.item.lastModified)) }
            item {
                PropertyRow(
                    "Permisos",
                    "${if (state.item.canRead) "Lectura" else "Sin lectura"} · ${if (state.item.canWrite) "Escritura" else "Solo lectura"}"
                )
            }
            state.exif?.let { exif ->
                item {
                    val details = listOfNotNull(exif.resolution, exif.cameraModel, exif.dateTaken, exif.iso).joinToString(" · ")
                    if (details.isNotEmpty()) PropertyRow("EXIF", details)
                }
            }
            if (state.isComputingHash) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Calculando MD5, SHA-1 y SHA-256...", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                state.md5?.let { hash ->
                    item {
                        PropertyCopyRow("MD5", hash, mono = true) {
                            clipboard.setText(AnnotatedString(hash)); onCopied("MD5 copiado")
                        }
                    }
                }
                state.sha1?.let { hash ->
                    item {
                        PropertyCopyRow("SHA-1", hash, mono = true) {
                            clipboard.setText(AnnotatedString(hash)); onCopied("SHA-1 copiado")
                        }
                    }
                }
                state.sha256?.let { hash ->
                    item {
                        PropertyCopyRow("SHA-256", hash, mono = true) {
                            clipboard.setText(AnnotatedString(hash)); onCopied("SHA-256 copiado")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun PropertyCopyRow(label: String, value: String, mono: Boolean = false, onCopy: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                text = value,
                style = if (mono) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar $label", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun ArchivePreviewDialog(
    state: ArchivePreviewState,
    onExtract: (createSubfolder: Boolean, password: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(state.archiveFile.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "${state.entries.size} entradas · ${FileUtils.formatSize(state.archiveSizeBytes)}${if (state.isEncrypted) " · Cifrado" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.isEncrypted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Contraseña del archivo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    items(state.entries) { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                                contentDescription = null,
                                tint = if (entry.isDirectory) CatFolderColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!entry.isDirectory) {
                                Text(
                                    text = FileUtils.formatSize(entry.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onExtract(true, password.ifBlank { null }) }) { Text("Extraer") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onExtract(false, password.ifBlank { null }) }) { Text("Aquí") }
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
        }
    )
}
