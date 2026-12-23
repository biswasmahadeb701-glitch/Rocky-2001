package com.example.update

import java.io.File

data class RemoteVersionInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String = "",
    val releaseNotes: String = "",
    val minSupportedVersionCode: Int = 1,
    val forceUpdate: Boolean = false,
    val releaseDate: String = "",
    val releaseChannel: String = "stable"
)

data class UpdateDecision(
    val isUpdateAvailable: Boolean,
    val isMandatory: Boolean
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(
        val currentVersionCode: Int,
        val currentVersionName: String,
        val checkedAtMillis: Long
    ) : AppUpdateState

    data class UpdateAvailable(
        val remote: RemoteVersionInfo,
        val currentVersionCode: Int,
        val currentVersionName: String,
        val isMandatory: Boolean
    ) : AppUpdateState

    data class Downloading(
        val remote: RemoteVersionInfo,
        val progressPercent: Int,
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : AppUpdateState

    data class Verifying(val remote: RemoteVersionInfo) : AppUpdateState

    data class ReadyToInstall(
        val remote: RemoteVersionInfo,
        val apkFile: File,
        val computedSha256: String
    ) : AppUpdateState

    data class NeedsInstallPermission(
        val remote: RemoteVersionInfo,
        val apkFile: File,
        val computedSha256: String
    ) : AppUpdateState

    data class Error(
        val message: String,
        val remote: RemoteVersionInfo? = null,
        val canRetry: Boolean = true
    ) : AppUpdateState
}

sealed interface ApkVerificationResult {
    data class Verified(
        val sha256: String,
        val packageName: String,
        val versionCode: Long,
        val versionName: String
    ) : ApkVerificationResult

    data class Rejected(val reason: String) : ApkVerificationResult
}
