package com.focusisle.timer.system

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.focusisle.timer.FocusIsleApp
import com.focusisle.timer.core.CommandResult
import com.focusisle.timer.core.TimerCommand
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.CapsuleMode
import com.focusisle.timer.data.TimerMode
import com.focusisle.timer.data.TimerPhase
import com.focusisle.timer.data.TimerStatus
import com.focusisle.timer.domain.TimeFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that owns the ongoing notification. It does not keep its own clock: all
 * state and completion decisions stay in TimerController. Notification actions are routed here.
 */
class FocusService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: FocusIsleApp
    private lateinit var overlay: CapsuleOverlay
    private var foregroundStarted = false
    private var observing = false
    private var tickerJob: Job? = null
    private var lastLiveBucket: Int? = null

    override fun onCreate() {
        super.onCreate()
        app = application as FocusIsleApp
        overlay = CapsuleOverlay(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val command = when (intent?.action) {
            ACTION_PAUSE -> TimerCommand.Pause
            ACTION_RESUME -> TimerCommand.Resume
            ACTION_SKIP -> TimerCommand.Skip
            ACTION_STOP -> TimerCommand.Stop
            else -> null
        }
        if (!foregroundStarted) startForegroundNow()
        if (command != null) {
            scope.launch {
                val result = app.container.controller.execute(command)
                if (!result.ok) android.util.Log.w(TAG, "Notification action failed: ${result.message}")
            }
        }
        if (!observing) {
            observing = true
            observeState()
            startTicker()
        }
        return START_STICKY
    }

    private fun startForegroundNow() {
        if (foregroundStarted) return
        val state = app.container.controller.state.value
        val settings = app.container.controller.settings.value
        val notification = app.container.notificationFactory.buildOngoing(
            state = state,
            settings = settings,
            exactAlarmsAvailable = app.container.alarmScheduler.canScheduleExact(),
        )
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NotificationFactory.NOTIFICATION_ID_ONGOING, notification, type)
            foregroundStarted = true
        } catch (failure: Exception) {
            android.util.Log.w(TAG, "startForeground failed: ${failure.message}")
            stopSelf()
        }
    }

    private fun observeState() {
        scope.launch {
            combine(
                app.container.controller.state,
                app.container.controller.settings,
            ) { state, settings -> state to settings }
                .collect { (state, settings) ->
                    if (state.status == TimerStatus.IDLE && !settings.bridgeEnabled) {
                        stopSelf()
                        return@collect
                    }
                    if (!foregroundStarted) {
                        startForegroundNow()
                    } else {
                        app.container.notifications.postOngoing(
                            state = state,
                            settings = settings,
                            exactAlarmsAvailable = app.container.alarmScheduler.canScheduleExact(),
                        )
                    }
                    lastLiveBucket = if (state.status == TimerStatus.RUNNING) {
                        minuteBucket(state.remainingAt(SystemClock.elapsedRealtime()))
                    } else {
                        null
                    }
                    syncOverlay(state, settings)
                    syncBridge(settings)
                }
        }
    }

    private fun syncBridge(settings: AppSettings) {
        if (settings.bridgeEnabled) {
            app.container.bridge.ensureServer(settings.bridgePort)
        } else {
            app.container.bridge.stopServer()
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                // System alarms set with setExactAndAllowWhileIdle are throttled to at most one
                // every 5 seconds per app outside Doze, so a chain of short plan steps could lag.
                // While the process is awake, reconcile right at the boundary; the exact alarm
                // stays scheduled as the backstop for Doze and process death.
                val before = app.container.controller.state.value
                val waitMs = if (before.status == TimerStatus.RUNNING) {
                    (before.endAtElapsedMs - SystemClock.elapsedRealtime()).coerceIn(20L, 500L)
                } else {
                    500L
                }
                delay(waitMs)
                if (before.status == TimerStatus.RUNNING) {
                    app.container.controller.reconcileNow()
                }
                val state = app.container.controller.state.value
                val settings = app.container.controller.settings.value
                if (state.status == TimerStatus.IDLE && !settings.bridgeEnabled) continue
                if (state.status == TimerStatus.RUNNING) {
                    val remaining = state.remainingAt(SystemClock.elapsedRealtime())
                    val bucket = minuteBucket(remaining)
                    if (settings.liveUpdatesEnabled &&
                        Build.VERSION.SDK_INT >= 36 &&
                        AppPermissions.liveUpdatesPermissionGranted(this@FocusService) &&
                        bucket != lastLiveBucket
                    ) {
                        lastLiveBucket = bucket
                        app.container.notifications.postOngoing(
                            state = state,
                            settings = settings,
                            exactAlarmsAvailable = app.container.alarmScheduler.canScheduleExact(),
                        )
                    }
                }
                syncOverlay(state, settings)
            }
        }
    }

    private fun syncOverlay(state: com.focusisle.timer.data.TimerState, settings: com.focusisle.timer.data.AppSettings) {
        if (state.status == TimerStatus.IDLE ||
            settings.capsuleMode == CapsuleMode.OFF ||
            !AppPermissions.overlayAllowed(this)
        ) {
            overlay.hide()
            return
        }
        val promoted = state.status == TimerStatus.RUNNING &&
            settings.liveUpdatesEnabled &&
            AppPermissions.ongoingPromoted(this) == true
        val shouldShow = when (settings.capsuleMode) {
            CapsuleMode.ALWAYS -> true
            CapsuleMode.AUTO -> !promoted && !AppVisibility.isVisible
            CapsuleMode.OFF -> false
        }
        if (!shouldShow) {
            overlay.hide()
            return
        }
        val time = TimeFormat.clock(state.remainingAt(SystemClock.elapsedRealtime()))
        val phaseName = when (state.phase) {
            TimerPhase.COUNTDOWN -> "倒计时"
            TimerPhase.FOCUS -> "专注"
            TimerPhase.SHORT_BREAK -> "短休息"
            TimerPhase.LONG_BREAK -> "长休息"
            TimerPhase.PLAN -> "计划"
        }
        val planPosition = if (state.mode == TimerMode.PLAN && state.planSteps.isNotEmpty()) {
            val current = state.planIndex.coerceIn(0, state.planSteps.size - 1) + 1
            current to state.planSteps.size
        } else {
            null
        }
        val text = when (state.status) {
            TimerStatus.RUNNING -> if (planPosition != null) {
                "计划 ${planPosition.first}/${planPosition.second} · $time"
            } else {
                "$phaseName · $time"
            }

            TimerStatus.PAUSED -> if (planPosition != null) {
                "已暂停 · 第 ${planPosition.first}/${planPosition.second} 格 · $time"
            } else {
                "已暂停 · $time"
            }

            TimerStatus.READY -> if (planPosition != null) {
                "第 ${planPosition.first}/${planPosition.second} 格待开始 · $time"
            } else {
                "${phaseName}待开始 · $time"
            }

            TimerStatus.IDLE -> ""
        }
        val accent = when {
            state.status == TimerStatus.PAUSED -> MUTED_COLOR
            state.phase.isBreak -> AMBER_COLOR
            else -> MINT_COLOR
        }
        overlay.show(text, accent, "计时岛，$text")
    }

    override fun onDestroy() {
        scope.cancel()
        app.container.bridge.stopServer()
        overlay.destroy()
        if (foregroundStarted) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_SYNC = "com.focusisle.timer.action.SYNC"
        const val ACTION_PAUSE = "com.focusisle.timer.action.PAUSE"
        const val ACTION_RESUME = "com.focusisle.timer.action.RESUME"
        const val ACTION_SKIP = "com.focusisle.timer.action.SKIP"
        const val ACTION_STOP = "com.focusisle.timer.action.STOP"
        private const val TAG = "FocusIsleService"
        private val MINT_COLOR = 0xFF6BD4FF.toInt()
        private val AMBER_COLOR = 0xFF67E0D0.toInt()
        private val MUTED_COLOR = 0xFF9EB8C8.toInt()

        private fun minuteBucket(remainingMs: Long): Int =
            ((remainingMs.coerceAtLeast(0L) + 59_999L) / 60_000L).toInt()

        fun start(context: Context) {
            val intent = Intent(context, FocusService::class.java).setAction(ACTION_SYNC)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
