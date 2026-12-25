package com.example.emergency

import android.app.Application
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.AppPreferences
import com.example.data.local.UserSettingsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class EmergencyUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val biometricUnlockedInProcess: Boolean = false,
    val pendingForgotPasswordSuccess: String? = null,
    val photoVerificationWarning: String? = null,
    val photoReplacementStepUpVerified: Boolean = false
)

class EmergencyServiceViewModel(application: Application) : AndroidViewModel(application) {
    private val store = EmergencyServiceStore(application)
    private val prefs = AppPreferences(application)

    private val currentDeviceId: String by lazy {
        try {
            Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    val appSettings: StateFlow<UserSettingsState> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettingsState())

    val persistedState: StateFlow<EmergencyPersistedState> = store.stateFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EmergencyPersistedState())

    private val _uiState = MutableStateFlow(EmergencyUiState())
    val uiState: StateFlow<EmergencyUiState> = _uiState.asStateFlow()

    val effectiveSession: StateFlow<EmergencySession> = combine(persistedState, uiState) { persisted, ui ->
        val raw = persisted.session
        val unlocked = raw.lockedByBiometric && ui.biometricUnlockedInProcess
        if (unlocked) raw.copy(lockedByBiometric = false) else raw
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EmergencySession())

    private var photoReplacementStepUpToken: String = ""

    val operatingMode: StateFlow<EmergencyOperatingMode> = effectiveSession
        .map { it.resolveOperatingMode() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EmergencyOperatingMode.PUBLIC_DUPLICATE)

    fun clearBannerMessages() {
        _uiState.update {
            it.copy(
                statusMessage = null,
                errorMessage = null,
                pendingForgotPasswordSuccess = null,
                photoVerificationWarning = null
            )
        }
    }

    fun authenticate(
        businessName: String,
        email: String,
        password: String,
        isSignUp: Boolean
    ) {
        when (val check = EmergencyAuthValidator.validateAuthForm(businessName, email, password, isSignUp)) {
            is EmergencyValidationResult.Invalid -> {
                _uiState.update { it.copy(errorMessage = check.message, statusMessage = null) }
                return
            }
            EmergencyValidationResult.Valid -> Unit
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val result = EmergencyServiceApiClient.authenticate(
                baseUrl = baseUrl,
                isSignUp = isSignUp,
                businessName = businessName,
                email = email,
                password = password,
                deviceId = currentDeviceId
            )
            if (result.success && result.data != null) {
                store.saveAuthenticatedSession(result.data)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        biometricUnlockedInProcess = true,
                        statusMessage = result.message,
                        errorMessage = null
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = result.message.ifBlank { "Authentication failed." }
                    )
                }
            }
        }
    }

    fun requestPasswordReset(email: String) {
        when (val check = EmergencyAuthValidator.validateEmailOnly(email)) {
            is EmergencyValidationResult.Invalid -> {
                _uiState.update { it.copy(errorMessage = check.message, pendingForgotPasswordSuccess = null) }
                return
            }
            EmergencyValidationResult.Valid -> Unit
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, pendingForgotPasswordSuccess = null) }
            val res = EmergencyServiceApiClient.requestPasswordReset(baseUrl, email)
            _uiState.update {
                if (res.success) {
                    it.copy(isBusy = false, pendingForgotPasswordSuccess = res.message, statusMessage = res.message)
                } else {
                    it.copy(isBusy = false, errorMessage = res.message)
                }
            }
        }
    }

    fun onBiometricUnlockSucceeded() {
        val current = persistedState.value.session
        if (!EmergencySecurityPolicy.canAttemptBiometricUnlock(
                biometricEnabled = persistedState.value.biometricEnabled,
                hasStoredEncryptedToken = current.accessToken.isNotBlank(),
                tokenRevoked = current.tokenRevoked,
                expiresAtEpochMs = current.expiresAtEpochMs
            )
        ) {
            _uiState.update {
                it.copy(errorMessage = "Saved session expired or revoked. Please sign in with your password.")
            }
            return
        }
        // Unlock local session ONLY, then immediately re-verify role/permissions with the backend API.
        _uiState.update {
            it.copy(
                biometricUnlockedInProcess = true,
                statusMessage = "Session unlocked. Verifying permissions with backend...",
                errorMessage = null
            )
        }
        reverifyRoleWithServer()
    }

    fun reverifyRoleWithServer() {
        val session = persistedState.value.session
        val baseUrl = appSettings.value.websiteApiBaseUrl
        if (!session.isAuthenticated || session.isExpired()) {
            _uiState.update { it.copy(errorMessage = "Session expired. Please sign in again.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val res = EmergencyServiceApiClient.verifyOwnerWithServer(baseUrl, session.accessToken)
            if (res.success && res.data != null) {
                store.updateVerifiedRoleAndPermissions(
                    role = res.data.role,
                    permissions = res.data.permissions,
                    businessName = res.data.businessName,
                    profilePhotoUrl = res.data.profilePhotoUrl,
                    verifiedAtEpochMs = res.data.verifiedAtEpochMs,
                    photoVerifiedAtEpochMs = res.data.photoVerifiedAtEpochMs.takeIf { it > 0L }
                )
                _uiState.update { it.copy(isBusy = false, statusMessage = res.message) }
            } else if (res.statusCode == 401 || res.statusCode == 403) {
                // Token rejected/revoked server-side -> fail closed immediately.
                store.revokeAndClearSession()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        biometricUnlockedInProcess = false,
                        errorMessage = res.message
                    )
                }
            } else {
                // Network error: do NOT escalate privileges; keep server-verified role strictly bounded.
                _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun setBiometricUnlockEnabled(enabled: Boolean) {
        val session = effectiveSession.value
        if (enabled && (!session.isActiveSession())) {
            _uiState.update { it.copy(errorMessage = "Sign in first to enable biometric session unlock.") }
            return
        }
        viewModelScope.launch {
            store.setBiometricEnabled(enabled)
            _uiState.update {
                it.copy(
                    statusMessage = if (enabled) {
                        "Fingerprint unlock enabled for this local session only. Owner rights remain server-verified."
                    } else {
                        "Fingerprint unlock disabled."
                    },
                    errorMessage = null
                )
            }
        }
    }

    fun uploadProfilePhoto(uri: Uri) {
        val session = effectiveSession.value
        if (!session.isActiveSession()) {
            _uiState.update { it.copy(errorMessage = "Sign in before uploading a profile photo.") }
            return
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val app = getApplication<Application>()
            val mimeAndBytes = withContext(Dispatchers.IO) {
                try {
                    val mime = app.contentResolver.getType(uri) ?: "image/jpeg"
                    val bytes = app.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes()
                    }
                    if (bytes != null) mime to bytes else null
                } catch (_: Exception) {
                    null
                }
            }
            if (mimeAndBytes == null) {
                _uiState.update { it.copy(isBusy = false, errorMessage = "Unable to read the selected image.") }
                return@launch
            }
            val (mime, bytes) = mimeAndBytes
            val res = EmergencyServiceApiClient.uploadProfilePhoto(
                baseUrl = baseUrl,
                bearerToken = session.accessToken,
                accountKey = session.accountKey,
                mimeType = mime,
                bytes = bytes
            )
            if (res.success && !res.data.isNullOrBlank()) {
                store.saveAccountPhotoUrl(session.email, res.data)
                _uiState.update { it.copy(isBusy = false, statusMessage = res.message) }
            } else {
                _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun verifyOwnerPhoto(uri: Uri) {
        val session = effectiveSession.value
        if (!session.isVerifiedOwner()) {
            _uiState.update {
                it.copy(errorMessage = "Owner photograph verification requires a server-verified Owner session.")
            }
            return
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val app = getApplication<Application>()
            val mimeAndBytes = withContext(Dispatchers.IO) {
                try {
                    val mime = app.contentResolver.getType(uri) ?: "image/jpeg"
                    val bytes = app.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes()
                    }
                    if (bytes != null) mime to bytes else null
                } catch (_: Exception) {
                    null
                }
            }
            if (mimeAndBytes == null) {
                _uiState.update { it.copy(isBusy = false, errorMessage = "Unable to read the selected photograph.") }
                return@launch
            }
            val (mime, bytes) = mimeAndBytes
            val res = EmergencyServiceApiClient.verifyOwnerPhotoIdentity(
                baseUrl = baseUrl,
                bearerToken = session.accessToken,
                accountKey = session.accountKey,
                mimeType = mime,
                bytes = bytes
            )
            if (res.success && !res.data.isNullOrBlank()) {
                store.recordOwnerPhotoVerified(session.email, res.data, System.currentTimeMillis())
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = res.message,
                        photoVerificationWarning = null
                    )
                }
            } else {
                // Fail closed: keep the system in Duplicate Mode (Public Mode) and display security warning.
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = res.message,
                        photoVerificationWarning = "Owner facial verification failed or reference photo (${EmergencySecurityPolicy.OWNER_REFERENCE_IMAGE_NAME}) is unavailable. Staying in Duplicate Mode (Public Mode) with private controls hidden. Please verify again."
                    )
                }
            }
        }
    }

    fun verifyOwnerPinOrOtpForPhotoReplace(pinOrOtp: String) {
        val session = effectiveSession.value
        if (!session.isFullyVerifiedOwner()) {
            _uiState.update {
                it.copy(errorMessage = "Owner Mode must be active before replacing the registered reference photo.")
            }
            return
        }
        when (val check = EmergencyAuthValidator.validatePinOrOtp(pinOrOtp)) {
            is EmergencyValidationResult.Invalid -> {
                _uiState.update { it.copy(errorMessage = check.message, photoReplacementStepUpVerified = false) }
                return
            }
            EmergencyValidationResult.Valid -> Unit
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val res = EmergencyServiceApiClient.verifyOwnerPinOrOtp(
                baseUrl = baseUrl,
                bearerToken = session.accessToken,
                pinOrOtp = pinOrOtp
            )
            if (res.success && !res.data.isNullOrBlank()) {
                photoReplacementStepUpToken = res.data
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        photoReplacementStepUpVerified = true,
                        statusMessage = res.message
                    )
                }
            } else {
                photoReplacementStepUpToken = ""
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        photoReplacementStepUpVerified = false,
                        errorMessage = res.message
                    )
                }
            }
        }
    }

    fun replaceOwnerReferencePhoto(uri: Uri, notes: String, verificationMethod: String) {
        val session = effectiveSession.value
        if (!session.isFullyVerifiedOwner()) {
            _uiState.update {
                it.copy(errorMessage = "Owner Mode must be active to replace the reference photograph.")
            }
            return
        }
        val stepUp = photoReplacementStepUpToken
        if (stepUp.isBlank()) {
            _uiState.update {
                it.copy(errorMessage = "Complete PIN or OTP verification before uploading a new reference photograph.")
            }
            return
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        val previousUrl = persistedState.value.referencePhotoUrl.ifBlank { session.profilePhotoUrl }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val app = getApplication<Application>()
            val mimeAndBytes = withContext(Dispatchers.IO) {
                try {
                    val mime = app.contentResolver.getType(uri) ?: "image/jpeg"
                    val bytes = app.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes()
                    }
                    if (bytes != null) mime to bytes else null
                } catch (_: Exception) {
                    null
                }
            }
            if (mimeAndBytes == null) {
                _uiState.update { it.copy(isBusy = false, errorMessage = "Unable to read the selected reference photograph.") }
                return@launch
            }
            val (mime, bytes) = mimeAndBytes
            val res = EmergencyServiceApiClient.replaceOwnerReferencePhoto(
                baseUrl = baseUrl,
                bearerToken = session.accessToken,
                stepUpToken = stepUp,
                accountKey = session.accountKey,
                previousPhotoUrl = previousUrl,
                mimeType = mime,
                bytes = bytes,
                verificationMethod = verificationMethod,
                notes = notes
            )
            // Always clear short-lived step-up token after a replacement attempt.
            photoReplacementStepUpToken = ""
            if (res.success && res.data != null) {
                store.replaceOwnerReferencePhotoWithAudit(res.data, session.email)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        photoReplacementStepUpVerified = false,
                        photoVerificationWarning = null,
                        statusMessage = res.message
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        photoReplacementStepUpVerified = false,
                        errorMessage = res.message
                    )
                }
            }
        }
    }

    fun synchronizeModes() {
        val session = effectiveSession.value
        val mode = session.resolveOperatingMode()
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val res = EmergencyServiceApiClient.syncOperatingModes(
                baseUrl = baseUrl,
                bearerToken = session.accessToken,
                operatingMode = mode,
                immutableDomain = session.immutableDomain
            )
            if (res.success && res.data != null) {
                store.recordModeSyncStatus(res.data)
                _uiState.update { it.copy(isBusy = false, statusMessage = res.message) }
            } else {
                val fallbackStatus = ModeSyncStatus(
                    lastSyncedAtEpochMs = System.currentTimeMillis(),
                    ownerLayerProtected = true,
                    publicLayerSynced = false,
                    statusText = "Local mode active (${mode.displayLabel}) • Backend sync pending"
                )
                store.recordModeSyncStatus(fallbackStatus)
                _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun recordOwnerBiometricVerified() {
        val session = effectiveSession.value
        if (!session.isVerifiedOwner()) {
            _uiState.update {
                it.copy(errorMessage = "Biometric verification alone cannot grant Owner access. Sign in as a server-verified Owner first.")
            }
            return
        }
        viewModelScope.launch {
            store.recordOwnerBiometricVerified(System.currentTimeMillis())
            _uiState.update {
                it.copy(
                    statusMessage = "Biometric verification confirmed. Re-checking Owner authorization with server...",
                    errorMessage = null
                )
            }
            reverifyRoleWithServer()
        }
    }

    fun updateBusinessNameAndSyncWebsite(newBusinessName: String) {
        val session = effectiveSession.value
        if (!session.hasFullOwnerPermission(EmergencyOwnerPermission.MANAGE_WEBSITE_UPDATES)) {
            _uiState.update {
                it.copy(errorMessage = "Complete Email/Password, Owner Photograph, and Biometric verification before syncing website controls.")
            }
            return
        }
        val cleanName = newBusinessName.trim()
        if (cleanName.length < 2) {
            _uiState.update { it.copy(errorMessage = "Business Name must be at least 2 characters.") }
            return
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val sync = EmergencyServiceApiClient.syncBusinessToWebsite(
                baseUrl = baseUrl,
                bearerToken = session.accessToken,
                businessName = cleanName,
                ownerEmail = session.email,
                immutableDomain = session.immutableDomain,
                profilePhotoUrl = session.profilePhotoUrl
            )
            if (sync.success) {
                store.updateBusinessName(cleanName)
                store.recordWebsiteSync("Synced (${session.immutableDomain})", System.currentTimeMillis())
                _uiState.update { it.copy(isBusy = false, statusMessage = sync.message) }
            } else {
                store.recordWebsiteSync("Failed: ${sync.message}", System.currentTimeMillis())
                _uiState.update { it.copy(isBusy = false, errorMessage = sync.message) }
            }
        }
    }

    fun transferOwnership(newOwnerEmail: String, confirmText: String, notes: String) {
        val session = effectiveSession.value
        if (!session.hasFullOwnerPermission(EmergencyOwnerPermission.TRANSFER_OWNERSHIP)) {
            _uiState.update {
                it.copy(errorMessage = "Full multi-factor Owner verification (Email/Password, Photo, and Biometric) is required for ownership transfer.")
            }
            return
        }
        when (val check = EmergencyAuthValidator.validateOwnershipTransfer(session.email, newOwnerEmail, confirmText)) {
            is EmergencyValidationResult.Invalid -> {
                _uiState.update { it.copy(errorMessage = check.message, statusMessage = null) }
                return
            }
            EmergencyValidationResult.Valid -> Unit
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val res = EmergencyServiceApiClient.transferOwnership(
                baseUrl = baseUrl,
                bearerToken = session.accessToken,
                previousOwnerEmail = session.email,
                newOwnerEmail = newOwnerEmail,
                immutableDomain = session.immutableDomain,
                notes = notes
            )
            if (res.success && res.data != null) {
                store.appendTransferRecord(res.data)
                store.recordWebsiteSync("Transferred to ${res.data.newOwnerEmail} (${res.data.immutableDomain} preserved)", System.currentTimeMillis())
                // Immediately revoke previous owner's local tokens & active session!
                store.revokeAndClearSession()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        biometricUnlockedInProcess = false,
                        statusMessage = "Ownership transferred to ${res.data.newOwnerEmail}. Domain preserved & previous owner tokens revoked."
                    )
                }
            } else {
                _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun saveCloudBackup() {
        val session = effectiveSession.value
        if (!session.isActiveSession()) {
            _uiState.update { it.copy(errorMessage = "Sign in before backing up your account.") }
            return
        }
        val snapshot = EmergencyBackupSnapshot(
            backupId = "BKP-${UUID.randomUUID().toString().take(8).uppercase()}",
            accountKey = session.accountKey,
            businessName = session.businessName,
            email = session.email,
            profilePhotoUrl = session.profilePhotoUrl,
            roleCode = session.role.serverCode,
            permissionsCsv = session.permissions.joinToString(",") { it.code },
            immutableDomain = session.immutableDomain,
            appVersionName = BuildConfig.VERSION_NAME,
            buildNumber = BuildConfig.BUILD_NUMBER,
            createdAtEpochMs = System.currentTimeMillis(),
            status = "PENDING_UPLOAD"
        )
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val res = EmergencyServiceApiClient.saveCloudBackup(baseUrl, session.accessToken, snapshot)
            if (res.success && res.data != null) {
                store.appendBackupSnapshot(res.data)
                _uiState.update { it.copy(isBusy = false, statusMessage = res.message) }
            } else {
                _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun restoreCloudBackup() {
        val session = effectiveSession.value
        if (!session.isActiveSession()) {
            _uiState.update { it.copy(errorMessage = "Sign in with your existing credentials to recover cloud data.") }
            return
        }
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val res = EmergencyServiceApiClient.restoreCloudBackup(baseUrl, session.accessToken)
            if (res.success && res.data != null) {
                val restoredRole = EmergencyAccountRole.fromServerCode(res.data.roleCode)
                val restoredPerms = EmergencySecurityPolicy.extractPermissionsForVerifiedRole(
                    restoredRole,
                    res.data.permissionsCsv.split(',').filter { it.isNotBlank() }
                )
                store.updateVerifiedRoleAndPermissions(
                    role = restoredRole,
                    permissions = restoredPerms,
                    businessName = res.data.businessName,
                    profilePhotoUrl = res.data.profilePhotoUrl,
                    verifiedAtEpochMs = System.currentTimeMillis()
                )
                store.appendBackupSnapshot(res.data)
                _uiState.update { it.copy(isBusy = false, statusMessage = res.message) }
            } else {
                _uiState.update { it.copy(isBusy = false, errorMessage = res.message) }
            }
        }
    }

    fun logoutAndRevokeToken() {
        val session = persistedState.value.session
        val baseUrl = appSettings.value.websiteApiBaseUrl
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            if (session.accessToken.isNotBlank() && baseUrl.isNotBlank()) {
                EmergencyServiceApiClient.revokeSessionOnServer(baseUrl, session.accessToken)
            }
            store.revokeAndClearSession()
            photoReplacementStepUpToken = ""
            _uiState.update {
                it.copy(
                    isBusy = false,
                    biometricUnlockedInProcess = false,
                    photoReplacementStepUpVerified = false,
                    photoVerificationWarning = null,
                    statusMessage = "Signed out, session token revoked, and switched to Duplicate Mode (Public Mode)."
                )
            }
        }
    }
}
