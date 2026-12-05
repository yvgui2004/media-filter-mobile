package com.yvgui.mediafilter.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

/** Number of equal cells in the multi-select bar; the secondary island uses it as pivot. */
internal const val SelectionBarSlots = 6

/**
 * Multi-select bar. Icon-only and symmetric, six equal cells:
 * batch process · add to album · info · delete · open default · share. Exiting selection is
 * done with the system back gesture or by deselecting the last item.
 *
 * The first four actions open the secondary island; open-with brings up the system's own
 * app chooser (not the default handler directly); share goes straight to the system share
 * sheet.
 */
@Composable
fun SelectionBar(
    count: Int,
    onBatch: () -> Unit,
    onOpenWith: () -> Unit,
    onAddToAlbum: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    tone: GlassTone = GlassTone.Light,
) {
    val style = animatedGlassStyle(tone)
    GlassSurface(
        hazeState = hazeState,
        tone = tone,
        shape = FloatingBarShape,
        modifier = modifier
            .width(FloatingBarWidth)
            .height(FloatingBarHeight)
            .semantics { contentDescription = "已选 $count 项" },
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarAction(
                Icons.Outlined.Compress,
                "批量处理",
                onClick = onBatch,
                tint = style.content,
            )
            BarAction(
                Icons.Outlined.LibraryAdd,
                "添加到相册",
                onClick = onAddToAlbum,
                tint = style.content,
            )
            BarAction(
                Icons.Outlined.Info,
                "信息",
                onClick = onInfo,
                enabled = count == 1,
                tint = style.content,
            )
            BarAction(
                Icons.Outlined.DeleteOutline,
                "删除",
                onClick = onDelete,
                tint = style.danger,
            )
            BarAction(
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                label = "用其他应用打开",
                onClick = onOpenWith,
                enabled = count == 1,
                tint = style.content,
            )
            BarAction(
                Icons.Outlined.Share,
                "分享",
                onClick = onShare,
                tint = style.content,
            )
        }
    }
}

@Composable
private fun RowScope.BarAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color,
) {
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
