package com.example.data.update

/**
 * Classified failure of an update discovery check.
 *
 * Kept separate from [UpdateDiscoveryResult] so callers can distinguish
 * "no update available" from "the check itself failed" and from
 * "the check was throttled".
 *
 * Extends [Exception] so instances can be thrown and caught directly.
 */
sealed class UpdateError(message: String) : Exception(message) {
    /** Network connectivity failure (DNS, timeout, refused connection). */
    object Network : UpdateError("Network failure")

    /** GitHub API rate limit exceeded (HTTP 403 or 429). */
    object RateLimited : UpdateError("Rate limited")

    /** GitHub API server error (HTTP 5xx). */
    data class ServerError(val code: Int) : UpdateError("Server error HTTP $code")

    /** Release metadata was malformed or failed validation. */
    object MalformedMetadata : UpdateError("Malformed metadata")

    /** A download URL failed origin validation. */
    object InvalidUrl : UpdateError("Invalid URL")

    /** A required release asset was missing. */
    object MissingAsset : UpdateError("Missing asset")

    /** Any other unexpected failure. */
    data class Unknown(val exception: Throwable?) :
        UpdateError("Unknown error: ${exception?.message ?: "unknown"}")

    /** Automatic check skipped because it falls within the 24-hour throttle window. */
    object Throttled : UpdateError("Automatic check throttled")
}
