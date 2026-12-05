package com.yvgui.mediafilter.data.ocr

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object OcrStatus {
    /** Claimed but not finished yet (also the state left behind by an interrupted run). */
    const val RUNNING = 0
    const val DONE = 1
    const val FAILED = 2
}

/**
 * Recognized text for one asset. A row exists only after the asset was claimed, so the
 * absence of a row means "not recognized yet". Text is kept raw so search can match it.
 */
@Entity(
    tableName = "asset_text",
    indices = [Index("state")],
)
data class AssetTextEntity(
    @PrimaryKey
    @ColumnInfo(name = "asset_id")
    val assetId: Long,
    @ColumnInfo(name = "text")
    val text: String = "",
    @ColumnInfo(name = "line_count")
    val lineCount: Int = 0,
    @ColumnInfo(name = "char_count")
    val charCount: Int = 0,
    @ColumnInfo(name = "state")
    val state: Int = OcrStatus.RUNNING,
    @ColumnInfo(name = "attempts")
    val attempts: Int = 0,
    @ColumnInfo(name = "last_error")
    val lastError: String? = null,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)

/** One rule: if recognized text contains [keyword], attach [tagId] with TagSource.OCR. */
@Entity(
    tableName = "ocr_keyword",
    indices = [Index(value = ["keyword"], unique = true), Index("tag_id")],
)
data class OcrKeywordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "keyword")
    val keyword: String,
    @ColumnInfo(name = "tag_id")
    val tagId: String,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
)

data class OcrCounts(
    @ColumnInfo(name = "total") val total: Int,
    @ColumnInfo(name = "done") val done: Int,
    @ColumnInfo(name = "failed") val failed: Int,
)
