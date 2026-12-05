package com.yvgui.mediafilter.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class TagCounts(
    @ColumnInfo(name = "pending") val pending: Int,
    @ColumnInfo(name = "active") val active: Int,
    @ColumnInfo(name = "done") val done: Int,
    @ColumnInfo(name = "failed") val failed: Int,
    @ColumnInfo(name = "total") val total: Int,
)

/** One permanently failed asset with the reason kept on its tag_job row. */
data class LocalFailureRow(
    @Embedded val asset: MediaAssetEntity,
    @ColumnInfo(name = "attempts") val attempts: Int,
    @ColumnInfo(name = "last_error") val lastError: String?,
)

@Dao
interface TaggingDao {

    /**
     * Claims nothing yet: picks the next asset by status. A failed asset is retried only
     * before three attempts and only when its backoff has elapsed.
     */
    @Query(
        """
        SELECT a.* FROM media_asset a
        LEFT JOIN tag_job j ON j.asset_id = a.id
        WHERE a.deleted_at_ms IS NULL
          AND (
            a.tag_status = 0
            OR (
              a.tag_status = 3
              AND COALESCE(j.attempts, 0) < 3
              AND (j.next_retry_ms IS NULL OR j.next_retry_ms <= :now)
            )
          )
        ORDER BY a.date_taken_ms DESC
        LIMIT 1
        """,
    )
    suspend fun nextAsset(now: Long): MediaAssetEntity?

    @Query("SELECT * FROM tag_job WHERE asset_id = :assetId")
    suspend fun getJob(assetId: Long): TagJobEntity?

    @Query(
        """
        SELECT MIN(j.next_retry_ms) FROM tag_job j
        JOIN media_asset a ON a.id = j.asset_id
        WHERE a.deleted_at_ms IS NULL
          AND j.state = 3
          AND j.attempts < 3
          AND j.next_retry_ms IS NOT NULL
        """,
    )
    suspend fun nextRetryAt(): Long?

    @Upsert
    suspend fun upsertJob(job: TagJobEntity)

    @Query("UPDATE media_asset SET tag_status = 1 WHERE id = :assetId")
    suspend fun markRunning(assetId: Long)

    @Query("UPDATE media_asset SET tag_status = 2, tagged_at_ms = :at WHERE id = :assetId")
    suspend fun markDone(assetId: Long, at: Long)

    @Query("UPDATE media_asset SET tag_status = 3, tagged_at_ms = :at WHERE id = :assetId")
    suspend fun markFailed(assetId: Long, at: Long)

    @Query("DELETE FROM asset_tag WHERE asset_id = :assetId AND source = 1")
    suspend fun clearLocalTags(assetId: Long)

    @Upsert
    suspend fun upsertAssetTags(tags: List<AssetTagEntity>)

    @Upsert
    suspend fun upsertTags(tags: List<TagEntity>)

    @Query("SELECT * FROM tag WHERE group_key = 'custom' ORDER BY label_zh")
    fun observeCustomTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tag WHERE group_key = 'custom' ORDER BY label_zh")
    suspend fun customTags(): List<TagEntity>

    @Query("UPDATE tag SET group_key = 'custom_removed' WHERE id = :id AND group_key = 'custom'")
    suspend fun retireCustomTag(id: String)

    @Query(
        """
        SELECT
          COALESCE(SUM(CASE WHEN tag_status = 0 THEN 1 ELSE 0 END), 0) AS pending,
          COALESCE(SUM(CASE WHEN tag_status = 1 THEN 1 ELSE 0 END), 0) AS active,
          COALESCE(SUM(CASE WHEN tag_status = 2 THEN 1 ELSE 0 END), 0) AS done,
          COALESCE(SUM(CASE WHEN tag_status = 3 THEN 1 ELSE 0 END), 0) AS failed,
          COUNT(*) AS total
        FROM media_asset
        WHERE deleted_at_ms IS NULL
        """,
    )
    fun observeCounts(): Flow<TagCounts>

    @Query("SELECT COUNT(*) FROM media_asset WHERE deleted_at_ms IS NULL")
    suspend fun activeCount(): Int

    @Query("UPDATE media_asset SET tag_status = 0 WHERE tag_status = 1")
    suspend fun resetInterruptedAssets()

    @Query(
        """
        UPDATE tag_job
        SET state = 0, attempts = 0, last_error = NULL, next_retry_ms = NULL, updated_at_ms = :now
        WHERE state = 1
        """,
    )
    suspend fun resetInterruptedJobs(now: Long)

    @Query("UPDATE media_asset SET tag_status = 0 WHERE tag_status = 3")
    suspend fun resetFailedAssets()

    @Query(
        """
        UPDATE tag_job
        SET state = 0, attempts = 0, last_error = NULL, next_retry_ms = NULL, updated_at_ms = :now
        WHERE state = 3
        """,
    )
    suspend fun resetFailedJobs(now: Long)

    /** Permanently failed assets (attempts exhausted), newest first, with their reason. */
    @Query(
        """
        SELECT a.*, COALESCE(j.attempts, 0) AS attempts, j.last_error AS last_error
        FROM media_asset a
        LEFT JOIN tag_job j ON j.asset_id = a.id
        WHERE a.deleted_at_ms IS NULL AND a.tag_status = 3
          AND COALESCE(j.attempts, 0) >= 3
        ORDER BY a.tagged_at_ms DESC, a.id DESC
        """,
    )
    fun observeFailures(): Flow<List<LocalFailureRow>>

    /** Failed assets whose retries are exhausted; drives the failure-list entry point. */
    @Query(
        """
        SELECT COUNT(*) FROM media_asset a
        LEFT JOIN tag_job j ON j.asset_id = a.id
        WHERE a.deleted_at_ms IS NULL AND a.tag_status = 3
          AND COALESCE(j.attempts, 0) >= 3
        """,
    )
    fun observePermanentFailureCount(): Flow<Int>

    @Query("DELETE FROM asset_tag WHERE tag_id = :tagId AND asset_id IN (:assetIds)")
    suspend fun deleteAssetTags(assetIds: List<Long>, tagId: String)

    @Query(
        """
        DELETE FROM asset_tag
        WHERE tag_id = 'process_failed'
          AND asset_id IN (SELECT id FROM media_asset WHERE tag_status = 3)
        """,
    )
    suspend fun clearProcessFailedOnFailed()

    @Query("UPDATE media_asset SET tag_status = 0 WHERE id = :assetId")
    suspend fun resetFailedAsset(assetId: Long)

    @Query(
        """
        UPDATE tag_job
        SET state = 0, attempts = 0, last_error = NULL, next_retry_ms = NULL, updated_at_ms = :now
        WHERE asset_id = :assetId
        """,
    )
    suspend fun resetFailedJob(assetId: Long, now: Long)
}
