package com.focusisle.timer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.focusisle.timer.system.AppVisibility
import com.focusisle.timer.ui.FocusIsleRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as FocusIsleApp
        setContent {
            FocusIsleRoot(
                controller = app.container.controller,
                bridge = app.container.bridge,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        AppVisibility.resume(this)
    }

    override fun onPause() {
        AppVisibility.pause(this)
        super.onPause()
    }
}
