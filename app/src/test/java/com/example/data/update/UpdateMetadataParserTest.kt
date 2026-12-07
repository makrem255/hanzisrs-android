package com.example.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateMetadataParserTest {

    @Test
    fun `valid metadata parses successfully`() {
        val json = """{
            "versionCode": 3,
            "versionName": "1.2",
            "apkAssetName": "HanziSRS.apk",
            "releaseNotes": "Bug fixes and improvements"
        }"""
        val metadata = UpdateMetadataParser.parse(json)

        assertEquals(3, metadata.versionCode)
        assertEquals("1.2", metadata.versionName)
        assertEquals("HanziSRS.apk", metadata.apkAssetName)
        assertEquals("Bug fixes and improvements", metadata.releaseNotes)
    }

    @Test
    fun `missing releaseNotes defaults to empty string`() {
        val json = """{
            "versionCode": 3,
            "versionName": "1.2",
            "apkAssetName": "HanziSRS.apk"
        }"""
        val metadata = UpdateMetadataParser.parse(json)

        assertEquals("", metadata.releaseNotes)
    }

    @Test
    fun `missing versionCode throws IllegalArgumentException`() {
        val json = """{
            "versionName": "1.2",
            "apkAssetName": "HanziSRS.apk"
        }"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("versionCode") == true)
        }
    }

    @Test
    fun `zero versionCode throws`() {
        val json = """{"versionCode": 0, "versionName": "1.2", "apkAssetName": "HanziSRS.apk"}"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("versionCode") == true)
        }
    }

    @Test
    fun `negative versionCode throws`() {
        val json = """{"versionCode": -5, "versionName": "1.2", "apkAssetName": "HanziSRS.apk"}"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("versionCode") == true)
        }
    }

    @Test
    fun `missing versionName throws`() {
        val json = """{"versionCode": 3, "apkAssetName": "HanziSRS.apk"}"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("versionName") == true)
        }
    }

    @Test
    fun `blank versionName throws`() {
        val json = """{"versionCode": 3, "versionName": "   ", "apkAssetName": "HanziSRS.apk"}"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("versionName") == true)
        }
    }

    @Test
    fun `missing apkAssetName throws`() {
        val json = """{"versionCode": 3, "versionName": "1.2"}"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("apkAssetName") == true)
        }
    }

    @Test
    fun `unexpected apkAssetName throws`() {
        val json = """{"versionCode": 3, "versionName": "1.2", "apkAssetName": "other.apk"}"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("apkAssetName") == true)
        }
    }

    @Test
    fun `wrong JSON type for versionCode throws`() {
        val json = """{"versionCode": "3", "versionName": "1.2", "apkAssetName": "HanziSRS.apk"}"""
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message?.contains("versionCode") == true)
        } catch (e: org.json.JSONException) {
            // Also acceptable - JSONObject may reject the type at parse time
        }
    }

    @Test
    fun `malformed JSON throws JSONException`() {
        val json = "{not valid json"
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected JSONException")
        } catch (e: org.json.JSONException) {
            // expected
        }
    }

    @Test
    fun `empty JSON object throws`() {
        val json = "{}"
        try {
            UpdateMetadataParser.parse(json)
            fail("Expected exception")
        } catch (e: Exception) {
            // Any exception is acceptable - missing mandatory fields
        }
    }
}
