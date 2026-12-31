package com.example.system

import com.example.website.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Live synchronization state exposed to UI (Module 4).
 */
sealed interface RemoteConfigSyncState {
    data object Idle : RemoteConfigSyncState
    data object Syncing : RemoteConfigSyncState
    data class UpdateAvailable(val remoteVersion: Int, val localVersion: Int) : RemoteConfigSyncState
    data class Synced(
        val version: Int,
        val updatedAt: String,
        val sourceLabel: String = "Local Cache"
    ) : RemoteConfigSyncState
    data class OfflineFallback(val cachedVersion: Int, val reason: String) : RemoteConfigSyncState
    data class Error(val reason: String) : RemoteConfigSyncState
}

sealed interface RemoteConfigEvaluation {
    data class ApplyUpdate(val config: RuntimeAppConfig) : RemoteConfigEvaluation
    data class UpToDate(val currentVersion: Int) : RemoteConfigEvaluation
    data class Rejected(val reason: String) : RemoteConfigEvaluation
}

/**
 * Centralized Remote Configuration / Headless CMS Sync Manager (Module 4).
 * - Safely parses & validates JSON with unknown-field tolerance and strict fallback.
 * - Downloads/applies updates only when remote config_version > local config_version.
 * - Checks min_compatible_version against app BuildConfig.VERSION_CODE.
 * - Never crashes on malformed JSON or offline errors.
 */
object RemoteConfigSyncManager {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000

    fun currentIsoUtcTimestamp(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    /**
     * Pure-Kotlin evaluation safe for JVM unit tests and runtime sync.
     */
    fun evaluateRemotePayload(
        rawJson: String,
        localConfig: RuntimeAppConfig,
        appVersionCode: Int
    ): RemoteConfigEvaluation {
        val parsed = RuntimeAppConfig.parseStrict(rawJson).getOrElse { err ->
            return RemoteConfigEvaluation.Rejected("Invalid remote config JSON: ${err.message ?: "Parse error"}")
        }
        when (val validation = RuntimeConfigValidator.validate(parsed)) {
            is ConfigValidationResult.Invalid -> {
                return RemoteConfigEvaluation.Rejected(
                    "Schema validation failed: ${validation.reasons.joinToString("; ")}"
                )
            }
            ConfigValidationResult.Valid -> Unit
        }
        if (parsed.minCompatibleVersion > appVersionCode) {
            return RemoteConfigEvaluation.Rejected(
                "Remote config v${parsed.configVersion} requires app build >= ${parsed.minCompatibleVersion} (current: $appVersionCode)."
            )
        }
        if (parsed.configVersion <= localConfig.configVersion) {
            return RemoteConfigEvaluation.UpToDate(localConfig.configVersion)
        }
        return RemoteConfigEvaluation.ApplyUpdate(parsed)
    }

    /**
     * Admin publish helper: increments config_version and stamps ISO-8601 UTC updated_at.
     */
    fun buildAdminPublishedConfig(
        previous: RuntimeAppConfig,
        nextDraft: RuntimeAppConfig,
        nowIsoUtc: String = currentIsoUtcTimestamp()
    ): RuntimeAppConfig = nextDraft.copy(
        configVersion = (previous.configVersion.coerceAtLeast(1)) + 1,
        updatedAt = nowIsoUtc
    )

    suspend fun fetchRemoteConfigJson(
        baseUrl: String,
        bearerToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanBase = InputSanitizer.validateSafeHttpsUrl(baseUrl).getOrElse { err ->
            return@withContext Result.failure(err)
        }
        var conn: HttpURLConnection? = null
        try {
            val endpoint = "$cleanBase/api/config/remote"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Remote config returned HTTP $code"))
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            Result.success(body)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
