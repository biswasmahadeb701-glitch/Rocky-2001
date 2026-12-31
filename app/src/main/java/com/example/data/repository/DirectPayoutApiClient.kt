package com.example.data.repository

import com.example.system.MiniJson
import com.example.website.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class DirectPayoutApiPayload(
    val transactionId: String,
    val idempotencyKey: String,
    val userRole: String,
    val amountInr: Double,
    val method: PayoutMethod,
    val accountHolderName: String,
    val accountNumber: String,
    val ifscCode: String,
    val upiId: String
)

data class DirectPayoutApiResult(
    val status: PayoutStatus,
    val httpStatusCode: Int,
    val providerReferenceId: String = "",
    val message: String = "",
    val isGatewayConfigured: Boolean = true
)

/**
 * HTTPS-only Direct Payout API client for Bank Transfer & UPI payouts.
 * Enforces URL validation (blocks HTTP/loopback/private IPs), Bearer auth, and Idempotency-Key.
 * Never hardcodes credentials, never logs account numbers, and never simulates fake transfers.
 */
object DirectPayoutApiClient {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    suspend fun initiateDirectPayout(
        baseUrl: String,
        bearerToken: String,
        payload: DirectPayoutApiPayload
    ): DirectPayoutApiResult = withContext(Dispatchers.IO) {
        val trimmedUrl = baseUrl.trim()
        if (trimmedUrl.isEmpty()) {
            return@withContext DirectPayoutApiResult(
                status = PayoutStatus.FAILED,
                httpStatusCode = 0,
                message = "Payout gateway API is not configured. Add your HTTPS Payout API URL and Bearer token to process real transfers.",
                isGatewayConfigured = false
            )
        }
        val cleanBase = InputSanitizer.validateSafeHttpsUrl(trimmedUrl).getOrElse { err ->
            return@withContext DirectPayoutApiResult(
                status = PayoutStatus.FAILED,
                httpStatusCode = 0,
                message = err.message ?: "Blocked unsafe Payout API URL.",
                isGatewayConfigured = false
            )
        }
        val token = bearerToken.trim()
        if (token.isEmpty()) {
            return@withContext DirectPayoutApiResult(
                status = PayoutStatus.FAILED,
                httpStatusCode = 401,
                message = "Authentication token missing. Sign in or configure your Payout API Bearer token before transferring funds.",
                isGatewayConfigured = false
            )
        }

        val formattedAmount = String.format(java.util.Locale.US, "%.2f", payload.amountInr)
        val accountNumber = if (payload.method == PayoutMethod.BANK_TRANSFER) payload.accountNumber else ""
        val upiId = if (payload.method == PayoutMethod.UPI) payload.upiId else ""
        val jsonBody = buildString {
            append('{')
            append("\"transactionId\":\"").append(MiniJson.escape(payload.transactionId)).append("\",")
            append("\"userRole\":\"").append(MiniJson.escape(payload.userRole)).append("\",")
            append("\"amountInr\":").append(formattedAmount).append(',')
            append("\"currency\":\"INR\",")
            append("\"paymentMethod\":\"").append(MiniJson.escape(payload.method.code)).append("\",")
            append("\"accountHolderName\":\"").append(MiniJson.escape(payload.accountHolderName)).append("\",")
            append("\"ifscCode\":\"").append(MiniJson.escape(payload.ifscCode)).append("\",")
            append("\"accountNumber\":\"").append(MiniJson.escape(accountNumber)).append("\",")
            append("\"upiId\":\"").append(MiniJson.escape(upiId)).append("\"")
            append('}')
        }

        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$cleanBase/api/payouts/direct").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Idempotency-Key", payload.idempotencyKey)
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(jsonBody)
                writer.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            parseGatewayResponse(code, respText)
        } catch (e: Exception) {
            // Network timeout after sending POST could mean provider accepted it; mark PENDING safely when reachable ambiguity arises.
            val isTimeout = e is java.net.SocketTimeoutException
            DirectPayoutApiResult(
                status = if (isTimeout) PayoutStatus.PENDING else PayoutStatus.FAILED,
                httpStatusCode = 0,
                message = if (isTimeout) {
                    "Request timed out while contacting the payout provider. Check transaction status before retrying."
                } else {
                    "Unable to reach payout gateway: ${e.message ?: e::class.java.simpleName}"
                }
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun fetchPayoutStatus(
        baseUrl: String,
        bearerToken: String,
        transactionId: String
    ): DirectPayoutApiResult = withContext(Dispatchers.IO) {
        val cleanBase = InputSanitizer.validateSafeHttpsUrl(baseUrl).getOrElse { err ->
            return@withContext DirectPayoutApiResult(
                status = PayoutStatus.PENDING,
                httpStatusCode = 0,
                message = err.message ?: "Payout API URL not configured.",
                isGatewayConfigured = false
            )
        }
        val token = bearerToken.trim()
        if (token.isEmpty()) {
            return@withContext DirectPayoutApiResult(
                status = PayoutStatus.PENDING,
                httpStatusCode = 401,
                message = "Authentication token required to refresh payout status.",
                isGatewayConfigured = false
            )
        }
        val safeTxId = java.net.URLEncoder.encode(transactionId.trim(), Charsets.UTF_8.name())
        var conn: HttpURLConnection? = null
        try {
            conn = (URL("$cleanBase/api/payouts/$safeTxId").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            parseGatewayResponse(code, respText)
        } catch (e: Exception) {
            DirectPayoutApiResult(
                status = PayoutStatus.PENDING,
                httpStatusCode = 0,
                message = "Unable to refresh status: ${e.message ?: e::class.java.simpleName}"
            )
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseGatewayResponse(httpCode: Int, responseBody: String): DirectPayoutApiResult {
        val parsed = try {
            MiniJson.parseObject(responseBody)
        } catch (_: Exception) {
            emptyMap()
        }
        val rawStatus = parsed["status"]?.toString().orEmpty()
        val providerRef = parsed["providerReferenceId"]?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: parsed["utr"]?.toString()?.takeIf { it.isNotBlank() }
            ?: parsed["payoutId"]?.toString().orEmpty()
        val serverMsg = parsed["message"]?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: parsed["error"]?.toString().orEmpty()

        return when (httpCode) {
            in 200..299 -> {
                val status = when {
                    rawStatus.isNotBlank() -> PayoutStatus.fromCode(rawStatus)
                    httpCode == 202 -> PayoutStatus.PENDING
                    else -> PayoutStatus.PENDING
                }
                DirectPayoutApiResult(
                    status = status,
                    httpStatusCode = httpCode,
                    providerReferenceId = providerRef,
                    message = serverMsg.ifBlank {
                        when (status) {
                            PayoutStatus.SUCCESS -> "Direct payout completed successfully."
                            PayoutStatus.PENDING -> "Payout accepted and processing with payment provider."
                            PayoutStatus.FAILED -> "Payout was declined by payment provider."
                        }
                    }
                )
            }
            401 -> DirectPayoutApiResult(
                status = PayoutStatus.FAILED,
                httpStatusCode = 401,
                message = serverMsg.ifBlank { "Unauthorized: valid user authentication token required." }
            )
            403 -> DirectPayoutApiResult(
                status = PayoutStatus.FAILED,
                httpStatusCode = 403,
                message = serverMsg.ifBlank { "Forbidden: direct payouts are allowed only for Public Users and Resellers." }
            )
            else -> DirectPayoutApiResult(
                status = PayoutStatus.FAILED,
                httpStatusCode = httpCode,
                providerReferenceId = providerRef,
                message = serverMsg.ifBlank { "Payout rejected by gateway (HTTP $httpCode)." }
            )
        }
    }
}
