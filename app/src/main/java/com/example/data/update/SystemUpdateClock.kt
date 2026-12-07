package com.example.data.update

import android.os.SystemClock

/**
 * [UpdateClock] backed by the system wall clock and system monotonic clock.
 *
 * [System.currentTimeMillis] is used for wall-clock time (persisted across restarts).
 * [SystemClock.elapsedRealtime] is used for monotonic time (reset on device reboot,
 * includes deep sleep, only comparable within the same boot).
 *
 * Both properties are getter-backed: every access re-reads the underlying
 * clock, so reusing one instance never freezes either value.
 *
 * The providers default to the real system clocks and exist so tests can
 * inject deterministic values without changing the no-arg production API.
 */
class SystemUpdateClock(
    private val wallClockProvider: () -> Long = { System.currentTimeMillis() },
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() }
) : UpdateClock {
    override val now: Long
        get() = wallClockProvider()

    override val monotonicNow: Long
        get() = elapsedRealtimeProvider()
}
