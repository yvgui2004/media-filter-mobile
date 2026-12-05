package com.yvgui.mediafilter.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val MediaFilterLightColors = lightColorScheme(
    primary = Jade,
    onPrimary = Color.White,
    primaryContainer = JadeContainer,
    onPrimaryContainer = JadeDeep,
    secondary = Color(0xFF4F635C),
    onSecondary = Color.White,
    secondaryContainer = JadeContainer,
    onSecondaryContainer = JadeDeep,
    background = GalleryBackground,
    onBackground = Ink,
    surface = GalleryBackground,
    onSurface = Ink,
    surfaceVariant = SurfaceContainer,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F4),
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = Color(0xFFE8E8E4),
    surfaceContainerHighest = Color(0xFFE2E2DE),
    surfaceDim = Color(0xFFDEDEDA),
    surfaceBright = GalleryBackground,
    outline = Outline,
    outlineVariant = OutlineVariant,
    error = Error,
    onError = Color.White,
)

internal val MediaFilterDarkColors = darkColorScheme(
    primary = JadeDark,
    onPrimary = JadeDeepDark,
    primaryContainer = JadeContainerDark,
    onPrimaryContainer = JadeOnContainerDark,
    secondary = Color(0xFFB4CCC4),
    onSecondary = Color(0xFF1F352F),
    secondaryContainer = JadeContainerDark,
    onSecondaryContainer = JadeOnContainerDark,
    background = GalleryBackgroundDark,
    onBackground = InkDark,
    surface = GalleryBackgroundDark,
    onSurface = InkDark,
    surfaceVariant = SurfaceContainerDark,
    onSurfaceVariant = InkMutedDark,
    surfaceContainerLowest = Color(0xFF0B0F0E),
    surfaceContainerLow = Color(0xFF181C1B),
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = Color(0xFF262B29),
    surfaceContainerHighest = Color(0xFF313634),
    surfaceDim = GalleryBackgroundDark,
    surfaceBright = Color(0xFF363B39),
    outline = OutlineDark,
    error = ErrorDark,
    onError = Color(0xFF690005),
)

@Composable
fun MediaFilterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) MediaFilterDarkColors else MediaFilterLightColors,
        content = content,
    )
}
