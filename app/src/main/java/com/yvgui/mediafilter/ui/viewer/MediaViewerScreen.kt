package com.yvgui.mediafilter.ui.viewer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import com.yvgui.mediafilter.R
import com.yvgui.mediafilter.domain.model.MediaAsset
import com.yvgui.mediafilter.domain.model.MediaType
import com.yvgui.mediafilter.ui.components.FloatingBarHeight
import com.yvgui.mediafilter.ui.components.FloatingBarShape
import com.yvgui.mediafilter.ui.components.FloatingBarWidth
import com.yvgui.mediafilter.ui.components.GlassSurface
import com.yvgui.mediafilter.ui.components.GlassTheme
import com.yvgui.mediafilter.ui.components.GlassTone
import com.yvgui.mediafilter.ui.components.SelectionPanelType
import com.yvgui.mediafilter.ui.components.animatedGlassStyle
import com.yvgui.mediafilter.ui.components.floatingEnter
import com.yvgui.mediafilter.ui.components.floatingExit
import com.yvgui.mediafilter.ui.components.formatDuration
import com.yvgui.mediafilter.ui.components.glassStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ViewerRequest(
    val assets: List<MediaAsset>,
    val index: Int,
)

private enum class ViewerAction(
    val index: Int,
    val label: String,
    val icon: ImageVector,
    val panel: SelectionPanelType? = null,
) {
    BATCH(0, "批量处理", Icons.Outlined.Compress, SelectionPanelType.COMPRESS),
    ALBUM(1, "添加到相册", Icons.Outlined.LibraryAdd, SelectionPanelType.ALBUM),
    INFO(2, "信息", Icons.Outlined.Info, SelectionPanelType.INFO),
    DELETE(3, "删除", Icons.Outlined.DeleteOutline, SelectionPanelType.DELETE),
    OPEN_WITH(4, "用其他应用打开", Icons.AutoMirrored.Outlined.OpenInNew),
    SHARE(5, "分享", Icons.Outlined.Share),
}

private const val SETTINGS_NAME = "viewer_settings"
private const val KEY_DOUBLE_TAP_STEP = "double_tap_step"
private const val KEY_LONG_PRESS_SPEED = "long_press_speed"

/**
 * Full-screen image and video viewer. The photo viewer and its floating island use the
 * light liquid glass (02); video and dark photos switch to the dark glass (03) so the
 * controls stay readable on top of the frame.
 */
@Composable
fun MediaViewerScreen(
    request: ViewerRequest,
    onClose: (MediaAsset?) -> Unit,
    onShare: (MediaAsset) -> Unit,
    onOpenWith: (MediaAsset) -> Unit,
    onOpenPanel: (sourceIndex: Int, type: SelectionPanelType, asset: MediaAsset) -> Unit,
    panelOverlay: @Composable (GlassTone, HazeState?, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    panelOpen: Boolean = false,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findActivity() }
    val prefs = remember { context.getSharedPreferences(SETTINGS_NAME, Context.MODE_PRIVATE) }
    val pagerState = rememberPagerState(
        initialPage = request.index.coerceIn(0, (request.assets.size - 1).coerceAtLeast(0)),
    ) { request.assets.size }
    val hazeState = remember { HazeState() }

    var chromeVisible by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var photoTone by remember { mutableStateOf(GlassTone.Light) }
    var doubleTapStep by remember {
        mutableIntStateOf(prefs.getInt(KEY_DOUBLE_TAP_STEP, 10))
    }
    var longPressSpeed by remember {
        mutableIntStateOf(prefs.getInt(KEY_LONG_PRESS_SPEED, 3))
    }

    val current = request.assets.getOrNull(pagerState.currentPage)
    val isVideo = current?.type == MediaType.VIDEO
    val tone = if (isVideo) GlassTone.Dark else photoTone

    // Dark content behind the system bars: force light icons while viewing.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        if (window == null) {
            onDispose { }
        } else {
            val controller = WindowCompat.getInsetsController(window, view)
            val lightStatus = controller.isAppearanceLightStatusBars
            val lightNav = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                controller.isAppearanceLightStatusBars = lightStatus
                controller.isAppearanceLightNavigationBars = lightNav
            }
        }
    }

    // Leaving the viewer always gives the phone back upright, even after landscape video.
    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    LaunchedEffect(current?.id) {
        settingsOpen = false
        val asset = current ?: return@LaunchedEffect
        photoTone = if (asset.type == MediaType.IMAGE) {
            val luminance = withContext(Dispatchers.IO) { sampleLuminance(context, asset) }
            if (luminance != null && luminance < 0.46f) GlassTone.Dark else GlassTone.Light
        } else {
            GlassTone.Dark
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        zoomed = false
        chromeVisible = true
    }

    // Chrome stays visible while playing (the design no longer auto-hides it); the
    // viewer still lets a single tap hide/show it manually.
    fun toggleChrome() {
        chromeVisible = !chromeVisible
    }

    fun rotate() {
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        chromeVisible = true
    }

    fun runAction(action: ViewerAction) {
        // Resolve at click time: the island can keep an older closure (a function
        // reference compares equal across recompositions), so `current` captured
        // during composition may still point at the page the viewer opened with.
        val asset = request.assets.getOrNull(pagerState.currentPage) ?: return
        when (action) {
            ViewerAction.SHARE -> onShare(asset)
            ViewerAction.OPEN_WITH -> onOpenWith(asset)
            else -> action.panel?.let { onOpenPanel(action.index, it, asset) }
        }
    }

    BackHandler(enabled = settingsOpen) { settingsOpen = false }
    BackHandler(enabled = !settingsOpen && !panelOpen) {
        onClose(request.assets.getOrNull(pagerState.currentPage))
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().haze(hazeState),
            key = { page -> request.assets[page].id },
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
        ) { page ->
            val asset = request.assets[page]
            when (asset.type) {
                MediaType.IMAGE -> ZoomablePhoto(
                    asset = asset,
                    onTap = { toggleChrome() },
                    onZoomChanged = { isZoomed ->
                        if (page == pagerState.currentPage) zoomed = isZoomed
                    },
                )
                MediaType.VIDEO -> VideoPage(
                    asset = asset,
                    active = page == pagerState.currentPage,
                    chromeVisible = chromeVisible,
                    landscape = landscape,
                    doubleTapStep = doubleTapStep,
                    longPressSpeed = longPressSpeed,
                    onToggleChrome = { toggleChrome() },
                    onSwitchMedia = { direction ->
                        val target = (pagerState.currentPage + direction)
                            .coerceIn(0, request.assets.lastIndex)
                        if (target != pagerState.currentPage) {
                            scope.launch { pagerState.animateScrollToPage(target) }
                        }
                    },
                    onRotate = { rotate() },
                    onZoomChanged = { isZoomed ->
                        if (page == pagerState.currentPage) zoomed = isZoomed
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ViewerTopBar(
                asset = current,
                page = pagerState.currentPage,
                total = request.assets.size,
                landscape = landscape,
                showSettings = isVideo,
                onBack = { onClose(current) },
                onAction = ::runAction,
                onOpenSettings = { settingsOpen = true },
            )
        }

        AnimatedVisibility(
            visible = chromeVisible && !landscape && !isVideo && !panelOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Text(
                text = "照片 · 第 ${pagerState.currentPage + 1} 张",
                style = MaterialTheme.typography.labelSmall.copy(
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.8f),
                        offset = Offset(0f, 1f),
                        blurRadius = 6f,
                    ),
                ),
                color = Color.White.copy(alpha = 0.82f),
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
            )
        }

        AnimatedVisibility(
            visible = chromeVisible && !landscape,
            enter = floatingEnter(),
            exit = floatingExit(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                ViewerIsland(
                    tone = tone,
                    hazeState = hazeState,
                    onAction = ::runAction,
                )
            }
        }

        AnimatedVisibility(
            visible = settingsOpen && isVideo,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.44f))
                    .pointerInput(Unit) {
                        detectTapGestures { settingsOpen = false }
                    },
            )
        }
        AnimatedVisibility(
            visible = settingsOpen && isVideo,
            enter = slideInVertically(animationSpec = spring(dampingRatio = 0.82f, stiffness = 320f)) { it },
            exit = slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ViewerSettingsSheet(
                tone = GlassTone.Dark,
                hazeState = hazeState,
                doubleTapStep = doubleTapStep,
                longPressSpeed = longPressSpeed,
                onDoubleTapStep = { step ->
                    doubleTapStep = step
                    prefs.edit().putInt(KEY_DOUBLE_TAP_STEP, step).apply()
                },
                onLongPressSpeed = { speed ->
                    longPressSpeed = speed
                    prefs.edit().putInt(KEY_LONG_PRESS_SPEED, speed).apply()
                },
                onDone = { settingsOpen = false },
            )
        }

        panelOverlay(tone, hazeState, landscape)
    }
}

@Composable
private fun ViewerTopBar(
    asset: MediaAsset?,
    page: Int,
    total: Int,
    landscape: Boolean,
    showSettings: Boolean,
    onBack: () -> Unit,
    onAction: (ViewerAction) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.74f), Color.Transparent),
                ),
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回",
                    tint = Color.White,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = asset?.displayName ?: "",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        asset?.let { append(formatDate(it.dateTakenMs)) }
                        append(" · ")
                        append(page + 1)
                        append(" / ")
                        append(total)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.68f),
                )
            }
            if (landscape) {
                ViewerAction.entries.forEach { action ->
                    IconButton(onClick = { onAction(action) }, modifier = Modifier.size(42.dp)) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = action.label,
                            tint = if (action == ViewerAction.DELETE) {
                                Color(0xFFFFB4AB)
                            } else {
                                Color.White
                            },
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }
            if (showSettings) {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "播放设置",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewerIsland(
    tone: GlassTone,
    hazeState: HazeState?,
    onAction: (ViewerAction) -> Unit,
) {
    val style = animatedGlassStyle(tone)
    GlassSurface(
        hazeState = hazeState,
        tone = tone,
        shape = FloatingBarShape,
        modifier = Modifier
            .width(FloatingBarWidth)
            .height(FloatingBarHeight),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ViewerAction.entries.forEach { action ->
                Box(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(onClick = { onAction(action) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = action.label,
                            tint = if (action == ViewerAction.DELETE) style.danger else style.content,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerSettingsSheet(
    tone: GlassTone,
    hazeState: HazeState?,
    doubleTapStep: Int,
    longPressSpeed: Int,
    onDoubleTapStep: (Int) -> Unit,
    onLongPressSpeed: (Int) -> Unit,
    onDone: () -> Unit,
) {
    val style = glassStyle(tone)
    GlassSurface(
        hazeState = hazeState,
        tone = tone,
        sheet = true,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        GlassTheme(tone) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 26.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(style.controlBorder),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "播放设置",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "只影响查看器，设置会保存。",
                    style = MaterialTheme.typography.labelSmall,
                    color = style.muted,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "双击快进 / 快退",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = style.muted,
                )
                Spacer(Modifier.height(8.dp))
                GlassSegmented(
                    tone = tone,
                    options = listOf(5, 10, 15, 30),
                    selected = doubleTapStep,
                    label = { "$it 秒" },
                    onSelect = onDoubleTapStep,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "长按倍速",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = style.muted,
                )
                Spacer(Modifier.height(8.dp))
                GlassSegmented(
                    tone = tone,
                    options = listOf(2, 3),
                    selected = longPressSpeed,
                    label = { "$it×" },
                    onSelect = onLongPressSpeed,
                )
                Spacer(Modifier.height(20.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(style.accent)
                        .clickable(onClick = onDone),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "完成",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (tone == GlassTone.Light) Color.White else Color(0xFF1B211F),
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassSegmented(
    tone: GlassTone,
    options: List<Int>,
    selected: Int,
    label: (Int) -> String,
    onSelect: (Int) -> Unit,
) {
    val style = glassStyle(tone)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(style.control)
            .border(1.dp, style.controlBorder, RoundedCornerShape(14.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val active = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (active) {
                            if (tone == GlassTone.Light) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.20f)
                        } else {
                            Color.Transparent
                        },
                    )
                    .clickable { onSelect(option) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) {
                        if (tone == GlassTone.Light) Color(0xFF1F2C26) else Color.White
                    } else {
                        style.content.copy(alpha = 0.72f)
                    },
                )
            }
        }
    }
}

@Composable
private fun ZoomablePhoto(
    asset: MediaAsset,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scale = remember(asset.id) { mutableFloatStateOf(1f) }
    val offset = remember(asset.id) { mutableStateOf(Offset.Zero) }
    val container = remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(candidate: Offset, currentScale: Float): Offset {
        val size = container.value
        val maxX = (size.width * (currentScale - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (size.height * (currentScale - 1f) / 2f).coerceAtLeast(0f)
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    fun applyZoom(zoomChange: Float, panChange: Offset) {
        val next = (scale.floatValue * zoomChange).coerceIn(1f, 5f)
        if (next <= 1.01f) {
            scale.floatValue = 1f
            offset.value = Offset.Zero
        } else {
            scale.floatValue = next
            offset.value = clampOffset(offset.value + panChange, next)
        }
        onZoomChanged(next > 1.01f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { container.value = it }
            .pointerInput(asset.id) {
                awaitEachGesture {
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                applyZoom(zoomChange, panChange)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } else if (pressed == 1 && scale.floatValue > 1.01f) {
                            // A zoomed photo can be panned with one finger, including right
                            // after a double-tap zoom (no pinch gesture in between).
                            val panChange = event.calculatePan()
                            if (panChange != Offset.Zero) {
                                offset.value =
                                    clampOffset(offset.value + panChange, scale.floatValue)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(asset.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        if (scale.floatValue > 1.01f) {
                            scale.floatValue = 1f
                            offset.value = Offset.Zero
                            onZoomChanged(false)
                        } else {
                            val size = container.value
                            val focus = Offset(
                                tap.x - size.width / 2f,
                                tap.y - size.height / 2f,
                            )
                            scale.floatValue = 2.5f
                            offset.value = clampOffset(
                                Offset(focus.x * (1f - 2.5f), focus.y * (1f - 2.5f)),
                                2.5f,
                            )
                            onZoomChanged(true)
                        }
                    },
                )
            },
    ) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(context)
                .data(asset.uri)
                .crossfade(false)
                .memoryCacheKey("${asset.id}-${asset.dateModifiedMs}")
                .diskCacheKey("${asset.id}-${asset.dateModifiedMs}")
                .build(),
            contentDescription = asset.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale.floatValue,
                    scaleY = scale.floatValue,
                    translationX = offset.value.x,
                    translationY = offset.value.y,
                ),
        ) {
            when (painter.state) {
                is coil.compose.AsyncImagePainter.State.Loading -> {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                is coil.compose.AsyncImagePainter.State.Error -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BrokenImage,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = "无法打开这张图片",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                }
                else -> SubcomposeAsyncImageContent()
            }
        }
    }
}

@SuppressLint("UnsafeOptInUsageError")
@Composable
private fun VideoPage(
    asset: MediaAsset,
    active: Boolean,
    chromeVisible: Boolean,
    landscape: Boolean,
    doubleTapStep: Int,
    longPressSpeed: Int,
    onToggleChrome: () -> Unit,
    onSwitchMedia: (Int) -> Unit,
    onRotate: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exoPlayer = remember(asset.id) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(asset.uri))
            prepare()
            playWhenReady = false
        }
    }
    val isPlaying = remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var holding by remember { mutableStateOf(false) }
    var suppressTap by remember { mutableStateOf(false) }
    var bubble by remember { mutableStateOf<String?>(null) }
    var bubbleJob by remember { mutableStateOf<Job?>(null) }
    val scale = remember(asset.id) { mutableFloatStateOf(1f) }
    val offset = remember(asset.id) { mutableStateOf(Offset.Zero) }
    val container = remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var dragWasPlaying by remember { mutableStateOf(false) }
    var dragStartPos by remember { mutableLongStateOf(0L) }
    var dragDx by remember { mutableFloatStateOf(0f) }

    fun showBubble(text: String, sticky: Boolean = false) {
        bubble = text
        bubbleJob?.cancel()
        if (!sticky) {
            bubbleJob = scope.launch {
                delay(900)
                bubble = null
            }
        }
    }

    fun clampOffset(candidate: Offset, currentScale: Float): Offset {
        val size = container.value
        val maxX = (size.width * (currentScale - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (size.height * (currentScale - 1f) / 2f).coerceAtLeast(0f)
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    fun setZoom(next: Float) {
        if (next <= 1.01f) {
            scale.floatValue = 1f
            offset.value = Offset.Zero
        } else {
            scale.floatValue = next.coerceIn(1f, 4f)
            offset.value = clampOffset(offset.value, scale.floatValue)
        }
        onZoomChanged(scale.floatValue > 1.01f)
    }

    fun seekBy(deltaMs: Long) {
        val duration = exoPlayer.duration.coerceAtLeast(0L)
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, duration)
        exoPlayer.seekTo(target)
        positionMs = target
        showBubble(
            if (deltaMs >= 0) "+${abs(deltaMs) / 1000} 秒" else "−${abs(deltaMs) / 1000} 秒",
        )
    }

    fun togglePlay() {
        val willPlay = !exoPlayer.isPlaying
        if (willPlay) exoPlayer.play() else exoPlayer.pause()
        showBubble(if (willPlay) "播放" else "暂停")
    }

    fun beginHold() {
        holding = true
        suppressTap = true
        exoPlayer.setPlaybackSpeed(longPressSpeed.toFloat())
        if (!exoPlayer.isPlaying) exoPlayer.play()
    }

    fun endHold() {
        if (!holding) return
        holding = false
        exoPlayer.setPlaybackSpeed(1f)
        scope.launch {
            // Stay muted past the double-tap window: a hold must never count as a tap.
            delay(400)
            suppressTap = false
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying.value = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(active) {
        if (!active) {
            exoPlayer.pause()
            exoPlayer.setPlaybackSpeed(1f)
            holding = false
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            positionMs = exoPlayer.currentPosition
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(200)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { container.value = it },
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale.floatValue,
                    scaleY = scale.floatValue,
                    translationX = offset.value.x,
                    translationY = offset.value.y,
                ),
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.player_view, null) as PlayerView).apply {
                    setBackgroundColor(AndroidColor.BLACK)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    this.player = exoPlayer
                }
            },
            update = { playerView -> playerView.player = exoPlayer },
        )

        // Transparent gesture layer above the video surface, below the controls.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(asset.id) {
                    awaitEachGesture {
                        var multiTouch = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2) {
                                multiTouch = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val next = (scale.floatValue * zoomChange).coerceIn(1f, 4f)
                                    if (next <= 1.01f) {
                                        scale.floatValue = 1f
                                        offset.value = Offset.Zero
                                    } else {
                                        scale.floatValue = next
                                        offset.value = clampOffset(
                                            offset.value + panChange,
                                            next,
                                        )
                                    }
                                    onZoomChanged(next > 1.01f)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } else if (multiTouch && pressed == 1) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    offset.value = clampOffset(
                                        offset.value + panChange,
                                        scale.floatValue,
                                    )
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                }
                .pointerInput(asset.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = false
                        var held = false
                        val holdJob = scope.launch {
                            delay(480)
                            if (!moved && !holding) {
                                held = true
                                beginHold()
                            }
                        }
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) moved = true
                            event.changes.firstOrNull { it.id == down.id }?.let { change ->
                                if ((change.position - down.position).getDistance() >
                                    14.dp.toPx()
                                ) {
                                    moved = true
                                }
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                        holdJob.cancel()
                        if (held) endHold()
                    }
                }
                .pointerInput(asset.id) {
                    detectDragGestures(
                        onDragStart = {
                            dragging = !holding && scale.floatValue <= 1.01f
                            dragDx = 0f
                            if (dragging) {
                                dragWasPlaying = exoPlayer.isPlaying
                                dragStartPos = exoPlayer.currentPosition
                            }
                        },
                        onDrag = { change, amount ->
                            if (!dragging) {
                                change.consume()
                                return@detectDragGestures
                            }
                            dragDx += amount.x
                            if (dragWasPlaying && durationMs > 0) {
                                val target = (dragStartPos + (dragDx * 350).toLong())
                                    .coerceIn(0L, durationMs)
                                scrubMs = target
                                exoPlayer.seekTo(target)
                                showBubble(formatClock(target), sticky = true)
                            }
                            change.consume()
                        },
                        onDragEnd = {
                            if (dragging) {
                                if (dragWasPlaying) {
                                    bubbleJob?.cancel()
                                    bubble = null
                                    scrubMs = null
                                } else if (abs(dragDx) > 60f * 3f) {
                                    onSwitchMedia(if (dragDx < 0) 1 else -1)
                                }
                                dragging = false
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            scrubMs = null
                            bubbleJob?.cancel()
                            bubble = null
                        },
                    )
                }
                .pointerInput(asset.id, doubleTapStep) {
                    detectTapGestures(
                        onTap = {
                            if (!suppressTap) onToggleChrome()
                        },
                        onDoubleTap = { tap ->
                            if (suppressTap) return@detectTapGestures
                            val width = container.value.width.coerceAtLeast(1)
                            when {
                                tap.x < width / 3f -> seekBy(-doubleTapStep * 1000L)
                                tap.x > width * 2f / 3f -> seekBy(doubleTapStep * 1000L)
                                else -> togglePlay()
                            }
                        },
                    )
                },
        )

        if (!isPlaying.value && !holding) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable { togglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "播放",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        bubble?.let { text ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-40).dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF141615).copy(alpha = 0.78f))
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }

        AnimatedVisibility(
            visible = holding,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(top = 62.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF141615).copy(alpha = 0.78f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "${longPressSpeed}× 倍速播放中",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = 22.dp,
                        bottom = if (landscape) 8.dp else 86.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconButton(
                    onClick = { togglePlay() },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = if (isPlaying.value) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying.value) "暂停" else "播放",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = formatClock(scrubMs ?: positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.width(40.dp),
                )
                VideoSeekBar(
                    positionMs = scrubMs ?: positionMs,
                    durationMs = durationMs,
                    modifier = Modifier.weight(1f),
                    onSeek = { target ->
                        scrubMs = target
                        exoPlayer.seekTo(target)
                        positionMs = target
                    },
                    onSeekFinished = { scrubMs = null },
                )
                Text(
                    text = formatClock(durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.width(40.dp),
                )
                IconButton(
                    onClick = onRotate,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = if (landscape) {
                            Icons.Filled.FullscreenExit
                        } else {
                            Icons.Filled.Fullscreen
                        },
                        contentDescription = if (landscape) "退出全屏" else "横屏播放",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoSeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(24.dp)
            .pointerInput(durationMs) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun apply(x: Float) {
                        if (durationMs > 0) {
                            val fraction = (x / size.width).coerceIn(0f, 1f)
                            onSeek((fraction * durationMs).toLong())
                        }
                    }
                    apply(down.position.x)
                    down.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.pressed } ?: break
                            apply(change.position.x)
                            change.consume()
                        }
                    } finally {
                        onSeekFinished()
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val fraction = if (durationMs > 0) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, centerY - 1.5.dp.toPx()),
                size = Size(size.width, 3.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            if (fraction > 0f) {
                drawRoundRect(
                    color = Color(0xFF9ED9C4),
                    topLeft = Offset(0f, centerY - 1.5.dp.toPx()),
                    size = Size(size.width * fraction, 3.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
            }
            drawCircle(
                color = Color.White,
                radius = 5.dp.toPx(),
                center = Offset(size.width * fraction, centerY),
            )
        }
    }
}

private fun formatClock(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.CHINA, "%02d:%02d", minutes, seconds)
}

private fun sampleLuminance(context: Context, asset: MediaAsset): Float? = runCatching {
    val uri = Uri.parse(asset.uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    val smallest = minOf(bounds.outWidth, bounds.outHeight)
    if (smallest <= 0) return@runCatching null
    var sample = 1
    while (smallest / sample > 32) sample *= 2
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(
            it,
            null,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    } ?: return@runCatching null
    var total = 0.0
    var count = 0
    val stepX = (bitmap.width / 24).coerceAtLeast(1)
    val stepY = (bitmap.height / 24).coerceAtLeast(1)
    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val color = bitmap.getPixel(x, y)
            total += 0.2126 * AndroidColor.red(color) +
                0.7152 * AndroidColor.green(color) +
                0.0722 * AndroidColor.blue(color)
            count++
            x += stepX
        }
        y += stepY
    }
    bitmap.recycle()
    if (count == 0) null else (total / count / 255.0).toFloat()
}.getOrNull()

private fun formatDate(ms: Long): String =
    SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(ms))

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
