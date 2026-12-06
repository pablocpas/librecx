package org.librecx.explorer.ui.components

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.librecx.explorer.R
import org.librecx.explorer.data.model.AppSettings
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.NetworkLocation
import org.librecx.explorer.data.repository.FileUtils
import org.librecx.explorer.data.repository.HybridMediaDataSourceFactory
import org.librecx.explorer.data.repository.RemoteFileRepository
import org.librecx.explorer.service.AudioPlaybackService
import org.librecx.explorer.ui.state.ImageViewerState
import org.librecx.explorer.ui.state.MediaPlayerState
import org.librecx.explorer.ui.state.TextEditorState
import java.io.File
import kotlin.math.roundToInt

/**
 * CX Explorer Pro Image Viewer:
 * Pinch-to-zoom, pan, rotate 90°, slideshow auto-advance, real EXIF info sheet,
 * direct remote SMB/WebDAV image preview, set as Wallpaper (official system cropper), share & open with.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerDialog(
    state: ImageViewerState,
    onIndexChange: (Int) -> Unit,
    onSetWallpaper: (File) -> Unit,
    onShare: (FileItem) -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    val item = state.items.getOrNull(state.currentIndex) ?: return
    val resolvedFile = remember(item.path, state.resolvedLocalPath) {
        if (item.isRemote) state.resolvedLocalPath?.let { File(it) } else File(item.path)
    }
    var scale by remember(item.path) { mutableFloatStateOf(1f) }
    var offset by remember(item.path) { mutableStateOf(Offset.Zero) }
    var rotation by remember(item.path) { mutableFloatStateOf(0f) }
    var slideshowActive by remember { mutableStateOf(false) }
    var showExifSheet by remember { mutableStateOf(false) }

    LaunchedEffect(slideshowActive, state.currentIndex) {
        if (slideshowActive && state.items.size > 1) {
            delay(3500L)
            val next = (state.currentIndex + 1) % state.items.size
            onIndexChange(next)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (item.isRemote && state.isLoadingRemote) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    AsyncImage(
                        model = item.contentUri ?: resolvedFile ?: File(item.path),
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(item.path) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f)
                                    offset = if (scale > 1f) offset + pan else Offset.Zero
                                }
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y,
                                rotationZ = rotation
                            )
                    )
                }

                TopAppBar(
                    title = {
                        Column {
                            Text(item.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${state.currentIndex + 1} / ${state.items.size} · ${FileUtils.formatSize(item.size)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.LightGray
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = Color.White)
                        }
                    },
                    actions = {
                        IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                            Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = stringResource(R.string.viewer_rotate), tint = Color.White)
                        }
                        if (state.items.size > 1) {
                            IconButton(onClick = { slideshowActive = !slideshowActive }) {
                                Icon(
                                    Icons.Rounded.Slideshow,
                                    contentDescription = stringResource(R.string.viewer_slideshow),
                                    tint = if (slideshowActive) MaterialTheme.colorScheme.primary else Color.White
                                )
                            }
                        }
                        if (resolvedFile != null) {
                            IconButton(onClick = { onSetWallpaper(resolvedFile) }) {
                                Icon(Icons.Rounded.Wallpaper, contentDescription = stringResource(R.string.viewer_wallpaper), tint = Color.White)
                            }
                        }
                        IconButton(onClick = { showExifSheet = true }) {
                            Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.viewer_exif), tint = Color.White)
                        }
                        if (resolvedFile != null) {
                            IconButton(onClick = { onShare(item.copy(path = resolvedFile.absolutePath, isRemote = false)) }) {
                                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share), tint = Color.White)
                            }
                        }
                        if (!item.isRemote) {
                            IconButton(onClick = { onOpenExternal(item) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.action_open_with), tint = Color.White)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black.copy(alpha = 0.62f))
                )

                if (state.items.size > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.6f))
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { slideshowActive = false; onIndexChange(state.currentIndex - 1) },
                            enabled = state.currentIndex > 0
                        ) { Text(stringResource(R.string.action_previous), color = Color.White) }
                        if (slideshowActive) {
                            Text(stringResource(R.string.viewer_slideshow_active), style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                        }
                        TextButton(
                            onClick = { slideshowActive = false; onIndexChange(state.currentIndex + 1) },
                            enabled = state.currentIndex < state.items.lastIndex
                        ) { Text(stringResource(R.string.action_next), color = Color.White) }
                    }
                }
            }
        }
    }

    if (showExifSheet) {
        val exif = state.exif
        ModalBottomSheet(onDismissRequest = { showExifSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.viewer_image_info_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                HorizontalDivider()
                ExifLine(stringResource(R.string.viewer_file), item.name)
                ExifLine(stringResource(R.string.viewer_path), item.path)
                ExifLine(stringResource(R.string.sort_size), FileUtils.formatSize(item.size))
                exif?.resolution?.let { ExifLine(stringResource(R.string.viewer_resolution), it) }
                exif?.dateTaken?.let { ExifLine(stringResource(R.string.viewer_date_taken), it) }
                val camera = listOfNotNull(exif?.cameraMake, exif?.cameraModel).joinToString(" ").trim()
                if (camera.isNotEmpty()) ExifLine(stringResource(R.string.viewer_camera), camera)
                val exposure = listOfNotNull(exif?.aperture, exif?.exposureTime, exif?.iso, exif?.focalLength).joinToString(" · ")
                if (exposure.isNotEmpty()) ExifLine(stringResource(R.string.viewer_exposure), exposure)
            }
        }
    }
}

@Composable
private fun ExifLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private data class ViewerLineChunk(
    val displayLineNumber: String,
    val text: String
)

private const val MAX_VIEWER_CHUNK_CHARS = 2_000

private fun splitIntoSafeViewerChunks(content: String): List<ViewerLineChunk> {
    if (content.isEmpty()) return listOf(ViewerLineChunk("1", ""))
    val rawLines = content.split('\n')
    val result = ArrayList<ViewerLineChunk>(rawLines.size)
    rawLines.forEachIndexed { idx, line ->
        val num = (idx + 1).toString()
        if (line.length <= MAX_VIEWER_CHUNK_CHARS) {
            result.add(ViewerLineChunk(num, line))
        } else {
            var pos = 0
            while (pos < line.length) {
                val end = minOf(pos + MAX_VIEWER_CHUNK_CHARS, line.length)
                result.add(ViewerLineChunk(if (pos == 0) num else "", line.substring(pos, end)))
                pos = end
            }
        }
    }
    return result
}

/**
 * Built-in Text & Code Editor + Virtualized Large-File Viewer:
 * - Normal files: editable with Search, Line Numbers, Word Wrap, Font Size, Charset selector, and unsaved confirmation.
 * - Large files: opens safely in a virtualized read-only LazyColumn viewer (chunking ultra-long lines to prevent
 *   OOM / StaticLayout crashes) with direct "Abrir con otra app" handoff and zero risk of truncating original files.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorDialog(
    state: TextEditorState,
    settings: AppSettings,
    onSave: (String) -> Unit,
    onReloadCharset: (String) -> Unit,
    onUpdatePrefs: (wordWrap: Boolean, lineNumbers: Boolean, fontSize: Int) -> Unit,
    onOpenExternal: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val isReadOnlyLarge = state.isReadOnlyLargeFile || state.isTruncated
    var content by remember(state.file.absolutePath, state.charsetName, state.content) { mutableStateOf(state.content) }
    val viewerChunks = remember(content, isReadOnlyLarge) {
        if (isReadOnlyLarge) splitIntoSafeViewerChunks(content) else emptyList()
    }
    val lineCount = remember(content) { content.count { it == '\n' } + 1 }
    val displayedSize = remember(state.totalFileBytes, content) {
        if (state.totalFileBytes > 0L) state.totalFileBytes else content.length.toLong()
    }
    val isDirty = !isReadOnlyLarge && content != state.content
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var currentMatchIndex by remember { mutableIntStateOf(0) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showUnsavedConfirm by remember { mutableStateOf(false) }

    val matchingChunkIndices = remember(viewerChunks, searchQuery, isReadOnlyLarge) {
        if (!isReadOnlyLarge || searchQuery.isEmpty()) emptyList()
        else viewerChunks.indices.filter { viewerChunks[it].text.contains(searchQuery, ignoreCase = true) }
    }

    val matchOffsets = remember(content, searchQuery, isReadOnlyLarge) {
        if (isReadOnlyLarge || searchQuery.isEmpty()) emptyList()
        else {
            val hits = mutableListOf<Int>()
            var idx = content.indexOf(searchQuery, ignoreCase = true)
            while (idx >= 0) {
                hits.add(idx)
                idx = content.indexOf(searchQuery, idx + searchQuery.length, ignoreCase = true)
            }
            hits
        }
    }

    val matchTotal = if (isReadOnlyLarge) matchingChunkIndices.size else matchOffsets.size
    val viewerListState = rememberLazyListState()

    LaunchedEffect(currentMatchIndex, matchingChunkIndices, isReadOnlyLarge) {
        if (isReadOnlyLarge && matchingChunkIndices.isNotEmpty()) {
            val target = matchingChunkIndices[currentMatchIndex.coerceIn(0, matchingChunkIndices.lastIndex)]
            viewerListState.animateScrollToItem(target)
        }
    }

    val attemptClose = {
        if (isDirty) showUnsavedConfirm = true else onDismiss()
    }

    Dialog(
        onDismissRequest = attemptClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = if (isDirty) "${state.file.name} *" else state.file.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val linesLabel = if (state.isTruncated) {
                                stringResource(R.string.editor_lines_plus, lineCount)
                            } else {
                                stringResource(R.string.editor_lines, lineCount)
                            }
                            val readOnlySuffix = if (isReadOnlyLarge) stringResource(R.string.editor_readonly_suffix) else ""
                            val subtitle = buildString {
                                append(FileUtils.formatSize(displayedSize))
                                append(" · ")
                                append(state.charsetName)
                                append(" · ")
                                append(linesLabel)
                                append(readOnlySuffix)
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = attemptClose) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.editor_search_in_file))
                        }
                        IconButton(onClick = onOpenExternal) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.action_open_with_other_app))
                        }
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.editor_settings))
                        }
                        if (!isReadOnlyLarge) {
                            FilledTonalButton(
                                onClick = { onSave(content) },
                                enabled = !state.isSaving,
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_save))
                            }
                        }
                    }
                )

                if (isReadOnlyLarge) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = if (state.isTruncated) {
                                    stringResource(R.string.editor_large_truncated_banner, FileUtils.formatSize(displayedSize))
                                } else {
                                    stringResource(R.string.editor_large_readonly_banner, FileUtils.formatSize(displayedSize))
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onOpenExternal) {
                                Text(stringResource(R.string.action_open_with))
                            }
                        }
                    }
                }

                if (showSearchBar) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it; currentMatchIndex = 0 },
                                placeholder = { Text(stringResource(R.string.editor_search_placeholder)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (matchTotal == 0) "0/0" else "${currentMatchIndex + 1}/$matchTotal",
                                style = MaterialTheme.typography.labelMedium
                            )
                            IconButton(
                                enabled = matchTotal > 0,
                                onClick = {
                                    currentMatchIndex = if (currentMatchIndex <= 0) matchTotal - 1 else currentMatchIndex - 1
                                }
                            ) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.action_previous)) }
                            IconButton(
                                enabled = matchTotal > 0,
                                onClick = {
                                    currentMatchIndex = (currentMatchIndex + 1) % matchTotal
                                }
                            ) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.action_next)) }
                        }
                    }
                }

                if (isReadOnlyLarge) {
                    val textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = settings.textEditorFontSize.sp,
                        lineHeight = (settings.textEditorFontSize + 6).sp
                    )
                    val horizontalScroll = rememberScrollState()
                    val activeMatchChunkIdx = matchingChunkIndices.getOrNull(currentMatchIndex)
                    SelectionContainer(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = viewerListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .then(if (!settings.textEditorWordWrap) Modifier.horizontalScroll(horizontalScroll) else Modifier)
                        ) {
                            itemsIndexed(viewerChunks) { idx, chunk ->
                                val isActiveMatch = idx == activeMatchChunkIdx && searchQuery.isNotEmpty()
                                val rowBg = if (isActiveMatch) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    Color.Transparent
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg, RoundedCornerShape(4.dp))
                                        .padding(vertical = 1.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (settings.textEditorLineNumbers) {
                                        Text(
                                            text = chunk.displayLineNumber,
                                            style = textStyle,
                                            color = MaterialTheme.colorScheme.outline,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .widthIn(min = 44.dp)
                                                .padding(end = 10.dp)
                                        )
                                    }
                                    Text(
                                        text = chunk.text,
                                        style = textStyle,
                                        softWrap = settings.textEditorWordWrap,
                                        modifier = if (settings.textEditorWordWrap) Modifier.weight(1f) else Modifier
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val verticalScrollState = rememberScrollState()
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .verticalScroll(verticalScrollState)
                    ) {
                        if (settings.textEditorLineNumbers) {
                            val gutterText = remember(lineCount) { (1..lineCount).joinToString("\n") }
                            Text(
                                text = gutterText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = settings.textEditorFontSize.sp,
                                    lineHeight = (settings.textEditorFontSize + 6).sp
                                ),
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        OutlinedTextField(
                            value = content,
                            onValueChange = { content = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = settings.textEditorFontSize.sp,
                                lineHeight = (settings.textEditorFontSize + 6).sp
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .then(if (!settings.textEditorWordWrap) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                        )
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.editor_settings_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.editor_word_wrap), modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.textEditorWordWrap,
                        onCheckedChange = { onUpdatePrefs(it, settings.textEditorLineNumbers, settings.textEditorFontSize) }
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.editor_line_numbers), modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.textEditorLineNumbers,
                        onCheckedChange = { onUpdatePrefs(settings.textEditorWordWrap, it, settings.textEditorFontSize) }
                    )
                }
                Column {
                    Text(stringResource(R.string.editor_font_size, settings.textEditorFontSize), style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = settings.textEditorFontSize.toFloat(),
                        onValueChange = { onUpdatePrefs(settings.textEditorWordWrap, settings.textEditorLineNumbers, it.toInt()) },
                        valueRange = 10f..24f,
                        steps = 13
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.editor_charset), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("UTF-8", "ISO-8859-1", "UTF-16").forEach { cs ->
                            FilterChip(
                                selected = state.charsetName == cs,
                                onClick = { onReloadCharset(cs); showSettingsSheet = false },
                                label = { Text(cs) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUnsavedConfirm) {
        AlertDialog(
            onDismissRequest = { showUnsavedConfirm = false },
            title = { Text(stringResource(R.string.editor_unsaved_title)) },
            text = { Text(stringResource(R.string.editor_unsaved_msg, state.file.name)) },
            confirmButton = {
                Button(onClick = { showUnsavedConfirm = false; onSave(content) }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showUnsavedConfirm = false; onDismiss() }) { Text(stringResource(R.string.editor_dont_save)) }
                    TextButton(onClick = { showUnsavedConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
                }
            }
        )
    }
}

/**
 * Built-in Media3 ExoPlayer Video & Background Audio Player (Google Media3 Best Practices):
 * - Video mode: ExoPlayer + PlayerView, playback speed (0.5x–2x), hold-to-2x boost, double-tap seek ±10s,
 *   side swipe gestures for brightness (left) & volume (right), auto external .srt/.vtt subtitles, resume position!
 * - Audio mode: Official Media3 MediaSessionService (AudioPlaybackService) via MediaController for true
 *   background playback, lock-screen controls, notification & Bluetooth headset support!
 */
@OptIn(ExperimentalMaterial3Api::class)
@AndroidOptIn(UnstableApi::class)
@Composable
fun BuiltInMediaPlayerDialog(
    state: MediaPlayerState,
    remoteRepo: RemoteFileRepository,
    locationLookup: (String) -> NetworkLocation?,
    playbackPositions: Map<String, Long>,
    onSavePlaybackPosition: (mediaKey: String, positionMs: Long, durationMs: Long) -> Unit,
    onIndexChange: (Int) -> Unit,
    onShare: (FileItem) -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    if (state.isVideo) {
        VideoPlayerDialogContent(
            state = state,
            remoteRepo = remoteRepo,
            locationLookup = locationLookup,
            playbackPositions = playbackPositions,
            onSavePlaybackPosition = onSavePlaybackPosition,
            onIndexChange = onIndexChange,
            onOpenExternal = onOpenExternal,
            onDismiss = onDismiss
        )
    } else {
        BackgroundAudioPlayerDialogContent(
            state = state,
            onIndexChange = onIndexChange,
            onShare = onShare,
            onOpenExternal = onOpenExternal,
            onDismiss = onDismiss
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@AndroidOptIn(UnstableApi::class)
@Composable
private fun VideoPlayerDialogContent(
    state: MediaPlayerState,
    remoteRepo: RemoteFileRepository,
    locationLookup: (String) -> NetworkLocation?,
    playbackPositions: Map<String, Long>,
    onSavePlaybackPosition: (mediaKey: String, positionMs: Long, durationMs: Long) -> Unit,
    onIndexChange: (Int) -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(appContext) { appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val currentItem = state.items.getOrNull(state.currentIndex) ?: return

    val currentLocationLookup by rememberUpdatedState(locationLookup)
    val currentOnSavePos by rememberUpdatedState(onSavePlaybackPosition)
    val currentOnIndexChange by rememberUpdatedState(onIndexChange)
    val currentIndexState by rememberUpdatedState(state.currentIndex)
    val currentItemCount by rememberUpdatedState(state.items.size)
    val currentPathState by rememberUpdatedState(currentItem.path)

    val exoPlayer = remember {
        val dsFactory = HybridMediaDataSourceFactory(appContext, remoteRepo) { id -> currentLocationLookup(id) }
        ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .build()
            .apply { playWhenReady = true }
    }

    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var isHolding2x by remember { mutableStateOf(false) }
    var expandVideo by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var playbackError by remember(currentItem.path) { mutableStateOf<String?>(null) }
    var hudMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // isBrightness to label
    var loadedMediaPath by remember { mutableStateOf<String?>(null) }
    var endedMediaPath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hudMessage) {
        if (hudMessage != null) {
            delay(1100L)
            hudMessage = null
        }
    }

    LaunchedEffect(currentItem.path) {
        playbackError = null
        endedMediaPath = null
        val uri = currentItem.contentUri?.let { Uri.parse(it) } ?: Uri.fromFile(File(currentItem.path))
        val mediaBuilder = MediaItem.Builder().setMediaId(currentItem.path).setUri(uri)

        // Auto-discover external .srt / .vtt subtitles next to local video files
        if (!currentItem.isRemote) {
            val subtitleConfig = withContext(Dispatchers.IO) {
                val vidFile = File(currentItem.path)
                val parent = vidFile.parentFile ?: return@withContext null
                val base = vidFile.nameWithoutExtension
                val srt = File(parent, "$base.srt").takeIf { it.exists() }
                val vtt = File(parent, "$base.vtt").takeIf { it.exists() }
                val sub = srt ?: vtt ?: return@withContext null
                val mime = if (sub.extension.equals("vtt", true)) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(sub))
                    .setMimeType(mime)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            }
            if (subtitleConfig != null) {
                mediaBuilder.setSubtitleConfigurations(listOf(subtitleConfig))
            }
        }

        val savedPos = playbackPositions[currentItem.path] ?: 0L
        exoPlayer.setMediaItem(mediaBuilder.build(), savedPos.coerceAtLeast(0L))
        loadedMediaPath = currentItem.path
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
    }

    LaunchedEffect(playbackSpeed, isHolding2x) {
        val effective = if (isHolding2x) 2.0f else playbackSpeed
        exoPlayer.playbackParameters = PlaybackParameters(effective)
    }

    val resources = LocalResources.current
    val videoErrorFallback = stringResource(R.string.video_playback_error)

    DisposableEffect(exoPlayer, currentItem.path) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                playbackError = error.localizedMessage ?: videoErrorFallback
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    endedMediaPath = currentItem.path
                    currentOnSavePos(currentItem.path, 0L, exoPlayer.duration.coerceAtLeast(0L))
                    if (currentItemCount > 1) {
                        currentOnIndexChange((currentIndexState + 1) % currentItemCount)
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            // Only save position if this exact item was loaded and hasn't already ended/reset to 0
            if (loadedMediaPath == currentItem.path && endedMediaPath != currentItem.path) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                currentOnSavePos(currentItem.path, pos, dur)
            }
            exoPlayer.removeListener(listener)
        }
    }

    // Pause video and save playback position when app moves to background (CX Explorer parity)
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
                val activePath = currentPathState
                if (loadedMediaPath == activePath && endedMediaPath != activePath) {
                    currentOnSavePos(activePath, exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Restore window brightness and release ExoPlayer when dialog closes!
    DisposableEffect(Unit) {
        val originalBrightness = activity?.window?.attributes?.screenBrightness
        onDispose {
            if (originalBrightness != null) {
                activity.window?.let { win ->
                    val lp = win.attributes
                    lp.screenBrightness = originalBrightness
                    win.attributes = lp
                }
            }
            exoPlayer.release()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = true
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { view ->
                        view.resizeMode = if (expandVideo) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        } else {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    onRelease = { view ->
                        view.player = null
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = { tapOffset ->
                                    val delta = if (tapOffset.x < size.width / 2f) -10_000L else 10_000L
                                    exoPlayer.seekTo((exoPlayer.currentPosition + delta).coerceAtLeast(0L))
                                },
                                onPress = {
                                    var boosted = false
                                    try {
                                        val releaseTask = kotlinx.coroutines.withTimeoutOrNull(350L) {
                                            tryAwaitRelease()
                                        }
                                        if (releaseTask == null) {
                                            boosted = true
                                            isHolding2x = true
                                            tryAwaitRelease()
                                        }
                                    } finally {
                                        if (boosted) isHolding2x = false
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            var startBrightness = 0.5f
                            var startVolume = 0.5f
                            var isLeftSide = true
                            var accumulatedDelta = 0f
                            detectVerticalDragGestures(
                                onDragStart = { startOffset ->
                                    isLeftSide = startOffset.x < size.width / 2f
                                    accumulatedDelta = 0f
                                    startBrightness = activity?.window?.attributes?.screenBrightness
                                        ?.takeIf { it in 0.01f..1f } ?: 0.5f
                                    val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                                    val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7
                                    startVolume = curVol.toFloat() / maxVol.toFloat()
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    accumulatedDelta -= dragAmount
                                    val deltaFrac = accumulatedDelta / (size.height * 0.65f).coerceAtLeast(1f)
                                    if (isLeftSide) {
                                        val next = (startBrightness + deltaFrac).coerceIn(0.05f, 1f)
                                        activity?.window?.let { win ->
                                            val lp = win.attributes
                                            lp.screenBrightness = next
                                            win.attributes = lp
                                        }
                                        hudMessage = true to resources.getString(R.string.video_brightness, (next * 100f).roundToInt())
                                    } else {
                                        val am = audioManager ?: return@detectVerticalDragGestures
                                        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        val nextFrac = (startVolume + deltaFrac).coerceIn(0f, 1f)
                                        val nextVol = (nextFrac * maxVol).roundToInt().coerceIn(0, maxVol)
                                        am.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                        hudMessage = false to resources.getString(R.string.video_volume, (nextFrac * 100f).roundToInt())
                                    }
                                }
                            )
                        }
                )

                TopAppBar(
                    title = {
                        Text(currentItem.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close), tint = Color.White)
                        }
                    },
                    actions = {
                        Box {
                            TextButton(onClick = { showSpeedMenu = true }) {
                                Text("${playbackSpeed}x", color = Color.White)
                            }
                            DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                    DropdownMenuItem(
                                        text = { Text("${spd}x") },
                                        onClick = { playbackSpeed = spd; showSpeedMenu = false }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { expandVideo = !expandVideo }) {
                            Icon(Icons.Rounded.AspectRatio, contentDescription = stringResource(R.string.video_fit_screen), tint = Color.White)
                        }
                        if (!currentItem.isRemote) {
                            IconButton(onClick = { onOpenExternal(currentItem) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.action_open_with), tint = Color.White)
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black.copy(alpha = 0.55f))
                )

                if (isHolding2x) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 72.dp)
                    ) {
                        Text(
                            text = "2.0x »",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                }

                hudMessage?.let { (isBrightness, label) ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.Black.copy(alpha = 0.75f),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isBrightness) Icons.Rounded.Brightness6 else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label, color = Color.White, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }

                playbackError?.let { errMsg ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(errMsg, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                            if (!currentItem.isRemote) {
                                FilledTonalButton(onClick = { onOpenExternal(currentItem) }) {
                                    Text(stringResource(R.string.action_open_with_other_app))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackgroundAudioPlayerDialogContent(
    state: MediaPlayerState,
    onIndexChange: (Int) -> Unit,
    onShare: (FileItem) -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currentItem = state.items.getOrNull(state.currentIndex) ?: return

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var repeatOne by remember { mutableStateOf(false) }
    var shuffleEnabled by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showPlaylistSheet by remember { mutableStateOf(false) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val latestIndex by rememberUpdatedState(state.currentIndex)
    val latestItems by rememberUpdatedState(state.items)
    val latestOnIndexChange by rememberUpdatedState(onIndexChange)

    DisposableEffect(context) {
        var disposed = false
        val token = SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                if (disposed) return@addListener
                runCatching { future.get() }.onSuccess { ctrl ->
                    if (disposed) return@onSuccess
                    controller = ctrl
                    val targetUris = latestItems.map { track ->
                        (track.contentUri ?: Uri.fromFile(File(track.path)).toString())
                    }
                    // CX Explorer parity: if AudioPlaybackService is ALREADY playing this exact playlist/track,
                    // reconnect seamlessly without resetting playback position back to 0:00!
                    val existingUris = (0 until ctrl.mediaItemCount).mapNotNull { i ->
                        ctrl.getMediaItemAt(i).localConfiguration?.uri?.toString()
                    }
                    if (existingUris == targetUris && ctrl.currentMediaItemIndex == latestIndex && ctrl.playbackState != Player.STATE_IDLE) {
                        isPlaying = ctrl.isPlaying
                        positionMs = ctrl.currentPosition.coerceAtLeast(0L)
                        durationMs = ctrl.duration.coerceAtLeast(0L)
                    } else {
                        val mediaItems = latestItems.map { track ->
                            val uri = track.contentUri?.let { Uri.parse(it) } ?: Uri.fromFile(File(track.path))
                            MediaItem.Builder()
                                .setUri(uri)
                                .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(track.name)
                                        .setArtist("LibreCX")
                                        .build()
                                )
                                .build()
                        }
                        ctrl.setMediaItems(mediaItems, latestIndex, 0L)
                        ctrl.prepare()
                        ctrl.playWhenReady = true
                    }
                }
            },
            ContextCompat.getMainExecutor(context)
        )
        onDispose {
            disposed = true
            // Keep AudioPlaybackService alive so music continues playing in background + lock-screen!
            MediaController.releaseFuture(future)
            controller = null
        }
    }

    LaunchedEffect(controller, state.currentIndex) {
        val ctrl = controller ?: return@LaunchedEffect
        if (ctrl.currentMediaItemIndex != state.currentIndex && state.currentIndex in 0 until ctrl.mediaItemCount) {
            ctrl.seekTo(state.currentIndex, 0L)
            ctrl.play()
        }
    }

    LaunchedEffect(controller, playbackSpeed) {
        controller?.playbackParameters = PlaybackParameters(playbackSpeed)
    }

    LaunchedEffect(controller, repeatOne) {
        controller?.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_ALL
    }

    LaunchedEffect(controller, shuffleEnabled) {
        controller?.shuffleModeEnabled = shuffleEnabled
    }

    DisposableEffect(controller) {
        val ctrl = controller
        if (ctrl == null) return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = ctrl.currentMediaItemIndex
                if (idx in latestItems.indices && idx != latestIndex) {
                    latestOnIndexChange(idx)
                }
            }
        }
        isPlaying = ctrl.isPlaying
        ctrl.addListener(listener)
        onDispose { ctrl.removeListener(listener) }
    }

    LaunchedEffect(controller) {
        val ctrl = controller ?: return@LaunchedEffect
        while (true) {
            if (!isScrubbing) {
                positionMs = ctrl.currentPosition.coerceAtLeast(0L)
            }
            durationMs = ctrl.duration.coerceAtLeast(0L)
            delay(400L)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.audio_player_title))
                            Text(
                                stringResource(R.string.audio_background_active),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.audio_minimize))
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            controller?.stop()
                            controller?.clearMediaItems()
                            onDismiss()
                        }) {
                            Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.action_stop))
                        }
                        IconButton(onClick = { showPlaylistSheet = true }) {
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = stringResource(R.string.audio_tracks))
                        }
                        if (!currentItem.isRemote) {
                            IconButton(onClick = { onShare(currentItem) }) {
                                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                            }
                            IconButton(onClick = { onOpenExternal(currentItem) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.action_open_with))
                            }
                        }
                    }
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(96.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(28.dp))
                    Text(
                        text = currentItem.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.audio_track_progress, state.currentIndex + 1, state.items.size, FileUtils.formatSize(currentItem.size)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(24.dp))

                    val sliderValue = if (isScrubbing) {
                        scrubFraction
                    } else if (durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    Slider(
                        value = sliderValue,
                        onValueChange = { frac ->
                            isScrubbing = true
                            scrubFraction = frac
                            if (durationMs > 0L) positionMs = (frac * durationMs).toLong()
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0L) {
                                controller?.seekTo((scrubFraction * durationMs).toLong())
                            }
                            isScrubbing = false
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(FileUtils.formatDuration(positionMs), style = MaterialTheme.typography.labelSmall)
                        Text(FileUtils.formatDuration(durationMs), style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { shuffleEnabled = !shuffleEnabled }) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                contentDescription = stringResource(R.string.audio_shuffle),
                                tint = if (shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                val ctrl = controller
                                if (ctrl != null && ctrl.hasPreviousMediaItem()) ctrl.seekToPreviousMediaItem()
                                else ctrl?.seekTo(0)
                            }
                        ) { Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(R.string.action_previous), modifier = Modifier.size(32.dp)) }

                        IconButton(onClick = {
                            val ctrl = controller ?: return@IconButton
                            ctrl.seekTo((ctrl.currentPosition - 10_000L).coerceAtLeast(0L))
                        }) {
                            Icon(Icons.Rounded.FastRewind, contentDescription = "-10s")
                        }

                        FilledIconButton(
                            onClick = {
                                val ctrl = controller ?: return@FilledIconButton
                                if (isPlaying) ctrl.pause() else ctrl.play()
                            },
                            modifier = Modifier.size(64.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(if (isPlaying) R.string.audio_pause else R.string.audio_play),
                                modifier = Modifier.size(34.dp)
                            )
                        }

                        IconButton(onClick = {
                            val ctrl = controller ?: return@IconButton
                            val target = ctrl.currentPosition + 10_000L
                            ctrl.seekTo(if (durationMs > 0L) target.coerceAtMost(durationMs) else target)
                        }) {
                            Icon(Icons.Rounded.FastForward, contentDescription = "+10s")
                        }

                        IconButton(
                            enabled = state.items.size > 1,
                            onClick = { controller?.seekToNextMediaItem() }
                        ) { Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.action_next), modifier = Modifier.size(32.dp)) }

                        IconButton(onClick = { repeatOne = !repeatOne }) {
                            Icon(
                                Icons.Rounded.Repeat,
                                contentDescription = stringResource(R.string.audio_repeat),
                                tint = if (repeatOne) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Box {
                        FilledTonalButton(onClick = { showSpeedMenu = true }) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.audio_speed, playbackSpeed.toString()))
                        }
                        DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                DropdownMenuItem(
                                    text = { Text("${spd}x") },
                                    onClick = { playbackSpeed = spd; showSpeedMenu = false }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPlaylistSheet) {
        ModalBottomSheet(onDismissRequest = { showPlaylistSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    stringResource(R.string.audio_tracks_count, state.items.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider()
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    itemsIndexed(state.items) { idx, track ->
                        ListItem(
                            headlineContent = {
                                Text(
                                    track.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (idx == state.currentIndex) FontWeight.Bold else FontWeight.Normal,
                                    color = if (idx == state.currentIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            supportingContent = { Text(FileUtils.formatSize(track.size)) },
                            leadingContent = {
                                Icon(
                                    Icons.Rounded.MusicNote,
                                    null,
                                    tint = if (idx == state.currentIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            modifier = Modifier.clickable {
                                onIndexChange(idx)
                                showPlaylistSheet = false
                            }
                        )
                    }
                }
            }
        }
    }
}
