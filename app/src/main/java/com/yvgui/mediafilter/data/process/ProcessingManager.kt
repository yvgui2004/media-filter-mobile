package com.yvgui.mediafilter.data.process

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.core.content.ContextCompat
import com.yvgui.mediafilter.MainActivity
import com.yvgui.mediafilter.R
import com.yvgui.mediafilter.data.db.AppDatabase
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.process.PauseReason
import com.yvgui.mediafilter.domain.process.PreparedItem
import com.yvgui.mediafilter.domain.process.PreflightReport
import com.yvgui.mediafilter.domain.process.ProcessActivity
import com.yvgui.mediafilter.domain.process.ProcessEngine
import com.yvgui.mediafilter.domain.process.ProcessError
import com.yvgui.mediafilter.domain.process.ProcessItemState
import com.yvgui.mediafilter.domain.process.ProcessKind
import com.yvgui.mediafilter.domain.process.ProcessPreset
import com.yvgui.mediafilter.domain.process.ProcessState
import com.yvgui.mediafilter.domain.process.RejectedItem
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.room.withTransaction

/**
 * App-scoped batch processor. One task runs at a time; items run sequentially so the
 * device never competes with itself for an encoder. Task and item rows live in Room, so
 * a restart resumes from the queue instead of losing progress; transient progress stays
 * in [activity] and never touches the database.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class ProcessingManager(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.get(appContext)
    private val dao = db.processDao()
    private val probe = MediaProbe(appContext)
    private val publisher = MediaPublisher(appContext)
    private val media3 = Media3VideoEngine(appContext)
    private val ffmpeg = FFmpegRemuxEngine(appContext)
    private val imageEngine = ImageEngine(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _activity = MutableStateFlow(ProcessActivity())
    val activity: StateFlow<ProcessActivity> = _activity.asStateFlow()

    val tasks = dao.observeTasks()

    private val pauseReason = AtomicReference<PauseReason?>(null)

    @Volatile
    private var workJob: Job? = null

    @Volatile
    private var activeTaskId: Long? = null

    @Volatile
    private var cancelTaskId: Long? = null

    init {
        createChannel()
        scope.launch {
            val now = System.currentTimeMillis()
            db.withTransaction {
                dao.resetRunningItems()
                dao.resetRunningTasks(now)
            }
            cleanupTemp()
            startWorker()
        }
        registerThermalListener()
    }

    fun observeItems(taskId: Long) = dao.observeItems(taskId)

    // ---------------------------------------------------------------- preflight

    /**
     * Reads every selected input before the sheet confirms anything. Unsupported files
     * are reported by name and never enter the queue; nothing is written during preflight.
     */
    suspend fun preflight(
        assets: List<MediaAsset>,
        kind: ProcessKind,
        preset: ProcessPreset,
    ): PreflightReport = withContext(Dispatchers.IO) {
        val accepted = mutableListOf<PreparedItem>()
        val rejected = mutableListOf<RejectedItem>()
        val ranges = mutableListOf<LongRange>()
        var missingAudio = 0
        for (asset in assets) {
            if (kind == ProcessKind.REMUX && asset.type != MediaType.VIDEO) continue
            val item = PreparedItem(
                assetId = asset.id,
                uri = asset.uri,
                displayName = asset.displayName,
                mediaType = asset.type.value,
                mimeType = asset.mimeType,
                inputBytes = asset.sizeBytes,
                durationMs = asset.durationMs ?: 0L,
                width = asset.width ?: 0,
                height = asset.height ?: 0,
            )
            val input = probe.probe(item)
            when (val route = ProcessRouting.decide(input, kind, preset)) {
                is RouteDecision.Reject -> rejected += RejectedItem(
                    displayName = asset.displayName,
                    code = route.code,
                    reason = route.reason,
                )

                else -> {
                    accepted += item
                    ranges += ProcessEstimate.itemRange(
                        inputBytes = asset.sizeBytes,
                        preset = preset,
                        kind = kind,
                        isImage = asset.type == MediaType.IMAGE,
                        sourceHeight = input.height,
                    )
                    if (asset.type == MediaType.VIDEO && !input.hasAudio) missingAudio++
                }
            }
        }
        val estimated = ProcessEstimate.range(kind, preset, accepted.indices.map { index ->
            accepted[index].inputBytes to ranges[index]
        })
        val warnings = buildList {
            if (missingAudio > 0) add("$missingAudio 个视频没有音轨，输出将没有声音")
        }
        PreflightReport(
            kind = kind,
            preset = preset,
            accepted = accepted,
            rejected = rejected,
            warnings = warnings,
            estimatedLowBytes = estimated.first,
            estimatedHighBytes = estimated.last,
            freeBytes = freeSpace(),
        )
    }

    /** Inserts the task and starts the worker. Returns 0 when there is nothing to do. */
    suspend fun enqueue(report: PreflightReport): Long {
        if (report.accepted.isEmpty()) return 0L
        val now = System.currentTimeMillis()
        val task = ProcessTaskEntity(
            kind = report.kind.value,
            preset = report.preset.value,
            engine = if (report.kind == ProcessKind.REMUX) {
                ProcessEngine.FFMPEG_COPY
            } else {
                ProcessEngine.MEDIA3
            },
            state = ProcessState.QUEUED.value,
            totalItems = report.accepted.size,
            inputBytes = report.accepted.sumOf { it.inputBytes },
            createdAtMs = now,
            updatedAtMs = now,
        )
        val taskId = db.withTransaction {
            val id = dao.insertTask(task)
            dao.insertItems(
                report.accepted.map { item ->
                    ProcessItemEntity(
                        taskId = id,
                        assetId = item.assetId,
                        uri = item.uri,
                        displayName = item.displayName,
                        mediaType = item.mediaType,
                        mime = item.mimeType,
                        inputBytes = item.inputBytes,
                        durationMs = item.durationMs,
                        width = item.width,
                        height = item.height,
                        state = ProcessItemState.QUEUED.value,
                    )
                },
            )
            id
        }
        startWorker()
        return taskId
    }

    // ---------------------------------------------------------------- controls

    fun pause(taskId: Long) {
        scope.launch {
            if (activeTaskId == taskId) {
                pauseActive(PauseReason.USER)
            } else {
                val now = System.currentTimeMillis()
                dao.pauseQueuedTask(taskId, now)
                val task = dao.getTask(taskId) ?: return@launch
                if (task.state == ProcessState.RUNNING.value) {
                    dao.setTaskState(
                        taskId = taskId,
                        state = ProcessState.PAUSED.value,
                        reason = PauseReason.USER.value,
                        message = null,
                        finishedAt = null,
                        now = now,
                    )
                }
            }
        }
    }

    fun resume(taskId: Long) {
        scope.launch {
            val task = dao.getTask(taskId) ?: return@launch
            if (task.state != ProcessState.PAUSED.value) return@launch
            val now = System.currentTimeMillis()
            dao.updateTask(
                task.copy(
                    state = ProcessState.QUEUED.value,
                    pauseReason = PauseReason.NONE.value,
                    lastError = null,
                    finishedAtMs = null,
                    updatedAtMs = now,
                ),
            )
            startWorker()
        }
    }

    fun cancel(taskId: Long) {
        scope.launch {
            if (activeTaskId == taskId && workJob?.isActive == true) {
                cancelTaskId = taskId
                workJob?.cancel()
            } else {
                val now = System.currentTimeMillis()
                db.withTransaction {
                    dao.cancelPendingItems(taskId, now)
                    dao.setTaskState(
                        taskId = taskId,
                        state = ProcessState.CANCELED.value,
                        reason = PauseReason.NONE.value,
                        message = null,
                        finishedAt = now,
                        now = now,
                    )
                }
            }
        }
    }

    fun retryFailed(taskId: Long) {
        scope.launch {
            val task = dao.getTask(taskId) ?: return@launch
            if (task.state != ProcessState.FAILED.value) return@launch
            val now = System.currentTimeMillis()
            db.withTransaction {
                dao.resetFailedItems(taskId)
                dao.updateTask(
                    task.copy(
                        state = ProcessState.QUEUED.value,
                        pauseReason = PauseReason.NONE.value,
                        failedItems = 0,
                        lastError = null,
                        finishedAtMs = null,
                        updatedAtMs = now,
                    ),
                )
            }
            startWorker()
        }
    }

    fun remove(taskId: Long) {
        if (activeTaskId == taskId) return
        scope.launch { dao.deleteTask(taskId) }
    }

    // ---------------------------------------------------------------- worker

    @Synchronized
    private fun startWorker() {
        if (thermalSevere()) return
        if (workJob?.isActive == true) return
        val job = scope.launch {
            try {
                while (currentCoroutineContext().isActive) {
                    val task = dao.nextQueuedTask() ?: break
                    processTask(task)
                }
            } finally {
                // A pause/resume cycle can replace workJob while this coroutine is still
                // unwinding. Only clear the slot if it is still ours; otherwise this
                // finally would drop the freshly started worker and let a second one run.
                val self = currentCoroutineContext()[Job]
                val mine = synchronized(this@ProcessingManager) {
                    if (workJob === self) {
                        workJob = null
                        true
                    } else {
                        false
                    }
                }
                if (mine && !thermalSevere()) {
                    val pending = runCatching { dao.nextQueuedTask() }.getOrNull()
                    if (pending != null) startWorker()
                }
            }
        }
        workJob = job
    }

    private suspend fun processTask(task: ProcessTaskEntity) {
        activeTaskId = task.id
        val now = System.currentTimeMillis()
        dao.updateTask(
            task.copy(
                state = ProcessState.RUNNING.value,
                pauseReason = PauseReason.NONE.value,
                lastError = null,
                finishedAtMs = null,
                updatedAtMs = now,
            ),
        )
        _activity.update {
            it.copy(taskId = task.id, isWorking = true, itemProgress = 0f, currentName = null)
        }
        var current: ProcessItemEntity? = null
        try {
            while (currentCoroutineContext().isActive) {
                val item = dao.nextQueuedItem(task.id) ?: break
                current = item
                processOne(task, item)
                current = null
            }
            finishTask(task.id)
        } catch (e: CancellationException) {
            val reason = pauseReason.getAndSet(null)
            val canceled = cancelTaskId
            withContext(NonCancellable) {
                handleStop(task, current, canceled, reason)
            }
            throw e
        } finally {
            activeTaskId = null
            cancelTaskId = null
            _activity.update {
                it.copy(taskId = null, currentName = null, itemProgress = 0f, isWorking = false)
            }
        }
    }

    private suspend fun processOne(task: ProcessTaskEntity, item: ProcessItemEntity) {
        val now = System.currentTimeMillis()
        dao.markItemRunning(item.id, now)
        dao.setCurrentName(task.id, item.displayName, now)
        _activity.update {
            it.copy(taskId = task.id, currentName = item.displayName, itemProgress = 0f)
        }
        val temp = tempFile(task, item)
        val outcome = try {
            runItem(task, item, temp)
        } catch (e: CancellationException) {
            temp.delete()
            throw e
        } catch (e: ProcessException) {
            FailedOutcome(e.code, e.message)
        } catch (e: Exception) {
            Log.w(TAG, "process item failed: ${item.displayName}", e)
            FailedOutcome(
                ProcessError.EXPORT_FAILED,
                "处理失败：${e.message ?: e::class.simpleName}",
            )
        }
        val finishedAt = System.currentTimeMillis()
        when (outcome) {
            is ReadyOutcome -> {
                // A pause arrived after validation but before publication: drop this run
                // instead of publishing a product the task no longer owns.
                if (!currentCoroutineContext().isActive) outcome.file.delete()
                currentCoroutineContext().ensureActive()
                // Publish and record the result inside one NonCancellable step. Returning
                // from withContext discards its result once the caller is canceled, so the
                // bookkeeping must already be committed when that happens; otherwise the
                // item is requeued and resume publishes the same product a second time.
                withContext(NonCancellable) {
                    val published = runCatching {
                        if (outcome.isImage) {
                            publisher.publishImage(outcome.file, outcome.displayName, outcome.mimeType)
                        } else {
                            publisher.publishVideo(outcome.file, outcome.displayName, outcome.mimeType)
                        }
                    }
                    val uri = published.getOrNull()
                    if (uri == null) {
                        Log.w(TAG, "publish failed exists=${outcome.file.exists()} len=${outcome.file.length()}", published.exceptionOrNull())
                    }
                    val outputBytes = outcome.file.length()
                    when {
                        uri == null -> db.withTransaction {
                            val message = "无法写入相册，请检查存储空间与权限。"
                            dao.markItemFailed(
                                itemId = item.id,
                                code = ProcessError.OUTPUT_PUBLISH_FAILED,
                                message = message,
                                outputUri = null,
                                outputBytes = 0,
                                now = finishedAt,
                            )
                            dao.addTaskFailed(task.id, message, finishedAt)
                        }

                        outcome.failCode == null -> db.withTransaction {
                            dao.markItemDone(item.id, uri.toString(), outputBytes, finishedAt)
                            dao.addTaskDone(
                                taskId = task.id,
                                outputBytes = outputBytes,
                                savedBytes = (item.inputBytes - outputBytes).coerceAtLeast(0),
                                now = finishedAt,
                            )
                        }

                        else -> db.withTransaction {
                            val message = outcome.failMessage ?: "输出校验失败"
                            dao.markItemFailed(
                                itemId = item.id,
                                code = outcome.failCode,
                                message = message,
                                outputUri = uri.toString(),
                                outputBytes = outputBytes,
                                now = finishedAt,
                            )
                            dao.addTaskFailed(task.id, message, finishedAt)
                        }
                    }
                }
                outcome.file.delete()
            }

            is FailedOutcome -> {
                // No product to keep; only the failure needs recording.
                withContext(NonCancellable) {
                    db.withTransaction {
                        dao.markItemFailed(
                            itemId = item.id,
                            code = outcome.code,
                            message = outcome.message,
                            outputUri = outcome.outputUri,
                            outputBytes = outcome.outputBytes,
                            now = finishedAt,
                        )
                        dao.addTaskFailed(task.id, outcome.message, finishedAt)
                    }
                }
                temp.delete()
            }
        }
        _activity.update { it.copy(itemProgress = 1f) }
        // Honor a pause/cancel that arrived while the item was finishing.
        currentCoroutineContext().ensureActive()
    }

    private suspend fun runItem(
        task: ProcessTaskEntity,
        item: ProcessItemEntity,
        temp: File,
    ): ItemOutcome {
        val kind = ProcessKind.fromValue(task.kind)
        val preset = ProcessPreset.fromValue(task.preset)
        val prepared = PreparedItem(
            assetId = item.assetId,
            uri = item.uri,
            displayName = item.displayName,
            mediaType = item.mediaType,
            mimeType = item.mime,
            inputBytes = item.inputBytes,
            durationMs = item.durationMs,
            width = item.width,
            height = item.height,
        )
        val input = probe.probe(prepared)
        val route = ProcessRouting.decide(input, kind, preset)
        if (route is RouteDecision.Reject) {
            return FailedOutcome(route.code, route.reason)
        }
        val isImage = item.mediaType == MediaType.IMAGE.value
        var outputMime = "video/mp4"
        var extension = "mp4"
        val onProgress: (Float) -> Unit = { fraction ->
            _activity.update { state ->
                if (state.taskId == task.id) state.copy(itemProgress = fraction) else state
            }
        }
        when {
            kind == ProcessKind.REMUX -> {
                ffmpeg.remux(
                    input = Uri.parse(item.uri),
                    output = temp,
                    hasAudio = input.hasAudio,
                    durationMs = input.durationMs,
                    onProgress = onProgress,
                )
            }

            isImage -> {
                val result = imageEngine.compress(
                    input = Uri.parse(item.uri),
                    output = temp,
                    preset = preset,
                    inputMime = item.mime,
                    sourceWidth = input.width,
                    sourceHeight = input.height,
                )
                outputMime = result.mimeType
                extension = result.extension
            }

            else -> {
                val target = (route as RouteDecision.Compress).targetHeight
                media3.compress(
                    input = Uri.parse(item.uri),
                    output = temp,
                    targetHeight = target,
                    onProgress = onProgress,
                )
            }
        }

        val output = probe.probeFile(temp, isVideo = !isImage)
        val validation = if (isImage) {
            OutputValidator.validateImage(output)
        } else {
            OutputValidator.validateVideo(
                inputHasVideo = input.hasVideo,
                inputHasAudio = input.hasAudio,
                inputDurationMs = input.durationMs,
                output = output,
            )
        }
        if (!validation.ok && validation.deleteOutput) {
            temp.delete()
            return FailedOutcome(
                validation.code ?: ProcessError.OUTPUT_UNREADABLE,
                validation.message ?: "输出校验失败，已删除产物。",
            )
        }

        // A pause/cancel that arrived during decode or validation ends the run before
        // anything is published; the caller deletes the temp file and requeues the item.
        currentCoroutineContext().ensureActive()

        return ReadyOutcome(
            file = temp,
            displayName = outputName(item.displayName, kind, preset, extension),
            mimeType = outputMime,
            isImage = isImage,
            failCode = if (validation.ok) {
                null
            } else {
                validation.code ?: ProcessError.OUTPUT_UNREADABLE
            },
            failMessage = if (validation.ok) null else validation.message ?: "输出校验失败",
        )
    }

    private suspend fun finishTask(taskId: Long) {
        val task = dao.getTask(taskId) ?: return
        val items = dao.getItems(taskId)
        val done = items.count { it.state == ProcessItemState.DONE.value }
        val failed = items.count { it.state == ProcessItemState.FAILED.value }
        val outputBytes = items.filter { it.state == ProcessItemState.DONE.value }
            .sumOf { it.outputBytes }
        val savedBytes = items.filter { it.state == ProcessItemState.DONE.value }
            .sumOf { (it.inputBytes - it.outputBytes).coerceAtLeast(0) }
        val now = System.currentTimeMillis()
        val state = if (failed > 0) ProcessState.FAILED else ProcessState.COMPLETED
        dao.updateTask(
            task.copy(
                doneItems = done,
                failedItems = failed,
                outputBytes = outputBytes,
                savedBytes = savedBytes,
                updatedAtMs = now,
            ),
        )
        val lastError = items.firstOrNull { it.state == ProcessItemState.FAILED.value }
            ?.errorMessage
        dao.setTaskState(
            taskId = taskId,
            state = state.value,
            reason = PauseReason.NONE.value,
            message = lastError,
            finishedAt = now,
            now = now,
        )
        notifyFinished(dao.getTask(taskId) ?: task)
    }

    private suspend fun handleStop(
        task: ProcessTaskEntity,
        current: ProcessItemEntity?,
        canceledTaskId: Long?,
        reason: PauseReason?,
    ) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            if (canceledTaskId == task.id) {
                current?.let { dao.requeueItem(it.id) }
                dao.cancelPendingItems(task.id, now)
                dao.setTaskState(
                    taskId = task.id,
                    state = ProcessState.CANCELED.value,
                    reason = PauseReason.NONE.value,
                    message = null,
                    finishedAt = now,
                    now = now,
                )
            } else {
                current?.let { dao.requeueItem(it.id) }
                val pause = reason ?: PauseReason.USER
                dao.setTaskState(
                    taskId = task.id,
                    state = ProcessState.PAUSED.value,
                    reason = pause.value,
                    message = if (pause == PauseReason.THERMAL) "设备温度较高，已暂停" else null,
                    finishedAt = null,
                    now = now,
                )
            }
        }
    }

    private fun pauseActive(reason: PauseReason) {
        if (activeTaskId == null) return
        pauseReason.set(reason)
        workJob?.cancel()
    }

    // ---------------------------------------------------------------- thermal

    private fun thermalSevere(): Boolean = _activity.value.thermalLevel >= THERMAL_SEVERE

    private fun registerThermalListener() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val power = appContext.getSystemService(PowerManager::class.java) ?: return
        runCatching {
            power.addThermalStatusListener(appContext.mainExecutor) { status ->
                val wasSevere = _activity.value.thermalLevel >= THERMAL_SEVERE
                _activity.update { it.copy(thermalLevel = status) }
                val severe = status >= THERMAL_SEVERE
                when {
                    severe && !wasSevere -> {
                        _activity.update { it.copy(thermalPaused = true) }
                        pauseActive(PauseReason.THERMAL)
                    }

                    !severe && wasSevere -> {
                        _activity.update { it.copy(thermalPaused = false) }
                        scope.launch {
                            dao.resumeThermalTasks(System.currentTimeMillis())
                            startWorker()
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private suspend fun cleanupTemp() {
        withContext(Dispatchers.IO) {
            runCatching {
                File(appContext.cacheDir, TEMP_DIR).listFiles()?.forEach { it.deleteRecursively() }
            }
        }
    }

    private fun tempFile(task: ProcessTaskEntity, item: ProcessItemEntity): File {
        val directory = File(appContext.cacheDir, "$TEMP_DIR/${task.id}")
        directory.mkdirs()
        val extension = if (item.mediaType == MediaType.IMAGE.value &&
            item.mime.equals("image/png", ignoreCase = true)
        ) {
            "png"
        } else if (item.mediaType == MediaType.IMAGE.value) {
            "jpg"
        } else {
            "mp4"
        }
        return File(directory, "item-${item.id}.$extension")
    }

    private fun outputName(
        original: String,
        kind: ProcessKind,
        preset: ProcessPreset,
        extension: String,
    ): String {
        val base = original.substringBeforeLast('.', original)
            .replace('/', '_')
            .replace('\\', '_')
            .ifBlank { "media" }
        val suffix = if (kind == ProcessKind.REMUX) "-remux" else "-${preset.label}"
        return "$base$suffix.$extension"
    }

    private fun freeSpace(): Long {
        val cache = runCatching { appContext.cacheDir.usableSpace }.getOrDefault(0L)
        val external = runCatching {
            appContext.getExternalFilesDir(null)?.usableSpace ?: 0L
        }.getOrDefault(0L)
        val values = listOf(cache, external).filter { it > 0 }
        return values.minOrNull() ?: cache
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
            description = "批量压缩与转封装的完成通知"
        }
        manager.createNotificationChannel(channel)
    }

    private fun notifyFinished(task: ProcessTaskEntity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val title = if (task.kind == ProcessKind.COMPRESS.value) "批量压缩" else "批量转封装"
        val text = if (task.state == ProcessState.COMPLETED.value) {
            "完成 ${task.doneItems} 项，节省 ${formatBytes(task.savedBytes)}"
        } else {
            "完成 ${task.doneItems} 项，失败 ${task.failedItems} 项"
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
            .setContentTitle("${title}结束")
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

    private companion object {
        const val TAG = "ProcessingManager"
        const val TEMP_DIR = "process"
        const val CHANNEL_ID = "batch_processing"
        const val NOTIFICATION_ID = 4102
        const val THERMAL_SEVERE = PowerManager.THERMAL_STATUS_SEVERE
    }
}

private sealed interface ItemOutcome

/** A validated temp product that still has to be published and recorded. */
private data class ReadyOutcome(
    val file: File,
    val displayName: String,
    val mimeType: String,
    val isImage: Boolean,
    val failCode: String? = null,
    val failMessage: String? = null,
) : ItemOutcome

private data class FailedOutcome(
    val code: String,
    val message: String,
    val outputUri: String? = null,
    val outputBytes: Long = 0,
) : ItemOutcome

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return if (index == 0) {
        "${value.toLong()} ${units[index]}"
    } else {
        String.format(Locale.US, "%.1f %s", value, units[index])
    }
}
