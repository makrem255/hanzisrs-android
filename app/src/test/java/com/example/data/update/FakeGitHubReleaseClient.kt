package com.example.data.update

import kotlinx.coroutines.CompletableDeferred

/**
 * Test double for [GitHubReleaseClient] that returns a canned [UpdateInfo]
 * or throws a canned [UpdateError], without touching the network.
 *
 * When [gate] is given, each fetch suspends until the test completes it,
 * which lets a test hold a request deterministically in flight (for example
 * to prove a second simultaneous request never starts a second fetch).
 */
open class FakeGitHubReleaseClient(
    val updateInfo: UpdateInfo? = null,
    var shouldFailWith: UpdateError? = null,
    var gate: CompletableDeferred<Unit>? = null,
) : GitHubReleaseClient() {

    var fetchCount: Int = 0

    override suspend fun fetchLatestRelease(): UpdateInfo {
        fetchCount++
        gate?.await()
        shouldFailWith?.let { throw it }
        return updateInfo ?: throw UpdateError.MissingAsset
    }
}
