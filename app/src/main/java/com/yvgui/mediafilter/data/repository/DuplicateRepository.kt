package com.yvgui.mediafilter.data.repository

import android.content.Context
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.domain.duplicate.DuplicateGrouper
import com.yvgui.mediafilter.domain.duplicate.HashEntry
import com.yvgui.mediafilter.domain.model.MediaAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

data class DuplicateGroupView(
    val index: Int,
    val assets: List<MediaAsset>,
    val exact: Boolean,
    val maxDistance: Int,
) {
    val assetIds: List<Long> get() = assets.map { it.id }
}

data class DuplicateSummary(
    val groups: Int,
    val images: Int,
    val covers: List<MediaAsset>,
) {
    val cleanupCount: Int get() = (images - groups).coerceAtLeast(0)
}

class DuplicateRepository(context: Context) {

    private val dao = AppDatabase.get(context.applicationContext).assetHashDao()

    val groups: Flow<List<DuplicateGroupView>> = dao.observeDone()
        .map { rows ->
            val byId = rows.associateBy { it.asset.id }
            val entries = rows.map { row ->
                val width = row.asset.width ?: 0
                val height = row.asset.height ?: 0
                HashEntry(
                    assetId = row.asset.id,
                    hash = row.hash,
                    aspectMilli = row.aspectMilli,
                    pixelCount = width.toLong() * height,
                )
            }
            DuplicateGrouper.group(entries).mapIndexed { index, group ->
                DuplicateGroupView(
                    index = index,
                    assets = group.assetIds.mapNotNull { byId[it]?.asset?.toDomain() },
                    exact = group.exact,
                    maxDistance = group.maxDistance,
                )
            }.filter { it.assets.size >= DuplicateGrouper.MIN_GROUP_SIZE }
        }
        .flowOn(Dispatchers.Default)

    val summary: Flow<DuplicateSummary> = groups.map { list ->
        DuplicateSummary(
            groups = list.size,
            images = list.sumOf { it.assets.size },
            covers = list.flatMap { it.assets }.take(4),
        )
    }.flowOn(Dispatchers.Default)
}
