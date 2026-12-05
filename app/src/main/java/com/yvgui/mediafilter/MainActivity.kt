package com.yvgui.mediafilter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yvgui.mediafilter.ui.MediaFilterApp
import com.yvgui.mediafilter.ui.theme.MediaFilterTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
