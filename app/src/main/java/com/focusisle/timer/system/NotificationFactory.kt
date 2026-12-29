package com.focusisle.timer.system

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.focusisle.timer.LockScreenActivity
import com.focusisle.timer.MainActivity
import com.focusisle.timer.R
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.domain.TimeFormat
import com.focusisle.timer.core.TimerProgress

private data class PlanPosition(val current: Int, val total: Int, val nextLabel: String?)

class NotificationFactory(private val context: Context) {
    fun buildOngoing(
        state: TimerState,
        settings: AppSettings,
        exactAlarmsAvailable: Boolean,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
        nowWallMs: Long = System.currentTimeMillis(),
    ): Notification {
        if (state.status == TimerStatus.IDLE) {
            return buildBridgeIdle()
        }
        val remaining = state.remainingAt(nowElapsedMs)
        val label = state.label.ifBlank {
            when (state.mode) {
                TimerMode.COUNTDOWN -> "倒计时"
                TimerMode.POMODORO -> "番茄钟"
                TimerMode.PLAN -> state.planLabel.ifBlank { "计划队列" }
            }
        }
        val title = when (state.mode) {
            TimerMode.COUNTDOWN -> label
            TimerMode.POMODORO -> "${state.phase.displayName} · $label"
            TimerMode.PLAN -> label
        }
        val planPosition = if (state.mode == TimerMode.PLAN && state.planSteps.isNotEmpty()) {
            val current = state.planIndex.coerceIn(0, state.planSteps.size - 1) + 1
            val total = state.planSteps.size
            val nextLabel = state.planSteps.getOrNull(state.planIndex + 1)?.label
            PlanPosition(current, total, nextLabel)
        } else {
            null
        }
        val accentColor = if (state.mode == TimerMode.POMODORO && state.phase.isBreak) {
            SEAFOAM_COLOR
        } else {
            OCEAN_BLUE
        }
        val builder = baseBuilder(NotificationChannels.ONGOING, title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(accentColor)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        val wantsLiveUpdate = state.status == TimerStatus.RUNNING &&
            settings.liveUpdatesEnabled &&
            Build.VERSION.SDK_INT >= 36 &&
            AppPermissions.liveUpdatesPermissionGranted(context)
        if (wantsLiveUpdate) {
            applyLiveUpdate(
                builder = builder,
                progress = state.progressAt(nowElapsedMs),
                accentColor = accentColor,
                shortText = "剩余 ${TimeFormat.shortMinutes(remaining)}",
            )
        } else {
            builder.setProgress(
                TimerProgress.MAX,
                TimerProgress.bucket(state.progressAt(nowElapsedMs)),
                false,
            )
        }

        when (state.status) {
            TimerStatus.RUNNING -> {
                val contentText = when (state.mode) {
                    TimerMode.PLAN -> {
                        val position = planPosition
                        if (position == null) {
                            "计划队列进行中"
                        } else {
                            "计划 ${position.current}/${position.total} 进行中" +
                                if (position.nextLabel != null) " · 下一步：${position.nextLabel}" else ""
                        }
                    }
                    TimerMode.COUNTDOWN -> "倒计时进行中"
                    TimerMode.POMODORO -> "${state.phase.displayName}进行中"
                }
                builder
                    .setContentText(contentText)
                    .setWhen(nowWallMs + remaining)
                    .setShowWhen(true)
                    .setUsesChronometer(true)
                    .setChronometerCountDown(true)
                    .addAction(action(android.R.drawable.ic_media_pause, "暂停", FocusService.ACTION_PAUSE))
                    .addAction(lockScreenAction())
                if (state.mode == TimerMode.POMODORO) {
                    builder.addAction(action(android.R.drawable.ic_media_next, "跳过", FocusService.ACTION_SKIP))
                }
                builder.addAction(
                    action(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        if (state.mode == TimerMode.PLAN) "结束计划" else "停止",
                        FocusService.ACTION_STOP,
                    ),
                )
                if (!exactAlarmsAvailable) {
                    builder.setSubText("精确闹钟未授权，锁屏后可能延迟")
                }
            }

            TimerStatus.PAUSED -> {
                val pausedText = if (state.mode == TimerMode.PLAN) {
                    val position = planPosition
                    if (position == null) {
                        "计划队列已暂停 · 剩余 ${TimeFormat.clock(remaining)}"
                    } else {
                        "第 ${position.current}/${position.total} 格已暂停 · 剩余 ${TimeFormat.clock(remaining)}"
                    }
                } else {
                    "已暂停 · 剩余 ${TimeFormat.clock(remaining)}"
                }
                builder
                    .setContentText(pausedText)
                    .setShowWhen(false)
                    .setUsesChronometer(false)
                    .addAction(action(android.R.drawable.ic_media_play, "继续", FocusService.ACTION_RESUME))
                    .addAction(lockScreenAction())
                if (state.mode == TimerMode.POMODORO) {
                    builder.addAction(action(android.R.drawable.ic_media_next, "跳过", FocusService.ACTION_SKIP))
                }
                builder.addAction(
                    action(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        if (state.mode == TimerMode.PLAN) "结束计划" else "停止",
                        FocusService.ACTION_STOP,
                    ),
                )
            }

            TimerStatus.READY -> {
                val startLabel = when (state.mode) {
                    TimerMode.PLAN -> "开始下一步"
                    else -> if (state.phase == TimerPhase.FOCUS) "开始专注" else "开始休息"
                }
                val readyText = if (state.mode == TimerMode.PLAN) {
                    val position = planPosition
                    if (position == null) {
                        "计划队列已就绪 · ${TimeFormat.clock(remaining)} · 等待继续"
                    } else {
                        "第 ${position.current}/${position.total} 格已就绪 · ${TimeFormat.clock(remaining)} · 等待继续"
                    }
                } else {
                    "已就绪 · ${TimeFormat.clock(remaining)}"
                }
                builder
                    .setContentText(readyText)
                    .setShowWhen(false)
                    .setUsesChronometer(false)
                    .addAction(action(android.R.drawable.ic_media_play, startLabel, FocusService.ACTION_RESUME))
                    .addAction(lockScreenAction())
                if (state.mode == TimerMode.POMODORO) {
                    builder.addAction(action(android.R.drawable.ic_media_next, "跳过", FocusService.ACTION_SKIP))
                }
                builder.addAction(
                    action(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        if (state.mode == TimerMode.PLAN) "结束计划" else "停止",
                        FocusService.ACTION_STOP,
                    ),
                )
            }

            TimerStatus.IDLE -> Unit
        }
        return builder.build()
    }

    fun buildBridgeIdle(): Notification = baseBuilder(
        NotificationChannels.BRIDGE,
        "计时岛待命中",
    )
        .setContentText("Operit 控制已开启，等待本机指令")
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setVisibility(NotificationCompat.VISIBILITY_SECRET)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setColor(OCEAN_BLUE)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .build()

    fun buildCompletion(event: CompletionEvent, settings: AppSettings): Notification {
        val (title, text) = when (event.mode) {
            TimerMode.COUNTDOWN -> "倒计时结束" to "「${event.label.ifBlank { "倒计时" }}」已到时间"
            TimerMode.PLAN -> {
                val plan = event.planLabel.orEmpty().ifBlank { "计划队列" }
                val step = event.planStepLabel ?: event.label
                val index = event.planStepIndex ?: 0
                val total = event.planStepTotal ?: 0
                if (event.planFinished) {
                    "计划队列完成" to "「$plan」的全部 $total 步已完成，最后一步：$step"
                } else {
                    "计划第 $index/$total 格结束" to "「$plan」·「$step」已结束"
                }
            }

            TimerMode.POMODORO -> when (event.phase) {
                TimerPhase.FOCUS -> "专注完成" to "已完成第 ${event.completedRound} 轮专注，起来活动一下"
                TimerPhase.LONG_BREAK -> "长休息结束" to "准备好开始下一轮专注了吗？"
                else -> "短休息结束" to "准备好开始下一轮专注了吗？"
            }
        }
        return baseBuilder(NotificationChannels.completionChannelId(settings), title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setWhen(event.finishedAtEpochMs)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(OCEAN_BLUE)
            .setContentIntent(openAppIntent())
            .build()
    }

    private fun baseBuilder(channelId: String, title: String): NotificationCompat.Builder =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_island)
            .setContentTitle(title)
            .setContentIntent(openAppIntent())

    @RequiresApi(36)
    private fun applyLiveUpdate(
        builder: NotificationCompat.Builder,
        progress: Float,
        accentColor: Int,
        shortText: String,
    ) {
        val progressStyle = NotificationCompat.ProgressStyle()
            .setProgress(TimerProgress.bucket(progress))
            .setProgressSegments(
                listOf(NotificationCompat.ProgressStyle.Segment(TimerProgress.MAX).setColor(accentColor)),
            )
            // true keeps the not-yet-elapsed part visually distinct from the filled part.
            .setStyledByProgress(true)
        builder
            .setStyle(progressStyle)
            .setShortCriticalText(shortText)
            .setRequestPromotedOngoing(true)
    }

    private fun lockScreenAction(): NotificationCompat.Action {
        val intent = Intent(context, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_LOCK_SCREEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(
            android.R.drawable.ic_lock_lock,
            "锁屏展示",
            pendingIntent,
        ).build()
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            REQUEST_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun action(icon: Int, title: String, action: String): NotificationCompat.Action {
        val intent = Intent(context, FocusService::class.java).setAction(action)
        val pendingIntent = PendingIntent.getService(
            context,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(icon, title, pendingIntent).build()
    }

    companion object {
        const val NOTIFICATION_ID_ONGOING = 1001
        const val NOTIFICATION_ID_COMPLETION = 1002
        private const val REQUEST_OPEN_APP = 10
        private const val REQUEST_LOCK_SCREEN = 11
        private val OCEAN_BLUE = 0xFF6BD4FF.toInt()
        private val SEAFOAM_COLOR = 0xFF67E0D0.toInt()
    }
}
