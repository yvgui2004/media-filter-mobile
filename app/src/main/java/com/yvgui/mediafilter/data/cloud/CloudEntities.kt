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
    /** Model snapshot, used to label the batch after the settings change. */
    @ColumnInfo(name = "model")
    val model: String = "",
    @ColumnInfo(name = "prompt_tokens")
    val promptTokens: Int = 0,
    @ColumnInfo(name = "completion_tokens")
    val completionTokens: Int = 0,
    @ColumnInfo(name = "total_tokens")
    val totalTokens: Int = 0,
    /** Sum of per-item request durations (successful or last attempt). */
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0,
    /** Optional price snapshot in yuan per million tokens at confirmation time. */
    @ColumnInfo(name = "input_price_per_m")
    val inputPricePerM: Double = 0.0,
    @ColumnInfo(name = "output_price_per_m")
    val outputPricePerM: Double = 0.0,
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
    @ColumnInfo(name = "prompt_tokens")
    val promptTokens: Int = 0,
    @ColumnInfo(name = "completion_tokens")
    val completionTokens: Int = 0,
    @ColumnInfo(name = "total_tokens")
    val totalTokens: Int = 0,
    /** Wall time of the successful request, or of the last failed attempt. */
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0,
)

data class CloudBatchCounts(
    @ColumnInfo(name = "done") val done: Int,
    @ColumnInfo(name = "failed") val failed: Int,
    @ColumnInfo(name = "pending") val pending: Int,
)

/** Aggregate usage over one batch, summed from its items. */
data class CloudBatchUsage(
    @ColumnInfo(name = "prompt_tokens") val promptTokens: Int,
    @ColumnInfo(name = "completion_tokens") val completionTokens: Int,
    @ColumnInfo(name = "total_tokens") val totalTokens: Int,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
)
