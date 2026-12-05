package com.yvgui.mediafilter.data.tag

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.room.withTransaction
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.data.db.AssetTagEntity
import com.yvgui.mediafilter.data.db.BuiltInTags
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.data.db.SystemTags
import com.yvgui.mediafilter.data.db.TagJobEntity
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.tag.TagJobState
import com.yvgui.mediafilter.domain.tag.TagSource
import com.yvgui.mediafilter.domain.tag.TaggingState
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * App-scoped local tagging coordinator. Two workers share the Room queue; each
 * worker owns one MediaPipe detector. A claimed asset is marked running inside
 * the same transaction that increments its attempt count, so a crash leaves a
 * resumable row rather than a duplicate.
 */
class TaggingManager(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.get(appContext)
    private val dao = db.taggingDao()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val claimMutex = Mutex()

    private val _running = MutableStateFlow(false)
    private val _paused = MutableStateFlow(false)
    private val _lastError = MutableStateFlow<String?>(null)

    private var workJob: Job? = null
    private val loggedItems = AtomicInteger(0)

    val state: StateFlow<TaggingState> = combine(
        dao.observeCounts(),
        dao.observePermanentFailureCount(),
        _running,
        _paused,
        _lastError,
    ) { counts, permanent, running, paused, error ->
        TaggingState(
            running = running,
            paused = paused,
            pending = counts.pending,
            active = counts.active,
            done = counts.done,
            failed = counts.failed,
            permanentFailed = permanent,
            total = counts.total,
            lastError = error,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TaggingState(),
    )

    /** Rows behind the task-center failure sheet; only collected while it is open. */
    val failures = dao.observeFailures()

    @Synchronized
    fun start(force: Boolean = false) {
        if (_paused.value && !force) return
        if (force) _paused.value = false
        if (workJob?.isActive == true) return
        workJob = scope.launch {
            _lastError.value = null
            _running.value = true
            try {
                db.withTransaction {
                    dao.resetInterruptedAssets()
                    dao.resetInterruptedJobs(System.currentTimeMillis())
                    dao.upsertTags(BuiltInTags.ALL + SystemTags.ALL)
                }
                val total = dao.activeCount()
                if (dao.nextAsset(System.currentTimeMillis()) == null && dao.nextRetryAt() == null) {
                    Log.i(TAG, "No pending assets (total=$total)")
                    return@launch
                }
                Log.i(TAG, "Tagging start: total=$total")
                runWorkers()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Tagging stopped", e)
                _lastError.value = e.message ?: "识别中断"
            } finally {
                _running.value = false
                Log.i(TAG, "Tagging stopped")
            }
        }
    }

    @Synchronized
    fun pause() {
        _paused.value = true
        workJob?.cancel()
    }

    fun retryFailed() {
        scope.launch {
            db.withTransaction {
                dao.clearProcessFailedOnFailed()
                dao.resetFailedAssets()
                dao.resetFailedJobs(System.currentTimeMillis())
            }
            start(force = true)
        }
    }

    /** Manual per-item retry: clears the status tag and re-queues the asset. */
    fun retryFailedAsset(assetId: Long) {
        scope.launch {
            db.withTransaction {
                dao.deleteAssetTags(listOf(assetId), SystemTags.PROCESS_FAILED)
                dao.resetFailedAsset(assetId)
                dao.resetFailedJob(assetId, System.currentTimeMillis())
            }
            start(force = true)
        }
    }

    private suspend fun runWorkers() {
        val taggers = mutableListOf<LocalTagger>()
        try {
            repeat(WORKERS) { taggers += LocalTagger(appContext) }
        } catch (e: Exception) {
            Log.e(TAG, "Detector init failed", e)
            taggers.forEach { runCatching { it.close() } }
            _lastError.value = "识别器初始化失败：${e.message ?: e::class.simpleName}"
            return
        }

        coroutineScope {
            taggers.forEachIndexed { index, tagger ->
                launch {
                    try {
                        workerLoop(tagger)
                    } finally {
                        runCatching { tagger.close() }
                    }
                }
            }
        }
    }

    private suspend fun workerLoop(tagger: LocalTagger) {
        while (currentCoroutineContext().isActive) {
            val asset = claimNextAsset()
            if (asset == null) {
                val retryAt = dao.nextRetryAt() ?: break
                val waitMs = (retryAt - System.currentTimeMillis()).coerceIn(MIN_RETRY_WAIT_MS, MAX_RETRY_WAIT_MS)
                delay(waitMs)
                continue
            }
            val started = SystemClock.elapsedRealtime()
            val outcome: Result<TagResult> = try {
                Result.success(
                    withTimeout(
                        if (asset.mediaType == MediaType.VIDEO.value) VIDEO_TIMEOUT_MS else IMAGE_TIMEOUT_MS,
                    ) {
                        tagger.tag(asset)
                    },
                )
            } catch (e: TimeoutCancellationException) {
                Result.failure(IllegalStateException("识别超时"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }

            outcome.fold(
                onSuccess = { complete(asset, it, started) },
                onFailure = { fail(asset, it.message ?: "识别失败", started) },
            )
        }
    }

    private suspend fun claimNextAsset(): MediaAssetEntity? = claimMutex.withLock {
        db.withTransaction {
            val now = System.currentTimeMillis()
            val asset = dao.nextAsset(now) ?: return@withTransaction null
            val job = dao.getJob(asset.id)
            dao.markRunning(asset.id)
            dao.upsertJob(
                (job ?: TagJobEntity(assetId = asset.id, updatedAtMs = now)).copy(
                    state = TagJobState.RUNNING,
                    attempts = (job?.attempts ?: 0) + 1,
                    updatedAtMs = now,
                ),
            )
            asset
        }
    }

    private suspend fun complete(asset: MediaAssetEntity, result: TagResult, started: Long) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.clearLocalTags(asset.id)
            dao.deleteAssetTags(listOf(asset.id), SystemTags.PROCESS_FAILED)
            if (result.hits.isNotEmpty()) {
                dao.upsertAssetTags(
                    result.hits.map { hit ->
                        AssetTagEntity(
                            assetId = asset.id,
                            tagId = hit.tagId,
                            source = TagSource.LOCAL,
                            confidence = hit.confidence,
                            createdAtMs = now,
                        )
                    },
                )
            }
            dao.markDone(asset.id, now)
            val job = dao.getJob(asset.id) ?: TagJobEntity(assetId = asset.id, updatedAtMs = now)
            dao.upsertJob(
                job.copy(
                    state = TagJobState.DONE,
                    lastError = null,
                    nextRetryMs = null,
                    updatedAtMs = now,
                ),
            )
        }
        logSuccess(asset, result, started)
    }

    private suspend fun fail(asset: MediaAssetEntity, message: String, started: Long) {
        val now = System.currentTimeMillis()
        val safeMessage = message.take(300)
        db.withTransaction {
            val job = dao.getJob(asset.id) ?: TagJobEntity(assetId = asset.id, updatedAtMs = now)
            dao.markFailed(asset.id, now)
            dao.upsertJob(
                job.copy(
                    state = TagJobState.FAILED,
                    lastError = safeMessage,
                    nextRetryMs = now + retryDelayMs(job.attempts.coerceAtLeast(1)),
                    updatedAtMs = now,
                ),
            )
            if (job.attempts >= MAX_ATTEMPTS) {
                // Third failure: stop retrying and mark the asset for the failure list.
                dao.upsertAssetTags(
                    listOf(
                        AssetTagEntity(
                            assetId = asset.id,
                            tagId = SystemTags.PROCESS_FAILED,
                            source = TagSource.SYSTEM,
                            confidence = null,
                            createdAtMs = now,
                        ),
                    ),
                )
            }
        }
        logFailure(asset, safeMessage, started)
    }

    private fun logSuccess(asset: MediaAssetEntity, result: TagResult, started: Long) {
        val count = loggedItems.incrementAndGet()
        if (count > 5 && count % 100 != 0) return
        val tags = result.hits.joinToString { hit ->
            String.format(Locale.US, "%s:%.2f", hit.tagId, hit.confidence)
        }.ifEmpty { "无标签" }
        Log.i(
            TAG,
            "tagged #$count ${asset.displayName} frames=${result.frames} " +
                "[$tags] ${SystemClock.elapsedRealtime() - started}ms",
        )
    }

    private fun logFailure(asset: MediaAssetEntity, message: String, started: Long) {
        val count = loggedItems.incrementAndGet()
        if (count <= 5 || count % 100 == 0) {
            Log.w(
                TAG,
                "failed #$count ${asset.displayName}: $message " +
                    "(${SystemClock.elapsedRealtime() - started}ms)",
            )
        }
    }

    private companion object {
        const val TAG = "TaggingManager"
        const val WORKERS = 2
        const val MAX_ATTEMPTS = 3
        const val IMAGE_TIMEOUT_MS = 30_000L
        const val VIDEO_TIMEOUT_MS = 60_000L
        const val MIN_RETRY_WAIT_MS = 1_000L
        const val MAX_RETRY_WAIT_MS = 10_000L
    }
}

internal fun retryDelayMs(attempts: Int): Long =
    (60_000L * attempts.coerceIn(1, 60)).coerceAtMost(3_600_000L)
