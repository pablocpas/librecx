package org.librecx.explorer.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.librecx.explorer.data.model.FileItem
import org.librecx.explorer.data.model.SortField
import org.librecx.explorer.data.repository.FileUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val FAST_SCROLLER_MIN_ITEMS = 25

@Composable
fun CxListFastScroller(
    listState: LazyListState,
    items: List<FileItem>,
    sortField: SortField,
    modifier: Modifier = Modifier
) {
    if (items.size < FAST_SCROLLER_MIN_ITEMS) return
    val scope = rememberCoroutineScope()
    val firstVisible by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex } }
    val visibleCount by remember(listState) { derivedStateOf { listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1) } }
    val maxScrollIndex = (items.size - visibleCount).coerceAtLeast(1)
    val fraction = (firstVisible.toFloat() / maxScrollIndex.toFloat()).coerceIn(0f, 1f)

    CxFastScrollerOverlay(
        isScrollInProgress = listState.isScrollInProgress,
        fraction = fraction,
        totalItems = items.size,
        labelForFraction = { f ->
            val idx = (f * items.lastIndex).roundToInt().coerceIn(0, items.lastIndex)
            fastScrollLabel(items[idx], sortField)
        },
        onJumpToFraction = { f ->
            val targetIdx = (f * maxScrollIndex).roundToInt().coerceIn(0, items.lastIndex)
            scope.launch { listState.scrollToItem(targetIdx) }
        },
        modifier = modifier
    )
}

@Composable
fun CxGridFastScroller(
    gridState: LazyGridState,
    items: List<FileItem>,
    columns: Int,
    sortField: SortField,
    modifier: Modifier = Modifier
) {
    if (items.size < FAST_SCROLLER_MIN_ITEMS) return
    val scope = rememberCoroutineScope()
    val safeCols = columns.coerceAtLeast(1)
    val firstVisible by remember(gridState) { derivedStateOf { gridState.firstVisibleItemIndex } }
    val visibleCount by remember(gridState) { derivedStateOf { gridState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(safeCols) } }
    val maxScrollIndex = (items.size - visibleCount).coerceAtLeast(1)
    val fraction = (firstVisible.toFloat() / maxScrollIndex.toFloat()).coerceIn(0f, 1f)

    CxFastScrollerOverlay(
        isScrollInProgress = gridState.isScrollInProgress,
        fraction = fraction,
        totalItems = items.size,
        labelForFraction = { f ->
            val idx = (f * items.lastIndex).roundToInt().coerceIn(0, items.lastIndex)
            fastScrollLabel(items[idx], sortField)
        },
        onJumpToFraction = { f ->
            val targetIdx = (f * maxScrollIndex).roundToInt().coerceIn(0, items.lastIndex)
            scope.launch { gridState.scrollToItem(targetIdx) }
        },
        modifier = modifier
    )
}

@Composable
private fun CxFastScrollerOverlay(
    isScrollInProgress: Boolean,
    fraction: Float,
    totalItems: Int,
    labelForFraction: (Float) -> String,
    onJumpToFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(fraction) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(isScrollInProgress, isDragging) {
        if (isScrollInProgress || isDragging) {
            visible = true
        } else {
            delay(1200L)
            visible = false
        }
    }

    val barAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (visible) 120 else 280),
        label = "fast_scroll_alpha"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 5.dp,
        animationSpec = tween(120),
        label = "fast_scroll_width"
    )

    val activeFraction = if (isDragging) dragFraction else fraction
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 8.dp, bottom = 84.dp)
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val thumbHeightDp = 48.dp
        val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
        val usableTrackPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val thumbOffsetY = (activeFraction * usableTrackPx).roundToInt()

        // Touch rail on right edge (always responsive even while thumb is faded out)
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(34.dp)
                .pointerInput(totalItems, usableTrackPx) {
                    detectTapGestures(
                        onPress = { offset ->
                            val f = ((offset.y - thumbHeightPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                            dragFraction = f
                            isDragging = true
                            onJumpToFraction(f)
                            tryAwaitRelease()
                            isDragging = false
                        }
                    )
                }
                .pointerInput(totalItems, usableTrackPx) {
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            isDragging = true
                            val f = ((startOffset.y - thumbHeightPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                            dragFraction = f
                            onJumpToFraction(f)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val f = ((change.position.y - thumbHeightPx / 2f) / usableTrackPx).coerceIn(0f, 1f)
                            dragFraction = f
                            onJumpToFraction(f)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(x = 0, y = thumbOffsetY) }
                    .padding(end = 4.dp)
                    .width(thumbWidth)
                    .height(thumbHeightDp)
                    .alpha(barAlpha)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        if (isDragging) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
            )
        }

        // Floating section bubble while dragging
        if (isDragging) {
            val bubbleLabel = labelForFraction(activeFraction)
            if (bubbleLabel.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(x = 0, y = thumbOffsetY.coerceAtLeast(0)) }
                        .padding(end = 44.dp)
                ) {
                    Text(
                        text = bubbleLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

private fun fastScrollLabel(item: FileItem, sortField: SortField): String = when (sortField) {
    SortField.NAME -> {
        val ch = item.name.trimStart('.').firstOrNull()?.uppercaseChar()
        if (ch != null && ch.isLetter()) ch.toString() else "#"
    }
    SortField.DATE -> {
        if (item.lastModified > 0L) {
            SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date(item.lastModified))
        } else "—"
    }
    SortField.SIZE -> if (item.isDirectory) "DIR" else FileUtils.formatSize(item.size)
    SortField.TYPE -> {
        if (item.isDirectory) "DIR"
        else item.name.substringAfterLast('.', "").uppercase(Locale.ROOT).take(5).ifBlank { "FILE" }
    }
}
