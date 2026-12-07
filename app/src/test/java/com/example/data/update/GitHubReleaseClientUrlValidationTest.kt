package com.example.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseClientUrlValidationTest {

    private val client = GitHubReleaseClient()

    @Test
    fun `accepts valid https github com url`() {
        assertTrue(client.isValidGithubUrl("https://github.com/org/repo/releases/download/v1/HanziSRS.apk"))
    }

    @Test
    fun `accepts valid https objects github com url`() {
        assertTrue(client.isValidGithubUrl("https://objects.githubusercontent.com/v1/HanziSRS.apk"))
    }

    @Test
    fun `accepts valid https release-assets github com url`() {
        assertTrue(client.isValidGithubUrl("https://release-assets.githubusercontent.com/v1/HanziSRS.apk"))
    }

    @Test
    fun `accepts valid https api github com url`() {
        assertTrue(client.isValidGithubUrl("https://api.github.com/repos/makrem255/hanzisrs-android/releases/latest"))
    }

    @Test
    fun `rejects http url`() {
        assertFalse(client.isValidGithubUrl("http://github.com/org/repo/releases/download/v1/HanziSRS.apk"))
    }

    @Test
    fun `rejects unapproved host`() {
        assertFalse(client.isValidGithubUrl("https://evil.com/malware.apk"))
    }

    @Test
    fun `rejects port number`() {
        assertFalse(client.isValidGithubUrl("https://github.com:8443/org/repo/releases/download/v1/HanziSRS.apk"))
    }

    @Test
    fun `rejects null url`() {
        assertFalse(client.isValidGithubUrl(null))
    }

    @Test
    fun `rejects empty string`() {
        assertFalse(client.isValidGithubUrl(""))
    }

    @Test
    fun `rejects blank string`() {
        assertFalse(client.isValidGithubUrl("   "))
    }

    @Test
    fun `rejects non url string`() {
        assertFalse(client.isValidGithubUrl("not-a-url"))
    }

    @Test
    fun `rejects ftp scheme`() {
        assertFalse(client.isValidGithubUrl("ftp://github.com/org/repo/releases/download/v1/HanziSRS.apk"))
    }
}
