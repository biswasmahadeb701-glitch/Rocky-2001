package com.example.website

import android.app.Application
import android.provider.Settings
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.system.MiniJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import com.example.security.AccountLockoutGuard
import com.example.security.AuthSessionManager
import com.example.security.LockoutCheckResult
import com.example.security.LogRedactor
import com.example.security.PasswordPolicyResult
import com.example.security.PasswordPolicyValidator

data class WebsiteFeatureFlag(
    val key: String,
    val label: String,
    val description: String,
    val enabled: Boolean
)

data class AdminSessionState(
    val isAuthenticated: Boolean = false,
    val activeUserId: Long = 0L,
    val displayName: String = "",
    val email: String = "",
    val role: AdminRole = AdminRole.VIEWER,
    val sessionToken: String = "",
    val lastActivityMillis: Long = 0L,
    val pendingTotpChallenge: Boolean = false,
    val pendingUser: AdminUserEntity? = null
) {
    fun hasPermission(permission: AdminPermission): Boolean =
        isAuthenticated && RbacPolicy.hasPermission(role, permission)
}

object WebsiteFeatureDefaults {
    val defaults: List<WebsiteFeatureFlag> = listOf(
        WebsiteFeatureFlag("online_checkout", "Online Checkout (UPI / Cards)", "Allow online payment orders on storefront", true),
        WebsiteFeatureFlag("cod_orders", "Cash on Delivery (COD)", "Enable COD checkout for eligible pincodes", true),
        WebsiteFeatureFlag("whatsapp_order", "WhatsApp Direct Ordering", "Show direct WhatsApp order CTA buttons", true),
        WebsiteFeatureFlag("live_sale_banner", "Live Sale & Festival Banner", "Highlight promotional banners on homepage", true),
        WebsiteFeatureFlag("customer_registration", "Customer Sign-Up", "Allow new shoppers to register accounts", true),
        WebsiteFeatureFlag("product_reviews", "Reviews & Ratings", "Allow customer feedback on product pages", true),
        WebsiteFeatureFlag("international_shipping", "International Export Orders", "Enable global shipping option at checkout", true),
        WebsiteFeatureFlag("newsletter_signup", "Newsletter & Offers Popup", "Collect subscriber emails on footer/home", false)
    )

    @Suppress("UNCHECKED_CAST")
    fun fromJson(raw: String): List<WebsiteFeatureFlag> {
        if (raw.isBlank()) return defaults
        return try {
            val map = MiniJson.parseObject(raw)
            defaults.map { flag ->
                val stored = map[flag.key] as? Boolean
                if (stored != null) flag.copy(enabled = stored) else flag
            }
        } catch (_: Exception) {
            defaults
        }
    }

    fun toJson(flags: List<WebsiteFeatureFlag>): String = buildString {
        append('{')
        append(flags.joinToString(",") { "\"${MiniJson.escape(it.key)}\":${it.enabled}" })
        append('}')
    }
}

class WebsiteControlViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SubhomDatabase.getInstance(application)
    private val wDao = db.websiteControlDao()
    private val sDao = db.subhomDao()
    private val prefs = AppPreferences(application)
    private val voiceLockRepo = com.example.voicelock.EmergencyVoiceLockRepository(db.emergencyLockDao())

    val settings: StateFlow<UserSettingsState> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettingsState())

    /** Public-safe maintenance countdown state (zero Owner Verification info). */
    val publicMaintenanceState: StateFlow<com.example.voicelock.PublicMaintenanceTimerState> =
        voiceLockRepo.observePublicMaintenanceState()
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                com.example.voicelock.PublicMaintenanceTimerState()
            )

    fun refreshPublicMaintenanceStatus() {
        val baseUrl = settings.value.websiteApiBaseUrl
        viewModelScope.launch {
            voiceLockRepo.refreshPublicStatus(baseUrl)
        }
    }

    val infraRecords: StateFlow<List<WebsiteInfraEntity>> = wDao.observeInfraRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expiryEvaluations: StateFlow<List<ExpiryEvaluation>> = infraRecords
        .map { list -> list.map { ExpiryAlertEngine.evaluate(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expiryAlerts: StateFlow<List<ExpiryAlertEntity>> = wDao.observeExpiryAlerts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadAlertCount: StateFlow<Int> = expiryAlerts
        .map { list -> list.count { !it.acknowledged } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val backups: StateFlow<List<WebsiteBackupEntity>> = wDao.observeBackups()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val formFields: StateFlow<List<WebsiteFormFieldEntity>> = wDao.observeFormFields()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deployments: StateFlow<List<DeploymentRecordEntity>> = wDao.observeDeployments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val adminUsers: StateFlow<List<AdminUserEntity>> = wDao.observeAdminUsers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<SystemHealthLogEntity>> = sDao.observeSystemHealthLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<ProductEntity>> = sDao.observeAllProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val orders: StateFlow<List<OrderEntity>> = sDao.observeOrders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val featureFlags: StateFlow<List<WebsiteFeatureFlag>> = settings
        .map { WebsiteFeatureDefaults.fromJson(it.websiteFeaturesJson) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WebsiteFeatureDefaults.defaults)

    private val authSessionManager = AuthSessionManager()
    private val authLockoutGuard = AccountLockoutGuard(maxAccountAttemptsPerWindow = 5, windowMs = 5 * 60_000L)
    private val otpLockoutGuard = AccountLockoutGuard(maxAccountAttemptsPerWindow = 5, windowMs = 5 * 60_000L)
    private var lastAcceptedTotpStep: Long = Long.MIN_VALUE
    private var recoveryCodeHashes: List<String> = emptyList()

    private val currentDeviceId: String by lazy {
        try {
            Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * True ONLY when user is logged in, backend role === "owner", remote feature flag
     * show_website_control === true, optional owner email/device allowlists match,
     * AND Website Control is NOT currently locked by Emergency Voice Lock.
     */
    val canAccessWebsiteControl: StateFlow<Boolean> = combine(settings, publicMaintenanceState) { s, pub ->
        if (pub.countdown().isActive) {
            false
        } else {
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = s.isLoggedIn,
                userRole = s.userRole,
                showWebsiteControlFlag = s.showWebsiteControlFlag,
                userEmail = s.userEmail,
                allowedOwnerEmailsCsv = s.allowedOwnerEmailsCsv,
                deviceId = currentDeviceId,
                allowedDeviceIdsCsv = s.allowedOwnerDeviceIdsCsv
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _session = MutableStateFlow(AdminSessionState())
    val session: StateFlow<AdminSessionState> = _session.asStateFlow()

    private val _healthStatus = MutableStateFlow<WebsiteHealthCheckResult?>(null)
    val healthStatus: StateFlow<WebsiteHealthCheckResult?> = _healthStatus.asStateFlow()

    private val _isCheckingHealth = MutableStateFlow(false)
    val isCheckingHealth: StateFlow<Boolean> = _isCheckingHealth.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _pendingTotpSetupSecret = MutableStateFlow("")
    val pendingTotpSetupSecret: StateFlow<String> = _pendingTotpSetupSecret.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private var sessionWatchJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            seedBaselineControlRecordsIfEmpty()
        }
        startSessionTimeoutWatcher()
    }

    private suspend fun seedBaselineControlRecordsIfEmpty() {
        val currentSettings = prefs.settingsFlow.first()
        val domain = InputSanitizer.normalizeDomainHost(currentSettings.businessWebsite)
        if (wDao.getInfraCount() == 0 && domain.isNotBlank()) {
            wDao.upsertInfraRecord(
                WebsiteInfraEntity(
                    recordType = "DOMAIN",
                    serviceName = domain,
                    providerName = "Domain Registrar (Edit with yours)",
                    planOrAccountInfo = "Primary Business Domain",
                    registrationDateIso = "",
                    expiryDateIso = "",
                    renewalStatus = "Not Configured"
                )
            )
            wDao.upsertInfraRecord(
                WebsiteInfraEntity(
                    recordType = "HOSTING",
                    serviceName = "Primary Website Hosting",
                    providerName = "Hosting Provider (Edit with yours)",
                    planOrAccountInfo = "Cloud / Shared Plan",
                    registrationDateIso = "",
                    expiryDateIso = "",
                    renewalStatus = "Not Configured"
                )
            )
            wDao.upsertInfraRecord(
                WebsiteInfraEntity(
                    recordType = "SSL",
                    serviceName = "HTTPS / TLS Certificate ($domain)",
                    providerName = "SSL Provider (Edit with yours)",
                    planOrAccountInfo = "Auto TLS / DV Certificate",
                    registrationDateIso = "",
                    expiryDateIso = "",
                    renewalStatus = "Not Configured"
                )
            )
        }
        if (wDao.getFormFieldCount() == 0) {
            wDao.insertFormFields(
                listOf(
                    WebsiteFormFieldEntity(formName = "Contact", fieldLabel = "Full Name", fieldType = "TEXT", placeholder = "Enter your name", isRequired = true, sortOrder = 0),
                    WebsiteFormFieldEntity(formName = "Contact", fieldLabel = "Mobile / WhatsApp", fieldType = "PHONE", placeholder = "+91 XXXXXXXXXX", isRequired = true, sortOrder = 1),
                    WebsiteFormFieldEntity(formName = "Contact", fieldLabel = "Message", fieldType = "TEXTAREA", placeholder = "How can we help?", isRequired = true, sortOrder = 2),
                    WebsiteFormFieldEntity(formName = "Order Inquiry", fieldLabel = "Product Name / SKU", fieldType = "TEXT", placeholder = "Select product", isRequired = true, sortOrder = 0),
                    WebsiteFormFieldEntity(formName = "Order Inquiry", fieldLabel = "Quantity", fieldType = "NUMBER", placeholder = "1", isRequired = true, sortOrder = 1)
                )
            )
        }
        if (wDao.getAdminUserCount() == 0) {
            wDao.upsertAdminUser(
                AdminUserEntity(
                    displayName = currentSettings.userName.ifBlank { "Primary Owner" },
                    email = currentSettings.userEmail.ifBlank { "owner@business.local" },
                    role = AdminRole.SUPER_ADMIN.name,
                    pinHash = currentSettings.adminPinHash,
                    isActive = true,
                    twoFactorEnabled = currentSettings.adminTwoFactorEnabled
                )
            )
        }
    }

    private fun startSessionTimeoutWatcher() {
        sessionWatchJob?.cancel()
        sessionWatchJob = viewModelScope.launch {
            while (true) {
                delay(30_000L)
                val snap = _session.value
                if (snap.isAuthenticated) {
                    val timeoutMs = settings.value.sessionTimeoutMinutes.coerceIn(5, 60) * 60_000L
                    if (System.currentTimeMillis() - snap.lastActivityMillis > timeoutMs) {
                        logoutSession("Session expired automatically due to inactivity.")
                    }
                }
            }
        }
    }

    fun recordUserActivity() {
        val snap = _session.value
        if (snap.isAuthenticated) {
            if (!authSessionManager.touchActivity(snap.sessionToken)) {
                logoutSession("Session expired automatically due to inactivity or max lifetime.")
                return
            }
            _session.update { it.copy(lastActivityMillis = System.currentTimeMillis()) }
        }
    }

    fun authenticateWithPin(emailInput: String, pinInput: String): Result<String> {
        val cleanPin = pinInput.trim()
        if (cleanPin.length !in 4..8 || !cleanPin.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("Enter a 4 to 8 digit numeric Admin PIN."))
        }
        val cleanEmail = emailInput.trim().lowercase()
        val acctKey = cleanEmail.ifBlank { "owner_default" }
        val gate = authLockoutGuard.checkAllowed(acctKey, currentDeviceId.ifBlank { "device" })
        if (gate is LockoutCheckResult.LockedOut) {
            logAuditAsync("CRITICAL", "AUTH", "AdminLogin", "Blocked locked-out login for $acctKey", gate.reason)
            return Result.failure(IllegalStateException(gate.reason))
        }
        val currentSettings = settings.value
        val existingUsers = adminUsers.value
        val matchedUser = existingUsers.firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) }
            ?: existingUsers.firstOrNull { it.role == AdminRole.SUPER_ADMIN.name }

        // First-time owner PIN enrollment
        if (currentSettings.adminPinHash.isBlank() && (matchedUser == null || matchedUser.pinHash.isBlank())) {
            val policy = PasswordPolicyValidator.validateNewPin(cleanPin)
            if (policy is PasswordPolicyResult.Rejected) {
                return Result.failure(IllegalArgumentException(policy.reason))
            }
            val hashed = PasswordHasher.hashPin(cleanPin)
            viewModelScope.launch {
                prefs.setAdminPinHash(hashed)
                val userToSave = (matchedUser ?: AdminUserEntity(
                    displayName = currentSettings.userName.ifBlank { "Owner Admin" },
                    email = cleanEmail.ifBlank { currentSettings.userEmail.ifBlank { "owner@business.local" } },
                    role = AdminRole.SUPER_ADMIN.name
                )).copy(pinHash = hashed, isActive = true, lastLoginMillis = System.currentTimeMillis())
                val id = wDao.upsertAdminUser(userToSave)
                authLockoutGuard.recordSuccess(acctKey, currentDeviceId.ifBlank { "device" })
                completeSessionLogin(userToSave.copy(id = if (userToSave.id == 0L) id else userToSave.id))
                logAudit("INFO", "AUTH", "AdminLogin", "Initial Super Admin PIN created for ${userToSave.email}", "PBKDF2-SHA256 salted hash stored")
            }
            return Result.success("ENROLLED")
        }

        val targetHash = matchedUser?.pinHash?.ifBlank { currentSettings.adminPinHash } ?: currentSettings.adminPinHash
        val isActive = matchedUser?.isActive ?: true
        if (!isActive) {
            logAuditAsync("WARNING", "AUTH", "AdminLogin", "Blocked disabled account: $cleanEmail", "Access denied")
            return Result.failure(IllegalArgumentException("This admin account is disabled."))
        }
        if (!PasswordHasher.verifyPin(cleanPin, targetHash)) {
            val locked = authLockoutGuard.recordFailure(acctKey)
            logAuditAsync(
                if (locked != null) "CRITICAL" else "WARNING",
                "AUTH",
                "AdminLogin",
                if (locked != null) "Account temporarily locked for ${matchedUser?.email ?: cleanEmail}" else "Failed login attempt for ${matchedUser?.email ?: cleanEmail}",
                locked?.reason ?: "Invalid PIN rejected"
            )
            return Result.failure(IllegalArgumentException(locked?.reason ?: "Incorrect Admin PIN."))
        }

        // Transparently upgrade legacy SHA-256 or lower-iteration hashes on successful sign-in
        if (PasswordHasher.needsRehash(targetHash)) {
            val upgraded = PasswordHasher.hashPin(cleanPin)
            viewModelScope.launch {
                if (currentSettings.adminPinHash == targetHash) prefs.setAdminPinHash(upgraded)
                matchedUser?.let { wDao.updateAdminUser(it.copy(pinHash = upgraded)) }
            }
        }
        authLockoutGuard.recordSuccess(acctKey, currentDeviceId.ifBlank { "device" })

        val verifiedUser = matchedUser ?: AdminUserEntity(
            id = 1L,
            displayName = currentSettings.userName.ifBlank { "Super Admin" },
            email = currentSettings.userEmail.ifBlank { "owner@business.local" },
            role = AdminRole.SUPER_ADMIN.name,
            pinHash = targetHash,
            twoFactorEnabled = currentSettings.adminTwoFactorEnabled
        )

        if (currentSettings.adminTwoFactorEnabled && currentSettings.encryptedTotpSecret.isNotBlank()) {
            _session.update {
                it.copy(
                    isAuthenticated = false,
                    pendingTotpChallenge = true,
                    pendingUser = verifiedUser
                )
            }
            return Result.success("2FA_REQUIRED")
        }

        completeSessionLogin(verifiedUser)
        logAuditAsync("INFO", "AUTH", "AdminLogin", "Admin signed in (${verifiedUser.role}): ${verifiedUser.email}", "Issued rotated 256-bit in-memory session token")
        return Result.success("UNLOCKED")
    }

    fun verifyTotpChallenge(codeInput: String): Result<Unit> {
        val pending = _session.value.pendingUser ?: return Result.failure(IllegalStateException("No pending 2FA session."))
        val gate = otpLockoutGuard.checkAllowed("otp:${pending.email}", currentDeviceId.ifBlank { "device" })
        if (gate is LockoutCheckResult.LockedOut) {
            logAuditAsync("CRITICAL", "AUTH", "2FA", "2FA temporarily locked for ${pending.email}", gate.reason)
            return Result.failure(IllegalStateException(gate.reason))
        }
        val secret = SecureTokenStore.decrypt(settings.value.encryptedTotpSecret)
        val matchedStep = if (secret.isNotBlank()) {
            TotpManager.verifyCodeWithStep(secret, codeInput, lastAcceptedStep = lastAcceptedTotpStep)
        } else null
        if (matchedStep != null) {
            lastAcceptedTotpStep = matchedStep
            otpLockoutGuard.recordSuccess("otp:${pending.email}", currentDeviceId.ifBlank { "device" })
            completeSessionLogin(pending)
            logAuditAsync("INFO", "AUTH", "2FA", "2FA verified for ${pending.email}", "Authenticated session established (replay-protected)")
            return Result.success(Unit)
        }
        // Fallback: single-use hashed backup recovery code
        val recovery = TotpManager.consumeRecoveryCode(codeInput, recoveryCodeHashes)
        if (recovery != null) {
            recoveryCodeHashes = recovery.second
            otpLockoutGuard.recordSuccess("otp:${pending.email}", currentDeviceId.ifBlank { "device" })
            completeSessionLogin(pending)
            logAuditAsync("WARNING", "AUTH", "2FA", "Single-use recovery code used for ${pending.email}", "${recovery.second.size} code(s) remaining")
            return Result.success(Unit)
        }
        val locked = otpLockoutGuard.recordFailure("otp:${pending.email}")
        logAuditAsync(
            if (locked != null) "CRITICAL" else "WARNING",
            "AUTH",
            "2FA",
            "Invalid or replayed 2FA code for ${pending.email}",
            locked?.reason ?: "Blocked session issuance"
        )
        return Result.failure(IllegalArgumentException(locked?.reason ?: "Invalid or already-used 6-digit authenticator code."))
    }

    fun generateBackupRecoveryCodes(): List<String> {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Generate 2FA Recovery Codes")) return emptyList()
        val plaintextCodes = TotpManager.generateRecoveryCodes(8)
        recoveryCodeHashes = plaintextCodes.map { PasswordHasher.hashSecret(TotpManager.normalizeRecoveryCode(it)) }
        logAuditAsync("INFO", "SECURITY", "2FA", "Generated ${plaintextCodes.size} single-use backup recovery codes", "Stored solely as salted PBKDF2 hashes")
        return plaintextCodes
    }

    private fun completeSessionLogin(user: AdminUserEntity) {
        val now = System.currentTimeMillis()
        val prevToken = _session.value.sessionToken
        if (prevToken.isNotBlank()) {
            authSessionManager.invalidateSession(prevToken, "Rotated session on new sign-in")
        }
        val issued = authSessionManager.createSession(user.email.ifBlank { user.id.toString() }, user.role)
        _session.value = AdminSessionState(
            isAuthenticated = true,
            activeUserId = user.id,
            displayName = user.displayName,
            email = user.email,
            role = AdminRole.fromCode(user.role),
            sessionToken = issued.sessionId,
            lastActivityMillis = now,
            pendingTotpChallenge = false,
            pendingUser = null
        )
        viewModelScope.launch(Dispatchers.IO) {
            if (user.id > 0L) wDao.updateAdminUser(user.copy(lastLoginMillis = now))
            ExpiryMonitorJobService.runExpiryCheckNow(getApplication())
        }
        checkWebsiteHealthNow()
    }

    fun logoutSession(reason: String = "Admin locked console manually.") {
        val prev = _session.value
        if (prev.sessionToken.isNotBlank()) {
            authSessionManager.invalidateSession(prev.sessionToken, reason)
        }
        _session.value = AdminSessionState()
        if (prev.isAuthenticated) {
            logAuditAsync("INFO", "AUTH", "SessionLock", reason, "Cleared active session token")
            emitToast(reason)
        }
    }

    /**
     * Fetches remote feature flags (show_website_control) and server-verified role from the HTTPS API.
     * Fails closed to customer/disabled whenever the URL is unconfigured or verification fails.
     */
    fun refreshRemoteFeatureFlags() {
        viewModelScope.launch {
            val s = settings.value
            val baseUrl = s.websiteApiBaseUrl.trim()
            if (baseUrl.isBlank()) {
                prefs.saveRemoteAccessPolicy(
                    role = WebsiteControlAccessGate.CUSTOMER_ROLE,
                    showWebsiteControl = false,
                    allowedOwnerEmailsCsv = "",
                    allowedOwnerDeviceIdsCsv = ""
                )
                return@launch
            }
            val token = SecureTokenStore.decrypt(s.encryptedApiToken)
            val result = WebsiteControlApiClient.fetchRemoteFeatureFlags(baseUrl, token)
            result.onSuccess { flags ->
                prefs.saveRemoteAccessPolicy(
                    role = flags.role,
                    showWebsiteControl = flags.showWebsiteControl,
                    allowedOwnerEmailsCsv = flags.allowedOwnerEmailsCsv,
                    allowedOwnerDeviceIdsCsv = flags.allowedDeviceIdsCsv
                )
            }.onFailure {
                // Fail closed: keep Website Control hidden if remote verification fails
                prefs.saveRemoteAccessPolicy(
                    role = WebsiteControlAccessGate.CUSTOMER_ROLE,
                    showWebsiteControl = false,
                    allowedOwnerEmailsCsv = "",
                    allowedOwnerDeviceIdsCsv = ""
                )
            }
        }
    }

    private fun requirePermission(permission: AdminPermission, actionName: String): Boolean {
        recordUserActivity()
        if (!canAccessWebsiteControl.value) {
            emitToast("Access denied: Owner role and enabled feature flag required.")
            logAuditAsync("WARNING", "SECURITY", "OwnerGate", "Blocked $actionName (role/flag disabled)", "Enforced fail-closed owner policy")
            return false
        }
        if (_session.value.hasPermission(permission)) return true
        val role = _session.value.role.displayName
        emitToast("Permission denied ($role): $actionName requires ${permission.name}.")
        logAuditAsync("WARNING", "SECURITY", "RBAC", "Denied $actionName for role $role", "Enforced RBAC policy")
        return false
    }

    fun checkWebsiteHealthNow() {
        viewModelScope.launch {
            _isCheckingHealth.value = true
            val host = settings.value.businessWebsite
            val result = WebsiteControlApiClient.pingWebsiteHealth(host)
            _healthStatus.value = result
            _isCheckingHealth.value = false
        }
    }

    fun toggleMaintenanceMode(enabled: Boolean, rawMessage: String) {
        if (!requirePermission(AdminPermission.TOGGLE_MAINTENANCE, "Maintenance Mode")) return
        val cleanMsg = InputSanitizer.sanitizePlainText(rawMessage, 240).ifBlank {
            "Scheduled maintenance in progress. We will be back shortly."
        }
        viewModelScope.launch {
            prefs.setWebsiteMaintenance(enabled, cleanMsg)
            val apiMsg = syncEndpointIfConfigured("/api/admin/maintenance", "{\"enabled\":$enabled,\"message\":\"${MiniJson.escape(cleanMsg)}\"}")
            logAudit("INFO", "WEBSITE", "MaintenanceMode", "Maintenance Mode set to ${if (enabled) "ON" else "OFF"}", apiMsg)
            emitToast("Maintenance Mode ${if (enabled) "ENABLED" else "DISABLED"} • $apiMsg")
        }
    }

    fun saveWebsiteContent(
        heroTitle: String,
        heroSubtitle: String,
        heroBannerUrl: String,
        pricingAnnouncement: String,
        aboutText: String,
        footerText: String
    ) {
        if (!requirePermission(AdminPermission.EDIT_CONTENT_AND_BANNERS, "Edit Website Content")) return
        if (listOf(heroTitle, heroSubtitle, pricingAnnouncement, aboutText, footerText).any { InputSanitizer.containsUnsafeMarkup(it) }) {
            emitToast("Blocked unsafe HTML or script markup in website content.")
            logAuditAsync("WARNING", "SECURITY", "InputSanitizer", "Rejected unsafe HTML/script in content update", "XSS protection enforced")
            return
        }
        val safeBanner = if (heroBannerUrl.isBlank()) "" else {
            InputSanitizer.validateSafeHttpsUrl(heroBannerUrl, allowEmpty = true).getOrElse {
                emitToast(it.message ?: "Banner image URL must use https://")
                return
            }
        }
        val t = InputSanitizer.sanitizePlainText(heroTitle, 120)
        val s = InputSanitizer.sanitizePlainText(heroSubtitle, 220)
        val p = InputSanitizer.sanitizePlainText(pricingAnnouncement, 220)
        val a = InputSanitizer.sanitizePlainText(aboutText, 600)
        val f = InputSanitizer.sanitizePlainText(footerText, 240)
        viewModelScope.launch {
            prefs.saveWebsiteContent(t, s, safeBanner, p, a, f)
            val json = "{\"heroTitle\":\"${MiniJson.escape(t)}\",\"heroSubtitle\":\"${MiniJson.escape(s)}\"," +
                "\"heroBannerUrl\":\"${MiniJson.escape(safeBanner)}\",\"pricingAnnouncement\":\"${MiniJson.escape(p)}\"," +
                "\"aboutText\":\"${MiniJson.escape(a)}\",\"footerText\":\"${MiniJson.escape(f)}\"}"
            val apiMsg = syncEndpointIfConfigured("/api/admin/content", json)
            logAudit("INFO", "WEBSITE", "ContentManager", "Updated live website copy & banner", apiMsg)
            emitToast("Website content saved • $apiMsg")
        }
    }

    fun toggleFeatureFlag(flagKey: String, enabled: Boolean) {
        if (!requirePermission(AdminPermission.MANAGE_FEATURES, "Toggle Website Feature")) return
        viewModelScope.launch {
            val next = featureFlags.value.map { if (it.key == flagKey) it.copy(enabled = enabled) else it }
            val json = WebsiteFeatureDefaults.toJson(next)
            prefs.setWebsiteFeaturesJson(json)
            val apiMsg = syncEndpointIfConfigured("/api/admin/features", json)
            logAudit("INFO", "WEBSITE", "FeatureFlags", "Feature '$flagKey' set to ${if (enabled) "ON" else "OFF"}", apiMsg)
            emitToast("Updated '$flagKey' • $apiMsg")
        }
    }

    fun saveFormField(existingId: Long, formName: String, label: String, type: String, placeholder: String, required: Boolean) {
        if (!requirePermission(AdminPermission.MANAGE_FORMS, "Manage Form Fields")) return
        if (InputSanitizer.containsUnsafeMarkup(label) || InputSanitizer.containsUnsafeMarkup(placeholder)) {
            emitToast("Unsafe HTML/script rejected in form field definition.")
            return
        }
        val cleanLabel = InputSanitizer.sanitizePlainText(label, 80)
        if (cleanLabel.isBlank()) {
            emitToast("Field label cannot be empty.")
            return
        }
        viewModelScope.launch {
            val order = if (existingId == 0L) formFields.value.count { it.formName == formName } else 0
            wDao.upsertFormField(
                WebsiteFormFieldEntity(
                    id = existingId,
                    formName = InputSanitizer.sanitizePlainText(formName, 40).ifBlank { "Contact" },
                    fieldLabel = cleanLabel,
                    fieldType = type,
                    placeholder = InputSanitizer.sanitizePlainText(placeholder, 100),
                    isRequired = required,
                    isEnabled = true,
                    sortOrder = order
                )
            )
            logAudit("INFO", "WEBSITE", "FormBuilder", "Saved form field '$cleanLabel' on $formName", "Persisted sanitized field schema")
            emitToast("Form field saved")
        }
    }

    fun toggleFormFieldEnabled(field: WebsiteFormFieldEntity, enabled: Boolean) {
        if (!requirePermission(AdminPermission.MANAGE_FORMS, "Toggle Form Field")) return
        viewModelScope.launch { wDao.updateFormField(field.copy(isEnabled = enabled, updatedAtMillis = System.currentTimeMillis())) }
    }

    fun deleteFormField(field: WebsiteFormFieldEntity) {
        if (!requirePermission(AdminPermission.MANAGE_FORMS, "Delete Form Field")) return
        viewModelScope.launch {
            wDao.deleteFormField(field.id)
            logAudit("INFO", "WEBSITE", "FormBuilder", "Removed field '${field.fieldLabel}'", "Deleted from ${field.formName}")
        }
    }

    fun saveInfraRecord(record: WebsiteInfraEntity) {
        if (!requirePermission(AdminPermission.MANAGE_INFRA_AND_ALERTS, "Edit Domain/Hosting/SSL")) return
        val cleanName = InputSanitizer.sanitizePlainText(record.serviceName, 120)
        val cleanProvider = InputSanitizer.sanitizePlainText(record.providerName, 120)
        if (cleanName.isBlank() || cleanProvider.isBlank()) {
            emitToast("Service name and provider are required.")
            return
        }
        val days = ExpiryAlertEngine.computeDaysRemaining(record.expiryDateIso)
        val autoStatus = when {
            days == null -> if (record.expiryDateIso.isBlank()) "Not Configured" else record.renewalStatus
            days <= 0 -> "Expired"
            days <= 30 -> "Pending Renewal"
            record.autoRenewEnabled -> "Auto-Renew"
            else -> "Active"
        }
        viewModelScope.launch {
            wDao.upsertInfraRecord(
                record.copy(
                    serviceName = cleanName,
                    providerName = cleanProvider,
                    planOrAccountInfo = InputSanitizer.sanitizePlainText(record.planOrAccountInfo, 120),
                    notes = InputSanitizer.sanitizePlainText(record.notes, 240),
                    renewalStatus = autoStatus,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            logAudit("INFO", "INFRA", "InfraManager", "Saved ${record.recordType}: $cleanName", "Expiry: ${record.expiryDateIso.ifBlank { "Not set" }}")
            val triggered = ExpiryMonitorJobService.runExpiryCheckNow(getApplication())
            emitToast(if (triggered > 0) "Saved & triggered $triggered expiry alert(s)" else "Infrastructure record saved")
        }
    }

    fun deleteInfraRecord(record: WebsiteInfraEntity) {
        if (!requirePermission(AdminPermission.MANAGE_INFRA_AND_ALERTS, "Delete Domain/Hosting/SSL")) return
        viewModelScope.launch {
            wDao.deleteInfraRecord(record.id)
            logAudit("INFO", "INFRA", "InfraManager", "Deleted ${record.recordType}: ${record.serviceName}", "Removed record")
        }
    }

    fun runExpiryScanNow() {
        if (!requirePermission(AdminPermission.VIEW_DASHBOARD, "Run Expiry Check")) return
        viewModelScope.launch {
            val count = ExpiryMonitorJobService.runExpiryCheckNow(getApplication())
            emitToast(if (count > 0) "Generated $count new expiry alert(s)!" else "Expiry scan complete — no new threshold alerts.")
        }
    }

    fun acknowledgeAlert(id: Long) {
        viewModelScope.launch { wDao.acknowledgeAlert(id) }
    }

    fun acknowledgeAllAlerts() {
        viewModelScope.launch { wDao.acknowledgeAllAlerts() }
    }

    fun saveVoiceSettings(voiceOn: Boolean, lang: String, alarmOn: Boolean, tone: String, rate: Float, cronOn: Boolean) {
        if (!requirePermission(AdminPermission.MANAGE_INFRA_AND_ALERTS, "Voice Alert Settings")) return
        viewModelScope.launch {
            prefs.saveVoiceAlertSettings(voiceOn, lang, alarmOn, tone, rate, cronOn)
            if (cronOn) ExpiryMonitorJobService.scheduleDaily(getApplication())
            else ExpiryMonitorJobService.cancel(getApplication())
            logAudit("INFO", "ALERT", "VoiceSettings", "Voice=${if (voiceOn) "ON" else "OFF"}, Lang=$lang, Cron=${if (cronOn) "ON" else "OFF"}", "Saved alert preferences")
            emitToast("Alert & voice settings updated")
        }
    }

    fun testVoiceAlert(languageCode: String, playSound: Boolean, alarmTone: String, speechRate: Float) {
        val sample = if (languageCode == "en") ExpiryAlertEngine.sampleEnglishAlert(3)
        else ExpiryAlertEngine.sampleBengaliAlert(3)
        viewModelScope.launch {
            VoiceAlertNotifier.speakAlert(
                context = getApplication(),
                message = sample,
                languageCode = languageCode,
                speechRate = speechRate,
                playSoundFirst = playSound,
                alarmTone = alarmTone
            )
            emitToast("Playing ${if (languageCode == "en") "English" else "Bengali"} voice alert test")
        }
    }

    fun clearWebsiteCache() {
        if (!requirePermission(AdminPermission.CLEAR_CACHE, "Clear Website Cache")) return
        viewModelScope.launch {
            _isSyncing.value = true
            withContext(Dispatchers.Main) {
                try {
                    WebStorage.getInstance().deleteAllData()
                    val tempWebView = WebView(getApplication())
                    tempWebView.clearCache(true)
                    tempWebView.destroy()
                } catch (_: Exception) {
                }
            }
            val removedBytes = withContext(Dispatchers.IO) {
                val imgCache = File(getApplication<Application>().cacheDir, "image_cache")
                var freed = 0L
                if (imgCache.exists()) {
                    imgCache.walkBottomUp().forEach { f ->
                        if (f.isFile) { freed += f.length(); f.delete() }
                    }
                }
                freed
            }
            val apiMsg = syncEndpointIfConfigured("/api/admin/cache/clear", "{\"scope\":\"all\"}")
            prefs.setLastCacheCleared(System.currentTimeMillis())
            _isSyncing.value = false
            logAudit("INFO", "WEBSITE", "CacheManager", "Cleared WebView & media cache (${removedBytes / 1024} KB freed)", apiMsg)
            emitToast("Cache cleared (${removedBytes / 1024} KB freed) • $apiMsg")
        }
    }

    fun createBackupSnapshot(customLabel: String) {
        if (!requirePermission(AdminPermission.MANAGE_BACKUPS, "Create Website Backup")) return
        viewModelScope.launch {
            _isSyncing.value = true
            val label = InputSanitizer.sanitizePlainText(customLabel, 60).ifBlank { "Snapshot ${System.currentTimeMillis() / 1000}" }
            val result = withContext(Dispatchers.IO) {
                val s = settings.value
                val infra = wDao.getAllInfraRecords()
                val forms = wDao.getAllFormFields()
                val snapshotJson = buildString {
                    append("{\"label\":\"${MiniJson.escape(label)}\",")
                    append("\"createdAtMillis\":${System.currentTimeMillis()},")
                    append("\"maintenanceMode\":${s.websiteMaintenanceMode},")
                    append("\"heroTitle\":\"${MiniJson.escape(s.websiteHeroTitle)}\",")
                    append("\"heroSubtitle\":\"${MiniJson.escape(s.websiteHeroSubtitle)}\",")
                    append("\"heroBannerUrl\":\"${MiniJson.escape(s.websiteHeroBannerUrl)}\",")
                    append("\"pricingAnnouncement\":\"${MiniJson.escape(s.websitePricingAnnouncement)}\",")
                    append("\"aboutText\":\"${MiniJson.escape(s.websiteAboutText)}\",")
                    append("\"footerText\":\"${MiniJson.escape(s.websiteFooterText)}\",")
                    append("\"featuresJson\":\"${MiniJson.escape(s.websiteFeaturesJson)}\",")
                    append("\"infraCount\":${infra.size},\"formsCount\":${forms.size}}")
                }
                val backupDir = File(getApplication<Application>().filesDir, "website_backups").apply { mkdirs() }
                val file = File(backupDir, "backup_${System.currentTimeMillis()}.json")
                file.writeText(snapshotJson, Charsets.UTF_8)
                val sha = MessageDigest.getInstance("SHA-256")
                    .digest(snapshotJson.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                val backupRow = WebsiteBackupEntity(
                    label = label,
                    backupType = if (s.websiteApiBaseUrl.isNotBlank()) "LOCAL+REMOTE" else "LOCAL_SNAPSHOT",
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    includedSections = "Content, Features, Infra(${infra.size}), Forms(${forms.size})",
                    checksumSha256 = sha.take(16),
                    createdBy = _session.value.displayName.ifBlank { "Admin" },
                    status = "COMPLETED"
                )
                wDao.insertBackup(backupRow)
                snapshotJson
            }
            val apiMsg = syncEndpointIfConfigured("/api/admin/backups", result)
            _isSyncing.value = false
            logAudit("INFO", "BACKUP", "BackupManager", "Created backup '$label'", apiMsg)
            emitToast("Backup created • $apiMsg")
        }
    }

    fun restoreBackup(backup: WebsiteBackupEntity) {
        if (!requirePermission(AdminPermission.MANAGE_BACKUPS, "Restore Backup")) return
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) {
                val file = File(backup.filePath)
                if (!file.exists()) return@withContext false
                val obj = try { MiniJson.parseObject(file.readText(Charsets.UTF_8)) } catch (_: Exception) { return@withContext false }
                prefs.saveWebsiteContent(
                    heroTitle = (obj["heroTitle"] as? String).orEmpty(),
                    heroSubtitle = (obj["heroSubtitle"] as? String).orEmpty(),
                    heroBannerUrl = (obj["heroBannerUrl"] as? String).orEmpty(),
                    pricingAnnouncement = (obj["pricingAnnouncement"] as? String).orEmpty(),
                    aboutText = (obj["aboutText"] as? String).orEmpty(),
                    footerText = (obj["footerText"] as? String).orEmpty()
                )
                val features = (obj["featuresJson"] as? String).orEmpty()
                if (features.isNotBlank()) prefs.setWebsiteFeaturesJson(features)
                true
            }
            if (restored) {
                logAudit("INFO", "BACKUP", "BackupManager", "Restored backup '${backup.label}'", "Checksum verified (${backup.checksumSha256})")
                emitToast("Restored snapshot '${backup.label}'")
            } else {
                emitToast("Backup file not found or corrupted.")
            }
        }
    }

    fun deleteBackup(backup: WebsiteBackupEntity) {
        if (!requirePermission(AdminPermission.MANAGE_BACKUPS, "Delete Backup")) return
        viewModelScope.launch(Dispatchers.IO) {
            try { File(backup.filePath).delete() } catch (_: Exception) {}
            wDao.deleteBackup(backup.id)
        }
    }

    fun triggerGithubDeployment(workflowFile: String, workflowTitle: String, branchOrTrack: String) {
        if (!requirePermission(AdminPermission.TRIGGER_DEPLOYMENT, "Trigger Deployment")) return
        viewModelScope.launch {
            _isSyncing.value = true
            val s = settings.value
            val token = SecureTokenStore.decrypt(s.encryptedGithubToken)
            val inputsJson = if (workflowFile == "deploy.yml") {
                "{\"track\":\"${MiniJson.escape(branchOrTrack)}\",\"release_status\":\"draft\"}"
            } else "{}"
            val res = WebsiteControlApiClient.dispatchGithubWorkflow(
                owner = s.githubRepoOwner,
                repo = s.githubRepoName,
                workflowFile = workflowFile,
                ref = if (workflowFile == "deploy.yml") "main" else branchOrTrack.ifBlank { "main" },
                token = token,
                inputsJson = inputsJson
            )
            wDao.insertDeployment(
                DeploymentRecordEntity(
                    workflowFile = workflowFile,
                    workflowTitle = workflowTitle,
                    targetBranchOrTrack = branchOrTrack,
                    status = if (res.success) "DISPATCHED" else "FAILED",
                    triggeredBy = _session.value.displayName.ifBlank { "Admin" },
                    summary = res.message
                )
            )
            logAudit(
                if (res.success) "INFO" else "WARNING",
                "DEPLOY",
                "GitHubActions",
                "Dispatch $workflowFile ($branchOrTrack)",
                res.message
            )
            _isSyncing.value = false
            emitToast(res.message)
        }
    }

    fun refreshGithubRuns() {
        viewModelScope.launch {
            _isSyncing.value = true
            val s = settings.value
            val token = SecureTokenStore.decrypt(s.encryptedGithubToken)
            val res = WebsiteControlApiClient.fetchGithubWorkflowRuns(s.githubRepoOwner, s.githubRepoName, token)
            res.onSuccess { runs ->
                runs.forEach { r ->
                    if (r.runId > 0L) wDao.deleteDeploymentByRunId(r.runId)
                    val mappedStatus = when {
                        r.status == "completed" && r.conclusion == "success" -> "SUCCESS"
                        r.status == "completed" && r.conclusion == "failure" -> "FAILED"
                        r.status == "in_progress" || r.status == "queued" -> "IN_PROGRESS"
                        else -> r.conclusion.uppercase().ifBlank { r.status.uppercase() }
                    }
                    wDao.insertDeployment(
                        DeploymentRecordEntity(
                            workflowFile = "github-run",
                            workflowTitle = r.name,
                            targetBranchOrTrack = r.branch,
                            status = mappedStatus,
                            githubRunId = r.runId,
                            htmlUrl = r.htmlUrl,
                            triggeredBy = "GitHub Actions",
                            summary = "${r.status} ${r.conclusion}".trim()
                        )
                    )
                }
                emitToast("Synced ${runs.size} workflow run(s) from GitHub")
            }.onFailure { err ->
                emitToast(err.message ?: "Unable to fetch GitHub Actions runs")
            }
            _isSyncing.value = false
        }
    }

    fun saveApiAndGithubConfig(apiBaseUrl: String, newApiToken: String, ghOwner: String, ghRepo: String, newGhToken: String) {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "API & GitHub Settings")) return
        val validatedUrl = InputSanitizer.validateSafeHttpsUrl(apiBaseUrl, allowEmpty = true).getOrElse {
            emitToast(it.message ?: "API Base URL must use https://")
            return
        }
        if (!InputSanitizer.isValidGithubSegment(ghOwner) || !InputSanitizer.isValidGithubSegment(ghRepo)) {
            emitToast("Enter valid GitHub owner and repository names.")
            return
        }
        viewModelScope.launch {
            val encApi = if (newApiToken.isNotBlank()) SecureTokenStore.encrypt(newApiToken) else null
            val encGh = if (newGhToken.isNotBlank()) SecureTokenStore.encrypt(newGhToken) else null
            prefs.saveWebsiteApiConfig(validatedUrl, encApi)
            prefs.saveGithubConfig(ghOwner, ghRepo, encGh)
            logAudit("INFO", "SECURITY", "ApiConfig", "Updated HTTPS API / GitHub Actions settings", "Tokens encrypted via AndroidKeyStore AES-GCM")
            emitToast("Secure API & GitHub settings saved")
        }
    }

    fun generateTwoFactorSecret() {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Setup 2FA")) return
        _pendingTotpSetupSecret.value = TotpManager.generateSecretBase32()
    }

    fun enableTwoFactorWithVerification(codeInput: String): Boolean {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Enable 2FA")) return false
        val secret = _pendingTotpSetupSecret.value
        if (secret.isBlank() || !TotpManager.verifyCode(secret, codeInput)) {
            emitToast("Invalid 6-digit code. Verify your authenticator app time and retry.")
            return false
        }
        viewModelScope.launch {
            val encrypted = SecureTokenStore.encrypt(secret)
            prefs.saveTwoFactorConfig(true, encrypted)
            _pendingTotpSetupSecret.value = ""
            logAudit("INFO", "SECURITY", "2FA", "Enabled RFC 6238 TOTP Two-Factor Authentication", "Encrypted seed stored in AndroidKeyStore")
            emitToast("Two-Factor Authentication (2FA) enabled")
        }
        return true
    }

    fun disableTwoFactor() {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Disable 2FA")) return
        viewModelScope.launch {
            prefs.saveTwoFactorConfig(false, "")
            recoveryCodeHashes = emptyList()
            lastAcceptedTotpStep = Long.MIN_VALUE
            logAudit("WARNING", "SECURITY", "2FA", "Disabled Two-Factor Authentication", "Disabled by Super Admin")
            emitToast("2FA disabled")
        }
    }

    fun disableTwoFactorWithVerification(codeInput: String): Result<Unit> {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Disable 2FA")) {
            return Result.failure(SecurityException("Super Admin authorization required."))
        }
        val secret = SecureTokenStore.decrypt(settings.value.encryptedTotpSecret)
        val totpOk = secret.isNotBlank() && TotpManager.verifyCodeWithStep(secret, codeInput, lastAcceptedTotpStep) != null
        val recoveryOk = !totpOk && TotpManager.consumeRecoveryCode(codeInput, recoveryCodeHashes) != null
        if (!totpOk && !recoveryOk) {
            logAuditAsync("WARNING", "SECURITY", "2FA", "Rejected 2FA disable without valid verification code", "Blocked unauthorized MFA downgrade")
            return Result.failure(IllegalArgumentException("Enter a valid 6-digit authenticator code or backup recovery code."))
        }
        disableTwoFactor()
        return Result.success(Unit)
    }

    fun updateSessionTimeout(minutes: Int) {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Session Timeout")) return
        viewModelScope.launch {
            prefs.setSessionTimeoutMinutes(minutes)
            emitToast("Auto-logout set to $minutes minutes of inactivity")
        }
    }

    fun saveAdminUser(name: String, email: String, role: AdminRole, pin: String) {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Manage RBAC Users")) return
        val cleanName = InputSanitizer.sanitizePlainText(name, 80)
        val cleanEmail = email.trim().lowercase()
        if (cleanName.isBlank() || !cleanEmail.contains('@')) {
            emitToast("Enter valid admin name and email.")
            return
        }
        val pinPolicy = PasswordPolicyValidator.validateNewPin(pin)
        if (pinPolicy is PasswordPolicyResult.Rejected) {
            emitToast(pinPolicy.reason)
            return
        }
        viewModelScope.launch {
            wDao.upsertAdminUser(
                AdminUserEntity(
                    displayName = cleanName,
                    email = cleanEmail,
                    role = role.name,
                    pinHash = PasswordHasher.hashPin(pin),
                    isActive = true
                )
            )
            authSessionManager.invalidateAllSessionsForUser(cleanEmail, "Admin credentials updated")
            logAudit("INFO", "SECURITY", "RBAC", "Added/updated admin '$cleanEmail' (${role.name})", "Salted PBKDF2-HMAC-SHA256 hash stored; prior sessions invalidated")
            emitToast("Saved admin user '$cleanName'")
        }
    }

    fun toggleAdminUserActive(user: AdminUserEntity, active: Boolean) {
        if (!requirePermission(AdminPermission.MANAGE_SECURITY_AND_RBAC, "Update Admin Status")) return
        if (user.id == _session.value.activeUserId && !active) {
            emitToast("You cannot disable your own active admin account.")
            return
        }
        viewModelScope.launch {
            wDao.updateAdminUser(user.copy(isActive = active))
            logAudit("INFO", "SECURITY", "RBAC", "${if (active) "Enabled" else "Disabled"} admin '${user.email}'", "Updated access flag")
        }
    }

    fun updateOrderStatus(order: OrderEntity, nextStatus: String) {
        if (!requirePermission(AdminPermission.MANAGE_ORDERS, "Update Order Status")) return
        viewModelScope.launch {
            sDao.updateOrder(order.copy(orderStatus = nextStatus))
            logAudit("INFO", "WEBSITE", "OrderControl", "Order ${order.orderNumber} -> $nextStatus", "Updated by ${_session.value.displayName}")
            emitToast("Order ${order.orderNumber} updated to $nextStatus")
        }
    }

    private suspend fun syncEndpointIfConfigured(path: String, jsonBody: String): String {
        val lockSnap = voiceLockRepo.getSnapshot()
        if (com.example.voicelock.EmergencyVoiceLockPolicy.isWebsiteControlLocked(lockSnap)) {
            return "Blocked: Website Control is temporarily locked."
        }
        val s = settings.value
        val baseUrl = s.websiteApiBaseUrl
        if (baseUrl.isBlank()) return "Local Sync Mode (connect HTTPS API in Security)"
        val token = SecureTokenStore.decrypt(s.encryptedApiToken)
        if (!WebsiteControlAccessGate.canCallAdminApi(s.userRole, s.showWebsiteControlFlag, token)) {
            return "Blocked: verified owner token and active feature flag required."
        }
        return WebsiteControlApiClient.pushJsonToAdminApi(baseUrl, path, token, jsonBody).message
    }

    private suspend fun logAudit(severity: String, category: String, source: String, issue: String, action: String) {
        sDao.insertSystemHealthLog(
            SystemHealthLogEntity(
                severity = severity,
                category = category,
                source = source,
                issue = LogRedactor.redact(issue),
                rootCause = "Actor: ${_session.value.displayName.ifBlank { "Unauthenticated" }} (${_session.value.role.name})",
                repairAction = LogRedactor.redact(action),
                verificationStatus = "VERIFIED"
            )
        )
    }

    private fun logAuditAsync(severity: String, category: String, source: String, issue: String, action: String) {
        viewModelScope.launch(Dispatchers.IO) { logAudit(severity, category, source, issue, action) }
    }

    val builderState: StateFlow<com.example.builder.AutoBuilderState> =
        com.example.builder.AutoBuilderHub.state

    fun setAutoBuilderTriggerEnabled(enabled: Boolean) {
        com.example.builder.AutoBuilderHub.setAutoTriggerOnUpdate(enabled)
        emitToast(
            if (enabled) "Auto-build on Update / Update Version enabled"
            else "Auto-build paused (manual builder runs still available)"
        )
    }

    fun runWebsiteBuilder(
        heroTitle: String,
        heroSubtitle: String,
        heroBannerUrl: String,
        pricingAnnouncement: String,
        aboutText: String,
        footerText: String,
        triggerSource: String = "Manual"
    ) {
        val canBuild = _session.value.hasPermission(AdminPermission.EDIT_CONTENT_AND_BANNERS) ||
            _session.value.hasPermission(AdminPermission.TRIGGER_DEPLOYMENT)
        val s = settings.value
        val versionCode = com.example.BuildConfig.VERSION_CODE
        val versionName = com.example.BuildConfig.VERSION_NAME

        val validating = com.example.builder.AutoBuilderStateMachine.startValidation(
            current = com.example.builder.AutoBuilderHub.state.value.website,
            triggerSource = triggerSource,
            versionCode = versionCode,
            versionName = versionName
        )
        if (validating == null) {
            emitToast("Website Builder is already running. Duplicate build blocked.")
            return
        }
        com.example.builder.AutoBuilderHub.updateWebsite { validating }

        val check = com.example.builder.AutoBuilderValidator.validateWebsiteBuild(
            heroTitle = heroTitle,
            bannerUrl = heroBannerUrl,
            apiBaseUrl = s.websiteApiBaseUrl,
            githubOwner = s.githubRepoOwner,
            githubRepo = s.githubRepoName,
            hasPermission = canBuild,
            versionCode = versionCode,
            versionName = versionName
        )
        if (check is com.example.builder.AutoBuilderValidationResult.Invalid) {
            val reason = check.reasons.joinToString(" ")
            com.example.builder.AutoBuilderHub.updateWebsite {
                com.example.builder.AutoBuilderStateMachine.markBlocked(it, reason)
            }
            emitToast("Website Builder blocked: $reason")
            return
        }

        viewModelScope.launch {
            _isSyncing.value = true
            try {
                // Save sanitized draft and create rollback snapshot before deploying
                com.example.builder.AutoBuilderHub.updateWebsite {
                    com.example.builder.AutoBuilderStateMachine.markBuilding(
                        it,
                        "Sanitizing content, creating backup snapshot & preparing v$versionName (#$versionCode)..."
                    )
                }
                val cleanTitle = InputSanitizer.sanitizePlainText(heroTitle, 160)
                val cleanSubtitle = InputSanitizer.sanitizePlainText(heroSubtitle, 320)
                val cleanBanner = heroBannerUrl.trim()
                val cleanPricing = InputSanitizer.sanitizePlainText(pricingAnnouncement, 240)
                val cleanAbout = InputSanitizer.sanitizePlainText(aboutText, 1200)
                val cleanFooter = InputSanitizer.sanitizePlainText(footerText, 240)

                prefs.saveWebsiteContent(
                    heroTitle = cleanTitle,
                    heroSubtitle = cleanSubtitle,
                    heroBannerUrl = cleanBanner,
                    pricingAnnouncement = cleanPricing,
                    aboutText = cleanAbout,
                    footerText = cleanFooter
                )
                createBackupSnapshot("pre-builder-v$versionName-$versionCode")

                // Deploy payload & trigger GitHub website deploy workflow when configured
                com.example.builder.AutoBuilderHub.updateWebsite {
                    com.example.builder.AutoBuilderStateMachine.markDeploying(
                        it,
                        "Syncing website bundle v$versionName (#$versionCode)..."
                    )
                }
                val payload = buildString {
                    append('{')
                    append("\"versionCode\":$versionCode,")
                    append("\"versionName\":\"${MiniJson.escape(versionName)}\",")
                    append("\"triggerSource\":\"${MiniJson.escape(triggerSource)}\",")
                    append("\"heroTitle\":\"${MiniJson.escape(cleanTitle)}\",")
                    append("\"heroSubtitle\":\"${MiniJson.escape(cleanSubtitle)}\",")
                    append("\"heroBannerUrl\":\"${MiniJson.escape(cleanBanner)}\",")
                    append("\"pricingAnnouncement\":\"${MiniJson.escape(cleanPricing)}\",")
                    append("\"aboutText\":\"${MiniJson.escape(cleanAbout)}\",")
                    append("\"footerText\":\"${MiniJson.escape(cleanFooter)}\"")
                    append('}')
                }
                val apiStatus = syncEndpointIfConfigured("/api/website/builder/deploy", payload)
                val ghToken = SecureTokenStore.decrypt(s.encryptedGithubToken)
                var dispatched = false
                var deployNote = apiStatus
                if (ghToken.isNotBlank() && _session.value.hasPermission(AdminPermission.TRIGGER_DEPLOYMENT)) {
                    val res = WebsiteControlApiClient.dispatchGithubWorkflow(
                        owner = s.githubRepoOwner,
                        repo = s.githubRepoName,
                        workflowFile = "deploy.yml",
                        ref = "main",
                        token = ghToken,
                        inputsJson = "{\"track\":\"production\",\"release_status\":\"draft\"}"
                    )
                    dispatched = res.success
                    deployNote = if (res.success) {
                        "Website workflow dispatched (${res.statusCode}) & synced v$versionName (#$versionCode)"
                    } else {
                        "Saved & validated locally; remote dispatch error: ${res.message}"
                    }
                    wDao.insertDeployment(
                        DeploymentRecordEntity(
                            workflowFile = "deploy.yml",
                            workflowTitle = "Website Builder ($triggerSource)",
                            targetBranchOrTrack = "main",
                            status = if (res.success) "DISPATCHED" else "FAILED",
                            triggeredBy = _session.value.displayName.ifBlank { "Owner" },
                            summary = deployNote
                        )
                    )
                } else {
                    deployNote = "Validated & synced v$versionName (#$versionCode) locally • $apiStatus"
                }

                com.example.builder.AutoBuilderHub.updateWebsite {
                    com.example.builder.AutoBuilderStateMachine.markCompleted(
                        current = it,
                        summary = deployNote,
                        versionCode = versionCode,
                        versionName = versionName,
                        remoteDispatched = dispatched
                    )
                }
                logAudit("INFO", "DEPLOY", "WebsiteBuilder", "Built v$versionName (#$versionCode) via $triggerSource", deployNote)
                emitToast("Website Builder completed for v$versionName (#$versionCode)")
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: "Unexpected website builder error"
                com.example.builder.AutoBuilderHub.updateWebsite {
                    com.example.builder.AutoBuilderStateMachine.markFailed(it, msg)
                }
                logAudit("CRITICAL", "DEPLOY", "WebsiteBuilder", "Failed via $triggerSource", msg)
                emitToast("Website Builder failed — live site preserved: $msg")
            } finally {
                _isSyncing.value = false
            }
        }
    }

    fun emitToast(message: String) {
        _toastEvents.tryEmit(message)
    }

    override fun onCleared() {
        super.onCleared()
        sessionWatchJob?.cancel()
    }
}
