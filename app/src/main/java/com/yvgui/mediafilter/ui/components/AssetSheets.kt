package com.yvgui.mediafilter.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Album-name prompt as its own floating island: it grows out of the bottom bar exactly
 * like the multi-select secondary island (0.12→1 spring, 56dp rise, smoothstep fade)
 * instead of a centred dialog. Used both by the add-to-album panel and the albums page.
 */
@Composable
fun AlbumNameIsland(
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    title: String = "新建相册",
    subtitle: String = "输入名称后创建",
    confirmLabel: String = "创建",
) {
    val tone = if (isSystemInDarkTheme()) GlassTone.Dark else GlassTone.Light
    val progress = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun dismiss() {
        keyboard?.hide()
        onDismiss()
    }

    LaunchedEffect(visible) {
        if (visible) {
            name = ""
            progress.snapTo(0f)
            shown = true
            launch {
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
                )
            }
            delay(120)
            runCatching { focusRequester.requestFocus() }
        } else if (shown) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 150, easing = FastOutLinearInEasing),
            )
            shown = false
        }
    }

    if (!shown) return

    BackHandler(enabled = shown) { dismiss() }

    val p = progress.value
    val alpha = p.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha * 0.12f }
                .background(MaterialTheme.colorScheme.scrim)
                .pointerInput(Unit) { detectTapGestures { dismiss() } },
        )
        GlassSurface(
            hazeState = hazeState,
            tone = tone,
            sheet = true,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 88.dp)
                .width(312.dp)
                .graphicsLayer {
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    scaleX = 0.12f + 0.88f * p
                    scaleY = 0.12f + 0.88f * p
                    this.alpha = alpha
                    translationY = (1f - p) * 56.dp.toPx()
                },
        ) {
            GlassTheme(tone) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("相册名称") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val trimmed = name.trim()
                                if (trimmed.isNotEmpty()) {
                                    keyboard?.hide()
                                    onConfirm(trimmed)
                                }
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = ::dismiss, modifier = Modifier.weight(1f)) {
                            Text("取消")
                        }
                        Button(
                            onClick = {
                                keyboard?.hide()
                                onConfirm(name.trim())
                            },
                            enabled = name.isNotBlank(),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = confirmLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
