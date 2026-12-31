package com.example.website

import com.example.system.MiniJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class WebsiteHealthCheckResult(
    val reachable: Boolean,
    val statusCode: Int,
    val latencyMs: Long,
    val targetUrl: String,
    val message: String,
    val checkedAtMillis: Long = System.currentTimeMillis()
)

data class ApiSyncResult(
    val success: Boolean,
    val statusCode: Int,
    val message: String
)

data class GithubWorkflowRun(
    val runId: Long,
    val name: String,
    val status: String,
    val conclusion: String,
    val htmlUrl: String,
    val branch: String,
    val createdAt: String
)

data class RemoteFeatureFlags(
    val showWebsiteControl: Boolean = false,
    val role: String = WebsiteControlAccessGate.CUSTOMER_ROLE,
    val allowedOwnerEmailsCsv: String = "",
    val allowedDeviceIdsCsv: String = ""
)

/**
 * HTTPS-only backend client for Website Control API operations and GitHub Actions deployments.
 * All URLs are validated with InputSanitizer.validateSafeHttpsUrl() prior to network calls.
 */
object WebsiteControlApiClient {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val MAX_REDIRECT_HOPS = 4
    private val adminMutationLimiter = com.example.security.SlidingWindowRateLimiter(maxRequests = 12, windowMs = 60_000L)
    private val SAFE_PATH_REGEX = Regex("^/[A-Za-z0-9/_\\-.?=&%]*$")

    suspend fun pingWebsiteHealth(domainOrUrl: String): WebsiteHealthCheckResult = withContext(Dispatchers.IO) {
        val raw = domainOrUrl.trim().let {
            if (it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)) it
            else "https://$it"
        }
        val validated = InputSanitizer.validateSafeHttpsUrl(raw).getOrElse { err ->
            return@withContext WebsiteHealthCheckResult(
                reachable = false,
                statusCode = 0,
                latencyMs = 0L,
                targetUrl = raw,
                message = err.message ?: "Blocked unsafe URL"
            )
        }
        val start = System.currentTimeMillis()
        var currentUrl = validated
        var hops = 0
        try {
            while (hops <= MAX_REDIRECT_HOPS) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        requestMethod = "HEAD"
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = READ_TIMEOUT_MS
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "SubhomMarketClient/1.0")
                    }
                    val code = conn.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val nextLoc = conn.getHeaderField("Location")?.trim().orEmpty()
                        val safeNext = InputSanitizer.validateSafeHttpsUrl(nextLoc).getOrElse { err ->
                            return@withContext WebsiteHealthCheckResult(
                                reachable = false,
                                statusCode = code,
                                latencyMs = System.currentTimeMillis() - start,
                                targetUrl = currentUrl,
                                message = "Blocked unsafe redirect: ${err.message}"
                            )
                        }
                        currentUrl = safeNext
                        hops++
                        continue
                    }
                    val latency = System.currentTimeMillis() - start
                    val ok = code in 200..399
                    return@withContext WebsiteHealthCheckResult(
                        reachable = ok,
                        statusCode = code,
                        latencyMs = latency,
                        targetUrl = currentUrl,
                        message = if (ok) "Online (HTTP $code, ${latency}ms)" else "Responded with HTTP $code (${latency}ms)"
                    )
                } finally {
                    conn?.disconnect()
                }
            }
            WebsiteHealthCheckResult(
                reachable = false,
                statusCode = 0,
                latencyMs = System.currentTimeMillis() - start,
                targetUrl = currentUrl,
                message = "Too many redirects while checking site health."
            )
        } catch (e: Exception) {
            val latency = System.currentTimeMillis() - start
            WebsiteHealthCheckResult(
                reachable = false,
                statusCode = 0,
                latencyMs = latency,
                targetUrl = currentUrl,
                message = "Unreachable: ${e.message ?: e::class.java.simpleName}"
            )
        }
    }

    /**
     * Fetches remote feature flags (e.g., show_website_control) and server-verified user role.
     * Fails closed to showWebsiteControl = false and role = "customer" on any error or unsafe URL.
     */
    suspend fun fetchRemoteFeatureFlags(
        baseUrl: String,
        bearerToken: String
    ): Result<RemoteFeatureFlags> = withContext(Dispatchers.IO) {
        val cleanBase = InputSanitizer.validateSafeHttpsUrl(baseUrl).getOrElse { err ->
            return@withContext Result.failure(err)
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$cleanBase/api/config/flags").openConnection() as HttpURLConnection).apply {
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
                return@withContext Result.failure(IllegalStateException("Flags API returned HTTP $code"))
            }
            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val obj = MiniJson.parseObject(raw)
            val flagEnabled = (obj["show_website_control"] as? Boolean) ?: false
            val serverRole = (obj["role"] as? String)?.trim()?.lowercase()
                ?.takeIf { it == WebsiteControlAccessGate.OWNER_ROLE || it == WebsiteControlAccessGate.CUSTOMER_ROLE }
                ?: WebsiteControlAccessGate.CUSTOMER_ROLE
            val allowedEmails = (obj["allowed_owner_emails"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?.joinToString(",")
                .orEmpty()
            val allowedDevices = (obj["allowed_device_ids"] as? List<*>)
                ?.mapNotNull { it as? String }
                ?.joinToString(",")
                .orEmpty()
            Result.success(
                RemoteFeatureFlags(
                    showWebsiteControl = flagEnabled,
                    role = serverRole,
                    allowedOwnerEmailsCsv = allowedEmails,
                    allowedDeviceIdsCsv = allowedDevices
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun pushJsonToAdminApi(
        baseUrl: String,
        endpointPath: String,
        bearerToken: String,
        jsonBody: String,
        method: String = "POST"
    ): ApiSyncResult = withContext(Dispatchers.IO) {
        if (bearerToken.isBlank()) {
            return@withContext ApiSyncResult(
                false,
                401,
                "Owner authentication token required before calling Website Control API."
            )
        }
        val cleanBase = InputSanitizer.validateSafeHttpsUrl(baseUrl).getOrElse { err ->
            return@withContext ApiSyncResult(false, 0, err.message ?: "Invalid HTTPS API base URL")
        }
        val safePath = endpointPath.trim().let { if (it.startsWith("/")) it else "/$it" }
        if (safePath.contains("..") || safePath.contains('\r') || safePath.contains('\n') || !SAFE_PATH_REGEX.matches(safePath)) {
            return@withContext ApiSyncResult(false, 400, "Blocked invalid API endpoint path.")
        }
        val rateCheck = adminMutationLimiter.checkAndRecord("admin_api:$safePath")
        if (rateCheck is com.example.security.RateLimitDecision.Throttled) {
            return@withContext ApiSyncResult(false, 429, rateCheck.reason)
        }
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$cleanBase$safePath").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            val code = conn.responseCode
            val ok = code in 200..299
            ApiSyncResult(
                success = ok,
                statusCode = code,
                message = when {
                    ok -> "Synced with live Website API (HTTP $code)"
                    code == 401 || code == 403 -> "Backend rejected access (HTTP $code): valid owner token required."
                    else -> "API rejected request (HTTP $code)"
                }
            )
        } catch (e: Exception) {
            ApiSyncResult(false, 0, "API sync error: ${e.message ?: e::class.java.simpleName}")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun dispatchGithubWorkflow(
        owner: String,
        repo: String,
        workflowFile: String,
        ref: String,
        token: String,
        inputsJson: String = "{}"
    ): ApiSyncResult = withContext(Dispatchers.IO) {
        if (!InputSanitizer.isValidGithubSegment(owner) ||
            !InputSanitizer.isValidGithubSegment(repo) ||
            !InputSanitizer.isValidGithubSegment(workflowFile)
        ) {
            return@withContext ApiSyncResult(false, 0, "Invalid GitHub owner, repository, or workflow file name.")
        }
        if (token.isBlank()) {
            return@withContext ApiSyncResult(false, 0, "Configure a GitHub Actions token in Security Settings first.")
        }
        val dispatchRate = adminMutationLimiter.checkAndRecord("github_dispatch:$owner/$repo")
        if (dispatchRate is com.example.security.RateLimitDecision.Throttled) {
            return@withContext ApiSyncResult(false, 429, dispatchRate.reason)
        }
        val endpoint = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/actions/workflows/${workflowFile.trim()}/dispatches"
        val body = "{\"ref\":\"${MiniJson.escape(ref.trim().ifEmpty { "main" })}\",\"inputs\":$inputsJson}"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                doOutput = true
                setRequestProperty("Authorization", "Bearer ${token.trim()}")
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }
            val code = conn.responseCode
            val ok = code == 204 || code in 200..299
            ApiSyncResult(
                success = ok,
                statusCode = code,
                message = if (ok) "GitHub Actions workflow '$workflowFile' dispatched successfully (HTTP $code)."
                else "GitHub API returned HTTP $code. Verify token permissions (actions:write)."
            )
        } catch (e: Exception) {
            ApiSyncResult(false, 0, "GitHub dispatch failed: ${e.message ?: e::class.java.simpleName}")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun fetchGithubWorkflowRuns(
        owner: String,
        repo: String,
        token: String,
        limit: Int = 10
    ): Result<List<GithubWorkflowRun>> = withContext(Dispatchers.IO) {
        if (!InputSanitizer.isValidGithubSegment(owner) || !InputSanitizer.isValidGithubSegment(repo)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid GitHub repository coordinates."))
        }
        val endpoint = "https://api.github.com/repos/${owner.trim()}/${repo.trim()}/actions/runs?per_page=${limit.coerceIn(1, 20)}"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                if (token.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${token.trim()}")
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("GitHub API returned HTTP $code"))
            }
            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val parsed = MiniJson.parseObject(raw)
            @Suppress("UNCHECKED_CAST")
            val runs = (parsed["workflow_runs"] as? List<Map<String, Any?>>).orEmpty().map { m ->
                GithubWorkflowRun(
                    runId = (m["id"] as? String)?.toLongOrNull() ?: 0L,
                    name = (m["name"] as? String) ?: "Workflow",
                    status = (m["status"] as? String) ?: "unknown",
                    conclusion = (m["conclusion"] as? String).orEmpty(),
                    htmlUrl = (m["html_url"] as? String).orEmpty(),
                    branch = (m["head_branch"] as? String) ?: "main",
                    createdAt = (m["created_at"] as? String).orEmpty()
                )
            }
            Result.success(runs)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }
}
