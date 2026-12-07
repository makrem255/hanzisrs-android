package com.example.ui.viewmodel

import com.example.data.update.FakeGitHubReleaseClient
import com.example.data.update.FakeUpdateCheckStore
import com.example.data.update.FakeUpdateClock
import com.example.data.update.UpdateDiscovery
import com.example.data.update.UpdateError
import com.example.data.update.UpdateInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckControllerTest {

    private val updateInfo = UpdateInfo(
        versionCode = 3,
        versionName = "1.2",
        apkAssetName = "HanziSRS.apk",
        releaseNotes = "Bug fixes",
        releasePageUrl = "https://github.com/test/test/releases/tag/v1.2",
        apkDownloadUrl = "https://github.com/test/test/releases/download/v1.2/HanziSRS.apk",
    )

    private fun controller(
        client: FakeGitHubReleaseClient,
        store: FakeUpdateCheckStore = FakeUpdateCheckStore(),
        clock: FakeUpdateClock = FakeUpdateClock(1_700_000_000_000L, 10_000_000L),
        scope: CoroutineScope = CoroutineScope(Job() + Dispatchers.Unconfined),
    ): UpdateCheckController = UpdateCheckController(
        discoveryProvider = { UpdateDiscovery(client, store, clock, installedVersionCode = 2) },
        storeProvider = { store },
        clock = clock,
        scope = scope,
    )

    private suspend fun awaitStatus(
        controller: UpdateCheckController,
        status: UpdateCheckUiState.Status,
    ): UpdateCheckUiState = withTimeout(5_000) {
        controller.state.first { it.status == status }
    }

    private suspend fun awaitFetchCount(client: FakeGitHubReleaseClient, expected: Int) {
        withTimeout(5_000) {
            while (client.fetchCount < expected) {
                kotlinx.coroutines.delay(1)
            }
        }
    }

    @Test
    fun `successful check publishes version name and release notes only`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = updateInfo)
        val clock = FakeUpdateClock(1_700_000_000_000L, 10_000_000L)
        val controller = controller(client, clock = clock)

        controller.checkForUpdates()
        val state = awaitStatus(controller, UpdateCheckUiState.Status.UpdateAvailable)

        assertEquals("1.2", state.availableVersionName)
        assertEquals("Bug fixes", state.availableReleaseNotes)
        assertNull(state.failure)
        assertEquals(clock.now, state.lastSuccessfulCheckMillis)
        assertEquals(1, client.fetchCount)
    }

    @Test
    fun `no update publishes UpToDate`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = updateInfo.copy(versionCode = 2))
        val controller = controller(client)

        controller.checkForUpdates()
        val state = awaitStatus(controller, UpdateCheckUiState.Status.UpToDate)

        assertNull(state.availableVersionName)
        assertNull(state.failure)
    }

    @Test
    fun `two simultaneous taps produce exactly one fetch`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val client = FakeGitHubReleaseClient(updateInfo = updateInfo, gate = gate)
        val controller = controller(client)

        controller.checkForUpdates()
        controller.checkForUpdates()
        awaitFetchCount(client, 1)
        assertTrue(
            controller.state.value.status == UpdateCheckUiState.Status.Checking
        )

        gate.complete(Unit)
        awaitStatus(controller, UpdateCheckUiState.Status.UpdateAvailable)
        assertEquals(1, client.fetchCount)
    }

    @Test
    fun `cooldown rejects before sixty seconds and allows at exactly sixty`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = updateInfo.copy(versionCode = 2))
        val clock = FakeUpdateClock(1_700_000_000_000L, 10_000_000L)
        val controller = controller(client, clock = clock)

        controller.checkForUpdates()
        awaitStatus(controller, UpdateCheckUiState.Status.UpToDate)
        assertEquals(1, client.fetchCount)

        clock.monotonicNow += UpdateCheckController.MANUAL_COOLDOWN_MILLIS - 1
        controller.checkForUpdates()
        assertEquals(1, client.fetchCount)

        clock.monotonicNow += 1
        controller.checkForUpdates()
        awaitFetchCount(client, 2)
        awaitStatus(controller, UpdateCheckUiState.Status.UpToDate)
        assertEquals(2, client.fetchCount)
    }

    @Test
    fun `failed attempt also starts the cooldown`() = runBlocking {
        val client = FakeGitHubReleaseClient(shouldFailWith = UpdateError.Network)
        val clock = FakeUpdateClock(1_700_000_000_000L, 10_000_000L)
        val controller = controller(client, clock = clock)

        controller.checkForUpdates()
        val failed = awaitStatus(controller, UpdateCheckUiState.Status.Failed)
        assertEquals(UpdateCheckUiState.FailureKind.Network, failed.failure)
        assertNull(failed.lastSuccessfulCheckMillis)
        assertEquals(1, client.fetchCount)

        clock.monotonicNow += 30_000L
        controller.checkForUpdates()
        assertEquals(1, client.fetchCount)

        clock.monotonicNow += 30_000L
        controller.checkForUpdates()
        awaitFetchCount(client, 2)
        awaitStatus(controller, UpdateCheckUiState.Status.Failed)
        assertEquals(2, client.fetchCount)
    }

    @Test
    fun `starting a new attempt clears previous result and later failure retains no update`() = runBlocking {
        val client = FakeGitHubReleaseClient(updateInfo = updateInfo)
        val clock = FakeUpdateClock(1_700_000_000_000L, 10_000_000L)
        val controller = controller(client, clock = clock)

        controller.checkForUpdates()
        val available = awaitStatus(controller, UpdateCheckUiState.Status.UpdateAvailable)
        assertEquals("1.2", available.availableVersionName)
        val lastSuccess = available.lastSuccessfulCheckMillis

        // Second attempt, held in flight by a fresh gate.
        clock.monotonicNow += UpdateCheckController.MANUAL_COOLDOWN_MILLIS
        clock.now += UpdateCheckController.MANUAL_COOLDOWN_MILLIS
        val gate = CompletableDeferred<Unit>()
        client.gate = gate
        client.shouldFailWith = UpdateError.Network
        controller.checkForUpdates()

        val checking = awaitStatus(controller, UpdateCheckUiState.Status.Checking)
        assertNull(checking.availableVersionName)
        assertNull(checking.availableReleaseNotes)
        assertNull(checking.failure)
        assertEquals(lastSuccess, checking.lastSuccessfulCheckMillis)

        gate.complete(Unit)
        val failed = awaitStatus(controller, UpdateCheckUiState.Status.Failed)
        assertNull(failed.availableVersionName)
        assertNull(failed.availableReleaseNotes)
        assertEquals(UpdateCheckUiState.FailureKind.Network, failed.failure)
        assertEquals(lastSuccess, failed.lastSuccessfulCheckMillis)
    }

    @Test
    fun `cancellation publishes no result and resets checking to idle`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val client = FakeGitHubReleaseClient(updateInfo = updateInfo, gate = gate)
        val job = Job()
        val scope = CoroutineScope(job + Dispatchers.Unconfined)
        val controller = controller(client, scope = scope)

        controller.checkForUpdates()
        awaitFetchCount(client, 1)
        assertTrue(controller.state.value.status == UpdateCheckUiState.Status.Checking)

        job.cancel()
        val settled = awaitStatus(controller, UpdateCheckUiState.Status.Idle)
        assertNull(settled.availableVersionName)
        assertNull(settled.failure)
        assertEquals(1, client.fetchCount)
    }

    @Test
    fun `process recreation reseeds last success and resets cooldown`() = runBlocking {
        val seededWall = 1_700_000_000_000L
        val store = FakeUpdateCheckStore(seededWall, 5_000_000L)
        val client = FakeGitHubReleaseClient(updateInfo = updateInfo.copy(versionCode = 2))
        // A fresh controller (new process): monotonic restarted, no cooldown
        // memory, but the persisted success timestamp is re-seeded from IO.
        val clock = FakeUpdateClock(seededWall + 3_600_000L, 10_000L)
        val recreated = controller(client, store = store, clock = clock)

        val seeded = withTimeout(5_000) {
            recreated.state.first { it.lastSuccessfulCheckMillis == seededWall }
        }
        assertEquals(UpdateCheckUiState.Status.Idle, seeded.status)
        assertNull(seeded.cooldownEndsAtElapsedRealtimeMillis)

        // Immediate manual attempt is allowed: cooldown did not survive.
        recreated.checkForUpdates()
        awaitStatus(recreated, UpdateCheckUiState.Status.UpToDate)
        assertEquals(1, client.fetchCount)
    }
}
