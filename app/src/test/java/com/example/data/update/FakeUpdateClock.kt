package com.example.data.update

/**
 * Test double for [UpdateClock] with manually settable wall-clock and monotonic time.
 */
class FakeUpdateClock(
    override var now: Long,
    override var monotonicNow: Long
) : UpdateClock
