package com.yvgui.mediafilter.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.yvgui.mediafilter.domain.model.MediaAsset

/**
 * Shared multi-select state for gallery, search, album and duplicate grids.
 * Holds the selected assets themselves so share/delete do not need a DB lookup.
 */
class SelectionController {

    var assets by mutableStateOf<Map<Long, MediaAsset>>(emptyMap())
        private set

    val ids: Set<Long> get() = assets.keys
    val selected: List<MediaAsset> get() = assets.values.toList()
    val count: Int get() = assets.size
    val isActive: Boolean get() = assets.isNotEmpty()

    fun start(asset: MediaAsset) {
        assets = mapOf(asset.id to asset)
    }

    fun toggle(asset: MediaAsset) {
        assets = if (asset.id in assets) assets - asset.id else assets + (asset.id to asset)
    }

    fun select(asset: MediaAsset) {
        if (asset.id !in assets) assets = assets + (asset.id to asset)
    }

    fun deselect(asset: MediaAsset) {
        if (asset.id in assets) assets = assets - asset.id
    }

    /** Idempotent apply used by drag selection, so repeatedly crossing a tile is safe. */
    fun set(asset: MediaAsset, selected: Boolean) {
        if (selected) select(asset) else deselect(asset)
    }

    fun clear() {
        assets = emptyMap()
    }
}

@Composable
fun rememberSelectionController(): SelectionController = remember { SelectionController() }
