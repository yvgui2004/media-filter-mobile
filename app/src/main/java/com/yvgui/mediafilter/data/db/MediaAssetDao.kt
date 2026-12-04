package com.yvgui.mediafilter.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaAssetDao {

    @Query("SELECT * FROM media_asset WHERE deleted_at_ms IS NULL ORDER BY date_taken_ms DESC")
    fun observeActive(): Flow<List<MediaAssetEntity>>

    @Query("SELECT * FROM media_asset")
    suspend fun getAll(): List<MediaAssetEntity>

    @Query("SELECT * FROM media_asset WHERE id = :id")
    suspend fun getById(id: Long): MediaAssetEntity?

    @Query("SELECT * FROM media_asset WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<MediaAssetEntity>

    @Upsert
    suspend fun upsertAll(items: List<MediaAssetEntity>)

    @Query("UPDATE media_asset SET deleted_at_ms = :now WHERE id IN (:ids) AND deleted_at_ms IS NULL")
    suspend fun markDeleted(ids: List<Long>, now: Long)
}
