package com.yvgui.mediafilter.data.cloud

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import kotlinx.coroutines.flow.Flow

/** One permanently failed cloud item with its stored error. */
data class CloudFailureRow(
    @Embedded val asset: MediaAssetEntity,
    @ColumnInfo(name = "attempts") val attempts: Int,
    @ColumnInfo(name = "last_error") val lastError: String?,
)

@Dao
interface CloudDao {

    // ---------------------------------------------------------------- candidates

    /**
     * 混合模式只取本地已完成且没有把握的图片；全云端模式取所有图片与视频。
     * 已有云端标签的素材不再重复上传；成功处理过但没有产出标签的素材（state=2）
     * 也不再进入候选，否则模型答“无匹配词表标签”的素材会被排队无限重发。
     */
    @Query(
        """
        SELECT COUNT(*) FROM media_asset a
        WHERE a.deleted_at_ms IS NULL
          AND (:allMode = 1 OR a.media_type = 1)
          AND NOT EXISTS (
            SELECT 1 FROM asset_tag c
            WHERE c.asset_id = a.id AND c.source = 2
          )
          AND NOT EXISTS (
            SELECT 1 FROM cloud_batch_item cd
            WHERE cd.asset_id = a.id AND cd.state = 2
          )
          AND NOT EXISTS (
            SELECT 1 FROM asset_tag pf
            WHERE pf.asset_id = a.id AND pf.tag_id = 'process_failed'
          )
          AND NOT EXISTS (
            SELECT 1 FROM cloud_batch_item ci
            WHERE ci.asset_id = a.id AND ci.state = 3
          )
          AND NOT EXISTS (
            SELECT 1 FROM cloud_batch_item ci
            JOIN cloud_batch cb ON cb.id = ci.batch_id
            WHERE ci.asset_id = a.id
              AND ci.state IN (0, 1)
              AND cb.status IN (1, 2, 3, 5)
          )
          AND (
            :allMode = 1
            OR NOT EXISTS (
              SELECT 1 FROM asset_tag l
              WHERE l.asset_id = a.id AND l.source = 1
            )
            OR (
              SELECT COALESCE(MAX(l2.confidence), 0) FROM asset_tag l2
              WHERE l2.asset_id = a.id AND l2.source = 1
            ) < :threshold
          )
          AND (:allMode = 1 OR a.tag_status = 2)
        """,
    )
    fun observeCandidateCount(allMode: Int, threshold: Float): Flow<Int>

    @Query(
        """
        SELECT a.* FROM media_asset a
        WHERE a.deleted_at_ms IS NULL
          AND (:allMode = 1 OR a.media_type = 1)
          AND NOT EXISTS (
            SELECT 1 FROM asset_tag c
            WHERE c.asset_id = a.id AND c.source = 2
          )
          AND NOT EXISTS (
            SELECT 1 FROM cloud_batch_item cd
            WHERE cd.asset_id = a.id AND cd.state = 2
          )
          AND NOT EXISTS (
            SELECT 1 FROM asset_tag pf
            WHERE pf.asset_id = a.id AND pf.tag_id = 'process_failed'
          )
          AND NOT EXISTS (
            SELECT 1 FROM cloud_batch_item ci
            WHERE ci.asset_id = a.id AND ci.state = 3
          )
          AND NOT EXISTS (
            SELECT 1 FROM cloud_batch_item ci
            JOIN cloud_batch cb ON cb.id = ci.batch_id
            WHERE ci.asset_id = a.id
              AND ci.state IN (0, 1)
              AND cb.status IN (1, 2, 3, 5)
          )
          AND (
            :allMode = 1
            OR NOT EXISTS (
              SELECT 1 FROM asset_tag l
              WHERE l.asset_id = a.id AND l.source = 1
            )
            OR (
              SELECT COALESCE(MAX(l2.confidence), 0) FROM asset_tag l2
              WHERE l2.asset_id = a.id AND l2.source = 1
            ) < :threshold
          )
          AND (:allMode = 1 OR a.tag_status = 2)
        ORDER BY a.date_added_ms DESC, a.date_taken_ms DESC, a.id DESC
        LIMIT :limit
        """,
    )
    suspend fun candidates(allMode: Int, threshold: Float, limit: Int): List<MediaAssetEntity>

    // ---------------------------------------------------------------- batches

    @Insert
    suspend fun insertBatch(batch: CloudBatchEntity): Long

    @Insert
    suspend fun insertItems(items: List<CloudBatchItemEntity>)

    @Query("SELECT * FROM cloud_batch ORDER BY created_at_ms DESC, id DESC")
    fun observeBatches(): Flow<List<CloudBatchEntity>>

    @Query("SELECT * FROM cloud_batch WHERE id = :id")
    suspend fun getBatch(id: Long): CloudBatchEntity?

    @Query("SELECT * FROM cloud_batch WHERE status IN (1, 2, 3) ORDER BY id DESC LIMIT 1")
    suspend fun activeBatch(): CloudBatchEntity?

    @Query("SELECT * FROM cloud_batch WHERE status IN (1, 2) ORDER BY id DESC LIMIT 1")
    suspend fun runnableBatch(): CloudBatchEntity?

    @Query(
        """
        SELECT i.* FROM cloud_batch_item i
        JOIN media_asset a ON a.id = i.asset_id
        WHERE i.batch_id = :batchId AND i.state = 0
        ORDER BY a.date_added_ms DESC, a.date_taken_ms DESC, a.id DESC
        LIMIT 1
        """,
    )
    suspend fun nextQueuedItem(batchId: Long): CloudBatchItemEntity?

    @Query("SELECT asset_id FROM asset_tag WHERE source = 2 AND asset_id IN (:ids)")
    suspend fun cloudTaggedAssetIds(ids: List<Long>): List<Long>

    @Query("SELECT last_error FROM cloud_batch_item WHERE batch_id = :batchId AND state = 3 AND last_error IS NOT NULL LIMIT 1")
    suspend fun firstItemError(batchId: Long): String?

    @Query("UPDATE cloud_batch_item SET state = 1, attempts = attempts + 1, updated_at_ms = :now WHERE batch_id = :batchId AND asset_id = :assetId")
    suspend fun markItemRunning(batchId: Long, assetId: Long, now: Long)

    @Query(
        """
        UPDATE cloud_batch_item
        SET state = 2, last_error = NULL, tag_count = :tagCount,
            prompt_tokens = :promptTokens, completion_tokens = :completionTokens,
            total_tokens = :totalTokens, duration_ms = :durationMs, updated_at_ms = :now
        WHERE batch_id = :batchId AND asset_id = :assetId
        """,
    )
    suspend fun markItemDone(
        batchId: Long,
        assetId: Long,
        tagCount: Int,
        promptTokens: Int,
        completionTokens: Int,
        totalTokens: Int,
        durationMs: Long,
        now: Long,
    )

    @Query(
        """
        UPDATE cloud_batch_item
        SET state = 3, last_error = :error, duration_ms = :durationMs, updated_at_ms = :now
        WHERE batch_id = :batchId AND asset_id = :assetId
        """,
    )
    suspend fun markItemFailed(
        batchId: Long,
        assetId: Long,
        error: String?,
        durationMs: Long,
        now: Long,
    )

    @Query("UPDATE cloud_batch_item SET attempts = :attempts, last_error = :error, updated_at_ms = :now WHERE batch_id = :batchId AND asset_id = :assetId")
    suspend fun updateItemAttempts(batchId: Long, assetId: Long, attempts: Int, error: String?, now: Long)

    @Query(
        """
        SELECT
          COALESCE(SUM(CASE WHEN state = 2 THEN 1 ELSE 0 END), 0) AS done,
          COALESCE(SUM(CASE WHEN state = 3 THEN 1 ELSE 0 END), 0) AS failed,
          COALESCE(SUM(CASE WHEN state IN (0, 1) THEN 1 ELSE 0 END), 0) AS pending
        FROM cloud_batch_item WHERE batch_id = :batchId
        """,
    )
    suspend fun counts(batchId: Long): CloudBatchCounts

    @Query(
        """
        SELECT
          COALESCE(SUM(prompt_tokens), 0) AS prompt_tokens,
          COALESCE(SUM(completion_tokens), 0) AS completion_tokens,
          COALESCE(SUM(total_tokens), 0) AS total_tokens,
          COALESCE(SUM(duration_ms), 0) AS duration_ms
        FROM cloud_batch_item WHERE batch_id = :batchId
        """,
    )
    suspend fun usage(batchId: Long): CloudBatchUsage

    @Query(
        """
        UPDATE cloud_batch
        SET uploaded_items = :done, failed_items = :failed, bytes_sent = :bytes,
            prompt_tokens = :promptTokens, completion_tokens = :completionTokens,
            total_tokens = :totalTokens, duration_ms = :durationMs, last_error = :error
        WHERE id = :batchId
        """,
    )
    suspend fun updateProgress(
        batchId: Long,
        done: Int,
        failed: Int,
        bytes: Long,
        promptTokens: Int,
        completionTokens: Int,
        totalTokens: Int,
        durationMs: Long,
        error: String?,
    )

    @Query("UPDATE cloud_batch SET status = 2, last_error = NULL WHERE id = :batchId")
    suspend fun markRunning(batchId: Long)

    @Query("UPDATE cloud_batch SET status = 1, last_error = NULL WHERE id = :batchId")
    suspend fun markConfirmed(batchId: Long)

    @Query("UPDATE cloud_batch SET status = 3, last_error = :error WHERE id = :batchId AND status IN (1, 2)")
    suspend fun markPaused(batchId: Long, error: String?)

    @Query("UPDATE cloud_batch SET status = :status, finished_at_ms = :now, last_error = :error WHERE id = :batchId")
    suspend fun finishBatch(batchId: Long, status: Int, error: String?, now: Long)

    @Query("UPDATE cloud_batch_item SET state = 4, updated_at_ms = :now WHERE batch_id = :batchId AND state IN (0, 1)")
    suspend fun cancelUnfinishedItems(batchId: Long, now: Long)

    @Query("UPDATE cloud_batch_item SET state = 0, updated_at_ms = :now WHERE batch_id = :batchId AND state = 1")
    suspend fun requeueRunningItems(batchId: Long, now: Long)

    @Query("UPDATE cloud_batch_item SET state = 0, attempts = 0, last_error = NULL, tag_count = 0, prompt_tokens = 0, completion_tokens = 0, total_tokens = 0, duration_ms = 0, updated_at_ms = :now WHERE batch_id = :batchId AND state = 3")
    suspend fun resetFailedItems(batchId: Long, now: Long)

    @Query(
        """
        UPDATE cloud_batch_item
        SET state = 0, attempts = 0, last_error = NULL, tag_count = 0,
            prompt_tokens = 0, completion_tokens = 0, total_tokens = 0,
            duration_ms = 0, updated_at_ms = :now
        WHERE batch_id = :batchId AND asset_id = :assetId AND state = 3
        """,
    )
    suspend fun resetFailedItem(batchId: Long, assetId: Long, now: Long)

    @Query("SELECT asset_id FROM cloud_batch_item WHERE batch_id = :batchId AND state = 3")
    suspend fun failedAssetIds(batchId: Long): List<Long>

    @Query(
        """
        SELECT a.*, i.attempts AS attempts, i.last_error AS last_error
        FROM cloud_batch_item i
        JOIN media_asset a ON a.id = i.asset_id
        WHERE i.batch_id = :batchId AND i.state = 3 AND a.deleted_at_ms IS NULL
        ORDER BY i.updated_at_ms DESC, a.id DESC
        """,
    )
    fun observeFailures(batchId: Long): Flow<List<CloudFailureRow>>

    @Query("UPDATE cloud_batch SET status = 3, last_error = '应用重启，已暂停' WHERE status = 2")
    suspend fun resetRunningBatches()

    @Query("UPDATE cloud_batch_item SET state = 0, updated_at_ms = :now WHERE state = 1")
    suspend fun resetRunningItems(now: Long)

    @Query("DELETE FROM cloud_batch_item WHERE batch_id = :batchId")
    suspend fun deleteItems(batchId: Long)

    @Query("DELETE FROM cloud_batch WHERE id = :batchId")
    suspend fun deleteBatch(batchId: Long)
}
