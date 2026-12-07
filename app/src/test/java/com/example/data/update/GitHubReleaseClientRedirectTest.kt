package com.example.data.update

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Executable redirect-security tests for [GitHubReleaseClient].
 *
 * This project has no MockWebServer dependency, so transport is faked with a
 * recording OkHttp application interceptor: every request still executes
 * through a real [OkHttpClient] call and the client's manual redirect loop,
 * while each request URL and headers are captured and no network is touched.
 * The Robolectric runner provides a real `org.json` implementation (the
 * android.jar stub throws), matching [UpdateMetadataParserTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubReleaseClientRedirectTest {

    private val apiUrl = "https://api.github.com/repos/test/test/releases/latest"
    private val releasePageUrl = "https://github.com/test/test/releases/tag/v1.2"
    private val updateJsonUrl =
        "https://github.com/test/test/releases/download/v1.2/update.json"
    private val apkUrl =
        "https://github.com/test/test/releases/download/v1.2/HanziSRS.apk"
    private val metadataJson =
        """{"versionCode":3,"versionName":"1.2","apkAssetName":"HanziSRS.apk","releaseNotes":"Bug fixes"}"""

    /** OkHttp interceptor that records every request and replies via [handler]. */
    private class RecordingInterceptor(
        private val handler: (Request) -> Response
    ) : Interceptor {
        val requests = mutableListOf<Request>()

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            requests.add(request)
            return handler(request)
        }

        fun requestedUrls(): List<String> = requests.map { it.url.toString() }
    }

    private fun jsonResponse(request: Request, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    private fun redirectResponse(request: Request, location: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(302)
            .message("Found")
            .header("Location", location)
            .body("".toResponseBody("text/plain".toMediaType()))
            .build()

    private fun releaseJson(updateJson: String = updateJsonUrl, apk: String = apkUrl): String =
        """{"draft":false,"prerelease":false,"html_url":"$releasePageUrl","assets":""" +
            """[{"name":"update.json","browser_download_url":"$updateJson"},""" +
            """{"name":"HanziSRS.apk","browser_download_url":"$apk"}]}"""

    private fun clientWith(
        interceptor: RecordingInterceptor,
        baseUrl: String = apiUrl,
        maxRedirectHops: Int = 3
    ): GitHubReleaseClient =
        GitHubReleaseClient(
            client = OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .followRedirects(false)
                .addInterceptor(interceptor)
                .build(),
            repoOwner = "test",
            repoName = "test",
            maxRedirectHops = maxRedirectHops,
            baseUrl = baseUrl
        )

    /** Runs [block], requiring it to throw [UpdateError.InvalidUrl]. */
    private fun assertInvalidUrl(block: () -> Unit) {
        try {
            block()
        } catch (expected: UpdateError.InvalidUrl) {
            return
        }
        throw AssertionError("Expected UpdateError.InvalidUrl, but the call succeeded")
    }

    @Test
    fun `redirect to release-assets githubusercontent is followed`() = runBlocking {
        val redirectTarget =
            "https://release-assets.githubusercontent.com/github/test/test/releases/latest.json"
        val interceptor = RecordingInterceptor { request ->
            when (request.url.toString()) {
                apiUrl -> redirectResponse(request, redirectTarget)
                redirectTarget -> jsonResponse(request, releaseJson())
                updateJsonUrl -> jsonResponse(request, metadataJson)
                else -> throw AssertionError("Unexpected request: ${request.url}")
            }
        }
        val client = clientWith(interceptor)

        val result = client.fetchLatestRelease()

        assertEquals(3, result.versionCode)
        assertEquals("1.2", result.versionName)
        assertEquals(apkUrl, result.apkDownloadUrl)
        assertEquals(
            listOf(apiUrl, redirectTarget, updateJsonUrl),
            interceptor.requestedUrls()
        )
    }

    @Test
    fun `redirect to objects githubusercontent is allowed`() = runBlocking {
        val redirectTarget =
            "https://objects.githubusercontent.com/github/test/test/update.json?sig=abc123"
        val interceptor = RecordingInterceptor { request ->
            when (request.url.toString()) {
                apiUrl -> jsonResponse(request, releaseJson())
                updateJsonUrl -> redirectResponse(request, redirectTarget)
                redirectTarget -> jsonResponse(request, metadataJson)
                else -> throw AssertionError("Unexpected request: ${request.url}")
            }
        }
        val client = clientWith(interceptor)

        val result = client.fetchLatestRelease()

        assertEquals(3, result.versionCode)
        assertEquals(apkUrl, result.apkDownloadUrl)
        assertEquals(
            listOf(apiUrl, updateJsonUrl, redirectTarget),
            interceptor.requestedUrls()
        )
    }

    @Test
    fun `untrusted redirect host is rejected`() = runBlocking {
        val evilUrl = "https://evil.example/malware.apk"
        val interceptor = RecordingInterceptor { request ->
            when (request.url.toString()) {
                apiUrl -> redirectResponse(request, evilUrl)
                else -> throw AssertionError("Rejected destination was requested: ${request.url}")
            }
        }
        val client = clientWith(interceptor)

        assertInvalidUrl { runBlocking { client.fetchLatestRelease() } }

        // The rejected destination must never be requested.
        assertEquals(listOf(apiUrl), interceptor.requestedUrls())
    }

    @Test
    fun `https to http downgrade redirect is rejected`() = runBlocking {
        val downgradeUrl = "http://release-assets.githubusercontent.com/v1/release.json"
        val interceptor = RecordingInterceptor { request ->
            when (request.url.toString()) {
                apiUrl -> redirectResponse(request, downgradeUrl)
                else -> throw AssertionError("Rejected destination was requested: ${request.url}")
            }
        }
        val client = clientWith(interceptor)

        assertInvalidUrl { runBlocking { client.fetchLatestRelease() } }

        assertEquals(listOf(apiUrl), interceptor.requestedUrls())
    }

    @Test
    fun `redirect to non-default port is rejected`() = runBlocking {
        val badPortUrl = "https://release-assets.githubusercontent.com:8443/v1/release.json"
        val interceptor = RecordingInterceptor { request ->
            when (request.url.toString()) {
                apiUrl -> redirectResponse(request, badPortUrl)
                else -> throw AssertionError("Rejected destination was requested: ${request.url}")
            }
        }
        val client = clientWith(interceptor)

        assertInvalidUrl { runBlocking { client.fetchLatestRelease() } }

        assertEquals(listOf(apiUrl), interceptor.requestedUrls())
    }

    @Test
    fun `redirect loop is rejected`() = runBlocking {
        val loopUrl = "https://github.com/test/test/loop"
        val interceptor = RecordingInterceptor { request ->
            // Every response redirects (back) to the same allowlisted URL.
            redirectResponse(request, loopUrl)
        }
        val client = clientWith(interceptor, maxRedirectHops = 3)

        assertInvalidUrl { runBlocking { client.fetchLatestRelease() } }

        // Initial request + 3 followed hops; the 4th redirect exceeds the limit.
        assertEquals(
            listOf(apiUrl, loopUrl, loopUrl, loopUrl),
            interceptor.requestedUrls()
        )
    }

    @Test
    fun `redirect chain exceeding maximum hops is rejected`() = runBlocking {
        fun hop(n: Int) = "https://github.com/test/test/hop$n"
        val interceptor = RecordingInterceptor { request ->
            when (request.url.toString()) {
                apiUrl -> redirectResponse(request, hop(1))
                hop(1) -> redirectResponse(request, hop(2))
                hop(2) -> redirectResponse(request, hop(3))
                hop(3) -> redirectResponse(request, hop(4))
                else -> throw AssertionError("Beyond-limit destination was requested: ${request.url}")
            }
        }
        val client = clientWith(interceptor, maxRedirectHops = 3)

        assertInvalidUrl { runBlocking { client.fetchLatestRelease() } }

        // hop(4) is the would-be 4th hop: it must never be requested.
        assertEquals(
            listOf(apiUrl, hop(1), hop(2), hop(3)),
            interceptor.requestedUrls()
        )
    }

    @Test
    fun `invalid initial API URL is rejected before any request`() = runBlocking {
        val invalidBaseUrls = listOf(
            "http://api.github.com/repos/test/test/releases/latest",
            "https://evil.example/repos/test/test/releases/latest"
        )
        for (baseUrl in invalidBaseUrls) {
            val interceptor = RecordingInterceptor { request ->
                throw AssertionError("No request may be made for invalid baseUrl: ${request.url}")
            }
            val client = clientWith(interceptor, baseUrl = baseUrl)

            assertInvalidUrl { runBlocking { client.fetchLatestRelease() } }

            assertTrue(
                "Expected zero requests for $baseUrl",
                interceptor.requests.isEmpty()
            )
        }
    }

    @Test
    fun `sensitive headers are not forwarded to redirected host`() = runBlocking {
        val redirectTarget =
            "https://release-assets.githubusercontent.com/github/test/test/releases/latest.json"
        val interceptor = RecordingInterceptor { request ->
            when (request.url.toString()) {
                apiUrl -> redirectResponse(request, redirectTarget)
                redirectTarget -> jsonResponse(request, releaseJson())
                updateJsonUrl -> jsonResponse(request, metadataJson)
                else -> throw AssertionError("Unexpected request: ${request.url}")
            }
        }
        val client = clientWith(interceptor)

        client.fetchLatestRelease()

        assertEquals(3, interceptor.requests.size)
        val redirectedRequest = interceptor.requests[1]
        assertEquals(redirectTarget, redirectedRequest.url.toString())
        assertNull(redirectedRequest.header("Authorization"))
        assertNull(redirectedRequest.header("Cookie"))
        assertEquals("HanziSRS", redirectedRequest.header("User-Agent"))
        assertEquals(
            "application/vnd.github+json",
            redirectedRequest.header("Accept")
        )
        // Sanity: the initial request also carried no sensitive headers.
        assertNull(interceptor.requests[0].header("Authorization"))
        assertNull(interceptor.requests[0].header("Cookie"))
    }
}

