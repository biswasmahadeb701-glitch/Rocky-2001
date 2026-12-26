package com.example.voicelock

import com.example.emergency.EmergencyApiResult
import com.example.emergency.EmergencySession
import com.example.system.MiniJson
import com.example.website.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTPS-only backend API client for Emergency Voice Lock.
 * - Rejects HTTP, localhost, private IP ranges, and link-local addresses (SSRF guard).
 * - Public status endpoint returns ONLY generic maintenance restriction fields.
 * - Owner activation/deactivation/enrollment/status endpoints require verified owner bearer token.
 * - All countdown calculations rely on authoritative `serverTimeEpochMs` from the backend.
 */
object EmergencyVoiceLockApiClient {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000

    /**
     * Public endpoint: GET /api/public/website-lock-status
     * Returns strictly sanitized public maintenance countdown — NEVER leaks Owner Verification lock.
     */
    suspend fun fetchPublicMaintenanceStatus(baseUrl: String): EmergencyApiResult<PublicMaintenanceTimerState> {
        val raw = executeJsonRequest(baseUrl, "/api/public/website-lock-status", "GET", "", "")
        if (!raw.success || raw.data == null) {
            return EmergencyApiResult(false, raw.statusCode, null, raw.message)
        }
        return parsePublicStatusJson(raw.data)
    }

    /**
     * Owner-only endpoint: GET /api/owner/emergency-lock/status
     * Returns complete live lock status for BOTH Owner Verification & Website Control.
     */
    suspend fun fetchOwnerLockStatus(
        baseUrl: String,
        ownerBearerToken: String
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        if (ownerBearerToken.isBlank()) {
            return EmergencyApiResult(false, 401, null, "Verified owner session token required.")
        }
        val raw = executeJsonRequest(baseUrl, "/api/owner/emergency-lock/status", "GET", "", ownerBearerToken)
        if (!raw.success || raw.data == null) {
            return EmergencyApiResult(false, raw.statusCode, null, raw.message)
        }
        return parseOwnerStatusJson(raw.data)
    }

    /**
     * Owner-only endpoint: POST /api/owner/emergency-lock/activate
     * Sends canonical phrase hash, transcript, durationDays (strictly 4 or 6), and voice hash.
     * Server validates owner role, phrase, and duration, and sets authoritative timestamps.
     */
    suspend fun activateLock(
        baseUrl: String,
        ownerSession: EmergencySession,
        phraseMatch: VoicePhraseMatchResult.Matched,
        duration: EmergencyLockDuration,
        voiceProfileHash: String
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        if (!ownerSession.isFullyVerifiedOwner()) {
            return EmergencyApiResult(false, 403, null, "Full owner verification is required to activate Emergency Voice Lock.")
        }
        if (!EmergencyVoiceLockPolicy.isValidDurationDays(duration.days)) {
            return EmergencyApiResult(false, 400, null, "Only 4-day or 6-day lock durations are permitted.")
        }
        val body = "{" +
            "\"phrase\":\"${MiniJson.escape(phraseMatch.canonicalPhrase)}\"," +
            "\"phraseSha256\":\"${MiniJson.escape(phraseMatch.phraseSha256)}\"," +
            "\"durationDays\":${duration.days}," +
            "\"voiceProfileHash\":\"${MiniJson.escape(voiceProfileHash)}\"," +
            "\"lockSections\":[\"owner_verification\",\"website_control\"]" +
            "}"
        val raw = executeJsonRequest(
            baseUrl = baseUrl,
            path = "/api/owner/emergency-lock/activate",
            method = "POST",
            jsonBody = body,
            bearerToken = ownerSession.accessToken
        )
        if (!raw.success || raw.data == null) {
            return EmergencyApiResult(false, raw.statusCode, null, raw.message)
        }
        return parseOwnerStatusJson(raw.data)
    }

    /**
     * Owner-only endpoint: POST /api/owner/emergency-lock/deactivate
     * Allows verified owner to lift the lock from any mobile phone or device.
     */
    suspend fun deactivateLock(
        baseUrl: String,
        ownerSession: EmergencySession,
        confirmText: String
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        if (!ownerSession.isFullyVerifiedOwner()) {
            return EmergencyApiResult(false, 403, null, "Full owner verification is required to deactivate Emergency Voice Lock.")
        }
        if (!EmergencyVoiceLockPolicy.validateDeactivationConfirmation(confirmText)) {
            return EmergencyApiResult(false, 400, null, "Type UNLOCK to confirm deactivation.")
        }
        val body = "{\"confirm\":\"UNLOCK\"}"
        val raw = executeJsonRequest(
            baseUrl = baseUrl,
            path = "/api/owner/emergency-lock/deactivate",
            method = "POST",
            jsonBody = body,
            bearerToken = ownerSession.accessToken
        )
        if (!raw.success || raw.data == null) {
            return EmergencyApiResult(false, raw.statusCode, null, raw.message)
        }
        return parseOwnerStatusJson(raw.data)
    }

    /**
     * Pure parser kept internal for unit tests.
     * Strictly ignores any private keys even if a misconfigured server ever returned them.
     */
    internal fun parsePublicStatusJson(
        rawJson: String,
        deviceNowEpochMs: Long = System.currentTimeMillis()
    ): EmergencyApiResult<PublicMaintenanceTimerState> {
        val obj = try {
            MiniJson.parseObject(rawJson)
        } catch (_: Exception) {
            return EmergencyApiResult(false, 502, null, "Invalid public status response.")
        }
        val restricted = (obj["restricted"] as? Boolean) ?: false
        val expiresAt = obj["restrictionExpiresAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L
        val serverNow = obj["serverTimeEpochMs"]?.toString()?.toLongOrNull() ?: deviceNowEpochMs
        val offset = EmergencyVoiceLockPolicy.computeServerClockOffsetMs(serverNow, deviceNowEpochMs)
        return EmergencyApiResult(
            success = true,
            statusCode = 200,
            data = PublicMaintenanceTimerState(
                restricted = restricted && expiresAt > serverNow,
                expiresAtServerEpochMs = if (restricted) expiresAt else 0L,
                serverClockOffsetMs = offset,
                publicMessage = "Website maintenance / restriction period active"
            ),
            message = "Public status updated."
        )
    }

    /**
     * Pure parser for private owner lock state.
     */
    internal fun parseOwnerStatusJson(
        rawJson: String,
        deviceNowEpochMs: Long = System.currentTimeMillis()
    ): EmergencyApiResult<PrivateOwnerLockSnapshot> {
        val obj = try {
            MiniJson.parseObject(rawJson)
        } catch (_: Exception) {
            return EmergencyApiResult(false, 502, null, "Invalid owner lock status response.")
        }
        val serverNow = obj["serverTimeEpochMs"]?.toString()?.toLongOrNull() ?: deviceNowEpochMs
        val offset = EmergencyVoiceLockPolicy.computeServerClockOffsetMs(serverNow, deviceNowEpochMs)
        val ownerLocked = (obj["ownerVerificationLocked"] as? Boolean) ?: false
        val ownerExp = obj["ownerVerificationExpiresAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L
        val webLocked = (obj["websiteControlLocked"] as? Boolean) ?: false
        val webExp = obj["websiteControlExpiresAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L
        val durationDays = obj["durationDays"]?.toString()?.toIntOrNull()?.takeIf {
            EmergencyVoiceLockPolicy.isValidDurationDays(it)
        } ?: 4
        return EmergencyApiResult(
            success = true,
            statusCode = 200,
            data = PrivateOwnerLockSnapshot(
                ownerVerificationLocked = ownerLocked,
                ownerVerificationExpiresAtEpochMs = ownerExp,
                websiteControlLocked = webLocked,
                websiteControlExpiresAtEpochMs = webExp,
                durationDays = durationDays,
                activatedAtEpochMs = obj["activatedAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L,
                triggeredByPhraseHash = obj["triggeredByPhraseHash"]?.toString().orEmpty(),
                activatedByOwnerEmail = obj["activatedByOwnerEmail"]?.toString().orEmpty(),
                serverClockOffsetMs = offset,
                lastSyncedAtEpochMs = deviceNowEpochMs,
                syncSource = "SERVER_SYNCED",
                voiceProfileEnrolled = (obj["voiceProfileEnrolled"] as? Boolean) ?: false,
                voiceProfileHash = obj["voiceProfileHash"]?.toString().orEmpty()
            ),
            message = "Lock status synchronized with backend server."
        )
    }

    private suspend fun executeJsonRequest(
        baseUrl: String,
        path: String,
        method: String,
        jsonBody: String,
        bearerToken: String
    ): EmergencyApiResult<String> = withContext(Dispatchers.IO) {
        val cleanBase = InputSanitizer.validateSafeHttpsUrl(baseUrl.trim()).getOrElse {
            return@withContext EmergencyApiResult(false, 0, null, "Live HTTPS backend URL not configured.")
        }.trimEnd('/')
        val fullUrl = "$cleanBase$path"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
                if (method == "POST" || method == "PUT") {
                    doOutput = true
                    OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(jsonBody)
                        writer.flush()
                    }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { br -> br.readText() } }.orEmpty()
            if (code in 200..299) {
                EmergencyApiResult(true, code, text, "OK")
            } else {
                val errMsg = try {
                    MiniJson.parseObject(text)["message"]?.toString()
                } catch (_: Exception) {
                    null
                } ?: "Server returned HTTP $code."
                EmergencyApiResult(false, code, null, errMsg)
            }
        } catch (e: Exception) {
            EmergencyApiResult(false, 0, null, "Network error: ${e.message ?: "Unable to reach backend."}")
        } finally {
            conn?.disconnect()
        }
    }
}
