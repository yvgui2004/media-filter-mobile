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
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.yvgui.mediafilter.data.repository.ManualAlbumRepository
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.ui.components.MediaGrid
import com.yvgui.mediafilter.ui.components.MediaSort
import com.yvgui.mediafilter.ui.components.MediaSortButton
import com.yvgui.mediafilter.ui.components.SelectionController
import com.yvgui.mediafilter.ui.components.rememberMediaSections
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualAlbumDetailRoute(
    albumId: Long,
    fallbackTitle: String,
    onBack: () -> Unit,
    selection: SelectionController,
    onOpenViewer: (List<MediaAsset>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { ManualAlbumRepository(context) }
    val name by remember(albumId) {
        repository.albumName(albumId).map { it ?: fallbackTitle }
    }.collectAsState(initial = fallbackTitle)
    val assets by remember(albumId) {
        repository.assets(albumId).map<List<MediaAsset>, List<MediaAsset>?> { it }
    }.collectAsState(initial = null)
    var sort by rememberSaveable { mutableStateOf(MediaSort.TAKEN) }
    val sections = rememberMediaSections(assets, sort)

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
                            text = name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${assets?.size ?: 0} 项 · 手动相册",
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
            normalBottomPadding = 24.dp,
            empty = { EmptyManualAlbum() },
        )
    }
}

@Composable
private fun EmptyManualAlbum() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "相册还是空的",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "在图库里长按照片，选择“相册”即可添加进来。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
