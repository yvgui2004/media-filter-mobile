package com.yvgui.mediafilter.data.cloud

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import com.yvgui.mediafilter.MainActivity
import com.yvgui.mediafilter.R
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.data.db.AssetTagEntity
import com.yvgui.mediafilter.data.db.BuiltInTags
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.data.db.SystemTags
import com.yvgui.mediafilter.data.db.TagEntity
import com.yvgui.mediafilter.domain.cloud.CLOUD_BATCH_HARD_CAP
import com.yvgui.mediafilter.domain.cloud.CLOUD_BATCH_MAX
import com.yvgui.mediafilter.domain.cloud.CLOUD_MIXED_CONFIDENCE_THRESHOLD
import com.yvgui.mediafilter.domain.cloud.CloudBatchStatus
import com.yvgui.mediafilter.domain.cloud.CloudConfigException
import com.yvgui.mediafilter.domain.cloud.CloudEndpoint
import com.yvgui.mediafilter.domain.cloud.CloudItemStatus
import com.yvgui.mediafilter.domain.cloud.CloudMode
import com.yvgui.mediafilter.domain.cloud.CloudParseException
import com.yvgui.mediafilter.domain.cloud.CloudPrompt
import com.yvgui.mediafilter.domain.cloud.CloudRequestException
import com.yvgui.mediafilter.domain.cloud.CloudRetry
import com.yvgui.mediafilter.domain.cloud.CloudRetryableException
import com.yvgui.mediafilter.domain.cloud.CloudTag
import com.yvgui.mediafilter.domain.cloud.CloudTagResult
import com.yvgui.mediafilter.domain.cloud.CloudUsage
import com.yvgui.mediafilter.domain.tag.TagSource
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class CloudBatchActivity(
    val batchId: Long,
    val total: Int = 0,
    val done: Int = 0,
    val failed: Int = 0,
    val bytesSent: Long = 0,
    val currentName: String? = null,
)

/**
 * "Queue all" session: after one confirmation the worker keeps creating batches from
 * the candidate queue until it is empty, the user stops it, or the configuration breaks.
 * Only the active flag is persisted; counters describe the current app run.
 */
data class CloudQueueState(
    val active: Boolean,
    val doneItems: Int = 0,
    val failedItems: Int = 0,
    val batches: Int = 0,
    val bytesSent: Long = 0,
    val message: String? = null,
)

sealed interface CloudConfirmResult {
    data class Started(val batchId: Long) : CloudConfirmResult
    data object NotConfigured : CloudConfirmResult
    data object AlreadyActive : CloudConfirmResult
    data object Empty : CloudConfirmResult
}

sealed interface CloudTestResult {
    data class Success(val millis: Long) : CloudTestResult
    data class Failure(val message: String) : CloudTestResult
}

/**
 * App-scoped cloud tagging coordinator. Candidate counts come from SQL; nothing is
 * uploaded until a batch is confirmed. One worker runs a batch as waves of up to four
 * parallel thumbnail requests, persists every item transition to Room, and resumes
 * only after the user asks.
 */
class CloudUploadManager(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.get(appContext)
    private val dao = db.cloudDao()
    private val mediaDao = db.mediaAssetDao()
    private val taggingDao = db.taggingDao()
    private val thumbnailer = CloudThumbnailer(appContext)
    private val client = CloudClient()
    private val configStore = CloudConfigStore(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tagMutex = Mutex()

    val config: StateFlow<CloudConfig> = configStore.state
    val batches = dao.observeBatches()

    private val _activity = MutableStateFlow<CloudBatchActivity?>(null)
    val activity: StateFlow<CloudBatchActivity?> = _activity.asStateFlow()

    private val _queue = MutableStateFlow<CloudQueueState?>(null)
    val queue: StateFlow<CloudQueueState?> = _queue.asStateFlow()

    /** Live candidate count; local mode is always zero. */
    val pendingCount: StateFlow<Int> = combine(
        configStore.state,
        dao.observeCandidateCount(
            allMode = 0,
            threshold = CLOUD_MIXED_CONFIDENCE_THRESHOLD,
        ),
        dao.observeCandidateCount(
            allMode = 1,
            threshold = CLOUD_MIXED_CONFIDENCE_THRESHOLD,
        ),
    ) { cfg, mixed, all ->
        when (cfg.mode) {
            CloudMode.LOCAL -> 0
            CloudMode.MIXED -> mixed
            CloudMode.CLOUD -> all
        }
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0,
    )

    @Volatile
    private var workJob: Job? = null

    @Volatile
    private var pauseRequestedFor: Long? = null

    @Volatile
    private var cancelRequestedFor: Long? = null

    init {
        createChannel()
        registerNetworkCallback()
        scope.launch {
            taggingDao.upsertTags(SystemTags.ALL)
            dao.resetRunningItems(System.currentTimeMillis())
            dao.resetRunningBatches()
            cleanupLegacyCache()
            if (configStore.isQueueAll()) {
                val cfg = configStore.state.value
                if (cfg.mode != CloudMode.LOCAL && configProblem(cfg) == null) {
                    _queue.value = CloudQueueState(active = true)
                } else {
                    configStore.setQueueAll(false)
                }
            }
            startWorker()
        }
    }

    // ---------------------------------------------------------------- settings

    fun setMode(mode: CloudMode) = configStore.setMode(mode)

    fun setEndpoint(endpoint: String) = configStore.setEndpoint(endpoint)

    fun setModel(model: String) = configStore.setModel(model)

    fun setOnlyWifi(enabled: Boolean) {
        configStore.setOnlyWifi(enabled)
        if (!enabled) scope.launch { maybeResumePaused() }
    }

    fun setPricing(inputPerMillion: Double, outputPerMillion: Double) {
        configStore.setPricing(inputPerMillion, outputPerMillion)
    }

    fun saveApiKey(key: String): Result<Unit> = configStore.saveApiKey(key)

    fun clearApiKey() = configStore.clearApiKey()

    fun observeCustomTags() = taggingDao.observeCustomTags()

    suspend fun addCustomTag(raw: String): String? = tagMutex.withLock {
        val label = raw.trim()
        if (label.isEmpty()) return@withLock "标签不能为空"
        if (label.length > MAX_TAG_LENGTH) return@withLock "标签最多 $MAX_TAG_LENGTH 字"
        val custom = taggingDao.customTags()
        if (custom.size >= MAX_CUSTOM_TAGS) return@withLock "最多 $MAX_CUSTOM_TAGS 个自定义标签"
        if (custom.any { it.labelZh.equals(label, ignoreCase = true) } ||
            BuiltInTags.ALL.any { it.labelZh.equals(label, ignoreCase = true) }
        ) {
            return@withLock "已存在同名标签"
        }
        taggingDao.upsertTags(
            listOf(
                TagEntity(
                    id = customTagId(label),
                    groupKey = CUSTOM_GROUP,
                    kind = 1,
                    labelZh = label,
                    labelEn = label,
                ),
            ),
        )
        null
    }

    /** Keeps the tag row so existing asset links stay searchable, but drops it from prompts. */
    suspend fun removeCustomTag(id: String) {
        taggingDao.retireCustomTag(id)
    }

    suspend fun testConnection(): CloudTestResult {
        val cfg = configStore.state.value
        val problem = configProblem(cfg)
        if (problem != null) return CloudTestResult.Failure(problem)
        val key = configStore.readApiKey()
            ?: return CloudTestResult.Failure("API Key 不可用，请重新设置")
        return try {
            val millis = withContext(Dispatchers.IO) {
                client.testConnection(cfg.endpoint, cfg.model, key)
            }
            CloudTestResult.Success(millis)
        } catch (e: CloudRequestException) {
            CloudTestResult.Failure(e.message ?: "连接失败")
        } catch (e: Exception) {
            CloudTestResult.Failure("连接失败：${e.message ?: e::class.simpleName}")
        }
    }

    // ---------------------------------------------------------------- batches

    suspend fun previewCandidates(limit: Int = CLOUD_BATCH_HARD_CAP): List<MediaAssetEntity> {
        val cfg = configStore.state.value
        return dao.candidates(
            allMode = if (cfg.mode == CloudMode.CLOUD) 1 else 0,
            threshold = CLOUD_MIXED_CONFIDENCE_THRESHOLD,
            limit = limit.coerceIn(1, CLOUD_BATCH_HARD_CAP),
        )
    }

    suspend fun confirmUpload(assetIds: List<Long>): CloudConfirmResult {
        val cfg = configStore.state.value
        if (cfg.mode == CloudMode.LOCAL) return CloudConfirmResult.NotConfigured
        if (configProblem(cfg) != null) return CloudConfirmResult.NotConfigured
        if (dao.activeBatch() != null) return CloudConfirmResult.AlreadyActive
        val ids = assetIds.distinct().take(CLOUD_BATCH_HARD_CAP)
        val assets = mediaDao.getByIds(ids)
            .filter { it.deletedAtMs == null }
        val batchId = createBatch(assets, cfg) ?: return CloudConfirmResult.Empty
        startWorker()
        return CloudConfirmResult.Started(batchId)
    }

    /**
     * Starts the continuous queue: one explicit confirmation, then the worker keeps
     * taking 20-item batches from the candidate queue until nothing is left.
     */
    suspend fun startQueueAll(): CloudConfirmResult {
        val cfg = configStore.state.value
        if (cfg.mode == CloudMode.LOCAL) return CloudConfirmResult.NotConfigured
        if (configProblem(cfg) != null) return CloudConfirmResult.NotConfigured
        if (dao.activeBatch() != null) return CloudConfirmResult.AlreadyActive
        if (_queue.value?.active == true) return CloudConfirmResult.AlreadyActive
        val allMode = if (cfg.mode == CloudMode.CLOUD) 1 else 0
        val remaining = dao.observeCandidateCount(allMode, CLOUD_MIXED_CONFIDENCE_THRESHOLD).first()
        if (remaining <= 0) return CloudConfirmResult.Empty
        val ids = dao.candidates(
            allMode = allMode,
            threshold = CLOUD_MIXED_CONFIDENCE_THRESHOLD,
            limit = CLOUD_BATCH_MAX,
        ).map { it.id }
        configStore.setQueueAll(true)
        _queue.value = CloudQueueState(active = true)
        val result = confirmUpload(ids)
        if (result !is CloudConfirmResult.Started) {
            stopQueueInternal(if (result is CloudConfirmResult.Empty) "暂无可上传项" else null)
        }
        return result
    }

    /** Stops chaining after the current batch; the batch itself keeps running. */
    fun stopQueue() {
        if (_queue.value?.active != true) return
        stopQueueInternal("已停止排队，当前批次完成后结束")
    }

    private fun stopQueueInternal(message: String?) {
        configStore.setQueueAll(false)
        _queue.update { it?.copy(active = false, message = message) }
    }

    private fun queueActive(): Boolean =
        _queue.value?.active == true && configStore.isQueueAll()

    private suspend fun createBatch(
        assets: List<MediaAssetEntity>,
        cfg: CloudConfig,
    ): Long? {
        if (assets.isEmpty()) return null
        val alreadyTagged = dao.cloudTaggedAssetIds(assets.map { it.id }).toSet()
        val targets = assets.filter { it.id !in alreadyTagged }
        if (targets.isEmpty()) return null
        val now = System.currentTimeMillis()
        return db.withTransaction {
            val id = dao.insertBatch(
                CloudBatchEntity(
                    mode = cfg.mode.value,
                    status = CloudBatchStatus.CONFIRMED,
                    createdAtMs = now,
                    confirmedAtMs = now,
                    itemCount = targets.size,
                    model = cfg.model,
                    inputPricePerM = cfg.inputPricePerM,
                    outputPricePerM = cfg.outputPricePerM,
                ),
            )
            dao.insertItems(
                targets.map { asset ->
                    CloudBatchItemEntity(
                        batchId = id,
                        assetId = asset.id,
                        state = CloudItemStatus.QUEUED,
                        updatedAtMs = now,
                    )
                },
            )
            id
        }
    }

    /** Creates the next queue batch; returns false when the queue is finished or broken. */
    private suspend fun enqueueNextQueueBatch(): Boolean {
        val cfg = configStore.state.value
        if (cfg.mode == CloudMode.LOCAL) {
            stopQueueInternal("已切换为纯本地，排队结束")
            return false
        }
        val problem = configProblem(cfg)
        if (problem != null) {
            stopQueueInternal("排队已停止：$problem")
            return false
        }
        val allMode = if (cfg.mode == CloudMode.CLOUD) 1 else 0
        val assets = dao.candidates(
            allMode = allMode,
            threshold = CLOUD_MIXED_CONFIDENCE_THRESHOLD,
            limit = CLOUD_BATCH_MAX,
        )
        if (createBatch(assets, cfg) == null) {
            stopQueueInternal("全部处理完成")
            return false
        }
        return true
    }

    fun pause(batchId: Long) {
        pauseRequestedFor = batchId
        val job = workJob
        if (job == null || !job.isActive) {
            scope.launch {
                val now = System.currentTimeMillis()
                db.withTransaction {
                    dao.requeueRunningItems(batchId, now)
                    dao.markPaused(batchId, null)
                }
                _activity.value = null
            }
        }
    }

    fun resume(batchId: Long) {
        pauseRequestedFor = null
        cancelRequestedFor = null
        scope.launch {
            val batch = dao.getBatch(batchId) ?: return@launch
            if (batch.status != CloudBatchStatus.PAUSED) return@launch
            dao.markConfirmed(batchId)
            startWorker()
        }
    }

    fun cancel(batchId: Long) {
        cancelRequestedFor = batchId
        client.abort()
        // Cancelling the running batch also ends a queue-all session; otherwise the
        // worker would simply start the next batch and look unresponsive.
        if (_queue.value?.active == true) stopQueueInternal("已取消排队")
        val job = workJob
        if (job == null || !job.isActive) {
            scope.launch { finalizeCanceled(batchId) }
        }
    }

    fun retryFailed(batchId: Long) {
        pauseRequestedFor = null
        cancelRequestedFor = null
        scope.launch {
            if (dao.activeBatch() != null) return@launch
            val batch = dao.getBatch(batchId) ?: return@launch
            if (batch.status !in CloudBatchStatus.FINISHED) return@launch
            val now = System.currentTimeMillis()
            db.withTransaction {
                val failedIds = dao.failedAssetIds(batchId)
                if (failedIds.isNotEmpty()) {
                    taggingDao.deleteAssetTags(failedIds, SystemTags.PROCESS_FAILED)
                }
                dao.resetFailedItems(batchId, now)
                dao.markConfirmed(batchId)
            }
            startWorker()
        }
    }

    /** Per-item retry from the failure list: re-queues one item and clears its tag. */
    fun retryFailedItem(batchId: Long, assetId: Long) {
        pauseRequestedFor = null
        cancelRequestedFor = null
        scope.launch {
            if (dao.activeBatch() != null) return@launch
            val batch = dao.getBatch(batchId) ?: return@launch
            if (batch.status !in CloudBatchStatus.FINISHED) return@launch
            val now = System.currentTimeMillis()
            db.withTransaction {
                taggingDao.deleteAssetTags(listOf(assetId), SystemTags.PROCESS_FAILED)
                dao.resetFailedItem(batchId, assetId, now)
                dao.markConfirmed(batchId)
            }
            startWorker()
        }
    }

    /** Rows behind the cloud failure sheet; only collected while it is open. */
    fun observeFailures(batchId: Long) = dao.observeFailures(batchId)

    suspend fun remove(batchId: Long) {
        if (dao.activeBatch()?.id == batchId) return
        db.withTransaction {
            dao.deleteItems(batchId)
            dao.deleteBatch(batchId)
        }
    }

    // ---------------------------------------------------------------- worker

    @Synchronized
    private fun startWorker() {
        if (workJob?.isActive == true) return
        val job = scope.launch { runWorker() }
        workJob = job
        job.invokeOnCompletion {
            if (workJob === job) workJob = null
        }
    }

    private suspend fun runWorker() {
        try {
            while (true) {
                val batch = dao.runnableBatch()
                if (batch == null) {
                    if (!queueActive()) break
                    // A paused batch (manual pause, Wi-Fi wait) keeps the session idle
                    // until resume or the network callback; do not skip past it.
                    if (dao.activeBatch() != null) break
                    if (!enqueueNextQueueBatch()) break
                    continue
                }
                runBatch(batch)
                if (!queueActive()) break
                val latest = dao.getBatch(batch.id)
                if (latest == null) {
                    stopQueueInternal("排队已停止：批次丢失")
                    break
                }
                _queue.update {
                    it?.copy(
                        doneItems = it.doneItems + latest.uploadedItems,
                        failedItems = it.failedItems + latest.failedItems,
                        batches = it.batches + 1,
                        bytesSent = it.bytesSent + latest.bytesSent,
                    )
                }
                when (latest.status) {
                    CloudBatchStatus.DONE -> Unit
                    // Paused waits for a manual resume or the network callback; the queue
                    // session stays on so resume() continues the chain.
                    CloudBatchStatus.PAUSED -> break
                    CloudBatchStatus.CANCELED -> {
                        stopQueueInternal("已取消排队")
                        break
                    }
                    CloudBatchStatus.FAILED -> {
                        stopQueueInternal("排队已停止：${latest.lastError ?: "批次失败"}")
                        break
                    }
                    else -> break
                }
            }
        } finally {
            _activity.value = null
        }
    }

    private suspend fun runBatch(batch: CloudBatchEntity) {
        val batchId = batch.id
        val bytesSent = AtomicLong(batch.bytesSent)
        try {
            val config = configStore.state.value
            configProblem(config)?.let { problem ->
                failBatch(batchId, problem, bytesSent.get())
                return
            }
            val key = configStore.readApiKey()
            if (key.isNullOrBlank()) {
                failBatch(batchId, "API Key 不可用，请重新设置", bytesSent.get())
                return
            }
            if (!hasNetwork()) {
                pauseFor(batchId, NETWORK_UNAVAILABLE)
                return
            }
            if (config.onlyWifi && !isWifi()) {
                pauseFor(batchId, WAIT_WIFI)
                return
            }
            dao.markRunning(batchId)
            val initial = dao.counts(batchId)
            _activity.value = CloudBatchActivity(
                batchId = batchId,
                total = batch.itemCount,
                done = initial.done,
                failed = initial.failed,
                bytesSent = bytesSent.get(),
            )
            val vocabulary = buildVocabulary()
            // Requests run in parallel; a 429 shrinks the window for the rest of the
            // batch instead of failing items. Reset per batch so a throttled run does
            // not stay slow forever.
            val parallel = AtomicInteger(MAX_PARALLEL)
            val fatal = AtomicReference<String?>(null)
            val progressMutex = Mutex()

            while (true) {
                if (cancelRequestedFor == batchId) {
                    finalizeCanceled(batchId)
                    return
                }
                if (pauseRequestedFor == batchId) {
                    pauseFor(batchId, null)
                    return
                }
                val cfg = configStore.state.value
                val apiKey = configStore.readApiKey()
                if (configProblem(cfg) != null || apiKey.isNullOrBlank()) {
                    failBatch(batchId, "云端配置不完整，请检查设置", bytesSent.get())
                    return
                }
                if (!hasNetwork()) {
                    pauseFor(batchId, NETWORK_UNAVAILABLE)
                    return
                }
                if (cfg.onlyWifi && !isWifi()) {
                    pauseFor(batchId, WAIT_WIFI)
                    return
                }
                val items = claimWave(batchId, parallel.get())
                if (items.isEmpty()) break
                coroutineScope {
                    items.map { item ->
                        async(Dispatchers.Default) {
                            try {
                                processItem(
                                    batchId = batchId,
                                    item = item,
                                    cfg = cfg,
                                    apiKey = apiKey,
                                    vocabulary = vocabulary,
                                    bytesSent = bytesSent,
                                    fatal = fatal,
                                    parallel = parallel,
                                    progressMutex = progressMutex,
                                )
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.e(TAG, "Cloud item failed: ${item.assetId}", e)
                                runCatching {
                                    dao.markItemFailed(
                                        batchId,
                                        item.assetId,
                                        "处理异常：${e.message ?: e::class.simpleName}",
                                        0L,
                                        System.currentTimeMillis(),
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }
                // Every child has returned, so nothing is really running any more.
                // Requeue leftovers from pause/cancel/network exits; otherwise a wave
                // that stopped early would strand them in RUNNING.
                dao.requeueRunningItems(batchId, System.currentTimeMillis())
                if (cancelRequestedFor == batchId) {
                    finalizeCanceled(batchId)
                    return
                }
                fatal.get()?.let { message ->
                    failBatch(batchId, message, bytesSent.get())
                    return
                }
                if (pauseRequestedFor == batchId) {
                    pauseFor(batchId, null)
                    return
                }
            }

            val counts = dao.counts(batchId)
            val usage = dao.usage(batchId)
            val error = if (counts.failed > 0) dao.firstItemError(batchId) else null
            val status = if (counts.done == 0 && counts.failed > 0) {
                CloudBatchStatus.FAILED
            } else {
                CloudBatchStatus.DONE
            }
            dao.updateProgress(
                batchId,
                counts.done,
                counts.failed,
                bytesSent.get(),
                usage.promptTokens,
                usage.completionTokens,
                usage.totalTokens,
                usage.durationMs,
                error,
            )
            dao.finishBatch(batchId, status, error, System.currentTimeMillis())
            notifyFinished(batchId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud worker stopped", e)
            runCatching {
                failBatch(batchId, "上传中断：${e.message ?: e::class.simpleName}", bytesSent.get())
            }
        }
    }

    /** Marks up to [limit] queued items RUNNING; only the supervisor claims, so no race. */
    private suspend fun claimWave(batchId: Long, limit: Int): List<CloudBatchItemEntity> {
        val claimed = ArrayList<CloudBatchItemEntity>(limit)
        val now = System.currentTimeMillis()
        while (claimed.size < limit) {
            val item = dao.nextQueuedItem(batchId) ?: break
            dao.markItemRunning(batchId, item.assetId, now)
            claimed += item
        }
        return claimed
    }

    /**
     * One item inside a wave: decode, request, persist. Up to MAX_PARALLEL of these run
     * side by side. Pause/cancel/network exits leave the row RUNNING for the supervisor
     * to requeue; only the supervisor pauses, cancels or fails the whole batch.
     */
    private suspend fun processItem(
        batchId: Long,
        item: CloudBatchItemEntity,
        cfg: CloudConfig,
        apiKey: String,
        vocabulary: List<String>,
        bytesSent: AtomicLong,
        fatal: AtomicReference<String?>,
        parallel: AtomicInteger,
        progressMutex: Mutex,
    ) {
        val asset = mediaDao.getById(item.assetId)
        if (asset == null || asset.deletedAtMs != null) {
            dao.markItemFailed(
                batchId,
                item.assetId,
                "文件已删除",
                0L,
                System.currentTimeMillis(),
            )
            progressMutex.withLock { publishProgress(batchId, bytesSent.get()) }
            return
        }
        _activity.update { it?.copy(currentName = asset.displayName) }
        if (stopWaveRequested(batchId)) return
        val frames = try {
            withContext(Dispatchers.IO) { thumbnailer.frames(asset) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail failed for asset ${asset.id}", e)
            db.withTransaction {
                dao.markItemFailed(
                    batchId,
                    item.assetId,
                    "无法读取缩略帧",
                    0L,
                    System.currentTimeMillis(),
                )
                // Decoding failed permanently for this media: keep it out of future
                // batches and surface it in the failure list until manually retried.
                markProcessFailed(asset.id)
            }
            progressMutex.withLock { publishProgress(batchId, bytesSent.get()) }
            return
        }
        val frameBytes = frames.sumOf { it.size.toLong() }
        var attempts = item.attempts
        var result: CloudTagResult? = null
        var failure: String? = null
        var fatalError = false
        var lastDurationMs = 0L

        while (attempts < CloudRetry.MAX_ATTEMPTS) {
            if (stopWaveRequested(batchId)) return
            attempts += 1
            val requestStarted = System.currentTimeMillis()
            try {
                result = withContext(Dispatchers.IO) {
                    client.requestTags(
                        endpoint = cfg.endpoint,
                        model = cfg.model,
                        apiKey = apiKey,
                        frames = frames,
                        vocabulary = vocabulary,
                    )
                }
                lastDurationMs = System.currentTimeMillis() - requestStarted
                bytesSent.addAndGet(frameBytes)
                break
            } catch (e: CloudConfigException) {
                lastDurationMs = System.currentTimeMillis() - requestStarted
                bytesSent.addAndGet(frameBytes)
                val message = e.message ?: "云端配置无效"
                dao.markItemFailed(
                    batchId,
                    item.assetId,
                    message,
                    lastDurationMs,
                    System.currentTimeMillis(),
                )
                progressMutex.withLock { publishProgress(batchId, bytesSent.get()) }
                fatalError = true
                failure = message
                break
            } catch (e: CloudParseException) {
                lastDurationMs = System.currentTimeMillis() - requestStarted
                bytesSent.addAndGet(frameBytes)
                failure = e.message ?: "云端返回无法解析"
                break
            } catch (e: CloudRetryableException) {
                lastDurationMs = System.currentTimeMillis() - requestStarted
                bytesSent.addAndGet(frameBytes)
                // Cancel aborts the sockets; never record that as a failed item.
                if (stopWaveRequested(batchId)) return
                failure = e.message ?: "云端请求失败"
                if (failure.startsWith(RATE_LIMITED)) {
                    parallel.updateAndGet { current -> maxOf(1, current - 1) }
                }
                dao.updateItemAttempts(
                    batchId,
                    item.assetId,
                    attempts,
                    failure,
                    System.currentTimeMillis(),
                )
                progressMutex.withLock { publishProgress(batchId, bytesSent.get()) }
                if (attempts >= CloudRetry.MAX_ATTEMPTS) break
                if (!waitForRetry(batchId, CloudRetry.delayFor(attempts))) return
            }
        }

        if (stopWaveRequested(batchId)) return
        if (fatalError) {
            fatal.compareAndSet(null, failure ?: "云端配置无效")
            return
        }
        val response = result
        if (response != null) {
            writeCloudTags(asset.id, response.tags, System.currentTimeMillis())
            // A successful retry clears a previous 「处理失败」 mark.
            taggingDao.deleteAssetTags(listOf(asset.id), SystemTags.PROCESS_FAILED)
            val usage = response.usage ?: CloudUsage()
            dao.markItemDone(
                batchId,
                item.assetId,
                response.tags.size,
                usage.promptTokens,
                usage.completionTokens,
                usage.totalTokens,
                lastDurationMs,
                System.currentTimeMillis(),
            )
        } else {
            db.withTransaction {
                dao.markItemFailed(
                    batchId,
                    item.assetId,
                    failure ?: "云端请求失败",
                    lastDurationMs,
                    System.currentTimeMillis(),
                )
                if (attempts >= CloudRetry.MAX_ATTEMPTS) {
                    markProcessFailed(asset.id)
                }
            }
        }
        progressMutex.withLock { publishProgress(batchId, bytesSent.get()) }
    }

    private fun stopWaveRequested(batchId: Long): Boolean =
        cancelRequestedFor == batchId || pauseRequestedFor == batchId

    /**
     * Returns false when pause/cancel/network loss interrupts the wait. The caller just
     * returns; the supervisor decides between pausing and retrying the wave.
     */
    private suspend fun waitForRetry(batchId: Long, delayMs: Long): Boolean {
        var waited = 0L
        while (waited < delayMs) {
            delay(minOf(500L, delayMs - waited))
            waited += 500
            if (stopWaveRequested(batchId)) return false
            if (!hasNetwork()) return false
            if (configStore.state.value.onlyWifi && !isWifi()) return false
        }
        return true
    }

    private suspend fun publishProgress(batchId: Long, bytesSent: Long) {
        val counts = dao.counts(batchId)
        val usage = dao.usage(batchId)
        val error = dao.firstItemError(batchId)
        dao.updateProgress(
            batchId,
            counts.done,
            counts.failed,
            bytesSent,
            usage.promptTokens,
            usage.completionTokens,
            usage.totalTokens,
            usage.durationMs,
            error,
        )
        _activity.update {
            it?.copy(done = counts.done, failed = counts.failed, bytesSent = bytesSent)
        }
    }

    private suspend fun pauseFor(batchId: Long, message: String?) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.requeueRunningItems(batchId, now)
            dao.markPaused(batchId, message)
        }
        if (pauseRequestedFor == batchId) pauseRequestedFor = null
        _activity.value = null
    }

    private suspend fun failBatch(batchId: Long, message: String, bytesSent: Long) {
        val counts = dao.counts(batchId)
        val usage = dao.usage(batchId)
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.updateProgress(
                batchId,
                counts.done,
                counts.failed,
                bytesSent,
                usage.promptTokens,
                usage.completionTokens,
                usage.totalTokens,
                usage.durationMs,
                message,
            )
            dao.finishBatch(batchId, CloudBatchStatus.FAILED, message, now)
        }
        _activity.value = null
        notifyFinished(batchId)
    }

    private suspend fun finalizeCanceled(batchId: Long) {
        val current = dao.getBatch(batchId) ?: return
        if (current.status !in CloudBatchStatus.ACTIVE) {
            if (cancelRequestedFor == batchId) cancelRequestedFor = null
            _activity.value = null
            return
        }
        val now = System.currentTimeMillis()
        db.withTransaction {
            dao.cancelUnfinishedItems(batchId, now)
            dao.finishBatch(batchId, CloudBatchStatus.CANCELED, null, now)
        }
        if (cancelRequestedFor == batchId) cancelRequestedFor = null
        _activity.value = null
    }

    /** Writes the app-owned status tag; the tag row is seeded in [init] and by migration. */
    private suspend fun markProcessFailed(assetId: Long, now: Long = System.currentTimeMillis()) {
        taggingDao.upsertAssetTags(
            listOf(
                AssetTagEntity(
                    assetId = assetId,
                    tagId = SystemTags.PROCESS_FAILED,
                    source = TagSource.SYSTEM,
                    confidence = null,
                    createdAtMs = now,
                ),
            ),
        )
    }

    private suspend fun writeCloudTags(assetId: Long, tags: List<CloudTag>, now: Long) {
        if (tags.isEmpty()) return
        val index = (BuiltInTags.ALL + taggingDao.customTags())
            .associateBy { it.labelZh.lowercase(Locale.ROOT) }
        val rows = tags.mapNotNull { tag ->
            val row = index[tag.name.lowercase(Locale.ROOT)] ?: return@mapNotNull null
            AssetTagEntity(
                assetId = assetId,
                tagId = row.id,
                source = TagSource.CLOUD,
                confidence = tag.confidence,
                createdAtMs = now,
            )
        }
        if (rows.isNotEmpty()) taggingDao.upsertAssetTags(rows)
    }

    private suspend fun buildVocabulary(): List<String> {
        val custom = taggingDao.customTags().map { it.labelZh }
        return CloudPrompt.vocabulary(BuiltInTags.ALL.map { it.labelZh }, custom)
    }

    private fun configProblem(cfg: CloudConfig): String? = when {
        cfg.endpoint.isBlank() -> "请填写服务端点"
        cfg.model.isBlank() -> "请填写模型"
        !cfg.hasKey -> "请设置 API Key"
        else -> CloudEndpoint.validate(cfg.endpoint)
    }

    // ---------------------------------------------------------------- network

    private fun hasNetwork(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isWifi(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun registerNetworkCallback() {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        scope.launch { maybeResumePaused() }
                    }
                },
            )
        }
    }

    /** Resumes only pauses that were caused by network state; manual pauses stay paused. */
    private suspend fun maybeResumePaused() {
        val batch = dao.activeBatch() ?: return
        if (batch.status != CloudBatchStatus.PAUSED) return
        if (batch.lastError !in AUTO_RESUME_ERRORS) return
        val cfg = configStore.state.value
        if (configProblem(cfg) != null) return
        if (!hasNetwork()) return
        if (cfg.onlyWifi && !isWifi()) return
        dao.markConfirmed(batch.id)
        startWorker()
    }

    private fun cleanupLegacyCache() {
        runCatching {
            File(appContext.cacheDir, "cloud").deleteRecursively()
        }
    }

    // ---------------------------------------------------------------- notification

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = appContext.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "批量处理",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "批量压缩、转封装与云端识别的完成通知"
        }
        manager.createNotificationChannel(channel)
    }

    private suspend fun notifyFinished(batchId: Long) {
        val batch = dao.getBatch(batchId) ?: return
        if (batch.status !in setOf(CloudBatchStatus.DONE, CloudBatchStatus.FAILED)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val title = if (batch.status == CloudBatchStatus.DONE) {
            "云端识别完成"
        } else {
            "云端识别失败"
        }
        val text = when {
            batch.status == CloudBatchStatus.FAILED ->
                batch.lastError ?: "云端请求失败"
            batch.failedItems > 0 ->
                "成功 ${batch.uploadedItems} 项 · 失败 ${batch.failedItems} 项"
            else -> "成功 ${batch.uploadedItems} 项 · 发送 ${formatBytes(batch.bytesSent)}"
        }
        val intent = Intent(appContext, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_PAGE, 2)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching {
            appContext.getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1_000_000 -> String.format(Locale.ROOT, "%.1f MB", bytes / 1_000_000.0)
        bytes >= 1_000 -> String.format(Locale.ROOT, "%.0f KB", bytes / 1_000.0)
        else -> "$bytes B"
    }

    private fun customTagId(label: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest(label.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
        val hex = digest.take(4).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        return "custom:$hex"
    }

    private companion object {
        const val TAG = "CloudUploadManager"
        const val MAX_PARALLEL = 4
        const val RATE_LIMITED = "请求过于频繁"
        const val CHANNEL_ID = "batch_processing"
        const val NOTIFICATION_ID = 4103
        const val MAX_CUSTOM_TAGS = 10
        const val MAX_TAG_LENGTH = 20
        const val CUSTOM_GROUP = "custom"
        const val WAIT_WIFI = "等待 Wi-Fi"
        const val NETWORK_UNAVAILABLE = "网络不可用，已暂停"
        val AUTO_RESUME_ERRORS = setOf(WAIT_WIFI, NETWORK_UNAVAILABLE)
    }
}
