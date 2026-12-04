package com.yvgui.mediafilter.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.yvgui.mediafilter.domain.model.MediaAsset
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * Extra scroll room under media grids so the last row can clear the floating
 * island / selection bar instead of stopping behind it.
 */
val FloatingBarContentPadding = 148.dp

/**
 * Shared state for long-press then drag selection over a media grid.
 *
 * The gesture is observed in the Initial pass so a normal drag still reaches
 * the grid's scrollable, while a drag that follows a long press consumes the
 * movement before the scrollable sees it.
 */
@Stable
class MediaDragSelectState internal constructor(
    val gridState: LazyGridState,
    val selection: SelectionController,
    val assetsById: Map<Long, MediaAsset>,
) {
    internal var downPosition by mutableStateOf<Offset?>(null)
    internal var active by mutableStateOf(false)
    internal var moved = false
    internal var mode = true
    internal var pointer by mutableStateOf(Offset.Zero)
    internal var viewportHeight by mutableIntStateOf(0)

    private fun assetAt(position: Offset): MediaAsset? =
        gridState.assetAt(position, assetsById)

    internal fun begin(position: Offset) {
        downPosition = position
        moved = false
        active = false
        pointer = position
    }

    internal fun markMoved() {
        moved = true
    }

    /** Returns true when a tile was found and selection mode was entered. */
    internal fun activate(position: Offset): Boolean {
        val asset = assetAt(position) ?: return false
        if (selection.isActive) {
            selection.toggle(asset)
        } else {
            selection.start(asset)
        }
        mode = asset.id in selection.assets
        pointer = position
        active = true
        return true
    }

    internal fun dragTo(position: Offset) {
        pointer = position
        assetAt(position)?.let { selection.set(it, mode) }
    }

    internal fun applyAtPointer() {
        assetAt(pointer)?.let { selection.set(it, mode) }
    }

    internal fun finish() {
        downPosition = null
        active = false
    }
}

@Composable
fun rememberMediaDragSelectState(
    gridState: LazyGridState,
    selection: SelectionController,
    assetsById: Map<Long, MediaAsset>,
): MediaDragSelectState = remember(gridState, selection, assetsById) {
    MediaDragSelectState(gridState, selection, assetsById)
}

/**
 * Long-press then drag to select or deselect across a media grid.
 *
 * The first long-pressed tile decides the mode: if it ends up selected the
 * drag keeps selecting, if it ends up deselected the drag keeps deselecting.
 * Without a long press the grid keeps its normal scroll behavior. Dragging
 * near the top or bottom edge auto-scrolls.
 */
@Composable
fun Modifier.mediaDragSelect(state: MediaDragSelectState): Modifier {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val edgePx = with(density) { 72.dp.toPx() }
    val stepPx = with(density) { 6.dp.toPx() }

    LaunchedEffect(state.active, state.gridState) {
        if (!state.active) return@LaunchedEffect
        while (state.active) {
            val y = state.pointer.y
            val delta = when {
                y < edgePx -> -stepPx * ((edgePx - y) / edgePx).coerceIn(0f, 1f)
                y > state.viewportHeight - edgePx && state.viewportHeight > 0 ->
                    stepPx * ((y - (state.viewportHeight - edgePx)) / edgePx).coerceIn(0f, 1f)
                else -> 0f
            }
            if (delta != 0f) {
                state.gridState.scrollBy(delta)
                state.applyAtPointer()
            }
            withFrameNanos { }
        }
    }

    return this
        .onSizeChanged { state.viewportHeight = it.height }
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial,
                )
                state.begin(down.position)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (state.active) {
                            // Take the event before the grid's scrollable handles it.
                            change.consume()
                            if (!change.pressed) {
                                state.finish()
                                break
                            }
                            state.dragTo(change.position)
                        } else {
                            if (!change.pressed) {
                                state.finish()
                                break
                            }
                            if ((change.position - down.position).getDistance() >
                                viewConfiguration.touchSlop
                            ) {
                                state.markMoved()
                            }
                        }
                    }
                } finally {
                    state.finish()
                }
            }
        }
        .pointerInput(state) {
            val longPressTimeout = viewConfiguration.longPressTimeoutMillis
            snapshotFlow { state.downPosition }
                .collectLatest { position ->
                    if (position == null) return@collectLatest
                    delay(longPressTimeout)
                    if (state.downPosition != null && !state.moved) {
                        if (state.activate(position)) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
        }
}

private fun LazyGridState.assetAt(
    position: Offset,
    assetsById: Map<Long, MediaAsset>,
): MediaAsset? {
    if (assetsById.isEmpty()) return null
    val hit = layoutInfo.visibleItemsInfo.firstOrNull { info ->
        val id = info.key as? Long ?: return@firstOrNull false
        id in assetsById &&
            position.x >= info.offset.x &&
            position.x < info.offset.x + info.size.width &&
            position.y >= info.offset.y &&
            position.y < info.offset.y + info.size.height
    }
    return (hit?.key as? Long)?.let(assetsById::get)
}
