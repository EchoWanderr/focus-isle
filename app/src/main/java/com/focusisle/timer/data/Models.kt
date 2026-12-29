package com.focusisle.timer.data

import kotlinx.serialization.Serializable

@Serializable
enum class TimerStatus { IDLE, RUNNING, PAUSED, READY }

@Serializable
enum class TimerMode(val displayName: String) {
    COUNTDOWN("倒计时"),
    POMODORO("番茄钟"),
    PLAN("计划"),
}

@Serializable
enum class TimerPhase(val wire: String, val displayName: String) {
    COUNTDOWN("countdown", "倒计时"),
    FOCUS("focus", "专注"),
    SHORT_BREAK("short_break", "短休息"),
    LONG_BREAK("long_break", "长休息"),
    PLAN("plan", "计划步骤");

    val isBreak: Boolean get() = this == SHORT_BREAK || this == LONG_BREAK
}

@Serializable
enum class CapsuleMode(val displayName: String) {
    AUTO("自动"),
    ALWAYS("始终显示"),
    OFF("关闭"),
}

@Serializable
enum class ThemeMode(val displayName: String) {
    SYSTEM("跟随系统"),
    DARK("深色"),
    LIGHT("浅色"),
}

@Serializable
data class PomodoroPlan(
    val focusMs: Long = 25 * 60_000L,
    val shortBreakMs: Long = 5 * 60_000L,
    val longBreakMs: Long = 15 * 60_000L,
    val roundsBeforeLongBreak: Int = 4,
    val autoStartBreaks: Boolean = false,
    val autoStartFocus: Boolean = false,
) {
    fun durationFor(phase: TimerPhase): Long = when (phase) {
        TimerPhase.FOCUS -> focusMs
        TimerPhase.SHORT_BREAK -> shortBreakMs
        TimerPhase.LONG_BREAK -> longBreakMs
        TimerPhase.COUNTDOWN -> 0L
        TimerPhase.PLAN -> 0L
    }
}

@Serializable
data class PlanStep(
    val label: String,
    val durationMs: Long,
)

/**
 * Complete, serializable timer state. While RUNNING, remaining time is derived from
 * [endAtElapsedMs] (monotonic clock); [endAtWallMs] is only used to recover across a reboot.
 */
@Serializable
data class TimerState(
    val status: TimerStatus = TimerStatus.IDLE,
    val mode: TimerMode = TimerMode.COUNTDOWN,
    val phase: TimerPhase = TimerPhase.COUNTDOWN,
    val label: String = "",
    val plan: PomodoroPlan = PomodoroPlan(),
    val workflowEnabled: Boolean = true,
    val totalMs: Long = 0L,
    val remainingMs: Long = 0L,
    val endAtElapsedMs: Long = 0L,
    val endAtWallMs: Long = 0L,
    val sessionId: String = "",
    val phaseId: String = "",
    val cycleFocusCompleted: Int = 0,
    val focusCompletedTotal: Int = 0,
    val planSteps: List<PlanStep> = emptyList(),
    val planLabel: String = "",
    /** Zero-based index of the current step; equals planSteps.size after a completed plan. */
    val planIndex: Int = 0,
    /** When false, a finished step leaves the next step READY until resume is called. */
    val planAutoAdvance: Boolean = true,
) {
    val isActive: Boolean get() = status != TimerStatus.IDLE
    val isPlan: Boolean get() = mode == TimerMode.PLAN
    val currentPlanStep: PlanStep? get() = planSteps.getOrNull(planIndex)

    fun remainingAt(nowElapsedMs: Long): Long = when (status) {
        TimerStatus.IDLE -> 0L
        TimerStatus.RUNNING -> (endAtElapsedMs - nowElapsedMs).coerceIn(0L, totalMs)
        TimerStatus.PAUSED, TimerStatus.READY -> remainingMs.coerceIn(0L, totalMs)
    }

    fun progressAt(nowElapsedMs: Long): Float {
        if (totalMs <= 0L) return 0f
        return (1f - remainingAt(nowElapsedMs).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    }
}

@Serializable
data class AppSettings(
    val countdownSeconds: Int = 25 * 60,
    val countdownLabel: String = "倒计时",
    val pomodoroPlan: PomodoroPlan = PomodoroPlan(),
    val pomodoroLabel: String = "专注",
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val capsuleMode: CapsuleMode = CapsuleMode.AUTO,
    val liveUpdatesEnabled: Boolean = true,
    val operitTriggerEnabled: Boolean = true,
    val triggerOnCountdown: Boolean = true,
    val triggerOnPomodoro: Boolean = true,
    val operitPackage: String = DEFAULT_OPERIT_PACKAGE,
    val operitReceiver: String = DEFAULT_OPERIT_RECEIVER,
    val triggerAction: String = DEFAULT_TRIGGER_ACTION,
    val bridgeEnabled: Boolean = false,
    val bridgePort: Int = DEFAULT_BRIDGE_PORT,
    val triggerOnPlan: Boolean = true,
    val keepScreenOn: Boolean = false,
    /** Try to raise the big countdown page over the keyguard when the screen turns on. */
    val autoShowLockScreen: Boolean = true,
    val backgroundImageEnabled: Boolean = false,
    val backgroundImageRevision: Long = 0L,
) {
    companion object {
        const val DEFAULT_OPERIT_PACKAGE = "com.ai.assistance.operit"
        const val DEFAULT_OPERIT_RECEIVER = ".integrations.tasker.WorkflowTaskerReceiver"
        const val DEFAULT_TRIGGER_ACTION = "com.focusisle.timer.OPERIT_WORKFLOW_TRIGGER"
        const val DEFAULT_BRIDGE_PORT = 48621
    }
}

@Serializable
data class UsageStats(
    val dayKey: String = "",
    val countdownsCompletedToday: Int = 0,
    val focusRoundsCompletedToday: Int = 0,
    val focusSecondsToday: Long = 0L,
    val countdownsCompletedLifetime: Int = 0,
    val focusRoundsCompletedLifetime: Int = 0,
    val focusSecondsLifetime: Long = 0L,
)

@Serializable
data class CompletionEvent(
    val eventId: String,
    val sessionId: String,
    val event: String,
    val mode: TimerMode,
    val phase: TimerPhase,
    val label: String,
    val durationMs: Long,
    val completedRound: Int,
    val finishedAtEpochMs: Long,
    val lateMs: Long,
    val workflowEnabled: Boolean,
    val planLabel: String? = null,
    val planStepIndex: Int? = null,
    val planStepTotal: Int? = null,
    val planStepLabel: String? = null,
    val planFinished: Boolean = false,
)

@Serializable
data class TriggerLogEntry(
    val id: String,
    val timestampMs: Long,
    val event: String,
    val action: String,
    val targetPackage: String,
    val requestId: String,
    val summary: String,
    val status: String,
    val detail: String = "",
)

@Serializable
data class AppSnapshot(
    val state: TimerState = TimerState(),
    val settings: AppSettings = AppSettings(),
    val stats: UsageStats = UsageStats(),
    val triggerLog: List<TriggerLogEntry> = emptyList(),
    val lastBootMarker: Int = 0,
)

object TriggerStatus {
    const val SENDING = "SENDING"
    const val SENT = "SENT"
    const val SKIPPED_NOT_INSTALLED = "SKIPPED_NOT_INSTALLED"
    const val SKIPPED_RECEIVER_MISSING = "SKIPPED_RECEIVER_MISSING"
    const val FAILED = "FAILED"
}

object TriggerEvents {
    const val COUNTDOWN_COMPLETED = "countdown_completed"
    const val POMODORO_PHASE_COMPLETED = "pomodoro_phase_completed"
    const val PLAN_STEP_COMPLETED = "plan_step_completed"
    const val TEST = "test"
}
