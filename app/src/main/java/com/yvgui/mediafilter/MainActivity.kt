package com.yvgui.mediafilter

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yvgui.mediafilter.ui.MediaFilterApp
import com.yvgui.mediafilter.ui.theme.MediaFilterTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Also make the navigation bar transparent and drop the system's contrast
        // scrim: on gesture navigation Android/OriginOS otherwise paints a white
        // capsule behind the home indicator, which reads as a white strip over
        // the page (e.g. below the cloud settings list).
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            MediaFilterTheme {
                MediaFilterApp(startPage = intent.getIntExtra(EXTRA_PAGE, 0))
            }
        }
    }

    companion object {
        const val EXTRA_PAGE = "page"
    }
}
