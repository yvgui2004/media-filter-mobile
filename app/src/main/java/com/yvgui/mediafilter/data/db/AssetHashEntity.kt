package com.yvgui.mediafilter.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object HashStatus {
    const val PENDING = 0
    const val RUNNING = 1
    const val DONE = 2
    const val FAILED = 3
}

@Entity(
    tableName = "asset_hash",
    indices = [Index("state")],
)
data class AssetHashEntity(
    @PrimaryKey
    @ColumnInfo(name = "asset_id")
    val assetId: Long,
    @ColumnInfo(name = "state")
    val state: Int = HashStatus.PENDING,
    @ColumnInfo(name = "hash")
    val hash: Long? = null,
    @ColumnInfo(name = "aspect_milli")
    val aspectMilli: Int? = null,
    @ColumnInfo(name = "attempts")
    val attempts: Int = 0,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)

data class HashTaskRow(
    @ColumnInfo(name = "asset_id") val assetId: Long,
    @ColumnInfo(name = "uri") val uri: String,
    @ColumnInfo(name = "width") val width: Int?,
    @ColumnInfo(name = "height") val height: Int?,
)

data class HashedAssetRow(
    @Embedded val asset: MediaAssetEntity,
    @ColumnInfo(name = "hash") val hash: Long,
    @ColumnInfo(name = "aspect_milli") val aspectMilli: Int,
)

data class HashCounts(
    @ColumnInfo(name = "done") val done: Int,
    @ColumnInfo(name = "failed") val failed: Int,
    @ColumnInfo(name = "total") val total: Int,
)
