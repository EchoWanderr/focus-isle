package com.focusisle.timer

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.focusisle.timer.core.TimerCommand
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.domain.TimeFormat
import com.focusisle.timer.system.AppVisibility
import com.focusisle.timer.system.LockScreenPrompt
import com.focusisle.timer.ui.rememberBackgroundImage
import com.focusisle.timer.ui.theme.FocusIsleTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * An optional immersive countdown page that can sit on top of the lock screen. It is just a view
 * of the shared timer state: no keyguard dismissal and no waking sensors. It honours the
 * user's "keep screen on while timing" setting while the timer is running.
 */
class LockScreenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        // Some MIUI/HyperOS builds only honour the legacy window flags. On stock Android these
        // are equivalent to the API 27 calls above.
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
        )
        LockScreenPrompt.cancel(this)
        enableEdgeToEdge()
        enterImmersiveMode()
        val app = application as FocusIsleApp
        val controller = app.container.controller
        setContent {
            val state by controller.state.collectAsStateWithLifecycle()
            val settings by controller.settings.collectAsStateWithLifecycle()
            val backgroundImage = rememberBackgroundImage(
                enabled = settings.backgroundImageEnabled,
                revision = settings.backgroundImageRevision,
            )
            val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
            val scope = rememberCoroutineScope()
            val context = LocalContext.current
            var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
            val ticking = state.status == TimerStatus.RUNNING &&
                lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
            val keepScreenOn = settings.keepScreenOn && state.status == TimerStatus.RUNNING
            SideEffect {
                window.decorView.keepScreenOn = keepScreenOn
            }
            LaunchedEffect(ticking) {
                while (ticking) {
                    nowElapsed = SystemClock.elapsedRealtime()
                    delay(200)
                }
                nowElapsed = SystemClock.elapsedRealtime()
            }

            fun runCommand(command: TimerCommand) {
                scope.launch {
                    val result = controller.execute(command)
                    if (!result.ok) {
                        Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            BackHandler { finish() }
            FocusIsleTheme(themeMode = com.focusisle.timer.data.ThemeMode.DARK) {
                LockScreenContent(
                    state = state,
                    nowElapsedMs = nowElapsed,
                    keepScreenOn = keepScreenOn,
                    backgroundImage = backgroundImage,
                    onPrimary = {
                        runCommand(
                            when (state.status) {
                                TimerStatus.RUNNING -> TimerCommand.Pause
                                TimerStatus.PAUSED, TimerStatus.READY -> TimerCommand.Resume
                                TimerStatus.IDLE -> TimerCommand.Stop
                            },
                        )
                    },
                    onSkip = { runCommand(TimerCommand.Skip) },
                    onStop = { runCommand(TimerCommand.Stop) },
                    onClose = { finish() },
                    onOpenApp = {
                        startActivity(
                            Intent(this@LockScreenActivity, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            },
                        )
                        finish()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppVisibility.resume(this)
        enterImmersiveMode()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        LockScreenPrompt.cancel(this)
    }

    override fun onPause() {
        AppVisibility.pause(this)
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        finish()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
private fun LockScreenContent(
    state: TimerState,
    nowElapsedMs: Long,
    keepScreenOn: Boolean,
    backgroundImage: ImageBitmap?,
    onPrimary: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onOpenApp: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val active = state.status != TimerStatus.IDLE
    val remaining = state.remainingAt(nowElapsedMs)
    val progress = state.progressAt(nowElapsedMs)
    val accent = when {
        active && state.status == TimerStatus.PAUSED -> colors.onSurfaceVariant
        active && state.phase.isBreak -> colors.secondary
        else -> colors.primary
    }
    val timeText = TimeFormat.clock(remaining)
    val fontSize = if (timeText.length > 5) 84.sp else 112.sp
    val label = state.label.ifBlank {
        when (state.mode) {
            TimerMode.COUNTDOWN -> "倒计时"
            TimerMode.POMODORO -> "专注时刻"
            TimerMode.PLAN -> state.planLabel.ifBlank { "计划队列" }
        }
    }
    val planCurrent = if (state.mode == TimerMode.PLAN && state.planSteps.isNotEmpty()) {
        state.planIndex.coerceIn(0, state.planSteps.size - 1) + 1
    } else {
        null
    }
    val planTotal = state.planSteps.size
    val phaseText = when (state.status) {
        TimerStatus.RUNNING -> when (state.phase) {
            TimerPhase.COUNTDOWN -> "倒计时中"
            TimerPhase.FOCUS -> "专注中"
            TimerPhase.SHORT_BREAK -> "短休息中"
            TimerPhase.LONG_BREAK -> "长休息中"
            TimerPhase.PLAN -> if (planCurrent != null) "计划 $planCurrent/$planTotal 进行中" else "计划进行中"
        }

        TimerStatus.PAUSED -> if (planCurrent != null) "已暂停 · 第 $planCurrent/$planTotal 格" else "已暂停"
        TimerStatus.READY -> if (planCurrent != null) {
            "待开始 · 第 $planCurrent/$planTotal 格"
        } else {
            "待开始 · ${state.phase.displayName}"
        }

        TimerStatus.IDLE -> ""
    }
    val (lyric, nextLyric) = lyricLines(state)
    val primaryLabel = when (state.status) {
        TimerStatus.RUNNING -> "暂停"
        TimerStatus.PAUSED -> "继续"
        TimerStatus.READY -> when {
            state.mode == TimerMode.PLAN -> "开始下一步"
            state.phase == TimerPhase.FOCUS -> "开始专注"
            else -> "开始休息"
        }
        TimerStatus.IDLE -> "打开计时岛"
    }
    val primaryIcon = if (state.status == TimerStatus.RUNNING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF061C2E), Color(0xFF04111E), Color(0xFF020812)),
                ),
            ),
    ) {
        val picture = backgroundImage
        if (picture != null) {
            Image(
                bitmap = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xB804111E),
                                Color(0xDD04111E),
                                Color(0xF0020812),
                            ),
                        ),
                    ),
            )
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val topGlowCenter = Offset(size.width * 0.86f, size.height * 0.13f)
            val topGlowRadius = size.width * 0.9f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(colors.primary.copy(alpha = 0.23f), Color.Transparent),
                    center = topGlowCenter,
                    radius = topGlowRadius,
                ),
                radius = topGlowRadius,
                center = topGlowCenter,
            )
            val bottomGlowCenter = Offset(size.width * 0.08f, size.height * 0.88f)
            val bottomGlowRadius = size.width * 0.85f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(colors.secondary.copy(alpha = 0.12f), Color.Transparent),
                    center = bottomGlowCenter,
                    radius = bottomGlowRadius,
                ),
                radius = bottomGlowRadius,
                center = bottomGlowCenter,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 36.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                    contentColor = colors.onSurface,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.primary),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("计时岛 · 锁屏投放", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.05f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "退出锁屏投放", tint = colors.onSurfaceVariant)
                    }
                }
            }

            if (active) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.14f),
                        contentColor = accent,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(phaseText, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = timeText,
                        style = TextStyle(
                            color = colors.onSurface,
                            fontSize = fontSize,
                            lineHeight = fontSize * 1.06f,
                            fontWeight = FontWeight.Light,
                            letterSpacing = (-1.5).sp,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(20.dp))
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    ) {
                        val radius = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.10f),
                            cornerRadius = radius,
                        )
                        if (progress > 0f) {
                            drawRoundRect(
                                color = accent,
                                size = Size(size.width * progress.coerceIn(0f, 1f), size.height),
                                cornerRadius = radius,
                            )
                        }
                    }
                    Spacer(Modifier.height(30.dp))
                    Text(
                        text = lyric,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = nextLyric,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )
                }

                Button(
                    onClick = onPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp),
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Icon(primaryIcon, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(primaryLabel, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.mode == TimerMode.POMODORO) {
                        LockSecondaryAction(
                            text = "跳过阶段",
                            icon = Icons.Rounded.SkipNext,
                            onClick = onSkip,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    LockSecondaryAction(
                        text = if (state.mode == TimerMode.PLAN) "结束计划" else "结束",
                        icon = Icons.Rounded.Stop,
                        onClick = onStop,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "按电源键锁屏后仍可显示 · 不会自动解锁设备" +
                        if (keepScreenOn) " · 计时中保持屏幕常亮" else "",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.68f),
                )
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Surface(
                        modifier = Modifier.size(126.dp),
                        shape = CircleShape,
                        color = colors.primary.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.20f)),
                        contentColor = colors.primary,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(52.dp))
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                    Text(
                        text = if (state.totalMs > 0L) "这一段结束了" else "此刻没有进行中的计时",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "回到计时岛，安排下一段倒计时、番茄钟或计划队列。",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Button(
                    onClick = onOpenApp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp),
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("打开计时岛", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "锁屏投放只显示计时信息，不会解锁设备。",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.68f),
                )
            }
        }
    }
}

@Composable
private fun LockSecondaryAction(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(17.dp),
        color = Color.White.copy(alpha = 0.06f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun lyricLines(state: TimerState): Pair<String, String> = when (state.status) {
    TimerStatus.RUNNING -> when (state.mode) {
        TimerMode.COUNTDOWN -> "此刻，把注意力留给眼前" to "时间到后，去做计划好的下一件事"
        TimerMode.PLAN -> {
            val next = state.planSteps.getOrNull(state.planIndex + 1)
            if (next != null) {
                "此刻，只走好这一格" to "下一格：${next.label} · ${TimeFormat.clock(next.durationMs)}"
            } else {
                "这是今晚计划的最后一格" to "走完它，整条队列就完成了"
            }
        }

        TimerMode.POMODORO -> when (state.phase) {
            TimerPhase.FOCUS -> {
                val longBreak = state.cycleFocusCompleted + 1 >= state.plan.roundsBeforeLongBreak
                "此刻，只做这一件事" to if (longBreak) {
                    "完成后，好好长休息一下"
                } else {
                    "完成后，给自己几分钟休息"
                }
            }

            TimerPhase.SHORT_BREAK -> "抬起头，看看远处" to "下一轮专注，会从更清醒的地方开始"
            TimerPhase.LONG_BREAK -> "慢下来，让注意力真正恢复" to "下一轮专注，会从更清醒的地方开始"
            TimerPhase.COUNTDOWN -> "此刻，把注意力留给眼前" to "时间到后，去做计划好的下一件事"
            TimerPhase.PLAN -> "此刻，只走好这一格" to "一格一格来"
        }
    }

    TimerStatus.PAUSED -> if (state.mode == TimerMode.PLAN) {
        val current = state.planIndex.coerceIn(0, maxOf(state.planSteps.lastIndex, 0)) + 1
        "计划停在这里，等你回来" to "继续后从第 $current/${state.planSteps.size} 格接着走"
    } else {
        "时间停在这里，等你回来" to "继续之后，倒计时会接着走"
    }

    TimerStatus.READY -> if (state.mode == TimerMode.PLAN) {
        val current = state.planIndex.coerceIn(0, maxOf(state.planSteps.lastIndex, 0)) + 1
        "第 $current/${state.planSteps.size} 格已经准备好" to "点开始，接着下一格"
    } else {
        "${state.phase.displayName}已经准备好" to "按下开始，让时间继续流动"
    }

    TimerStatus.IDLE -> "" to ""
}
