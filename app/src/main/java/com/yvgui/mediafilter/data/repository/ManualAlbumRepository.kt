package com.yvgui.mediafilter.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.data.db.ManualAlbumAssetEntity
import com.yvgui.mediafilter.data.db.ManualAlbumEntity
import com.yvgui.mediafilter.domain.model.MediaAsset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

data class ManualAlbumCard(
    val id: Long,
    val name: String,
    val count: Int,
    val covers: List<MediaAsset>,
    val updatedAtMs: Long,
)

/**
 * Manual albums are containers: a photo can belong to several of them, unlike
 * smart albums which only store a filter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ManualAlbumRepository(context: Context) {

    private val db = AppDatabase.get(context.applicationContext)
    private val dao = db.manualAlbumDao()

    val albums: Flow<List<ManualAlbumCard>> = dao.observeAlbumsWithCount()
        .flatMapLatest { rows ->
            if (rows.isEmpty()) {
                flowOf(emptyList<ManualAlbumCard>())
            } else {
                combine(
                    rows.map { row ->
                        combine(
                            dao.observeAssets(row.album.id, limit = 4),
                            flowOf(row.assetCount),
                        ) { covers, count ->
                            ManualAlbumCard(
                                id = row.album.id,
                                name = row.album.name,
                                count = count,
                                covers = covers.map { it.toDomain() },
                                updatedAtMs = row.album.updatedAtMs,
                            )
                        }
                    },
                ) { cards -> cards.toList() }
            }
        }
        .flowOn(Dispatchers.Default)

    fun assets(albumId: Long): Flow<List<MediaAsset>> =
        dao.observeAssetsWithMembership(albumId)
            .map { rows ->
                rows.map { row ->
                    // "添加时间" inside a manual album means when it joined this album.
                    row.asset.toDomain().copy(dateAddedMs = row.albumAddedAtMs)
                }
            }
            .flowOn(Dispatchers.Default)

    fun albumName(albumId: Long): Flow<String?> =
        dao.observeAlbum(albumId).map { it?.name }

    suspend fun create(name: String): Long {
        val now = System.currentTimeMillis()
        return dao.insert(
            ManualAlbumEntity(
                name = name.trim().ifEmpty { "未命名相册" },
                createdAtMs = now,
                updatedAtMs = now,
            ),
        )
    }

    suspend fun addAssets(albumId: Long, assetIds: Collection<Long>) {
        if (assetIds.isEmpty()) return
        val now = System.currentTimeMillis()
        dao.addAssets(assetIds.map { ManualAlbumAssetEntity(albumId, it, now) })
        dao.touch(albumId, now)
    }

    suspend fun removeAssets(albumId: Long, assetIds: Collection<Long>) {
        if (assetIds.isEmpty()) return
        dao.removeAssets(albumId, assetIds.toList())
        dao.touch(albumId, System.currentTimeMillis())
    }

    suspend fun rename(albumId: Long, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        dao.rename(albumId, clean, System.currentTimeMillis())
    }

    suspend fun delete(albumId: Long) {
        db.withTransaction {
            dao.deleteMembers(albumId)
            dao.delete(albumId)
        }
    }
}
