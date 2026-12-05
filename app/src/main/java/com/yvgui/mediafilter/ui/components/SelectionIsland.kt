package com.yvgui.mediafilter.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yvgui.mediafilter.data.process.ProcessingManager
import com.yvgui.mediafilter.data.process.imageLongEdge
import com.yvgui.mediafilter.data.repository.AssetInfo
import com.yvgui.mediafilter.data.repository.ManualAlbumCard
import com.yvgui.mediafilter.data.repository.MediaActionsRepository
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.process.PreflightReport
import com.yvgui.mediafilter.domain.process.ProcessKind
import com.yvgui.mediafilter.domain.process.ProcessPreset
import com.yvgui.mediafilter.domain.tag.TagSource
import dev.chrisbanes.haze.HazeState
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** The four selection-bar actions that open a secondary island. Share stays a system intent. */
enum class SelectionPanelType { COMPRESS, ALBUM, INFO, DELETE }

/**
 * One open request for the secondary island. A plain class on purpose: each tap creates a
 * new identity, so re-opening the same action still restarts the suck-out animation.
 */
class SelectionPanelState(
    val type: SelectionPanelType,
    val sourceIndex: Int,
    val asset: MediaAsset? = null,
    val count: Int = 0,
    val assets: List<MediaAsset> = emptyList(),
)

/**
 * Smoothstep fade: the island stays nearly transparent during the first, fast part of the
 * spring, so it never pops over the selection bar before it has left the button.
 */
private fun fadeOf(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Secondary island for the multi-select bar. It grows out of the tapped button's slot
 * (scale + lift around that column), floats above the selection bar, and retracts back
 * into the button after a choice or an outside tap.
 */
@Composable
fun SelectionIslandOverlay(
    panel: SelectionPanelState?,
    albums: List<ManualAlbumCard>,
    processingManager: ProcessingManager,
    ocrManager: com.yvgui.mediafilter.data.ocr.OcrManager? = null,
    manageAvailable: Boolean,
    canManageMedia: Boolean,
    onDismissPanel: () -> Unit,
    onEnqueued: (taskId: Long, accepted: Int, rejected: Int) -> Unit,
    onPickAlbum: (Long) -> Unit,
    onCreateAlbum: () -> Unit,
    onRequestManageMedia: () -> Unit,
    onDeleteDirect: (List<MediaAsset>) -> Unit,
    onDeleteViaSystem: (List<MediaAsset>) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    tone: GlassTone = GlassTone.Light,
    belowTopActions: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var shown by remember { mutableStateOf<SelectionPanelState?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(panel) {
        val target = panel
        if (target != null) {
            busy = false
            // Reset before the panel enters composition so the first drawn frame is
            // always the shrunken state instead of a full-size flash.
            progress.snapTo(0f)
            shown = target
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
            )
        } else if (shown != null && !busy) {
            busy = true
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 150, easing = FastOutLinearInEasing),
            )
            shown = null
            busy = false
        }
    }

    // Retract first, then hand control back to the app so the chosen action does not
    // cover the animation.
    fun close(then: (() -> Unit)?) {
        if (shown == null || busy) return
        busy = true
        scope.launch {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 170, easing = FastOutLinearInEasing),
            )
            shown = null
            busy = false
            onDismissPanel()
            then?.invoke()
        }
    }

    val current = shown ?: return
    val origin = if (belowTopActions) {
        TransformOrigin(pivotFractionX = 0.9f, pivotFractionY = 0f)
    } else {
        TransformOrigin(
            pivotFractionX = (current.sourceIndex + 0.5f) / SelectionBarSlots,
            pivotFractionY = 1f,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fadeOf(progress.value) * 0.12f }
                .background(MaterialTheme.colorScheme.scrim)
                .pointerInput(Unit) { detectTapGestures { close(null) } },
        )
        GlassSurface(
            hazeState = hazeState,
            tone = tone,
            sheet = true,
            modifier = (
                if (belowTopActions) {
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 56.dp, end = 12.dp)
                        .width(FloatingBarWidth)
                } else {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 88.dp)
                        .width(FloatingBarWidth)
                }
                ).graphicsLayer {
                    val p = progress.value
                    transformOrigin = origin
                    scaleX = 0.12f + 0.88f * p
                    scaleY = 0.12f + 0.88f * p
                    // Fade behind the scale so the island does not flash on top of the
                    // selection bar while it is still small.
                    alpha = fadeOf(p)
                    translationY = (1f - p) * if (belowTopActions) {
                        -56.dp.toPx()
                    } else {
                        56.dp.toPx()
                    }
                },
            shape = RoundedCornerShape(28.dp),
        ) {
            GlassTheme(tone) {
                when (current.type) {
                    SelectionPanelType.COMPRESS -> CompressPanel(
                        assets = current.assets,
                        manager = processingManager,
                        onCancel = { close(null) },
                        onEnqueued = { taskId, accepted, rejected ->
                            close { onEnqueued(taskId, accepted, rejected) }
                        },
                    )
                    SelectionPanelType.ALBUM -> AlbumPanel(
                        count = current.count,
                        albums = albums,
                        onPick = { id -> close { onPickAlbum(id) } },
                        onCreate = { close { onCreateAlbum() } },
                    )
                    SelectionPanelType.INFO -> InfoPanel(asset = current.asset, ocr = ocrManager)
                    SelectionPanelType.DELETE -> DeletePanel(
                        assets = current.assets,
                        manageAvailable = manageAvailable,
                        canManageMedia = canManageMedia,
                        onCancel = { close(null) },
                        onRequestManage = onRequestManageMedia,
                        onDeleteDirect = { close { onDeleteDirect(current.assets) } },
                        onDeleteViaSystem = { close { onDeleteViaSystem(current.assets) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompressPanel(
    assets: List<MediaAsset>,
    manager: ProcessingManager,
    onCancel: () -> Unit,
    onEnqueued: (Long, Int, Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(ProcessKind.COMPRESS) }
    var preset by remember { mutableStateOf(ProcessPreset.DEFAULT) }
    var report by remember { mutableStateOf<PreflightReport?>(null) }
    var loading by remember { mutableStateOf(true) }
    var starting by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(mode, preset, assets) {
        loading = true
        failure = null
        report = runCatching { manager.preflight(assets, mode, preset) }
            .onFailure { failure = it.message ?: "预检失败" }
            .getOrNull()
        loading = false
    }

    val videoCount = assets.count { it.type == MediaType.VIDEO }
    val imageOnly = videoCount == 0 && assets.isNotEmpty()
    val accepted = report?.accepted?.size ?: 0
    val rejected = report?.rejected?.size ?: 0
    val canStart = report?.canStart == true && !loading && !starting
    val totalBytes = assets.sumOf { it.sizeBytes }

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

    Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
        Text(
            text = "批量处理",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (mode == ProcessKind.REMUX) {
                "所选 $videoCount 个视频 · 共 ${formatBytes(totalBytes)}"
            } else {
                "${assets.size} 项已选 · $videoCount 视频 · ${assets.size - videoCount} 图片 · " +
                    "共 ${formatBytes(totalBytes)}"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = mode == ProcessKind.COMPRESS,
                onClick = { mode = ProcessKind.COMPRESS },
                label = { Text("压缩") },
            )
            FilterChip(
                selected = mode == ProcessKind.REMUX,
                onClick = { mode = ProcessKind.REMUX },
                enabled = !imageOnly,
                label = { Text("转封装") },
            )
        }
        Spacer(Modifier.height(8.dp))
        if (mode == ProcessKind.COMPRESS) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
            Spacer(Modifier.height(6.dp))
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
            Text(
                text = "只换容器，不重新编码；原文件不会被修改，含不支持的编码时自动跳过。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!loading && report != null) {
            val current = report!!
            if (current.storageShort) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "可用空间不足，预计需要 ${formatBytes(current.requiredBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (rejected > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$rejected 项将跳过，原文件保留",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (mode == ProcessKind.REMUX || accepted == 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.secondary
                    },
                )
            }
        }
        failure?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = ::start,
            enabled = canStart,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(
                text = compressLabel(mode, loading, starting, accepted, rejected, report != null),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
        TextButton(
            onClick = onCancel,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("取消")
        }
    }
}

private fun compressLabel(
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
    return "${formatBytes(report.estimatedLowBytes)}–${formatBytes(report.estimatedHighBytes)}"
}

@Composable
private fun AlbumPanel(
    count: Int,
    albums: List<ManualAlbumCard>,
    onPick: (Long) -> Unit,
    onCreate: () -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 10.dp)) {
        Column(modifier = Modifier.padding(horizontal = 18.dp)) {
            Text(
                text = "添加到相册",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "已选 $count 项",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        PanelRow(
            icon = Icons.Outlined.Add,
            title = "新建相册",
            subtitle = "输入名称后创建并添加",
            tint = MaterialTheme.colorScheme.primary,
            onClick = onCreate,
        )
        if (albums.isEmpty()) {
            Text(
                text = "还没有手动相册，照片会保留在原位置。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .heightIn(max = 208.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                albums.forEach { album ->
                    PanelRow(
                        icon = Icons.Outlined.Folder,
                        title = album.name,
                        subtitle = "${formatCount(album.count)} 项",
                        onClick = { onPick(album.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InfoPanel(asset: MediaAsset?, ocr: com.yvgui.mediafilter.data.ocr.OcrManager? = null) {
    if (asset == null) return
    val context = LocalContext.current
    val repository = remember { MediaActionsRepository(context) }
    var info by remember(asset.id) { mutableStateOf<AssetInfo?>(null) }
    LaunchedEffect(asset.id) {
        info = runCatching { repository.info(asset.id) }.getOrNull()
    }
    val clipboard = LocalClipboardManager.current
    val ocrFlow: Flow<com.yvgui.mediafilter.data.ocr.AssetTextEntity?> = remember(asset.id, ocr) {
        ocr?.observeText(asset.id) ?: flowOf(null)
    }
    val ocrRow by ocrFlow.collectAsState(initial = null)
    Column(
        modifier = Modifier
            .heightIn(max = 360.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(
            text = asset.displayName,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "索引在本机 · 云端标签只上传缩略帧",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        InfoLine("类型", if (asset.type == MediaType.VIDEO) "视频" else "照片")
        InfoLine(
            "分辨率",
            if (asset.width != null && asset.height != null) {
                "${asset.width} × ${asset.height}"
            } else {
                "未知"
            },
        )
        InfoLine("大小", formatBytes(asset.sizeBytes))
        if (asset.type == MediaType.VIDEO) {
            InfoLine("时长", formatDuration(asset.durationMs) ?: "未知")
        }
        InfoLine("拍摄时间", formatDate(asset.dateTakenMs))
        InfoLine("修改时间", formatDate(asset.dateModifiedMs))
        InfoLine("路径", asset.relativePath?.ifBlank { null } ?: asset.bucketName ?: "未知")
        val tags = info?.tags.orEmpty()
        AnimatedVisibility(
            visible = tags.isNotEmpty(),
            enter = fadeIn(tween(durationMillis = 140, easing = FastOutSlowInEasing)) +
                expandVertically(tween(durationMillis = 180, easing = FastOutSlowInEasing)),
        ) {
            Column {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                tags.take(3).forEach { tag ->
                    val text = when (tag.source) {
                        TagSource.SYSTEM -> tag.labelZh
                        TagSource.OCR -> "${tag.labelZh} · 文字"
                        else -> {
                            val source = if (tag.source == TagSource.CLOUD) " · 云端" else ""
                            "${tag.labelZh} · ${(tag.confidence * 100).toInt()}%$source"
                        }
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        val recognized = ocrRow
        if (recognized != null && recognized.text.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "图内文字",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { clipboard.setText(AnnotatedString(recognized.text)) },
                ) { Text("复制") }
            }
            Text(
                text = if (recognized.charCount > INFO_TEXT_PREVIEW_CHARS) {
                    recognized.text.take(INFO_TEXT_PREVIEW_CHARS) + "…"
                } else {
                    recognized.text
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private const val INFO_TEXT_PREVIEW_CHARS = 600

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DeletePanel(
    assets: List<MediaAsset>,
    manageAvailable: Boolean,
    canManageMedia: Boolean,
    onCancel: () -> Unit,
    onRequestManage: () -> Unit,
    onDeleteDirect: () -> Unit,
    onDeleteViaSystem: () -> Unit,
) {
    val count = assets.size
    val manageReady = manageAvailable && canManageMedia
    Column(modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp)) {
        if (manageAvailable && !canManageMedia) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "允许「管理照片和视频」？",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "授权后，删除会直接完成，不再出现系统的白色确认框。此权限只用于删除你选中的照片和视频，不会上传或修改其他内容。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onRequestManage,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(
                    text = "去系统设置授权",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            TextButton(
                onClick = onDeleteViaSystem,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("改用系统删除（仍会弹系统框）", style = MaterialTheme.typography.labelMedium)
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("取消")
            }
        } else {
            DeleteThumbStrip(assets)
            if (assets.isNotEmpty()) Spacer(Modifier.height(12.dp))
            Text(
                text = "删除 $count 项？",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "将同时从手机相册删除，无法撤销。部分授权下，没有权限的素材会跳过。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = if (manageReady) onDeleteDirect else onDeleteViaSystem,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(
                    text = "删除 $count 项",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("取消")
            }
            if (manageReady) {
                Text(
                    text = "已允许「管理照片和视频」，不会再弹系统确认框",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

/** Up to three selected thumbnails plus a “+N” chip, matching the delete confirmation. */
@Composable
private fun DeleteThumbStrip(assets: List<MediaAsset>) {
    if (assets.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        assets.take(3).forEach { asset ->
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(asset.uri)
                        .crossfade(120)
                        .memoryCacheKey("${asset.id}-${asset.dateModifiedMs}")
                        .build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (assets.size > 3) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+${assets.size - 3}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "未知"
    val kb = bytes / 1024.0
    return when {
        kb < 1024 -> String.format(Locale.CHINA, "%.0f KB", kb)
        kb < 1024 * 1024 -> String.format(Locale.CHINA, "%.1f MB", kb / 1024)
        else -> String.format(Locale.CHINA, "%.2f GB", kb / 1024 / 1024)
    }
}

private fun formatDate(ms: Long): String =
    SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(ms))


private fun formatCount(count: Int): String =
    NumberFormat.getIntegerInstance(Locale.CHINA).format(count)
