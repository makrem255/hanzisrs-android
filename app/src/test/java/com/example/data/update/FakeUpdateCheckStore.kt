package com.example.data.update

/**
 * Test double for [UpdateCheckStore] that keeps state in memory.
 *
 * Wall-clock and elapsed-realtime timestamps are stored separately, mirroring
 * [SharedPreferencesUpdateCheckStore], so tests can express same-boot,
 * process-restart, and reboot scenarios independently of each other.
 */
class FakeUpdateCheckStore(
    private var lastWallMillis: Long = 0,
    private var lastElapsedRealtimeMillis: Long = 0
) : UpdateCheckStore {
    override var lastSuccessfulCheckMillis: Long
        get() = lastWallMillis
        private set(value) {
            lastWallMillis = value
        }

    override var lastSuccessfulCheckElapsedRealtimeMillis: Long
        get() = lastElapsedRealtimeMillis
        private set(value) {
            lastElapsedRealtimeMillis = value
        }

    var recordSuccessfulCheckCalled: Boolean = false
    var lastRecordedMillis: Long? = null
    var lastRecordedElapsedRealtimeMillis: Long? = null

    override fun recordSuccessfulCheck(wallMillis: Long, elapsedRealtimeMillis: Long) {
        recordSuccessfulCheckCalled = true
        lastRecordedMillis = wallMillis
        lastRecordedElapsedRealtimeMillis = elapsedRealtimeMillis
        lastWallMillis = wallMillis
        lastElapsedRealtimeMillis = elapsedRealtimeMillis
    }
}
