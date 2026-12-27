package com.focusisle.timer.system

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.focusisle.timer.MainActivity

/**
 * A deliberately small, original timer capsule drawn above other apps. It is a fallback for
 * devices that do not promote the ongoing notification, not a system island integration.
 * The window is only created after the user grants "display over other apps".
 */
class CapsuleOverlay(private val context: Context) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var container: LinearLayout? = null
    private var textView: TextView? = null
    private var dotView: View? = null
    private var attached = false
    private var lastText: String? = null
    private var lastAccent: Int? = null

    fun show(text: String, accent: Int, description: String) {
        if (!Settings.canDrawOverlays(context) || windowManager == null) {
            hide()
            return
        }
        ensureView()
        if (text != lastText) {
            textView?.text = text
            container?.contentDescription = description
            lastText = text
        }
        if (accent != lastAccent) {
            dotView?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accent)
            }
            lastAccent = accent
        }
        if (!attached) {
            val view = container ?: return
            runCatching {
                windowManager?.addView(view, layoutParams())
                attached = true
            }.onFailure {
                attached = false
            }
        }
    }

    fun hide() {
        if (!attached) return
        runCatching { windowManager?.removeView(container) }
        attached = false
    }

    fun destroy() {
        hide()
        container = null
        textView = null
        dotView = null
        lastText = null
        lastAccent = null
    }

    private fun ensureView() {
        if (container != null) return
        val density = context.resources.displayMetrics.density
        fun dp(value: Float): Int = (value * density + 0.5f).toInt()
        val font = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val label = TextView(context).apply {
            setTextColor(TEXT_COLOR)
            textSize = 14f
            includeFontPadding = false
            fontFeatureSettings = "tnum"
            typeface = font
            maxLines = 1
        }
        val dot = View(context)
        val dotParams = LinearLayout.LayoutParams(dp(8f), dp(8f)).apply {
            marginEnd = dp(8f)
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(9f), dp(18f), dp(9f))
            elevation = dp(8f).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24f).toFloat()
                setColor(BACKGROUND_COLOR)
                setStroke(dp(1f), STROKE_COLOR)
            }
            isClickable = true
            isFocusable = false
            addView(dot, dotParams)
            addView(label)
            setOnClickListener {
                val intent = Intent(context, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP,
                    )
                }
                runCatching { context.startActivity(intent) }
            }
        }
        container = root
        textView = label
        dotView = dot
    }

    private fun layoutParams(): WindowManager.LayoutParams {
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = topOffset()
        }
    }

    private fun topOffset(): Int {
        val density = context.resources.displayMetrics.density
        val gap = (8f * density + 0.5f).toInt()
        val statusRes = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (statusRes > 0) context.resources.getDimensionPixelSize(statusRes) else (24f * density).toInt()
        val cutoutTop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val insets = windowManager?.currentWindowMetrics?.windowInsets
                    ?.getInsetsIgnoringVisibility(
                        WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
                    )
                insets?.top ?: 0
            }.getOrDefault(0)
        } else {
            0
        }
        return maxOf(statusBar, cutoutTop) + gap
    }

    companion object {
        private val BACKGROUND_COLOR = 0xF2071826.toInt()
        private val STROKE_COLOR = 0x336BD4FF
        private val TEXT_COLOR = 0xFFF0FAFF.toInt()
    }
}
