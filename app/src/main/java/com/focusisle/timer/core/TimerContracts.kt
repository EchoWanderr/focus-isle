package com.focusisle.timer.core

import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.PlanStep
import com.focusisle.timer.data.PomodoroPlan
import com.focusisle.timer.data.TimerState
import java.time.ZoneId

interface TimeSource {
    fun elapsedRealtime(): Long
    fun currentTimeMillis(): Long
    fun bootMarker(): Int
    fun zoneId(): ZoneId
}

sealed interface TimerCommand {
    data class StartCountdown(
        val durationMs: Long,
        val label: String,
        val workflowEnabled: Boolean = true,
        val replace: Boolean = false,
    ) : TimerCommand

    data class StartPomodoro(
        val plan: PomodoroPlan,
        val label: String,
        val workflowEnabled: Boolean = true,
        val replace: Boolean = false,
    ) : TimerCommand

    data class StartPlan(
        val planLabel: String,
        val steps: List<PlanStep>,
        val autoAdvance: Boolean = true,
        val workflowEnabled: Boolean = true,
        val replace: Boolean = false,
    ) : TimerCommand

    data object Pause : TimerCommand
    data object Resume : TimerCommand
    data object Skip : TimerCommand
    data object Stop : TimerCommand
    data object StopPlan : TimerCommand
}

enum class CommandError(val code: String) {
    BUSY("busy"),
    INVALID_STATE("invalid_state"),
    INVALID_ARGUMENT("invalid_argument"),
    UNSUPPORTED("unsupported"),
    STORAGE("storage_error"),
}

data class CommandResult(
    val ok: Boolean,
    val error: CommandError? = null,
    val message: String = "",
    val state: TimerState? = null,
) {
    companion object {
        fun success(state: TimerState? = null, message: String = "") =
            CommandResult(ok = true, message = message, state = state)

        fun failure(error: CommandError, message: String, state: TimerState? = null) =
            CommandResult(ok = false, error = error, message = message, state = state)
    }
}

data class TriggerDispatch(
    val logId: String,
    val packageName: String,
    val receiverClass: String,
    val action: String,
    val extras: Map<String, String>,
)

data class TriggerDispatchResult(
    val status: String,
    val detail: String,
)

interface TimerEffects {
    fun onStateChanged(previous: TimerState, next: TimerState, settings: AppSettings)
    fun onSettingsChanged(settings: AppSettings)
    fun onCompletion(event: CompletionEvent, settings: AppSettings)
    suspend fun dispatchOperit(settings: AppSettings, dispatch: TriggerDispatch): TriggerDispatchResult
}

object NoOpTimerEffects : TimerEffects {
    override fun onStateChanged(previous: TimerState, next: TimerState, settings: AppSettings) = Unit
    override fun onSettingsChanged(settings: AppSettings) = Unit
    override fun onCompletion(event: CompletionEvent, settings: AppSettings) = Unit
    override suspend fun dispatchOperit(
        settings: AppSettings,
        dispatch: TriggerDispatch,
    ): TriggerDispatchResult = TriggerDispatchResult("SENT", "noop")
}
