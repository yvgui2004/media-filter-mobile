package com.yvgui.mediafilter.ui.components

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.yvgui.mediafilter.data.repository.AssetInfo
import com.yvgui.mediafilter.data.repository.ManualAlbumCard
import com.yvgui.mediafilter.data.repository.MediaActionsRepository
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.domain.tag.TagSource
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The four selection-bar actions that open a secondary island. Share stays a system intent. */
enum class SelectionPanelType { OPEN_WITH, ALBUM, INFO, DELETE }

/**
 * One open request for the secondary island. A plain class on purpose: each tap creates a
 * new identity, so re-opening the same action still restarts the suck-out animation.
 */
class SelectionPanelState(
    val type: SelectionPanelType,
    val sourceIndex: Int,
    val asset: MediaAsset? = null,
    val count: Int = 0,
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
    onDismissPanel: () -> Unit,
    onLaunchApp: (Intent) -> Unit,
    onPickAlbum: (Long) -> Unit,
    onCreateAlbum: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier,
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
    val origin = TransformOrigin(
        pivotFractionX = (current.sourceIndex + 0.5f) / SelectionBarSlots,
        pivotFractionY = 1f,
    )

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = fadeOf(progress.value) * 0.12f }
                .background(MaterialTheme.colorScheme.scrim)
                .pointerInput(Unit) { detectTapGestures { close(null) } },
        )
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 88.dp)
                .width(FloatingBarWidth)
                .graphicsLayer {
                    val p = progress.value
                    transformOrigin = origin
                    scaleX = 0.12f + 0.88f * p
                    scaleY = 0.12f + 0.88f * p
                    // Fade behind the scale so the island does not flash on top of the
                    // selection bar while it is still small.
                    alpha = fadeOf(p)
                    translationY = (1f - p) * 56.dp.toPx()
                },
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
        ) {
            when (current.type) {
                SelectionPanelType.OPEN_WITH -> OpenWithPanel(
                    asset = current.asset,
                    onPick = { intent -> close { onLaunchApp(intent) } },
                )
                SelectionPanelType.ALBUM -> AlbumPanel(
                    count = current.count,
                    albums = albums,
                    onPick = { id -> close { onPickAlbum(id) } },
                    onCreate = { close { onCreateAlbum() } },
                )
                SelectionPanelType.INFO -> InfoPanel(asset = current.asset)
                SelectionPanelType.DELETE -> DeletePanel(
                    count = current.count,
                    onCancel = { close(null) },
                    onDelete = { close { onConfirmDelete() } },
                )
            }
        }
    }
}

private data class AppChoice(
    val label: String,
    val icon: ImageBitmap?,
    val intent: Intent,
)

@Composable
private fun OpenWithPanel(
    asset: MediaAsset?,
    onPick: (Intent) -> Unit,
) {
    val context = LocalContext.current
    // null while the package manager is still being queried, so the panel can show a
    // same-height skeleton instead of the "no apps" message it would have to take back.
    var apps by remember(asset) { mutableStateOf<List<AppChoice>?>(null) }
    LaunchedEffect(asset) {
        apps = withContext(Dispatchers.IO) {
            if (asset == null) emptyList() else resolveViewers(context, asset)
        }
    }
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
        Text(
            text = "用其他应用打开",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.fillMaxWidth().height(OpenWithRowHeight)) {
            Crossfade(
                targetState = apps,
                animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
                label = "openWithApps",
            ) { loaded ->
                when {
                    loaded == null -> OpenWithSkeletonRow()
                    loaded.isEmpty() -> Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "没有找到可以打开这类文件的应用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        loaded.forEach { app ->
                            Column(
                                modifier = Modifier
                                    .width(74.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onPick(app.intent) }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (app.icon != null) {
                                    Image(
                                        bitmap = app.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(40.dp),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            Icons.Outlined.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Height of the app row, also used by the loading skeleton, so the panel never resizes. */
private val OpenWithRowHeight = 72.dp

/** Same footprint as a loaded app item: circle plus one text line. */
@Composable
private fun OpenWithSkeletonRow() {
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(3) {
            Column(
                modifier = Modifier
                    .width(74.dp)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
        }
    }
}

private fun resolveViewers(context: Context, asset: MediaAsset): List<AppChoice> {
    val pm = context.packageManager
    val fallback = if (asset.type == MediaType.VIDEO) "video/*" else "image/*"
    val base = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(asset.uri), asset.mimeType.ifBlank { fallback })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val resolved: List<ResolveInfo> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(base, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(base, 0)
        }
    }.getOrDefault(emptyList())
    return resolved
        .distinctBy { it.activityInfo.packageName }
        .mapNotNull { ri ->
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrNull()
                ?: return@mapNotNull null
            val icon = runCatching {
                ri.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
            val intent = Intent(base).setComponent(
                ComponentName(ri.activityInfo.packageName, ri.activityInfo.name),
            )
            AppChoice(label = label, icon = icon, intent = intent)
        }
        .sortedBy { it.label }
        .take(12)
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
private fun InfoPanel(asset: MediaAsset?) {
    if (asset == null) return
    val context = LocalContext.current
    val repository = remember { MediaActionsRepository(context) }
    var info by remember(asset.id) { mutableStateOf<AssetInfo?>(null) }
    LaunchedEffect(asset.id) {
        info = runCatching { repository.info(asset.id) }.getOrNull()
    }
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
                    val text = if (tag.source == TagSource.SYSTEM) {
                        tag.labelZh
                    } else {
                        val source = if (tag.source == TagSource.CLOUD) " · 云端" else ""
                        "${tag.labelZh} · ${(tag.confidence * 100).toInt()}%$source"
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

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
    count: Int,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp)) {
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onCancel) { Text("取消") }
            TextButton(onClick = onDelete) {
                Text("删除", color = MaterialTheme.colorScheme.error)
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
