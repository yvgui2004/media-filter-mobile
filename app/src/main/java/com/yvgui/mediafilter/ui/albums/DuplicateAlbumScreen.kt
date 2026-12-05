package com.yvgui.mediafilter.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.data.hash.HashState
import com.yvgui.mediafilter.data.repository.DuplicateGroupView
import com.yvgui.mediafilter.data.repository.DuplicateRepository
import com.yvgui.mediafilter.domain.duplicate.DuplicateGrouper
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.ui.components.FloatingBarContentPadding
import com.yvgui.mediafilter.ui.components.MediaTile
import com.yvgui.mediafilter.ui.components.SelectionController
import com.yvgui.mediafilter.ui.components.mediaDragSelect
import com.yvgui.mediafilter.ui.components.rememberMediaDragSelectState
import com.yvgui.mediafilter.ui.components.safeNavigationBarBottom
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateAlbumRoute(
    onBack: () -> Unit,
    selection: SelectionController,
    onOpenViewer: (List<MediaAsset>, Int) -> Unit,
    onDelete: (List<MediaAsset>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { DuplicateRepository(context) }
    val hashManager = remember {
        (context.applicationContext as MediaFilterApplication).hashManager
    }
    val hash by hashManager.state.collectAsStateWithLifecycle()
    val groups by produceState<List<DuplicateGroupView>?>(initialValue = null) {
        repository.groups.collect { value = it }
    }

    val imageCount = groups?.sumOf { it.assets.size } ?: 0
    val cleanup = (imageCount - (groups?.size ?: 0)).coerceAtLeast(0)
    val assetsById = remember(groups) {
        groups.orEmpty().flatMap { it.assets }.associateBy { it.id }
    }
    val gridState = rememberLazyGridState()
    val dragState = rememberMediaDragSelectState(gridState, selection, assetsById)
    val selectionMode = selection.isActive
    val cleanupAssets = remember(groups) {
        groups.orEmpty().flatMap { group -> group.assets.drop(1) }
    }
    var quickDeleteOpen by rememberSaveable { mutableStateOf(false) }
    val fontScale = LocalDensity.current.fontScale

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "重复图片",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = buildString {
                                append(groups?.size ?: 0)
                                append(" 组 · ")
                                append(formatCount(imageCount))
                                append(" 张")
                                if (cleanup > 0) {
                                    append(" · 可清理 ")
                                    append(formatCount(cleanup))
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    if (!selectionMode && cleanup > 0) {
                        if (fontScale >= 1.3f) {
                            IconButton(onClick = { quickDeleteOpen = true }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteSweep,
                                    contentDescription = "快捷删除",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        } else {
                            TextButton(
                                onClick = { quickDeleteOpen = true },
                                contentPadding = PaddingValues(horizontal = 10.dp),
                            ) {
                                Text(
                                    text = "快捷删除",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        val bottomInset = safeNavigationBarBottom()
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .mediaDragSelect(dragState),
            contentPadding = PaddingValues(
                start = 2.dp,
                end = 2.dp,
                bottom = (if (selectionMode) FloatingBarContentPadding else 24.dp) + bottomInset,
            ),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (hash.running) {
                item(key = "progress", span = { GridItemSpan(maxLineSpan) }) {
                    AnalysisBanner(hash)
                }
            }

            val list = groups
            when {
                list == null || (list.isEmpty() && hash.running) -> {
                    item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "正在分析相似图片…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    items(count = 9, key = { "skeleton-$it" }) {
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    }
                }
                list.isEmpty() -> {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        EmptyDuplicates(
                            hash = hash,
                            onAnalyze = { hashManager.start() },
                            onRetry = { hashManager.retryFailed() },
                        )
                    }
                }
                else -> {
                    list.forEach { group ->
                        val groupIndex = group.index + 1
                        item(
                            key = "group-${group.index}",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
                            GroupHeader(group = group, number = groupIndex)
                        }
                        itemsIndexed(
                            items = group.assets,
                            key = { _, asset -> asset.id },
                        ) { index, asset ->
                            MediaTile(
                                asset = asset,
                                selected = asset.id in selection.assets,
                                selectionMode = selectionMode,
                                onClick = {
                                    if (selection.isActive) {
                                        selection.toggle(asset)
                                    } else {
                                        onOpenViewer(group.assets, index)
                                    }
                                },
                                onLongClick = {
                                    if (selection.isActive) {
                                        selection.toggle(asset)
                                    } else {
                                        selection.start(asset)
                                    }
                                },
                                longPressHandledByParent = true,
                                badge = if (index == 0) "保留" else null,
                            )
                        }
                    }
                    item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "判定标准：感知哈希相似度约 87.5% 以上，每组至少 ${DuplicateGrouper.MIN_GROUP_SIZE} 张；只分析图片。快捷删除会保留每组最高清的 1 张，清理前仍建议逐组确认。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        )
                    }
                }
            }
        }
    }

    if (quickDeleteOpen) {
        val count = cleanupAssets.size
        AlertDialog(
            onDismissRequest = { quickDeleteOpen = false },
            icon = {
                Icon(
                    imageVector = Icons.Outlined.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text("快捷删除重复图片？") },
            text = {
                Text(
                    "将保留每组最高清的 1 张，删除其余 $count 张。" +
                        "会同时从手机相册删除，无法撤销。模板图可能被误判，请确认后再继续。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        quickDeleteOpen = false
                        selection.clear()
                        onDelete(cleanupAssets)
                    },
                ) {
                    Text("删除 $count 张", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { quickDeleteOpen = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun AnalysisBanner(hash: HashState) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "正在分析重复图片",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${hash.done} / ${hash.total}",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { hash.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
            )
        }
    }
}

@Composable
private fun GroupHeader(group: DuplicateGroupView, number: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "第 $number 组 · ${group.assets.size} 张",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (group.exact) "完全重复" else "高度相似",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyDuplicates(
    hash: HashState,
    onAnalyze: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(30.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (hash.total == 0) "还没有可分析的图片" else "没有发现重复图片",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (hash.total == 0) {
                "图片索引完成后会自动开始分析。"
            } else {
                "当前阈值下，没有 3 张以上高度相似的图片。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAnalyze) {
                Text(if (hash.total == 0) "重新索引" else "重新分析")
            }
            if (hash.failed > 0) {
                TextButton(onClick = onRetry) {
                    Text("重试无法分析的 ${hash.failed} 张")
                }
            }
        }
    }
}

private fun formatCount(count: Int): String =
    NumberFormat.getIntegerInstance(Locale.CHINA).format(count)
