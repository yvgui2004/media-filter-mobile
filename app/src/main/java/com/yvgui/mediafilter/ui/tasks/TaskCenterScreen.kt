package com.yvgui.mediafilter.ui.tasks

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yvgui.mediafilter.ui.components.FloatingBarContentPadding
import com.yvgui.mediafilter.ui.settings.UploadConfirmSheet
import kotlinx.coroutines.launch

private enum class TaskFilter(val label: String) {
    ALL("全部"),
    ACTIVE("进行中"),
    CONFIRM("待确认"),
    DONE("已完成"),
}

/**
 * UI demo for stage D (batch processing + task center) and the stage E
 * confirmation entry. Every task here is sample data; no work is queued.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskCenterRoute(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf(TaskFilter.ALL) }
    var recognitionRunning by remember { mutableStateOf(false) }
    var compressRunning by remember { mutableStateOf(true) }
    var showBatchSheet by remember { mutableStateOf(false) }
    var showUploadSheet by remember { mutableStateOf(false) }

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
                    text = "本机任务不会上传 · 演示数据",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                Spacer(Modifier.height(12.dp))
                SummaryRow()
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

            if (filter == TaskFilter.ALL || filter == TaskFilter.ACTIVE) {
                item { SectionHeader("索引与识别") }
                item {
                    RecognitionCard(
                        running = recognitionRunning,
                        onToggle = {
                            recognitionRunning = !recognitionRunning
                            note(if (recognitionRunning) "演示：已继续识别" else "演示：已暂停识别")
                        },
                        onCancel = { note("演示：取消识别不会删除已有标签") },
                    )
                }
                item { SectionHeader("处理", action = "新建") { showBatchSheet = true } }
                item {
                    CompressCard(
                        running = compressRunning,
                        onToggle = {
                            compressRunning = !compressRunning
                            note(if (compressRunning) "演示：已继续压缩" else "演示：已暂停压缩")
                        },
                        onCancel = { note("演示：取消后会清理半成品") },
                    )
                }
                item {
                    Spacer(Modifier.height(10.dp))
                    RemuxCard(onCancel = { note("演示：已取消排队中的转封装任务") })
                }
            }

            if (filter == TaskFilter.ALL || filter == TaskFilter.CONFIRM) {
                item { SectionHeader("待确认") }
                item {
                    CloudPendingCard(
                        onConfirm = { showUploadSheet = true },
                        onLocalOnly = { note("演示：本批改为仅本地识别") },
                    )
                }
            }

            if (filter == TaskFilter.ALL || filter == TaskFilter.DONE) {
                item { SectionHeader("最近完成") }
                item {
                    CompletedCard(onOpen = { note("演示：打开结果页") })
                }
                item {
                    Spacer(Modifier.height(10.dp))
                    FailedCard(
                        onRetry = { note("演示：只重试失败的 2 项") },
                        onRemove = { note("演示：已从列表移除") },
                    )
                }
            }

            item {
                Spacer(Modifier.height(22.dp))
                Text(
                    text = "以上为界面演示，任务进度与数据均为示例。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showBatchSheet) {
        BatchActionSheet(
            onDismiss = { showBatchSheet = false },
            onStart = { count, title ->
                showBatchSheet = false
                note("演示：$title $count 项已加入任务队列")
            },
        )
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
                note("演示：已确认上传 18 张缩略帧")
            },
        )
    }
}

@Composable
private fun SummaryRow() {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SummaryTile(
            value = "2",
            label = "进行中",
            container = MaterialTheme.colorScheme.primaryContainer,
            content = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f),
        )
        SummaryTile(
            value = "1",
            label = "待确认",
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
        )
        SummaryTile(
            value = "3",
            label = "今日完成",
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
private fun TaskCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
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
        )
    }
}

@Composable
private fun RecognitionCard(running: Boolean, onToggle: () -> Unit, onCancel: () -> Unit) {
    val pillColor = if (running) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondary
    }
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.AutoAwesome,
            title = "本机识别",
            subtitle = "1,204 / 10,446 项 · 640 px 解码 · 2 路并行",
            pill = if (running) "进行中" else "已暂停",
            pillColor = pillColor,
            pillContainer = if (running) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        )
        TaskProgress(
            progress = 0.42f,
            percent = "42%",
            eta = "预计 3 分 20 秒",
        )
        TaskFootNote("设备温度 34.4°C · 未触发节流", Icons.Outlined.Thermostat)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onToggle) {
                Icon(
                    if (running) Icons.Outlined.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(if (running) "暂停" else "继续")
            }
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }
}

@Composable
private fun CompressCard(running: Boolean, onToggle: () -> Unit, onCancel: () -> Unit) {
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.Compress,
            title = "压缩视频",
            subtitle = "6 / 12 项 · 1080p → 720p · 已省 42 MB",
            pill = if (running) "进行中" else "已暂停",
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
            progress = if (running) 0.5f else 0.42f,
            percent = if (running) "50%" else "42%",
            eta = if (running) "预计 2 分 10 秒" else "已暂停",
        )
        TaskFootNote(
            if (running) "正在处理 IMG_2043.MOV" else "停在 IMG_2043.MOV，已完成的 6 项保留",
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onToggle) {
                Icon(
                    if (running) Icons.Outlined.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(if (running) "暂停" else "继续")
            }
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }
}

@Composable
private fun RemuxCard(onCancel: () -> Unit) {
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.Movie,
            title = "转封装",
            subtitle = "4 项 · MKV → MP4 · 仅转封装，不重编码",
            pill = "排队中",
            pillColor = MaterialTheme.colorScheme.onSurfaceVariant,
            pillContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        TaskFootNote("等待「压缩视频」释放处理槽位")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }
}

@Composable
private fun CloudPendingCard(onConfirm: () -> Unit, onLocalOnly: () -> Unit) {
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.CloudUpload,
            title = "云端识别",
            subtitle = "18 张缩略帧 · 约 2.4 MB · 混合模式",
            pill = "待确认",
            pillColor = MaterialTheme.colorScheme.secondary,
            pillContainer = MaterialTheme.colorScheme.secondaryContainer,
        )
        TaskFootNote("只上传缩略帧，原图、位置与文件名留在本机")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onLocalOnly) { Text("改为仅本地") }
            Spacer(Modifier.weight(1f))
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

@Composable
private fun CompletedCard(onOpen: () -> Unit) {
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.CheckCircle,
            title = "批量压缩",
            subtitle = "8 项 · 省 84 MB · 今天 14:02",
            pill = "已完成",
            pillColor = MaterialTheme.colorScheme.primary,
            pillContainer = MaterialTheme.colorScheme.primaryContainer,
        )
        TaskFootNote("输出校验通过 · H.264 / AAC")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onOpen) { Text("查看结果") }
        }
    }
}

@Composable
private fun FailedCard(onRetry: () -> Unit, onRemove: () -> Unit) {
    TaskCard {
        TaskHeader(
            icon = Icons.Outlined.ErrorOutline,
            title = "转封装",
            subtitle = "2 项失败 · 输出缺少音轨，已删除半成品",
            pill = "2 项失败",
            pillColor = MaterialTheme.colorScheme.error,
            pillContainer = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        )
        TaskFootNote("重试只跑失败的 2 项，成功项不会重复处理")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onRemove) { Text("移除") }
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}
