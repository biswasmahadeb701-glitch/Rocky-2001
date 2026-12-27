package com.example.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.emergency.*
import com.example.ui.theme.*
import com.example.util.DeviceActions
import com.example.voicelock.EmergencyVoiceLockOwnerPanel
import com.example.voicelock.EmergencyVoiceLockPolicy
import com.example.website.InputSanitizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmergencyServiceScreen(
    onBack: () -> Unit,
    onOpenWebsiteControl: () -> Unit = {},
    onOpenCommerceControl: () -> Unit = {},
    builderState: com.example.builder.AutoBuilderState = com.example.builder.AutoBuilderHub.state.value,
    onToggleAutoBuilder: (Boolean) -> Unit = { com.example.builder.AutoBuilderHub.setAutoTriggerOnUpdate(it) },
    onRunApplicationBuilder: () -> Unit = {},
    onRunUpdateVersionSync: () -> Unit = {},
    emergencyVm: EmergencyServiceViewModel = viewModel()
) {
    val context = LocalContext.current
    val settings by emergencyVm.appSettings.collectAsStateWithLifecycle()
    val persisted by emergencyVm.persistedState.collectAsStateWithLifecycle()
    val session by emergencyVm.effectiveSession.collectAsStateWithLifecycle()
    val operatingMode by emergencyVm.operatingMode.collectAsStateWithLifecycle()
    val ui by emergencyVm.uiState.collectAsStateWithLifecycle()
    val stepUpState by emergencyVm.ownerStepUpState.collectAsStateWithLifecycle()
    val privateVoiceLock by emergencyVm.privateVoiceLockState.collectAsStateWithLifecycle()
    val isWebsiteControlLocked = EmergencyVoiceLockPolicy.isWebsiteControlLocked(privateVoiceLock)

    val biometricSupported = remember(context) { EmergencyBiometricHelper.isBiometricSupported(context) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    var showForgotDialog by remember { mutableStateOf(false) }
    var forgotEmail by remember { mutableStateOf("") }
    var pendingCamPhotoUri by remember { mutableStateOf<Uri?>(null) }
    // 0 = regular profile upload, 1 = owner face/photo verify, 2 = reference photo replacement, 3 = owner step-up LIVE camera ONLY
    var pendingPhotoAction by remember { mutableIntStateOf(0) }
    var pendingReplaceNotes by remember { mutableStateOf("") }

    var syncBizName by remember(session.businessName) { mutableStateOf(session.businessName) }
    var transferNewOwnerEmail by remember { mutableStateOf("") }
    var transferConfirmText by remember { mutableStateOf("") }
    var transferNotes by remember { mutableStateOf("") }

    // Play-policy compliant zero-permission Android Photo Picker for Gallery selection
    // Never routed to pendingPhotoAction == 3 (Owner step-up requires fresh live camera capture only).
    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val action = pendingPhotoAction
        val notes = pendingReplaceNotes
        pendingPhotoAction = 0
        pendingReplaceNotes = ""
        if (uri != null) {
            when (action) {
                1 -> emergencyVm.verifyOwnerPhoto(uri)
                2 -> emergencyVm.replaceOwnerReferencePhoto(uri, notes, "GALLERY_UPLOAD")
                3 -> emergencyVm.cancelAndResetOwnerStepUp()
                else -> emergencyVm.uploadProfilePhoto(uri)
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val captured = pendingCamPhotoUri
        val action = pendingPhotoAction
        val notes = pendingReplaceNotes
        pendingCamPhotoUri = null
        pendingPhotoAction = 0
        pendingReplaceNotes = ""
        if (ok && captured != null) {
            when (action) {
                1 -> emergencyVm.verifyOwnerPhoto(captured)
                2 -> emergencyVm.replaceOwnerReferencePhoto(captured, notes, "LIVE_CAMERA")
                3 -> emergencyVm.submitOwnerStepUpLivePhoto(captured)
                else -> emergencyVm.uploadProfilePhoto(captured)
            }
        }
    }

    val camPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val out = DeviceActions.createCameraOutputUri(context)
            pendingCamPhotoUri = out
            cameraLauncher.launch(out)
        } else {
            pendingPhotoAction = 0
            pendingReplaceNotes = ""
            emergencyVm.clearBannerMessages()
        }
    }

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text("Reset Password via Email") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter your registered email address to receive a secure password recovery verification link from the server.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = forgotEmail,
                        onValueChange = { forgotEmail = it },
                        label = { Text("Email Address") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("emergency_forgot_email_input")
                    )
                    ui.pendingForgotPasswordSuccess?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = SuccessGreen)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { emergencyVm.requestPasswordReset(forgotEmail) },
                    enabled = !ui.isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.testTag("emergency_forgot_send_btn")
                ) { Text("Send Reset Link", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showForgotDialog = false }) { Text("Close") }
            }
        )
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Emergency Service", fontWeight = FontWeight.Bold) },
                actions = {
                    if (session.isActiveSession()) {
                        IconButton(
                            onClick = { emergencyVm.reverifyRoleWithServer() },
                            modifier = Modifier.testTag("emergency_reverify_btn")
                        ) {
                            Icon(Icons.Outlined.VerifiedUser, contentDescription = "Verify role with server")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("emergency_service_screen")
        ) {
            if (settings.websiteApiBaseUrl.isBlank()) {
                item {
                    Surface(
                        color = WarningAmber.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Outlined.CloudOff, contentDescription = "Backend not configured", tint = WarningAmber)
                            Text(
                                text = "Live HTTPS backend URL is not configured yet. Configure it in Website Control Center → Security for real sign-in, cloud photo upload, webhook sync, and backup recovery.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            ui.statusMessage?.let { msg ->
                item {
                    Surface(
                        color = SuccessContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)
                    ) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = SuccessGreen, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            ui.errorMessage?.let { err ->
                item {
                    Surface(
                        color = ErrorRed.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp)
                    ) {
                        Text(err, style = MaterialTheme.typography.bodySmall, color = ErrorRed, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            // Operating Mode Banner (Original/Owner Mode vs Duplicate/Public Mode)
            item {
                EmergencyOperatingModeBannerCard(
                    operatingMode = operatingMode,
                    modeSyncStatus = persisted.modeSyncStatus,
                    securityWarning = ui.photoVerificationWarning,
                    isBusy = ui.isBusy,
                    onSyncModes = { emergencyVm.synchronizeModes() }
                )
            }

            // APK Download (replaces Priority Emergency Support, Domain, WhatsApp, Call, and Email)
            item {
                val repoOwner = settings.githubRepoOwner.trim().ifEmpty { "biswasmahadeb701-glitch" }
                val repoName = settings.githubRepoName.trim().ifEmpty { "ROCKY-shopping-app" }
                val rawApkUrl = "https://github.com/$repoOwner/$repoName/releases/latest/download/app-debug.apk"
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .testTag("emergency_apk_download_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MagentaLightContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = "APK Download",
                                    tint = MagentaPrimary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "APK Download",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.BUILD_NUMBER}) • Download the latest APK file anytime",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val safeUrl = InputSanitizer.validateSafeHttpsUrl(rawApkUrl).getOrNull()
                                if (safeUrl != null) {
                                    DeviceActions.openUrl(context, safeUrl)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("emergency_apk_download_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Download APK",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (session.lockedByBiometric && !session.isExpired()) {
                item {
                    EmergencyBiometricUnlockCard(
                        businessName = session.businessName,
                        email = session.email,
                        biometricSupported = biometricSupported,
                        onUnlockWithFingerprint = {
                            EmergencyBiometricHelper.authenticateToUnlockSession(
                                context = context,
                                onSuccess = { emergencyVm.onBiometricUnlockSucceeded() },
                                onError = { /* user canceled or retry */ }
                            )
                        },
                        onSignInWithPasswordInstead = { emergencyVm.logoutAndRevokeToken() }
                    )
                }
            } else if (stepUpState.isAwaitingStepUp) {
                item {
                    EmergencyOwnerStepUpCard(
                        stepUpState = stepUpState,
                        biometricSupported = biometricSupported,
                        isBusy = ui.isBusy,
                        onCaptureLivePhotograph = {
                            pendingPhotoAction = 3
                            camPermLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onRunBiometricVerification = {
                            emergencyVm.launchOwnerStepUpBiometric()
                        },
                        onCancelAndReset = {
                            emergencyVm.cancelAndResetOwnerStepUp()
                        }
                    )
                }
            } else if (!session.isActiveSession()) {
                item {
                    EmergencyBusinessAuthCard(
                        defaultBusinessName = settings.businessName,
                        isBusy = ui.isBusy,
                        onSubmitAuth = { biz, mail, pass, isSignUp ->
                            emergencyVm.authenticate(biz, mail, pass, isSignUp)
                        },
                        onOpenForgotPassword = {
                            emergencyVm.clearBannerMessages()
                            showForgotDialog = true
                        }
                    )
                }
            } else {
                // Authenticated Profile & Photo Upload Card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).testTag("emergency_profile_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(64.dp).clip(CircleShape).background(MagentaLightContainer)
                                ) {
                                    if (session.profilePhotoUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = session.profilePhotoUrl,
                                            contentDescription = "Business Profile Photo",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Outlined.Business, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(30.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(session.businessName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(session.email, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                    Spacer(Modifier.height(4.dp))
                                    Surface(
                                        color = when {
                                            session.isFullyVerifiedOwner() -> SuccessContainer
                                            session.isVerifiedOwner() -> WarningAmber.copy(alpha = 0.14f)
                                            else -> MagentaLightContainer
                                        },
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                session.isFullyVerifiedOwner() -> "Verified Owner"
                                                session.isVerifiedOwner() -> "Owner • Verification Pending"
                                                else -> session.role.displayLabel
                                            },
                                            color = when {
                                                session.isFullyVerifiedOwner() -> SuccessGreen
                                                session.isVerifiedOwner() -> WarningAmber
                                                else -> MagentaPrimary
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        pendingPhotoAction = 0
                                        camPermLauncher.launch(Manifest.permission.CAMERA)
                                    },
                                    enabled = !ui.isBusy,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emergency_photo_camera_btn")
                                ) {
                                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Camera")
                                }
                                OutlinedButton(
                                    onClick = {
                                        pendingPhotoAction = 0
                                        galleryPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    enabled = !ui.isBusy,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emergency_photo_gallery_btn")
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Gallery")
                                }
                            }

                            Text(
                                text = "Session expires: ${dateFmt.format(Date(session.expiresAtEpochMs))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Fingerprint Session Unlock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = if (biometricSupported) "Unlocks local session only; server re-verifies permissions."
                                        else "Biometric hardware not enrolled on this device.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Switch(
                                    checked = persisted.biometricEnabled,
                                    enabled = biometricSupported,
                                    onCheckedChange = { emergencyVm.setBiometricUnlockEnabled(it) },
                                    modifier = Modifier.testTag("emergency_biometric_toggle")
                                )
                            }

                            OutlinedButton(
                                onClick = { emergencyVm.logoutAndRevokeToken() },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("emergency_logout_btn")
                            ) {
                                Text("Sign Out & Revoke Session Token")
                            }
                        }
                    }
                }

                // Cloud Backup & New Device Recovery Card
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).testTag("emergency_backup_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Cloud Backup & Device Recovery", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Backs up Business Profile, Email, Profile Photo URL, Role & Settings so you can recover safely on a new device after server authentication.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { emergencyVm.saveCloudBackup() },
                                    enabled = !ui.isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emergency_backup_save_btn")
                                ) { Text("Backup Now", color = Color.White, maxLines = 1) }
                                OutlinedButton(
                                    onClick = { emergencyVm.restoreCloudBackup() },
                                    enabled = !ui.isBusy,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("emergency_backup_restore_btn")
                                ) { Text("Recover Data", maxLines = 1) }
                            }
                            persisted.backups.firstOrNull()?.let { latest ->
                                Text(
                                    text = "Last backup: ${latest.backupId} • v${latest.appVersionName} (b${latest.buildNumber}) • ${latest.status}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SuccessGreen
                                )
                            }
                        }
                    }
                }

                // Hide Owner Verification Controls completely for Public Users; only verified Owner sessions see step-up/owner controls.
                if (session.isVerifiedOwner() && !session.isFullyVerifiedOwner()) {
                    item {
                        EmergencyOwnerIdentityGateCard(
                            credentialsVerified = session.isCredentialsVerified(),
                            photoVerified = session.isOwnerPhotoVerified,
                            biometricVerified = session.isOwnerBiometricVerified,
                            biometricSupported = biometricSupported,
                            isBusy = ui.isBusy,
                            onVerifyPhotoCamera = {
                                pendingPhotoAction = 1
                                camPermLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onVerifyPhotoGallery = {
                                pendingPhotoAction = 1
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onVerifyBiometric = {
                                EmergencyBiometricHelper.authenticateToUnlockSession(
                                    context = context,
                                    onSuccess = { emergencyVm.recordOwnerBiometricVerified() },
                                    onError = { /* canceled or retry */ }
                                )
                            }
                        )
                    }
                } else if (session.isFullyVerifiedOwner()) {
                    item {
                        EmergencyOwnerPhotoReplacementCard(
                            stepUpVerified = ui.photoReplacementStepUpVerified,
                            auditHistory = persisted.photoAuditHistory,
                            isBusy = ui.isBusy,
                            onVerifyPinOrOtp = { code -> emergencyVm.verifyOwnerPinOrOtpForPhotoReplace(code) },
                            onReplaceViaCamera = { notes ->
                                pendingPhotoAction = 2
                                pendingReplaceNotes = notes
                                camPermLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onReplaceViaGallery = { notes ->
                                pendingPhotoAction = 2
                                pendingReplaceNotes = notes
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).testTag("emergency_owner_controls_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Owner Controls & Website Sync", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MagentaPrimary)
                                Text(
                                    "Immutable domain: ${session.immutableDomain}\nSync status: ${persisted.lastWebsiteSyncStatus}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                OutlinedTextField(
                                    value = syncBizName,
                                    onValueChange = { syncBizName = it },
                                    label = { Text("Business Name to Sync") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("emergency_sync_biz_name_input")
                                )
                                Button(
                                    onClick = { emergencyVm.updateBusinessNameAndSyncWebsite(syncBizName) },
                                    enabled = !ui.isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("emergency_sync_website_btn")
                                ) { Text("Sync Business Name to Website Webhook", color = Color.White) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = onOpenWebsiteControl,
                                        enabled = !isWebsiteControlLocked,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Text(if (isWebsiteControlLocked) "Locked" else "Hosting & Alerts", maxLines = 1)
                                    }
                                    OutlinedButton(onClick = onOpenCommerceControl, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                        Text("Commissions", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    // Application Builder inside verified Owner Control section (hidden from non-owners)
                    item {
                        com.example.ui.components.ApplicationBuilderCard(
                            builderState = builderState,
                            isLocked = isWebsiteControlLocked,
                            onToggleAutoTrigger = onToggleAutoBuilder,
                            onRunAppBuilder = onRunApplicationBuilder,
                            onRunUpdateVersionSync = onRunUpdateVersionSync
                        )
                    }

                    // Hidden Voice Recording & Emergency Voice Lock Dashboard (VISIBLE TO VERIFIED OWNER ONLY)
                    item {
                        EmergencyVoiceLockOwnerPanel(
                            lockState = privateVoiceLock,
                            isBusy = ui.isBusy,
                            onSyncStatus = { emergencyVm.refreshOwnerVoiceLockStatus() },
                            onEnrollVoiceTranscript = { transcripts -> emergencyVm.enrollOwnerVoice(transcripts) },
                            onActivateWithVoiceTranscript = { transcripts, duration ->
                                emergencyVm.activateEmergencyVoiceLock(transcripts, duration)
                            },
                            onDeactivateConfirmed = { confirm -> emergencyVm.deactivateEmergencyVoiceLock(confirm) }
                        )
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).testTag("emergency_transfer_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Business Ownership Transfer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ErrorRed)
                                Text(
                                    "Preserves ${session.immutableDomain}, records transfer history, and immediately revokes the previous owner's tokens and active session.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                OutlinedTextField(
                                    value = transferNewOwnerEmail,
                                    onValueChange = { transferNewOwnerEmail = it },
                                    label = { Text("New Verified Owner Email *") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("emergency_transfer_email_input")
                                )
                                OutlinedTextField(
                                    value = transferConfirmText,
                                    onValueChange = { transferConfirmText = it },
                                    label = { Text("Type TRANSFER to confirm *") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("emergency_transfer_confirm_input")
                                )
                                OutlinedTextField(
                                    value = transferNotes,
                                    onValueChange = { transferNotes = it },
                                    label = { Text("Audit Notes (Optional)") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        emergencyVm.transferOwnership(transferNewOwnerEmail, transferConfirmText, transferNotes)
                                    },
                                    enabled = !ui.isBusy,
                                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("emergency_transfer_submit_btn")
                                ) { Text("Transfer Ownership & Revoke Tokens", color = Color.White) }

                                persisted.transferHistory.take(5).forEach { rec ->
                                    Surface(color = BackgroundSoft, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text("${rec.transferId} • ${rec.previousOwnerEmail} → ${rec.newOwnerEmail}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                            Text("Domain kept: ${rec.immutableDomain} • Revoked: ${rec.previousTokensRevoked}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
