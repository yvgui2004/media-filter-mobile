package com.yvgui.mediafilter.ui.gallery

import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.ui.components.MediaSection
import com.yvgui.mediafilter.ui.components.MediaSort
import com.yvgui.mediafilter.ui.components.buildMediaSections
import java.time.LocalDate

data class SyncState(
    val isSyncing: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val hasCompletedOnce: Boolean = false,
) {
    val progress: Float
        get() = if (total <= 0) 0f else (processed.toFloat() / total).coerceIn(0f, 1f)
}

typealias GallerySection = MediaSection

data class GalleryUiState(
    val assets: List<MediaAsset> = emptyList(),
    val sections: List<GallerySection> = emptyList(),
    val sync: SyncState = SyncState(),
    val error: String? = null,
    val hasLoaded: Boolean = false,
) {
    val totalCount: Int get() = assets.size
}

fun groupByDay(assets: List<MediaAsset>, today: LocalDate = LocalDate.now()): List<GallerySection> =
    buildMediaSections(assets, MediaSort.TAKEN, today)
