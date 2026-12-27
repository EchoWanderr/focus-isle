package com.focusisle.timer.domain

import kotlin.math.ceil

object TimeFormat {
    /** Rounds up so a freshly started 25-minute timer reads 25:00, not 24:59. */
    fun remainingSeconds(ms: Long): Long = ceil(ms.coerceAtLeast(0L) / 1000.0).toLong()

    fun clock(ms: Long): String {
        val totalSeconds = remainingSeconds(ms)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }

    fun clockWords(ms: Long): String {
        val total = remainingSeconds(ms)
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return buildString {
            if (hours > 0) append("${hours}小时")
            if (minutes > 0 || hours > 0) append("${minutes}分钟")
            if (seconds > 0 || total == 0L) append("${seconds}秒")
        }
    }

    fun shortMinutes(ms: Long): String {
        val minutes = ceil(ms.coerceAtLeast(0L) / 60_000.0).toLong()
        return when {
            minutes >= 60 && minutes % 60 == 0L -> "${minutes / 60} 小时"
            minutes > 60 -> "${minutes / 60} 小时 ${minutes % 60} 分"
            else -> "$minutes 分钟"
        }
    }
}
