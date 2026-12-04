package com.yvgui.mediafilter.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yvgui.mediafilter.data.search.SearchHistory
import com.yvgui.mediafilter.data.search.SearchRepository
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.search.SearchFilter
import com.yvgui.mediafilter.domain.search.TagMode
import com.yvgui.mediafilter.domain.search.TypeFilter
import com.yvgui.mediafilter.domain.tag.TagVocabulary
import java.util.Calendar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TagCard(
    val id: String,
    val label: String,
    val count: Int,
)

data class SavedAlbum(
    val id: Long,
    val name: String,
    val filter: SearchFilter,
)

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter(),
    val results: List<MediaAsset>? = null,
    val count: Int? = null,
    val tags: List<TagCard> = emptyList(),
    val recent: List<String> = emptyList(),
    val pending: Boolean = false,
) {
    val isDiscovery: Boolean get() = filter.hasNoCriteria
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SearchRepository(application)
    private val history = SearchHistory(application)

    private val _queryInput = MutableStateFlow("")
    private val _filter = MutableStateFlow(SearchFilter())
    private val _recent = MutableStateFlow(history.load())

    private var queryJob: Job? = null

    private val results: StateFlow<List<MediaAsset>?> = _filter
        .flatMapLatest { filter ->
            if (filter.hasNoCriteria) flowOf(emptyList()) else repository.search(filter)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val count: StateFlow<Int?> = _filter
        .flatMapLatest { filter ->
            if (filter.hasNoCriteria) flowOf(0) else repository.count(filter)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val tagCards: StateFlow<List<TagCard>> = repository.tagCounts()
        .map { rows ->
            val counts = rows.associate { it.tagId to it.count }
            TagVocabulary.BUILT_IN_TAGS.map { tag ->
                TagCard(tag.id, tag.labelZh, counts[tag.id] ?: 0)
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            TagVocabulary.BUILT_IN_TAGS.map { TagCard(it.id, it.labelZh, 0) },
        )

    private val pending = combine(_queryInput, _filter) { input, filter ->
        input.trim() != filter.query
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val uiState: StateFlow<SearchUiState> = combine(
        combine(_queryInput, _filter) { query, filter -> query to filter },
        combine(results, count) { assets, total -> assets to total },
        combine(tagCards, _recent) { tags, recent -> tags to recent },
        pending,
    ) { (query, filter), (assets, total), (tags, recent), isPending ->
        SearchUiState(
            query = query,
            filter = filter,
            results = assets,
            count = total,
            tags = tags,
            recent = recent,
            pending = isPending,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        SearchUiState(recent = history.load()),
    )

    fun onQueryChange(value: String) {
        _queryInput.value = value
        queryJob?.cancel()
        queryJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            _filter.update { it.copy(query = value.trim()) }
        }
    }

    /** Runs immediately when the keyboard search key is pressed. */
    fun commitQuery() {
        queryJob?.cancel()
        val query = _queryInput.value.trim()
        _filter.update { it.copy(query = query) }
        remember(query)
    }

    fun selectRecent(value: String) {
        queryJob?.cancel()
        _queryInput.value = value
        _filter.update { it.copy(query = value.trim()) }
        remember(value)
    }

    fun clearQuery() {
        queryJob?.cancel()
        _queryInput.value = ""
        _filter.update { it.copy(query = "") }
    }

    fun clearRecent() {
        history.clear()
        _recent.value = emptyList()
    }

    fun clearFilters() {
        queryJob?.cancel()
        _queryInput.value = ""
        _filter.value = SearchFilter()
    }

    /** Fresh search screen for the next visit; recent searches stay. */
    fun reset() = clearFilters()

    fun toggleTag(tagId: String) {
        _filter.update { filter ->
            val tags = if (tagId in filter.tags) filter.tags - tagId else filter.tags + tagId
            filter.copy(tags = tags)
        }
    }

    fun clearTags() {
        _filter.update { it.copy(tags = emptySet()) }
    }

    fun toggleTagMode() {
        _filter.update {
            it.copy(tagMode = if (it.tagMode == TagMode.ANY) TagMode.ALL else TagMode.ANY)
        }
    }

    fun setType(type: TypeFilter) {
        _filter.update { filter ->
            filter.copy(type = if (filter.type == type) TypeFilter.ALL else type)
        }
    }

    fun toggleScreenshots() {
        _filter.update { it.copy(screenshotsOnly = !it.screenshotsOnly) }
    }

    fun toggleScreenRecordings() {
        _filter.update { it.copy(screenRecordingsOnly = !it.screenRecordingsOnly) }
    }

    fun saveAlbum(name: String, onSaved: (SavedAlbum) -> Unit) {
        val filter = _filter.value
        val cleanName = name.trim().ifEmpty { suggestedName() }
        viewModelScope.launch {
            val id = repository.saveAlbum(cleanName, filter)
            remember(filter.query)
            onSaved(SavedAlbum(id, cleanName, filter))
        }
    }

    fun suggestedName(): String {
        val filter = _filter.value
        val year = Calendar.getInstance().get(Calendar.YEAR)
        val labels = filter.tags.mapNotNull { id ->
            TagVocabulary.BUILT_IN_TAGS.firstOrNull { it.id == id }?.labelZh
        }.sorted()
        return when {
            filter.screenshotsOnly && labels.isEmpty() && filter.query.isBlank() -> "截屏 · $year"
            filter.screenRecordingsOnly && labels.isEmpty() && filter.query.isBlank() -> "录屏 · $year"
            labels.isNotEmpty() -> labels.joinToString(" + ") + " · " + year
            filter.query.isNotBlank() -> "${filter.query} · $year"
            else -> "我的相册 · $year"
        }
    }

    private fun remember(query: String) {
        if (query.isBlank()) return
        _recent.value = history.add(query)
    }

    private companion object {
        const val DEBOUNCE_MS = 200L
    }
}
