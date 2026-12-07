package com.example.ui.viewmodel

import com.example.data.update.UpdateCheckStore
import com.example.data.update.UpdateClock
import com.example.data.update.UpdateDiscovery
import com.example.data.update.UpdateDiscoveryResult
import com.example.data.update.UpdateError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * What the manual update-check surface can be showing.
 *
 * One value owned by [UpdateCheckController], rather than a nullable result
 * plus a separate loading flag that could disagree with it: a result is only
 * ever published by the attempt that produced it, and starting a new attempt
 * clears the previous result and failure before anything new can be drawn.
 *
 * [cooldownEndsAtElapsedRealtimeMillis] is expressed on the monotonic clock
 * ([UpdateClock.monotonicNow]) so the countdown presentation and the
 * controller's own validation share one time base.
 */
data class UpdateCheckUiState(
    val status: Status = Status.Idle,
    val availableVersionName: String? = null,
    val availableReleaseNotes: String? = null,
    val lastSuccessfulCheckMillis: Long? = null,
    val cooldownEndsAtElapsedRealtimeMillis: Long? = null,
    val failure: FailureKind? = null,
) {
    enum class Status { Idle, Checking, UpToDate, UpdateAvailable, Failed }

    enum class FailureKind { Network, RateLimited, ServerError, InvalidRelease, Unknown }
}

/**
 * Owns manual update checking for the settings surface.
 *
 * Thread confinement: every piece of coordination state here ([generation],
 * [lastAttemptStartElapsed], [activeJob], and every UI-state mutation) is
 * touched only on the Main context of [scope] — naturally `viewModelScope` in
 * production. [checkForUpdates] is invoked synchronously from Main-thread UI
 * events, and the seed/publish steps resume onto that same Main context
 * before comparing generations or writing state. IO workers only ever
 * *return values* (a discovery result, a stored timestamp); they never read
 * or mutate the coordination state.
 *
 * The discovery/store are created lazily through providers and first touched
 * inside IO blocks, so constructing this controller — or the ViewModel that
 * builds it — never opens the SharedPreferences file on Main.
 *
 * Cooldown: a manual attempt may start at most once every
 * [MANUAL_COOLDOWN_MILLIS]. The interval starts when the attempt *starts*
 * (stamped synchronously before launch, so failed attempts count too) and is
 * measured on the monotonic clock, so wall-clock adjustments cannot affect
 * it. It lives only in memory: it survives navigation and configuration
 * changes with the ViewModel, and resets when the process dies. It is
 * entirely separate from the 24-hour automatic throttle inside
 * [UpdateDiscovery], which this controller does not modify or consult —
 * manual attempts pass `manual = true`.
 */
class UpdateCheckController(
    private val discoveryProvider: () -> UpdateDiscovery,
    private val storeProvider: () -> UpdateCheckStore,
    private val clock: UpdateClock,
    private val scope: CoroutineScope,
) {
    companion object {
        const val MANUAL_COOLDOWN_MILLIS = 60_000L
    }

    private val discovery: UpdateDiscovery by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        discoveryProvider()
    }
    private val store: UpdateCheckStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        storeProvider()
    }

    private val _state = MutableStateFlow(UpdateCheckUiState())
    val state: StateFlow<UpdateCheckUiState> = _state.asStateFlow()

    // Main-confined coordination state. Written only from checkForUpdates()
    // (a Main-thread UI event) and from launch blocks resumed on Main.
    private var generation: Long = 0
    private var lastAttemptStartElapsed: Long? = null
    private var activeJob: Job? = null

    init {
        // Seed the last-successful timestamp without touching the store on
        // Main: read on IO, then compare generations back on Main and publish
        // only if no attempt has started in the meantime. An attempt that
        // already ran publishes its own fresher timestamp, so a late seed
        // must never overwrite it.
        val seedGeneration = generation
        scope.launch {
            val seeded = withContext(Dispatchers.IO) {
                store.lastSuccessfulCheckMillis.takeIf { it > 0L }
            }
            if (isActive && generation == seedGeneration &&
                _state.value.status == UpdateCheckUiState.Status.Idle) {
                _state.update { it.copy(lastSuccessfulCheckMillis = seeded) }
            }
        }
    }

    /**
     * Starts a manual check, unless one is already running or the 60-second
     * cooldown from the previous attempt's start has not yet elapsed. The
     * guard, the cooldown validation (read from the monotonic clock on every
     * call), the attempt stamp, and the transition to Checking all happen
     * synchronously on the calling (Main) thread, so rapid duplicate taps
     * cannot both reach the network.
     */
    fun checkForUpdates() {
        val now = clock.monotonicNow
        if (_state.value.status == UpdateCheckUiState.Status.Checking) return
        val lastStart = lastAttemptStartElapsed
        if (lastStart != null && now - lastStart < MANUAL_COOLDOWN_MILLIS) return

        lastAttemptStartElapsed = now
        generation++
        val attemptGeneration = generation
        _state.value = _state.value.copy(
            status = UpdateCheckUiState.Status.Checking,
            availableVersionName = null,
            availableReleaseNotes = null,
            failure = null,
            cooldownEndsAtElapsedRealtimeMillis = now + MANUAL_COOLDOWN_MILLIS,
        )

        activeJob = scope.launch {
            var published = false
            try {
                val (result, refreshedLastSuccess) = withContext(Dispatchers.IO) {
                    val discoveryResult = discovery.checkForUpdate(manual = true)
                    val lastSuccess = if (discoveryResult is UpdateDiscoveryResult.CheckFailed) {
                        null
                    } else {
                        store.lastSuccessfulCheckMillis.takeIf { it > 0L }
                    }
                    discoveryResult to lastSuccess
                }
                // Back on the owning Main context. A cancelled or superseded
                // attempt must never publish.
                ensureActive()
                if (generation != attemptGeneration) return@launch
                published = true
                _state.value = when (result) {
                    is UpdateDiscoveryResult.UpdateAvailable ->
                        _state.value.copy(
                            status = UpdateCheckUiState.Status.UpdateAvailable,
                            availableVersionName = result.info.versionName,
                            availableReleaseNotes = result.info.releaseNotes,
                            failure = null,
                            lastSuccessfulCheckMillis =
                                refreshedLastSuccess ?: _state.value.lastSuccessfulCheckMillis,
                        )
                    is UpdateDiscoveryResult.NoUpdate ->
                        _state.value.copy(
                            status = UpdateCheckUiState.Status.UpToDate,
                            availableVersionName = null,
                            availableReleaseNotes = null,
                            failure = null,
                            lastSuccessfulCheckMillis =
                                refreshedLastSuccess ?: _state.value.lastSuccessfulCheckMillis,
                        )
                    is UpdateDiscoveryResult.CheckFailed ->
                        _state.value.copy(
                            status = UpdateCheckUiState.Status.Failed,
                            availableVersionName = null,
                            availableReleaseNotes = null,
                            failure = result.error.toFailureKind(),
                            // lastSuccessfulCheckMillis deliberately untouched:
                            // a failed attempt does not move it.
                        )
                }
            } catch (e: CancellationException) {
                // Cancellation of the owning job/scope is never a user-visible
                // failure and must never be swallowed into one.
                throw e
            } finally {
                // Reset only a still-active attempt that this generation owns
                // and that published nothing. A completed result
                // (UpToDate/UpdateAvailable/Failed) is never overwritten.
                if (!published && generation == attemptGeneration) {
                    _state.update {
                        if (it.status == UpdateCheckUiState.Status.Checking) {
                            it.copy(status = UpdateCheckUiState.Status.Idle)
                        } else {
                            it
                        }
                    }
                }
                if (activeJob === currentCoroutineContext()[Job]) {
                    activeJob = null
                }
            }
        }
    }

    private fun UpdateError.toFailureKind(): UpdateCheckUiState.FailureKind = when (this) {
        UpdateError.Network -> UpdateCheckUiState.FailureKind.Network
        UpdateError.RateLimited -> UpdateCheckUiState.FailureKind.RateLimited
        is UpdateError.ServerError -> UpdateCheckUiState.FailureKind.ServerError
        UpdateError.MalformedMetadata,
        UpdateError.InvalidUrl,
        UpdateError.MissingAsset -> UpdateCheckUiState.FailureKind.InvalidRelease
        UpdateError.Throttled -> UpdateCheckUiState.FailureKind.Unknown
        is UpdateError.Unknown ->
            if (exception is IOException) {
                UpdateCheckUiState.FailureKind.Network
            } else {
                UpdateCheckUiState.FailureKind.Unknown
            }
    }
}
