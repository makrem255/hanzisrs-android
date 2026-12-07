package com.example.data.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedPreferencesUpdateCheckStoreTest {

    private val FILE_NAME = "hanzisrs_update_prefs"

    @After
    fun tearDown() {
        val context: Context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    @Test
    fun `initially returns 0 for lastSuccessfulCheckMillis`() {
        val context: Context = ApplicationProvider.getApplicationContext<Context>()
        val store = SharedPreferencesUpdateCheckStore(context)

        assertEquals(0L, store.lastSuccessfulCheckMillis)
        assertEquals(0L, store.lastSuccessfulCheckElapsedRealtimeMillis)
    }

    @Test
    fun `recordSuccessfulCheck persists and is readable`() {
        val context: Context = ApplicationProvider.getApplicationContext<Context>()
        val store = SharedPreferencesUpdateCheckStore(context)
        val wallMillis = 1_700_000_000_000L
        val elapsedRealtimeMillis = 1_600_000_000_000L

        store.recordSuccessfulCheck(wallMillis, elapsedRealtimeMillis)

        assertEquals(wallMillis, store.lastSuccessfulCheckMillis)
        assertEquals(elapsedRealtimeMillis, store.lastSuccessfulCheckElapsedRealtimeMillis)
    }

    @Test
    fun `recordSuccessfulCheck overwrites previous value`() {
        val context: Context = ApplicationProvider.getApplicationContext<Context>()
        val store = SharedPreferencesUpdateCheckStore(context)

        store.recordSuccessfulCheck(1_000_000_000_000L, 1_500_000_000_000L)
        store.recordSuccessfulCheck(2_000_000_000_000L, 1_600_000_000_000L)

        assertEquals(2_000_000_000_000L, store.lastSuccessfulCheckMillis)
        assertEquals(1_600_000_000_000L, store.lastSuccessfulCheckElapsedRealtimeMillis)
    }
}
