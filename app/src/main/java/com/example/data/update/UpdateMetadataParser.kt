package com.example.data.update

import org.json.JSONException
import org.json.JSONObject

/**
 * Parses and validates the `update.json` metadata asset from a GitHub Release.
 *
 * The contract is strict: only well-formed JSON with the expected fields and
 * asset name is accepted. Anything else is treated as malformed metadata.
 *
 * ## Contract
 *
 * ```json
 * {
 *   "versionCode": 3,
 *   "versionName": "1.2",
 *   "apkAssetName": "HanziSRS.apk",
 *   "releaseNotes": "Description of the update"
 * }
 * ```
 *
 * - `versionCode`: positive integer; mandatory.
 * - `versionName`: non-empty string; mandatory.
 * - `apkAssetName`: must be exactly `HanziSRS.apk`; mandatory.
 * - `releaseNotes`: optional string; defaults to empty string.
 */
object UpdateMetadataParser {

    /** The exact APK asset name this project expects. */
    const val EXPECTED_APK_ASSET_NAME = "HanziSRS.apk"

    /**
     * Parses the raw `update.json` string into [UpdateMetadata].
     *
     * @throws JSONException if the JSON is malformed.
     * @throws IllegalArgumentException if field types or values are invalid.
     */
    fun parse(json: String): UpdateMetadata {
        val obj = JSONObject(json)

        val versionCodeValue = obj.opt("versionCode")
        val versionCode = when (versionCodeValue) {
            is Int -> versionCodeValue
            else -> -1
        }
        if (versionCode <= 0) {
            throw IllegalArgumentException("versionCode must be a positive integer, was $versionCode")
        }

        val versionName = obj.optString("versionName", "")
        if (versionName.isBlank()) {
            throw IllegalArgumentException("versionName must be a non-empty string")
        }

        val apkAssetName = obj.optString("apkAssetName", "")
        if (apkAssetName != EXPECTED_APK_ASSET_NAME) {
            throw IllegalArgumentException(
                "unexpected apkAssetName '$apkAssetName', expected '$EXPECTED_APK_ASSET_NAME'"
            )
        }

        val releaseNotes = obj.optString("releaseNotes", "")

        return UpdateMetadata(
            versionCode = versionCode,
            versionName = versionName,
            apkAssetName = apkAssetName,
            releaseNotes = releaseNotes,
        )
    }
}

/**
 * Parsed and validated update metadata from `update.json`.
 */
data class UpdateMetadata(
    val versionCode: Int,
    val versionName: String,
    val apkAssetName: String,
    val releaseNotes: String,
)
