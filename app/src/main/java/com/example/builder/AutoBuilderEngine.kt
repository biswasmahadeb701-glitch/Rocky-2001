package com.example.builder

import com.example.website.InputSanitizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BuilderTarget(val label: String) {
    WEBSITE("Website Builder"),
    APPLICATION("Application Builder")
}

enum class BuilderStage(val displayLabel: String) {
    IDLE("Ready"),
    VALIDATING("Validating"),
    BUILDING("Building"),
    DEPLOYING("Deploying"),
    COMPLETED("Synced"),
    BLOCKED("Blocked"),
    FAILED("Failed")
}

data class BuilderSnapshot(
    val target: BuilderTarget,
    val stage: BuilderStage = BuilderStage.IDLE,
    val lastVersionCode: Int = 0,
    val lastVersionName: String = "",
    val lastTriggerSource: String = "None",
    val lastSummary: String = "Ready for automatic builds on Update / Update Version commands.",
    val workflowFile: String = if (target == BuilderTarget.WEBSITE) "deploy.yml" else "build-apk.yml",
    val errorDetail: String? = null,
    val updatedAtMillis: Long = 0L,
    val completedRunCount: Int = 0,
    val remoteDispatched: Boolean = false
) {
    val isRunning: Boolean
        get() = stage == BuilderStage.VALIDATING ||
            stage == BuilderStage.BUILDING ||
            stage == BuilderStage.DEPLOYING

    val canStart: Boolean
        get() = !isRunning

    val versionBadge: String
        get() = if (lastVersionName.isNotBlank() && lastVersionCode > 0) {
            "v$lastVersionName (#$lastVersionCode)"
        } else {
            "Not built yet"
        }
}

data class AutoBuilderState(
    val website: BuilderSnapshot = BuilderSnapshot(target = BuilderTarget.WEBSITE),
    val application: BuilderSnapshot = BuilderSnapshot(target = BuilderTarget.APPLICATION),
    val autoTriggerOnUpdate: Boolean = true,
    val lastSynchronizedVersion: String = ""
)

sealed interface AutoBuilderValidationResult {
    data object Valid : AutoBuilderValidationResult
    data class Invalid(val reasons: List<String>) : AutoBuilderValidationResult
}

object AutoBuilderValidator {

    private val UPDATE_VERSION_KEYWORDS = listOf(
        "update version",
        "version update",
        "bump version",
        "release update"
    )

    private val UPDATE_KEYWORDS = listOf(
        "update",
        "rebuild",
        "redeploy",
        "publish"
    )

    private val WEBSITE_KEYWORDS = listOf(
        "website",
        "web",
        "site",
        "domain",
        "banner",
        "hero",
        "homepage",
        "footer",
        "seo"
    )

    private val APP_KEYWORDS = listOf(
        "app",
        "application",
        "apk",
        "android",
        "screen",
        "ui",
        "theme",
        "button",
        "toggle",
        "settings",
        "version"
    )

    fun isUpdateOrVersionCommand(rawCommand: String): Boolean {
        val normalized = rawCommand.trim().lowercase()
        if (normalized.isBlank()) return false
        return UPDATE_VERSION_KEYWORDS.any { normalized.contains(it) } ||
            normalized == "update" ||
            UPDATE_KEYWORDS.any { kw ->
                Regex("\\b${Regex.escape(kw)}\\b").containsMatchIn(normalized)
            }
    }

    fun resolveTriggerLabel(rawCommand: String): String {
        val normalized = rawCommand.trim().lowercase()
        return if (UPDATE_VERSION_KEYWORDS.any { normalized.contains(it) }) {
            "Update Version"
        } else if (isUpdateOrVersionCommand(rawCommand)) {
            "Update"
        } else {
            "Manual"
        }
    }

    fun resolveTargetsForCommand(rawCommand: String): Pair<Boolean, Boolean> {
        val normalized = rawCommand.trim().lowercase()
        if (UPDATE_VERSION_KEYWORDS.any { normalized.contains(it) } || normalized == "update") {
            return true to true
        }
        val mentionsWeb = WEBSITE_KEYWORDS.any { normalized.contains(it) }
        val mentionsApp = APP_KEYWORDS.any { normalized.contains(it) }
        return when {
            mentionsWeb && mentionsApp -> true to true
            mentionsWeb -> true to false
            mentionsApp -> false to true
            else -> true to true
        }
    }

    fun validateWebsiteBuild(
        heroTitle: String,
        bannerUrl: String,
        apiBaseUrl: String,
        githubOwner: String,
        githubRepo: String,
        hasPermission: Boolean,
        versionCode: Int,
        versionName: String
    ): AutoBuilderValidationResult {
        val reasons = mutableListOf<String>()
        if (!hasPermission) {
            reasons += "Owner/Admin permission required to run Website Builder."
        }
        if (versionCode < 1 || versionName.isBlank()) {
            reasons += "Invalid version metadata for website build sync."
        }
        if (heroTitle.trim().length > 160) {
            reasons += "Hero headline exceeds 160 characters."
        }
        if (bannerUrl.isNotBlank()) {
            val urlCheck = InputSanitizer.validateSafeHttpsUrl(bannerUrl, allowEmpty = true)
            if (urlCheck.isFailure) {
                reasons += "Banner URL must use a valid https:// address."
            }
        }
        if (apiBaseUrl.isNotBlank()) {
            val apiCheck = InputSanitizer.validateSafeHttpsUrl(apiBaseUrl, allowEmpty = true)
            if (apiCheck.isFailure) {
                reasons += "Website API URL must use a valid https:// address."
            }
        }
        if (!InputSanitizer.isValidGithubSegment(githubOwner) || !InputSanitizer.isValidGithubSegment(githubRepo)) {
            reasons += "GitHub owner/repository configuration is invalid."
        }
        return if (reasons.isEmpty()) AutoBuilderValidationResult.Valid else AutoBuilderValidationResult.Invalid(reasons)
    }

    fun validateApplicationBuild(
        versionCode: Int,
        versionName: String,
        githubOwner: String,
        githubRepo: String,
        hasPermission: Boolean,
        healthCheckPassed: Boolean
    ): AutoBuilderValidationResult {
        val reasons = mutableListOf<String>()
        if (!hasPermission) {
            reasons += "Owner/Admin permission required to run Application Builder."
        }
        if (versionCode < 1) {
            reasons += "App versionCode must be >= 1."
        }
        if (versionName.trim().isEmpty()) {
            reasons += "App versionName cannot be blank."
        }
        if (!InputSanitizer.isValidGithubSegment(githubOwner) || !InputSanitizer.isValidGithubSegment(githubRepo)) {
            reasons += "GitHub owner/repository configuration is invalid."
        }
        if (!healthCheckPassed) {
            reasons += "Pre-build health verification failed. Build blocked to protect the live app."
        }
        return if (reasons.isEmpty()) AutoBuilderValidationResult.Valid else AutoBuilderValidationResult.Invalid(reasons)
    }
}

object AutoBuilderStateMachine {

    fun startValidation(
        current: BuilderSnapshot,
        triggerSource: String,
        versionCode: Int,
        versionName: String,
        nowMillis: Long = System.currentTimeMillis()
    ): BuilderSnapshot? {
        if (!current.canStart) return null
        return current.copy(
            stage = BuilderStage.VALIDATING,
            lastVersionCode = versionCode,
            lastVersionName = versionName,
            lastTriggerSource = triggerSource,
            lastSummary = "Running pre-build validation for ${current.target.label}...",
            errorDetail = null,
            updatedAtMillis = nowMillis
        )
    }

    fun markBuilding(
        current: BuilderSnapshot,
        summary: String,
        nowMillis: Long = System.currentTimeMillis()
    ): BuilderSnapshot = current.copy(
        stage = BuilderStage.BUILDING,
        lastSummary = summary,
        errorDetail = null,
        updatedAtMillis = nowMillis
    )

    fun markDeploying(
        current: BuilderSnapshot,
        summary: String,
        nowMillis: Long = System.currentTimeMillis()
    ): BuilderSnapshot = current.copy(
        stage = BuilderStage.DEPLOYING,
        lastSummary = summary,
        errorDetail = null,
        updatedAtMillis = nowMillis
    )

    fun markCompleted(
        current: BuilderSnapshot,
        summary: String,
        versionCode: Int,
        versionName: String,
        remoteDispatched: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): BuilderSnapshot = current.copy(
        stage = BuilderStage.COMPLETED,
        lastVersionCode = versionCode,
        lastVersionName = versionName,
        lastSummary = summary,
        errorDetail = null,
        updatedAtMillis = nowMillis,
        completedRunCount = current.completedRunCount + 1,
        remoteDispatched = remoteDispatched
    )

    fun markBlocked(
        current: BuilderSnapshot,
        reason: String,
        nowMillis: Long = System.currentTimeMillis()
    ): BuilderSnapshot = current.copy(
        stage = BuilderStage.BLOCKED,
        lastSummary = "Build blocked before touching live release.",
        errorDetail = reason,
        updatedAtMillis = nowMillis,
        remoteDispatched = false
    )

    fun markFailed(
        current: BuilderSnapshot,
        errorMessage: String,
        nowMillis: Long = System.currentTimeMillis()
    ): BuilderSnapshot = current.copy(
        stage = BuilderStage.FAILED,
        lastSummary = "Build failed; previous live state preserved.",
        errorDetail = errorMessage,
        updatedAtMillis = nowMillis,
        remoteDispatched = false
    )
}

/**
 * Shared in-process builder state coordinator linking Website Control, Owner Control,
 * and Admin Update / Update Version commands without altering existing Room schemas.
 */
object AutoBuilderHub {
    private val _state = MutableStateFlow(AutoBuilderState())
    val state: StateFlow<AutoBuilderState> = _state.asStateFlow()

    fun setAutoTriggerOnUpdate(enabled: Boolean) {
        _state.update { it.copy(autoTriggerOnUpdate = enabled) }
    }

    fun updateWebsite(transform: (BuilderSnapshot) -> BuilderSnapshot) {
        _state.update { current ->
            val next = transform(current.website)
            val syncLabel = if (next.stage == BuilderStage.COMPLETED && next.lastVersionName.isNotBlank()) {
                "v${next.lastVersionName} (#${next.lastVersionCode})"
            } else {
                current.lastSynchronizedVersion
            }
            current.copy(website = next, lastSynchronizedVersion = syncLabel)
        }
    }

    fun updateApplication(transform: (BuilderSnapshot) -> BuilderSnapshot) {
        _state.update { current ->
            val next = transform(current.application)
            val syncLabel = if (next.stage == BuilderStage.COMPLETED && next.lastVersionName.isNotBlank()) {
                "v${next.lastVersionName} (#${next.lastVersionCode})"
            } else {
                current.lastSynchronizedVersion
            }
            current.copy(application = next, lastSynchronizedVersion = syncLabel)
        }
    }
}
