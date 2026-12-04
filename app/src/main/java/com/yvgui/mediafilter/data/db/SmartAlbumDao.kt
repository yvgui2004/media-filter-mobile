package com.yvgui.mediafilter.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SmartAlbumDao {

    @Query("SELECT * FROM smart_album ORDER BY pinned DESC, sort_order ASC, updated_at_ms DESC")
    fun observeAll(): Flow<List<SmartAlbumEntity>>

    @Query("SELECT * FROM smart_album WHERE id = :id")
    suspend fun get(id: Long): SmartAlbumEntity?

    @Insert
    suspend fun insert(album: SmartAlbumEntity): Long

    @Query("UPDATE smart_album SET name = :name, updated_at_ms = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE smart_album SET pinned = :pinned, updated_at_ms = :now WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean, now: Long)

    @Query("DELETE FROM smart_album WHERE id = :id")
    suspend fun delete(id: Long)
}
