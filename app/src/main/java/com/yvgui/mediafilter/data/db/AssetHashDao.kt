package com.yvgui.mediafilter.data.db

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AssetHashDao {

    /**
     * Seeds a pending row for every active image that has no hash row yet.
     * Existing rows are untouched, so retries and completed hashes survive.
     */
    @Query(
        """
        INSERT OR IGNORE INTO asset_hash (asset_id, state, attempts, updated_at_ms)
        SELECT id, 0, 0, :now FROM media_asset
        WHERE deleted_at_ms IS NULL AND media_type = 1
        """,
    )
    suspend fun seedMissing(now: Long)

    @Query("UPDATE asset_hash SET state = 0 WHERE state = 1")
    suspend fun resetInterrupted()

    @Query(
        """
        SELECT h.asset_id AS asset_id, a.uri AS uri, a.width AS width, a.height AS height
        FROM asset_hash h
        JOIN media_asset a ON a.id = h.asset_id
        WHERE a.deleted_at_ms IS NULL AND a.media_type = 1
          AND (h.state = 0 OR (h.state = 3 AND h.attempts < 3))
        ORDER BY h.updated_at_ms ASC
        LIMIT 1
        """,
    )
    suspend fun nextTask(): HashTaskRow?

    @Query(
        """
        UPDATE asset_hash
        SET state = 2, hash = :hash, aspect_milli = :aspectMilli,
            last_error = NULL, updated_at_ms = :now
        WHERE asset_id = :assetId
        """,
    )
    suspend fun markDone(assetId: Long, hash: Long, aspectMilli: Int, now: Long)

    @Query(
        """
        UPDATE asset_hash
        SET attempts = attempts + 1,
            state = CASE WHEN attempts + 1 >= 3 THEN 3 ELSE 0 END,
            last_error = :error,
            updated_at_ms = :now
        WHERE asset_id = :assetId
        """,
    )
    suspend fun markFailed(assetId: Long, error: String, now: Long)

    @Query("UPDATE asset_hash SET state = 0, attempts = 0, last_error = NULL WHERE state = 3")
    suspend fun retryFailed()

    @Query(
        """
        SELECT
          COALESCE(SUM(CASE WHEN h.state = 2 THEN 1 ELSE 0 END), 0) AS done,
          COALESCE(SUM(CASE WHEN h.state = 3 THEN 1 ELSE 0 END), 0) AS failed,
          COUNT(*) AS total
        FROM asset_hash h
        JOIN media_asset a ON a.id = h.asset_id
        WHERE a.deleted_at_ms IS NULL AND a.media_type = 1
        """,
    )
    fun observeCounts(): Flow<HashCounts>

    @Query(
        """
        SELECT a.*, h.hash AS hash, h.aspect_milli AS aspect_milli
        FROM asset_hash h
        JOIN media_asset a ON a.id = h.asset_id
        WHERE h.state = 2 AND a.deleted_at_ms IS NULL AND a.media_type = 1
        """,
    )
    fun observeDone(): Flow<List<HashedAssetRow>>
}
