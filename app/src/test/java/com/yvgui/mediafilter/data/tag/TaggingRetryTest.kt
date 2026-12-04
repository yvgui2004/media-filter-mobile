package com.yvgui.mediafilter.data.tag

import org.junit.Assert.assertEquals
import org.junit.Test

class TaggingRetryTest {

    @Test
    fun backoffGrowsWithAttempts() {
        assertEquals(60_000L, retryDelayMs(1))
        assertEquals(120_000L, retryDelayMs(2))
        assertEquals(180_000L, retryDelayMs(3))
    }

    @Test
    fun backoffIsCappedAtOneHour() {
        assertEquals(3_600_000L, retryDelayMs(100))
    }

    @Test
    fun zeroAttemptsUsesFirstBackoff() {
        assertEquals(60_000L, retryDelayMs(0))
    }
}
