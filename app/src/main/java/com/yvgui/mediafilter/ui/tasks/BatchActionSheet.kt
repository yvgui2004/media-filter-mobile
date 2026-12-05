package com.yvgui.mediafilter.ui.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yvgui.mediafilter.data.process.ProcessingManager
import com.yvgui.mediafilter.data.process.imageLongEdge
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.process.PreflightReport
import com.yvgui.mediafilter.domain.process.ProcessKind
import com.yvgui.mediafilter.domain.process.ProcessPreset
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Stage D parameter sheet backed by a real preflight. Nothing is written here; the
 * accepted items are only inserted into the queue when the primary button is pressed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchActionSheet(
    assets: List<MediaAsset>,
    manager: ProcessingManager,
    onDismiss: () -> Unit,
    onEnqueued: (taskId: Long, accepted: Int, rejected: Int) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(ProcessKind.COMPRESS) }
    var preset by remember { mutableStateOf(ProcessPreset.DEFAULT) }
    var report by remember { mutableStateOf<PreflightReport?>(null) }
    var loading by remember { mutableStateOf(true) }
    var starting by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mode, preset) {
        loading = true
        failure = null
        report = runCatching { manager.preflight(assets, mode, preset) }
            .onFailure { failure = it.message ?: "预检失败" }
            .getOrNull()
        loading = false
    }

    val videoCount = assets.count { it.type == MediaType.VIDEO }
    val imageCount = assets.size - videoCount
    val imageOnly = videoCount == 0 && imageCount > 0
    val mixed = videoCount > 0 && imageCount > 0
    val totalBytes = assets.sumOf { it.sizeBytes }
    val accepted = report?.accepted?.size ?: 0
    val rejected = report?.rejected?.size ?: 0
    val canStart = report?.canStart == true && !loading && !starting

    fun start() {
        val current = report ?: return
        if (!current.canStart) return
        starting = true
        failure = null
        scope.launch {
            runCatching { manager.enqueue(current) }
                .onSuccess { taskId ->
                    starting = false
                    if (taskId > 0) {
                        onEnqueued(taskId, current.accepted.size, current.rejected.size)
                    } else {
                        failure = "没有可加入任务的文件"
                    }
                }
                .onFailure {
                    starting = false
                    failure = it.message ?: "加入任务失败"
                }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
        ) {
            Text(
                text = "批量处理",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (mode == ProcessKind.REMUX) {
                    "所选 $videoCount 个视频 · 共 ${formatSize(totalBytes)}"
                } else {
                    "${assets.size} 项已选 · $videoCount 视频 · $imageCount 图片 · " +
                        "共 ${formatSize(totalBytes)}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeCard(
                    icon = Icons.Outlined.Compress,
                    title = "压缩",
                    subtitle = "分辨率降档，体积更小",
                    selected = mode == ProcessKind.COMPRESS,
                    onClick = { mode = ProcessKind.COMPRESS },
                    modifier = Modifier.weight(1f),
                )
                ModeCard(
                    icon = Icons.Outlined.Movie,
                    title = "转封装",
                    subtitle = if (imageOnly) "仅支持视频" else "原编码复制，画质不变",
                    selected = mode == ProcessKind.REMUX,
                    enabled = !imageOnly,
                    onClick = { mode = ProcessKind.REMUX },
                    modifier = Modifier.weight(1f),
                )
            }

            if (mode == ProcessKind.COMPRESS) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = if (imageOnly) "输出长边" else "输出分辨率",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProcessPreset.entries.forEach { option ->
                        FilterChip(
                            selected = preset == option,
                            onClick = { preset = option },
                            label = {
                                Text(if (imageOnly) "${option.imageLongEdge} px" else option.label)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (loading) {
                        "正在读取文件信息…"
                    } else {
                        "预计输出 ${formatRange(report)} · 原文件不会被修改"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                        Text(
                            text = "无损转封装",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "只换容器，不重新编码；原文件不会被修改。含不支持的编码时自动跳过。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            when {
                imageOnly -> {
                    SpecRow("图片编码", "JPEG · PNG 保持 PNG")
                    SpecRow("处理引擎", "ImageDecoder · 本地缩放")
                    SpecRow("输出目录", "Pictures/MediaFilter")
                }
                mode == ProcessKind.REMUX -> {
                    SpecRow("视频编码", "保持原编码")
                    SpecRow("音频编码", "保持原编码")
                    SpecRow("处理引擎", "FFmpeg 转封装 · -c copy")
                    SpecRow("输出目录", "Movies/MediaFilter")
                }
                else -> {
                    SpecRow("视频编码", "H.264")
                    SpecRow("音频编码", "AAC · 128 kbps")
                    if (mixed) SpecRow("图片编码", "JPEG · PNG 保持 PNG")
                    SpecRow("处理引擎", if (mixed) "Media3 + ImageDecoder" else "Media3 Transformer · 硬件压缩")
                    SpecRow(
                        "输出目录",
                        if (mixed) "Movies / Pictures/MediaFilter" else "Movies/MediaFilter",
                    )
                }
            }

            if (loading) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.size(10.dp))
                    Text(
                        text = "正在预检 ${assets.size} 项…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!loading && report != null) {
                if (report!!.storageShort) {
                    Spacer(Modifier.height(14.dp))
                    WarningBox(
                        title = "可用空间不足",
                        detail = "预计需要 ${formatSize(report!!.requiredBytes)}，当前可用 " +
                            "${formatSize(report!!.freeBytes)}。清理后重试。",
                        error = true,
                    )
                }
                if (rejected > 0) {
                    Spacer(Modifier.height(14.dp))
                    WarningBox(
                        title = "$rejected 项将跳过，原文件保留",
                        detail = report!!.rejected.take(3).joinToString("\n") {
                            "${it.displayName} · ${it.reason}"
                        } + if (rejected > 3) "\n其他 ${rejected - 3} 项" else "",
                        error = mode == ProcessKind.REMUX || accepted == 0,
                    )
                }
                report!!.warnings.forEach { warning ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            failure?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = ::start,
                enabled = canStart,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text(
                    text = primaryLabel(
                        mode = mode,
                        loading = loading,
                        starting = starting,
                        accepted = accepted,
                        rejected = rejected,
                        hasReport = report != null,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(18.dp),
            ) {
                Text("取消")
            }
        }
    }
}

private fun primaryLabel(
    mode: ProcessKind,
    loading: Boolean,
    starting: Boolean,
    accepted: Int,
    rejected: Int,
    hasReport: Boolean,
): String {
    if (loading) return "正在预检…"
    if (starting) return "正在加入任务…"
    if (!hasReport) return "预检失败"
    if (accepted == 0) {
        return if (mode == ProcessKind.REMUX) "没有可转封装的视频" else "没有可处理的项"
    }
    if (rejected > 0) return "跳过并继续 $accepted 项"
    return "开始${mode.title} $accepted 项"
}

private fun formatRange(report: PreflightReport?): String {
    if (report == null || report.accepted.isEmpty()) return "—"
    return "${formatSize(report.estimatedLowBytes)}–${formatSize(report.estimatedHighBytes)}"
}

internal fun formatSize(bytes: Long): String {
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

@Composable
private fun WarningBox(title: String, detail: String, error: Boolean) {
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.08f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ModeCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val border = if (selected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = border,
    ) {
        Column(Modifier.padding(14.dp)) {
            val contentAlpha = if (enabled) 1f else 0.45f
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = contentAlpha)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = contentAlpha)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
            )
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
