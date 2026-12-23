package com.example.util

/**
 * Pure-Kotlin URL classification and normalization helper used by both Android Intents
 * and the in-app WebView's shouldOverrideUrlLoading() handler.
 */
object UrlRoutingHelper {

    enum class UrlDestination {
        WHATSAPP,
        PHONE,
        EMAIL,
        INTERNAL_WEBVIEW,
        EXTERNAL_BROWSER
    }

    private val WHATSAPP_HOSTS = setOf(
        "wa.me",
        "api.whatsapp.com",
        "chat.whatsapp.com",
        "web.whatsapp.com"
    )

    fun isWhatsAppUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        if (lower.startsWith("whatsapp://")) return true
        val normalized = if (lower.startsWith("http://") || lower.startsWith("https://")) {
            lower
        } else {
            "https://$lower"
        }
        val host = extractHost(normalized)
        return host in WHATSAPP_HOSTS
    }

    fun normalizeWhatsAppUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return when {
            lower.startsWith("whatsapp://") -> trimmed
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            else -> "https://$trimmed"
        }
    }

    /**
     * Extracts digits for WhatsApp; assumes India country code (+91) for 10-digit numbers.
     */
    fun normalizeWhatsAppPhone(phone: String): String {
        val digits = phone.filter { it.isDigit() }
        return if (digits.length == 10) "91$digits" else digits
    }

    /**
     * Builds a direct whatsapp://send?phone=...&text=... URI from a wa.me, api.whatsapp.com,
     * or whatsapp:// link. Returns null for group invites (chat.whatsapp.com) or links without a phone.
     */
    fun buildWhatsAppDeepLink(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (lower.startsWith("whatsapp://")) return trimmed

        val normalized = normalizeWhatsAppUrl(trimmed)
        val host = extractHost(normalized)
        val withoutFragment = normalized.substringBefore("#")
        val query = withoutFragment.substringAfter("?", missingDelimiterValue = "")
        val path = withoutFragment
            .substringAfter("://", missingDelimiterValue = withoutFragment)
            .substringAfter("/", missingDelimiterValue = "")
            .substringBefore("?")

        val params = if (query.isBlank()) {
            emptyMap()
        } else {
            query.split("&")
                .mapNotNull { pair ->
                    val idx = pair.indexOf('=')
                    if (idx <= 0) null else pair.substring(0, idx).lowercase() to pair.substring(idx + 1)
                }
                .toMap()
        }

        val phoneRaw = when (host) {
            "wa.me" -> path.substringBefore("/").ifBlank { params["phone"].orEmpty() }
            "api.whatsapp.com", "web.whatsapp.com" -> params["phone"].orEmpty()
            else -> return null
        }
        val digits = normalizeWhatsAppPhone(phoneRaw)
        if (digits.isEmpty()) return null

        val textParam = params["text"]?.takeIf { it.isNotEmpty() }?.replace("+", "%20")
        return if (textParam != null) {
            "whatsapp://send?phone=$digits&text=$textParam"
        } else {
            "whatsapp://send?phone=$digits"
        }
    }

    /**
     * Converts a whatsapp://send?phone=...&text=... or phone-based link into https://wa.me/... fallback URL.
     */
    fun buildWhatsAppWebUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return trimmed
        if (!lower.startsWith("whatsapp://")) return "https://$trimmed"

        val query = trimmed.substringAfter("?", missingDelimiterValue = "").substringBefore("#")
        if (query.isBlank()) return "https://wa.me/"
        val params = query.split("&")
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null else pair.substring(0, idx).lowercase() to pair.substring(idx + 1)
            }
            .toMap()
        val digits = normalizeWhatsAppPhone(params["phone"].orEmpty())
        val textParam = params["text"]?.takeIf { it.isNotEmpty() }?.replace("+", "%20")
        return when {
            digits.isNotEmpty() && textParam != null -> "https://wa.me/$digits?text=$textParam"
            digits.isNotEmpty() -> "https://wa.me/$digits"
            textParam != null -> "https://wa.me/?text=$textParam"
            else -> "https://wa.me/"
        }
    }

    fun normalizeWebsiteUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            else -> "https://$trimmed"
        }
    }

    fun extractHost(rawUrl: String): String {
        val trimmed = rawUrl.trim().lowercase()
        if (trimmed.isEmpty()) return ""
        val withoutScheme = when {
            trimmed.startsWith("https://") -> trimmed.removePrefix("https://")
            trimmed.startsWith("http://") -> trimmed.removePrefix("http://")
            trimmed.contains("://") -> trimmed.substringAfter("://")
            else -> trimmed
        }
        val authority = withoutScheme
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .substringAfterLast("@")
            .substringBefore(":")
        return authority.removePrefix("www.")
    }

    fun isInternalUrl(rawUrl: String, internalHost: String): Boolean {
        val targetHost = extractHost(rawUrl)
        val baseHost = extractHost(internalHost)
        if (targetHost.isEmpty() || baseHost.isEmpty()) return false
        return targetHost == baseHost || targetHost.endsWith(".$baseHost")
    }

    fun classifyUrl(
        rawUrl: String,
        internalHost: String,
        keepHttpInWebView: Boolean = true
    ): UrlDestination {
        val trimmed = rawUrl.trim()
        val lower = trimmed.lowercase()
        return when {
            isWhatsAppUrl(trimmed) -> UrlDestination.WHATSAPP
            lower.startsWith("tel:") -> UrlDestination.PHONE
            lower.startsWith("mailto:") -> UrlDestination.EMAIL
            isInternalUrl(trimmed, internalHost) -> UrlDestination.INTERNAL_WEBVIEW
            keepHttpInWebView && (lower.startsWith("http://") || lower.startsWith("https://")) ->
                UrlDestination.INTERNAL_WEBVIEW
            else -> UrlDestination.EXTERNAL_BROWSER
        }
    }
}
