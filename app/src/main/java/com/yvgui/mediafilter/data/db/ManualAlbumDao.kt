package com.yvgui.mediafilter.data.db

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Detail rows keep the album membership time, which is what "添加时间" means here. */
data class ManualAlbumAssetRow(
    @Embedded val asset: MediaAssetEntity,
    @ColumnInfo(name = "album_added_at_ms") val albumAddedAtMs: Long,
)

@Dao
interface ManualAlbumDao {

    @Query(
        """
        SELECT ma.*,
          (
            SELECT COUNT(*)
            FROM manual_album_asset x
            JOIN media_asset a ON a.id = x.asset_id
            WHERE x.album_id = ma.id AND a.deleted_at_ms IS NULL
          ) AS asset_count
        FROM manual_album ma
        ORDER BY ma.updated_at_ms DESC
        """,
    )
    fun observeAlbumsWithCount(): Flow<List<ManualAlbumCountRow>>

    @Query("SELECT * FROM manual_album WHERE id = :id")
    suspend fun get(id: Long): ManualAlbumEntity?

    @Query("SELECT * FROM manual_album WHERE id = :id")
    fun observeAlbum(id: Long): Flow<ManualAlbumEntity?>

    @Query(
        """
        SELECT a.* FROM media_asset a
        JOIN manual_album_asset x ON x.asset_id = a.id
        WHERE x.album_id = :albumId AND a.deleted_at_ms IS NULL
        ORDER BY x.added_at_ms DESC, a.date_taken_ms DESC
        LIMIT :limit
        """,
    )
    fun observeAssets(albumId: Long, limit: Int): Flow<List<MediaAssetEntity>>

    @Query(
        """
        SELECT a.*, x.added_at_ms AS album_added_at_ms FROM media_asset a
        JOIN manual_album_asset x ON x.asset_id = a.id
        WHERE x.album_id = :albumId AND a.deleted_at_ms IS NULL
        ORDER BY x.added_at_ms DESC, a.date_taken_ms DESC
        """,
    )
    fun observeAssetsWithMembership(albumId: Long): Flow<List<ManualAlbumAssetRow>>

    @Insert
    suspend fun insert(album: ManualAlbumEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addAssets(rows: List<ManualAlbumAssetEntity>)

    @Query("DELETE FROM manual_album_asset WHERE album_id = :albumId AND asset_id IN (:assetIds)")
    suspend fun removeAssets(albumId: Long, assetIds: List<Long>)

    @Query("UPDATE manual_album SET name = :name, updated_at_ms = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE manual_album SET updated_at_ms = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("DELETE FROM manual_album WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM manual_album_asset WHERE album_id = :albumId")
    suspend fun deleteMembers(albumId: Long)
}
