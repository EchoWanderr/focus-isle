package com.focusisle.timer.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import com.focusisle.timer.data.TimerState
import com.focusisle.timer.data.TimerStatus

class AlarmScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    fun schedule(state: TimerState) {
        cancel()
        if (state.status != TimerStatus.RUNNING) return
        val triggerAt = maxOf(state.endAtElapsedMs, SystemClock.elapsedRealtime() + 100L)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_TIMER,
            alarmIntent().putExtra(EXTRA_PHASE_ID, state.phaseId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val manager = alarmManager
        if (canScheduleExact()) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
                return
            } catch (_: SecurityException) {
                // Permission can be revoked between the check and the call; use the fallback below.
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
    }

    fun cancel() {
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_TIMER,
            alarmIntent(),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun alarmIntent(): Intent = Intent(context, AlarmReceiver::class.java)
        .setAction(ACTION_TIMER_ALARM)

    companion object {
        const val ACTION_TIMER_ALARM = "com.focusisle.timer.action.TIMER_ALARM"
        const val EXTRA_PHASE_ID = "phase_id"
        private const val REQUEST_TIMER = 7001
    }
}
