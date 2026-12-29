package com.focusisle.timer

import com.focusisle.timer.core.TimerProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class TimerProgressTest {
    @Test
    fun bucketTracksElapsedFractionAndClampsOutOfRangeValues() {
        assertEquals(0, TimerProgress.bucket(0f))
        assertEquals(250, TimerProgress.bucket(0.25f))
        assertEquals(500, TimerProgress.bucket(0.5f))
        assertEquals(999, TimerProgress.bucket(0.9999f))
        assertEquals(1000, TimerProgress.bucket(1f))
        assertEquals(0, TimerProgress.bucket(-1f))
        assertEquals(1000, TimerProgress.bucket(2f))
    }
}
