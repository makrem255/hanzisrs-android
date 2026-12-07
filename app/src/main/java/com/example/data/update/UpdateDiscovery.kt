package com.example.data.update

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Orchestrates update discovery: throttling, GitHub release fetching,
 * metadata parsing, version comparison, and persistence.
 *
 * Responsibilities are deliberately narrow: this class decides *when* to check
 * and *whether* an update is available. Networking and parsing live in
 * [GitHubReleaseClient] and [UpdateMetadataParser] respectively.
 *
 * A [Mutex] serializes concurrent checks so that simultaneous automatic checks
 * cannot both pass the throttle and issue duplicate network requests.
 *
 * Clock handling:
 * - Within the same device boot, elapsed time is measured using
 *   [UpdateClock.monotonicNow] (SystemClock.elapsedRealtime), which is immune to
 *   wall-clock adjustments and continues across app process restarts. The
 *   persisted elapsedRealtime timestamp therefore survives app process restarts
 *   and a process restart is never mistaken for a device reboot.
 * - A device reboot is detected when the current elapsedRealtime is lower than
 *   the persisted elapsedRealtime from the last successful check. Monotonic
 *   timestamps from different boots are never compared/subtracted.
 * - The wall clock is never used to decide automatic-check eligibility once a
 *   successful check has been recorded: a wall-clock rollback never bypasses
 *   the throttle, and a forward wall-clock adjustment never bypasses it either.
 * - Bounded reboot recovery: after a reboot is detected (or when no comparable
 *   monotonic baseline exists for a previously recorded check), one automatic
 *   recovery check is permitted once the new boot's elapsedRealtime reaches
 *   [RECOVERY_DELAY_MILLIS] (one hour after boot). Before that, automatic
 *   checks return [UpdateError.Throttled]. Because the one-hour delay is
 *   measured from boot (elapsedRealtime origin), repeated app process
 *   restarts during the same boot do not restart the delay, and recovery can
 *   never throttle indefinitely. This policy may intentionally permit one
 *   additional automatic check after a reboot even if 24 hours have not
 *   provably elapsed, in order to avoid indefinite throttling when the wall
 *   clock was also manipulated. A successful recovery check persists the new
 *   boot's wall-clock and elapsedRealtime timestamps; a failed recovery check
 *   records nothing.
 */
class UpdateDiscovery(
    private val client: GitHubReleaseClient,
    private val store: UpdateCheckStore,
    private val clock: UpdateClock,
    private val installedVersionCode: Int = BuildConfig.VERSION_CODE,
) {

    /** Automatic checks are eligible at most once every 24 hours. */
    companion object {
        const val THROTTLE_MILLIS = 24L * 60 * 60 * 1000

        /** Delay after device boot before one automatic recovery check is allowed. */
        const val RECOVERY_DELAY_MILLIS = 60L * 60 * 1000
    }

    /** Serializes concurrent check-for-update calls. */
    private val checkMutex = Mutex()

    /**
     * Checks whether a newer stable version is available.
     *
     * @param manual when true, bypasses the 24-hour throttle; when false,
     *   automatic checks within 24 hours of the last successful check return
     *   [UpdateDiscoveryResult.CheckFailed] with [UpdateError.Throttled].
     *
     * Concurrent calls are serialized by [checkMutex]. After acquiring the lock,
     * throttling is re-checked to prevent duplicate network requests.
     */
    suspend fun checkForUpdate(manual: Boolean = false): UpdateDiscoveryResult {
        checkMutex.lock()
        try {
            return checkForUpdateLocked(manual)
        } finally {
            checkMutex.unlock()
        }
    }

    /**
     * Internal implementation that assumes the caller holds [checkMutex].
     */
    private suspend fun checkForUpdateLocked(manual: Boolean): UpdateDiscoveryResult {
        if (!manual && !isAutomaticCheckAllowed()) {
            return UpdateDiscoveryResult.CheckFailed(UpdateError.Throttled)
        }

        return withContext(Dispatchers.IO) {
            try {
                val info = client.fetchLatestRelease()
                val wallNow = clock.now
                val monotonicNow = clock.monotonicNow
                store.recordSuccessfulCheck(wallNow, monotonicNow)
                if (info.versionCode > installedVersionCode) {
                    UpdateDiscoveryResult.UpdateAvailable(info)
                } else {
                    UpdateDiscoveryResult.NoUpdate(installedVersionCode)
                }
            } catch (e: UpdateError) {
                UpdateDiscoveryResult.CheckFailed(e)
            } catch (e: Exception) {
                UpdateDiscoveryResult.CheckFailed(UpdateError.Unknown(e))
            }
        }
    }

    /**
     * Whether an automatic (non-manual) check may proceed now.
     *
     * - Never checked (both persisted timestamps zero): allowed.
     * - Same boot (`monotonicNow >= lastCheckElapsed`): allowed iff the
     *   monotonic difference is at least [THROTTLE_MILLIS]. This survives app
     *   process restarts, and the wall clock is ignored, so neither a rollback
     *   nor a forward adjustment can bypass the throttle.
     * - Reboot detected (`monotonicNow < lastCheckElapsed`) or no comparable
     *   monotonic baseline for a recorded check: allowed iff the new boot's
     *   elapsedRealtime has reached [RECOVERY_DELAY_MILLIS] (one hour after
     *   boot). The wall clock is ignored here too. Bounded: recovery is
     *   eligible at most one hour after boot, so it cannot throttle forever,
     *   and process restarts do not restart the delay.
     *
     * Caller must hold [checkMutex] (only called from [checkForUpdateLocked]).
     * A `false` result must not record any successful-check timestamp; a
     * failed permitted check likewise records nothing (see the catch blocks
     * in [checkForUpdateLocked]).
     */
    private fun isAutomaticCheckAllowed(): Boolean {
        val lastCheckElapsed = store.lastSuccessfulCheckElapsedRealtimeMillis
        val monotonicNow = clock.monotonicNow

        if (lastCheckElapsed <= 0L) {
            // No monotonic baseline. Allowed immediately only if no check was
            // ever recorded; otherwise use the bounded recovery rule rather
            // than trusting the wall clock.
            return store.lastSuccessfulCheckMillis <= 0L ||
                monotonicNow >= RECOVERY_DELAY_MILLIS
        }
        if (monotonicNow >= lastCheckElapsed) {
            // Same boot (including across app process restarts).
            return monotonicNow - lastCheckElapsed >= THROTTLE_MILLIS
        }
        // Device reboot: monotonic timestamps from different boots are never
        // compared. Recovery is measured from this boot's origin (0).
        return monotonicNow >= RECOVERY_DELAY_MILLIS
    }
}
