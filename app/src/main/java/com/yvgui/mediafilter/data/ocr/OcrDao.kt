package com.yvgui.mediafilter.data.ocr

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import kotlinx.coroutines.flow.Flow

data class OcrFailureRow(
    @Embedded val asset: MediaAssetEntity,
    val attempts: Int,
    val lastError: String?,
)

@Dao
interface OcrDao {

    /**
     * Next image to recognize: no row yet, interrupted (RUNNING), or failed fewer than
     * three times. Videos are skipped; a DONE row is final until the library changes.
     */
    @Query(
        """
        SELECT a.* FROM media_asset a
        WHERE a.deleted_at_ms IS NULL
          AND a.media_type = 1
          AND NOT EXISTS (
            SELECT 1 FROM asset_text t
            WHERE t.asset_id = a.id
              AND (t.state = 1 OR (t.state = 2 AND t.attempts >= 3))
          )
        ORDER BY a.date_added_ms DESC, a.date_taken_ms DESC, a.id DESC
        LIMIT 1
        """,
    )
    suspend fun nextAsset(): MediaAssetEntity?

    @Query(
        """
        SELECT
          (
            SELECT COUNT(*) FROM media_asset a
            WHERE a.deleted_at_ms IS NULL AND a.media_type = 1
          ) AS total,
          (
            SELECT COUNT(*) FROM asset_text t
            JOIN media_asset a ON a.id = t.asset_id
            WHERE t.state = 1 AND a.deleted_at_ms IS NULL
          ) AS done,
          (
            SELECT COUNT(*) FROM asset_text t
            JOIN media_asset a ON a.id = t.asset_id
            WHERE t.state = 2 AND t.attempts >= 3 AND a.deleted_at_ms IS NULL
          ) AS failed
        """,
    )
    fun observeCounts(): Flow<OcrCounts>

    @Query("SELECT * FROM asset_text WHERE asset_id = :assetId")
    fun observeText(assetId: Long): Flow<AssetTextEntity?>

    /** Permanently failed images, newest failure first; shown in the OCR failure sheet. */
    @Query(
        """
        SELECT a.*, t.attempts AS attempts, t.last_error AS lastError
        FROM asset_text t
        JOIN media_asset a ON a.id = t.asset_id
        WHERE t.state = 2 AND t.attempts >= 3 AND a.deleted_at_ms IS NULL
        ORDER BY t.updated_at_ms DESC, a.id DESC
        """,
    )
    fun observeFailures(): Flow<List<OcrFailureRow>>

    @Query("SELECT * FROM asset_text WHERE asset_id = :assetId")
    suspend fun getText(assetId: Long): AssetTextEntity?

    @Upsert
    suspend fun upsertText(item: AssetTextEntity)

    @Query("UPDATE asset_text SET state = 0, attempts = 0, last_error = NULL WHERE state = 2 AND attempts >= 3")
    suspend fun resetFailed()

    @Query(
        "UPDATE asset_text SET state = 0, attempts = 0, last_error = NULL " +
            "WHERE asset_id = :assetId AND state = 2 AND attempts >= 3",
    )
    suspend fun resetFailedAsset(assetId: Long)

    // ---------------------------------------------------------------- keyword rules

    @Query("SELECT * FROM ocr_keyword ORDER BY created_at_ms ASC, id ASC")
    fun observeKeywords(): Flow<List<OcrKeywordEntity>>

    @Query("SELECT * FROM ocr_keyword ORDER BY created_at_ms ASC, id ASC")
    suspend fun keywords(): List<OcrKeywordEntity>

    @Insert
    suspend fun insertKeyword(item: OcrKeywordEntity): Long

    @Query("DELETE FROM ocr_keyword WHERE id = :id")
    suspend fun deleteKeyword(id: Long)

    /** Assets whose recognized text already contains the keyword (case-insensitive). */
    @Query(
        "SELECT asset_id FROM asset_text WHERE state = 1 " +
            "AND instr(lower(text), lower(:keyword)) > 0",
    )
    suspend fun assetsMatchingKeyword(keyword: String): List<Long>

    @Query("SELECT * FROM asset_text WHERE asset_id IN (:ids)")
    suspend fun textsFor(ids: List<Long>): List<AssetTextEntity>

    // ---------------------------------------------------------------- tags

    @Query("DELETE FROM asset_tag WHERE asset_id = :assetId AND source = :source")
    suspend fun deleteAssetTagsBySource(assetId: Long, source: Int)

    @Query("DELETE FROM asset_tag WHERE asset_id IN (:assetIds) AND source = 5 AND tag_id = :tagId")
    suspend fun deleteOcrTag(assetIds: List<Long>, tagId: String)

    @Query(
        """
        SELECT COUNT(*) FROM asset_text t
        JOIN media_asset a ON a.id = t.asset_id
        WHERE t.state = 1 AND a.deleted_at_ms IS NULL AND t.char_count > 0
        """,
    )
    fun observeTextAssets(): Flow<Int>
}
