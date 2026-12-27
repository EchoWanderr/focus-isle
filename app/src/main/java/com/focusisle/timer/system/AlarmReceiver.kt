package com.focusisle.timer.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.focusisle.timer.FocusIsleApp
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmScheduler.ACTION_TIMER_ALARM) return
        val pendingResult = goAsync()
        val app = context.applicationContext as FocusIsleApp
        app.container.scope.launch {
            try {
                app.container.controller.reconcileNow()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
