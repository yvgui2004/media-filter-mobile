package com.yvgui.mediafilter.ui.tasks

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Thermostat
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.data.process.ProcessingManager
import com.yvgui.mediafilter.data.process.ProcessItemEntity
import com.yvgui.mediafilter.data.process.ProcessTaskEntity
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.process.PauseReason
import com.yvgui.mediafilter.domain.process.ProcessActivity
import com.yvgui.mediafilter.domain.process.ProcessItemState
import com.yvgui.mediafilter.domain.process.ProcessKind
import com.yvgui.mediafilter.domain.process.ProcessPreset
import com.yvgui.mediafilter.domain.process.ProcessState
import com.yvgui.mediafilter.ui.components.FloatingBarContentPadding
import com.yvgui.mediafilter.ui.settings.UploadConfirmSheet
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private enum class TaskFilter(val label: String) {
    ALL("全部"),
    ACTIVE("进行中"),
    DONE("已完成"),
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MediaFilterApplication
    val manager = app.processingManager
    val tagging = app.taggingManager
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val tasks by manager.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val activity by manager.activity.collectAsStateWithLifecycle()
    val taggingState by tagging.state.collectAsStateWithLifecycle()

    var filter by remember { mutableStateOf(TaskFilter.ALL) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var resultTaskId by remember { mutableStateOf<Long?>(null) }

    val activeTasks = tasks.filter { ProcessState.fromValue(it.state).isActive }
    val finishedTasks = tasks.filter { ProcessState.fromValue(it.state).isFinished }
    val failedCount = tasks.count { it.state == ProcessState.FAILED.value }
    val todayDone = tasks.count {
        it.state == ProcessState.COMPLETED.value && isToday(it.finishedAtMs)
    }
    val taggingVisible = taggingState.total > 0 &&
        (taggingState.pending > 0 || taggingState.active > 0 || taggingState.failed > 0 ||
            taggingState.running)

    fun note(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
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
                        Icon(Icons.Outlined.CloudQueue, contentDescription = "云端与设置")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 2.dp,
                bottom = FloatingBarContentPadding + 20.dp,
            ),
        ) {
            item {
                Text(
                    text = "本机任务不会上传",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Spacer(Modifier.height(12.dp))
                SummaryRow(
                    active = activeTasks.size + if (taggingVisible && taggingState.running) 1 else 0,
                    todayDone = todayDone,
                    failed = failedCount + taggingState.failed,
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
                            onRetry = {
                                tagging.retryFailed()
                                note("只重试失败的 ${taggingState.failed} 项")
                            },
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

            if (filter != TaskFilter.ACTIVE) {
                item { SectionHeader("最近完成") }
                if (finishedTasks.isEmpty()) {
                    item {
                        EmptySection(
                            text = "完成和失败的任务会留在这里。",
                            action = if (tasks.isEmpty()) "去图库选择" else null,
                            onAction = onGoGallery,
                        )
                    }
                } else {
                    items(finishedTasks, key = { it.id }) { task ->
                        FinishedCard(
                            task = task,
                            onOpen = { resultTaskId = task.id },
                            onRetry = {
                                manager.retryFailed(task.id)
                                note("只重试失败的 ${task.failedItems} 项")
                            },
                            onRemove = {
                                manager.remove(task.id)
                                note("已从列表移除")
                            },
                        )
                    }
                }
            }

            if (filter == TaskFilter.ALL) {
                item { SectionHeader("云端") }
                item {
                    CloudPendingCard(
                        onConfirm = { showUploadSheet = true },
                        onLocalOnly = { note("云端识别将在阶段 E 接入，本批不会上传") },
                    )
                }
            }

            if (tasks.isEmpty() && !taggingVisible) {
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
            itemCount = 18,
            onDismiss = { showUploadSheet = false },
            onLocalOnly = {
                showUploadSheet = false
                note("演示：本批已改为仅本地识别")
            },
            onConfirm = {
                showUploadSheet = false
                note("演示：云端上传将在阶段 E 接入")
            },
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
    onRetry: () -> Unit,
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
            if (state.failed > 0 && !running) {
                TextButton(onClick = onRetry) { Text("重试失败 ${state.failed}") }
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
                if (kind == ProcessKind.COMPRESS) "输出校验通过 · 视频 H.264 / AAC · 图片 JPEG"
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
private fun CloudPendingCard(onConfirm: () -> Unit, onLocalOnly: () -> Unit) {
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.CloudQueue,
            title = "云端识别",
            subtitle = "阶段 E 接入 · 本批不会上传",
            pill = "未启用",
            pillColor = MaterialTheme.colorScheme.onSurfaceVariant,
            pillContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        TaskFootNote("只上传缩略帧，原图、位置与文件名留在本机")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onLocalOnly) { Text("仅本地识别") }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = onConfirm, enabled = false) {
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
