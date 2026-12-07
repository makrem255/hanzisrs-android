package com.example.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for the [SystemUpdateClock] freshness defect, where both
 * timestamps were captured once at construction and never refreshed.
 *
 * Controllable providers make this deterministic: no sleeps, no reliance on
 * how fast the real system clock happens to advance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SystemUpdateClockTest {

    @Test
    fun `reused instance returns fresh values on repeated access`() {
        var wallTime = 1_000L
        var elapsedRealtime = 500L
        val clock = SystemUpdateClock(
            wallClockProvider = { wallTime },
            elapsedRealtimeProvider = { elapsedRealtime }
        )

        assertEquals(1_000L, clock.now)
        assertEquals(500L, clock.monotonicNow)

        // Advance both underlying clocks; the same instance must observe it.
        wallTime = 2_000L
        elapsedRealtime = 1_500L

        assertEquals(2_000L, clock.now)
        assertEquals(1_500L, clock.monotonicNow)
    }

    @Test
    fun `providers are invoked on every access and not at construction`() {
        var wallReads = 0
        var elapsedReads = 0
        val clock = SystemUpdateClock(
            wallClockProvider = { ++wallReads * 1_000L },
            elapsedRealtimeProvider = { ++elapsedReads * 1_000L }
        )

        // Construction alone must not consume either provider.
        assertEquals(0, wallReads)
        assertEquals(0, elapsedReads)

        assertEquals(1_000L, clock.now)
        assertEquals(2_000L, clock.now)
        assertEquals(1_000L, clock.monotonicNow)
        assertEquals(2_000L, clock.monotonicNow)

        assertEquals(2, wallReads)
        assertEquals(2, elapsedReads)
    }

    @Test
    fun `default providers return current non-decreasing values`() {
        val clock = SystemUpdateClock()

        val firstMonotonic = clock.monotonicNow
        val secondMonotonic = clock.monotonicNow

        assertTrue(clock.now > 0L)
        assertTrue(firstMonotonic >= 0L)
        // elapsedRealtime only increases, so repeated reads never go backwards.
        assertTrue(secondMonotonic >= firstMonotonic)
    }
}
