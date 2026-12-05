package com.yvgui.mediafilter.ui.components

import androidx.compose.runtime.compositionLocalOf

/**
 * Connects the viewer with the grid that opened it. The grid registers a restore
 * callback when it opens the viewer; closing the viewer on a different media asks
 * the callback to scroll that grid back to the media.
 *
 * Only one grid is involved per viewer session, so a single slot is enough.
 */
class ViewerReturnTarget {
    private var restore: ((Long) -> Unit)? = null

    fun register(restore: (Long) -> Unit) {
        this.restore = restore
    }

    fun clear() {
        restore = null
    }

    fun consume(): ((Long) -> Unit)? = restore.also { restore = null }
}

val LocalViewerReturnTarget = compositionLocalOf<ViewerReturnTarget?> { null }
