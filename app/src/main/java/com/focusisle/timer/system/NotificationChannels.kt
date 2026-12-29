package com.focusisle.timer.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import com.focusisle.timer.data.AppSettings

object NotificationChannels {
    const val ONGOING = "focus_isle_ongoing_v2"
    const val BRIDGE = "focus_isle_bridge"
    const val LOCK_SCREEN_PROMPT = "focus_isle_lock_screen_prompt_v1"
    const val COMPLETION_BOTH = "focus_isle_completion_both"
    const val COMPLETION_SOUND = "focus_isle_completion_sound"
    const val COMPLETION_VIBRATE = "focus_isle_completion_vibrate"
    const val COMPLETION_SILENT = "focus_isle_completion_silent"

    fun completionChannelId(settings: AppSettings): String = when {
        settings.soundEnabled && settings.vibrationEnabled -> COMPLETION_BOTH
        settings.soundEnabled -> COMPLETION_SOUND
        settings.vibrationEnabled -> COMPLETION_VIBRATE
        else -> COMPLETION_SILENT
    }

    fun ensureCreated(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val ongoing = NotificationChannel(
            ONGOING,
            "进行中的计时",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "显示正在运行的倒计时、番茄钟和计划队列，锁屏也可查看；此渠道本身不发声、不振动。"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val bridge = NotificationChannel(
            BRIDGE,
            "Operit 控制桥",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "仅在你开启 Operit 控制桥时出现，表示本机控制通道正在待命。"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET
        }
        val lockScreenPrompt = NotificationChannel(
            LOCK_SCREEN_PROMPT,
            "锁屏大界面自动展示",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "计时运行且锁屏亮屏时，用于打开大字号倒计时页的短暂全屏通知；本身不发声、不振动。"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        fun completion(id: String, name: String, description: String, loud: Boolean, withSound: Boolean, withVibration: Boolean) =
            NotificationChannel(id, name, if (loud) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_LOW).apply {
                this.description = description
                setShowBadge(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                if (withSound) setSound(sound, audioAttributes) else setSound(null, null)
                enableVibration(withVibration)
                if (withVibration) vibrationPattern = longArrayOf(0L, 220L, 140L, 220L)
            }

        val channels = listOf(
            ongoing,
            bridge,
            lockScreenPrompt,
            completion(
                COMPLETION_BOTH,
                "完成提醒 · 声音和振动",
                "计时或专注阶段结束时的提醒。",
                loud = true,
                withSound = true,
                withVibration = true,
            ),
            completion(
                COMPLETION_SOUND,
                "完成提醒 · 仅声音",
                "计时或专注阶段结束时的静音提醒。",
                loud = true,
                withSound = true,
                withVibration = false,
            ),
            completion(
                COMPLETION_VIBRATE,
                "完成提醒 · 仅振动",
                "计时或专注阶段结束时的仅振动提醒。",
                loud = true,
                withSound = false,
                withVibration = true,
            ),
            completion(
                COMPLETION_SILENT,
                "完成提醒 · 静音",
                "只在通知栏和锁屏显示，不发声不振动。",
                loud = false,
                withSound = false,
                withVibration = false,
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannels(channels)
        }
    }
}
