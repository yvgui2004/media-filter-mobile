package com.yvgui.mediafilter.data.search

import android.content.Context
import androidx.sqlite.db.SimpleSQLiteQuery
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.data.db.SearchAssetRow
import com.yvgui.mediafilter.data.db.SmartAlbumEntity
import com.yvgui.mediafilter.data.db.TagCountRow
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.search.SearchFilter
import com.yvgui.mediafilter.domain.search.SmartAlbum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

data class TagCount(
    val tagId: String,
    val labelZh: String,
    val labelEn: String,
    val count: Int,
)

class SearchRepository(context: Context) {

    private val db = AppDatabase.get(context.applicationContext)
    private val searchDao = db.searchDao()
    private val albumDao = db.smartAlbumDao()

    fun search(filter: SearchFilter, limit: Int? = null): Flow<List<MediaAsset>> =
        searchDao.observeAssets(SearchSql.select(filter, limit).toSimpleQuery())
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    fun count(filter: SearchFilter): Flow<Int> =
        searchDao.observeCount(SearchSql.count(filter).toSimpleQuery())

    fun tagCounts(): Flow<List<TagCount>> =
        searchDao.observeTagCounts()
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    val albums: Flow<List<SmartAlbum>> =
        albumDao.observeAll()
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(Dispatchers.Default)

    suspend fun saveAlbum(name: String, filter: SearchFilter): Long {
        val now = System.currentTimeMillis()
        val cleanName = name.trim().ifEmpty { "未命名相册" }
        return albumDao.insert(
            SmartAlbumEntity(
                name = cleanName,
                queryJson = filter.encode(),
                createdAtMs = now,
                updatedAtMs = now,
            ),
        )
    }

    suspend fun renameAlbum(id: Long, name: String) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        albumDao.rename(id, cleanName, System.currentTimeMillis())
    }

    suspend fun setAlbumPinned(id: Long, pinned: Boolean) {
        albumDao.setPinned(id, pinned, System.currentTimeMillis())
    }

    suspend fun deleteAlbum(id: Long) = albumDao.delete(id)

    private fun SqlQuery.toSimpleQuery(): SimpleSQLiteQuery =
        SimpleSQLiteQuery(sql, args.toTypedArray())

    private fun SmartAlbumEntity.toDomain(): SmartAlbum = SmartAlbum(
        id = id,
        name = name,
        filter = runCatching { SearchFilter.decode(queryJson) }.getOrDefault(SearchFilter()),
        pinned = pinned,
        createdAtMs = createdAtMs,
    )

    private fun TagCountRow.toDomain(): TagCount = TagCount(
        tagId = tagId,
        labelZh = labelZh,
        labelEn = labelEn,
        count = count,
    )

    private fun SearchAssetRow.toDomain(): MediaAsset = MediaAsset(
        id = id,
        uri = uri,
        type = MediaType.fromValue(mediaType),
        displayName = displayName,
        mimeType = "",
        sizeBytes = sizeBytes,
        durationMs = durationMs,
        width = null,
        height = null,
        dateTakenMs = dateTakenMs,
        dateAddedMs = dateAddedMs,
        dateModifiedMs = dateModifiedMs,
        bucketId = null,
        bucketName = null,
        relativePath = null,
        isScreenshot = false,
        isScreenRecording = false,
        orientation = 0,
    )
}
