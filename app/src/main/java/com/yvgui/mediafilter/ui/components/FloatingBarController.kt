package com.yvgui.mediafilter.ui.components

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Lets a grid hide the floating navigation island while its own overlay controls are in
 * use. The date scrollbar raises this while it is being dragged, so the bottom edge of
 * the screen (where the last day headers live) is not covered by the island.
 *
 * Only the small floating-bar host reads [suppressed], so grabbing the scrollbar does not
 * recompose the pager or its pages.
 */
class FloatingBarController {

    var suppressed by mutableStateOf(false)
        private set

    fun suppress(value: Boolean) {
        suppressed = value
    }
}

val LocalFloatingBarController = compositionLocalOf<FloatingBarController?> { null }
