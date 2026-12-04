package com.yvgui.mediafilter.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tag",
    indices = [Index("group_key")],
)
data class TagEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "group_key")
    val groupKey: String,
    @ColumnInfo(name = "kind")
    val kind: Int,
    @ColumnInfo(name = "label_zh")
    val labelZh: String,
    @ColumnInfo(name = "label_en")
    val labelEn: String,
)

@Entity(
    tableName = "asset_tag",
    primaryKeys = ["asset_id", "tag_id", "source"],
    indices = [Index("tag_id"), Index("source")],
)
data class AssetTagEntity(
    @ColumnInfo(name = "asset_id")
    val assetId: Long,
    @ColumnInfo(name = "tag_id")
    val tagId: String,
    @ColumnInfo(name = "source")
    val source: Int,
    @ColumnInfo(name = "confidence")
    val confidence: Float? = null,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
)

@Entity(
    tableName = "tag_job",
    indices = [Index("state")],
)
data class TagJobEntity(
    @PrimaryKey
    @ColumnInfo(name = "asset_id")
    val assetId: Long,
    @ColumnInfo(name = "state")
    val state: Int = 0,
    @ColumnInfo(name = "attempts")
    val attempts: Int = 0,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "next_retry_ms")
    val nextRetryMs: Long? = null,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)
