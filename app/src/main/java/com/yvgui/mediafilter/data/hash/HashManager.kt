package com.yvgui.mediafilter.data.hash

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import com.yvgui.mediafilter.data.db.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class HashState(
    val running: Boolean = false,
    val done: Int = 0,
    val failed: Int = 0,
    val total: Int = 0,
    val lastError: String? = null,
) {
    val pending: Int get() = (total - done - failed).coerceAtLeast(0)
    val progress: Float get() = if (total <= 0) 0f else (done + failed).toFloat() / total
    val hasWork: Boolean get() = total > 0 && (running || pending > 0)
}

/**
 * Computes perceptual hashes for active images in the background. One worker is
 * enough: the work is thumbnail IO plus a small 32x32 DCT. Results feed the
 * duplicate album and are incremental; new photos are picked up on the next start.
 */
class HashManager(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.get(appContext)
    private val dao = db.assetHashDao()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _running = MutableStateFlow(false)
    private val _lastError = MutableStateFlow<String?>(null)

    private var job: Job? = null

    val state: StateFlow<HashState> = combine(
        dao.observeCounts(),
        _running,
        _lastError,
    ) { counts, running, error ->
        HashState(
            running = running,
            done = counts.done,
            failed = counts.failed,
            total = counts.total,
            lastError = error,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HashState(),
    )

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            _running.value = true
            _lastError.value = null
            try {
                dao.resetInterrupted()
                dao.seedMissing(System.currentTimeMillis())
                var processed = 0
                while (currentCoroutineContext().isActive) {
                    val task = dao.nextTask() ?: break
                    process(task.assetId, task.uri, task.width, task.height)
                    processed++
                    if (processed % 200 == 0) {
                        Log.i(TAG, "Hashing progress: $processed in this run")
                    }
                    // Yield so Room's change notifications and the UI can breathe.
                    if (processed % 20 == 0) delay(1)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Hash analysis stopped", e)
                _lastError.value = e.message ?: "相似图分析中断"
            } finally {
                _running.value = false
            }
        }
    }

    fun retryFailed() {
        scope.launch {
            dao.retryFailed()
            start()
        }
    }

    private suspend fun process(assetId: Long, uri: String, width: Int?, height: Int?) {
        val now = System.currentTimeMillis()
        try {
            val bitmap = loadThumbnail(assetId, Uri.parse(uri))
                ?: throw IllegalStateException("缩略图不可用")
            val bitmapWidth = bitmap.width
            val bitmapHeight = bitmap.height
            val hash = try {
                PerceptualHash.compute(bitmap)
            } finally {
                bitmap.recycle()
            }
            val w = width ?: bitmapWidth
            val h = height ?: bitmapHeight
            val aspect = if (w > 0 && h > 0) (w * 1000L / h).toInt() else 0
            dao.markDone(assetId, hash, aspect, now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            dao.markFailed(assetId, (e.message ?: "分析失败").take(200), now)
            // Small pause so a batch of undecodable files does not spin.
            delay(50)
        }
    }

    @Suppress("DEPRECATION")
    private fun loadThumbnail(assetId: Long, uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appContext.contentResolver.loadThumbnail(uri, Size(96, 96), null)
            } else {
                MediaStore.Images.Thumbnails.getThumbnail(
                    appContext.contentResolver,
                    assetId,
                    MediaStore.Images.Thumbnails.MINI_KIND,
                    null,
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail failed for $assetId: ${e.message}")
            null
        }
    }

    private companion object {
        const val TAG = "HashManager"
    }
}
