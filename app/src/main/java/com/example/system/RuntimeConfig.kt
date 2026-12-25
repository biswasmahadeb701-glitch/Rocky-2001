package com.example.system

object HomeSectionId {
    const val HERO = "HERO"
    const val QUICK_ACTIONS = "QUICK_ACTIONS"
    const val CATEGORIES = "CATEGORIES"
    const val CATALOG = "CATALOG"

    val defaultOrder = listOf(HERO, QUICK_ACTIONS, CATEGORIES, CATALOG)
    val allowedSet = defaultOrder.toSet()
}

data class CustomSettingsOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val enabled: Boolean = true
)

/**
 * Pure-Kotlin JSON parser/writer (safe on both Android and pure JVM unit tests without android.jar stubs).
 */
object MiniJson {
    fun escape(value: String): String = buildString(value.length + 8) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    fun parseObject(raw: String): Map<String, Any?> {
        val parser = Parser(raw)
        parser.skipWs()
        if (!parser.peekIs('{')) throw IllegalArgumentException("Expected JSON object")
        return parser.readObject()
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        fun peekIs(ch: Char): Boolean = pos < s.length && s[pos] == ch

        fun readValue(): Any? {
            skipWs()
            if (pos >= s.length) return null
            return when (val ch = s[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> {
                    pos += 4
                    null
                }
                else -> if (ch == '-' || ch.isDigit()) readNumber() else throw IllegalArgumentException("Unexpected char '$ch' at $pos")
            }
        }

        fun readObject(): Map<String, Any?> {
            val map = linkedMapOf<String, Any?>()
            pos++ // '{'
            skipWs()
            if (peekIs('}')) {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWs()
                if (!peekIs('"')) throw IllegalArgumentException("Expected quoted key at $pos")
                val key = readString()
                skipWs()
                if (!peekIs(':')) throw IllegalArgumentException("Expected ':' at $pos")
                pos++
                val value = readValue()
                map[key] = value
                skipWs()
                if (peekIs(',')) {
                    pos++
                } else if (peekIs('}')) {
                    pos++
                    return map
                } else {
                    throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON object")
        }

        private fun readArray(): List<Any?> {
            val list = mutableListOf<Any?>()
            pos++ // '['
            skipWs()
            if (peekIs(']')) {
                pos++
                return list
            }
            while (pos < s.length) {
                list += readValue()
                skipWs()
                if (peekIs(',')) {
                    pos++
                } else if (peekIs(']')) {
                    pos++
                    return list
                } else {
                    throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
            throw IllegalArgumentException("Unterminated JSON array")
        }

        private fun readString(): String {
            if (!peekIs('"')) throw IllegalArgumentException("Expected '\"' at $pos")
            pos++ // opening '"'
            val sb = StringBuilder()
            var closed = false
            while (pos < s.length) {
                val c = s[pos++]
                if (c == '"') {
                    closed = true
                    break
                }
                if (c == '\\' && pos < s.length) {
                    val esc = s[pos++]
                    when (esc) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= s.length) {
                            val code = s.substring(pos, pos + 4).toIntOrNull(16)
                            if (code != null) sb.append(code.toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            if (!closed) throw IllegalArgumentException("Unterminated JSON string")
            return sb.toString()
        }

        private fun readBoolean(): Boolean {
            return when {
                s.startsWith("true", pos) -> {
                    pos += 4
                    true
                }
                s.startsWith("false", pos) -> {
                    pos += 5
                    false
                }
                else -> throw IllegalArgumentException("Invalid boolean at $pos")
            }
        }

        private fun readNumber(): String {
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] in "-+.eE")) pos++
            return s.substring(start, pos)
        }
    }
}

data class RuntimeAppConfig(
    val configVersion: Int = 1,
    val updatedAt: String = "",
    val minCompatibleVersion: Int = 1,
    val themeMode: String = "DEFAULT", // DEFAULT, DARK, BLACK_AMOLED, CUSTOM
    val customBackgroundHex: String = "",
    val customSurfaceHex: String = "",
    val customPrimaryHex: String = "",
    val customSecondaryHex: String = "",
    val fontScalePreset: String = "DEFAULT", // DEFAULT, COMPACT, LARGE
    val navigationEnabled: Boolean = true,
    val homepageSectionOrder: List<String> = HomeSectionId.defaultOrder,
    val showHeroBanner: Boolean = true,
    val showQuickActions: Boolean = true,
    val showCategories: Boolean = true,
    val showLiveSaleBadge: Boolean = true,
    val showResellButton: Boolean = true,
    val showBuyNowButton: Boolean = true,
    val showCameraSearch: Boolean = true,
    val showVoiceSearch: Boolean = true,
    val featureProductRefund: Boolean = true,
    val featureResellMode: Boolean = true,
    val featureMyProductMode: Boolean = true,
    val maintenanceMode: Boolean = false,
    val homepageBannerTitle: String = "",
    val homepageBannerSubtitle: String = "",
    val loginHeaderText: String = "",
    val loginSubtitleText: String = "",
    val customSettingsOptions: List<CustomSettingsOption> = emptyList()
) {
    fun toJson(): String = buildString {
        append('{')
        append("\"config_version\":$configVersion,")
        append("\"updated_at\":\"${MiniJson.escape(updatedAt)}\",")
        append("\"min_compatible_version\":$minCompatibleVersion,")
        append("\"themeMode\":\"${MiniJson.escape(themeMode)}\",")
        append("\"customBackgroundHex\":\"${MiniJson.escape(customBackgroundHex)}\",")
        append("\"customSurfaceHex\":\"${MiniJson.escape(customSurfaceHex)}\",")
        append("\"customPrimaryHex\":\"${MiniJson.escape(customPrimaryHex)}\",")
        append("\"customSecondaryHex\":\"${MiniJson.escape(customSecondaryHex)}\",")
        append("\"fontScalePreset\":\"${MiniJson.escape(fontScalePreset)}\",")
        append("\"navigationEnabled\":$navigationEnabled,")
        append("\"homepageSectionOrder\":[")
        append(homepageSectionOrder.joinToString(",") { "\"${MiniJson.escape(it)}\"" })
        append("],")
        append("\"showHeroBanner\":$showHeroBanner,")
        append("\"showQuickActions\":$showQuickActions,")
        append("\"showCategories\":$showCategories,")
        append("\"showLiveSaleBadge\":$showLiveSaleBadge,")
        append("\"showResellButton\":$showResellButton,")
        append("\"showBuyNowButton\":$showBuyNowButton,")
        append("\"showCameraSearch\":$showCameraSearch,")
        append("\"showVoiceSearch\":$showVoiceSearch,")
        append("\"feature_product_refund\":$featureProductRefund,")
        append("\"feature_resell_mode\":$featureResellMode,")
        append("\"feature_my_product_mode\":$featureMyProductMode,")
        append("\"maintenance_mode\":$maintenanceMode,")
        append("\"homepageBannerTitle\":\"${MiniJson.escape(homepageBannerTitle)}\",")
        append("\"homepageBannerSubtitle\":\"${MiniJson.escape(homepageBannerSubtitle)}\",")
        append("\"loginHeaderText\":\"${MiniJson.escape(loginHeaderText)}\",")
        append("\"loginSubtitleText\":\"${MiniJson.escape(loginSubtitleText)}\",")
        append("\"customSettingsOptions\":[")
        append(
            customSettingsOptions.joinToString(",") { opt ->
                "{\"id\":\"${MiniJson.escape(opt.id)}\"," +
                    "\"title\":\"${MiniJson.escape(opt.title)}\"," +
                    "\"subtitle\":\"${MiniJson.escape(opt.subtitle)}\"," +
                    "\"enabled\":${opt.enabled}}"
            }
        )
        append("]}")
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun fromJson(raw: String?): RuntimeAppConfig {
            if (raw.isNullOrBlank()) return RuntimeAppConfig()
            return try {
                val obj = MiniJson.parseObject(raw)
                val orderRaw = (obj["homepageSectionOrder"] as? List<*>)
                    ?.mapNotNull { it as? String }
                    ?.filter { it in HomeSectionId.allowedSet }
                    ?.distinct()
                    .orEmpty()
                val order = if (orderRaw.isNotEmpty()) {
                    if (HomeSectionId.CATALOG in orderRaw) orderRaw else orderRaw + HomeSectionId.CATALOG
                } else {
                    HomeSectionId.defaultOrder
                }

                val customOpts = (obj["customSettingsOptions"] as? List<*>)
                    ?.mapIndexedNotNull { idx, item ->
                        val m = item as? Map<String, Any?> ?: return@mapIndexedNotNull null
                        val title = (m["title"] as? String)?.trim().orEmpty()
                        if (title.isEmpty()) return@mapIndexedNotNull null
                        CustomSettingsOption(
                            id = (m["id"] as? String) ?: "opt_$idx",
                            title = title,
                            subtitle = (m["subtitle"] as? String).orEmpty(),
                            enabled = (m["enabled"] as? Boolean) ?: true
                        )
                    } ?: emptyList()

                val cfgVersion = (obj["config_version"] ?: obj["configVersion"])
                    ?.toString()?.toDoubleOrNull()?.toInt()?.coerceAtLeast(1) ?: 1
                val minCompat = (obj["min_compatible_version"] ?: obj["minCompatibleVersion"])
                    ?.toString()?.toDoubleOrNull()?.toInt()?.coerceAtLeast(1) ?: 1

                RuntimeAppConfig(
                    configVersion = cfgVersion,
                    updatedAt = ((obj["updated_at"] ?: obj["updatedAt"]) as? String).orEmpty(),
                    minCompatibleVersion = minCompat,
                    themeMode = (obj["themeMode"] as? String) ?: "DEFAULT",
                    customBackgroundHex = (obj["customBackgroundHex"] as? String).orEmpty(),
                    customSurfaceHex = (obj["customSurfaceHex"] as? String).orEmpty(),
                    customPrimaryHex = (obj["customPrimaryHex"] as? String).orEmpty(),
                    customSecondaryHex = (obj["customSecondaryHex"] as? String).orEmpty(),
                    fontScalePreset = (obj["fontScalePreset"] as? String) ?: "DEFAULT",
                    navigationEnabled = (obj["navigationEnabled"] as? Boolean) ?: true,
                    homepageSectionOrder = order,
                    showHeroBanner = (obj["showHeroBanner"] as? Boolean) ?: true,
                    showQuickActions = (obj["showQuickActions"] as? Boolean) ?: true,
                    showCategories = (obj["showCategories"] as? Boolean) ?: true,
                    showLiveSaleBadge = (obj["showLiveSaleBadge"] as? Boolean) ?: true,
                    showResellButton = (obj["showResellButton"] as? Boolean) ?: true,
                    showBuyNowButton = (obj["showBuyNowButton"] as? Boolean) ?: true,
                    showCameraSearch = (obj["showCameraSearch"] as? Boolean) ?: true,
                    showVoiceSearch = (obj["showVoiceSearch"] as? Boolean) ?: true,
                    featureProductRefund = ((obj["feature_product_refund"] ?: obj["featureProductRefund"] ?: obj["refundEnabled"]) as? Boolean) ?: true,
                    featureResellMode = ((obj["feature_resell_mode"] ?: obj["featureResellMode"]) as? Boolean) ?: true,
                    featureMyProductMode = ((obj["feature_my_product_mode"] ?: obj["featureMyProductMode"]) as? Boolean) ?: true,
                    maintenanceMode = ((obj["maintenance_mode"] ?: obj["maintenanceMode"]) as? Boolean) ?: false,
                    homepageBannerTitle = (obj["homepageBannerTitle"] as? String).orEmpty(),
                    homepageBannerSubtitle = (obj["homepageBannerSubtitle"] as? String).orEmpty(),
                    loginHeaderText = (obj["loginHeaderText"] as? String).orEmpty(),
                    loginSubtitleText = (obj["loginSubtitleText"] as? String).orEmpty(),
                    customSettingsOptions = customOpts
                )
            } catch (_: Exception) {
                RuntimeAppConfig()
            }
        }

        /**
         * Strict parser that returns Result.failure on malformed JSON instead of silently swallowing errors.
         * Unknown fields are safely ignored for forward compatibility.
         */
        fun parseStrict(raw: String): Result<RuntimeAppConfig> = runCatching {
            if (raw.isBlank()) throw IllegalArgumentException("Empty remote config JSON")
            val obj = MiniJson.parseObject(raw)
            // Confirm it's a valid object map before delegating defaults
            if (obj.isEmpty()) throw IllegalArgumentException("Remote config payload is empty")
            fromJson(raw)
        }
    }
}

sealed interface ConfigValidationResult {
    data object Valid : ConfigValidationResult
    data class Invalid(val reasons: List<String>) : ConfigValidationResult
}

object RuntimeConfigValidator {
    private val HEX_REGEX = Regex("^#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")
    private val ALLOWED_THEMES = setOf("DEFAULT", "DARK", "BLACK_AMOLED", "CUSTOM")
    private val ALLOWED_FONT_SCALES = setOf("DEFAULT", "COMPACT", "LARGE")

    fun isValidHexColor(value: String): Boolean =
        value.isBlank() || HEX_REGEX.matches(value.trim())

    fun validate(config: RuntimeAppConfig): ConfigValidationResult {
        val reasons = mutableListOf<String>()
        if (config.configVersion < 1) {
            reasons += "config_version must be >= 1"
        }
        if (config.minCompatibleVersion < 1) {
            reasons += "min_compatible_version must be >= 1"
        }
        if (config.themeMode !in ALLOWED_THEMES) {
            reasons += "Unsupported themeMode '${config.themeMode}'"
        }
        if (config.fontScalePreset !in ALLOWED_FONT_SCALES) {
            reasons += "Unsupported fontScalePreset '${config.fontScalePreset}'"
        }
        if (!isValidHexColor(config.customBackgroundHex)) {
            reasons += "Invalid background hex color '${config.customBackgroundHex}'"
        }
        if (!isValidHexColor(config.customSurfaceHex)) {
            reasons += "Invalid surface hex color '${config.customSurfaceHex}'"
        }
        if (!isValidHexColor(config.customPrimaryHex)) {
            reasons += "Invalid primary hex color '${config.customPrimaryHex}'"
        }
        if (!isValidHexColor(config.customSecondaryHex)) {
            reasons += "Invalid secondary hex color '${config.customSecondaryHex}'"
        }
        if (config.homepageSectionOrder.isEmpty() || HomeSectionId.CATALOG !in config.homepageSectionOrder) {
            reasons += "Homepage layout must retain the product CATALOG section"
        }
        if (config.homepageSectionOrder.any { it !in HomeSectionId.allowedSet }) {
            reasons += "Homepage layout contains unknown section IDs"
        }
        if (config.customSettingsOptions.any { it.title.isBlank() }) {
            reasons += "Custom settings options must have non-blank titles"
        }
        return if (reasons.isEmpty()) ConfigValidationResult.Valid
        else ConfigValidationResult.Invalid(reasons)
    }

    fun describeDiff(previous: RuntimeAppConfig, next: RuntimeAppConfig): List<String> {
        val changes = mutableListOf<String>()
        if (previous.themeMode != next.themeMode) {
            changes += "Theme mode: ${previous.themeMode} -> ${next.themeMode}"
        }
        if (previous.customBackgroundHex != next.customBackgroundHex && next.customBackgroundHex.isNotBlank()) {
            changes += "Background color -> ${next.customBackgroundHex}"
        }
        if (previous.customSurfaceHex != next.customSurfaceHex && next.customSurfaceHex.isNotBlank()) {
            changes += "Surface color -> ${next.customSurfaceHex}"
        }
        if (previous.customPrimaryHex != next.customPrimaryHex && next.customPrimaryHex.isNotBlank()) {
            changes += "Accent color -> ${next.customPrimaryHex}"
        }
        if (previous.homepageSectionOrder != next.homepageSectionOrder) {
            changes += "Homepage order -> ${next.homepageSectionOrder.joinToString(" -> ")}"
        }
        if (previous.showHeroBanner != next.showHeroBanner) {
            changes += if (next.showHeroBanner) "Show Festival Hero Banner" else "Hide Festival Hero Banner"
        }
        if (previous.showQuickActions != next.showQuickActions) {
            changes += if (next.showQuickActions) "Show Quick Action Bar" else "Hide Quick Action Bar"
        }
        if (previous.showCategories != next.showCategories) {
            changes += if (next.showCategories) "Show Category Filters" else "Hide Category Filters"
        }
        if (previous.showResellButton != next.showResellButton) {
            changes += if (next.showResellButton) "Show Resell Button" else "Hide Resell Button"
        }
        if (previous.showBuyNowButton != next.showBuyNowButton) {
            changes += if (next.showBuyNowButton) "Show Buy Now Button" else "Hide Buy Now Button"
        }
        if (previous.showCameraSearch != next.showCameraSearch) {
            changes += if (next.showCameraSearch) "Show Camera Search Icon" else "Hide Camera Search Icon"
        }
        if (previous.showVoiceSearch != next.showVoiceSearch) {
            changes += if (next.showVoiceSearch) "Show Voice Search Icon" else "Hide Voice Search Icon"
        }
        if (previous.featureProductRefund != next.featureProductRefund) {
            changes += if (next.featureProductRefund) "Product Refund: ON" else "Product Refund: OFF"
        }
        if (previous.homepageBannerTitle != next.homepageBannerTitle) {
            changes += "Banner Title -> ${next.homepageBannerTitle.ifBlank { "Default Campaign" }}"
        }
        if (previous.homepageBannerSubtitle != next.homepageBannerSubtitle) {
            changes += "Banner Subtitle -> ${next.homepageBannerSubtitle.ifBlank { "Default" }}"
        }
        if (previous.loginHeaderText != next.loginHeaderText) {
            changes += "Login Heading -> ${next.loginHeaderText.ifBlank { "Default Business Name" }}"
        }
        if (previous.loginSubtitleText != next.loginSubtitleText) {
            changes += "Login Subtitle -> ${next.loginSubtitleText.ifBlank { "Default Website" }}"
        }
        val addedOpts = next.customSettingsOptions.filter { n -> previous.customSettingsOptions.none { it.id == n.id } }
        addedOpts.forEach { opt ->
            changes += "Add Settings Option: '${opt.title}'"
        }
        val removedOpts = previous.customSettingsOptions.filter { p -> next.customSettingsOptions.none { it.id == p.id } }
        removedOpts.forEach { opt ->
            changes += "Remove Settings Option: '${opt.title}'"
        }
        return changes
    }
}
