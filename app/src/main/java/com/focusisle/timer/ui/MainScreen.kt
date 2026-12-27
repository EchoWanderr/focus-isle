package com.focusisle.timer.ui

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusisle.timer.core.TimerCommand
import com.focusisle.timer.core.TimerController
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.data.UsageStats
import com.focusisle.timer.domain.TimeFormat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

private val PRESET_MINUTES = listOf(5, 15, 25, 45)
private val END_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun MainScreen(
    state: TimerState,
    settings: AppSettings,
    stats: UsageStats,
    ready: Boolean,
    notificationsAllowed: Boolean,
    exactAlarmsAllowed: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLockScreen: (() -> Unit)?,
    controller: TimerController,
    onMessage: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val active = state.status != TimerStatus.IDLE
    var idleModeName by rememberSaveable { mutableStateOf(TimerMode.COUNTDOWN.name) }
    val idleMode = runCatching { TimerMode.valueOf(idleModeName) }
        .getOrDefault(TimerMode.COUNTDOWN)
        .let { if (it == TimerMode.PLAN) TimerMode.COUNTDOWN else it }
    val mode = if (active) state.mode else idleMode
    var countdownLabel by rememberSaveable { mutableStateOf("") }
    var pomodoroLabel by rememberSaveable { mutableStateOf("") }
    var labelsTouched by rememberSaveable { mutableStateOf(false) }
    var showDurationSheet by rememberSaveable { mutableStateOf(false) }
    var showPlanSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(ready) {
        if (ready && !labelsTouched) {
            if (countdownLabel.isBlank()) countdownLabel = settings.countdownLabel
            if (pomodoroLabel.isBlank()) pomodoroLabel = settings.pomodoroLabel
        }
    }

    val ticking = state.status == TimerStatus.RUNNING
    val nowElapsed by produceState(SystemClock.elapsedRealtime(), ticking) {
        value = SystemClock.elapsedRealtime()
        while (ticking) {
            delay(200)
            value = SystemClock.elapsedRealtime()
        }
    }
    val fallbackDurationMs = if (mode == TimerMode.COUNTDOWN) {
        settings.countdownSeconds * 1000L
    } else {
        settings.pomodoroPlan.focusMs
    }
    val remainingMs = if (active) state.remainingAt(nowElapsed) else fallbackDurationMs
    val progress = if (active) state.progressAt(nowElapsed) else 0f
    val accent = when {
        mode == TimerMode.POMODORO && active && state.phase.isBreak -> colors.secondary
        else -> colors.primary
    }
    val timeText = TimeFormat.clock(remainingMs)
    val ringStatus = when (state.status) {
        TimerStatus.IDLE -> "准备开始"
        TimerStatus.RUNNING -> "剩余时间"
        TimerStatus.PAUSED -> "已暂停"
        TimerStatus.READY -> "等待开始"
    }
    val phasePill = phasePillText(state, mode)
    val defaultFallbackLabel = when (mode) {
        TimerMode.COUNTDOWN -> "倒计时"
        TimerMode.POMODORO -> "番茄钟"
        TimerMode.PLAN -> state.planLabel.ifBlank { "计划队列" }
    }
    val shownLabel = if (active) {
        state.label.ifBlank { defaultFallbackLabel }
    } else {
        (if (mode == TimerMode.COUNTDOWN) countdownLabel else pomodoroLabel)
            .ifBlank { defaultFallbackLabel }
    }
    val contextText = activeContextText(state)
    val visibleModes = if (active && mode == TimerMode.PLAN) {
        listOf(TimerMode.COUNTDOWN, TimerMode.POMODORO, TimerMode.PLAN)
    } else {
        listOf(TimerMode.COUNTDOWN, TimerMode.POMODORO)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 24.dp),
    ) {
        MainTopBar(onOpenSettings = onOpenSettings)
        Spacer(Modifier.height(16.dp))
        ModeToggle(
            selected = mode,
            enabled = !active,
            modes = visibleModes,
            onSelect = { idleModeName = it.name },
        )
        if (!notificationsAllowed) {
            Spacer(Modifier.height(10.dp))
            PermissionBanner(
                text = "通知未开启，锁屏和顶部胶囊无法显示",
                actionLabel = "去开启",
                onOpen = onRequestNotifications,
            )
        }
        if (!exactAlarmsAllowed) {
            Spacer(Modifier.height(10.dp))
            PermissionBanner(
                text = "精确闹钟未授权，锁屏后结束时间可能延后",
                actionLabel = "去授权",
                onOpen = onOpenExactAlarmSettings,
            )
        }
        Spacer(Modifier.height(16.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(34.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.07f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.surface.copy(alpha = 0.94f),
                                colors.surfaceVariant.copy(alpha = 0.46f),
                            ),
                        ),
                    )
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PhaseBadge(text = phasePill, accent = accent)
                Spacer(Modifier.height(6.dp))
                TimerDial(
                    progress = progress,
                    timeText = timeText,
                    statusText = ringStatus,
                    accent = accent,
                    modifier = Modifier.size(248.dp),
                )
                Spacer(Modifier.height(2.dp))
                if (active) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = shownLabel,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    LabelEditor(
                        value = shownLabel,
                        placeholder = "给这段时间起个名字",
                        accent = accent,
                        onChange = {
                            labelsTouched = true
                            if (mode == TimerMode.COUNTDOWN) countdownLabel = it else pomodoroLabel = it
                        },
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (!active) {
            if (mode == TimerMode.COUNTDOWN) {
                CountdownPresets(
                    currentSeconds = settings.countdownSeconds,
                    onPreset = { seconds ->
                        scope.launch {
                            val result = controller.updateSettings { it.copy(countdownSeconds = seconds) }
                            if (!result.ok) onMessage(result.message)
                        }
                    },
                    onCustom = { showDurationSheet = true },
                )
            } else {
                PomodoroSummary(
                    plan = settings.pomodoroPlan,
                    onClick = { showPlanSheet = true },
                )
            }
        } else {
            Text(
                text = contextText,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(14.dp))
        PrimaryTimerButton(
            state = state,
            mode = mode,
            onClick = {
                scope.launch {
                    val command: TimerCommand = when (state.status) {
                        TimerStatus.IDLE -> if (mode == TimerMode.COUNTDOWN) {
                            TimerCommand.StartCountdown(
                                durationMs = settings.countdownSeconds * 1000L,
                                label = countdownLabel,
                            )
                        } else {
                            TimerCommand.StartPomodoro(
                                plan = settings.pomodoroPlan,
                                label = pomodoroLabel,
                            )
                        }

                        TimerStatus.RUNNING -> TimerCommand.Pause
                        TimerStatus.PAUSED, TimerStatus.READY -> TimerCommand.Resume
                    }
                    val result = controller.execute(command)
                    if (!result.ok) onMessage(result.message)
                }
            },
        )

        if (active) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onOpenLockScreen != null) {
                    TonalAction(
                        text = "锁屏投放",
                        onClick = onOpenLockScreen,
                        modifier = Modifier.weight(1f),
                        icon = {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
                if (state.mode == TimerMode.POMODORO) {
                    TonalAction(
                        text = "跳过阶段",
                        onClick = {
                            scope.launch {
                                val result = controller.execute(TimerCommand.Skip)
                                if (!result.ok) onMessage(result.message)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        icon = {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                }
                TonalAction(
                    text = if (state.mode == TimerMode.PLAN) "结束计划" else "结束",
                    onClick = {
                        scope.launch {
                            val result = controller.execute(TimerCommand.Stop)
                            if (!result.ok) onMessage(result.message)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    icon = {
                        Icon(
                            Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }

        if (state.planSteps.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            PlanQueueCard(
                state = state,
                onClearFinished = {
                    scope.launch {
                        val result = controller.execute(TimerCommand.StopPlan)
                        if (!result.ok) onMessage(result.message)
                    }
                },
            )
        }

        Spacer(Modifier.height(16.dp))
        TodayStatsCard(stats)
    }

    if (showDurationSheet) {
        DurationPickerSheet(
            currentSeconds = settings.countdownSeconds,
            onDismiss = { showDurationSheet = false },
            onConfirm = { seconds ->
                showDurationSheet = false
                scope.launch {
                    val result = controller.updateSettings { it.copy(countdownSeconds = seconds) }
                    if (!result.ok) onMessage(result.message)
                }
            },
        )
    }
    if (showPlanSheet) {
        PomodoroConfigSheet(
            initialPlan = settings.pomodoroPlan,
            onDismiss = { showPlanSheet = false },
            onConfirm = { plan ->
                showPlanSheet = false
                scope.launch {
                    val result = controller.updateSettings { it.copy(pomodoroPlan = plan) }
                    if (!result.ok) onMessage(result.message)
                }
            },
        )
    }
}

@Composable
private fun MainTopBar(onOpenSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(14.dp),
            color = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("计时岛", style = MaterialTheme.typography.titleLarge)
            Text(
                "专注此刻，剩下的交给时间",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Surface(
            shape = CircleShape,
            color = colors.surfaceVariant.copy(alpha = 0.50f),
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        ) {
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "设置", tint = colors.onSurface)
            }
        }
    }
}

@Composable
private fun ModeToggle(
    selected: TimerMode,
    enabled: Boolean,
    modes: List<TimerMode>,
    onSelect: (TimerMode) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.30f)),
    ) {
        Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            modes.forEach { mode ->
                val isSelected = selected == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) colors.primary else Color.Transparent)
                        .clickable(enabled = enabled) { onSelect(mode) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mode.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        color = when {
                            isSelected -> colors.onPrimary
                            enabled -> colors.onSurfaceVariant
                            else -> colors.onSurfaceVariant.copy(alpha = 0.55f)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionBanner(
    text: String,
    actionLabel: String,
    onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.secondaryContainer.copy(alpha = 0.72f),
        contentColor = colors.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = onOpen) {
                Text(actionLabel, color = colors.onSecondaryContainer, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PhaseBadge(text: String, accent: Color) {
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f),
        contentColor = accent,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(Modifier.width(7.dp))
            Text(text = text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun TimerDial(
    progress: Float,
    timeText: String,
    statusText: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 260),
        label = "timer-progress",
    )
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 11.dp.toPx()
            val inset = strokeWidth / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            if (animatedProgress > 0.001f) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
                val angle = Math.toRadians((-90f + 360f * animatedProgress).toDouble())
                val radius = arcSize.width / 2f
                val centerX = center.x + cos(angle).toFloat() * radius
                val centerY = center.y + sin(angle).toFloat() * radius
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = strokeWidth * 0.24f,
                    center = Offset(centerX, centerY),
                )
            } else {
                drawCircle(
                    color = accent.copy(alpha = 0.50f),
                    radius = strokeWidth * 0.28f,
                    center = Offset(center.x, inset),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = timeText,
                style = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = if (timeText.length > 5) 48.sp else 62.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.5).sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LabelEditor(
    value: String,
    placeholder: String,
    accent: Color,
    onChange: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.onSurface.copy(alpha = 0.04f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.32f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    if (next.length <= 60) onChange(next.replace('\n', ' '))
                },
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 13.dp),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = colors.onSurface,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
                cursorBrush = SolidColor(accent),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.Center) {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant.copy(alpha = 0.75f),
                            )
                        }
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(17.dp))
        }
    }
}

@Composable
private fun CountdownPresets(
    currentSeconds: Int,
    onPreset: (Int) -> Unit,
    onCustom: () -> Unit,
) {
    val isPreset = PRESET_MINUTES.any { it * 60 == currentSeconds }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PRESET_MINUTES.forEach { minutes ->
            PillChip(
                text = "$minutes 分钟",
                selected = currentSeconds == minutes * 60,
                onClick = { onPreset(minutes * 60) },
            )
        }
        PillChip(
            text = if (isPreset) "自定义" else "自定义 · ${TimeFormat.clock(currentSeconds * 1000L)}",
            selected = !isPreset,
            onClick = onCustom,
        )
    }
}

@Composable
private fun PomodoroSummary(plan: PomodoroPlan, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = colors.surfaceVariant.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.30f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "专注 ${(plan.focusMs / 60_000L).toInt()} 分 · 短休 ${(plan.shortBreakMs / 60_000L).toInt()} 分 · 长休 ${(plan.longBreakMs / 60_000L).toInt()} 分 · 每 ${plan.roundsBeforeLongBreak} 轮",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "调整",
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun PrimaryTimerButton(
    state: TimerState,
    mode: TimerMode,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val (label, icon) = when (state.status) {
        TimerStatus.IDLE -> if (mode == TimerMode.COUNTDOWN) "开始倒计时" to Icons.Rounded.PlayArrow else "开始番茄钟" to Icons.Rounded.PlayArrow
        TimerStatus.RUNNING -> "暂停" to Icons.Rounded.Pause
        TimerStatus.PAUSED -> "继续" to Icons.Rounded.PlayArrow
        TimerStatus.READY -> when {
            state.mode == TimerMode.PLAN -> "开始下一步" to Icons.Rounded.PlayArrow
            state.phase == TimerPhase.FOCUS -> "开始专注" to Icons.Rounded.PlayArrow
            else -> "开始休息" to Icons.Rounded.PlayArrow
        }
    }
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 1.dp, pressedElevation = 0.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun TodayStatsCard(stats: UsageStats) {
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now().toString()
    val isToday = stats.dayKey == today
    val countdowns = if (isToday) stats.countdownsCompletedToday else 0
    val focusRounds = if (isToday) stats.focusRoundsCompletedToday else 0
    val focusMinutes = if (isToday) stats.focusSecondsToday / 60L else 0L
    val title = when {
        focusRounds == 0 && countdowns == 0 -> "今天还没有完成记录"
        focusRounds > 0 && countdowns > 0 -> "今日专注 $focusRounds 轮 · $focusMinutes 分钟 · 倒计时 $countdowns 次"
        focusRounds > 0 -> "今日专注 $focusRounds 轮 · $focusMinutes 分钟"
        else -> "今日完成 $countdowns 次倒计时"
    }
    val subtitle = when {
        focusRounds == 0 && countdowns == 0 -> "设定一个小目标，然后按下开始"
        focusRounds > 0 -> "专注的时间正在累积"
        else -> "每一次按时完成都值得记录"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.surface.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.30f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(15.dp),
                color = colors.primaryContainer.copy(alpha = 0.78f),
                contentColor = colors.onPrimaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PlanQueueCard(
    state: TimerState,
    onClearFinished: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val steps = state.planSteps
    if (steps.isEmpty()) return
    val total = steps.size
    val activePlan = state.status != TimerStatus.IDLE && state.mode == TimerMode.PLAN
    val finishedAll = state.status == TimerStatus.IDLE &&
        state.mode == TimerMode.PLAN &&
        state.planIndex >= total
    val completedCount = if (finishedAll) total else state.planIndex.coerceIn(0, total)
    val currentIndex = if (activePlan) state.planIndex.coerceIn(0, total - 1) else -1
    val currentAccent = when (state.status) {
        TimerStatus.PAUSED -> colors.secondary
        TimerStatus.READY -> colors.tertiary
        else -> colors.primary
    }
    val statusLabel = when (state.status) {
        TimerStatus.RUNNING -> "进行中"
        TimerStatus.PAUSED -> "已暂停"
        TimerStatus.READY -> "等待继续"
        TimerStatus.IDLE -> "已完成"
    }
    val statusColor = when (state.status) {
        TimerStatus.PAUSED -> colors.secondary
        TimerStatus.READY -> colors.tertiary
        else -> colors.primary
    }
    val advanceHint = when {
        activePlan && state.planAutoAdvance -> " · 自动推进"
        activePlan -> " · 每格结束后等待继续"
        else -> ""
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = colors.surface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.32f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "计划队列",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        state.planLabel.ifBlank { "计划队列" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "已完成 $completedCount / $total 格$advanceHint",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = statusColor.copy(alpha = 0.14f),
                    contentColor = statusColor,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(statusLabel, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            steps.forEachIndexed { index, step ->
                val done = index < completedCount
                val current = activePlan && index == currentIndex
                val rowBackground = when {
                    current -> currentAccent.copy(alpha = 0.14f)
                    done -> colors.primary.copy(alpha = 0.06f)
                    else -> Color.Transparent
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(rowBackground)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (done) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(colors.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = "已完成",
                                tint = colors.onPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(if (current) currentAccent.copy(alpha = 0.16f) else Color.Transparent)
                                .border(
                                    1.dp,
                                    if (current) currentAccent else colors.outlineVariant,
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (current) currentAccent else colors.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = step.label,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = when {
                                current -> colors.onSurface
                                done -> colors.onSurfaceVariant
                                else -> colors.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (current) {
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = when (state.status) {
                                    TimerStatus.RUNNING -> "正在计时"
                                    TimerStatus.PAUSED -> "已暂停"
                                    TimerStatus.READY -> "等待继续后开始"
                                    TimerStatus.IDLE -> ""
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = currentAccent,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = TimeFormat.clock(step.durationMs),
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = if (current) currentAccent else colors.onSurfaceVariant,
                    )
                }
            }
            if (finishedAll) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "整条队列已完成",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    TextButton(onClick = onClearFinished) {
                        Text("清除记录")
                    }
                }
            }
        }
    }
}

private fun phasePillText(state: TimerState, mode: TimerMode): String {
    if (state.status != TimerStatus.IDLE &&
        state.mode == TimerMode.PLAN &&
        state.planSteps.isNotEmpty()
    ) {
        val total = state.planSteps.size
        val current = state.planIndex.coerceIn(0, total - 1) + 1
        return when (state.status) {
            TimerStatus.RUNNING -> "计划 $current/$total · 进行中"
            TimerStatus.PAUSED -> "计划 $current/$total · 已暂停"
            TimerStatus.READY -> "计划 $current/$total · 待开始"
            TimerStatus.IDLE -> "计划队列"
        }
    }
    return when (state.status) {
        TimerStatus.IDLE -> if (mode == TimerMode.COUNTDOWN) "倒计时" else "番茄钟"
        TimerStatus.RUNNING -> when (state.phase) {
            TimerPhase.COUNTDOWN -> "倒计时中"
            TimerPhase.FOCUS -> "专注中"
            TimerPhase.SHORT_BREAK -> "短休息中"
            TimerPhase.LONG_BREAK -> "长休息中"
            TimerPhase.PLAN -> "计划中"
        }

        TimerStatus.PAUSED -> "已暂停 · ${state.phase.displayName}"
        TimerStatus.READY -> "待开始 · ${state.phase.displayName}"
    }
}

private fun activeContextText(state: TimerState): String {
    if (state.status == TimerStatus.IDLE) return ""
    if (state.mode == TimerMode.PLAN) {
        val total = state.planSteps.size
        if (total == 0) return "计划队列"
        val index = state.planIndex.coerceIn(0, total - 1)
        val current = index + 1
        val next = state.planSteps.getOrNull(index + 1)
        return when (state.status) {
            TimerStatus.RUNNING -> if (next != null) {
                "计划 $current/$total · 下一步：${next.label}"
            } else {
                "计划 $current/$total · 最后一格"
            }

            TimerStatus.PAUSED -> "第 $current/$total 格已暂停 · 剩余 ${TimeFormat.clock(state.remainingMs)}"
            TimerStatus.READY -> "下一格：${state.label} · ${TimeFormat.clock(state.remainingMs)} · 等待继续"
            TimerStatus.IDLE -> ""
        }
    }
    return when (state.status) {
        TimerStatus.RUNNING -> if (state.mode == TimerMode.COUNTDOWN) {
            val end = LocalTime.now().plusNanos(state.remainingMs * 1_000_000L).format(END_TIME_FORMAT)
            "预计 $end 结束"
        } else {
            when (state.phase) {
                TimerPhase.FOCUS -> {
                    val next = if (state.cycleFocusCompleted + 1 >= state.plan.roundsBeforeLongBreak) "长休息" else "短休息"
                    "第 ${state.focusCompletedTotal + 1} 轮专注 · 完成后$next"
                }

                TimerPhase.SHORT_BREAK -> "短休息 · 下一轮是专注"
                TimerPhase.LONG_BREAK -> "长休息 · 好好放松一下"
                TimerPhase.COUNTDOWN, TimerPhase.PLAN -> ""
            }
        }

        TimerStatus.PAUSED -> if (state.mode == TimerMode.COUNTDOWN) "时间已冻结，继续后接着倒计时" else "已暂停，继续后接着当前阶段"
        TimerStatus.READY -> "下一阶段：${state.phase.displayName} · ${TimeFormat.clock(state.remainingMs)}"
        TimerStatus.IDLE -> ""
    }
}
