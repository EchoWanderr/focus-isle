package com.focusisle.timer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.focusisle.timer.system.BackgroundImageStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Loads the private background copy off the main thread; returns null when disabled or missing. */
@Composable
fun rememberBackgroundImage(enabled: Boolean, revision: Long): ImageBitmap? {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(initialValue = null, enabled, revision) {
        value = if (!enabled) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    BackgroundImageStore.loadBitmap(context)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    return if (enabled) image else null
}
