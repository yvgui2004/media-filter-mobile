package com.yvgui.mediafilter.data.cloud

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One confirmed upload batch. Items are only uploaded when [confirmedAtMs] is set;
 * progress counters are persisted after every item so a restart resumes cleanly.
 */
@Entity(
    tableName = "cloud_batch",
    indices = [Index("status")],
)
data class CloudBatchEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "mode")
    val mode: Int,
    @ColumnInfo(name = "status")
    val status: Int,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "confirmed_at_ms")
    val confirmedAtMs: Long?,
    @ColumnInfo(name = "finished_at_ms")
    val finishedAtMs: Long? = null,
    @ColumnInfo(name = "item_count")
    val itemCount: Int,
    @ColumnInfo(name = "uploaded_items")
    val uploadedItems: Int = 0,
    @ColumnInfo(name = "failed_items")
    val failedItems: Int = 0,
    @ColumnInfo(name = "bytes_sent")
    val bytesSent: Long = 0,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
)

@Entity(
    tableName = "cloud_batch_item",
    primaryKeys = ["batch_id", "asset_id"],
    indices = [Index("batch_id"), Index("batch_id", "state"), Index("asset_id", "state")],
)
data class CloudBatchItemEntity(
    @ColumnInfo(name = "batch_id")
    val batchId: Long,
    @ColumnInfo(name = "asset_id")
    val assetId: Long,
    @ColumnInfo(name = "state")
    val state: Int,
    @ColumnInfo(name = "attempts")
    val attempts: Int = 0,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "tag_count")
    val tagCount: Int = 0,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)

data class CloudBatchCounts(
    @ColumnInfo(name = "done") val done: Int,
    @ColumnInfo(name = "failed") val failed: Int,
    @ColumnInfo(name = "pending") val pending: Int,
)
