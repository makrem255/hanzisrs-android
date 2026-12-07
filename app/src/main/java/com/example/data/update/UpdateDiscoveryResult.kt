package com.example.data.update

/**
 * Result of an update discovery check.
 */
sealed class UpdateDiscoveryResult {
    /** No update available; the installed version is current. */
    data class NoUpdate(val currentVersionCode: Int) : UpdateDiscoveryResult()

    /** An update is available with the given metadata. */
    data class UpdateAvailable(val info: UpdateInfo) : UpdateDiscoveryResult()

    /** The check itself failed; no update status could be determined. */
    data class CheckFailed(val error: UpdateError) : UpdateDiscoveryResult()
}
