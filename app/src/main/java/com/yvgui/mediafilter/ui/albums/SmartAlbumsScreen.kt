package com.yvgui.mediafilter.ui.albums

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.yvgui.mediafilter.data.hash.HashState
import com.yvgui.mediafilter.data.repository.DuplicateSummary
import com.yvgui.mediafilter.data.repository.ManualAlbumCard
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.tag.TaggingState
import com.yvgui.mediafilter.ui.components.FloatingBarContentPadding
import java.text.NumberFormat
import java.util.Locale

@Composable
fun SmartAlbumsRoute(
    onOpenAlbum: (AlbumDestination) -> Unit,
    onOpenManualAlbum: (Long, String) -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: SmartAlbumsViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tagging by viewModel.taggingState.collectAsStateWithLifecycle()

    SmartAlbumsScreen(
        state = state,
        tagging = tagging,
        onOpenAlbum = { album ->
            onOpenAlbum(AlbumDestination(album.name, album.filter, album.albumId))
        },
        onOpenManualAlbum = onOpenManualAlbum,
        onOpenDuplicates = onOpenDuplicates,
        onOpenSearch = onOpenSearch,
        onRename = viewModel::renameAlbum,
        onDelete = viewModel::deleteAlbum,
        onTogglePin = viewModel::setPinned,
        onCreateManual = { name ->
            viewModel.createManualAlbum(name) { id -> onOpenManualAlbum(id, name) }
        },
        onRenameManual = viewModel::renameManualAlbum,
        onDeleteManual = viewModel::deleteManualAlbum,
        onStartHash = viewModel::startHashAnalysis,
        onRetryHash = viewModel::retryHashAnalysis,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartAlbumsScreen(
    state: SmartAlbumsUiState,
    tagging: TaggingState,
    onOpenAlbum: (AlbumCard) -> Unit,
    onOpenManualAlbum: (Long, String) -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenSearch: () -> Unit,
    onRename: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onCreateManual: (String) -> Unit,
    onRenameManual: (Long, String) -> Unit,
    onDeleteManual: (Long) -> Unit,
    onStartHash: () -> Unit,
    onRetryHash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMore by rememberSaveable { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<AlbumCard?>(null) }
    var deleteTarget by remember { mutableStateOf<AlbumCard?>(null) }
    var renameManualTarget by remember { mutableStateOf<ManualAlbumCard?>(null) }
    var deleteManualTarget by remember { mutableStateOf<ManualAlbumCard?>(null) }
    var createManualOpen by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "智能相册",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "筛选与手动相册，都不会移动原文件",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Add, contentDescription = "新建智能相册")
                    }
                },
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = FloatingBarContentPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (tagging.running || tagging.paused) {
                item(key = "tagging", span = { GridItemSpan(maxLineSpan) }) {
                    TaggingHint(tagging)
                }
            }

            item(key = "system-header", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(
                    title = "系统推荐",
                    action = if (state.systemMore.isEmpty()) null else {
                        if (showMore) "收起" else "全部推荐"
                    },
                    onAction = { showMore = !showMore },
                )
            }

            val systemAlbums = if (showMore) {
                state.systemPrimary + state.systemMore
            } else {
                state.systemPrimary
            }
            items(systemAlbums, key = { it.key }) { album ->
                AlbumCardView(
                    name = album.name,
                    count = album.count,
                    covers = album.covers,
                    pinned = false,
                    onClick = { onOpenAlbum(album) },
                    onMenu = null,
                )
            }

            item(key = "defaults-header", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(title = "默认相册")
            }
            items(state.systemDefaults, key = { "default-${it.key}" }) { album ->
                AlbumCardView(
                    name = album.name,
                    count = album.count,
                    covers = album.covers,
                    pinned = false,
                    onClick = { onOpenAlbum(album) },
                    onMenu = null,
                )
            }

            item(key = "duplicate-header", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(title = "整理")
            }
            item(key = "duplicates", span = { GridItemSpan(maxLineSpan) }) {
                DuplicateCard(
                    summary = state.duplicates,
                    hash = state.hash,
                    onOpen = onOpenDuplicates,
                    onStart = onStartHash,
                    onRetry = onRetryHash,
                )
            }

            item(key = "mine-header", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(title = "我的相册")
            }

            if (state.manualAlbums.isEmpty()) {
                item(key = "manual-empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "手动相册用来收集指定照片。长按任意素材即可添加到这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            } else {
                items(state.manualAlbums, key = { "manual-${it.id}" }) { album ->
                    AlbumCardView(
                        name = album.name,
                        count = album.count,
                        covers = album.covers,
                        pinned = false,
                        onClick = { onOpenManualAlbum(album.id, album.name) },
                        onMenu = AlbumMenu(
                            onRename = { renameManualTarget = album },
                            onDelete = { deleteManualTarget = album },
                        ),
                    )
                }
            }
            item(key = "create-manual") {
                CreateCard(
                    title = "新建相册",
                    subtitle = "把照片收进自己的相册",
                    onClick = { createManualOpen = true },
                )
            }

            item(key = "saved-header", span = { GridItemSpan(maxLineSpan) }) {
                SectionHeader(title = "保存的筛选")
            }

            if (state.userAlbums.isEmpty()) {
                item(key = "saved-empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "把一次搜索保存下来，之后可以随时回来查看。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            } else {
                items(state.userAlbums, key = { it.key }) { album ->
                    AlbumCardView(
                        name = album.name,
                        count = album.count,
                        covers = album.covers,
                        pinned = album.pinned,
                        onClick = { onOpenAlbum(album) },
                        onMenu = AlbumMenu(
                            onRename = { renameTarget = album },
                            onDelete = { deleteTarget = album },
                            onTogglePin = {
                                album.albumId?.let { id -> onTogglePin(id, !album.pinned) }
                            },
                            pinned = album.pinned,
                        ),
                    )
                }
            }
            item(key = "create-saved") {
                CreateCard(
                    title = "保存筛选",
                    subtitle = "从一次搜索开始创建",
                    onClick = onOpenSearch,
                )
            }
        }
    }

    renameTarget?.let { album ->
        RenameAlbumDialog(
            title = "重命名智能相册",
            initial = album.name,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                album.albumId?.let { id -> onRename(id, name) }
                renameTarget = null
            },
        )
    }

    deleteTarget?.let { album ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除“${album.name}”？") },
            text = { Text("只删除这个智能相册，不会删除任何照片或视频。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        album.albumId?.let(onDelete)
                        deleteTarget = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }

    renameManualTarget?.let { album ->
        RenameAlbumDialog(
            title = "重命名相册",
            initial = album.name,
            onDismiss = { renameManualTarget = null },
            onConfirm = { name ->
                onRenameManual(album.id, name)
                renameManualTarget = null
            },
        )
    }

    deleteManualTarget?.let { album ->
        AlertDialog(
            onDismissRequest = { deleteManualTarget = null },
            title = { Text("删除相册“${album.name}”？") },
            text = { Text("只删除相册本身，照片仍保留在图库中。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteManual(album.id)
                        deleteManualTarget = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteManualTarget = null }) { Text("取消") }
            },
        )
    }

    if (createManualOpen) {
        RenameAlbumDialog(
            title = "新建相册",
            initial = "",
            onDismiss = { createManualOpen = false },
            onConfirm = { name ->
                onCreateManual(name)
                createManualOpen = false
            },
        )
    }
}

private data class AlbumMenu(
    val onRename: () -> Unit,
    val onDelete: () -> Unit,
    val onTogglePin: (() -> Unit)? = null,
    val pinned: Boolean = false,
)

@Composable
private fun SectionHeader(
    title: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(action, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun TaggingHint(tagging: TaggingState) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (tagging.paused) {
                    "本地识别已暂停，分类数量会在继续后更新"
                } else {
                    "本地识别中，分类数量会继续更新"
                },
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun DuplicateCard(
    summary: DuplicateSummary?,
    hash: HashState,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onRetry: () -> Unit,
) {
    val analyzing = hash.running
    val subtitle = when {
        hash.running -> "分析中 ${(hash.progress * 100).toInt()}% · ${hash.done}/${hash.total}"
        hash.total == 0 -> "图片索引完成后自动分析"
        hash.pending > 0 -> "待分析 ${hash.pending} 张"
        summary == null -> "正在整理…"
        summary.groups == 0 -> "没有发现重复图片"
        else -> "${summary.groups} 组 · ${summary.images} 张 · 可清理 ${summary.cleanupCount}"
    }

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row {
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .height(124.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (summary?.covers.isNullOrEmpty()) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp),
                    )
                } else {
                    AlbumCover(
                        covers = summary.covers,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                Text(
                    text = "重复图片",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hash.failed > 0) {
                    Text(
                        text = "${hash.failed} 张无法分析",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                if (analyzing) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { hash.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                } else if (hash.pending > 0) {
                    TextButton(
                        onClick = onStart,
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Text("开始分析")
                    }
                } else if (hash.failed > 0) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 0.dp),
                    ) {
                        Text("重试无法分析的图片")
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumCardView(
    name: String,
    count: Int,
    covers: List<MediaAsset>,
    pinned: Boolean,
    onClick: () -> Unit,
    onMenu: AlbumMenu?,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)

    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            AlbumCover(
                covers = covers,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.35f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatCount(count)} 项",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (pinned) {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = "已置顶",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (onMenu != null) {
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "更多操作",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            onMenu.onTogglePin?.let { toggle ->
                                DropdownMenuItem(
                                    text = { Text(if (onMenu.pinned) "取消置顶" else "置顶") },
                                    onClick = {
                                        menuOpen = false
                                        toggle()
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.PushPin,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("重命名") },
                                onClick = {
                                    menuOpen = false
                                    onMenu.onRename()
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text("删除", color = MaterialTheme.colorScheme.error)
                                },
                                onClick = {
                                    menuOpen = false
                                    onMenu.onDelete()
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumCover(
    covers: List<MediaAsset>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (covers.isEmpty()) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(28.dp),
            )
        } else {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                CoverColumn(
                    first = covers.getOrNull(0),
                    second = covers.getOrNull(1),
                    modifier = Modifier.weight(1f),
                )
                CoverColumn(
                    first = covers.getOrNull(2),
                    second = covers.getOrNull(3),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CoverColumn(
    first: MediaAsset?,
    second: MediaAsset?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        CoverCell(first, Modifier.weight(1f))
        CoverCell(second, Modifier.weight(1f))
    }
}

@Composable
private fun CoverCell(asset: MediaAsset?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        if (asset != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(asset.uri)
                    .crossfade(100)
                    .memoryCacheKey("${asset.id}-${asset.dateModifiedMs}")
                    .diskCacheKey("${asset.id}-${asset.dateModifiedMs}")
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun CreateCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.35f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun formatCount(count: Int): String =
    NumberFormat.getIntegerInstance(Locale.CHINA).format(count)

@Composable
private fun RenameAlbumDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("相册名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
