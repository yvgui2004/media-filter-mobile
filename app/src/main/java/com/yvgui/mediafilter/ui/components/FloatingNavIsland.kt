package com.yvgui.mediafilter.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private data class IslandItem(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val items = listOf(
    IslandItem("图库", Icons.Outlined.PhotoLibrary, Icons.Filled.PhotoLibrary),
    IslandItem("智能相册", Icons.Outlined.AutoAwesome, Icons.Filled.AutoAwesome),
    IslandItem("任务", Icons.Outlined.Checklist, Icons.Filled.Checklist),
)

private val BarPadding = 6.dp

/** Shared geometry for the navigation island and the selection bar. */
internal val FloatingBarWidth = 312.dp
internal val FloatingBarHeight = 70.dp
internal val FloatingBarShape = CircleShape

private val ItemWidth = (FloatingBarWidth - BarPadding * 2) / 3
private val UnderlineWidth = 16.dp
private val UnderlineHeight = 3.dp
private val UnderlineBottomInset = 10.dp
private val IconLift = (-3).dp

/**
 * Floating bottom island shared by the three root pages. The active tab is a
 * short jade underline that translates continuously with the pager offset, so
 * it tracks the finger instead of snapping after the page settles.
 */
@Composable
fun FloatingNavIsland(
    pagerState: PagerState,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The selected icon only changes when the pager rounds to another page. Reading the
    // raw offset here would recompose the whole island every frame during a swipe.
    val activeIndex by remember(pagerState) {
        derivedStateOf {
            (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .roundToInt()
                .coerceIn(0, items.lastIndex)
        }
    }
    val density = LocalDensity.current
    val itemWidthPx = with(density) { ItemWidth.toPx() }
    val underlineWidthPx = with(density) { UnderlineWidth.toPx() }
    val underlineBottomPx = with(density) { UnderlineBottomInset.toPx() }

    Surface(
        modifier = modifier
            .width(FloatingBarWidth)
            .height(FloatingBarHeight),
        shape = FloatingBarShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(BarPadding),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset {
                        val position =
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        IntOffset(
                            (itemWidthPx * position + (itemWidthPx - underlineWidthPx) / 2)
                                .roundToInt(),
                            -underlineBottomPx.roundToInt(),
                        )
                    }
                    .width(UnderlineWidth)
                    .height(UnderlineHeight)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Row(modifier = Modifier.fillMaxHeight()) {
                items.forEachIndexed { index, item ->
                    val selected = index == activeIndex
                    Box(
                        modifier = Modifier
                            .width(ItemWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(29.dp))
                            .selectable(
                                selected = selected,
                                onClick = { onSelect(index) },
                                role = Role.Tab,
                            )
                            .semantics { contentDescription = item.label },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) item.selectedIcon else item.icon,
                            contentDescription = null,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .offset(y = IconLift)
                                .size(24.dp),
                        )
                    }
                }
            }
        }
    }
}
