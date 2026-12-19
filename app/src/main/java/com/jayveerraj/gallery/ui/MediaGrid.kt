package com.jayveerraj.gallery.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jayveerraj.gallery.data.DaySection
import com.jayveerraj.gallery.data.GridEntry
import com.jayveerraj.gallery.data.MediaItem
import com.jayveerraj.gallery.data.Thumbnail
import com.jayveerraj.gallery.data.gridEntries
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Photos grouped by day. Tap opens a photo; long-press starts selecting, after which taps select.
 * [header] adds full-width rows above the first day, such as a notice.
 */
@Composable
fun MediaGrid(
    sections: List<DaySection>,
    selection: Set<Long>,
    onOpen: (MediaItem) -> Unit,
    onSelectionChange: (Set<Long>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    header: LazyGridScope.() -> Unit = {},
) {
    val entries = remember(sections) { gridEntries(sections) }
    val gridState = rememberLazyGridState()
    val haptics = LocalHapticFeedback.current
    val selecting = selection.isNotEmpty()

    Box(modifier) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            header()
            items(
                count = entries.size,
                key = { entries[it].key },
                span = { if (entries[it] is GridEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                contentType = { if (entries[it] is GridEntry.Header) 0 else 1 },
            ) { index ->
                when (val entry = entries[index]) {
                    is GridEntry.Header -> DayHeader(
                        section = entry.section,
                        selecting = selecting,
                        allSelected = entry.section.items.all { it.id in selection },
                        onToggleDay = { selectAll ->
                            val ids = entry.section.items.map { it.id }
                            onSelectionChange(if (selectAll) selection + ids else selection - ids.toSet())
                        },
                    )
                    is GridEntry.Cell -> MediaCell(
                        item = entry.item,
                        selecting = selecting,
                        selected = entry.item.id in selection,
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                if (selecting) onSelectionChange(selection.toggle(entry.item.id)) else onOpen(entry.item)
                            },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSelectionChange(selection.toggle(entry.item.id))
                            },
                        ),
                    )
                }
            }
        }

        val months = monthFormatter()
        FastScroller(
            state = gridState,
            itemCount = entries.size,
            label = { index ->
                when (val entry = entries.getOrNull(index)) {
                    is GridEntry.Header -> months.format(entry.section.day)
                    is GridEntry.Cell -> months.format(entry.day)
                    null -> ""
                }
            },
            modifier = Modifier.align(Alignment.TopEnd).padding(contentPadding).fillMaxHeight(),
        )
    }
}

private fun Set<Long>.toggle(id: Long): Set<Long> = if (id in this) this - id else this + id

@Composable
private fun DayHeader(section: DaySection, selecting: Boolean, allSelected: Boolean, onToggleDay: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(dayLabel(section.day), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (selecting) {
            IconButton(onClick = { onToggleDay(!allSelected) }, modifier = Modifier.size(36.dp)) {
                SelectionMark(selected = allSelected, onImage = false)
            }
        } else {
            Box(Modifier.size(36.dp))
        }
    }
}

@Composable
fun MediaCell(item: MediaItem, selecting: Boolean, selected: Boolean, modifier: Modifier = Modifier, badge: String? = null) {
    val scale by animateFloatAsState(if (selected) 0.86f else 1f, label = "selectedScale")
    Box(modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant)) {
        AsyncImage(
            model = Thumbnail(item),
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().scale(scale).clip(if (selected) RoundedCornerShape(12.dp) else RectangleShapeZero),
        )
        val corner = badge ?: if (item.isVideo) formatDuration(item.durationMillis) else null
        if (corner != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
            ) {
                if (item.isVideo) Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text(corner, color = Color.White, style = MaterialTheme.typography.labelMedium.copy(shadow = TextShadow))
            }
        }
        if (selecting) {
            Box(Modifier.align(Alignment.TopStart).padding(6.dp)) { SelectionMark(selected, onImage = true) }
        }
    }
}

private val RectangleShapeZero = RoundedCornerShape(0.dp)
private val TextShadow = Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 6f)

@Composable
private fun SelectionMark(selected: Boolean, onImage: Boolean) {
    if (selected) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
        )
    } else {
        Icon(
            AppIcons.RadioUnchecked,
            contentDescription = null,
            tint = if (onImage) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * A handle on the right edge for jumping through a long library, showing the month while dragged.
 * It appears while scrolling and fades out shortly after.
 */
@Composable
private fun FastScroller(state: LazyGridState, itemCount: Int, label: (Int) -> String, modifier: Modifier = Modifier) {
    if (itemCount < MIN_ITEMS_FOR_SCROLLER) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var visible by remember { mutableStateOf(false) }
    val scrolling by remember { derivedStateOf { state.isScrollInProgress } }

    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) visible = true else {
            delay(1500)
            visible = false
        }
    }

    val scrollFraction by remember(itemCount) {
        derivedStateOf {
            val visibleCount = state.layoutInfo.visibleItemsInfo.size
            val last = (itemCount - visibleCount).coerceAtLeast(1)
            (state.firstVisibleItemIndex.toFloat() / last).coerceIn(0f, 1f)
        }
    }
    val fraction = if (dragging) dragFraction else scrollFraction

    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxHeight().width(160.dp)) {
            val trackPx = with(density) { (maxHeight - ThumbHeight).toPx() }.coerceAtLeast(1f)
            val thumbY = (fraction * trackPx).roundToInt()

            if (dragging) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shadowElevation = 4.dp,
                    modifier = Modifier.align(Alignment.TopEnd).offset { IntOffset(-with(density) { 44.dp.roundToPx() }, thumbY) },
                ) {
                    Text(
                        label((fraction * (itemCount - 1)).roundToInt()),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, thumbY) }
                    .padding(end = 4.dp)
                    .size(width = 28.dp, height = ThumbHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .pointerInput(itemCount, trackPx) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragFraction = scrollFraction
                                dragging = true
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, dragAmount ->
                            change.consume()
                            dragFraction = (dragFraction + dragAmount / trackPx).coerceIn(0f, 1f)
                            val target = (dragFraction * (itemCount - 1)).roundToInt()
                            scope.launch { state.scrollToItem(target) }
                        }
                    },
            )
        }
    }
}

private val ThumbHeight = 48.dp
private const val MIN_ITEMS_FOR_SCROLLER = 60
