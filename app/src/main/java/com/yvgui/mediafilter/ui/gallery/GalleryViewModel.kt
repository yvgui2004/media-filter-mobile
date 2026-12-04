package com.yvgui.mediafilter.ui.gallery

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.data.repository.MediaRepository
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.tag.TaggingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MediaRepository(application)
    private val resolver = application.contentResolver
    private val app = application as MediaFilterApplication
    private val taggingManager = app.taggingManager
    private val hashManager = app.hashManager

    val taggingState: StateFlow<TaggingState> = taggingManager.state

    private val _sync = MutableStateFlow(SyncState())
    private val _error = MutableStateFlow<String?>(null)

    private var syncJob: Job? = null
    private var debounceJob: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleSync()
        }
    }

    private data class GalleryContent(
        val assets: List<MediaAsset>,
        val sections: List<GallerySection>,
    )

    // Group once per database change, not once per sync-progress tick.
    private val content = repository.assets
        .map { assets -> GalleryContent(assets, groupByDay(assets)) }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<GalleryUiState> = combine(
        content,
        _sync,
        _error,
    ) { content, sync, error ->
        GalleryUiState(
            assets = content.assets,
            sections = content.sections,
            sync = sync,
            error = error,
            hasLoaded = sync.hasCompletedOnce || content.assets.isNotEmpty(),
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(30_000),
            initialValue = GalleryUiState(),
        )

    init {
        runCatching {
            resolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
            resolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
        }.onFailure { Log.w(TAG, "Unable to observe MediaStore", it) }
    }

    fun startSync() {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            _sync.update { it.copy(isSyncing = true, processed = 0, total = 0) }
            _error.value = null
            try {
                repository.sync { processed, total ->
                    _sync.update { current ->
                        current.copy(
                            isSyncing = true,
                            processed = processed,
                            total = total,
                        )
                    }
                }
                _sync.update {
                    it.copy(
                        isSyncing = false,
                        processed = it.total,
                        hasCompletedOnce = true,
                    )
                }
                taggingManager.start()
                hashManager.start()
            } catch (e: SecurityException) {
                _error.value = "没有相册访问权限，请重新授权"
                _sync.update { it.copy(isSyncing = false, hasCompletedOnce = true) }
            } catch (e: Exception) {
                Log.e(TAG, "Media sync failed", e)
                _error.value = "建立索引失败：${e.message ?: e::class.simpleName}"
                _sync.update { it.copy(isSyncing = false, hasCompletedOnce = true) }
            }
        }
    }

    fun retry() {
        _error.value = null
        startSync()
    }

    fun startTagging() = taggingManager.start(force = true)

    fun pauseTagging() = taggingManager.pause()

    fun retryTagging() = taggingManager.retryFailed()

    private fun scheduleSync() {
        debounceJob?.cancel()
        debounceJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            startSync()
        }
    }

    override fun onCleared() {
        runCatching { resolver.unregisterContentObserver(observer) }
        super.onCleared()
    }

    private companion object {
        const val TAG = "GalleryViewModel"
        const val DEBOUNCE_MS = 1_500L
    }
}
