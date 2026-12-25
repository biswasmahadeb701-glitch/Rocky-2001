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

enum class ManualBuildStage(
    val label: String,
    val description: String
) {
    IDLE("Idle", "No build running. Ready for manual review."),
    CHANGES_DETECTED("Changes Detected", "Source or configuration changes are waiting for review."),
    PENDING_APPROVAL("Pending Approval", "Changes are prepared and awaiting explicit administrator confirmation."),
    BUILD_CONFIRMED("Build Confirmed", "Administrator approved this build. Preparing dispatch."),
    BUILDING("Building", "Compiling source code, resolving dependencies, and packaging the update."),
    BUILD_COMPLETED("Build Completed", "The approved build finished or was dispatched successfully."),
    BUILD_FAILED("Build Failed", "The build could not start or finished with an error."),
    CANCELLED("Cancelled", "Build cancelled by administrator. Nothing was downloaded or deployed.")
}

data class ManualBuildStatus(
    val stage: ManualBuildStage = ManualBuildStage.IDLE,
    val pendingChangesSummary: List<String> = emptyList(),
    val progressPercent: Int = 0,
    val statusMessage: String = "No build running. Changes remain pending manual approval.",
    val errorDetail: String? = null,
    val updatedAtMillis: Long = 0L
) {
    val isBuildInProgress: Boolean
        get() = stage == ManualBuildStage.BUILDING || stage == ManualBuildStage.BUILD_CONFIRMED

    val canConfirmBuild: Boolean
        get() = stage == ManualBuildStage.CHANGES_DETECTED ||
            stage == ManualBuildStage.PENDING_APPROVAL ||
            stage == ManualBuildStage.BUILD_FAILED ||
            stage == ManualBuildStage.CANCELLED

    val canCancelBuild: Boolean
        get() = stage == ManualBuildStage.CHANGES_DETECTED ||
            stage == ManualBuildStage.PENDING_APPROVAL ||
            stage == ManualBuildStage.BUILD_CONFIRMED ||
            stage == ManualBuildStage.BUILDING

    companion object {
        const val BUILDING_EXPLANATION =
            "\"Building your app\" means the build system is compiling source code, resolving dependencies, and preparing an updated package. It only runs after you explicitly confirm."
    }
}

object ManualBuildStateMachine {
    fun markChangesPending(
        current: ManualBuildStatus,
        changes: List<String>,
        nowMillis: Long = System.currentTimeMillis()
    ): ManualBuildStatus {
        if (current.isBuildInProgress) return current
        val clean = changes.map { it.trim() }.filter { it.isNotEmpty() }
        return current.copy(
            stage = if (clean.isEmpty()) ManualBuildStage.IDLE else ManualBuildStage.PENDING_APPROVAL,
            pendingChangesSummary = clean,
            progressPercent = 0,
            statusMessage = if (clean.isEmpty()) {
                "No pending changes detected."
            } else {
                "Pending administrator approval. Nothing builds or downloads automatically."
            },
            errorDetail = null,
            updatedAtMillis = nowMillis
        )
    }

    fun confirmAndStart(
        current: ManualBuildStatus,
        nowMillis: Long = System.currentTimeMillis()
    ): ManualBuildStatus? {
        // Guard against duplicate build requests
        if (current.isBuildInProgress) return null
        return current.copy(
            stage = ManualBuildStage.BUILD_CONFIRMED,
            progressPercent = 5,
            statusMessage = "Administrator confirmed build. Preparing manual build dispatch...",
            errorDetail = null,
            updatedAtMillis = nowMillis
        )
    }

    fun markBuilding(
        current: ManualBuildStatus,
        message: String = "Dispatching approved build workflow...",
        progressPercent: Int = 35,
        nowMillis: Long = System.currentTimeMillis()
    ): ManualBuildStatus = current.copy(
        stage = ManualBuildStage.BUILDING,
        progressPercent = progressPercent.coerceIn(0, 99),
        statusMessage = message,
        errorDetail = null,
        updatedAtMillis = nowMillis
    )

    fun markCompleted(
        current: ManualBuildStatus,
        message: String = "Approved build workflow dispatched successfully.",
        nowMillis: Long = System.currentTimeMillis()
    ): ManualBuildStatus = current.copy(
        stage = ManualBuildStage.BUILD_COMPLETED,
        progressPercent = 100,
        statusMessage = message,
        errorDetail = null,
        updatedAtMillis = nowMillis
    )

    fun markFailed(
        current: ManualBuildStatus,
        errorMessage: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ManualBuildStatus = current.copy(
        stage = ManualBuildStage.BUILD_FAILED,
        progressPercent = 0,
        statusMessage = "Build failed or requires manual configuration.",
        errorDetail = errorMessage,
        updatedAtMillis = nowMillis
    )

    fun cancel(
        current: ManualBuildStatus,
        nowMillis: Long = System.currentTimeMillis()
    ): ManualBuildStatus = current.copy(
        stage = ManualBuildStage.CANCELLED,
        progressPercent = 0,
        statusMessage = "Build cancelled by administrator. No updates, downloads, or deployments were performed.",
        errorDetail = null,
        updatedAtMillis = nowMillis
    )
}

