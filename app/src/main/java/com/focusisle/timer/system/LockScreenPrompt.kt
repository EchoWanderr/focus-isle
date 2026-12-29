package com.focusisle.timer.system

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.focusisle.timer.LockScreenActivity
import com.focusisle.timer.R

/**
 * A short-lived, high-importance notification whose full-screen intent asks the system to raise
 * [LockScreenActivity] over the keyguard. It is only posted when the timer is running, the display
 * has just turned on while locked, and the user allowed lock-screen auto display.
 */
object LockScreenPrompt {
    const val NOTIFICATION_ID = 1004
    private const val REQUEST_LOCK_SCREEN = 7801
    private const val OCEAN_BLUE = 0xFF6BD4FF.toInt()

    fun post(context: Context): Boolean {
        if (!AppPermissions.notificationsAllowed(context)) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val intent = Intent(context, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_LOCK_SCREEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, NotificationChannels.LOCK_SCREEN_PROMPT)
            .setSmallIcon(R.drawable.ic_stat_island)
            .setContentTitle("锁屏倒计时")
            .setContentText("点按打开大字号计时页")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(OCEAN_BLUE)
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(10_000L)
            .build()
        return runCatching {
            manager.notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun cancel(context: Context) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }
}
