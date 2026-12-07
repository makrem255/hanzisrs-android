package com.example.data.update

/**
 * Immutable description of an available app update discovered from GitHub Releases.
 *
 * All fields originate from signed release metadata; no field is derived from
 * user input or an unvalidated URL.
 */
data class UpdateInfo(
    /** The release's explicit version code. Higher than installed means an update is available. */
    val versionCode: Int,
    /** Human-readable version name from the release. */
    val versionName: String,
    /** The expected APK asset name. Always "HanziSRS.apk" for this project. */
    val apkAssetName: String,
    /** Release notes from the update metadata, or empty string if absent. */
    val releaseNotes: String,
    /** URL of the GitHub release page. */
    val releasePageUrl: String,
    /** Direct download URL for the APK asset, from the GitHub API. */
    val apkDownloadUrl: String,
)
