package com.example.data.update

import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/**
 * Client for the public GitHub Releases API.
 *
 * Discovers whether a newer stable version of HanziSRS is available by reading
 * the latest release and its `update.json` metadata asset. Never sends credentials,
 * never downloads the APK, and never trusts arbitrary URLs without origin validation.
 *
 * Redirects are disabled at the OkHttp level ([followRedirects] = false). Every 3xx response
 * is handled manually by [followRedirectsManually], which validates each redirect target
 * against [ALLOWED_HOSTS] and HTTPS before following. Redirect loops and excessive hops
 * are rejected with [UpdateError.InvalidUrl].
 */
open class GitHubReleaseClient internal constructor(
    private val client: OkHttpClient,
    private val repoOwner: String = "makrem255",
    private val repoName: String = "hanzisrs-android",
    private val allowedHosts: Set<String> = DEFAULT_ALLOWED_HOSTS,
    private val maxRedirectHops: Int = DEFAULT_MAX_REDIRECT_HOPS,
    private val baseUrl: String = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest",
) {

    /** Allowed download URL hosts for GitHub release assets. */
    private val ALLOWED_HOSTS = allowedHosts

    /** Maximum number of manual redirect hops to follow. */
    private val MAX_REDIRECT_HOPS = maxRedirectHops

    companion object {
        private val DEFAULT_ALLOWED_HOSTS = setOf(
            "api.github.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )
        private val DEFAULT_MAX_REDIRECT_HOPS = 3
    }

    constructor() : this(
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
    )

    /**
     * Checks the latest stable GitHub Release and returns [UpdateInfo].
     *
     * The flow:
     * 1. Fetch `GET /repos/{owner}/{repo}/releases/latest`
     * 2. Find the `update.json` asset and the `HanziSRS.apk` asset
     * 3. Download and parse `update.json` metadata
     * 4. Validate all download URLs against allowed origins
     * 5. Return combined [UpdateInfo]
     *
     * Redirects are disabled at the OkHttp level ([followRedirects] = false). Any 3xx response
     * is returned to this client and handled by [followRedirectsManually], which validates every
     * redirect target against allowed origins before following. Redirect loops and excessive
     * hops are rejected.
     *
     * @throws UpdateError if the release cannot be fetched, parsed, or validated.
     * @throws UpdateError.Network on connectivity failure.
     * @throws UpdateError.RateLimited on HTTP 403/429.
     * @throws UpdateError.ServerError on HTTP 5xx.
     * @throws UpdateError.MalformedMetadata if the release or metadata is malformed.
     * @throws UpdateError.InvalidUrl if a download URL or redirect target fails origin validation.
     * @throws UpdateError.MissingAsset if a required asset is absent.
     */
    open suspend fun fetchLatestRelease(): UpdateInfo {
        val apiUrl = baseUrl

        // Validate the initial API URL before making the request.
        if (!isValidGithubUrl(apiUrl)) {
            throw UpdateError.InvalidUrl
        }

        val request = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "HanziSRS")
            .build()

        val response = followRedirectsManually(request, MAX_REDIRECT_HOPS)
        return try {
            if (!response.isSuccessful) {
                when (response.code) {
                    403, 429 -> throw UpdateError.RateLimited
                    in 500..599 -> throw UpdateError.ServerError(response.code)
                    else -> throw UpdateError.Network
                }
            }

            val body = response.body?.string().orEmpty()
            val release = parseReleaseResponse(body)

            // Download and parse update.json metadata
            val updateJsonUrl = release.updateJsonUrl
            if (!isValidGithubUrl(updateJsonUrl)) {
                throw UpdateError.InvalidUrl
            }

            val updateJsonRequest = Request.Builder()
                .url(updateJsonUrl)
                .header("User-Agent", "HanziSRS")
                .build()

            val updateJsonResponse = followRedirectsManually(updateJsonRequest, MAX_REDIRECT_HOPS)
            val updateJsonBody = try {
                if (!updateJsonResponse.isSuccessful) {
                    throw UpdateError.Network
                }
                updateJsonResponse.body?.string().orEmpty()
            } finally {
                updateJsonResponse.close()
            }

            val metadata = UpdateMetadataParser.parse(updateJsonBody)

            // Validate the APK download URL before returning
            if (!isValidGithubUrl(release.apkDownloadUrl)) {
                throw UpdateError.InvalidUrl
            }

            UpdateInfo(
                versionCode = metadata.versionCode,
                versionName = metadata.versionName,
                apkAssetName = metadata.apkAssetName,
                releaseNotes = metadata.releaseNotes,
                releasePageUrl = release.releasePageUrl,
                apkDownloadUrl = release.apkDownloadUrl,
            )
        } finally {
            response.close()
        }
    }

    /**
     * Executes an HTTP request following redirects manually, validating each redirect target
     * against allowed origins before proceeding.
     *
     * OkHttp's automatic redirect following is disabled ([followRedirects] = false), so every
     * 3xx response is returned to this method. We extract the `Location` header, validate it
     * against [ALLOWED_HOSTS] and HTTPS, and if valid, issue a new request to that URL.
     *
     * @param request the initial request to execute.
     * @param maxHops maximum number of redirect hops to follow.
     * @return the final response after following all valid redirects.
     * @throws UpdateError.InvalidUrl if a redirect target is invalid or the redirect loop
     *   exceeds [maxHops].
     */
    private suspend fun followRedirectsManually(
        initialRequest: Request,
        maxHops: Int
    ): Response {
        var currentRequest = initialRequest
        var hops = 0

        while (true) {
            val response = client.newCall(currentRequest).execute()

            when {
                response.isSuccessful -> return response
                response.code in 300..399 -> {
                    val location = response.header("Location")
                    if (location == null || location.isBlank()) {
                        response.close()
                        throw UpdateError.InvalidUrl
                    }
                    if (!isValidGithubUrl(location)) {
                        response.close()
                        throw UpdateError.InvalidUrl
                    }
                    hops++
                    if (hops > maxHops) {
                        response.close()
                        throw UpdateError.InvalidUrl
                    }
                    currentRequest = currentRequest.newBuilder()
                        .url(location)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "HanziSRS")
                        .build()
                    response.close()
                }
                else -> return response
            }
        }
    }

    private fun parseReleaseResponse(body: String): GitHubReleaseInfo {
        val obj = JSONObject(body)

        // draft and prerelease must both be present as JSON booleans; missing or wrong types
        // are rejected outright.
        val draftValue = obj.opt("draft")
        val prereleaseValue = obj.opt("prerelease")
        val draft = when (draftValue) {
            is Boolean -> draftValue
            else -> throw UpdateError.MalformedMetadata
        }
        val prerelease = when (prereleaseValue) {
            is Boolean -> prereleaseValue
            else -> throw UpdateError.MalformedMetadata
        }
        if (draft || prerelease) {
            throw UpdateError.MalformedMetadata
        }

        val releasePageUrl = obj.optString("html_url", "")
        if (releasePageUrl.isBlank()) {
            throw UpdateError.MissingAsset
        }

        val assets = obj.optJSONArray("assets")
        if (assets == null) {
            throw UpdateError.MissingAsset
        }

        var updateJsonUrl: String? = null
        var apkDownloadUrl: String? = null

        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val name = asset.optString("name", "")
            val url = asset.optString("browser_download_url", "")

            if (name.isBlank() || url.isBlank()) continue

            when (name) {
                "update.json" -> {
                    if (!isValidGithubUrl(url)) throw UpdateError.InvalidUrl
                    updateJsonUrl = url
                }
                "HanziSRS.apk" -> {
                    if (!isValidGithubUrl(url)) throw UpdateError.InvalidUrl
                    apkDownloadUrl = url
                }
            }
        }

        if (updateJsonUrl == null || updateJsonUrl.isBlank()) {
            throw UpdateError.MissingAsset
        }
        if (apkDownloadUrl == null || apkDownloadUrl.isBlank()) {
            throw UpdateError.MissingAsset
        }

        return GitHubReleaseInfo(
            updateJsonUrl = updateJsonUrl!!,
            apkDownloadUrl = apkDownloadUrl!!,
            releasePageUrl = releasePageUrl,
        )
    }

    /**
     * Validates that a URL uses HTTPS, targets an allowed host, and uses the default port.
     */
    internal fun isValidGithubUrl(url: String?): Boolean {
        if (url == null || url.isBlank()) return false
        return try {
            val uri = URI(url)
            uri.scheme == "https" && uri.host in ALLOWED_HOSTS && (uri.port == -1 || uri.port == 443)
        } catch (e: Exception) {
            false
        }
    }

    private data class GitHubReleaseInfo(
        val updateJsonUrl: String,
        val apkDownloadUrl: String,
        val releasePageUrl: String,
    )
}
