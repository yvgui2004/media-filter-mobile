package com.yvgui.mediafilter.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yvgui.mediafilter.domain.search.SearchFilter
import com.yvgui.mediafilter.domain.search.TagMode
import com.yvgui.mediafilter.domain.search.TypeFilter
import com.yvgui.mediafilter.domain.tag.TagVocabulary
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.ui.components.MediaGrid
import com.yvgui.mediafilter.ui.components.MediaSort
import com.yvgui.mediafilter.ui.components.MediaSortButton
import com.yvgui.mediafilter.ui.components.SelectionController
import com.yvgui.mediafilter.ui.components.rememberMediaSections
import java.text.NumberFormat
import java.util.Locale

@Composable
fun SearchRoute(
    onBack: () -> Unit,
    onSaved: (SavedAlbum) -> Unit,
    selection: SelectionController,
    onOpenViewer: (List<MediaAsset>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: SearchViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val close = {
        viewModel.reset()
        selection.clear()
        onBack()
    }
    BackHandler {
        if (selection.isActive) selection.clear() else close()
    }

    SearchScreen(
        state = state,
        suggestedName = viewModel.suggestedName(),
        onBack = close,
        onQueryChange = viewModel::onQueryChange,
        onCommitQuery = viewModel::commitQuery,
        onSelectRecent = viewModel::selectRecent,
        onClearRecent = viewModel::clearRecent,
        onClearFilters = viewModel::clearFilters,
        onClearTags = viewModel::clearTags,
        onClearQuery = viewModel::clearQuery,
        onToggleTag = viewModel::toggleTag,
        onToggleTagMode = viewModel::toggleTagMode,
        onSetType = viewModel::setType,
        onToggleScreenshots = viewModel::toggleScreenshots,
        onToggleRecordings = viewModel::toggleScreenRecordings,
        onSaveAlbum = { name ->
            viewModel.saveAlbum(name) { saved ->
                viewModel.reset()
                selection.clear()
                onSaved(saved)
            }
        },
        selection = selection,
        onOpenViewer = onOpenViewer,
        modifier = modifier,
    )
}

@Composable
private fun SearchScreen(
    state: SearchUiState,
    suggestedName: String,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onCommitQuery: () -> Unit,
    onSelectRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onClearFilters: () -> Unit,
    onClearTags: () -> Unit,
    onClearQuery: () -> Unit,
    onToggleTag: (String) -> Unit,
    onToggleTagMode: () -> Unit,
    onSetType: (TypeFilter) -> Unit,
    onToggleScreenshots: () -> Unit,
    onToggleRecordings: () -> Unit,
    onSaveAlbum: (String) -> Unit,
    selection: SelectionController,
    onOpenViewer: (List<MediaAsset>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var showSaveDialog by remember { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(MediaSort.TAKEN) }
    val sections = rememberMediaSections(state.results, sort)

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    // The selection bar sits at the bottom; get the keyboard out of its way.
    LaunchedEffect(selection.isActive) {
        if (selection.isActive) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SearchTopBar(
                query = state.query,
                focusRequester = focusRequester,
                onQueryChange = onQueryChange,
                onCommitQuery = onCommitQuery,
                onBack = onBack,
            )
        },
    ) { padding ->
        MediaGrid(
            sections = sections,
            sort = sort,
            selection = selection,
            onOpenViewer = onOpenViewer,
            modifier = Modifier
                .padding(padding)
                .navigationBarsPadding(),
            normalBottomPadding = 28.dp,
            leading = {
                SearchHeader(
                    state = state,
                    onSelectRecent = onSelectRecent,
                    onClearRecent = onClearRecent,
                    onClearFilters = onClearFilters,
                    onClearTags = {
                        keyboard?.hide()
                        onClearTags()
                    },
                    onToggleTag = { id ->
                        keyboard?.hide()
                        onToggleTag(id)
                    },
                    onToggleTagMode = {
                        keyboard?.hide()
                        onToggleTagMode()
                    },
                    onSetType = { type ->
                        keyboard?.hide()
                        onSetType(type)
                    },
                    onToggleScreenshots = {
                        keyboard?.hide()
                        onToggleScreenshots()
                    },
                    onToggleRecordings = {
                        keyboard?.hide()
                        onToggleRecordings()
                    },
                    onSave = {
                        keyboard?.hide()
                        showSaveDialog = true
                    },
                    sort = sort,
                    onSortChange = { sort = it },
                )
            },
            empty = if (!state.isDiscovery && state.results != null && !state.pending) {
                {
                    NoResults(
                        filter = state.filter,
                        onClearFilters = onClearFilters,
                        onClearQuery = {
                            onClearQuery()
                            focusRequester.requestFocus()
                            keyboard?.show()
                        },
                    )
                }
            } else {
                null
            },
            footer = { PrivacyFooter() },
        )
    }

    if (showSaveDialog) {
        SaveAlbumDialog(
            defaultName = suggestedName,
            onDismiss = { showSaveDialog = false },
            onConfirm = { name ->
                showSaveDialog = false
                onSaveAlbum(name)
            },
        )
    }
}

@Composable
private fun SearchTopBar(
    query: String,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onCommitQuery: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "搜索文件名或标签",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = onQueryChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onCommitQuery() }),
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { onQueryChange("") },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "清空搜索词",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                TextButton(onClick = onBack) {
                    Text("取消")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchHeader(
    state: SearchUiState,
    onSelectRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    onClearFilters: () -> Unit,
    onClearTags: () -> Unit,
    onToggleTag: (String) -> Unit,
    onToggleTagMode: () -> Unit,
    onSetType: (TypeFilter) -> Unit,
    onToggleScreenshots: () -> Unit,
    onToggleRecordings: () -> Unit,
    onSave: () -> Unit,
    sort: MediaSort,
    onSortChange: (MediaSort) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (state.isDiscovery && state.recent.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            SectionHeader(
                title = "最近搜索",
                action = "清空",
                onAction = onClearRecent,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                state.recent.forEach { term ->
                    SuggestionChip(
                        onClick = { onSelectRecent(term) },
                        label = {
                            Text(
                                text = term,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
            }
        }

        if (state.filter.query.isBlank()) {
            Spacer(Modifier.height(12.dp))
            SectionHeader(
                title = "按内容",
                action = if (state.filter.tags.isEmpty()) null else "清除",
                onAction = onClearTags,
            )
            TagGrid(
                tags = state.tags,
                selected = state.filter.tags,
                onToggle = onToggleTag,
            )
        }

        Spacer(Modifier.height(10.dp))
        FilterRow(
            filter = state.filter,
            onSetType = onSetType,
            onToggleScreenshots = onToggleScreenshots,
            onToggleRecordings = onToggleRecordings,
            onToggleTagMode = onToggleTagMode,
        )

        if (state.pending) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }

        if (!state.isDiscovery) {
            ResultHeader(
                count = state.count,
                filter = state.filter,
                onSave = onSave,
                sort = sort,
                onSortChange = onSortChange,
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
            .padding(bottom = 4.dp),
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
private fun TagGrid(
    tags: List<TagCard>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
) {
    if (tags.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.chunked(4).forEach { rowTags ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowTags.forEach { tag ->
                    TagTile(
                        tag = tag,
                        selected = tag.id in selected,
                        onClick = { onToggle(tag.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(4 - rowTags.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TagTile(
    tag: TagCard,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 92.dp),
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = tagIcon(tag.id),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = tag.label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatCount(tag.count),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FilterRow(
    filter: SearchFilter,
    onSetType: (TypeFilter) -> Unit,
    onToggleScreenshots: () -> Unit,
    onToggleRecordings: () -> Unit,
    onToggleTagMode: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = filter.type == TypeFilter.IMAGE,
            onClick = { onSetType(TypeFilter.IMAGE) },
            label = { Text("照片") },
            leadingIcon = checkIcon(filter.type == TypeFilter.IMAGE),
        )
        FilterChip(
            selected = filter.type == TypeFilter.VIDEO,
            onClick = { onSetType(TypeFilter.VIDEO) },
            label = { Text("视频") },
            leadingIcon = checkIcon(filter.type == TypeFilter.VIDEO),
        )
        FilterChip(
            selected = filter.screenshotsOnly,
            onClick = onToggleScreenshots,
            label = { Text("截屏") },
            leadingIcon = if (filter.screenshotsOnly) checkIcon(true) else {
                { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(16.dp)) }
            },
        )
        FilterChip(
            selected = filter.screenRecordingsOnly,
            onClick = onToggleRecordings,
            label = { Text("录屏") },
            leadingIcon = if (filter.screenRecordingsOnly) checkIcon(true) else {
                { Icon(Icons.Outlined.Videocam, null, Modifier.size(16.dp)) }
            },
        )
        if (filter.tags.size > 1) {
            FilterChip(
                selected = filter.tagMode == TagMode.ALL,
                onClick = onToggleTagMode,
                label = { Text(if (filter.tagMode == TagMode.ALL) "标签：全部" else "标签：任一") },
                leadingIcon = checkIcon(filter.tagMode == TagMode.ALL),
            )
        }
    }
}

private fun checkIcon(selected: Boolean): (@Composable () -> Unit)? = if (selected) {
    {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
    }
} else {
    null
}

@Composable
private fun ResultHeader(
    count: Int?,
    filter: SearchFilter,
    onSave: () -> Unit,
    sort: MediaSort,
    onSortChange: (MediaSort) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (count == null) "正在查找…" else "找到 ${formatCount(count)} 项",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val summary = filterSummary(filter)
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        MediaSortButton(sort = sort, onSortChange = onSortChange)
        if ((count ?: 0) > 0) {
            if (LocalDensity.current.fontScale >= 1.3f) {
                IconButton(onClick = onSave) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkAdd,
                        contentDescription = "保存为智能相册",
                    )
                }
            } else {
                TextButton(onClick = onSave) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("保存为智能相册")
                }
            }
        }
    }
}

@Composable
private fun NoResults(
    filter: SearchFilter,
    onClearFilters: () -> Unit,
    onClearQuery: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.SearchOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "没有找到相关素材",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val summary = filterSummary(filter)
        if (summary.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onClearFilters) {
                Text("清除筛选")
            }
            if (filter.query.isNotBlank()) {
                TextButton(onClick = onClearQuery) {
                    Text("换个关键词")
                }
            }
        }
    }
}

@Composable
private fun PrivacyFooter() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = "搜索只在本机进行，原图不会上传",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SaveAlbumDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(defaultName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("保存为智能相册") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("相册名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "保存的是当前搜索条件，不会移动原文件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

private fun filterSummary(filter: SearchFilter): String = buildList {
    if (filter.query.isNotBlank()) add("“${filter.query}”")
    if (filter.tags.isNotEmpty()) {
        val labels = filter.tags.map { id ->
            TagVocabulary.BUILT_IN_TAGS.firstOrNull { it.id == id }?.labelZh ?: id
        }.sorted()
        add(labels.joinToString(if (filter.tagMode == TagMode.ALL) " 且 " else " 或 "))
    }
    when (filter.type) {
        TypeFilter.ALL -> Unit
        TypeFilter.IMAGE -> add("照片")
        TypeFilter.VIDEO -> add("视频")
    }
    if (filter.screenshotsOnly) add("截屏")
    if (filter.screenRecordingsOnly) add("录屏")
}.joinToString(" · ")

private fun tagIcon(id: String): ImageVector = when (id) {
    "person" -> Icons.Outlined.Person
    "screen" -> Icons.Outlined.Tv
    "computer" -> Icons.Outlined.Laptop
    "phone" -> Icons.Outlined.Smartphone
    "food" -> Icons.Outlined.Restaurant
    "cat", "dog" -> Icons.Outlined.Pets
    "car" -> Icons.Outlined.DirectionsCar
    else -> Icons.AutoMirrored.Outlined.Label
}

private fun formatCount(count: Int): String =
    NumberFormat.getIntegerInstance(Locale.CHINA).format(count)
