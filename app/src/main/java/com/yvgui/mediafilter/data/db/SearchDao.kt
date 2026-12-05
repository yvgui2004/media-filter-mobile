package com.yvgui.mediafilter.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

data class TagCountRow(
    @ColumnInfo(name = "tag_id") val tagId: String,
    @ColumnInfo(name = "label_zh") val labelZh: String,
    @ColumnInfo(name = "label_en") val labelEn: String,
    @ColumnInfo(name = "count") val count: Int,
)

data class AssetTagRow(
    @ColumnInfo(name = "label_zh") val labelZh: String,
    @ColumnInfo(name = "label_en") val labelEn: String,
    @ColumnInfo(name = "confidence") val confidence: Float,
    @ColumnInfo(name = "source") val source: Int,
)

/** Only the columns the result grid needs; full rows are loaded on demand. */
data class SearchAssetRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "uri") val uri: String,
    @ColumnInfo(name = "media_type") val mediaType: Int,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "date_taken_ms") val dateTakenMs: Long,
    @ColumnInfo(name = "date_added_ms") val dateAddedMs: Long,
    @ColumnInfo(name = "date_modified_ms") val dateModifiedMs: Long,
)

@Dao
interface SearchDao {

    @RawQuery(observedEntities = [MediaAssetEntity::class, AssetTagEntity::class, TagEntity::class, com.yvgui.mediafilter.data.ocr.AssetTextEntity::class])
    fun observeAssets(query: SupportSQLiteQuery): Flow<List<SearchAssetRow>>

    @RawQuery(observedEntities = [MediaAssetEntity::class, AssetTagEntity::class, TagEntity::class, com.yvgui.mediafilter.data.ocr.AssetTextEntity::class])
    fun observeCount(query: SupportSQLiteQuery): Flow<Int>

    @Query(
        """
        SELECT tg.id AS tag_id, tg.label_zh AS label_zh, tg.label_en AS label_en,
          (
            SELECT COUNT(DISTINCT at.asset_id)
            FROM asset_tag at
            JOIN media_asset a ON a.id = at.asset_id
            WHERE at.tag_id = tg.id AND a.deleted_at_ms IS NULL
          ) AS count
        FROM tag tg
        WHERE tg.kind = 1
        ORDER BY count DESC, tg.id ASC
        """,
    )
    fun observeTagCounts(): Flow<List<TagCountRow>>

    @Query(
        """
        SELECT t.label_zh AS label_zh, t.label_en AS label_en,
          at.confidence AS confidence, at.source AS source
        FROM asset_tag at
        JOIN tag t ON t.id = at.tag_id
        WHERE at.asset_id = :assetId
        ORDER BY CASE WHEN at.source = 4 THEN 0 ELSE 1 END, at.confidence DESC
        """,
    )
    suspend fun getAssetTags(assetId: Long): List<AssetTagRow>
}
