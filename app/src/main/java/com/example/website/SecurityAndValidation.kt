package com.example.website

import java.net.InetAddress
import java.net.URI
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class AdminRole(val displayName: String, val badgeLabel: String) {
    SUPER_ADMIN("Super Administrator", "SUPER ADMIN"),
    CONTENT_EDITOR("Content Editor", "EDITOR"),
    ORDER_MANAGER("Order Manager", "ORDERS"),
    VIEWER("Read-Only Viewer", "VIEWER");

    companion object {
        fun fromCode(raw: String?): AdminRole =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: VIEWER
    }
}

enum class AdminPermission {
    VIEW_DASHBOARD,
    EDIT_CONTENT_AND_BANNERS,
    MANAGE_PRODUCTS,
    MANAGE_ORDERS,
    MANAGE_FORMS,
    MANAGE_FEATURES,
    MANAGE_INFRA_AND_ALERTS,
    TOGGLE_MAINTENANCE,
    CLEAR_CACHE,
    MANAGE_BACKUPS,
    TRIGGER_DEPLOYMENT,
    MANAGE_SECURITY_AND_RBAC
}

object RbacPolicy {
    private val permissionsByRole: Map<AdminRole, Set<AdminPermission>> = mapOf(
        AdminRole.SUPER_ADMIN to AdminPermission.entries.toSet(),
        AdminRole.CONTENT_EDITOR to setOf(
            AdminPermission.VIEW_DASHBOARD,
            AdminPermission.EDIT_CONTENT_AND_BANNERS,
            AdminPermission.MANAGE_PRODUCTS,
            AdminPermission.MANAGE_FORMS,
            AdminPermission.MANAGE_FEATURES
        ),
        AdminRole.ORDER_MANAGER to setOf(
            AdminPermission.VIEW_DASHBOARD,
            AdminPermission.MANAGE_ORDERS
        ),
        AdminRole.VIEWER to setOf(
            AdminPermission.VIEW_DASHBOARD
        )
    )

    fun hasPermission(role: AdminRole, permission: AdminPermission): Boolean =
        permissionsByRole[role]?.contains(permission) == true

    fun permissionsFor(role: AdminRole): Set<AdminPermission> =
        permissionsByRole[role].orEmpty()
}

/**
 * Defense-in-depth access gate enforcing role === 'owner' AND remote feature flag
 * show_website_control === true (fail-closed false by default during store review).
 */
object WebsiteControlAccessGate {
    const val OWNER_ROLE = "owner"
    const val CUSTOMER_ROLE = "customer"

    fun canShowWebsiteControl(
        isLoggedIn: Boolean,
        userRole: String,
        showWebsiteControlFlag: Boolean,
        userEmail: String = "",
        allowedOwnerEmailsCsv: String = "",
        deviceId: String = "",
        allowedDeviceIdsCsv: String = ""
    ): Boolean {
        if (!isLoggedIn) return false
        if (!userRole.trim().equals(OWNER_ROLE, ignoreCase = true)) return false
        if (!showWebsiteControlFlag) return false

        val allowedEmails = parseAllowlist(allowedOwnerEmailsCsv)
        if (allowedEmails.isNotEmpty() && userEmail.trim().lowercase() !in allowedEmails) {
            return false
        }

        val allowedDevices = parseAllowlist(allowedDeviceIdsCsv)
        if (allowedDevices.isNotEmpty() && deviceId.trim().lowercase() !in allowedDevices) {
            return false
        }

        return true
    }

    fun canCallAdminApi(
        userRole: String,
        showWebsiteControlFlag: Boolean,
        bearerToken: String
    ): Boolean =
        userRole.trim().equals(OWNER_ROLE, ignoreCase = true) &&
            showWebsiteControlFlag &&
            bearerToken.trim().isNotEmpty()

    private fun parseAllowlist(csv: String): Set<String> =
        csv.split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
}

object InputSanitizer {
    private val DANGEROUS_TAG_REGEX = Regex(
        "(<\\s*/?\\s*(script|iframe|object|embed|style|svg|form|meta|link)[^>]*>)",
        RegexOption.IGNORE_CASE
    )
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val EVENT_HANDLER_REGEX = Regex("on[a-z]+\\s*=", RegexOption.IGNORE_CASE)
    private val UNSAFE_SCHEME_REGEX = Regex("(javascript|vbscript|data\\s*:\\s*text/html)\\s*:", RegexOption.IGNORE_CASE)
    private val GITHUB_SEGMENT_REGEX = Regex("^[A-Za-z0-9._-]{1,100}$")
    private val DOMAIN_REGEX = Regex("^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+$")

    /**
     * Rejects raw scripts, HTML tags, inline event handlers, and unsafe URI schemes.
     */
    fun containsUnsafeMarkup(raw: String): Boolean {
        if (raw.isBlank()) return false
        return DANGEROUS_TAG_REGEX.containsMatchIn(raw) ||
            HTML_TAG_REGEX.containsMatchIn(raw) ||
            EVENT_HANDLER_REGEX.containsMatchIn(raw) ||
            UNSAFE_SCHEME_REGEX.containsMatchIn(raw)
    }

    /**
     * Strips control characters and collapses unsafe markup for safe plain-text persistence.
     */
    fun sanitizePlainText(raw: String, maxLength: Int = 600): String {
        val noCtrl = buildString(raw.length) {
            for (ch in raw) {
                if (ch == '\n' || ch == '\t' || ch.code >= 32) append(ch)
            }
        }
        return noCtrl
            .replace(DANGEROUS_TAG_REGEX, "")
            .replace(HTML_TAG_REGEX, "")
            .replace(EVENT_HANDLER_REGEX, "")
            .replace(UNSAFE_SCHEME_REGEX, "")
            .trim()
            .take(maxLength)
    }

    /**
     * Validates that a remote API / website URL strictly uses HTTPS and does not target loopback,
     * link-local metadata, or private RFC1918 networks.
     */
    fun validateSafeHttpsUrl(rawUrl: String, allowEmpty: Boolean = false): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return if (allowEmpty) Result.success("")
            else Result.failure(IllegalArgumentException("HTTPS URL is required."))
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return Result.failure(IllegalArgumentException("Malformed URL."))
        }
        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Only secure https:// URLs are allowed."))
        }
        val host = uri.host?.lowercase()?.trim().orEmpty()
        if (host.isEmpty() || !host.contains('.')) {
            return Result.failure(IllegalArgumentException("Enter a valid public domain name."))
        }
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
            return Result.failure(IllegalArgumentException("Local/internal hostnames are blocked."))
        }
        if (isDisallowedIpLiteral(host)) {
            return Result.failure(IllegalArgumentException("Private, loopback, or metadata IP addresses are blocked."))
        }
        return Result.success(trimmed.trimEnd('/'))
    }

    fun isSafeDomainName(raw: String): Boolean {
        val normalized = raw.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/")
        return DOMAIN_REGEX.matches(normalized)
    }

    fun normalizeDomainHost(raw: String): String =
        raw.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")

    fun isValidGithubSegment(value: String): Boolean =
        GITHUB_SEGMENT_REGEX.matches(value.trim())

    private fun isDisallowedIpLiteral(host: String): Boolean {
        val cleanHost = host.removePrefix("[").removeSuffix("]")
        val looksLikeIp = cleanHost.all { it.isDigit() || it == '.' } || cleanHost.contains(':')
        if (!looksLikeIp) return false
        return try {
            val addr = InetAddress.getByName(cleanHost)
            val bytes = addr.address
            addr.isAnyLocalAddress ||
                addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress ||
                addr.isMulticastAddress ||
                (bytes.size == 4 && (bytes[0].toInt() and 0xFF) == 100 && ((bytes[1].toInt() and 0xFF) in 64..127))
        } catch (_: Exception) {
            true
        }
    }
}

object PasswordHasher {
    private const val ITERATIONS = 210_000
    private const val MIN_ALLOWED_ITERATIONS = 1_000
    private const val MAX_ALLOWED_ITERATIONS = 1_000_000
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16
    private val random = SecureRandom()

    fun hashPin(pin: String): String = hashSecret(pin)

    fun verifyPin(pin: String, storedHash: String): Boolean = verifySecret(pin, storedHash)

    fun hashPassword(password: String): String = hashSecret(password)

    fun verifyPassword(password: String, storedHash: String): Boolean = verifySecret(password, storedHash)

    fun hashSecret(secret: String): String {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        val derived = derive(secret.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val encoder = Base64.getEncoder().withoutPadding()
        return "pbkdf2$${ITERATIONS}$${encoder.encodeToString(salt)}$${encoder.encodeToString(derived)}"
    }

    fun verifySecret(secret: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return false
        if (storedHash.startsWith("pbkdf2$")) {
            val parts = storedHash.split("$")
            if (parts.size != 4) return false
            val iterations = parts[1].toIntOrNull() ?: return false
            if (iterations !in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) return false
            val decoder = Base64.getDecoder()
            val salt = try { decoder.decode(parts[2]) } catch (_: Exception) { return false }
            val expected = try { decoder.decode(parts[3]) } catch (_: Exception) { return false }
            if (salt.isEmpty() || expected.isEmpty()) return false
            val actual = derive(secret.toCharArray(), salt, iterations, expected.size * 8)
            return MessageDigest.isEqual(actual, expected)
        }
        // Backwards compatibility with legacy SHA-256 owner PIN hash format
        val digest = MessageDigest.getInstance("SHA-256").digest("subhom_admin:$secret".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return MessageDigest.isEqual(hex.toByteArray(Charsets.UTF_8), storedHash.toByteArray(Charsets.UTF_8))
    }

    fun needsRehash(storedHash: String): Boolean {
        if (!storedHash.startsWith("pbkdf2$")) return true
        val iterations = storedHash.split("$").getOrNull(1)?.toIntOrNull() ?: return true
        return iterations < ITERATIONS
    }

    private fun derive(chars: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, keyBits)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
}

/**
 * RFC 6238 TOTP (6-digit, 30s step, HMAC-SHA1) compatible with Google Authenticator and Authy.
 * Includes anti-replay step tracking and cryptographically secure single-use backup recovery codes.
 */
object TotpManager {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val TIME_STEP_SECONDS = 30L
    private const val DIGITS = 6
    private val random = SecureRandom()

    fun generateSecretBase32(byteLength: Int = 20): String {
        val raw = ByteArray(byteLength)
        random.nextBytes(raw)
        return encodeBase32(raw)
    }

    fun generateCode(secretBase32: String, epochSeconds: Long = System.currentTimeMillis() / 1000L): String {
        val key = decodeBase32(secretBase32)
        if (key.isEmpty()) return ""
        val counter = epochSeconds / TIME_STEP_SECONDS
        val counterBytes = ByteBuffer.allocate(8).putLong(counter).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hmac = mac.doFinal(counterBytes)
        val offset = hmac[hmac.size - 1].toInt() and 0x0F
        val binary = ((hmac[offset].toInt() and 0x7F) shl 24) or
            ((hmac[offset + 1].toInt() and 0xFF) shl 16) or
            ((hmac[offset + 2].toInt() and 0xFF) shl 8) or
            (hmac[offset + 3].toInt() and 0xFF)
        val otp = binary % 1_000_000
        return otp.toString().padStart(DIGITS, '0')
    }

    fun verifyCode(
        secretBase32: String,
        codeInput: String,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
        windowSteps: Int = 1
    ): Boolean = verifyCodeWithStep(secretBase32, codeInput, lastAcceptedStep = Long.MIN_VALUE, epochSeconds = epochSeconds, windowSteps = windowSteps) != null

    /**
     * Verifies a 6-digit TOTP code and rejects codes belonging to a previously consumed
     * or earlier 30-second time step to prevent OTP replay attacks.
     * Returns the accepted step counter on success, or null on failure/replay.
     */
    fun verifyCodeWithStep(
        secretBase32: String,
        codeInput: String,
        lastAcceptedStep: Long,
        epochSeconds: Long = System.currentTimeMillis() / 1000L,
        windowSteps: Int = 1
    ): Long? {
        val clean = codeInput.trim()
        if (clean.length != DIGITS || !clean.all { it.isDigit() }) return null
        val baseStep = epochSeconds / TIME_STEP_SECONDS
        for (offset in -windowSteps..windowSteps) {
            val candidateStep = baseStep + offset
            if (candidateStep <= lastAcceptedStep) continue
            val expected = generateCode(secretBase32, candidateStep * TIME_STEP_SECONDS)
            if (expected.isNotEmpty() && MessageDigest.isEqual(
                    clean.toByteArray(Charsets.UTF_8),
                    expected.toByteArray(Charsets.UTF_8)
                )
            ) {
                return candidateStep
            }
        }
        return null
    }

    /**
     * Generates cryptographically secure single-use backup recovery codes (format XXXX-XXXX).
     * Callers must display plaintext codes once and persist only their salted PBKDF2 hashes.
     */
    fun generateRecoveryCodes(count: Int = 8): List<String> {
        val safeCount = count.coerceIn(4, 16)
        return List(safeCount) {
            val chars = CharArray(8) { RECOVERY_ALPHABET[random.nextInt(RECOVERY_ALPHABET.length)] }
            "${String(chars, 0, 4)}-${String(chars, 4, 4)}"
        }
    }

    fun normalizeRecoveryCode(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }

    /**
     * Checks a user-entered backup recovery code against a list of salted PBKDF2 hashes.
     * Returns Pair(matchedHash, remainingHashes) for single-use consumption, or null if invalid.
     */
    fun consumeRecoveryCode(
        codeInput: String,
        storedHashes: List<String>
    ): Pair<String, List<String>>? {
        val normalized = normalizeRecoveryCode(codeInput)
        if (normalized.length != 8) return null
        val matchedIndex = storedHashes.indexOfFirst { PasswordHasher.verifySecret(normalized, it) }
        if (matchedIndex < 0) return null
        val matched = storedHashes[matchedIndex]
        val remaining = storedHashes.toMutableList().apply { removeAt(matchedIndex) }.toList()
        return matched to remaining
    }

    fun buildOtpAuthUri(accountEmail: String, issuer: String, secretBase32: String): String {
        val encIssuer = java.net.URLEncoder.encode(issuer, "UTF-8").replace("+", "%20")
        val encEmail = java.net.URLEncoder.encode(accountEmail, "UTF-8").replace("+", "%20")
        return "otpauth://totp/$encIssuer:$encEmail?secret=$secretBase32&issuer=$encIssuer&algorithm=SHA1&digits=6&period=30"
    }

    private fun encodeBase32(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                val index = (buffer shr (bitsLeft - 5)) and 0x1F
                bitsLeft -= 5
                out.append(BASE32_ALPHABET[index])
            }
        }
        if (bitsLeft > 0) {
            val index = (buffer shl (5 - bitsLeft)) and 0x1F
            out.append(BASE32_ALPHABET[index])
        }
        return out.toString()
    }

    private fun decodeBase32(input: String): ByteArray {
        val cleaned = input.uppercase().filter { it in BASE32_ALPHABET }
        if (cleaned.isEmpty()) return ByteArray(0)
        val out = mutableListOf<Byte>()
        var buffer = 0
        var bitsLeft = 0
        for (ch in cleaned) {
            val value = BASE32_ALPHABET.indexOf(ch)
            if (value < 0) continue
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out += ((buffer shr (bitsLeft - 8)) and 0xFF).toByte()
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }
}
