package org.librecx.explorer.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.librecx.explorer.R
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.ui.state.PdfViewerState
import java.io.File
import kotlin.math.roundToInt

private class PdfRenderHandle(
    val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer,
    val pageCount: Int,
    val mutex: Mutex = Mutex()
) {
    fun closeQuietly() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

/**
 * Built-in native Android PDF viewer using `android.graphics.pdf.PdfRenderer` (zero external dependencies):
 * - Lazy on-demand page rendering with bounded LRU cache (handles 200+ page documents smoothly)
 * - Pinch-to-zoom & double-tap zoom (1x–3.5x)
 * - Quick page scrubber slider + Share / Open with external app actions
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerDialog(
    state: PdfViewerState,
    onShare: (FileItem) -> Unit,
    onOpenExternal: (FileItem) -> Unit,
    onDismiss: () -> Unit
) {
    val file = state.file
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var handle by remember(file.absolutePath) { mutableStateOf<PdfRenderHandle?>(null) }
    var loadError by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var isOpening by remember(file.absolutePath) { mutableStateOf(true) }

    val pageCache = remember(file.absolutePath) {
        object : LruCache<Int, Bitmap>(8) {}
    }

    LaunchedEffect(file.absolutePath) {
        isOpening = true
        loadError = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    val renderer = PdfRenderer(pfd)
                    PdfRenderHandle(pfd, renderer, renderer.pageCount)
                } catch (t: Throwable) {
                    runCatching { pfd.close() }
                    throw t
                }
            }
        }
        result.fold(
            onSuccess = {
                handle = it
                isOpening = false
            },
            onFailure = { err ->
                loadError = err.message ?: "PDF"
                isOpening = false
            }
        )
    }

    DisposableEffect(file.absolutePath) {
        onDispose {
            pageCache.evictAll()
            handle?.closeQuietly()
            handle = null
        }
    }

    val pageCount = handle?.pageCount ?: 0
    val currentPage by remember(listState, pageCount) {
        derivedStateOf {
            if (pageCount <= 0) 0 else (listState.firstVisibleItemIndex + 1).coerceIn(1, pageCount)
        }
    }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val density = LocalDensity.current
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val renderWidthPx = (screenWidthPx * 1.75f).roundToInt().coerceIn(720, 1800)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = state.displayName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (pageCount > 0) {
                                Text(
                                    text = stringResource(R.string.pdf_page_counter, currentPage, pageCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        IconButton(onClick = { onShare(state.item) }) {
                            Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.action_share))
                        }
                        IconButton(onClick = { onOpenExternal(state.item) }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(R.string.action_open_with))
                        }
                    }
                )
            },
            bottomBar = {
                if (pageCount > 1) {
                    Surface(
                        tonalElevation = 4.dp,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "$currentPage",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = currentPage.toFloat(),
                                onValueChange = { target ->
                                    val idx = (target.roundToInt() - 1).coerceIn(0, pageCount - 1)
                                    scope.launch { listState.scrollToItem(idx) }
                                },
                                valueRange = 1f..pageCount.toFloat(),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "$pageCount",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                when {
                    isOpening -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    loadError != null || handle == null || pageCount == 0 -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = stringResource(R.string.pdf_open_failed),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Button(onClick = { onOpenExternal(state.item) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_open_with))
                            }
                        }
                    }
                    else -> {
                        val activeHandle = handle!!
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (zoomScale > 1.1f) {
                                                zoomScale = 1f
                                                panOffset = Offset.Zero
                                            } else {
                                                zoomScale = 2.2f
                                            }
                                        }
                                    )
                                }
                                .then(
                                    if (zoomScale > 1.01f) {
                                        Modifier.pointerInput(Unit) {
                                            detectTransformGestures { _, pan, zoom, _ ->
                                                val nextScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                                                zoomScale = nextScale
                                                panOffset = if (nextScale <= 1.01f) {
                                                    Offset.Zero
                                                } else {
                                                    val maxX = screenWidthPx * (nextScale - 1f) * 0.55f
                                                    Offset(
                                                        x = (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                        y = (panOffset.y + pan.y).coerceIn(-maxX, maxX)
                                                    )
                                                }
                                            }
                                        }
                                    } else Modifier
                                )
                        ) {
                            LazyColumn(
                                state = listState,
                                userScrollEnabled = zoomScale <= 1.05f,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoomScale
                                        scaleY = zoomScale
                                        translationX = panOffset.x
                                        translationY = panOffset.y
                                    }
                            ) {
                                items(count = pageCount, key = { it }) { pageIndex ->
                                    PdfPageCard(
                                        handle = activeHandle,
                                        pageIndex = pageIndex,
                                        renderWidthPx = renderWidthPx,
                                        pageCache = pageCache
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    handle: PdfRenderHandle,
    pageIndex: Int,
    renderWidthPx: Int,
    pageCache: LruCache<Int, Bitmap>
) {
    var bitmap by remember(handle, pageIndex) { mutableStateOf<Bitmap?>(pageCache.get(pageIndex)) }
    var aspectRatio by remember(handle, pageIndex) { mutableFloatStateOf(1f / 1.414f) }

    LaunchedEffect(handle, pageIndex, renderWidthPx) {
        val cached = pageCache.get(pageIndex)
        if (cached != null) {
            bitmap = cached
            aspectRatio = (cached.width.toFloat() / cached.height.toFloat()).coerceIn(0.35f, 3f)
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.IO) {
            handle.mutex.withLock {
                runCatching {
                    handle.renderer.openPage(pageIndex).use { page ->
                        val ratio = (page.width.toFloat() / page.height.toFloat()).coerceIn(0.35f, 3f)
                        val targetW = renderWidthPx
                        val targetH = (targetW / ratio).roundToInt().coerceIn(200, 3200)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp to ratio
                    }
                }.getOrNull()
            }
        }
        if (rendered != null) {
            pageCache.put(pageIndex, rendered.first)
            aspectRatio = rendered.second
            bitmap = rendered.first
        }
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        shadowElevation = 2.dp,
        color = Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = stringResource(R.string.pdf_page_counter, pageIndex + 1, handle.pageCount),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
        }
    }
}
