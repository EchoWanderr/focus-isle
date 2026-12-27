package com.focusisle.timer.system

/** Tracks whether one of this app's own screens is in front, so the fallback capsule can stay out of its way. */
object AppVisibility {
    private val resumed = mutableSetOf<Any>()

    @Synchronized
    fun resume(token: Any) {
        resumed.add(token)
    }

    @Synchronized
    fun pause(token: Any) {
        resumed.remove(token)
    }

    val isVisible: Boolean
        @Synchronized get() = resumed.isNotEmpty()
}
