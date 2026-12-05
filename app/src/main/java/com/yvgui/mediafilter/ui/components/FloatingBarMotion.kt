package com.yvgui.mediafilter.ui.components

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically

/**
 * The island's shared entrance/exit (nav island ↔ selection bar, viewer island). Opening
 * the full-screen viewer reuses exactly this pair so the bar changes the same way as
 * entering multi-select instead of popping in with the screen.
 */
internal fun floatingEnter(): EnterTransition =
    fadeIn(animationSpec = tween(durationMillis = 140)) +
        scaleIn(
            initialScale = 0.82f,
            animationSpec = spring(dampingRatio = 0.55f, stiffness = 450f),
        ) +
        slideInVertically(animationSpec = tween(durationMillis = 170)) { it / 3 }

internal fun floatingExit(): ExitTransition =
    fadeOut(animationSpec = tween(durationMillis = 100)) +
        scaleOut(targetScale = 0.88f, animationSpec = tween(durationMillis = 120)) +
        slideOutVertically(animationSpec = tween(durationMillis = 130)) { it / 4 }
