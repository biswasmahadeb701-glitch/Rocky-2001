package com.example.voicelock

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ui.theme.*
import kotlinx.coroutines.delay

/**
 * HIDDEN OWNER-ONLY Emergency Voice Lock Dashboard.
 * CRITICAL: Callers MUST gate rendering strictly behind `session.isFullyVerifiedOwner()`.
 * Public visitors and ordinary users must never see, access, or activate this panel.
 */
@Composable
fun EmergencyVoiceLockOwnerPanel(
    lockState: PrivateOwnerLockSnapshot,
    isBusy: Boolean,
    onSyncStatus: () -> Unit,
    onEnrollVoiceTranscript: (List<String>) -> Unit,
    onActivateWithVoiceTranscript: (List<String>, EmergencyLockDuration) -> Unit,
    onDeactivateConfirmed: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedDuration by remember(lockState.durationDays) {
        mutableStateOf(EmergencyLockDuration.fromDays(lockState.durationDays) ?: EmergencyLockDuration.FOUR_DAYS)
    }
    var isListening by remember { mutableStateOf(false) }
    var voiceMode by remember { mutableStateOf("activate") } // "activate" or "enroll"
    var localVoiceNotice by remember { mutableStateOf<String?>(null) }
    var localVoiceError by remember { mutableStateOf<String?>(null) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var unlockConfirmText by remember { mutableStateOf("") }

    // Live 1-second ticker for accurate owner countdowns (Days : Hours : Minutes : Seconds)
    var tickNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lockState.ownerVerificationLocked, lockState.websiteControlLocked) {
        while (true) {
            tickNowMs = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val ownerCountdown = lockState.ownerVerificationCountdown(tickNowMs)
    val webCountdown = lockState.websiteControlCountdown(tickNowMs)
    val anyLocked = ownerCountdown.isActive || webCountdown.isActive

    val recognizer = remember(context) {
        EmergencyVoiceRecognizer(
            context = context,
            onListeningChanged = { active -> isListening = active },
            onResults = { matches ->
                val preview = matches.firstOrNull().orEmpty()
                if (voiceMode == "enroll") {
                    localVoiceError = null
                    localVoiceNotice = "Captured phrase for enrollment: \"$preview\""
                    onEnrollVoiceTranscript(matches)
                } else {
                    val matched = EmergencyVoiceLockPolicy.matchEmergencyPhrase(matches)
                    if (matched is VoicePhraseMatchResult.Matched) {
                        localVoiceError = null
                        localVoiceNotice = "Emergency command verified. Activating ${selectedDuration.label} lock..."
                        onActivateWithVoiceTranscript(matches, selectedDuration)
                    } else {
                        localVoiceNotice = null
                        localVoiceError = (matched as VoicePhraseMatchResult.NoMatch).reason
                    }
                }
            },
            onError = { err ->
                localVoiceNotice = null
                localVoiceError = err
            }
        )
    }

    DisposableEffect(recognizer) {
        onDispose { recognizer.stopListening() }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            localVoiceError = null
            localVoiceNotice = if (voiceMode == "enroll") {
                "Listening to enroll owner voice phrase..."
            } else {
                "Listening for authorized emergency command..."
            }
            recognizer.startListening()
        } else {
            localVoiceNotice = null
            localVoiceError = "Microphone permission is required for Emergency Voice Lock."
        }
    }

    fun triggerVoiceCapture(mode: String) {
        voiceMode = mode
        localVoiceError = null
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            localVoiceNotice = if (mode == "enroll") {
                "Listening to enroll owner voice phrase..."
            } else {
                "Listening for authorized emergency command..."
            }
            recognizer.startListening()
        } else {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    if (showUnlockDialog) {
        AlertDialog(
            onDismissRequest = {
                showUnlockDialog = false
                unlockConfirmText = ""
            },
            title = { Text("Deactivate Emergency Lock") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Type UNLOCK to lift the Owner Verification and Website Control locks across connected devices.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = unlockConfirmText,
                        onValueChange = { unlockConfirmText = it },
                        label = { Text("Type UNLOCK to confirm") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("owner_voice_unlock_confirm_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeactivateConfirmed(unlockConfirmText)
                        showUnlockDialog = false
                        unlockConfirmText = ""
                    },
                    enabled = EmergencyVoiceLockPolicy.validateDeactivationConfirmation(unlockConfirmText),
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.testTag("owner_voice_unlock_submit_btn")
                ) {
                    Text("Unlock Now", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnlockDialog = false
                        unlockConfirmText = ""
                    }
                ) { Text("Cancel") }
            }
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, if (anyLocked) ErrorRed.copy(alpha = 0.55f) else MagentaPrimary.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("owner_hidden_voice_lock_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (anyLocked) ErrorRed.copy(alpha = 0.14f) else MagentaLightContainer)
                    ) {
                        Icon(
                            imageVector = if (anyLocked) Icons.Outlined.Lock else Icons.Outlined.Mic,
                            contentDescription = "Emergency Voice Lock",
                            tint = if (anyLocked) ErrorRed else MagentaPrimary
                        )
                    }
                    Column {
                        Text(
                            text = "Hidden Voice Lock (Owner Only)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = if (lockState.syncSource == "SERVER_SYNCED") {
                                "Backend synced • Server timestamp active"
                            } else {
                                "Local verified mode • Configure HTTPS backend for cross-device sync"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                IconButton(
                    onClick = onSyncStatus,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("owner_voice_lock_sync_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = "Sync lock status with backend"
                    )
                }
            }

            // Private Owner Dashboard: Live Countdown Timers (Days : Hours : Minutes : Seconds)
            Surface(
                color = BackgroundSoft,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Private Lock Timers (Owner View Only)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    OwnerTimerRow(
                        title = "Owner Verification Lock",
                        countdown = ownerCountdown,
                        tag = "owner_verification_lock_timer"
                    )
                    HorizontalDivider(color = CardBorder)
                    OwnerTimerRow(
                        title = "Website Control Lock",
                        countdown = webCountdown,
                        tag = "website_control_lock_timer"
                    )
                    Text(
                        text = "Customer login, browsing, orders, payments, shipping, Gmail updates, and password updates stay 100% operational.",
                        style = MaterialTheme.typography.labelSmall,
                        color = SuccessGreen
                    )
                }
            }

            // Lock duration selector: ONLY 4-day or 6-day lock
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Lock Duration (Applies to Owner Verification & Website Control)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EmergencyLockDuration.entries.forEach { option ->
                        FilterChip(
                            selected = selectedDuration == option,
                            onClick = { selectedDuration = option },
                            label = { Text(option.label, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                if (selectedDuration == option) {
                                    Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("voice_lock_duration_${option.days}d_chip")
                        )
                    }
                }
            }

            // Authorized command phrases (visible ONLY to verified owner)
            Surface(
                color = MagentaLightContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Authorized Activation Phrases (Exact Match):",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MagentaPrimary
                    )
                    EmergencyVoiceLockPolicy.AUTHORIZED_EMERGENCY_PHRASES.forEachIndexed { idx, phrase ->
                        Text(
                            text = "${idx + 1}. \"$phrase\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            localVoiceNotice?.let { msg ->
                Surface(
                    color = SuccessContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = SuccessGreen, modifier = Modifier.padding(10.dp))
                }
            }
            localVoiceError?.let { err ->
                Surface(
                    color = ErrorRed.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = ErrorRed, modifier = Modifier.padding(10.dp))
                }
            }

            // Voice recording / command buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        if (isListening) recognizer.stopListening()
                        else triggerVoiceCapture("activate")
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListening) ErrorRed else MagentaPrimary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 48.dp)
                        .testTag("owner_voice_record_activate_btn")
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isListening) "Stop Listening" else "Voice Lock (${selectedDuration.days}d)",
                        color = Color.White,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = { triggerVoiceCapture("enroll") },
                    enabled = !isBusy && !isListening,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("owner_voice_enroll_btn")
                ) {
                    Text(
                        text = if (lockState.voiceProfileEnrolled) "Re-Enroll Voice" else "Enroll Voice",
                        maxLines = 1
                    )
                }
            }

            if (anyLocked) {
                OutlinedButton(
                    onClick = { showUnlockDialog = true },
                    enabled = !isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.55f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("owner_voice_deactivate_btn")
                ) {
                    Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Deactivate Lock Remotely")
                }
            }
        }
    }
}

@Composable
private fun OwnerTimerRow(
    title: String,
    countdown: LockCountdown,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = if (countdown.isActive) "LOCKED" else "Active / Unlocked",
                style = MaterialTheme.typography.labelSmall,
                color = if (countdown.isActive) ErrorRed else SuccessGreen,
                fontWeight = FontWeight.Bold
            )
        }
        Surface(
            color = if (countdown.isActive) ErrorRed.copy(alpha = 0.12f) else SuccessContainer,
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = countdown.formatOwnerDetailed(),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodySmall,
                color = if (countdown.isActive) ErrorRed else SuccessGreen,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}
