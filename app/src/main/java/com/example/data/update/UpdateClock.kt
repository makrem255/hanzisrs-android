package com.example.data.update

/**
 * Injectable clock for update-discovery timing.
 *
 * Provides both wall-clock time (for persistence across restarts) and monotonic time
 * (for elapsed-time measurements within the same device boot, immune to wall-clock changes).
 *
 * Monotonic time ([elapsedRealtime]) is measured since device boot and includes deep sleep.
 * It is system-wide: it continues across app process restarts during the same boot,
 * but resets to zero after a device reboot and cannot be compared across reboots.
 */
interface UpdateClock {
    /** Current wall-clock time in milliseconds since the epoch. */
    val now: Long

    /** Current monotonic time in milliseconds since device boot.
     *
     * This is [android.os.SystemClock.elapsedRealtime], which only increases and is not
     * affected by wall-clock adjustments. It continues across app process restarts during
     * the same boot, but resets to zero after a device reboot.
     */
    val monotonicNow: Long
}
