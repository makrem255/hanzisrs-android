package com.example.ui.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.update.FakeGitHubReleaseClient
import com.example.data.update.FakeUpdateCheckStore
import com.example.data.update.FakeUpdateClock
import com.example.data.update.UpdateDiscovery
import com.example.data.update.UpdateInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainViewModelUpdateCheckTest {

    private val updateInfo = UpdateInfo(
        versionCode = 3,
        versionName = "1.2",
        apkAssetName = "HanziSRS.apk",
        releaseNotes = "Bug fixes",
        releasePageUrl = "https://github.com/test/test/releases/tag/v1.2",
        apkDownloadUrl = "https://github.com/test/test/releases/download/v1.2/HanziSRS.apk",
    )

    @Test
    fun `primary Application constructor exists for the default ViewModel factory`() {
        // AndroidViewModelFactory instantiates via
        // getConstructor(Application::class.java); the secondary test-seam
        // constructor must never replace that exact public constructor.
        val constructor = MainViewModel::class.java.getConstructor(Application::class.java)
        assertNotNull(constructor)
    }

    @Test
    fun `duplicate taps through the view model produce exactly one fetch`() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val gate = CompletableDeferred<Unit>()
            val client = FakeGitHubReleaseClient(updateInfo = updateInfo, gate = gate)
            val store = FakeUpdateCheckStore()
            val clock = FakeUpdateClock(1_700_000_000_000L, 10_000_000L)
            val controller = UpdateCheckController(
                discoveryProvider = {
                    UpdateDiscovery(client, store, clock, installedVersionCode = 2)
                },
                storeProvider = { store },
                clock = clock,
                scope = CoroutineScope(Job() + Dispatchers.Unconfined),
            )
            val viewModel = MainViewModel(
                ApplicationProvider.getApplicationContext<Application>(),
                controller,
            )

            viewModel.checkForUpdates()
            viewModel.checkForUpdates()

            runBlocking {
                withTimeout(5_000) {
                    while (client.fetchCount < 1) delay(1)
                }
                assertTrue(
                    viewModel.updateCheckState.value.status ==
                        UpdateCheckUiState.Status.Checking
                )
                gate.complete(Unit)
                val terminal = withTimeout(5_000) {
                    viewModel.updateCheckState.first {
                        it.status == UpdateCheckUiState.Status.UpdateAvailable
                    }
                }
                assertEquals("1.2", terminal.availableVersionName)
                assertEquals("Bug fixes", terminal.availableReleaseNotes)
                assertEquals(1, client.fetchCount)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
