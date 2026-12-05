package com.yvgui.mediafilter.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yvgui.mediafilter.MediaFilterApplication
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.ui.albums.AlbumDestination
import com.yvgui.mediafilter.ui.albums.AlbumDetailRoute
import com.yvgui.mediafilter.ui.albums.DuplicateAlbumRoute
import com.yvgui.mediafilter.ui.albums.ManualAlbumDetailRoute
import com.yvgui.mediafilter.ui.albums.SmartAlbumsRoute
import com.yvgui.mediafilter.ui.components.AlbumNameIsland
import com.yvgui.mediafilter.ui.components.FloatingBarController
import com.yvgui.mediafilter.ui.components.FloatingNavIsland
import com.yvgui.mediafilter.ui.components.GlassTone
import com.yvgui.mediafilter.ui.components.LocalFloatingBarController
import com.yvgui.mediafilter.ui.components.LocalViewerReturnTarget
import com.yvgui.mediafilter.ui.components.ViewerReturnTarget
import com.yvgui.mediafilter.ui.components.SelectionBar
import com.yvgui.mediafilter.ui.components.SelectionController
import com.yvgui.mediafilter.ui.components.SelectionIslandOverlay
import com.yvgui.mediafilter.ui.components.SelectionPanelState
import com.yvgui.mediafilter.ui.components.SelectionPanelType
import com.yvgui.mediafilter.ui.components.floatingEnter
import com.yvgui.mediafilter.ui.components.floatingExit
import com.yvgui.mediafilter.ui.components.rememberSelectionController
import com.yvgui.mediafilter.data.repository.ManualAlbumRepository
import com.yvgui.mediafilter.data.repository.MediaActionsRepository
import com.yvgui.mediafilter.ui.gallery.GalleryRoute
import com.yvgui.mediafilter.ui.search.SearchRoute
import com.yvgui.mediafilter.ui.settings.CloudSettingsRoute
import com.yvgui.mediafilter.ui.tasks.CloudFailureSheet
import com.yvgui.mediafilter.ui.tasks.LocalFailureSheet
import com.yvgui.mediafilter.ui.tasks.OcrFailureSheet
import com.yvgui.mediafilter.ui.tasks.TaskCenterRoute
import com.yvgui.mediafilter.ui.viewer.MediaViewerScreen
import com.yvgui.mediafilter.ui.viewer.ViewerRequest
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.launch

private sealed interface Overlay {
    data object Search : Overlay
    data class SavedFilter(val destination: AlbumDestination) : Overlay
    data class Manual(val albumId: Long, val title: String) : Overlay
    data object Duplicates : Overlay
    data object Settings : Overlay
}

@Composable
fun MediaFilterApp(startPage: Int = 0, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext as MediaFilterApplication
    val processingManager = app.processingManager
    val scope = rememberCoroutineScope()
    val manualRepository = remember { ManualAlbumRepository(context) }
    val actionsRepository = remember { MediaActionsRepository(context) }
    val selection = rememberSelectionController()
    val floatingBarController = remember { FloatingBarController() }
    val viewerReturnTarget = remember { ViewerReturnTarget() }
    val stateHolder = rememberSaveableStateHolder()
    val snackbarHostState = remember { SnackbarHostState() }
    val hazeState = remember { HazeState() }
    val manualAlbums by manualRepository.albums.collectAsStateWithLifecycle(emptyList())
    val cloudBatches by app.cloudUploadManager.batches.collectAsStateWithLifecycle(emptyList())

    var overlay by remember { mutableStateOf<Overlay?>(null) }
    var viewer by remember { mutableStateOf<ViewerRequest?>(null) }
    // Kept after `viewer` clears so the close transition still has content to animate out.
    var lastViewer by remember { mutableStateOf<ViewerRequest?>(null) }
    var albumNotice by remember { mutableStateOf<String?>(null) }
    var createAlbumOpen by remember { mutableStateOf(false) }
    var openCreatedAlbum by remember { mutableStateOf(false) }
    var albumTarget by remember { mutableStateOf<List<MediaAsset>>(emptyList()) }
    var panel by remember { mutableStateOf<SelectionPanelState?>(null) }
    var pendingDelete by remember { mutableStateOf<List<MediaAsset>>(emptyList()) }
    var showLocalFailures by remember { mutableStateOf(false) }
    var showOcrFailures by remember { mutableStateOf(false) }
    var cloudFailureBatchId by remember { mutableStateOf<Long?>(null) }
    var pendingAssetDelete by remember { mutableStateOf<List<MediaAsset>>(emptyList()) }

    // Android 12+ lets the user make this app a media manager, which skips the system
    // delete-consent dialog. Re-check on every resume because the grant can be revoked.
    val manageAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var canManageMedia by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                MediaStore.canManageMedia(context),
        )
    }
    val appLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(appLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canManageMedia = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    MediaStore.canManageMedia(context)
            }
        }
        appLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val pagerState = rememberPagerState(
        initialPage = startPage.coerceIn(0, 2),
        pageCount = { 3 },
    )
    val floatingBarVisible =
        viewer == null && (selection.isActive || overlay == null)

    val deleteLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val pending = pendingDelete
        pendingDelete = emptyList()
        if (pending.isEmpty()) return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                actionsRepository.markDeleted(pending.map { it.id })
                selection.clear()
                snackbarHostState.showSnackbar("已删除 ${pending.size} 项")
            }
        } else {
            scope.launch { snackbarHostState.showSnackbar("已取消删除") }
        }
    }

    fun openViewer(assets: List<MediaAsset>, index: Int) {
        if (assets.isEmpty()) return
        selection.clear()
        panel = null
        viewerReturnTarget.clear()
        val request = ViewerRequest(assets, index)
        lastViewer = request
        viewer = request
    }

    fun closeViewer(viewed: MediaAsset? = null) {
        val opened = viewer
        panel = null
        viewer = null
        // Bring the grid that opened the viewer back to the media the viewer ended on.
        // Closing on the same media keeps the grid exactly where the user left it.
        val openedAsset = opened?.assets?.getOrNull(opened.index)
        if (viewed != null && opened != null && openedAsset?.id != viewed.id) {
            viewerReturnTarget.consume()?.invoke(viewed.id)
        } else {
            viewerReturnTarget.clear()
        }
    }

    fun handleEnqueued(taskId: Long, accepted: Int, rejected: Int) {
        selection.clear()
        ensureNotificationPermission()
        scope.launch {
            val message = if (rejected > 0) {
                "已加入 $accepted 项，跳过 $rejected 项"
            } else {
                "已加入任务：$accepted 项"
            }
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "查看",
                withDismissAction = false,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                if (viewer != null) closeViewer()
                // Batch processing can start from an album or search overlay; leave it
                // first so the task page is actually visible.
                overlay = null
                pagerState.animateScrollToPage(2)
            }
        }
    }

    fun shareAssets(assets: List<MediaAsset>) {
        if (assets.isEmpty()) return
        val uris = ArrayList(assets.map { Uri.parse(it.uri) })
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }.apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(
                context.contentResolver,
                assets.first().displayName,
                uris.first(),
            ).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "分享"))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("没有可用的分享应用") }
        }
    }

    fun openWithSystem(assets: List<MediaAsset>) {
        val asset = assets.firstOrNull() ?: return
        val fallback = if (asset.type == MediaType.VIDEO) "video/*" else "image/*"
        val target = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(asset.uri), asset.mimeType.ifBlank { fallback })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Always show the system's app chooser, even when a default handler is set.
        val chooser = Intent.createChooser(target, "选择应用打开").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(chooser)
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("没有可以打开这类文件的应用") }
        }
    }

    fun deleteAssets(assets: List<MediaAsset>) {
        if (assets.isEmpty()) return
        val uris = assets.map { Uri.parse(it.uri) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingDelete = assets
            runCatching {
                val request = MediaStore.createDeleteRequest(context.contentResolver, uris)
                deleteLauncher.launch(
                    IntentSenderRequest.Builder(request.intentSender).build(),
                )
            }.onFailure {
                pendingDelete = emptyList()
                scope.launch { snackbarHostState.showSnackbar("无法发起删除请求") }
            }
        } else {
            scope.launch {
                uris.forEach { uri ->
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
                actionsRepository.markDeleted(assets.map { it.id })
                selection.clear()
                snackbarHostState.showSnackbar("已删除 ${assets.size} 项")
            }
        }
    }

    fun requestManageMedia() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA))
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("无法打开系统设置") }
        }
    }

    fun addToAlbum(assets: List<MediaAsset>, albumId: Long, albumName: String) {
        if (assets.isEmpty()) return
        val ids = assets.map { it.id }
        scope.launch {
            manualRepository.addAssets(albumId, ids)
            selection.clear()
            snackbarHostState.showSnackbar("已添加到「$albumName」")
        }
    }

    fun createAlbumAndAdd(name: String) {
        val targets = albumTarget
        val openAfterCreate = openCreatedAlbum && targets.isEmpty()
        scope.launch {
            val id = manualRepository.create(name)
            if (targets.isNotEmpty()) {
                manualRepository.addAssets(id, targets.map { it.id })
            }
            albumTarget = emptyList()
            openCreatedAlbum = false
            selection.clear()
            if (openAfterCreate) {
                overlay = Overlay.Manual(id, name)
            } else {
                snackbarHostState.showSnackbar(
                    if (targets.isEmpty()) {
                        "已创建「$name」"
                    } else {
                        "已创建「$name」并添加 ${targets.size} 项"
                    },
                )
            }
        }
    }

    PagerBackHandler(
        enabled = viewer == null && overlay == null && !selection.isActive,
        pagerState = pagerState,
        onBack = { scope.launch { pagerState.animateScrollToPage(0) } },
    )
    BackHandler(enabled = overlay != null) {
        if (selection.isActive) selection.clear() else overlay = null
    }
    BackHandler(enabled = viewer == null && showLocalFailures) { showLocalFailures = false }
    BackHandler(enabled = viewer == null && showOcrFailures) { showOcrFailures = false }
    BackHandler(enabled = viewer == null && cloudFailureBatchId != null) {
        cloudFailureBatchId = null
    }
    BackHandler(enabled = viewer != null) { closeViewer() }
    BackHandler(enabled = selection.isActive) { selection.clear() }
    // Registered last so Back retracts an open secondary island before it leaves selection.
    BackHandler(enabled = panel != null) { panel = null }

    // Leaving selection (back or deselecting the last tile) also drops any open panel.
    LaunchedEffect(selection.isActive) {
        if (!selection.isActive) panel = null
    }

    CompositionLocalProvider(
        LocalFloatingBarController provides floatingBarController,
        LocalViewerReturnTarget provides viewerReturnTarget,
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    snackbarHostState,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = if (floatingBarVisible) 96.dp else 0.dp),
                ) { data ->
                    AppSnackbar(data)
                }
            },
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                Box(modifier = Modifier.fillMaxSize().haze(hazeState)) {
                    AnimatedContent(
                        targetState = overlay,
                        transitionSpec = {
                            if (targetState != null) {
                                // Push: the new page slides in from the right while the
                                // page underneath fades away.
                                (
                                    slideInHorizontally(
                                        animationSpec = tween(300, easing = FastOutSlowInEasing),
                                    ) { it / 8 } + fadeIn(tween(200))
                                    ).togetherWith(fadeOut(tween(120)))
                            } else {
                                // Pop: the page leaves to the right and the pager fades in.
                                fadeIn(tween(240)).togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = tween(240, easing = FastOutLinearInEasing),
                                    ) { it / 8 } + fadeOut(tween(200)),
                                )
                            }
                        },
                        label = "overlay",
                    ) { current ->
                        if (current != null) {
                            val key = when (current) {
                                Overlay.Search -> "overlay-search"
                                is Overlay.SavedFilter ->
                                    "overlay-saved-${current.destination.albumId}-${current.destination.title}"
                                is Overlay.Manual -> "overlay-manual-${current.albumId}"
                                Overlay.Duplicates -> "overlay-duplicates"
                                Overlay.Settings -> "overlay-settings"
                            }
                            stateHolder.SaveableStateProvider(key) {
                                when (current) {
                                    Overlay.Search -> SearchRoute(
                                        onBack = {
                                            selection.clear()
                                            overlay = null
                                        },
                                        onSaved = { saved ->
                                            overlay = Overlay.SavedFilter(
                                                AlbumDestination(saved.name, saved.filter, saved.id),
                                            )
                                            albumNotice = "已保存为智能相册"
                                        },
                                        selection = selection,
                                        onOpenViewer = ::openViewer,
                                    )
                                    is Overlay.SavedFilter -> AlbumDetailRoute(
                                        destination = current.destination,
                                        notice = albumNotice,
                                        onNoticeShown = { albumNotice = null },
                                        onBack = {
                                            selection.clear()
                                            overlay = null
                                        },
                                        selection = selection,
                                        onOpenViewer = ::openViewer,
                                    )
                                    is Overlay.Manual -> ManualAlbumDetailRoute(
                                        albumId = current.albumId,
                                        fallbackTitle = current.title,
                                        onBack = {
                                            selection.clear()
                                            overlay = null
                                        },
                                        selection = selection,
                                        onOpenViewer = ::openViewer,
                                    )
                                    Overlay.Duplicates -> DuplicateAlbumRoute(
                                        onBack = {
                                            selection.clear()
                                            overlay = null
                                        },
                                        selection = selection,
                                        onOpenViewer = ::openViewer,
                                        onDelete = { assets -> deleteAssets(assets) },
                                    )
                                    Overlay.Settings -> CloudSettingsRoute(
                                        onBack = { overlay = null },
                                    )
                                }
                            }
                        } else {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                userScrollEnabled = !selection.isActive && !showLocalFailures &&
                                    !showOcrFailures && cloudFailureBatchId == null,
                                beyondViewportPageCount = 1,
                            ) { page ->
                                stateHolder.SaveableStateProvider("page-$page") {
                                    when (page) {
                                        0 -> GalleryRoute(
                                            onOpenSearch = {
                                                selection.clear()
                                                overlay = Overlay.Search
                                            },
                                            onOpenSettings = {
                                                selection.clear()
                                                overlay = Overlay.Settings
                                            },
                                            selection = selection,
                                            onOpenViewer = ::openViewer,
                                            onShowFailures = {
                                                selection.clear()
                                                showLocalFailures = true
                                            },
                                        )
                                        1 -> SmartAlbumsRoute(
                                            onOpenAlbum = { destination ->
                                                selection.clear()
                                                overlay = Overlay.SavedFilter(destination)
                                            },
                                            onOpenManualAlbum = { id, title ->
                                                selection.clear()
                                                overlay = Overlay.Manual(id, title)
                                            },
                                            onOpenDuplicates = {
                                                selection.clear()
                                                overlay = Overlay.Duplicates
                                            },
                                            onOpenSearch = {
                                                selection.clear()
                                                overlay = Overlay.Search
                                            },
                                            onRequestCreateManual = {
                                                selection.clear()
                                                albumTarget = emptyList()
                                                openCreatedAlbum = true
                                                createAlbumOpen = true
                                            },
                                        )
                                        else -> TaskCenterRoute(
                                            onOpenSettings = {
                                                selection.clear()
                                                overlay = Overlay.Settings
                                            },
                                            onGoGallery = {
                                                scope.launch { pagerState.animateScrollToPage(0) }
                                            },
                                            onDeleteAssets = { assets -> deleteAssets(assets) },
                                            onShowLocalFailures = { showLocalFailures = true },
                                            onShowCloudFailures = { cloudFailureBatchId = it },
                                            onShowOcrFailures = { showOcrFailures = true },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (viewer == null) {
                    FloatingBarsHost(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter),
                        // The tab island belongs to the three root pages; album and search
                        // overlays only show the multi-select bar after a long press.
                        islandVisible = overlay == null,
                        selection = selection,
                        pagerState = pagerState,
                        hazeState = hazeState,
                        onSelect = { index ->
                            scope.launch { pagerState.animateScrollToPage(index) }
                        },
                        onBatch = {
                            panel = SelectionPanelState(
                                type = SelectionPanelType.COMPRESS,
                                sourceIndex = 0,
                                count = selection.count,
                                assets = selection.selected.toList(),
                            )
                        },
                        onOpenWith = { openWithSystem(selection.selected) },
                        onAddToAlbum = {
                            panel = SelectionPanelState(
                                type = SelectionPanelType.ALBUM,
                                sourceIndex = 1,
                                count = selection.count,
                            )
                        },
                        onInfo = {
                            panel = SelectionPanelState(
                                type = SelectionPanelType.INFO,
                                sourceIndex = 2,
                                asset = selection.selected.firstOrNull(),
                                count = 1,
                            )
                        },
                        onDelete = {
                            panel = SelectionPanelState(
                                type = SelectionPanelType.DELETE,
                                sourceIndex = 3,
                                count = selection.count,
                                assets = selection.selected.toList(),
                            )
                        },
                        onShare = { shareAssets(selection.selected) },
                    )
                }
                if (viewer == null) {
                    SelectionIslandOverlay(
                        panel = panel,
                        albums = manualAlbums,
                        processingManager = processingManager,
                        ocrManager = app.ocrManager,
                        manageAvailable = manageAvailable,
                        canManageMedia = canManageMedia,
                        onDismissPanel = { panel = null },
                        onEnqueued = { taskId, accepted, rejected ->
                            handleEnqueued(taskId, accepted, rejected)
                        },
                        onPickAlbum = { id ->
                            addToAlbum(
                                selection.selected.toList(),
                                id,
                                manualAlbums.firstOrNull { it.id == id }?.name ?: "相册",
                            )
                        },
                        onCreateAlbum = {
                            albumTarget = selection.selected.toList()
                            openCreatedAlbum = false
                            createAlbumOpen = true
                        },
                        onRequestManageMedia = { requestManageMedia() },
                        onDeleteDirect = { assets -> deleteAssets(assets) },
                        onDeleteViaSystem = { assets -> deleteAssets(assets) },
                        hazeState = hazeState,
                        tone = if (isSystemInDarkTheme()) GlassTone.Dark else GlassTone.Light,
                    )
                }

                if (showLocalFailures) {
                    LocalFailureSheet(
                        tagging = app.taggingManager,
                        onRetryAll = {
                            app.taggingManager.retryFailed()
                            scope.launch {
                                snackbarHostState.showSnackbar("已重新排队本机识别的失败项")
                            }
                        },
                        onRetry = { assetId -> app.taggingManager.retryFailedAsset(assetId) },
                        onDelete = { asset -> pendingAssetDelete = listOf(asset.toDomain()) },
                        onOpen = { assets, index ->
                            openViewer(assets.map { it.toDomain() }, index)
                        },
                        onDismiss = { showLocalFailures = false },
                    )
                }
                if (showOcrFailures) {
                    OcrFailureSheet(
                        ocr = app.ocrManager,
                        onRetryAll = {
                            app.ocrManager.retryFailed()
                            scope.launch { snackbarHostState.showSnackbar("已重新排队文字识别的失败项") }
                        },
                        onRetry = { assetId -> app.ocrManager.retryFailedAsset(assetId) },
                        onDelete = { asset -> pendingAssetDelete = listOf(asset.toDomain()) },
                        onOpen = { assets, index ->
                            openViewer(assets.map { it.toDomain() }, index)
                        },
                        onDismiss = { showOcrFailures = false },
                    )
                }
                cloudFailureBatchId?.let { batchId ->
                    CloudFailureSheet(
                        batchId = batchId,
                        cloud = app.cloudUploadManager,
                        batchError = cloudBatches.firstOrNull { it.id == batchId }?.lastError,
                        onRetryAll = {
                            app.cloudUploadManager.retryFailed(batchId)
                            scope.launch { snackbarHostState.showSnackbar("只重试失败项") }
                        },
                        onRetry = { assetId ->
                            app.cloudUploadManager.retryFailedItem(batchId, assetId)
                        },
                        onDelete = { asset -> pendingAssetDelete = listOf(asset.toDomain()) },
                        onOpen = { assets, index ->
                            openViewer(assets.map { it.toDomain() }, index)
                        },
                        onDismiss = { cloudFailureBatchId = null },
                    )
                }
                AnimatedVisibility(
                    visible = viewer != null,
                    enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                        scaleIn(
                            initialScale = 0.94f,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                        ),
                    exit = fadeOut(tween(160, easing = FastOutLinearInEasing)) +
                        scaleOut(
                            targetScale = 0.96f,
                            animationSpec = tween(160, easing = FastOutLinearInEasing),
                        ),
                ) {
                    lastViewer?.let { request ->
                        MediaViewerScreen(
                            request = request,
                            onClose = { viewed -> closeViewer(viewed) },
                            onShare = { shareAssets(listOf(it)) },
                            onOpenWith = { openWithSystem(listOf(it)) },
                            onOpenPanel = { index, type, asset ->
                                panel = SelectionPanelState(
                                    type = type,
                                    sourceIndex = index,
                                    asset = asset,
                                    count = 1,
                                    assets = listOf(asset),
                                )
                            },
                            panelOpen = panel != null,
                            panelOverlay = { tone, haze, belowTopActions ->
                                val currentPanel = panel
                                SelectionIslandOverlay(
                                    panel = currentPanel,
                                    albums = manualAlbums,
                                    processingManager = processingManager,
                        ocrManager = app.ocrManager,
                                    manageAvailable = manageAvailable,
                                    canManageMedia = canManageMedia,
                                    onDismissPanel = { panel = null },
                                    onEnqueued = { taskId, accepted, rejected ->
                                        handleEnqueued(taskId, accepted, rejected)
                                    },
                                    onPickAlbum = { id ->
                                        addToAlbum(
                                            currentPanel?.assets.orEmpty(),
                                            id,
                                            manualAlbums.firstOrNull { it.id == id }?.name
                                                ?: "相册",
                                        )
                                    },
                                    onCreateAlbum = {
                                        albumTarget = currentPanel?.assets.orEmpty()
                                        openCreatedAlbum = false
                                        createAlbumOpen = true
                                    },
                                    onRequestManageMedia = { requestManageMedia() },
                                    onDeleteDirect = { assets ->
                                        closeViewer()
                                        deleteAssets(assets)
                                    },
                                    onDeleteViaSystem = { assets ->
                                        closeViewer()
                                        deleteAssets(assets)
                                    },
                                    hazeState = haze,
                                    tone = tone,
                                    belowTopActions = belowTopActions,
                                )
                            },
                        )
                    }
                }
                if (createAlbumOpen) {
                    AlbumNameIsland(
                        visible = true,
                        hazeState = hazeState,
                        onDismiss = {
                            createAlbumOpen = false
                            albumTarget = emptyList()
                            openCreatedAlbum = false
                        },
                        onConfirm = { name ->
                            createAlbumOpen = false
                            createAlbumAndAdd(name)
                        },
                    )
                }
            }
        }
    }
    if (pendingAssetDelete.isNotEmpty()) {
        val count = pendingAssetDelete.size
        AlertDialog(
            onDismissRequest = { pendingAssetDelete = emptyList() },
            title = { Text(if (count == 1) "删除这一项？" else "删除 $count 项？") },
            text = { Text("将同时从手机相册删除，无法撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val assets = pendingAssetDelete
                        pendingAssetDelete = emptyList()
                        deleteAssets(assets)
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAssetDelete = emptyList() }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun AppSnackbar(data: SnackbarData) {
    val message = data.visuals.message
    val success = message.startsWith("已")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.inverseSurface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (success) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Spacer(Modifier.width(9.dp))
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.weight(1f, fill = false),
            )
            data.visuals.actionLabel?.let { label ->
                TextButton(
                    onClick = { data.performAction() },
                    modifier = Modifier.padding(start = 6.dp),
                ) {
                    Text(label, color = MaterialTheme.colorScheme.inversePrimary)
                }
            }
        }
    }
}

@Composable
private fun PagerBackHandler(
    enabled: Boolean,
    pagerState: PagerState,
    onBack: () -> Unit,
) {
    // Read the settled page inside this small scope. Reading currentPage in the app root
    // would recompose the whole pager and both floating bars at the midpoint of a swipe.
    val canGoBack by remember(pagerState) {
        derivedStateOf { pagerState.settledPage != 0 }
    }
    BackHandler(enabled = enabled && canGoBack, onBack = onBack)
}

/**
 * The bottom floating bars. Scrollbar suppression is read here, not in the app root, so
 * grabbing the date scrollbar only recomposes this host while the island tucks itself
 * away with the same transition it uses when entering multi-select.
 */
@Composable
private fun FloatingBarsHost(
    islandVisible: Boolean,
    selection: SelectionController,
    pagerState: PagerState,
    onSelect: (Int) -> Unit,
    onBatch: () -> Unit,
    onOpenWith: () -> Unit,
    onAddToAlbum: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
) {
    val suppressed = LocalFloatingBarController.current?.suppressed == true
    val selectionActive = selection.isActive
    val tone = if (isSystemInDarkTheme()) GlassTone.Dark else GlassTone.Light
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = islandVisible && !selectionActive && !suppressed,
            enter = floatingEnter(),
            exit = floatingExit(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            FloatingBarSlot {
                FloatingNavIsland(
                    pagerState = pagerState,
                    onSelect = onSelect,
                    hazeState = hazeState,
                    tone = tone,
                )
            }
        }
        AnimatedVisibility(
            visible = selectionActive,
            enter = floatingEnter(),
            exit = floatingExit(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            FloatingBarSlot {
                SelectionBar(
                    count = selection.count,
                    onBatch = onBatch,
                    onOpenWith = onOpenWith,
                    onAddToAlbum = onAddToAlbum,
                    onInfo = onInfo,
                    onDelete = onDelete,
                    onShare = onShare,
                    hazeState = hazeState,
                    tone = tone,
                )
            }
        }
    }
}

@Composable
private fun FloatingBarSlot(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
