package com.focusisle.timer.system

import android.content.Context
import android.content.Intent
import android.util.Log
import com.focusisle.timer.core.TimerEffects
import com.focusisle.timer.core.TriggerDispatch
import com.focusisle.timer.core.TriggerDispatchResult
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.CompletionEvent
import com.focusisle.timer.data.TimerState

class AndroidTimerEffects(
    private val context: Context,
    private val alarms: AlarmScheduler,
    private val notifications: TimerNotifications,
) : TimerEffects {
    override fun onStateChanged(previous: TimerState, next: TimerState, settings: AppSettings) {
        alarms.schedule(next)
        syncService(next, settings)
    }

    override fun onSettingsChanged(settings: AppSettings) = Unit

    override fun onCompletion(event: CompletionEvent, settings: AppSettings) {
        notifications.postCompletion(event, settings)
    }

    override suspend fun dispatchOperit(
        settings: AppSettings,
        dispatch: TriggerDispatch,
    ): TriggerDispatchResult = OperitDispatcher.send(context, dispatch)

    private fun syncService(state: TimerState, settings: AppSettings) {
        if (state.isActive || settings.bridgeEnabled) {
            runCatching { FocusService.start(context) }.onFailure { failure ->
                Log.w(TAG, "Unable to start timer foreground service: ${failure.message}")
            }
        } else {
            runCatching { context.stopService(Intent(context, FocusService::class.java)) }
        }
    }

    companion object {
        private const val TAG = "FocusIsleEffects"
    }
}
