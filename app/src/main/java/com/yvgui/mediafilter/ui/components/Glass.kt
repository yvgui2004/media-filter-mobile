package com.yvgui.mediafilter.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.yvgui.mediafilter.ui.theme.MediaFilterDarkColors
import com.yvgui.mediafilter.ui.theme.MediaFilterLightColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/** Liquid-glass tones approved in the viewer design: 02 by day, 03 over dark media. */
enum class GlassTone { Light, Dark }

@Immutable
data class GlassStyle(
    val backgroundStops: List<Color>,
    val sheetStops: List<Color>,
    val border: Color,
    val content: Color,
    val muted: Color,
    val accent: Color,
    val danger: Color,
    val control: Color,
    val controlBorder: Color,
    val shadow: Color,
    val tint: Color,
    val fallbackTint: Color,
    val sheenTop: Float,
    val sheenBottom: Float,
)

private val LightBackgroundStops = listOf(
    Color(0xFFFBFBF8).copy(alpha = 0.66f),
    Color(0xFFFBFBF8).copy(alpha = 0.42f),
    Color(0xFFFBFBF8).copy(alpha = 0.56f),
)
private val LightSheetStops = listOf(
    Color(0xFFFBFBF8).copy(alpha = 0.80f),
    Color(0xFFFBFBF8).copy(alpha = 0.58f),
    Color(0xFFFBFBF8).copy(alpha = 0.70f),
)
private val DarkBackgroundStops = listOf(
    Color(0xFF1B211F).copy(alpha = 0.66f),
    Color(0xFF1B211F).copy(alpha = 0.46f),
    Color(0xFF1B211F).copy(alpha = 0.46f),
)
private val DarkSheetStops = listOf(
    Color(0xFF1B211F).copy(alpha = 0.82f),
    Color(0xFF1B211F).copy(alpha = 0.64f),
    Color(0xFF1B211F).copy(alpha = 0.64f),
)

private val GlassWhite = Color(0xFFFBFBF8)
private val GlassInk = Color(0xFF1F2C26)
private val GlassJade = Color(0xFF2F7A63)
private val GlassDarkInk = Color(0xFFD9EDE4)
private val GlassDarkBase = Color(0xFF1B211F)

private val LightGlass = GlassStyle(
    backgroundStops = LightBackgroundStops,
    sheetStops = LightSheetStops,
    border = Color.White.copy(alpha = 0.60f),
    content = GlassInk,
    muted = GlassInk.copy(alpha = 0.60f),
    accent = GlassJade,
    danger = Color(0xFFB3261E),
    control = Color(0xFF1C2822).copy(alpha = 0.06f),
    controlBorder = Color(0xFF1C2822).copy(alpha = 0.12f),
    shadow = Color(0xFF0C1C16).copy(alpha = 0.26f),
    tint = Color.White.copy(alpha = 0.06f),
    fallbackTint = GlassWhite.copy(alpha = 0.88f),
    sheenTop = 0.50f,
    sheenBottom = 0.26f,
)

private val DarkGlass = GlassStyle(
    backgroundStops = DarkBackgroundStops,
    sheetStops = DarkSheetStops,
    border = Color.White.copy(alpha = 0.20f),
    content = Color.White,
    muted = Color.White.copy(alpha = 0.62f),
    accent = GlassDarkInk,
    danger = Color(0xFFFFB4AB),
    control = Color.White.copy(alpha = 0.12f),
    controlBorder = Color.White.copy(alpha = 0.20f),
    shadow = Color.Black.copy(alpha = 0.50f),
    tint = Color.Black.copy(alpha = 0.06f),
    fallbackTint = GlassDarkBase.copy(alpha = 0.90f),
    sheenTop = 0.16f,
    sheenBottom = 0.08f,
)

private fun GlassStyle.backgroundBrush(): Brush = Brush.linearGradient(backgroundStops)
private fun GlassStyle.sheetBrush(): Brush = Brush.linearGradient(sheetStops)

fun glassStyle(tone: GlassTone): GlassStyle =
    if (tone == GlassTone.Dark) DarkGlass else LightGlass

/**
 * Same palette, but the tone change is cross-faded. Swiping from a light photo to a
 * video (or flipping the system theme) slides the island between 02 and 03 instead
 * of snapping.
 */
@Composable
fun animatedGlassStyle(tone: GlassTone): GlassStyle {
    val progress by animateFloatAsState(
        targetValue = if (tone == GlassTone.Dark) 1f else 0f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "glassTone",
    )
    if (progress <= 0f) return LightGlass
    if (progress >= 1f) return DarkGlass
    val light = LightGlass
    val dark = DarkGlass
    fun blend(a: Color, b: Color): Color = lerp(a, b, progress)
    fun blendStops(a: List<Color>, b: List<Color>): List<Color> =
        a.indices.map { blend(a[it], b[it]) }
    return GlassStyle(
        backgroundStops = blendStops(light.backgroundStops, dark.backgroundStops),
        sheetStops = blendStops(light.sheetStops, dark.sheetStops),
        border = blend(light.border, dark.border),
        content = blend(light.content, dark.content),
        muted = blend(light.muted, dark.muted),
        accent = blend(light.accent, dark.accent),
        danger = blend(light.danger, dark.danger),
        control = blend(light.control, dark.control),
        controlBorder = blend(light.controlBorder, dark.controlBorder),
        shadow = blend(light.shadow, dark.shadow),
        tint = blend(light.tint, dark.tint),
        fallbackTint = blend(light.fallbackTint, dark.fallbackTint),
        sheenTop = light.sheenTop + (dark.sheenTop - light.sheenTop) * progress,
        sheenBottom = light.sheenBottom + (dark.sheenBottom - light.sheenBottom) * progress,
    )
}

/**
 * A floating liquid-glass surface: real backdrop blur through Haze on Android 12+,
 * a tinted scrim on older devices, plus the 1px rim, diagonal sheen and thin
 * iridescent bottom edge from the approved design.
 */
@Composable
fun GlassSurface(
    hazeState: HazeState?,
    tone: GlassTone,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(35.dp),
    sheet: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = animatedGlassStyle(tone)
    Box(
        modifier = modifier
            .shadow(
                elevation = if (sheet) 20.dp else 10.dp,
                shape = shape,
                clip = false,
                ambientColor = style.shadow,
                spotColor = style.shadow,
            )
            .clip(shape)
            .then(
                if (hazeState != null) {
                    Modifier.hazeChild(
                        state = hazeState,
                        style = HazeStyle(
                            backgroundColor = Color.Transparent,
                            tint = HazeTint(style.tint),
                            blurRadius = 26.dp,
                            noiseFactor = 0f,
                            fallbackTint = HazeTint(style.fallbackTint),
                        ),
                    )
                } else {
                    Modifier
                },
            )
            .background(if (sheet) style.sheetBrush() else style.backgroundBrush(), shape)
            .border(1.dp, style.border, shape),
    ) {
        // 115° sheen: bright top-left, a weaker reflection at the bottom-right.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = style.sheenTop),
                        0.32f to Color.Transparent,
                        0.64f to Color.Transparent,
                        1f to Color.White.copy(alpha = style.sheenBottom),
                        start = Offset.Zero,
                        end = Offset.Infinite,
                    ),
                ),
        )
        // Thin refraction line along the bottom edge.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 28.dp)
                .height(1.5.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color(0xFF96D2FF).copy(alpha = 0.50f),
                            Color(0xFFFFCDEB).copy(alpha = 0.42f),
                            Color(0xFFBEFFE4).copy(alpha = 0.45f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        content()
    }
}

/** Dark scheme for pull-out panels over the video viewer, light scheme otherwise. */
@Composable
fun GlassTheme(tone: GlassTone, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (tone == GlassTone.Dark) MediaFilterDarkColors else MediaFilterLightColors,
        content = content,
    )
}
