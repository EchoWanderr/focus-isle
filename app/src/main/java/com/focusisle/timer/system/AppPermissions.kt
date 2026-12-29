package com.focusisle.timer.system

import android.Manifest
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationManager
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.focusisle.timer.data.AppSettings
import java.util.Locale

object AppPermissions {
    fun notificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun notificationRuntimeGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun notificationsAllowed(context: Context): Boolean =
        notificationsEnabled(context) && notificationRuntimeGranted(context)

    fun exactAlarmsAllowed(context: Context): Boolean {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
    }

    fun overlayAllowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun ignoringBatteryOptimizations(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return false
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Android 16.0 (API 36) can promote ongoing notifications without the separate
     * POST_PROMOTED_NOTIFICATIONS permission, which only exists from Android 16 QPR2 (36.1).
     * On releases that define the permission, the system's own gate is authoritative.
     */
    fun promotionPermissionDefined(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return runCatching {
            context.packageManager.getPermissionInfo(
                "android.permission.POST_PROMOTED_NOTIFICATIONS",
                0,
            )
        }.isSuccess
    }

    fun liveUpdatesPermissionGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        if (!promotionPermissionDefined(context)) return true
        return NotificationManagerCompat.from(context).canPostPromotedNotifications()
    }

    /** Null means no ongoing notification is currently posted (or the OS predates promotion flags). */
    fun ongoingPromoted(context: Context): Boolean? {
        if (Build.VERSION.SDK_INT < 36) return null
        val manager = context.getSystemService(NotificationManager::class.java) ?: return null
        val active = runCatching { manager.activeNotifications }.getOrNull() ?: return null
        val ongoing = active.firstOrNull { it.id == NotificationFactory.NOTIFICATION_ID_ONGOING } ?: return null
        return (ongoing.notification.flags and Notification.FLAG_PROMOTED_ONGOING) != 0
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

    fun openNotificationSettings(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            || openAppDetails(context)

    fun openLiveUpdatesSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return openNotificationSettings(context)
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        return start(context, intent) || openNotificationSettings(context)
    }

    fun openExactAlarmSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return openAppDetails(context)
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            .setData(Uri.parse("package:${context.packageName}"))
        return start(context, intent) || openAppDetails(context)
    }

    fun openOverlaySettings(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            .setData(Uri.parse("package:${context.packageName}")))
            || openAppDetails(context)

    /** Android 14+ checks the full-screen-intent special access; older releases allow it. */
    fun fullScreenIntentAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            (context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: false)

    fun openFullScreenIntentSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return openAppDetails(context)
        val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
            .setData(Uri.parse("package:${context.packageName}"))
        return start(context, intent) || openNotificationSettings(context)
    }

    fun isXiaomiDevice(): Boolean {
        val names = "${Build.MANUFACTURER.orEmpty()} ${Build.BRAND.orEmpty()}".lowercase(Locale.ROOT)
        return listOf("xiaomi", "redmi", "poco", "blackshark").any { names.contains(it) }
    }

    /**
     * MIUI/HyperOS keeps "Show on lock screen" and "Display pop-up windows while running in the
     * background" as private app ops (10020/10021). Returns null on other devices or when the
     * vendor API cannot be inspected, so callers can fall back to a settings link.
     */
    fun miuiShowWhenLockedAllowed(context: Context): Boolean? =
        miuiAppOpAllowed(context, MIUI_OP_SHOW_WHEN_LOCKED)

    fun miuiBackgroundStartAllowed(context: Context): Boolean? =
        miuiAppOpAllowed(context, MIUI_OP_BACKGROUND_START_ACTIVITY)

    private fun miuiAppOpAllowed(context: Context, op: Int): Boolean? {
        if (!isXiaomiDevice()) return null
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return null
        val mode = runCatching {
            val method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Integer.TYPE,
                Integer.TYPE,
                String::class.java,
            )
            method.invoke(appOps, op, Process.myUid(), context.packageName) as? Int
        }.getOrNull() ?: return null
        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_ERRORED -> null
            else -> false
        }
    }

    fun openMiuiPermissionEditor(context: Context): Boolean {
        if (!isXiaomiDevice()) return openAppDetails(context)
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity",
            ),
            Intent("miui.intent.action.APP_PERM_EDITOR").setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.AppPermissionsEditorActivity",
            ),
            Intent("miui.intent.action.APP_PERM_EDITOR").setPackage("com.miui.securitycenter"),
        )
        for (intent in candidates) {
            intent.putExtra("extra_pkgname", context.packageName)
            if (start(context, intent)) return true
        }
        return openAppDetails(context)
    }

    fun openBatterySettings(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            || openAppDetails(context)

    fun openAppDetails(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${context.packageName}")))

    fun openAutoStart(context: Context): Boolean {
        val candidates = listOf(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            ),
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            ),
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            ),
        )
        for (component in candidates) {
            val intent = Intent().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return openAppDetails(context)
    }

    private fun start(context: Context, intent: Intent): Boolean {
        val safeIntent = Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(safeIntent) }.isSuccess
    }

    private const val MIUI_OP_SHOW_WHEN_LOCKED = 10020
    private const val MIUI_OP_BACKGROUND_START_ACTIVITY = 10021
}
