package com.yvgui.mediafilter.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yvgui.mediafilter.domain.model.MediaAsset
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Media grid shared by the gallery, albums and search results: optional date sections,
 * optional quick date scrollbar, drag-to-select and a consistent viewer order.
 */
@Composable
fun MediaGrid(
    sections: List<MediaSection>?,
    sort: MediaSort,
    selection: SelectionController,
    onOpenViewer: (List<MediaAsset>, Int) -> Unit,
    modifier: Modifier = Modifier,
    normalBottomPadding: Dp = 24.dp,
    showScrollbar: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    empty: (@Composable () -> Unit)? = null,
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val shownSections = sections.orEmpty()
    val showHeaders = sort != MediaSort.SIZE
    val flatAssets = remember(shownSections) {
        shownSections.flatMap { section -> section.assets }
    }
    val indexById = remember(flatAssets) {
        flatAssets.withIndex().associate { (index, asset) -> asset.id to index }
    }
    val assetsById = remember(flatAssets) { flatAssets.associateBy { it.id } }
    val dragState = rememberMediaDragSelectState(gridState, selection, assetsById)
    val selectionMode = selection.isActive
    val bottomInset = safeNavigationBarBottom()
    val leadingCount = if (leading != null) 1 else 0
    val scope = rememberCoroutineScope()
    val returnTarget = LocalViewerReturnTarget.current

    // Lazy-grid item index (headers and the leading slot included) for each asset, so
    // closing the viewer can bring the grid back to the media it ended on.
    val itemIndexById = remember(shownSections, showHeaders, leadingCount) {
        val map = HashMap<Long, Int>(flatAssets.size)
        var item = leadingCount
        shownSections.forEach { section ->
            if (showHeaders) item += 1
            section.assets.forEach { asset ->
                map[asset.id] = item
                item += 1
            }
        }
        map
    }

    val anchors = remember(shownSections, showHeaders, leadingCount) {
        if (!showHeaders) {
            emptyList()
        } else {
            var itemIndex = leadingCount
            shownSections.map { section ->
                val anchor = GridAnchor(
                    itemIndex = itemIndex,
                    label = section.label,
                    count = section.count,
                )
                itemIndex += 1 + section.assets.size
                anchor
            }
        }
    }

    var lastSort by remember { mutableStateOf(sort) }
    LaunchedEffect(sort) {
        if (sort != lastSort) {
            lastSort = sort
            gridState.scrollToItem(0)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .mediaDragSelect(dragState),
            contentPadding = PaddingValues(
                start = 2.dp,
                end = 2.dp,
                bottom = (if (selectionMode) FloatingBarContentPadding else normalBottomPadding) + bottomInset,
            ),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (leading != null) {
                item(key = "leading", span = { GridItemSpan(maxLineSpan) }) { leading() }
            }

            when {
                sections == null -> items(count = 9, key = { "skeleton-$it" }) {
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
                sections.isEmpty() -> {
                    if (empty != null) {
                        item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { empty() }
                    }
                }
                else -> sections.forEach { section ->
                    if (showHeaders) {
                        item(
                            key = "header-${section.key}",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "header",
                        ) {
                            MediaSectionHeader(section)
                        }
                    }
                    items(
                        items = section.assets,
                        key = { it.id },
                        contentType = { "tile" },
                    ) { asset ->
                        MediaTile(
                            asset = asset,
                            selected = asset.id in selection.assets,
                            selectionMode = selectionMode,
                            onClick = {
                                if (selection.isActive) {
                                    selection.toggle(asset)
                                } else {
                                    onOpenViewer(flatAssets, indexById[asset.id] ?: 0)
                                    // Registered after opening: openViewer clears any
                                    // previous target first, so returning from a viewer
                                    // opened elsewhere never scrolls this grid.
                                    returnTarget?.register { id ->
                                        itemIndexById[id]?.let { item ->
                                            // Only scroll when the media is off screen;
                                            // an on-screen target keeps the grid still.
                                            val visible = gridState.layoutInfo.visibleItemsInfo
                                                .any { it.index == item }
                                            if (!visible) {
                                                scope.launch { gridState.scrollToItem(item) }
                                            }
                                        }
                                    }
                                }
                            },
                            onLongClick = {
                                if (selection.isActive) {
                                    selection.toggle(asset)
                                } else {
                                    selection.start(asset)
                                }
                            },
                            longPressHandledByParent = true,
                        )
                    }
                }
            }

            if (footer != null) {
                item(key = "footer", span = { GridItemSpan(maxLineSpan) }) { footer() }
            }
        }

        if (showScrollbar && anchors.size > 1) {
            DateScrollBar(
                gridState = gridState,
                anchors = anchors,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MediaSectionHeader(section: MediaSection) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = section.label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = "${section.count} 项",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun MediaSortButton(
    sort: MediaSort,
    onSortChange: (MediaSort) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(onClick = { open = true }) {
            Icon(
                imageVector = Icons.Outlined.SwapVert,
                contentDescription = "排序：${sort.label}",
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MediaSort.entries.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            color = if (option == sort) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    trailingIcon = {
                        if (option == sort) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "当前排序",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    onClick = {
                        open = false
                        onSortChange(option)
                    },
                )
            }
        }
    }
}

private data class GridAnchor(
    val itemIndex: Int,
    val label: String,
    val count: Int,
)

/**
 * Always-visible slim scrollbar. Dragging maps the thumb position to the nearest date
 * header and scrolls there continuously; the bubble shows the day being targeted.
 */
@Composable
private fun DateScrollBar(
    gridState: LazyGridState,
    anchors: List<GridAnchor>,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val floatingBar = LocalFloatingBarController.current
    var stripHeightPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf<GridAnchor?>(null) }
    var jumpJob by remember { mutableStateOf<Job?>(null) }

    // If the scrollbar leaves composition mid-drag (page switch, overlay), make sure the
    // navigation island comes back.
    DisposableEffect(floatingBar) {
        onDispose { floatingBar?.suppress(false) }
    }

    val inset = 14.dp
    val insetPx = with(density) { inset.toPx() }
    val thumbHeightPx = with(density) { 44.dp.toPx() }
    val minThumbOffset = insetPx
    val maxThumbOffset = (stripHeightPx - insetPx - thumbHeightPx).coerceAtLeast(minThumbOffset)
    val travel = (maxThumbOffset - minThumbOffset).coerceAtLeast(1f)

    fun anchorAt(itemIndex: Int): GridAnchor =
        anchors.minBy { abs(it.itemIndex - itemIndex) }

    fun jumpTo(y: Float, totalItems: Int) {
        if (stripHeightPx <= 0 || totalItems <= 0) return
        val fraction = ((y - thumbHeightPx / 2f - minThumbOffset) / travel).coerceIn(0f, 1f)
        val target = (fraction * (totalItems - 1)).roundToInt()
        val anchor = anchorAt(target)
        dragging = anchor
        jumpJob?.cancel()
        jumpJob = scope.launch { gridState.scrollToItem(anchor.itemIndex) }
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(32.dp)
                .fillMaxHeight()
                .onSizeChanged { stripHeightPx = it.height }
                .semantics { contentDescription = "日期快速定位" }
                .pointerInput(anchors, stripHeightPx, floatingBar) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        // The island sits at the bottom edge and would cover the last
                        // days while the thumb is dragged there; tuck it away for the
                        // duration of the gesture.
                        floatingBar?.suppress(true)
                        try {
                            jumpTo(down.position.y, gridState.layoutInfo.totalItemsCount)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                jumpTo(change.position.y, gridState.layoutInfo.totalItemsCount)
                                change.consume()
                            }
                        } finally {
                            dragging = null
                            floatingBar?.suppress(false)
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 6.dp, top = inset, bottom = inset)
                    .width(2.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(1.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.26f)),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 5.dp)
                    .offset {
                        val total = gridState.layoutInfo.totalItemsCount
                        val progress = if (total <= 1) {
                            0f
                        } else {
                            gridState.firstVisibleItemIndex.toFloat() / (total - 1)
                        }
                        IntOffset(0, (minThumbOffset + progress * travel).roundToInt())
                    }
                    .width(4.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
            )
        }

        val bubble = dragging
        if (bubble != null) {
            val total = gridState.layoutInfo.totalItemsCount
            val progress = if (total <= 1) 0f else bubble.itemIndex.toFloat() / (total - 1)
            val bubbleY = (minThumbOffset + progress * travel).roundToInt()
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 24.dp)
                    .offset { IntOffset(0, (bubbleY - 8.dp.roundToPx()).coerceAtLeast(0)) },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 3.dp,
                shadowElevation = 3.dp,
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = bubble.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                    Text(
                        text = "${bubble.count} 项",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
