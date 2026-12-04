package com.yvgui.mediafilter.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "manual_album")
data class ManualAlbumEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)

@Entity(
    tableName = "manual_album_asset",
    primaryKeys = ["album_id", "asset_id"],
    indices = [Index("album_id"), Index("asset_id")],
)
data class ManualAlbumAssetEntity(
    @ColumnInfo(name = "album_id")
    val albumId: Long,
    @ColumnInfo(name = "asset_id")
    val assetId: Long,
    @ColumnInfo(name = "added_at_ms")
    val addedAtMs: Long,
)

data class ManualAlbumCountRow(
    @Embedded val album: ManualAlbumEntity,
    @ColumnInfo(name = "asset_count") val assetCount: Int,
)
