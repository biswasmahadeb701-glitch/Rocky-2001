package com.example.ai

import android.util.Log
import com.example.data.local.SystemHealthLogEntity
import com.example.system.CustomSettingsOption
import com.example.system.HomeSectionId
import com.example.system.MiniJson
import com.example.system.RuntimeAppConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AdminAiRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class AiCommandPlan(
    val executionScope: String, // "LIVE_RUNTIME", "HEALTH_ACTION", "ROLLBACK", "REQUIRES_APK_BUILD"
    val assistantReply: String,
    val changeSummary: String,
    val safetyNotes: String,
    val themeMode: String, // "UNCHANGED", "DEFAULT", "DARK", "BLACK_AMOLED", "CUSTOM"
    val customBackgroundHex: String,
    val customSurfaceHex: String,
    val customPrimaryHex: String,
    val moveCategoriesToTop: String, // "UNCHANGED", "TOP", "DEFAULT_ORDER"
    val heroBannerState: String, // "UNCHANGED", "SHOW", "HIDE"
    val quickActionsState: String,
    val categoriesState: String,
    val resellButtonState: String,
    val buyNowButtonState: String,
    val cameraSearchState: String,
    val voiceSearchState: String,
    val codPaymentState: String, // "UNCHANGED", "ENABLE", "DISABLE"
    val onlinePaymentState: String, // "UNCHANGED", "ENABLE", "DISABLE"
    val homepageBannerTitle: String,
    val homepageBannerSubtitle: String,
    val loginHeaderText: String,
    val loginSubtitleText: String,
    val addSettingsTitle: String,
    val addSettingsSubtitle: String,
    val codePatchGuidance: String
)

data class AiErrorDiagnosis(
    val rootCause: String,
    val recommendedFix: String,
    val preventionNote: String
)

object AiPlanMapper {
    fun applyPlanToConfig(
        plan: AiCommandPlan,
        current: RuntimeAppConfig
    ): RuntimeAppConfig {
        val nextThemeMode = when (plan.themeMode) {
            "DEFAULT", "DARK", "BLACK_AMOLED", "CUSTOM" -> plan.themeMode
            else -> current.themeMode
        }
        val nextOrder = when (plan.moveCategoriesToTop) {
            "TOP" -> listOf(
                HomeSectionId.CATEGORIES,
                HomeSectionId.HERO,
                HomeSectionId.QUICK_ACTIONS,
                HomeSectionId.CATALOG
            )
            "DEFAULT_ORDER" -> HomeSectionId.defaultOrder
            else -> current.homepageSectionOrder
        }
        val nextOpts = if (plan.addSettingsTitle.isNotBlank() &&
            !plan.addSettingsTitle.equals("UNCHANGED", ignoreCase = true)
        ) {
            val cleanTitle = plan.addSettingsTitle.trim()
            val exists = current.customSettingsOptions.any { it.title.equals(cleanTitle, ignoreCase = true) }
            if (exists) {
                current.customSettingsOptions
            } else {
                current.customSettingsOptions + CustomSettingsOption(
                    id = "custom_${System.currentTimeMillis()}",
                    title = cleanTitle,
                    subtitle = plan.addSettingsSubtitle.trim().ifBlank { "Added via AI Admin Studio" },
                    enabled = true
                )
            }
        } else {
            current.customSettingsOptions
        }

        fun resolveBool(flag: String, prev: Boolean): Boolean = when (flag) {
            "SHOW" -> true
            "HIDE" -> false
            else -> prev
        }

        fun resolveText(value: String, prev: String): String {
            val trimmed = value.trim()
            if (trimmed.isEmpty() || trimmed.equals("UNCHANGED", ignoreCase = true)) return prev
            if (trimmed.equals("RESET", ignoreCase = true)) return ""
            return trimmed
        }

        return current.copy(
            themeMode = nextThemeMode,
            customBackgroundHex = if (plan.themeMode == "DEFAULT") "" else resolveText(
                plan.customBackgroundHex,
                current.customBackgroundHex
            ),
            customSurfaceHex = if (plan.themeMode == "DEFAULT") "" else resolveText(
                plan.customSurfaceHex,
                current.customSurfaceHex
            ),
            customPrimaryHex = if (plan.themeMode == "DEFAULT") "" else resolveText(
                plan.customPrimaryHex,
                current.customPrimaryHex
            ),
            homepageSectionOrder = nextOrder,
            showHeroBanner = resolveBool(plan.heroBannerState, current.showHeroBanner),
            showQuickActions = resolveBool(plan.quickActionsState, current.showQuickActions),
            showCategories = resolveBool(plan.categoriesState, current.showCategories),
            showResellButton = resolveBool(plan.resellButtonState, current.showResellButton),
            showBuyNowButton = resolveBool(plan.buyNowButtonState, current.showBuyNowButton),
            showCameraSearch = resolveBool(plan.cameraSearchState, current.showCameraSearch),
            showVoiceSearch = resolveBool(plan.voiceSearchState, current.showVoiceSearch),
            homepageBannerTitle = resolveText(plan.homepageBannerTitle, current.homepageBannerTitle),
            homepageBannerSubtitle = resolveText(plan.homepageBannerSubtitle, current.homepageBannerSubtitle),
            loginHeaderText = resolveText(plan.loginHeaderText, current.loginHeaderText),
            loginSubtitleText = resolveText(plan.loginSubtitleText, current.loginSubtitleText),
            customSettingsOptions = nextOpts
        )
    }

    fun parseCommandPlanJson(jsonString: String): AiCommandPlan {
        val obj = MiniJson.parseObject(jsonString)
        fun str(key: String, default: String = ""): String =
            (obj[key] as? String) ?: default
        return AiCommandPlan(
            executionScope = str("executionScope", "LIVE_RUNTIME"),
            assistantReply = str("assistantReply", "Prepared configuration update."),
            changeSummary = str("changeSummary", "AI Admin Configuration Update"),
            safetyNotes = str("safetyNotes", "Validated against contrast & layout checks."),
            themeMode = str("themeMode", "UNCHANGED"),
            customBackgroundHex = str("customBackgroundHex", ""),
            customSurfaceHex = str("customSurfaceHex", ""),
            customPrimaryHex = str("customPrimaryHex", ""),
            moveCategoriesToTop = str("moveCategoriesToTop", "UNCHANGED"),
            heroBannerState = str("heroBannerState", "UNCHANGED"),
            quickActionsState = str("quickActionsState", "UNCHANGED"),
            categoriesState = str("categoriesState", "UNCHANGED"),
            resellButtonState = str("resellButtonState", "UNCHANGED"),
            buyNowButtonState = str("buyNowButtonState", "UNCHANGED"),
            cameraSearchState = str("cameraSearchState", "UNCHANGED"),
            voiceSearchState = str("voiceSearchState", "UNCHANGED"),
            codPaymentState = str("codPaymentState", "UNCHANGED"),
            onlinePaymentState = str("onlinePaymentState", "UNCHANGED"),
            homepageBannerTitle = str("homepageBannerTitle", "UNCHANGED"),
            homepageBannerSubtitle = str("homepageBannerSubtitle", "UNCHANGED"),
            loginHeaderText = str("loginHeaderText", "UNCHANGED"),
            loginSubtitleText = str("loginSubtitleText", "UNCHANGED"),
            addSettingsTitle = str("addSettingsTitle", ""),
            addSettingsSubtitle = str("addSettingsSubtitle", ""),
            codePatchGuidance = str("codePatchGuidance", "")
        )
    }
}

class AdminAiRepository {

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "executionScope" to Schema.enumeration(
                listOf("LIVE_RUNTIME", "HEALTH_ACTION", "ROLLBACK", "REQUIRES_APK_BUILD"),
                "LIVE_RUNTIME for UI/theme/layout/settings/feature updates supported immediately at runtime, HEALTH_ACTION for running self-diagnostics/repair, ROLLBACK to restore previous checkpoint, REQUIRES_APK_BUILD when adding new native SDKs/screens/compiled Kotlin logic that cannot execute via runtime config"
            ),
            "assistantReply" to Schema.string("Clear explanation for the admin describing the exact previewed changes or why an APK release build is needed"),
            "changeSummary" to Schema.string("Concise 4-10 word summary for checkpoint audit history"),
            "safetyNotes" to Schema.string("Contrast, data-safety, or compatibility note"),
            "themeMode" to Schema.enumeration(listOf("UNCHANGED", "DEFAULT", "DARK", "BLACK_AMOLED", "CUSTOM")),
            "customBackgroundHex" to Schema.string("#RRGGBB hex when CUSTOM/BLACK_AMOLED requested, else empty"),
            "customSurfaceHex" to Schema.string("#RRGGBB surface card color hex if changing, else empty"),
            "customPrimaryHex" to Schema.string("#RRGGBB primary brand/button hex if changing, else empty"),
            "moveCategoriesToTop" to Schema.enumeration(listOf("UNCHANGED", "TOP", "DEFAULT_ORDER")),
            "heroBannerState" to Schema.enumeration(listOf("UNCHANGED", "SHOW", "HIDE")),
            "quickActionsState" to Schema.enumeration(listOf("UNCHANGED", "SHOW", "HIDE")),
            "categoriesState" to Schema.enumeration(listOf("UNCHANGED", "SHOW", "HIDE")),
            "resellButtonState" to Schema.enumeration(listOf("UNCHANGED", "SHOW", "HIDE")),
            "buyNowButtonState" to Schema.enumeration(listOf("UNCHANGED", "SHOW", "HIDE")),
            "cameraSearchState" to Schema.enumeration(listOf("UNCHANGED", "SHOW", "HIDE")),
            "voiceSearchState" to Schema.enumeration(listOf("UNCHANGED", "SHOW", "HIDE")),
            "codPaymentState" to Schema.enumeration(listOf("UNCHANGED", "ENABLE", "DISABLE")),
            "onlinePaymentState" to Schema.enumeration(listOf("UNCHANGED", "ENABLE", "DISABLE")),
            "homepageBannerTitle" to Schema.string("New hero banner title or UNCHANGED or RESET"),
            "homepageBannerSubtitle" to Schema.string("New hero banner subtitle or UNCHANGED or RESET"),
            "loginHeaderText" to Schema.string("New login screen heading or UNCHANGED or RESET"),
            "loginSubtitleText" to Schema.string("New login screen subtitle or UNCHANGED or RESET"),
            "addSettingsTitle" to Schema.string("Title of a new custom Settings option to add, else empty"),
            "addSettingsSubtitle" to Schema.string("Description of the new Settings option, else empty"),
            "codePatchGuidance" to Schema.string("If executionScope is REQUIRES_APK_BUILD, list the Kotlin files/build steps needed in a new APK build; else empty")
        )
    )

    private val diagnosisSchema = Schema.obj(
        properties = mapOf(
            "rootCause" to Schema.string("Precise technical root cause in 1-2 sentences"),
            "recommendedFix" to Schema.string("Safest verified recovery or prevention step"),
            "preventionNote" to Schema.string("Architectural safeguard to prevent recurrence")
        )
    )

    private val commandSystemInstruction = content {
        text(
            """
            You are the AI Application Update & Reliability Architect for SUBHOM ( M R B ) MARKET (an Android Jetpack Compose e-commerce & reselling app).
            Your job is to translate the authenticated Admin's natural-language instructions into safe, structured runtime updates OR honestly flag when a request requires a compiled APK update.
            Capabilities supported LIVE at runtime without recompiling:
            - Background/theme changes: "DARK", "BLACK_AMOLED" (pure #000000 background), "DEFAULT" (brand soft light theme), or "CUSTOM" (#RRGGBB colors for background, surface, primary).
            - Homepage layout & design: move categories to the top ("TOP") or restore default order ("DEFAULT_ORDER"), show/hide hero banner, quick actions bar, category filters, customize banner headline/subtitle.
            - Feature & button visibility: show/hide Resell button, Buy Now button, Camera Search, Voice Search; enable/disable COD or Online UPI payments.
            - Login page copy: customize login header/subtitle text.
            - Settings menu: add a new custom interactive settings option with title & subtitle.
            - System operations: run health check/self-repair ("HEALTH_ACTION") or rollback ("ROLLBACK").
            Honesty Policy (CRITICAL): Compiled Android APKs cannot dynamically execute downloaded Kotlin/DEX bytecode at runtime. If the user asks for something that cannot be expressed with the runtime controls above (e.g., adding a brand-new payment SDK, modifying Room database schema, or adding entirely new compiled screens), set executionScope="REQUIRES_APK_BUILD", explain honestly in assistantReply that runtime config updates cannot inject compiled Kotlin code and provide exact Kotlin/Gradle patch guidance in codePatchGuidance.
            Never break critical checkout safety or invent unsupported capabilities. Always populate every JSON field.
            """.trimIndent()
        )
    }

    private fun createCommandModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            systemInstruction = commandSystemInstruction,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = commandSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryCommandModel by lazy {
        createCommandModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackCommandModel by lazy {
        createCommandModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun createDiagnosisModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = diagnosisSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryDiagnosisModel by lazy {
        createDiagnosisModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackDiagnosisModel by lazy {
        createDiagnosisModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun planAdminCommand(
        adminCommand: String,
        currentConfig: RuntimeAppConfig,
        codEnabled: Boolean,
        onlineEnabled: Boolean,
        onChunkChars: (Int) -> Unit = {}
    ): AiCommandPlan {
        val prompt = """
            Current Runtime Configuration:
            ${currentConfig.toJson()}
            codEnabled=$codEnabled, onlinePaymentEnabled=$onlineEnabled

            Admin Instruction:
            $adminCommand
        """.trimIndent()

        val jsonText = runWithFallback(primaryCommandModel, fallbackCommandModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunkChars(buffer.length)
                }
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty plan response.")
        }
        return AiPlanMapper.parseCommandPlanJson(jsonText)
    }

    suspend fun diagnoseSystemLog(log: SystemHealthLogEntity): AiErrorDiagnosis {
        val prompt = """
            Diagnose this SUBHOM ( M R B ) MARKET runtime event:
            Severity: ${log.severity}
            Category: ${log.category}
            Source: ${log.source}
            Issue: ${log.issue}
            Recorded Root Cause: ${log.rootCause}
            Automated Repair Applied: ${log.repairAction}
            Verification Status: ${log.verificationStatus}
        """.trimIndent()

        val jsonText = runWithFallback(primaryDiagnosisModel, fallbackDiagnosisModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }
        if (jsonText.isBlank()) {
            throw IllegalStateException("Gemini returned an empty diagnosis.")
        }
        val obj = JSONObject(jsonText)
        return AiErrorDiagnosis(
            rootCause = obj.optString("rootCause", log.rootCause),
            recommendedFix = obj.optString("recommendedFix", log.repairAction),
            preventionNote = obj.optString("preventionNote", "Maintain automated checkpoint & verification checks.")
        )
    }
}
