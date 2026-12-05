package com.yvgui.mediafilter.ui.tasks

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.data.cloud.CloudBatchActivity
import com.yvgui.mediafilter.data.cloud.CloudBatchEntity
import com.yvgui.mediafilter.data.cloud.CloudConfirmResult
import com.yvgui.mediafilter.data.cloud.CloudQueueState
import com.yvgui.mediafilter.data.cloud.CloudUploadManager
import com.yvgui.mediafilter.data.db.MediaAssetEntity
import com.yvgui.mediafilter.data.ocr.OcrKeyword
import com.yvgui.mediafilter.data.ocr.OcrManager
import com.yvgui.mediafilter.data.ocr.OcrState
import com.yvgui.mediafilter.data.ocr.OcrTagChoice
import com.yvgui.mediafilter.data.process.ProcessingManager
import com.yvgui.mediafilter.data.process.ProcessItemEntity
import com.yvgui.mediafilter.data.process.ProcessTaskEntity
import com.yvgui.mediafilter.data.tag.TaggingManager
import com.yvgui.mediafilter.domain.cloud.CloudBatchStatus
import com.yvgui.mediafilter.domain.cloud.CloudEndpoint
import com.yvgui.mediafilter.domain.cloud.CloudMode
import com.yvgui.mediafilter.domain.cloud.CloudPricing
import com.yvgui.mediafilter.domain.cloud.CloudUsage
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.process.PauseReason
import com.yvgui.mediafilter.domain.process.ProcessActivity
import com.yvgui.mediafilter.domain.process.ProcessItemState
import com.yvgui.mediafilter.domain.process.ProcessKind
import com.yvgui.mediafilter.domain.process.ProcessPreset
import com.yvgui.mediafilter.domain.process.ProcessState
import com.yvgui.mediafilter.ui.components.FloatingBarContentPadding
import com.yvgui.mediafilter.ui.components.QueueAllDialog
import com.yvgui.mediafilter.ui.components.safeNavigationBarBottom
import com.yvgui.mediafilter.ui.settings.UploadConfirmSheet
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private enum class TaskFilter(val label: String) {
    ALL("全部"),
    ACTIVE("进行中"),
    DONE("已结束"),
}

/** Kept in sync with TaggingManager's retry limit. */
private const val MAX_TAGGING_ATTEMPTS = 3

private sealed interface RecentEntry {
    val id: Long
    val finishedAt: Long?

    data class Processing(val task: ProcessTaskEntity) : RecentEntry {
        override val id get() = task.id
        override val finishedAt get() = task.finishedAtMs
    }

    data class Cloud(val batch: CloudBatchEntity) : RecentEntry {
        override val id get() = batch.id
        override val finishedAt get() = batch.finishedAtMs
    }
}

/**
 * Real task center: the recognition card is TaggingManager, the processing cards are
 * the persisted ProcessingManager queue, and the recent section reads finished tasks
 * from Room. Stage E's cloud confirmation card remains a demo entry until that stage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskCenterRoute(
    onOpenSettings: () -> Unit,
    onGoGallery: () -> Unit,
    onDeleteAssets: (List<MediaAsset>) -> Unit,
    onShowLocalFailures: () -> Unit,
    onShowCloudFailures: (Long) -> Unit,
    onShowOcrFailures: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MediaFilterApplication
    val manager = app.processingManager
    val tagging = app.taggingManager
    val ocr = app.ocrManager
    val cloud = app.cloudUploadManager
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val tasks by manager.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val activity by manager.activity.collectAsStateWithLifecycle()
    val taggingState by tagging.state.collectAsStateWithLifecycle()
    val ocrState by ocr.state.collectAsStateWithLifecycle()
    val ocrKeywords by ocr.keywords.collectAsStateWithLifecycle(initialValue = emptyList())
    val ocrTags by ocr.availableTags.collectAsStateWithLifecycle(initialValue = emptyList())
    val cloudConfig by cloud.config.collectAsStateWithLifecycle()
    val cloudPending by cloud.pendingCount.collectAsStateWithLifecycle()
    val cloudBatches by cloud.batches.collectAsStateWithLifecycle(initialValue = emptyList())
    val cloudActivity by cloud.activity.collectAsStateWithLifecycle()
    val cloudQueue by cloud.queue.collectAsStateWithLifecycle()

    var filter by remember { mutableStateOf(TaskFilter.ALL) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var showQueueAllDialog by remember { mutableStateOf(false) }
    var showOcrKeywords by remember { mutableStateOf(false) }
    var previewAssets by remember { mutableStateOf<List<MediaAssetEntity>>(emptyList()) }
    var loadingCandidates by remember { mutableStateOf(false) }
    var candidateRequest by remember { mutableStateOf(0) }
    var resultTaskId by remember { mutableStateOf<Long?>(null) }

    val activeTasks = tasks.filter { ProcessState.fromValue(it.state).isActive }
    val finishedTasks = tasks.filter { ProcessState.fromValue(it.state).isFinished }
    val cloudActive = cloudBatches.firstOrNull { it.status in CloudBatchStatus.ACTIVE }
    val cloudFinished = cloudBatches.filter { it.status in CloudBatchStatus.FINISHED }
    val failedCount = tasks.count { it.state == ProcessState.FAILED.value } +
        cloudFinished.count { it.status == CloudBatchStatus.FAILED }
    val todayDone = tasks.count {
        it.state == ProcessState.COMPLETED.value && isToday(it.finishedAtMs)
    } + cloudFinished.count {
        it.status == CloudBatchStatus.DONE && isToday(it.finishedAtMs)
    }
    val recentEntries = (
        finishedTasks.map { RecentEntry.Processing(it) } +
            cloudFinished.map { RecentEntry.Cloud(it) }
        ).sortedByDescending { it.finishedAt ?: 0L }
    val taggingVisible = taggingState.total > 0 &&
        (taggingState.pending > 0 || taggingState.active > 0 || taggingState.failed > 0 ||
            taggingState.running)
    val activeCount = activeTasks.size +
        (if (taggingVisible && taggingState.running) 1 else 0) +
        (if (ocrState.running) 1 else 0) +
        (if (cloudActive != null) 1 else 0)

    fun note(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun openCloudUpload() {
        if (cloudPending <= 0) {
            note("暂无可上传项")
            return
        }
        if (loadingCandidates || showUploadSheet) return
        // Open the sheet right away; the candidate query can take a moment on large albums.
        candidateRequest += 1
        val request = candidateRequest
        previewAssets = emptyList()
        loadingCandidates = true
        showUploadSheet = true
        scope.launch {
            val items = runCatching { cloud.previewCandidates(20) }.getOrDefault(emptyList())
            if (request != candidateRequest || !showUploadSheet) return@launch
            previewAssets = items
            loadingCandidates = false
            if (items.isEmpty()) {
                showUploadSheet = false
                note("暂无可上传项")
            }
        }
    }

    fun dismissUploadSheet() {
        candidateRequest += 1
        loadingCandidates = false
        showUploadSheet = false
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "任务",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "设置")
                    }
                },
            )
        },
    ) { padding ->
        val bottomInset = safeNavigationBarBottom()
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 2.dp,
                bottom = FloatingBarContentPadding + 20.dp + bottomInset,
            ),
        ) {
            item {
                Text(
                    text = "处理在本机 · 云端只发缩略帧",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Spacer(Modifier.height(12.dp))
                SummaryRow(
                    active = activeCount,
                    todayDone = todayDone,
                    failed = failedCount + taggingState.failed + ocrState.failed,
                )
            }
            item {
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TaskFilter.entries.forEach { entry ->
                        FilterChip(
                            selected = filter == entry,
                            onClick = { filter = entry },
                            label = { Text(entry.label) },
                        )
                    }
                }
            }

            if (filter != TaskFilter.DONE) {
                if (taggingVisible) {
                    item { SectionHeader("索引与识别") }
                    item {
                        RecognitionCard(
                            state = taggingState,
                            activity = activity,
                            onPause = {
                                tagging.pause()
                                note("已暂停识别，已有标签保留")
                            },
                            onResume = { tagging.start(force = true) },
                            onShowFailures = onShowLocalFailures,
                        )
                    }
                }
                if (ocrState.total > 0) {
                    item {
                        OcrCard(
                            state = ocrState,
                            keywordCount = ocrKeywords.size,
                            onPause = {
                                ocr.pause()
                                note("已暂停文字识别，已识别结果保留")
                            },
                            onResume = { ocr.start(force = true) },
                            onShowFailures = onShowOcrFailures,
                            onOpenKeywords = { showOcrKeywords = true },
                        )
                    }
                }

                item { SectionHeader("处理", action = "新建", onAction = onGoGallery) }
                if (activeTasks.isEmpty()) {
                    item {
                        EmptySection(
                            text = "没有进行中的处理任务。在图库长按选择素材后点「批量处理」。",
                            action = "去图库选择",
                            onAction = onGoGallery,
                        )
                    }
                } else {
                    items(activeTasks, key = { it.id }) { task ->
                        ProcessingCard(
                            task = task,
                            activity = activity,
                            onPause = { manager.pause(task.id) },
                            onResume = { manager.resume(task.id) },
                            onCancel = {
                                manager.cancel(task.id)
                                note("已取消，半成品已清理")
                            },
                            onOpen = { resultTaskId = task.id },
                        )
                    }
                }
            }

            if (filter != TaskFilter.DONE && cloudConfig.mode != CloudMode.LOCAL) {
                item { SectionHeader("云端") }
                item {
                    CloudSectionCard(
                        configured = cloudConfig.configured &&
                            CloudEndpoint.validate(cloudConfig.endpoint) == null,
                        pending = cloudPending,
                        active = cloudActive,
                        activity = cloudActivity,
                        queue = cloudQueue,
                        onOpenSettings = onOpenSettings,
                        onConfirm = { openCloudUpload() },
                        onQueueAll = { showQueueAllDialog = true },
                        onStopQueue = {
                            cloud.stopQueue()
                            note("当前批次完成后停止排队")
                        },
                        onPause = { cloudActive?.let { cloud.pause(it.id) } },
                        onResume = { cloudActive?.let { cloud.resume(it.id) } },
                        onCancel = {
                            cloudActive?.let { batch ->
                                cloud.cancel(batch.id)
                                note("已取消，未发送的缩略帧已丢弃")
                            }
                        },
                    )
                }
            }

            if (filter != TaskFilter.ACTIVE) {
                item { SectionHeader("最近任务") }
                if (recentEntries.isEmpty()) {
                    item {
                        EmptySection(
                            text = "完成和失败的任务会留在这里。",
                            action = if (tasks.isEmpty()) "去图库选择" else null,
                            onAction = onGoGallery,
                        )
                    }
                } else {
                    items(
                        recentEntries,
                        key = { entry ->
                            when (entry) {
                                is RecentEntry.Processing -> "p-${entry.id}"
                                is RecentEntry.Cloud -> "c-${entry.id}"
                            }
                        },
                    ) { entry ->
                        when (entry) {
                            is RecentEntry.Processing -> FinishedCard(
                                task = entry.task,
                                onOpen = { resultTaskId = entry.task.id },
                                onRetry = {
                                    manager.retryFailed(entry.task.id)
                                    note("只重试失败的 ${entry.task.failedItems} 项")
                                },
                                onRemove = {
                                    manager.remove(entry.task.id)
                                    note("已从列表移除")
                                },
                            )

                            is RecentEntry.Cloud -> CloudFinishedCard(
                                batch = entry.batch,
                                onShowFailures = { onShowCloudFailures(entry.batch.id) },
                                onRemove = {
                                    scope.launch {
                                        cloud.remove(entry.batch.id)
                                        note("已从列表移除")
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if (tasks.isEmpty() && !taggingVisible && cloudFinished.isEmpty()) {
                item {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "任务会出现在这里 · 去图库选择素材",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showUploadSheet) {
        UploadConfirmSheet(
            assets = previewAssets,
            loading = loadingCandidates,
            onDismiss = { dismissUploadSheet() },
            onLocalOnly = {
                dismissUploadSheet()
                note("本批保持仅本地，不会上传")
            },
            onConfirm = { ids ->
                scope.launch {
                    when (val result = cloud.confirmUpload(ids)) {
                        is CloudConfirmResult.Started -> {
                            dismissUploadSheet()
                            note("已开始上传 ${ids.size} 项缩略帧")
                        }
                        CloudConfirmResult.NotConfigured -> {
                            dismissUploadSheet()
                            note("请先完成云端配置")
                        }
                        CloudConfirmResult.AlreadyActive ->
                            note("已有上传任务在进行")
                        CloudConfirmResult.Empty -> {
                            dismissUploadSheet()
                            note("候选已变化，请重新打开确认")
                        }
                    }
                }
            },
        )
    }
    if (showQueueAllDialog) {
        QueueAllDialog(
            pending = cloudPending,
            onDismiss = { showQueueAllDialog = false },
            onConfirm = {
                showQueueAllDialog = false
                scope.launch {
                    when (cloud.startQueueAll()) {
                        is CloudConfirmResult.Started -> note("已开始全部排队")
                        CloudConfirmResult.NotConfigured -> note("请先完成云端配置")
                        CloudConfirmResult.AlreadyActive -> note("已有上传任务在进行")
                        CloudConfirmResult.Empty -> note("暂无可上传项")
                    }
                }
            },
        )
    }
    if (showOcrKeywords) {
        OcrKeywordsDialog(
            manager = ocr,
            keywords = ocrKeywords,
            tags = ocrTags,
            onDismiss = { showOcrKeywords = false },
        )
    }
    resultTaskId?.let { taskId ->
        TaskResultSheet(
            taskId = taskId,
            manager = manager,
            onDismiss = { resultTaskId = null },
        )
    }
}

@Composable
private fun SummaryRow(active: Int, todayDone: Int, failed: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SummaryTile(
            value = active.toString(),
            label = "进行中",
            container = MaterialTheme.colorScheme.primaryContainer,
            content = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
        )
        SummaryTile(
            value = todayDone.toString(),
            label = "今日完成",
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
        )
        SummaryTile(
            value = failed.toString(),
            label = "需重试",
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            content = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SummaryTile(
    value: String,
    label: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = container,
        contentColor = content,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = content.copy(alpha = 0.75f),
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (action != null && onAction != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(action, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun EmptySection(text: String, action: String?, onAction: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (action != null) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                ) {
                    Text(action, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun TaskCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun TaskHeader(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    title: String,
    subtitle: String,
    pill: String,
    pillColor: Color = MaterialTheme.colorScheme.primary,
    pillContainer: Color = MaterialTheme.colorScheme.primaryContainer,
) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(10.dp))
        StatusPill(text = pill, color = pillColor, container = pillContainer)
    }
}

@Composable
private fun StatusPill(text: String, color: Color, container: Color) {
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = color) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Text(text, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun TaskProgress(progress: Float, percent: String, eta: String) {
    Spacer(Modifier.height(13.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = percent,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = eta,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(6.dp))
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
}

@Composable
private fun TaskFootNote(text: String, icon: ImageVector? = null) {
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.size(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RecognitionCard(
    state: com.yvgui.mediafilter.domain.tag.TaggingState,
    activity: ProcessActivity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onShowFailures: () -> Unit,
) {
    val running = state.running
    val fraction = if (state.total > 0) state.done.toFloat() / state.total else 0f
    val pill = when {
        running -> "进行中"
        state.pending > 0 -> "已暂停"
        else -> "已完成"
    }
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.AutoAwesome,
            title = "本机识别",
            subtitle = "${state.done} / ${state.total} 项 · 640 px 解码 · 2 路并行",
            pill = pill,
            pillColor = if (running) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.secondary
            },
            pillContainer = if (running) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        )
        TaskProgress(
            progress = fraction,
            percent = "${(fraction * 100).toInt()}%",
            eta = if (state.pending > 0) "剩余 ${state.pending} 项" else "已完成",
        )
        TaskFootNote(
            text = thermalLabel(activity.thermalLevel) +
                if (state.failed > 0) " · ${state.failed} 项失败" else "",
            icon = Icons.Outlined.Thermostat,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (state.failed > 0) {
                TextButton(onClick = onShowFailures) {
                    Text("查看失败 ${state.failed}")
                }
            }
            if (running) {
                TextButton(onClick = onPause) {
                    Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("暂停")
                }
            } else if (state.pending > 0 || state.failed > 0) {
                TextButton(onClick = onResume) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("继续")
                }
            }
        }
    }
}

@Composable
private fun OcrCard(
    state: OcrState,
    keywordCount: Int,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onShowFailures: () -> Unit,
    onOpenKeywords: () -> Unit,
) {
    val running = state.running
    val fraction = state.progress
    val pill = when {
        running -> "识别中"
        state.pending > 0 -> "已暂停"
        else -> "已完成"
    }
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.TextFields,
            title = "文字识别",
            subtitle = "${state.done} / ${state.total} 项 · 离线中文 OCR · 2 路并行",
            pill = pill,
            pillColor = if (running) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.secondary
            },
            pillContainer = if (running) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        )
        TaskProgress(
            progress = fraction,
            percent = "${(fraction * 100).toInt()}%",
            eta = if (state.pending > 0) "剩余 ${state.pending} 项" else "已完成",
        )
        TaskFootNote(
            text = buildString {
                append("图内文字可搜索")
                if (keywordCount > 0) append(" · ${keywordCount} 条关键词规则")
                if (state.failed > 0) append(" · ${state.failed} 项失败")
                state.lastError?.let { append(" · ").append(it) }
            },
            icon = Icons.Outlined.TextFields,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onOpenKeywords) {
                Text(if (keywordCount > 0) "文字标签 $keywordCount" else "文字标签")
            }
            if (state.failed > 0) {
                TextButton(onClick = onShowFailures) {
                    Text("查看失败 ${state.failed}")
                }
            }
            if (running) {
                TextButton(onClick = onPause) {
                    Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("暂停")
                }
            } else if (state.pending > 0) {
                TextButton(onClick = onResume) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("继续")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OcrKeywordsDialog(
    manager: OcrManager,
    keywords: List<OcrKeyword>,
    tags: List<OcrTagChoice>,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var keyword by remember { mutableStateOf("") }
    var tagId by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("文字标签") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "图片里的文字命中关键词时，自动添加对应标签。删除规则只影响后续识别。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (keywords.isEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "还没有规则",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                keywords.forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.keyword, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "→ ${rule.tagLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { manager.deleteKeyword(rule.id) },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "删除规则",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = keyword,
                    onValueChange = {
                        keyword = it
                        error = null
                    },
                    label = { Text("关键词") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "命中后添加的标签",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tags.forEach { tag ->
                        FilterChip(
                            selected = tagId == tag.id,
                            onClick = { tagId = tag.id },
                            label = { Text(tag.label) },
                        )
                    }
                }
                error?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val selected = tagId
                    if (selected == null) {
                        error = "请选择标签"
                        return@TextButton
                    }
                    scope.launch {
                        val message = manager.addKeyword(keyword, selected)
                        if (message == null) {
                            keyword = ""
                            error = null
                        } else {
                            error = message
                        }
                    }
                },
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )
}

@Composable
private fun ProcessingCard(
    task: ProcessTaskEntity,
    activity: ProcessActivity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
) {
    val state = ProcessState.fromValue(task.state)
    val kind = ProcessKind.fromValue(task.kind)
    val preset = ProcessPreset.fromValue(task.preset)
    val progress = taskProgress(task, activity)
    val running = state == ProcessState.RUNNING
    val paused = state == ProcessState.PAUSED
    val thermal = paused && task.pauseReason == PauseReason.THERMAL.value
    TaskCard {
        TaskHeader(
            icon = if (kind == ProcessKind.REMUX) Icons.Outlined.Movie else Icons.Outlined.Compress,
            title = if (kind == ProcessKind.REMUX) "转封装" else "压缩",
            subtitle = buildString {
                append("${task.doneItems + task.failedItems} / ${task.totalItems} 项 · ")
                if (kind == ProcessKind.REMUX) {
                    append("仅转封装，不重编码")
                } else {
                    append("${preset.label} · 已省 ${formatSize(task.savedBytes)}")
                }
            },
            pill = when {
                thermal -> "温度暂停"
                running -> "进行中"
                paused -> "已暂停"
                else -> "排队中"
            },
            pillColor = if (running) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.secondary
            },
            pillContainer = if (running) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        )
        TaskProgress(
            progress = progress,
            percent = "${(progress * 100).toInt()}%",
            eta = when {
                running -> "处理中"
                paused -> "已暂停，已完成 ${task.doneItems} 项"
                else -> "等待前面的任务"
            },
        )
        TaskFootNote(
            text = when {
                thermal -> "设备温度较高，已暂停"
                running -> "正在处理 ${activity.currentName ?: task.currentName ?: "…"}"
                task.lastError != null -> task.lastError
                else -> "已完成的 ${task.doneItems} 项保留"
            },
            icon = if (thermal) Icons.Outlined.Thermostat else null,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (running) {
                TextButton(onClick = onPause) {
                    Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("暂停")
                }
            }
            if (paused) {
                TextButton(onClick = onResume) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("继续")
                }
            }
            if (state == ProcessState.QUEUED || paused || running) {
                TextButton(onClick = onCancel) { Text("取消") }
            }
            if (state == ProcessState.COMPLETED) {
                TextButton(onClick = onOpen) { Text("查看结果") }
            }
        }
    }
}

@Composable
private fun FinishedCard(
    task: ProcessTaskEntity,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    val state = ProcessState.fromValue(task.state)
    val kind = ProcessKind.fromValue(task.kind)
    val preset = ProcessPreset.fromValue(task.preset)
    val title = if (kind == ProcessKind.REMUX) "转封装" else "压缩"
    val summary = when (state) {
        ProcessState.COMPLETED -> {
            val saved = if (kind == ProcessKind.COMPRESS) {
                if (task.savedBytes > 0) "省 ${formatSize(task.savedBytes)}" else "体积未减少"
            } else {
                "体积不变"
            }
            "${task.doneItems} 项 · $saved · ${formatTaskTime(task.finishedAtMs)}"
        }
        ProcessState.FAILED -> "${task.doneItems} 项成功 · ${task.failedItems} 项失败"
        else -> "已取消，半成品已清理 · 完成 ${task.doneItems} 项"
    }
    val pill = when (state) {
        ProcessState.COMPLETED -> "已完成"
        ProcessState.FAILED -> "${task.failedItems} 项失败"
        else -> "已取消"
    }
    val pillColor = when (state) {
        ProcessState.COMPLETED -> MaterialTheme.colorScheme.primary
        ProcessState.FAILED -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val pillContainer = when (state) {
        ProcessState.COMPLETED -> MaterialTheme.colorScheme.primaryContainer
        ProcessState.FAILED -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    TaskCard {
        TaskHeader(
            icon = when (state) {
                ProcessState.COMPLETED -> Icons.Outlined.CheckCircle
                ProcessState.FAILED -> Icons.Outlined.ErrorOutline
                else -> Icons.Outlined.Movie
            },
            tint = pillColor,
            container = pillContainer,
            title = title,
            subtitle = if (kind == ProcessKind.COMPRESS) "$summary · ${preset.label}" else summary,
            pill = pill,
            pillColor = pillColor,
            pillContainer = pillContainer,
        )
        if (task.lastError != null && state == ProcessState.FAILED) {
            TaskFootNote("${task.failedItems} 项失败 · ${task.lastError}")
        } else if (state == ProcessState.COMPLETED) {
            TaskFootNote(
                if (kind == ProcessKind.COMPRESS) "输出校验通过 · 原文件未修改"
                else "输出校验通过 · 原编码复制",
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (state == ProcessState.COMPLETED || state == ProcessState.FAILED) {
                TextButton(onClick = onOpen) { Text("查看结果") }
            }
            TextButton(onClick = onRemove) { Text("移除") }
            if (state == ProcessState.FAILED) {
                TextButton(onClick = onRetry) { Text("重试") }
            }
        }
    }
}

@Composable
private fun CloudSectionCard(
    configured: Boolean,
    pending: Int,
    active: CloudBatchEntity?,
    activity: CloudBatchActivity?,
    queue: CloudQueueState?,
    onOpenSettings: () -> Unit,
    onConfirm: () -> Unit,
    onQueueAll: () -> Unit,
    onStopQueue: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
) {
    val queueing = queue?.active == true
    if (active != null) {
        val running = active.status == CloudBatchStatus.RUNNING
        val paused = active.status == CloudBatchStatus.PAUSED
        val processed = active.uploadedItems + active.failedItems
        val fraction = if (active.itemCount > 0) {
            processed / active.itemCount.toFloat()
        } else {
            0f
        }
        TaskCard {
            TaskHeader(
                icon = Icons.Outlined.CloudQueue,
                title = "云端识别",
                subtitle = when {
                    running ->
                        (if (queueing) "全部排队 · " else "") +
                            "$processed / ${active.itemCount} 项 · 发送 ${formatSize(active.bytesSent)}"
                    paused ->
                        (if (queueing) "排队已暂停 · " else "") +
                            "成功 ${active.uploadedItems} 项 · ${active.lastError ?: "已暂停"}"
                    else -> "${active.itemCount} 项等待开始"
                },
                pill = when {
                    running -> "上传中"
                    paused -> "已暂停"
                    else -> "排队中"
                },
                pillColor = if (running) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                pillContainer = if (running) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
            )
            if (running || paused) {
                TaskProgress(
                    progress = fraction,
                    percent = "${(fraction * 100).toInt()}%",
                    eta = when {
                        running -> activity?.currentName?.let { "正在发送 $it" } ?: "正在生成缩略帧"
                        else -> "已完成 ${active.uploadedItems} 项"
                    },
                )
            }
            TaskFootNote(
                text = when {
                    queueing && running -> "全部排队中 · 本批完成后自动开始下一批"
                    paused && active.lastError != null -> active.lastError
                    running -> "只上传缩略帧；原图、位置与文件名留在本机"
                    else -> "确认后才会开始上传"
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (queueing) {
                    TextButton(onClick = onStopQueue) { Text("停止排队") }
                }
                if (running) {
                    TextButton(onClick = onPause) {
                        Icon(
                            Icons.Outlined.Pause,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("暂停")
                    }
                }
                if (paused) {
                    TextButton(onClick = onResume) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("继续")
                    }
                }
                if (running || paused || active.status == CloudBatchStatus.CONFIRMED) {
                    TextButton(onClick = onCancel) { Text("取消") }
                }
            }
        }
        return
    }

    if (!configured) {
        TaskCard {
            TaskHeader(
                icon = Icons.Outlined.CloudQueue,
                title = "云端识别",
                subtitle = "填写端点、模型与 API Key 后即可使用",
                pill = "未配置",
                pillColor = MaterialTheme.colorScheme.onSurfaceVariant,
                pillContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            TaskFootNote("每批缩略帧都需要你确认，未确认不会发出请求")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                FilledTonalButton(onClick = onOpenSettings) {
                    Text("去设置")
                    Spacer(Modifier.size(4.dp))
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        return
    }

    if (pending > 0) {
        TaskCard {
            TaskHeader(
                icon = Icons.Outlined.CloudQueue,
                title = "云端识别",
                subtitle = if (queueing) {
                    "全部排队中 · 剩余 $pending 项"
                } else {
                    "$pending 项待确认 · 每批 20 项"
                },
                pill = if (queueing) "排队中" else "待确认",
                pillColor = MaterialTheme.colorScheme.secondary,
                pillContainer = MaterialTheme.colorScheme.secondaryContainer,
            )
            TaskFootNote("只上传缩略帧；原图、位置与文件名留在本机")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenSettings) { Text("云端设置") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (queueing) {
                        TextButton(onClick = onStopQueue) { Text("停止排队") }
                    } else {
                        TextButton(onClick = onQueueAll) { Text("全部排队") }
                        FilledTonalButton(onClick = onConfirm) {
                            Text("查看并确认")
                            Spacer(Modifier.size(4.dp))
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.CloudQueue,
            title = "云端识别",
            subtitle = "暂无可上传项",
            pill = "已就绪",
            pillColor = MaterialTheme.colorScheme.primary,
            pillContainer = MaterialTheme.colorScheme.primaryContainer,
        )
        TaskFootNote("本地结果较明确，或这些素材已经完成云端识别")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onOpenSettings) { Text("云端设置") }
        }
    }
}

@Composable
private fun CloudFinishedCard(
    batch: CloudBatchEntity,
    onShowFailures: () -> Unit,
    onRemove: () -> Unit,
) {
    val done = batch.status == CloudBatchStatus.DONE
    val failed = batch.status == CloudBatchStatus.FAILED
    val pillColor = when {
        done -> MaterialTheme.colorScheme.primary
        failed -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val pillContainer = when {
        done -> MaterialTheme.colorScheme.primaryContainer
        failed -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    TaskCard {
        TaskHeader(
            icon = when {
                done -> Icons.Outlined.CheckCircle
                failed -> Icons.Outlined.ErrorOutline
                else -> Icons.Outlined.CloudQueue
            },
            tint = pillColor,
            container = pillContainer,
            title = "云端识别",
            subtitle = when {
                done -> "成功 ${batch.uploadedItems} 项 · 发送 ${formatSize(batch.bytesSent)} · " +
                    formatTaskTime(batch.finishedAtMs)
                failed -> "成功 ${batch.uploadedItems} 项 · 失败 ${batch.failedItems} 项"
                else -> "已取消 · 成功 ${batch.uploadedItems} 项"
            },
            pill = when {
                done -> "已完成"
                failed -> "${batch.failedItems} 项失败"
                else -> "已取消"
            },
            pillColor = pillColor,
            pillContainer = pillContainer,
        )
        val usage = CloudUsage(batch.promptTokens, batch.completionTokens, batch.totalTokens)
        val usageLine = if (usage.totalTokens > 0) {
            buildString {
                append(formatTokens(usage.totalTokens)).append(" tokens")
                if (usage.promptTokens > 0 || usage.completionTokens > 0) {
                    append("（↑").append(formatTokens(usage.promptTokens))
                    append(" ↓").append(formatTokens(usage.completionTokens)).append("）")
                }
                CloudPricing(batch.inputPricePerM, batch.outputPricePerM)
                    .estimate(usage)
                    ?.let { append(" · 参考费用 ").append(formatCost(it)) }
                if (batch.uploadedItems + batch.failedItems > 0 && batch.durationMs > 0) {
                    append(" · 平均 ")
                        .append(
                            formatSeconds(
                                batch.durationMs / (batch.uploadedItems + batch.failedItems),
                            ),
                        )
                }
            }
        } else {
            null
        }
        if (failed) {
            TaskFootNote(batch.lastError ?: "云端请求失败")
        } else if (done && batch.failedItems > 0) {
            val base = "${batch.failedItems} 项失败 · ${batch.lastError ?: "可单独重试"}"
            TaskFootNote(if (usageLine != null) "$base\n$usageLine" else base)
        } else if (usageLine != null) {
            TaskFootNote(usageLine)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (failed || (done && batch.failedItems > 0)) {
                TextButton(onClick = onShowFailures) { Text("查看失败 ${batch.failedItems}") }
            }
            TextButton(onClick = onRemove) { Text("移除") }
        }
    }
}

private data class FailureItem(
    val asset: MediaAssetEntity,
    val attempts: Int,
    val error: String?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalFailureSheet(
    tagging: TaggingManager,
    onRetryAll: () -> Unit,
    onRetry: (Long) -> Unit,
    onDelete: (MediaAssetEntity) -> Unit,
    onOpen: (List<MediaAssetEntity>, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val rows by remember { tagging.failures }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    FailureSheet(
        title = "本机识别失败",
        subtitle = "失败项会自动退避重试，满 3 次后标记为「处理失败」并停止；点条目可查看原图，也可以立即重试或删除。",
        rows = rows.map { FailureItem(it.asset, it.attempts, it.lastError) },
        onRetryAll = onRetryAll,
        onRetry = onRetry,
        onDelete = onDelete,
        onOpen = onOpen,
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudFailureSheet(
    batchId: Long,
    cloud: CloudUploadManager,
    batchError: String?,
    onRetryAll: () -> Unit,
    onRetry: (Long) -> Unit,
    onDelete: (MediaAssetEntity) -> Unit,
    onOpen: (List<MediaAssetEntity>, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val rows by remember(batchId) { cloud.observeFailures(batchId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    FailureSheet(
        title = "云端识别失败",
        subtitle = if (rows.isEmpty() && batchError != null) {
            "批次错误：$batchError"
        } else {
            "点条目可查看原图；重试只会重新上传这些项的缩略帧。"
        },
        rows = rows.map { FailureItem(it.asset, it.attempts, it.lastError) },
        onRetryAll = onRetryAll,
        onRetry = onRetry,
        onDelete = onDelete,
        onOpen = onOpen,
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrFailureSheet(
    ocr: OcrManager,
    onRetryAll: () -> Unit,
    onRetry: (Long) -> Unit,
    onDelete: (MediaAssetEntity) -> Unit,
    onOpen: (List<MediaAssetEntity>, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val rows by remember { ocr.failures }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    FailureSheet(
        title = "文字识别失败",
        subtitle = "点条目可查看原图；重试会重新识别这些图片，连续失败 3 次后再次停止。",
        rows = rows.map { FailureItem(it.asset, it.attempts, it.lastError) },
        onRetryAll = onRetryAll,
        onRetry = onRetry,
        onDelete = onDelete,
        onOpen = onOpen,
        onDismiss = onDismiss,
    )
}

@Composable
private fun FailureSheet(
    title: String,
    subtitle: String,
    rows: List<FailureItem>,
    onRetryAll: () -> Unit,
    onRetry: (Long) -> Unit,
    onDelete: (MediaAssetEntity) -> Unit,
    onOpen: (List<MediaAssetEntity>, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    // Kept in the normal composition (not a modal dialog) so it stays exactly as-is
    // under the full-screen viewer and reappears unchanged when the viewer closes.
    // The dismiss area is a sibling above the panel rather than a layer behind it, so a
    // tap on the panel (even on a disabled control) can never fall through and close it.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f)),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onDismiss() })
                    },
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp, bottom = 14.dp)
                            .align(Alignment.CenterHorizontally)
                            .size(32.dp, 4.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            ),
                    )
                    Text(
                        text = if (rows.isEmpty()) title else "$title · ${rows.size} 项",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (rows.isEmpty()) {
                        Text(
                            text = "没有待处理的失败项。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 32.dp),
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.heightIn(max = 430.dp),
                        ) {
                            itemsIndexed(rows, key = { _, row -> row.asset.id }) { index, row ->
                                FailureRow(
                                    item = row,
                                    context = context,
                                    onOpen = { onOpen(rows.map { it.asset }, index) },
                                    onRetry = { onRetry(row.asset.id) },
                                    onDelete = { onDelete(row.asset) },
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) { Text("关闭") }
                        FilledTonalButton(onClick = onRetryAll, enabled = rows.isNotEmpty()) {
                            Text("重试失败项")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FailureRow(
    item: FailureItem,
    context: Context,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        var thumbFailed by remember(item.asset.id) { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (thumbFailed) {
                // These rows are exactly the media that failed to decode, so a missing
                // thumbnail is expected; show a type icon instead of an empty square.
                Icon(
                    imageVector = if (item.asset.mediaType == MediaType.VIDEO.value) {
                        Icons.Outlined.Movie
                    } else {
                        Icons.Outlined.BrokenImage
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.asset.uri)
                        .crossfade(120)
                        .memoryCacheKey("${item.asset.id}-${item.asset.dateModifiedMs}")
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { thumbFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = item.asset.displayName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.error?.ifBlank { null } ?: "未知原因",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val exhausted = item.attempts >= MAX_TAGGING_ATTEMPTS
                val chipColor = if (exhausted) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.secondary
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = chipColor.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = if (exhausted) "处理失败" else "等待重试",
                        style = MaterialTheme.typography.labelSmall,
                        color = chipColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = " · 已尝试 ${item.attempts.coerceAtLeast(1)} 次",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        TextButton(onClick = onRetry) { Text("重试") }
        TextButton(onClick = onDelete) {
            Text("删除", color = MaterialTheme.colorScheme.error)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskResultSheet(
    taskId: Long,
    manager: ProcessingManager,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val items by manager.observeItems(taskId).collectAsStateWithLifecycle(initialValue = emptyList())
    val done = items.count { it.state == ProcessItemState.DONE.value }
    val failed = items.count { it.state == ProcessItemState.FAILED.value }
    val saved = items.filter { it.state == ProcessItemState.DONE.value }
        .sumOf { (it.inputBytes - it.outputBytes).coerceAtLeast(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = "处理结果",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${items.size} 项 · 成功 $done · 失败 $failed · 节省 ${formatSize(saved)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (items.isEmpty()) {
                Text(
                    text = "还没有结果。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(items, key = { it.id }) { item ->
                        ResultRow(item = item, context = context)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text("完成")
            }
        }
    }
}

@Composable
private fun ResultRow(item: ProcessItemEntity, context: Context) {
    val state = ProcessItemState.fromValue(item.state)
    val done = state == ProcessItemState.DONE
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = done && item.outputUri != null) {
                openOutput(context, item)
            }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = when (state) {
                ProcessItemState.DONE -> Icons.Outlined.CheckCircle
                ProcessItemState.FAILED -> Icons.Outlined.ErrorOutline
                else -> Icons.Outlined.Movie
            },
            contentDescription = null,
            tint = when (state) {
                ProcessItemState.DONE -> MaterialTheme.colorScheme.primary
                ProcessItemState.FAILED -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when (state) {
                    ProcessItemState.DONE -> "输出 ${formatSize(item.outputBytes)} · 点击打开"
                    ProcessItemState.FAILED -> item.errorMessage ?: "处理失败"
                    ProcessItemState.CANCELED -> "已取消"
                    else -> "等待处理"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (state == ProcessItemState.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun openOutput(context: Context, item: ProcessItemEntity) {
    val uri = item.outputUri?.let(Uri::parse) ?: return
    val mime = if (item.mediaType == MediaType.IMAGE.value) "image/*" else "video/*"
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(intent) }
}

private fun taskProgress(task: ProcessTaskEntity, activity: ProcessActivity): Float {
    if (task.totalItems <= 0) return 0f
    val base = task.doneItems + task.failedItems
    val live = if (activity.taskId == task.id && task.state == ProcessState.RUNNING.value) {
        activity.itemProgress
    } else {
        0f
    }
    return ((base + live) / task.totalItems.toFloat()).coerceIn(0f, 1f)
}

private fun thermalLabel(level: Int): String = when {
    level >= PowerManager.THERMAL_STATUS_SEVERE -> "设备温度较高"
    level >= PowerManager.THERMAL_STATUS_MODERATE -> "温度偏高"
    else -> "温度正常"
}

private fun isToday(ms: Long?): Boolean {
    if (ms == null) return false
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ms }
    return now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
}

private fun formatTaskTime(ms: Long?): String {
    if (ms == null) return ""
    val pattern = if (isToday(ms)) "今天 HH:mm" else "MM-dd HH:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
}

private fun formatTokens(count: Int): String = String.format(Locale.CHINA, "%,d", count)

private fun formatCost(cost: Double): String = when {
    cost >= 1 -> String.format(Locale.CHINA, "¥%.2f", cost)
    cost >= 0.01 -> String.format(Locale.CHINA, "¥%.3f", cost)
    else -> String.format(Locale.CHINA, "¥%.4f", cost)
}

private fun formatSeconds(ms: Long): String =
    if (ms < 1_000) {
        "$ms ms/项"
    } else {
        String.format(Locale.CHINA, "%.1f s/项", ms / 1000.0)
    }
