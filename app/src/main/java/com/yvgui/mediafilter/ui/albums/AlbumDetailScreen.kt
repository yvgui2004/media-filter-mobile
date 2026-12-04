package com.yvgui.mediafilter.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yvgui.mediafilter.data.search.SearchRepository
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.search.SearchFilter
import com.yvgui.mediafilter.ui.components.MediaGrid
import com.yvgui.mediafilter.ui.components.MediaSort
import com.yvgui.mediafilter.ui.components.MediaSortButton
import com.yvgui.mediafilter.ui.components.SelectionController
import com.yvgui.mediafilter.ui.components.rememberMediaSections

data class AlbumDestination(
    val title: String,
    val filter: SearchFilter,
    val albumId: Long? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailRoute(
    destination: AlbumDestination,
    notice: String?,
    onNoticeShown: () -> Unit,
    onBack: () -> Unit,
    selection: SelectionController,
    onOpenViewer: (List<MediaAsset>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { SearchRepository(context) }
    val results by remember(destination.filter) {
        repository.search(destination.filter)
    }.collectAsStateWithLifecycle(initialValue = null)
    val count by remember(destination.filter) {
        repository.count(destination.filter)
    }.collectAsStateWithLifecycle(initialValue = null)
    var sort by rememberSaveable { mutableStateOf(MediaSort.TAKEN) }
    val sections = rememberMediaSections(results, sort)

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        if (notice != null) {
            snackbarHostState.showSnackbar(notice)
            onNoticeShown()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                            text = destination.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = count?.let { "$it 项 · 仅本机" } ?: "正在读取…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    MediaSortButton(sort = sort, onSortChange = { sort = it })
                },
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
            empty = { EmptyAlbum() },
        )
    }
}

@Composable
private fun EmptyAlbum() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "这个相册里还没有素材",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "换一个筛选条件，或等本地识别完成后再看看。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
