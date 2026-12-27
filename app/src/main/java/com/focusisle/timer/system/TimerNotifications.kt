package com.focusisle.timer.system

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import com.focusisle.timer.data.AppSettings
import com.focusisle.timer.data.CompletionEvent

class TimerNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val factory = NotificationFactory(context)

    fun postOngoing(
        state: com.focusisle.timer.data.TimerState,
        settings: AppSettings,
        exactAlarmsAvailable: Boolean,
    ): Notification {
        val notification = factory.buildOngoing(state, settings, exactAlarmsAvailable)
        runCatching { manager?.notify(NotificationFactory.NOTIFICATION_ID_ONGOING, notification) }
        return notification
    }

    fun postCompletion(event: CompletionEvent, settings: AppSettings) {
        val notification = factory.buildCompletion(event, settings)
        runCatching { manager?.notify(NotificationFactory.NOTIFICATION_ID_COMPLETION, notification) }
    }

    fun cancelOngoing() {
        runCatching { manager?.cancel(NotificationFactory.NOTIFICATION_ID_ONGOING) }
    }

    fun activeOngoing(): Notification? {
        val notifications = runCatching { manager?.activeNotifications }.getOrNull() ?: return null
        return notifications.firstOrNull { it.id == NotificationFactory.NOTIFICATION_ID_ONGOING }?.notification
    }
}
