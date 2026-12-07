package com.example.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDiscoveryTest {

    private val clock = FakeUpdateClock(1_700_000_000_000L, 1_700_000_000_000_000L)

    private val standardUpdateInfo = UpdateInfo(
        versionCode = 3,
        versionName = "1.2",
        apkAssetName = "HanziSRS.apk",
        releaseNotes = "Bug fixes",
        releasePageUrl = "https://github.com/makrem255/hanzisrs-android/releases/tag/v1.2",
        apkDownloadUrl = "https://github.com/makrem255/hanzisrs-android/releases/download/v1.2/HanziSRS.apk",
    )

    @Test
    fun `remote versionCode greater than installed returns UpdateAvailable`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.UpdateAvailable)
        val info = (result as UpdateDiscoveryResult.UpdateAvailable).info
        assertEquals(3, info.versionCode)
        assertEquals("1.2", info.versionName)
        assertTrue(store.recordSuccessfulCheckCalled)
        assertEquals(clock.now, store.lastRecordedMillis)
    }

    @Test
    fun `equal versionCode returns NoUpdate`() = runBlocking {
        val client = FakeGitHubReleaseClient(
            updateInfo = standardUpdateInfo.copy(versionCode = 2)
        )
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.NoUpdate)
        assertEquals(2, (result as UpdateDiscoveryResult.NoUpdate).currentVersionCode)
        assertTrue(store.recordSuccessfulCheckCalled)
    }

    @Test
    fun `lower versionCode returns NoUpdate`() = runBlocking {
        val client = FakeGitHubReleaseClient(
            updateInfo = standardUpdateInfo.copy(versionCode = 1)
        )
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 3)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.NoUpdate)
    }

    @Test
    fun `versionName ordering does not affect result`() = runBlocking {
        val client = FakeGitHubReleaseClient(
            updateInfo = standardUpdateInfo.copy(
                versionCode = 2,
                versionName = "9.9",
            )
        )
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 3)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.NoUpdate)
    }

    @Test
    fun `first automatic check when never checked is allowed`() = runBlocking {
        val client = FakeGitHubReleaseClient(
            updateInfo = standardUpdateInfo.copy(versionCode = 2)
        )
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        // Not throttled: elapsed = now - 0 which is > THROTTLE_MILLIS
        if (result is UpdateDiscoveryResult.CheckFailed) {
            assertTrue(result.error !is UpdateError.Throttled)
        }
    }

    @Test
    fun `automatic check within 24 hours is throttled`() = runBlocking {
        val client = FakeGitHubReleaseClient()
        val now = clock.now
        // Checked 1 hour ago in both wall-clock and monotonic (same boot) terms.
        val store = FakeUpdateCheckStore(now - 3_600_000, clock.monotonicNow - 3_600_000)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
        assertEquals(0, client.fetchCount)
    }

    @Test
    fun `automatic check exactly at 24-hour boundary is NOT throttled`() = runBlocking {
        val client = FakeGitHubReleaseClient(
            updateInfo = standardUpdateInfo.copy(versionCode = 2)
        )
        val now = clock.now
        val store = FakeUpdateCheckStore(
            now - UpdateDiscovery.THROTTLE_MILLIS,
            clock.monotonicNow - UpdateDiscovery.THROTTLE_MILLIS
        )
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        // At exactly THROTTLE_MILLIS, elapsed < THROTTLE_MILLIS is false, so NOT throttled
        if (result is UpdateDiscoveryResult.CheckFailed) {
            assertTrue(result.error !is UpdateError.Throttled)
        }
    }

    @Test
    fun `automatic check just after 24 hours is allowed`() = runBlocking {
        val client = FakeGitHubReleaseClient(
            updateInfo = standardUpdateInfo.copy(versionCode = 2)
        )
        val now = clock.now
        val store = FakeUpdateCheckStore(
            now - UpdateDiscovery.THROTTLE_MILLIS - 1,
            clock.monotonicNow - UpdateDiscovery.THROTTLE_MILLIS - 1
        )
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        if (result is UpdateDiscoveryResult.CheckFailed) {
            assertTrue(result.error !is UpdateError.Throttled)
        }
    }

    @Test
    fun `clock rollback by one hour is throttled`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val now = clock.now
        val store = FakeUpdateCheckStore(now - 3_600_000, clock.monotonicNow - 3_600_000)

        // Simulate clock rolled back by 1 hour: current wall time is now BEFORE last check
        val rollbackClock = FakeUpdateClock(now - 7_200_000, clock.monotonicNow)
        val discovery = UpdateDiscovery(client, store, rollbackClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
    }

    @Test
    fun `clock rollback by several days is throttled`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val now = clock.now
        val store = FakeUpdateCheckStore(now - 3_600_000, clock.monotonicNow - 3_600_000)

        // Simulate clock rolled back by several days (more than 24h)
        // Rolling back the clock does NOT mean real time has passed - still throttled
        val rollbackClock = FakeUpdateClock(now - 200_000_000, clock.monotonicNow)
        val discovery = UpdateDiscovery(client, store, rollbackClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
    }

    @Test
    fun `large forward wall-clock adjustment does not bypass throttle`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val now = clock.now
        // Last successful check was 1 hour ago (monotonic). Jumping the wall
        // clock forward by many days must not bypass the 24-hour throttle.
        val store = FakeUpdateCheckStore(now - 3_600_000, clock.monotonicNow - 3_600_000)
        val forwardClock = FakeUpdateClock(now + 2_592_000_000L, clock.monotonicNow)
        val discovery = UpdateDiscovery(client, store, forwardClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
        assertEquals(0, client.fetchCount)
    }

    @Test
    fun `check after 24 hours of monotonic time is allowed despite wall rollback`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val now = clock.now
        // Last successful check was just over 24 hours ago (monotonic, same boot).
        // Rolling the wall clock back must not block a genuinely due check.
        val store = FakeUpdateCheckStore(
            now - UpdateDiscovery.THROTTLE_MILLIS - 1,
            clock.monotonicNow - UpdateDiscovery.THROTTLE_MILLIS - 1
        )
        val rollbackClock = FakeUpdateClock(now - 86_400_000L, clock.monotonicNow)
        val discovery = UpdateDiscovery(client, store, rollbackClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.UpdateAvailable)
    }

    @Test
    fun `process recreation while elapsedRealtime continues is throttled then allowed at 24h`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastElapsed = 100_000_000L
        val lastWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(lastWall, lastElapsed)
        // elapsedRealtime is system-wide: it keeps increasing across app process
        // restarts in the same boot. A new UpdateDiscovery instance (new process)
        // must therefore see the same baseline, not a reboot.
        val continuedClock = FakeUpdateClock(lastWall + 3_600_000, lastElapsed + 3_600_000)
        val firstProcess = UpdateDiscovery(client, store, continuedClock, installedVersionCode = 2)

        val throttled = firstProcess.checkForUpdate(manual = false)
        assertTrue(throttled is UpdateDiscoveryResult.CheckFailed)
        assertTrue((throttled as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
        assertEquals(0, client.fetchCount)

        continuedClock.now = lastWall + UpdateDiscovery.THROTTLE_MILLIS
        continuedClock.monotonicNow = lastElapsed + UpdateDiscovery.THROTTLE_MILLIS
        val secondProcess = UpdateDiscovery(client, store, continuedClock, installedVersionCode = 2)

        val allowed = secondProcess.checkForUpdate(manual = false)
        assertTrue(allowed is UpdateDiscoveryResult.UpdateAvailable)
        assertEquals(1, client.fetchCount)
    }

    @Test
    fun `device reboot detected when elapsedRealtime resets`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastWall = 1_700_000_000_000L
        // Previous boot was up for 200s*1000ms when the last check succeeded.
        val store = FakeUpdateCheckStore(lastWall, 200_000_000L)

        // New boot: elapsedRealtime is far below the persisted value (reboot),
        // even though the wall clock is more than 24h past the last check.
        val rebootClock = FakeUpdateClock(
            lastWall + UpdateDiscovery.THROTTLE_MILLIS + 60_000L,
            60_000L
        )
        val discovery = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        // Recovery delay (1h after boot) has not elapsed: throttled, no fetch,
        // and no cross-boot monotonic comparison may allow the check early.
        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
        assertEquals(0, client.fetchCount)
        assertFalse(store.recordSuccessfulCheckCalled)
    }

    @Test
    fun `reboot recovery is throttled before one hour`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(lastWall, 200_000_000L)
        val rebootClock = FakeUpdateClock(
            lastWall + 3_600_000L,
            UpdateDiscovery.RECOVERY_DELAY_MILLIS - 1
        )
        val discovery = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
        assertEquals(0, client.fetchCount)
    }

    @Test
    fun `reboot recovery is allowed at one hour and persists new boot timestamps`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(lastWall, 200_000_000L)
        // Exactly one hour after the new boot; wall clock rolled back, which
        // must neither block nor be needed for the bounded recovery check.
        val rebootClock = FakeUpdateClock(
            lastWall - 86_400_000L,
            UpdateDiscovery.RECOVERY_DELAY_MILLIS
        )
        val discovery = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.UpdateAvailable)
        assertEquals(1, client.fetchCount)
        assertEquals(rebootClock.now, store.lastSuccessfulCheckMillis)
        assertEquals(rebootClock.monotonicNow, store.lastSuccessfulCheckElapsedRealtimeMillis)
        assertEquals(rebootClock.monotonicNow, store.lastRecordedElapsedRealtimeMillis)
    }

    @Test
    fun `repeated process recreation does not restart reboot recovery delay`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(lastWall, 200_000_000L)
        val rebootClock = FakeUpdateClock(
            lastWall + 3_600_000L,
            UpdateDiscovery.RECOVERY_DELAY_MILLIS - 60_000L
        )

        val firstProcess = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)
        val throttled = firstProcess.checkForUpdate(manual = false)
        assertTrue(throttled is UpdateDiscoveryResult.CheckFailed)
        assertTrue((throttled as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)

        // New process in the same boot, just past the 1h-after-boot instant.
        // If recreation restarted the delay, this would still be throttled.
        rebootClock.monotonicNow = UpdateDiscovery.RECOVERY_DELAY_MILLIS + 1
        rebootClock.now = lastWall + 3_600_000L + 61_000L
        val secondProcess = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val allowed = secondProcess.checkForUpdate(manual = false)
        assertTrue(allowed is UpdateDiscoveryResult.UpdateAvailable)
        assertEquals(1, client.fetchCount)
    }

    @Test
    fun `wall-clock rollback after reboot does not bypass recovery`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(lastWall, 200_000_000L)
        // 30 minutes after boot, wall clock rolled back by 3 days.
        val rebootClock = FakeUpdateClock(lastWall - 259_200_000L, 1_800_000L)
        val discovery = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
        assertEquals(0, client.fetchCount)
    }

    @Test
    fun `wall-clock forward adjustment after reboot does not bypass recovery`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(lastWall, 200_000_000L)
        // 30 minutes after boot, wall clock jumped forward by 30 days.
        val rebootClock = FakeUpdateClock(lastWall + 2_592_000_000L, 1_800_000L)
        val discovery = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Throttled)
        assertEquals(0, client.fetchCount)
    }

    @Test
    fun `failed recovery check does not persist successful-check timestamp`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.Network)
        val lastWall = 1_700_000_000_000L
        val lastElapsed = 200_000_000L
        val store = FakeUpdateCheckStore(lastWall, lastElapsed)
        // Recovery eligible (>= 1h after new boot), but the fetch fails.
        val rebootClock = FakeUpdateClock(lastWall + 3_600_000L, UpdateDiscovery.RECOVERY_DELAY_MILLIS)
        val discovery = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = false)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Network)
        assertEquals(1, client.fetchCount)
        assertFalse(store.recordSuccessfulCheckCalled)
        assertEquals(lastWall, store.lastSuccessfulCheckMillis)
        assertEquals(lastElapsed, store.lastSuccessfulCheckElapsedRealtimeMillis)
    }

    @Test
    fun `manual check bypasses throttling`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val now = clock.now
        val store = FakeUpdateCheckStore(now - 1000, clock.monotonicNow - 1000)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.UpdateAvailable)
        assertTrue(store.recordSuccessfulCheckCalled)
    }

    @Test
    fun `manual check bypasses reboot recovery throttle`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val lastWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(lastWall, 200_000_000L)
        // Only one minute after the new boot: automatic would be throttled.
        val rebootClock = FakeUpdateClock(lastWall + 60_000L, 60_000L)
        val discovery = UpdateDiscovery(client, store, rebootClock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.UpdateAvailable)
        assertEquals(60_000L, store.lastSuccessfulCheckElapsedRealtimeMillis)
    }

    @Test
    fun `network failure returns CheckFailed and does not update timestamp`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.Network)
        val now = clock.now
        val store = FakeUpdateCheckStore(
            now - UpdateDiscovery.THROTTLE_MILLIS - 1,
            clock.monotonicNow - UpdateDiscovery.THROTTLE_MILLIS - 1
        )
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.Network)
        assertEquals(now - UpdateDiscovery.THROTTLE_MILLIS - 1, store.lastSuccessfulCheckMillis)
        assertEquals(
            clock.monotonicNow - UpdateDiscovery.THROTTLE_MILLIS - 1,
            store.lastSuccessfulCheckElapsedRealtimeMillis
        )
        assertFalse(store.recordSuccessfulCheckCalled)
    }

    @Test
    fun `rate limit returns CheckFailed with RateLimited error`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.RateLimited)
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.RateLimited)
    }

    @Test
    fun `malformed metadata returns CheckFailed with MalformedMetadata error`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.MalformedMetadata)
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.MalformedMetadata)
    }

    @Test
    fun `missing asset returns CheckFailed with MissingAsset error`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.MissingAsset)
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.MissingAsset)
    }

    @Test
    fun `invalid URL returns CheckFailed with InvalidUrl error`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.InvalidUrl)
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        assertTrue((result as UpdateDiscoveryResult.CheckFailed).error is UpdateError.InvalidUrl)
    }

    @Test
    fun `server error 503 returns CheckFailed with ServerError`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.ServerError(503))
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        val result = discovery.checkForUpdate(manual = true)

        assertTrue(result is UpdateDiscoveryResult.CheckFailed)
        val error = (result as UpdateDiscoveryResult.CheckFailed).error
        assertTrue(error is UpdateError.ServerError)
        assertEquals(503, (error as UpdateError.ServerError).code)
    }

    @Test
    fun `concurrent automatic checks serialize and only one fetch occurs`() = runBlocking {
        val store = FakeUpdateCheckStore(0)
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        // Launch 5 concurrent automatic checks - all should be throttled except the first
        val results = coroutineScope {
            (1..5).map {
                async {
                    discovery.checkForUpdate(manual = false)
                }
            }.map { it.await() }
        }

        val updateAvailableCount = results.count { it is UpdateDiscoveryResult.UpdateAvailable }
        val throttledCount = results.count { it is UpdateDiscoveryResult.CheckFailed }

        // Only the first check should proceed; the rest should be throttled
        assertEquals(1, updateAvailableCount)
        assertEquals(4, throttledCount)
        assertEquals(1, client.fetchCount) // Only one network fetch
    }

    @Test
    fun `manual checks do not interfere with each other`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = standardUpdateInfo)
        val store = FakeUpdateCheckStore(0)
        val discovery = UpdateDiscovery(client, store, clock, installedVersionCode = 2)

        // Two manual checks back-to-back should both proceed
        val result1 = discovery.checkForUpdate(manual = true)
        val result2 = discovery.checkForUpdate(manual = true)

        assertTrue(result1 is UpdateDiscoveryResult.UpdateAvailable)
        assertTrue(result2 is UpdateDiscoveryResult.UpdateAvailable)
        assertEquals(clock.now, store.lastSuccessfulCheckMillis)
        assertTrue(store.recordSuccessfulCheckCalled)
    }
}
