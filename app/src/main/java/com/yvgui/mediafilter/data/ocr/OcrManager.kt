package com.yvgui.mediafilter.data.ocr

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.room.withTransaction
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.data.db.AssetTagEntity
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.domain.tag.TagSource
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class OcrState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val pending: Int = 0,
    val done: Int = 0,
    val failed: Int = 0,
    val total: Int = 0,
    val lastError: String? = null,
) {
    val progress: Float
        get() = if (total <= 0) 0f else ((done + failed).toFloat() / total).coerceIn(0f, 1f)

    val hasWork: Boolean
        get() = pending > 0 || failed > 0
}

data class OcrKeyword(
    val id: Long,
    val keyword: String,
    val tagId: String,
    val tagLabel: String,
)

data class OcrTagChoice(
    val id: String,
    val label: String,
)

/**
 * Offline OCR coordinator. Two workers recognize images with their own ML Kit client;
 * every finished asset stores its raw text, and keyword rules turn text hits into
 * local tags (TagSource.OCR) so search and smart albums pick them up unchanged.
 */
class OcrManager(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.get(appContext)
    private val dao = db.ocrDao()
    private val taggingDao = db.taggingDao()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val claimMutex = Mutex()

    private val _running = MutableStateFlow(false)
    private val _paused = MutableStateFlow(false)
    private val _lastError = MutableStateFlow<String?>(null)
    private var workJob: Job? = null
    private val loggedItems = AtomicInteger(0)

    val state: StateFlow<OcrState> = combine(
        dao.observeCounts(),
        _running,
        _paused,
        _lastError,
    ) { counts, running, paused, error ->
        OcrState(
            running = running,
            paused = paused,
            pending = (counts.total - counts.done - counts.failed).coerceAtLeast(0),
            done = counts.done,
            failed = counts.failed,
            total = counts.total,
            lastError = error,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OcrState(),
    )

    val keywords = combine(
        dao.observeKeywords(),
        taggingDao.observeCustomTags(),
    ) { rules, custom ->
        val labels = buildMap {
            com.yvgui.mediafilter.data.db.BuiltInTags.ALL.forEach { put(it.id, it.labelZh) }
            custom.forEach { put(it.id, it.labelZh) }
        }
        rules.map { rule ->
            OcrKeyword(
                id = rule.id,
                keyword = rule.keyword,
                tagId = rule.tagId,
                tagLabel = labels[rule.tagId] ?: rule.tagId,
            )
        }
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    /** Permanently failed images; the failure sheet opens them in the viewer. */
    val failures = dao.observeFailures()

    /** Tags a keyword rule may target: the eight local labels plus user custom labels. */
    val availableTags = taggingDao.observeCustomTags()
        .map { custom ->
            (com.yvgui.mediafilter.data.db.BuiltInTags.ALL + custom).map { tag ->
                OcrTagChoice(tag.id, tag.labelZh)
            }
        }
        .stateIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = com.yvgui.mediafilter.data.db.BuiltInTags.ALL.map { tag ->
                OcrTagChoice(tag.id, tag.labelZh)
            },
        )

    init {
        // Offline recognition is free and quiet; start it in the background so a first
        // run over an existing library does not wait for the user to open the task page.
        scope.launch {
            delay(AUTO_START_DELAY_MS)
            start()
        }
    }

    @Synchronized
    fun start(force: Boolean = false) {
        if (_paused.value && !force) return
        if (force) _paused.value = false
        if (workJob?.isActive == true) return
        workJob = scope.launch {
            _lastError.value = null
            _running.value = true
            try {
                if (dao.nextAsset() == null) {
                    Log.i(TAG, "No pending assets for OCR")
                    return@launch
                }
                // Recognition can take minutes; the foreground service keeps the process
                // alive and holds a wake lock while the app is in the background or the
                // screen is off. The finally block below stops it when the run ends.
                OcrService.start(appContext)
                runWorkers()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "OCR stopped", e)
                _lastError.value = e.message ?: "文字识别中断"
            } finally {
                _running.value = false
                // The service only mirrors progress; the run itself owns when it ends.
                OcrService.stop(appContext)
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
            db.withTransaction { dao.resetFailed() }
            start(force = true)
        }
    }

    /** Re-queues one failed image; new failures still need three attempts to stop again. */
    fun retryFailedAsset(assetId: Long) {
        scope.launch {
            dao.resetFailedAsset(assetId)
            start(force = true)
        }
    }

    /** Returns null on success, or a user-facing error. */
    suspend fun addKeyword(rawKeyword: String, tagId: String): String? {
        val keyword = rawKeyword.trim().lowercase(Locale.ROOT)
        if (keyword.isEmpty()) return "关键词不能为空"
        if (keyword.length > MAX_KEYWORD_LENGTH) return "关键词最多 $MAX_KEYWORD_LENGTH 字"
        if (tagId.isBlank()) return "请选择标签"
        if (!insertKeyword(keyword, tagId)) return "关键词已存在"
        // Existing recognition results should benefit immediately, not only the next scan.
        applyRuleToExisting(keyword, tagId)
        return null
    }

    suspend fun insertKeyword(keyword: String, tagId: String): Boolean {
        val existing = dao.keywords().any { it.keyword.equals(keyword, ignoreCase = true) }
        if (existing) return false
        dao.insertKeyword(
            OcrKeywordEntity(
                keyword = keyword,
                tagId = tagId,
                createdAtMs = System.currentTimeMillis(),
            ),
        )
        return true
    }

    fun deleteKeyword(id: Long) {
        scope.launch {
            val rule = dao.keywords().firstOrNull { it.id == id } ?: return@launch
            dao.deleteKeyword(id)
            val affected = dao.assetsMatchingKeyword(rule.keyword)
            if (affected.isEmpty()) return@launch
            affected.chunked(TAG_BATCH).forEach { chunk ->
                dao.deleteOcrTag(chunk, rule.tagId)
            }
            // Another rule may map the same tag; restore those that still match.
            val remaining = dao.keywords()
            if (remaining.isEmpty()) return@launch
            val texts = affected.chunked(TAG_BATCH)
                .flatMap { chunk -> dao.textsFor(chunk) }
                .associateBy { it.assetId }
            val reAdd = affected.filter { assetId ->
                val text = texts[assetId]?.text?.lowercase(Locale.ROOT) ?: return@filter false
                remaining.any { it.tagId == rule.tagId && text.contains(it.keyword) }
            }
            if (reAdd.isNotEmpty()) {
                taggingDao.upsertAssetTags(
                    reAdd.map { assetId ->
                        AssetTagEntity(
                            assetId = assetId,
                            tagId = rule.tagId,
                            source = TagSource.OCR,
                            confidence = 1f,
                            createdAtMs = System.currentTimeMillis(),
                        )
                    },
                )
            }
        }
    }

    private suspend fun applyRuleToExisting(keyword: String, tagId: String) {
        val ids = dao.assetsMatchingKeyword(keyword)
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        ids.chunked(TAG_BATCH).forEach { chunk ->
            taggingDao.upsertAssetTags(
                chunk.map { assetId ->
                    AssetTagEntity(
                        assetId = assetId,
                        tagId = tagId,
                        source = TagSource.OCR,
                        confidence = 1f,
                        createdAtMs = now,
                    )
                },
            )
        }
    }

    /** Live text for the info panel; null until that asset has been recognized. */
    fun observeText(assetId: Long) = dao.observeText(assetId)

    // ---------------------------------------------------------------- workers

    private suspend fun runWorkers() {
        val engines = mutableListOf<OcrEngine>()
        try {
            repeat(WORKERS) { engines += OcrEngine(appContext) }
        } catch (e: Exception) {
            Log.e(TAG, "OCR engine init failed", e)
            engines.forEach { runCatching { it.close() } }
            _lastError.value = "文字识别器初始化失败：${e.message ?: e::class.simpleName}"
            return
        }
        coroutineScope {
            engines.forEach { engine ->
                launch {
                    try {
                        workerLoop(engine)
                    } finally {
                        runCatching { engine.close() }
                    }
                }
            }
        }
    }

    private suspend fun workerLoop(engine: OcrEngine) {
        while (currentCoroutineContext().isActive) {
            val asset = claimNextAsset() ?: break
            val started = SystemClock.elapsedRealtime()
            val outcome = try {
                Result.success(
                    withTimeout(TIMEOUT_MS) {
                        withContext(Dispatchers.Default) { engine.recognize(asset) }
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            outcome.fold(
                onSuccess = { complete(asset, it, started) },
                onFailure = { fail(asset, it.message ?: "文字识别失败") },
            )
        }
    }

    private suspend fun claimNextAsset(): MediaAssetEntity? = claimMutex.withLock {
        db.withTransaction {
            val asset = dao.nextAsset() ?: return@withTransaction null
            val previous = dao.getText(asset.id)
            dao.upsertText(
                (previous ?: AssetTextEntity(
                    assetId = asset.id,
                    updatedAtMs = System.currentTimeMillis(),
                )).copy(
                    state = OcrStatus.RUNNING,
                    attempts = (previous?.attempts ?: 0) + 1,
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
            asset
        }
    }

    private suspend fun complete(asset: MediaAssetEntity, result: OcrResult, started: Long) {
        val now = System.currentTimeMillis()
        val rules = runCatching { dao.keywords() }.getOrDefault(emptyList())
        val lower = result.text.lowercase(Locale.ROOT)
        val hits = rules.filter { lower.contains(it.keyword.lowercase(Locale.ROOT)) }
        db.withTransaction {
            dao.upsertText(
                AssetTextEntity(
                    assetId = asset.id,
                    text = result.text,
                    lineCount = result.lineCount,
                    charCount = result.text.length,
                    state = OcrStatus.DONE,
                    attempts = 0,
                    lastError = null,
                    updatedAtMs = now,
                ),
            )
            dao.deleteAssetTagsBySource(asset.id, TagSource.OCR)
            if (hits.isNotEmpty()) {
                taggingDao.upsertAssetTags(
                    hits.map { rule ->
                        AssetTagEntity(
                            assetId = asset.id,
                            tagId = rule.tagId,
                            source = TagSource.OCR,
                            confidence = 1f,
                            createdAtMs = now,
                        )
                    },
                )
            }
        }
        val count = loggedItems.incrementAndGet()
        if (count <= 5 || count % 100 == 0) {
            Log.i(
                TAG,
                "ocr #$count ${asset.displayName} chars=${result.text.length} " +
                    "tags=${hits.size} ${SystemClock.elapsedRealtime() - started}ms",
            )
        }
    }

    private suspend fun fail(asset: MediaAssetEntity, message: String) {
        val now = System.currentTimeMillis()
        val previous = dao.getText(asset.id)
        dao.upsertText(
            (previous ?: AssetTextEntity(
                assetId = asset.id,
                updatedAtMs = now,
            )).copy(
                state = OcrStatus.FAILED,
                lastError = message.take(300),
                updatedAtMs = now,
            ),
        )
        val count = loggedItems.incrementAndGet()
        if (count <= 5 || count % 100 == 0) {
            Log.w(TAG, "ocr failed #$count ${asset.displayName}: $message")
        }
    }

    companion object {
        const val WORKERS = 2
        private const val TAG = "OcrManager"
        private const val MAX_KEYWORD_LENGTH = 20
        const val TIMEOUT_MS = 25_000L
        const val AUTO_START_DELAY_MS = 3_000L
        const val TAG_BATCH = 500
    }
}
