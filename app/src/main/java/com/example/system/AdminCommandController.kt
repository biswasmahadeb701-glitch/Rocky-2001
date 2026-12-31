package com.example.system

import android.app.Application
import android.util.Log
import com.example.ai.AdminAiRepository
import com.example.ai.AiCommandPlan
import com.example.ai.AiPlanMapper
import com.example.data.local.AppPreferences
import com.example.data.local.ConfigCheckpointEntity
import com.example.data.local.SystemHealthLogEntity
import com.example.data.repository.SubhomRepository
import com.example.security.AccountLockoutGuard
import com.example.security.LockoutCheckResult
import com.example.security.LogRedactor
import com.example.security.PasswordPolicyResult
import com.example.security.PasswordPolicyValidator
import com.example.website.PasswordHasher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "AdminCommandCtrl"

sealed interface AiCommandUiState {
    data object Idle : AiCommandUiState
    data class Streaming(val receivedChars: Int) : AiCommandUiState
    data class PreviewReady(
        val userCommand: String,
        val plan: AiCommandPlan,
        val proposedConfig: RuntimeAppConfig,
        val diffLines: List<String>,
        val validation: ConfigValidationResult
    ) : AiCommandUiState
    data class ApkBuildRequired(
        val userCommand: String,
        val plan: AiCommandPlan
    ) : AiCommandUiState
    data class Error(val message: String) : AiCommandUiState
}

data class AdminChatEntry(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val scopeBadge: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
)

class AdminCommandController(
    private val app: Application,
    private val scope: CoroutineScope,
    private val repo: SubhomRepository,
    private val prefs: AppPreferences,
    private val aiRepo: AdminAiRepository,
    private val onToast: (String) -> Unit,
    private val onRunVerification: suspend (String) -> SystemVerificationReport,
    private val onAutoTriggerBuilders: ((triggerSource: String, summary: String, triggerWebsite: Boolean, triggerApp: Boolean) -> Unit)? = null
) {
    private val _adminUnlocked = MutableStateFlow(false)
    val adminUnlocked: StateFlow<Boolean> = _adminUnlocked.asStateFlow()

    private val _uiState = MutableStateFlow<AiCommandUiState>(AiCommandUiState.Idle)
    val uiState: StateFlow<AiCommandUiState> = _uiState.asStateFlow()

    private val _chatHistory = MutableStateFlow(
        listOf(
            AdminChatEntry(
                id = 1L,
                isUser = false,
                text = "AI Admin Update Console ready. Ask to change theme colors (e.g., black background), reorder homepage sections, toggle Resell/Buy Now/Camera features, update login copy, or add new Settings options. Every update is previewed, verified, and checkpointed for instant rollback.",
                scopeBadge = "SYSTEM"
            )
        )
    )
    val chatHistory: StateFlow<List<AdminChatEntry>> = _chatHistory.asStateFlow()

    private val _diagnosingLogId = MutableStateFlow<Long?>(null)
    val diagnosingLogId: StateFlow<Long?> = _diagnosingLogId.asStateFlow()

    private val pinLockoutGuard = AccountLockoutGuard(maxAccountAttemptsPerWindow = 5, windowMs = 5 * 60_000L)
    private var lastAdminActivityMs: Long = 0L
    private val adminInactivityTimeoutMs: Long = 15 * 60_000L

    private fun ensureActiveAdminSession(): Boolean {
        if (!_adminUnlocked.value) return false
        val now = System.currentTimeMillis()
        if (lastAdminActivityMs > 0L && (now - lastAdminActivityMs) > adminInactivityTimeoutMs) {
            lockAdminConsole()
            onToast("Admin Console auto-locked after 15 minutes of inactivity.")
            return false
        }
        lastAdminActivityMs = now
        return true
    }

    fun unlockOrSetupAdminPin(pinInput: String, existingHash: String): Result<Unit> {
        val clean = pinInput.trim()
        if (clean.length !in 4..8 || !clean.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Enter a 4 to 8 digit numeric Admin PIN."))
        }
        val gate = pinLockoutGuard.checkAllowed("admin_console", "device")
        if (gate is LockoutCheckResult.LockedOut) {
            return Result.failure(IllegalStateException(gate.reason))
        }
        return if (existingHash.isBlank()) {
            val policy = PasswordPolicyValidator.validateNewPin(clean)
            if (policy is PasswordPolicyResult.Rejected) {
                return Result.failure(IllegalArgumentException(policy.reason))
            }
            val strongHash = PasswordHasher.hashPin(clean)
            scope.launch {
                prefs.setAdminPinHash(strongHash)
                repo.insertSystemHealthLog(
                    SystemHealthLogEntity(
                        severity = "INFO",
                        category = "SECURITY",
                        source = "AdminAuth",
                        issue = "First-time Admin Security PIN configured",
                        rootCause = "Initial owner security enrollment",
                        repairAction = "Stored PBKDF2-HMAC-SHA256 salted Admin PIN hash",
                        verificationStatus = "VERIFIED"
                    )
                )
            }
            pinLockoutGuard.recordSuccess("admin_console", "device")
            lastAdminActivityMs = System.currentTimeMillis()
            _adminUnlocked.value = true
            onToast("Admin PIN saved & console unlocked")
            Result.success(Unit)
        } else if (PasswordHasher.verifyPin(clean, existingHash)) {
            if (PasswordHasher.needsRehash(existingHash)) {
                val upgraded = PasswordHasher.hashPin(clean)
                scope.launch { prefs.setAdminPinHash(upgraded) }
            }
            pinLockoutGuard.recordSuccess("admin_console", "device")
            lastAdminActivityMs = System.currentTimeMillis()
            _adminUnlocked.value = true
            onToast("Admin Console unlocked")
            Result.success(Unit)
        } else {
            val locked = pinLockoutGuard.recordFailure("admin_console")
            scope.launch {
                repo.insertSystemHealthLog(
                    SystemHealthLogEntity(
                        severity = if (locked != null) "CRITICAL" else "WARNING",
                        category = "AUTH",
                        source = "AdminAuth",
                        issue = if (locked != null) "Admin Console temporarily locked after repeated failures" else "Failed Admin Console unlock attempt",
                        rootCause = "Incorrect Admin PIN entered",
                        repairAction = locked?.reason ?: "Blocked unauthorized modification attempt",
                        verificationStatus = "VERIFIED"
                    )
                )
            }
            Result.failure(IllegalArgumentException(locked?.reason ?: "Incorrect Admin PIN."))
        }
    }

    fun lockAdminConsole() {
        _adminUnlocked.value = false
        lastAdminActivityMs = 0L
        _uiState.value = AiCommandUiState.Idle
    }

    fun submitCommand(
        commandText: String,
        currentConfig: RuntimeAppConfig,
        codEnabled: Boolean,
        onlineEnabled: Boolean
    ) {
        if (!ensureActiveAdminSession()) {
            _uiState.value = AiCommandUiState.Error("Admin authentication required before issuing update commands.")
            return
        }
        val clean = commandText.trim()
        if (clean.isEmpty()) return

        appendChat(isUser = true, text = clean)
        _uiState.value = AiCommandUiState.Streaming(0)

        scope.launch {
            try {
                val plan = aiRepo.planAdminCommand(
                    adminCommand = clean,
                    currentConfig = currentConfig,
                    codEnabled = codEnabled,
                    onlineEnabled = onlineEnabled,
                    onChunkChars = { chars ->
                        _uiState.value = AiCommandUiState.Streaming(chars)
                    }
                )

                when (plan.executionScope) {
                    "HEALTH_ACTION" -> {
                        val report = onRunVerification("AI Command: $clean")
                        appendChat(
                            isUser = false,
                            text = "${plan.assistantReply}\nVerification result: ${if (report.allPassed) "All ${report.checks.size} checks PASSED." else report.criticalAlert}",
                            scopeBadge = "SELF-HEAL"
                        )
                        _uiState.value = AiCommandUiState.Idle
                    }
                    "ROLLBACK" -> {
                        val checkpoints = repo.configCheckpoints.first()
                        val currentActiveId = repo.getActiveCheckpoint()?.id
                        val target = checkpoints.firstOrNull { it.id != currentActiveId && it.verifiedPassed }
                        if (target != null) {
                            restoreCheckpoint(target)
                            appendChat(
                                isUser = false,
                                text = "Rolled back configuration to checkpoint v${target.versionNumber}: ${target.summary}",
                                scopeBadge = "ROLLBACK"
                            )
                        } else {
                            appendChat(
                                isUser = false,
                                text = "No earlier verified checkpoint available to roll back to.",
                                scopeBadge = "ROLLBACK"
                            )
                        }
                        _uiState.value = AiCommandUiState.Idle
                    }
                    "REQUIRES_APK_BUILD" -> {
                        appendChat(
                            isUser = false,
                            text = "${plan.assistantReply}\n\nNext step (APK Build): ${plan.codePatchGuidance}",
                            scopeBadge = "APK BUILD REQUIRED"
                        )
                        _uiState.value = AiCommandUiState.ApkBuildRequired(clean, plan)
                    }
                    else -> {
                        val proposed = AiPlanMapper.applyPlanToConfig(plan, currentConfig)
                        val validation = RuntimeConfigValidator.validate(proposed)
                        val diffs = buildList {
                            addAll(RuntimeConfigValidator.describeDiff(currentConfig, proposed))
                            if (plan.codPaymentState == "ENABLE" && !codEnabled) add("Enable Cash on Delivery (COD)")
                            if (plan.codPaymentState == "DISABLE" && codEnabled) add("Disable Cash on Delivery (COD)")
                            if (plan.onlinePaymentState == "ENABLE" && !onlineEnabled) add("Enable Online UPI / Card Payments")
                            if (plan.onlinePaymentState == "DISABLE" && onlineEnabled) add("Disable Online UPI / Card Payments")
                        }
                        appendChat(
                            isUser = false,
                            text = plan.assistantReply,
                            scopeBadge = "PREVIEW READY"
                        )
                        _uiState.value = AiCommandUiState.PreviewReady(
                            userCommand = clean,
                            plan = plan,
                            proposedConfig = proposed,
                            diffLines = diffs.ifEmpty { listOf("No visual property delta detected; review prompt or refine.") },
                            validation = validation
                        )
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI planning timed out", e)
                val msg = "AI request timed out after failover retry. Check network and retry."
                _uiState.value = AiCommandUiState.Error(msg)
                logAiFailure(clean, msg)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI command planning failed", e)
                val msg = e.localizedMessage ?: "AI planning failed. Verify Firebase App Check & network."
                _uiState.value = AiCommandUiState.Error(msg)
                logAiFailure(clean, msg)
            }
        }
    }

    fun approvePreviewAndDeploy(preview: AiCommandUiState.PreviewReady) {
        if (!ensureActiveAdminSession()) return
        if (preview.validation is ConfigValidationResult.Invalid) {
            _uiState.value = AiCommandUiState.Error(
                "Blocked unsafe update: ${preview.validation.reasons.joinToString("; ")}"
            )
            return
        }
        scope.launch {
            val previousSettings = prefs.settingsFlow.first()
            val prevConfigJson = previousSettings.runtimeConfigJson.ifBlank { RuntimeAppConfig().toJson() }

            // Guarantee an active baseline checkpoint exists before mutating
            if (repo.getActiveCheckpoint() == null) {
                repo.saveConfigCheckpoint(
                    summary = "Baseline Configuration",
                    commandText = "Initial state",
                    configJson = prevConfigJson,
                    verifiedPassed = true
                )
            }
            val rollbackTarget = repo.getActiveCheckpoint()

            // Apply payment toggles if requested
            val nextCod = when (preview.plan.codPaymentState) {
                "ENABLE" -> true
                "DISABLE" -> false
                else -> previousSettings.codEnabled
            }
            val nextOnline = when (preview.plan.onlinePaymentState) {
                "ENABLE" -> true
                "DISABLE" -> false
                else -> previousSettings.onlinePaymentEnabled
            }
            prefs.setPaymentToggles(nextCod, nextOnline)

            val newJson = preview.proposedConfig.toJson()
            prefs.setRuntimeConfigJson(newJson)

            // Automated post-update verification suite
            val report = onRunVerification("Post-Update Verification")
            if (report.allPassed) {
                val saved = repo.saveConfigCheckpoint(
                    summary = preview.plan.changeSummary,
                    commandText = preview.userCommand,
                    configJson = newJson,
                    verifiedPassed = true
                )
                repo.insertSystemHealthLog(
                    SystemHealthLogEntity(
                        severity = "INFO",
                        category = "UPDATE",
                        source = "AIChatUpdater",
                        issue = "Applied AI Update: ${preview.plan.changeSummary}",
                        rootCause = "Admin prompt: \"${preview.userCommand}\"",
                        repairAction = preview.diffLines.joinToString("; "),
                        verificationStatus = "VERIFIED"
                    )
                )
                appendChat(
                    isUser = false,
                    text = "Verified & deployed as Checkpoint v${saved.versionNumber} (${preview.diffLines.size} change(s)). All ${report.checks.size} safety checks passed.",
                    scopeBadge = "DEPLOYED v${saved.versionNumber}"
                )
                _uiState.value = AiCommandUiState.Idle
                onToast("Live update v${saved.versionNumber} applied & verified")
                if (com.example.builder.AutoBuilderHub.state.value.autoTriggerOnUpdate &&
                    com.example.builder.AutoBuilderValidator.isUpdateOrVersionCommand(preview.userCommand)
                ) {
                    val triggerLabel = com.example.builder.AutoBuilderValidator.resolveTriggerLabel(preview.userCommand)
                    val (wantWeb, wantApp) = com.example.builder.AutoBuilderValidator.resolveTargetsForCommand(preview.userCommand)
                    onAutoTriggerBuilders?.invoke(triggerLabel, preview.plan.changeSummary, wantWeb, wantApp)
                }
            } else {
                // Automatic Rollback on verification failure!
                prefs.setPaymentToggles(previousSettings.codEnabled, previousSettings.onlinePaymentEnabled)
                if (rollbackTarget != null) {
                    repo.restoreCheckpoint(rollbackTarget)
                } else {
                    prefs.setRuntimeConfigJson(prevConfigJson)
                }
                val failReason = report.criticalAlert ?: "Automated verification check failed"
                repo.insertSystemHealthLog(
                    SystemHealthLogEntity(
                        severity = "CRITICAL",
                        category = "UPDATE",
                        source = "AIChatUpdater",
                        issue = "Auto-rolled back unsafe update: ${preview.plan.changeSummary}",
                        rootCause = failReason,
                        repairAction = "Restored previous stable checkpoint immediately",
                        verificationStatus = "ROLLED_BACK",
                        rolledBack = true
                    )
                )
                appendChat(
                    isUser = false,
                    text = "Automated verification failed ($failReason). Automatically rolled back to previous stable checkpoint.",
                    scopeBadge = "AUTO-ROLLED BACK"
                )
                _uiState.value = AiCommandUiState.Error("Rolled back automatically: $failReason")
                onToast("Update rolled back safely after verification failure")
            }
        }
    }

    fun dismissPreview() {
        _uiState.value = AiCommandUiState.Idle
    }

    fun restoreCheckpoint(checkpoint: ConfigCheckpointEntity) {
        if (!ensureActiveAdminSession()) {
            _uiState.value = AiCommandUiState.Error("Admin authentication required before restoring configuration checkpoints.")
            onToast("Unlock Admin Console first to restore a checkpoint")
            return
        }
        scope.launch {
            repo.restoreCheckpoint(checkpoint)
            repo.insertSystemHealthLog(
                SystemHealthLogEntity(
                    severity = "INFO",
                    category = "UPDATE",
                    source = "RollbackManager",
                    issue = "Restored checkpoint v${checkpoint.versionNumber}",
                    rootCause = "Manual or recovery rollback to '${checkpoint.summary}'",
                    repairAction = "Reapplied verified configuration snapshot",
                    verificationStatus = "VERIFIED",
                    rolledBack = true
                )
            )
            onToast("Restored checkpoint v${checkpoint.versionNumber}: ${checkpoint.summary}")
        }
    }

    fun diagnoseLogWithAi(log: SystemHealthLogEntity) {
        _diagnosingLogId.value = log.id
        scope.launch {
            try {
                val diag = aiRepo.diagnoseSystemLog(log)
                repo.updateSystemHealthLog(
                    log.copy(
                        aiDiagnosis = "Cause: ${diag.rootCause}\nFix: ${diag.recommendedFix}\nPrevention: ${diag.preventionNote}"
                    )
                )
                onToast("AI root-cause analysis completed")
            } catch (e: TimeoutCancellationException) {
                onToast("AI diagnosis timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI diagnosis error", e)
                onToast(e.localizedMessage ?: "Unable to analyze log with AI.")
            } finally {
                _diagnosingLogId.value = null
            }
        }
    }

    private fun appendChat(isUser: Boolean, text: String, scopeBadge: String? = null) {
        _chatHistory.update { list ->
            (list + AdminChatEntry(
                id = System.currentTimeMillis() + list.size,
                isUser = isUser,
                text = text,
                scopeBadge = scopeBadge
            )).takeLast(40)
        }
    }

    private fun logAiFailure(command: String, message: String) {
        scope.launch {
            repo.insertSystemHealthLog(
                SystemHealthLogEntity(
                    severity = "WARNING",
                    category = "API",
                    source = "AdminAiRepository",
                    issue = LogRedactor.redact("AI update planning failed for: ${command.take(60)}"),
                    rootCause = LogRedactor.redact(message),
                    repairAction = "Preserved active configuration without mutation",
                    verificationStatus = "VERIFIED"
                )
            )
        }
    }
}
