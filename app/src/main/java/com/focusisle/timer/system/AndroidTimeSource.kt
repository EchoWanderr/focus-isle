package com.focusisle.timer.system

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.focusisle.timer.core.TimeSource
import java.time.ZoneId

class AndroidTimeSource(context: Context) : TimeSource {
    private val resolver = context.applicationContext.contentResolver

    override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()

    override fun currentTimeMillis(): Long = System.currentTimeMillis()

    override fun bootMarker(): Int = Settings.Global.getInt(
        resolver,
        Settings.Global.BOOT_COUNT,
        -1,
    )

    override fun zoneId(): ZoneId = ZoneId.systemDefault()
}
