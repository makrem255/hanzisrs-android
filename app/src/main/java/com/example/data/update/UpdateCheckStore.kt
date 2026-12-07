package com.example.data.update

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistence for the update-check throttle.
 *
 * Records the timestamp of the last successful check so automatic checks
 * are eligible at most once every 24 hours.
 *
 * Two timestamps are stored:
 * - [lastSuccessfulCheckMillis]: Wall-clock time of the last successful check.
 * - [lastSuccessfulCheckElapsedRealtimeMillis]: Monotonic time (elapsedRealtime) of the
 *   last successful check, used for within-boot elapsed-time measurement.
 */
interface UpdateCheckStore {
    /** Epoch millis of the last successful check, or 0 if never checked. */
    val lastSuccessfulCheckMillis: Long

    /** Elapsed realtime (millis since boot) of the last successful check, or 0 if never
     *  checked or after a device reboot (elapsedRealtime resets on reboot). */
    val lastSuccessfulCheckElapsedRealtimeMillis: Long

    /** Records that a check completed successfully at [wallMillis] wall-clock time and
     *  [elapsedRealtimeMillis] monotonic time. */
    fun recordSuccessfulCheck(wallMillis: Long, elapsedRealtimeMillis: Long)
}

/**
 * [UpdateCheckStore] backed by `SharedPreferences`, following the same
 * pattern as [com.example.data.settings.UiPreferencesStore].
 */
class SharedPreferencesUpdateCheckStore(context: Context) : UpdateCheckStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override val lastSuccessfulCheckMillis: Long
        get() = prefs.getLong(KEY_LAST_SUCCESSFUL_CHECK, 0)

    override val lastSuccessfulCheckElapsedRealtimeMillis: Long
        get() = prefs.getLong(KEY_LAST_SUCCESSFUL_ELAPSED_REALTIME_MILLIS, 0)

    override fun recordSuccessfulCheck(wallMillis: Long, elapsedRealtimeMillis: Long) {
        prefs.edit()
            .putLong(KEY_LAST_SUCCESSFUL_CHECK, wallMillis)
            .putLong(KEY_LAST_SUCCESSFUL_ELAPSED_REALTIME_MILLIS, elapsedRealtimeMillis)
            .apply()
    }

    private companion object {
        const val FILE_NAME = "hanzisrs_update_prefs"
        const val KEY_LAST_SUCCESSFUL_CHECK = "last_successful_check_millis"
        const val KEY_LAST_SUCCESSFUL_ELAPSED_REALTIME_MILLIS = "last_successful_check_elapsed_realtime_millis"
    }
}
