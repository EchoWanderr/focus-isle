package com.focusisle.timer.core

/**
 * Shared progress scale for the in-app ring, the lock-screen bar and the notification bar.
 * Progress is the elapsed fraction: 0 means the timer just started, [MAX] means it is finished.
 */
object TimerProgress {
    const val MAX = 1000

    fun bucket(elapsedFraction: Float): Int =
        (elapsedFraction.coerceIn(0f, 1f) * MAX).toInt().coerceIn(0, MAX)
}
