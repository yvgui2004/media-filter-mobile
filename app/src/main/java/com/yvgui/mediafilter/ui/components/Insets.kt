package com.yvgui.mediafilter.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Bottom gap for scrollable content, as a plain Dp so callers can fold it into their
 * `contentPadding` instead of padding the viewport. Insets on the viewport would shrink
 * the scrollable area and leave a strip of page background behind the gesture pill;
 * baking the gap into the content lets lists draw all the way to the screen edge while
 * the last item can still scroll clear of the indicator.
 *
 * Some OEMs (seen on vivo OriginOS gesture mode) report a zero navigation-bar inset
 * while the home indicator is still drawn over the app, so keep at least [minimum];
 * the real inset wins when it is larger.
 */
@Composable
fun safeNavigationBarBottom(minimum: Dp = 20.dp): Dp {
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return maxOf(inset, minimum)
}
