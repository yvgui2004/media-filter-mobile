package com.yvgui.mediafilter.data.repository

import android.content.Context
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.domain.model.MediaAsset

data class AssetTagInfo(
    val labelZh: String,
    val labelEn: String,
    val confidence: Float,
    val source: Int,
)

data class AssetInfo(
    val asset: MediaAsset,
    val tags: List<AssetTagInfo>,
)

class MediaActionsRepository(context: Context) {

    private val db = AppDatabase.get(context.applicationContext)
    private val mediaDao = db.mediaAssetDao()
    private val searchDao = db.searchDao()

    suspend fun info(assetId: Long): AssetInfo? {
        val entity = mediaDao.getById(assetId) ?: return null
        val tags = searchDao.getAssetTags(assetId).map {
            AssetTagInfo(it.labelZh, it.labelEn, it.confidence, it.source)
        }
        return AssetInfo(entity.toDomain(), tags)
    }

    suspend fun markDeleted(assetIds: Collection<Long>) {
        if (assetIds.isEmpty()) return
        mediaDao.markDeleted(assetIds.toList(), System.currentTimeMillis())
    }

    suspend fun assets(assetIds: Collection<Long>): List<MediaAsset> =
        if (assetIds.isEmpty()) emptyList()
        else mediaDao.getByIds(assetIds.toList()).map { it.toDomain() }
}
