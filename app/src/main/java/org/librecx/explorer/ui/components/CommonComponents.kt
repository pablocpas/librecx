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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.AttachFile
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
import androidx.compose.material.icons.rounded.SaveAlt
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import org.librecx.explorer.R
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
import org.librecx.explorer.ui.state.PickRequest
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
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val usedFraction = if (breakdown.totalBytes > 0) {
        (breakdown.usedBytes.toDouble() / breakdown.totalBytes).coerceIn(0.0, 1.0)
    } else {
        0.0
    }
    val segments = listOf(
        breakdown.imagesBytes to CatImagesColor,
        breakdown.videosBytes to CatVideosColor,
        breakdown.audioBytes to CatAudioColor,
        breakdown.documentsBytes to CatDocumentsColor,
        breakdown.archivesAndApksBytes to CatArchivesColor,
        breakdown.appsBytes to CatAppsColor,
        breakdown.otherBytes to CatOtherColor
    ).filter { it.first > 0L }.ifEmpty { listOf(breakdown.usedBytes to primaryColor) }
    val segmentBytes = segments.sumOf { (bytes, _) -> bytes.toDouble() }

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(11.dp)
                .clip(CircleShape)
        ) {
            drawRect(trackColor)
            if (usedFraction == 0.0 || segmentBytes <= 0.0) return@Canvas

            val usedWidth = size.width * usedFraction
            var previousEdge = 0f
            var cumulativeBytes = 0.0
            for ((bytes, color) in segments) {
                cumulativeBytes += bytes
                val edge = (usedWidth * cumulativeBytes / segmentBytes).roundToInt().toFloat()
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - edge else previousEdge
                drawRect(
                    color = color,
                    topLeft = Offset(left, 0f),
                    size = Size(edge - previousEdge, size.height)
                )
                previousEdge = edge
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            LegendDot(stringResource(R.string.cat_images), CatImagesColor)
            LegendDot(stringResource(R.string.cat_videos), CatVideosColor)
            LegendDot(stringResource(R.string.cat_audio), CatAudioColor)
            LegendDot(stringResource(R.string.cat_docs_short), CatDocumentsColor)
            LegendDot(stringResource(R.string.cat_apps_short), CatAppsColor)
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
    rootLabel: String = stringResource(R.string.label_storage),
    storageSpace: Pair<Long, Long>? = null,
    onGoHome: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    LaunchedEffect(path, scrollState.maxValue) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }
    val segments = remember(path, rootPath, rootLabel) {
        val list = mutableListOf<Pair<String, String>>()
        val normalizedRoot = rootPath.trimEnd('/')
        if (normalizedRoot.isNotEmpty() && (path == normalizedRoot || path.startsWith("$normalizedRoot/"))) {
            list.add(rootLabel to rootPath)
            val relative = path.removePrefix(normalizedRoot).trim('/')
            if (relative.isNotEmpty()) {
                var acc = normalizedRoot
                for (part in relative.split('/')) {
                    acc = "$acc/$part"
                    list.add(part to acc)
                }
            }
        } else {
            list.add(rootLabel.ifBlank { "/" } to "/")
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
                    contentDescription = stringResource(R.string.label_home),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = onNavigateUp, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = stringResource(R.string.browser_up_level),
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
    remoteLocationId: String? = null,
    remoteThumbLoader: (suspend (FileItem) -> Bitmap?)? = null,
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
        FileThumbnail(
            item = item,
            showThumbnails = showThumbnails,
            sizeDp = if (compact) 36 else 44,
            remoteLocationId = remoteLocationId,
            remoteThumbLoader = remoteThumbLoader
        )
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
                val dirLabel = if (item.isDirectory) {
                    val c = item.childCount
                    when {
                        c == null -> stringResource(R.string.label_folder)
                        c >= 1000 -> stringResource(R.string.browser_items_over_1000)
                        else -> stringResource(R.string.browser_items_count, c)
                    }
                } else ""
                val subtitle = remember(item.isDirectory, dirLabel, item.formattedSize, item.size, item.formattedDate, item.lastModified) {
                    buildString {
                        if (item.isDirectory) {
                            append(dirLabel)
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
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.action_selected),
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
    remoteLocationId: String? = null,
    remoteThumbLoader: (suspend (FileItem) -> Bitmap?)? = null,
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
                FileThumbnailContent(
                    item = item,
                    showThumbnails = showThumbnails,
                    iconSizeDp = 54,
                    remoteLocationId = remoteLocationId,
                    remoteThumbLoader = remoteThumbLoader
                )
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
                            contentDescription = stringResource(R.string.action_selected),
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
                            c == null -> stringResource(R.string.label_folder)
                            c >= 1000 -> stringResource(R.string.browser_items_over_1000)
                            else -> stringResource(R.string.browser_items_count, c)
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
fun FileThumbnail(
    item: FileItem,
    showThumbnails: Boolean = true,
    sizeDp: Int = 46,
    remoteLocationId: String? = null,
    remoteThumbLoader: (suspend (FileItem) -> Bitmap?)? = null
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        FileThumbnailContent(
            item = item,
            showThumbnails = showThumbnails,
            iconSizeDp = sizeDp,
            remoteLocationId = remoteLocationId,
            remoteThumbLoader = remoteThumbLoader
        )
    }
}

@Composable
private fun FileThumbnailContent(
    item: FileItem,
    showThumbnails: Boolean,
    iconSizeDp: Int,
    remoteLocationId: String? = null,
    remoteThumbLoader: (suspend (FileItem) -> Bitmap?)? = null
) {
    when {
        showThumbnails && item.isRemote && item.category == FileCategory.IMAGE && remoteThumbLoader != null && remoteLocationId != null -> {
            val cacheKey = ThumbnailMemoryCache.remoteThumbKey(remoteLocationId, item.path, item.lastModified, item.size)
            var remoteThumb by remember(cacheKey) { mutableStateOf<Bitmap?>(ThumbnailMemoryCache.get(cacheKey)) }
            LaunchedEffect(cacheKey) {
                if (remoteThumb == null) {
                    remoteThumb = remoteThumbLoader(item)
                }
            }
            if (remoteThumb != null) {
                Image(
                    bitmap = remoteThumb!!.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CxIcons.CustomFileGlyph(fileName = item.name, category = item.category, size = iconSizeDp.dp)
            }
        }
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
    onCancel: () -> Unit,
    isHome: Boolean = false
) {
    val isImport = clipboard.operation == ClipboardOperation.IMPORT
    val verb = stringResource(if (clipboard.operation == ClipboardOperation.MOVE) R.string.action_move else R.string.action_copy)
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
                    Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.labelLarge)
                }
                if (canCreateFolder) {
                    TextButton(
                        onClick = onNewFolder,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.label_folder), style = MaterialTheme.typography.labelLarge)
                    }
                }
                Button(
                    onClick = onPaste,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    val (icon, label) = when {
                        isImport && isHome -> Icons.Rounded.FolderOpen to stringResource(R.string.action_choose_folder)
                        isImport -> Icons.Rounded.SaveAlt to stringResource(R.string.action_save_here_count, clipboard.items.size)
                        else -> Icons.Rounded.ContentPaste to stringResource(R.string.action_paste_count, clipboard.items.size)
                    }
                    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(
                text = if (isImport) {
                    val names = clipboard.items.joinToString(", ") { it.name }
                    stringResource(R.string.import_hint, clipboard.items.size) + "\n" + names
                } else {
                    stringResource(R.string.clipboard_hint, verb, clipboard.items.size)
                },
                maxLines = if (isImport) 3 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            )
        }
    }
}

/**
 * Banner shown on every screen while LibreCX works as a file picker for another app
 * (CX Explorer PickerActivity parity). Closing it cancels the request.
 */
@Composable
fun CxPickerBanner(request: PickRequest, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Rounded.AttachFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (request.allowMultiple) R.string.picker_title_multiple else R.string.picker_title_single
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                request.callerLabel?.let { caller ->
                    Text(
                        text = stringResource(R.string.picker_requested_by, caller),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onCancel) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

/** Bottom bar that confirms a multi-file selection in picker mode. */
@Composable
fun CxPickConfirmBar(selectedCount: Int, onConfirm: () -> Unit, onClear: () -> Unit) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_cancel), style = MaterialTheme.typography.labelLarge)
            }
            Button(onClick = onConfirm, enabled = selectedCount > 0, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_select_count, selectedCount), style = MaterialTheme.typography.labelLarge)
            }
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
                    ActionBarButton(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy), onCopy, Modifier.weight(1f))
                    ActionBarButton(Icons.AutoMirrored.Rounded.DriveFileMove, stringResource(R.string.action_move), onMove, Modifier.weight(1f))
                    ActionBarButton(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.action_rename), onRename, Modifier.weight(1f))
                    ActionBarButton(Icons.Rounded.Delete, stringResource(R.string.action_delete), onDelete, Modifier.weight(1f))
                    ActionBarButton(Icons.Rounded.MoreVert, stringResource(R.string.action_more), onMoreClick, Modifier.weight(1f))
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
                Text(stringResource(R.string.browser_view_and_sort), style = MaterialTheme.typography.titleLarge)
                if (hasFolderOverride) {
                    TextButton(onClick = {
                        applyToFolderOnly = false
                        onResetFolderOverride()
                    }) { Text(stringResource(R.string.view_use_global)) }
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
                            Text(stringResource(R.string.view_apply_folder_only), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = stringResource(R.string.view_apply_folder_sub),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = applyToFolderOnly, onCheckedChange = { applyToFolderOnly = it })
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.view_layout), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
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
                        ) { Text(stringResource(mode.labelRes), maxLines = 1) }
                    }
                }
                if (settings.viewMode == ViewMode.GRID) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.view_columns), style = MaterialTheme.typography.bodyMedium)
                        listOf(2, 3, 4).forEach { col ->
                            FilterChip(
                                selected = settings.gridColumns == col,
                                onClick = { onGridColumnsChange(col) },
                                label = { Text("$col") }
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.view_hide_grid_names), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = settings.hideGridFilename, onCheckedChange = onHideGridFilenameChange)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.view_sort_by), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SortField.entries.forEach { field ->
                        FilterChip(
                            selected = settings.sortField == field,
                            onClick = { onSortChange(field, settings.sortOrder, canApplyPerFolder && applyToFolderOnly) },
                            label = { Text(stringResource(field.labelRes)) },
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
                        ) { Text(stringResource(if (order == SortOrder.ASCENDING) R.string.sort_ascending_arrow else R.string.sort_descending_arrow)) }
                    }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.view_show_hidden), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = settings.showHiddenFiles, onCheckedChange = onShowHiddenChange)
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.view_show_thumbnails), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = settings.showThumbnails, onCheckedChange = onShowThumbnailsChange)
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.view_folders_first), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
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
    onDismiss: () -> Unit,
    onAddToHomeScreen: (FileItem) -> Unit = {}
) {
    val single = selectedItems.singleOrNull()
    val isArchive = !isRemote && single != null && !single.isDirectory && FileUtils.isArchiveFile(single.name)
    val hasFiles = selectedItems.any { !it.isDirectory }
    val allHidden = selectedItems.isNotEmpty() && selectedItems.all { it.name.startsWith(".") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            item {
                Text(
                    text = single?.name ?: stringResource(R.string.more_selected_count, selectedItems.size),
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
                        headlineContent = { Text(stringResource(R.string.more_download_to_downloads)) },
                        supportingContent = { Text(stringResource(R.string.more_download_to_downloads_sub)) },
                        leadingContent = { Icon(Icons.Rounded.Download, null) },
                        modifier = Modifier.clickable { onDismiss(); onDownloadToDownloads() }
                    )
                }
            } else {
                if (hasFiles) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.action_share)) },
                            leadingContent = { Icon(Icons.Rounded.Share, null) },
                            modifier = Modifier.clickable { onDismiss(); onShare() }
                        )
                    }
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.more_compress_and_share)) },
                        leadingContent = { Icon(Icons.Rounded.FolderZip, null) },
                        modifier = Modifier.clickable { onDismiss(); onCompressAndShare() }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.more_compress_zip)) },
                        leadingContent = { Icon(Icons.Rounded.FolderZip, null) },
                        modifier = Modifier.clickable { onDismiss(); onCompress() }
                    )
                }
                if (isArchive) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.more_extract_subfolder)) },
                            leadingContent = { Icon(Icons.Rounded.Unarchive, null) },
                            modifier = Modifier.clickable { onDismiss(); onExtractSubfolder(single) }
                        )
                    }
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.more_extract_here)) },
                            leadingContent = { Icon(Icons.Rounded.Unarchive, null) },
                            modifier = Modifier.clickable { onDismiss(); onExtractHere(single) }
                        )
                    }
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(if (allHidden) R.string.more_unhide else R.string.more_hide)) },
                        leadingContent = { Icon(Icons.Rounded.VisibilityOff, null) },
                        modifier = Modifier.clickable { onDismiss(); onToggleHide() }
                    )
                }
            }
            if (single != null && !single.isDirectory) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_open_with_dots)) },
                        leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        modifier = Modifier.clickable { onDismiss(); onOpenWith(single) }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_open_as)) },
                        leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        modifier = Modifier.clickable { onDismiss(); onOpenAs(single) }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.more_edit_as_text)) },
                        leadingContent = { Icon(Icons.Rounded.Edit, null) },
                        modifier = Modifier.clickable { onDismiss(); onEditAsText(single) }
                    )
                }
            }
            if (!isRemote && showOpenParent && single != null) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.more_open_location)) },
                        leadingContent = { Icon(Icons.Rounded.FolderOpen, null) },
                        modifier = Modifier.clickable { onDismiss(); onOpenParent(single) }
                    )
                }
            }
            if (!isRemote && single != null && single.isDirectory) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.browser_add_bookmark)) },
                        leadingContent = { Icon(Icons.Rounded.BookmarkAdd, null) },
                        modifier = Modifier.clickable { onDismiss(); onBookmarkFolder(single) }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_add_to_home)) },
                        leadingContent = { Icon(Icons.Rounded.AddToHomeScreen, null) },
                        modifier = Modifier.clickable { onDismiss(); onAddToHomeScreen(single) }
                    )
                }
            }
            if (single != null) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.more_copy_path)) },
                        leadingContent = { Icon(Icons.Rounded.Link, null) },
                        modifier = Modifier.clickable { onDismiss(); onCopyPath(single.path) }
                    )
                }
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(if (isRemote) R.string.action_properties else R.string.more_properties_checksums)) },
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
                        text = stringResource(R.string.browser_open_folders_count, openLocations.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                HorizontalDivider()
            }
            items(openLocations) { loc ->
                val isCurrent = loc == currentDestination
                val storageLabel = stringResource(R.string.label_storage)
                val folderLabel = stringResource(R.string.label_folder)
                val (label, subtitle, isRemoteLoc) = when (loc) {
                    is ScreenDestination.LocalBrowser -> Triple(
                        File(loc.path).name.ifBlank { storageLabel },
                        loc.path,
                        false
                    )
                    is ScreenDestination.RemoteBrowser -> Triple(
                        loc.location.name,
                        "${stringResource(loc.location.protocol.labelRes)} · ${loc.currentPath}",
                        true
                    )
                    else -> Triple(folderLabel, "", false)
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
                                    contentDescription = stringResource(R.string.action_active),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                IconButton(onClick = { onRemove(loc) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_remove), modifier = Modifier.size(18.dp))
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
                    title = { Text(stringResource(R.string.batch_rename_title, items.size)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                        }
                    },
                    actions = {
                        FilledTonalButton(
                            onClick = { onConfirm(spec) },
                            modifier = Modifier.padding(end = 12.dp)
                        ) { Text(stringResource(R.string.action_rename)) }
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
                            Text(stringResource(R.string.batch_rename_preview), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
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
                                    text = stringResource(R.string.batch_rename_more, preview.size - 6),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item(key = "chips") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = false, onClick = { namePattern += "[Nombre]" }, label = { Text(stringResource(R.string.sort_name)) })
                        FilterChip(selected = false, onClick = { namePattern += "[Número]" }, label = { Text(stringResource(R.string.batch_rename_number)) })
                        FilterChip(selected = false, onClick = { namePattern += "[Número fijo]" }, label = { Text("01") })
                    }
                }
                item(key = "pattern") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = namePattern,
                            onValueChange = { namePattern = it },
                            label = { Text(stringResource(R.string.batch_rename_pattern)) },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = extPattern,
                            onValueChange = { extPattern = it },
                            label = { Text(stringResource(R.string.batch_rename_ext)) },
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
                            label = { Text(stringResource(R.string.batch_rename_start)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = paddingText,
                            onValueChange = { paddingText = it.filter(Char::isDigit) },
                            label = { Text(stringResource(R.string.batch_rename_digits)) },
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
                            label = { Text(stringResource(R.string.batch_rename_find)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = replaceWith,
                            onValueChange = { replaceWith = it },
                            label = { Text(stringResource(R.string.batch_rename_replace)) },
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
        title = { Text(stringResource(R.string.conflict_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(File(prompt.destinationFile).name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.conflict_source, FileUtils.formatSize(prompt.sourceSize), FileUtils.formatDate(prompt.sourceModified)),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.conflict_dest, FileUtils.formatSize(prompt.destSize), FileUtils.formatDate(prompt.destModified)),
                    style = MaterialTheme.typography.bodySmall
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = applyToAll, onCheckedChange = { applyToAll = it })
                    Text(stringResource(R.string.conflict_apply_all), style = MaterialTheme.typography.bodyMedium)
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onResolve(ConflictAction.OVERWRITE, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.conflict_overwrite))
                    }
                    OutlinedButton(onClick = { onResolve(ConflictAction.OVERWRITE_IF_NEWER, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.conflict_overwrite_newer))
                    }
                    OutlinedButton(onClick = { onResolve(ConflictAction.RENAME, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.conflict_auto_rename))
                    }
                    OutlinedButton(onClick = { onResolve(ConflictAction.SKIP, applyToAll) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.conflict_skip))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { onResolve(ConflictAction.CANCEL, false) }) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun CxOperationProgressDialog(
    progress: FileOperationProgress,
    onCancel: () -> Unit,
    onBackground: (() -> Unit)? = null
) {
    val fraction = when {
        progress.totalBytes > 0L -> (progress.bytesProcessed.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
        progress.totalCount > 0 -> (progress.processedCount.toFloat() / progress.totalCount.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }

    AlertDialog(
        onDismissRequest = { onBackground?.invoke() },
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
        confirmButton = {
            if (onBackground != null) {
                TextButton(onClick = onBackground) { Text(stringResource(R.string.action_background)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun CxMinimizedTransferBanner(
    progress: FileOperationProgress,
    onExpand: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fraction = when {
        progress.totalBytes > 0L -> (progress.bytesProcessed.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f)
        progress.totalCount > 0 -> (progress.processedCount.toFloat() / progress.totalCount.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clickable(onClick = onExpand)
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = progress.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${progress.currentFileName} (${progress.processedCount}/${progress.totalCount})",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel), modifier = Modifier.size(18.dp))
                }
            }
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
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
                Text(stringResource(R.string.search_filters_title), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    onApply(SearchFilter())
                    onDismiss()
                }) { Text(stringResource(R.string.action_reset)) }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.search_file_type), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = category == null, onClick = { category = null }, label = { Text(stringResource(R.string.action_all)) })
                    listOf(
                        FileCategory.IMAGE, FileCategory.VIDEO, FileCategory.AUDIO,
                        FileCategory.DOCUMENT, FileCategory.APK, FileCategory.ARCHIVE, FileCategory.CODE
                    ).forEach { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(stringResource(cat.labelRes)) })
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.search_modified_date), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchDateFilter.entries.forEach { df ->
                        FilterChip(selected = dateFilter == df, onClick = { dateFilter = df }, label = { Text(stringResource(df.labelRes)) })
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.sort_size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchSizeFilter.entries.forEach { sf ->
                        FilterChip(selected = sizeFilter == sf, onClick = { sizeFilter = sf }, label = { Text(stringResource(sf.labelRes)) })
                    }
                }
            }

            Button(
                onClick = {
                    onApply(SearchFilter(category, dateFilter, sizeFilter))
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.search_apply_filters)) }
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
        title = { Text(stringResource(R.string.zip_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.zip_filename_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.zip_password_protect), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = usePassword, onCheckedChange = { usePassword = it })
                }
                if (usePassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.net_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false
                        ),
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
            ) { Text(stringResource(R.string.action_compress)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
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
        title = { Text(stringResource(R.string.action_open_as_title)) },
        text = {
            Column {
                listOf(
                    R.string.open_as_text to "text/plain",
                    R.string.open_as_image to "image/*",
                    R.string.open_as_audio to "audio/*",
                    R.string.open_as_video to "video/*",
                    R.string.open_as_other to "*/*"
                ).forEach { (labelRes, mime) ->
                    ListItem(
                        headlineContent = { Text(stringResource(labelRes)) },
                        modifier = Modifier.clickable { onDismiss(); onPickMime(mime) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
fun InputNameDialog(
    title: String,
    label: String,
    initialValue: String = "",
    supportingText: String? = null,
    confirmText: String = stringResource(R.string.action_ok),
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
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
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
    val context = LocalContext.current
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
                            text = if (state.item.isDirectory) stringResource(R.string.label_folder) else state.item.mimeType,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
            }
            item {
                val pathCopiedMsg = stringResource(R.string.props_path_copied)
                PropertyCopyRow(stringResource(R.string.props_location), state.item.path) {
                    clipboard.setText(AnnotatedString(state.item.path))
                    onCopied(pathCopiedMsg)
                }
            }
            item {
                if (state.item.isDirectory && state.isCalculatingSize) {
                    Column {
                        Text(stringResource(R.string.sort_size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.props_calculating, FileUtils.formatSize(state.computedSize), state.childFileCount ?: 0),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                } else {
                    PropertyRow(
                        stringResource(R.string.sort_size),
                        if (state.item.isDirectory) {
                            stringResource(R.string.props_folder_size, FileUtils.formatSize(state.computedSize), state.childFileCount ?: 0)
                        } else {
                            stringResource(R.string.props_file_size, FileUtils.formatSize(state.computedSize), state.computedSize)
                        }
                    )
                }
            }
            item { PropertyRow(stringResource(R.string.props_last_modified), FileUtils.formatDate(state.item.lastModified)) }
            item {
                PropertyRow(
                    stringResource(R.string.props_permissions),
                    "${stringResource(if (state.item.canRead) R.string.props_readable else R.string.props_not_readable)} · ${stringResource(if (state.item.canWrite) R.string.props_writable else R.string.props_readonly)}"
                )
            }
            state.exif?.let { exif ->
                item {
                    val details = listOfNotNull(exif.resolution, exif.cameraModel, exif.dateTaken, exif.iso).joinToString(" · ")
                    if (details.isNotEmpty()) PropertyRow(stringResource(R.string.viewer_exif), details)
                }
            }
            if (state.isComputingHash) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.props_calculating_hashes), style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                state.md5?.let { hash ->
                    item {
                        val msg = stringResource(R.string.props_hash_copied, "MD5")
                        PropertyCopyRow("MD5", hash, mono = true) {
                            clipboard.setText(AnnotatedString(hash)); onCopied(msg)
                        }
                    }
                }
                state.sha1?.let { hash ->
                    item {
                        val msg = stringResource(R.string.props_hash_copied, "SHA-1")
                        PropertyCopyRow("SHA-1", hash, mono = true) {
                            clipboard.setText(AnnotatedString(hash)); onCopied(msg)
                        }
                    }
                }
                state.sha256?.let { hash ->
                    item {
                        val msg = stringResource(R.string.props_hash_copied, "SHA-256")
                        PropertyCopyRow("SHA-256", hash, mono = true) {
                            clipboard.setText(AnnotatedString(hash)); onCopied(msg)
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
            Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.props_copy_hash, label), modifier = Modifier.size(18.dp))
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
                    stringResource(R.string.archive_entries_summary, state.entries.size, FileUtils.formatSize(state.archiveSizeBytes)) +
                        if (state.isEncrypted) stringResource(R.string.archive_encrypted_tag) else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.isEncrypted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.archive_password_hint)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    items(state.entries, key = { "${it.name}:${it.isDirectory}" }) { entry ->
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
            Button(onClick = { onExtract(true, password.ifBlank { null }) }) { Text(stringResource(R.string.action_extract)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onExtract(false, password.ifBlank { null }) }) { Text(stringResource(R.string.action_here)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
            }
        }
    )
}
