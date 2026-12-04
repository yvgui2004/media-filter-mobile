package com.yvgui.mediafilter.ui.albums

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.data.hash.HashManager
import com.yvgui.mediafilter.data.hash.HashState
import com.yvgui.mediafilter.data.repository.DuplicateRepository
import com.yvgui.mediafilter.data.repository.DuplicateSummary
import com.yvgui.mediafilter.data.repository.ManualAlbumCard
import com.yvgui.mediafilter.data.repository.ManualAlbumRepository
import com.yvgui.mediafilter.data.search.SearchRepository
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.search.SearchFilter
import com.yvgui.mediafilter.domain.search.SmartAlbum
import com.yvgui.mediafilter.domain.search.SystemAlbum
import com.yvgui.mediafilter.domain.search.SystemAlbums
import com.yvgui.mediafilter.domain.tag.TaggingState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlbumCard(
    val key: String,
    val name: String,
    val count: Int,
    val covers: List<MediaAsset>,
    val filter: SearchFilter,
    val system: Boolean,
    val albumId: Long? = null,
    val pinned: Boolean = false,
)

data class SmartAlbumsUiState(
    val systemPrimary: List<AlbumCard> = emptyList(),
    val systemDefaults: List<AlbumCard> = emptyList(),
    val systemMore: List<AlbumCard> = emptyList(),
    val userAlbums: List<AlbumCard> = emptyList(),
    val manualAlbums: List<ManualAlbumCard> = emptyList(),
    val duplicates: DuplicateSummary? = null,
    val hash: HashState = HashState(),
)

private data class AlbumStats(
    val count: Int,
    val covers: List<MediaAsset>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class SmartAlbumsViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SearchRepository(application)
    private val manualRepository = ManualAlbumRepository(application)
    private val duplicateRepository = DuplicateRepository(application)
    private val hashManager: HashManager = (application as MediaFilterApplication).hashManager

    val taggingState: StateFlow<TaggingState> =
        (application as MediaFilterApplication).taggingManager.state

    val hashState: StateFlow<HashState> = hashManager.state

    private fun stats(filter: SearchFilter): Flow<AlbumStats> = combine(
        repository.count(filter),
        repository.search(filter, limit = 4),
    ) { count, covers -> AlbumStats(count, covers) }

    private val systemCards: Flow<List<AlbumCard>> = combine(
        SystemAlbums.ALL.map { album ->
            stats(album.filter).map { album to it }
        },
    ) { pairs ->
        pairs.map { (album, stats) -> album.toCard(stats) }
    }

    private val userCards: Flow<List<AlbumCard>> = repository.albums
        .flatMapLatest { albums ->
            if (albums.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(albums.map { album -> stats(album.filter).map { album to it } }) { pairs ->
                    pairs.map { (album, stats) -> album.toCard(stats) }
                }
            }
        }

    private val duplicateSummary: Flow<DuplicateSummary?> = duplicateRepository.summary
        .map { it as DuplicateSummary? }

    val uiState: StateFlow<SmartAlbumsUiState> = combine(
        combine(systemCards, userCards, manualRepository.albums) { system, users, manual ->
            Triple(system, users, manual)
        },
        combine(duplicateSummary, hashState) { duplicates, hash -> duplicates to hash },
    ) { (system, users, manual), (duplicates, hash) ->
        val primaryKeys = SystemAlbums.PRIMARY.map { it.key }.toSet()
        val defaultKeys = SystemAlbums.DEFAULTS.map { it.key }.toSet()
        SmartAlbumsUiState(
            systemPrimary = system.filter { it.key in primaryKeys },
            systemDefaults = system.filter { it.key in defaultKeys },
            systemMore = system.filterNot { it.key in primaryKeys || it.key in defaultKeys },
            userAlbums = users,
            manualAlbums = manual,
            duplicates = duplicates,
            hash = hash,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(30_000),
        SmartAlbumsUiState(),
    )

    fun renameAlbum(id: Long, name: String) {
        viewModelScope.launch { repository.renameAlbum(id, name) }
    }

    fun deleteAlbum(id: Long) {
        viewModelScope.launch { repository.deleteAlbum(id) }
    }

    fun setPinned(id: Long, pinned: Boolean) {
        viewModelScope.launch { repository.setAlbumPinned(id, pinned) }
    }

    fun createManualAlbum(name: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = manualRepository.create(name)
            onCreated(id)
        }
    }

    fun renameManualAlbum(id: Long, name: String) {
        viewModelScope.launch { manualRepository.rename(id, name) }
    }

    fun deleteManualAlbum(id: Long) {
        viewModelScope.launch { manualRepository.delete(id) }
    }

    fun startHashAnalysis() {
        hashManager.start()
    }

    fun retryHashAnalysis() {
        hashManager.retryFailed()
    }

    private fun SystemAlbum.toCard(stats: AlbumStats) = AlbumCard(
        key = key,
        name = name,
        count = stats.count,
        covers = stats.covers,
        filter = filter,
        system = true,
    )

    private fun SmartAlbum.toCard(stats: AlbumStats) = AlbumCard(
        key = "album-$id",
        name = name,
        count = stats.count,
        covers = stats.covers,
        filter = filter,
        system = false,
        albumId = id,
        pinned = pinned,
    )
}
