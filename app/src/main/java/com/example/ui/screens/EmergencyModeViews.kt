package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.emergency.EmergencyOperatingMode
import com.example.emergency.EmergencySecurityPolicy
import com.example.emergency.ModeSyncStatus
import com.example.emergency.OwnerPhotoAuditRecord
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays the active operating mode (Original/Owner Mode vs Duplicate/Public Mode),
 * separate security layer status, simultaneous sync status, and fail-closed security warnings.
 */
@Composable
fun EmergencyOperatingModeBannerCard(
    operatingMode: EmergencyOperatingMode,
    modeSyncStatus: ModeSyncStatus,
    securityWarning: String?,
    isBusy: Boolean,
    onSyncModes: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isOwnerMode = operatingMode == EmergencyOperatingMode.OWNER_ORIGINAL
    val accentColor = if (isOwnerMode) SuccessGreen else WarningAmber
    val containerTint = if (isOwnerMode) SuccessContainer.copy(alpha = 0.45f) else WarningAmber.copy(alpha = 0.10f)
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("emergency_operating_mode_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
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
                        .background(containerTint, RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = if (isOwnerMode) Icons.Outlined.AdminPanelSettings else Icons.Outlined.Shield,
                        contentDescription = operatingMode.displayLabel,
                        tint = accentColor
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = operatingMode.displayLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                    Text(
                        text = operatingMode.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = BackgroundSoft,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CardBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text("Owner Layer", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text(
                            text = if (isOwnerMode) "Unlocked • Verified" else "Protected • Hidden",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }
                Surface(
                    color = BackgroundSoft,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CardBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text("Public Layer", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text(
                            text = if (modeSyncStatus.publicLayerSynced) "Authorized • Synced" else "Local • Sync Pending",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (modeSyncStatus.publicLayerSynced) SuccessGreen else WarningAmber
                        )
                    }
                }
            }

            Surface(
                color = BackgroundSoft,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Sync Status: ${modeSyncStatus.statusText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                    if (modeSyncStatus.lastSyncedAtEpochMs > 0L) {
                        Text(
                            text = "Last synced: ${dateFmt.format(Date(modeSyncStatus.lastSyncedAtEpochMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    Text(
                        text = "Reference Photo: ${EmergencySecurityPolicy.OWNER_REFERENCE_IMAGE_NAME} • Approved Owner: ${EmergencySecurityPolicy.APPROVED_OWNER_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            if (!securityWarning.isNullOrBlank()) {
                Surface(
                    color = ErrorRed.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emergency_mode_security_warning")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = "Security warning", tint = ErrorRed, modifier = Modifier.size(18.dp))
                        Text(securityWarning, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                    }
                }
            }

            OutlinedButton(
                onClick = onSyncModes,
                enabled = !isBusy,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("emergency_sync_modes_btn")
            ) {
                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Synchronize Owner & Public Modes")
            }
        }
    }
}

/**
 * Owner-only panel for securely replacing the registered facial verification reference photo.
 * Strictly visible ONLY in Original Mode (Owner Mode) and requires fresh server-verified
 * PIN or OTP step-up authentication before accepting a new photo.
 * Previous reference image records are preserved securely in the audit log.
 */
@Composable
fun EmergencyOwnerPhotoReplacementCard(
    stepUpVerified: Boolean,
    auditHistory: List<OwnerPhotoAuditRecord>,
    isBusy: Boolean,
    onVerifyPinOrOtp: (String) -> Unit,
    onReplaceViaCamera: (notes: String) -> Unit,
    onReplaceViaGallery: (notes: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var pinOrOtp by remember { mutableStateOf("") }
    var auditNotes by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("emergency_owner_photo_replace_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.ManageAccounts, contentDescription = "Owner reference photo replacement", tint = MagentaPrimary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Owner Reference Photo Replacement",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MagentaPrimary
                    )
                    Text(
                        text = "Permission: ENABLED • PIN/OTP + authenticated Owner session required",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            if (!stepUpVerified) {
                Text(
                    text = "Step 1: Verify your current Owner PIN or OTP with the server before uploading a new reference photo or completing live camera verification.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                OutlinedTextField(
                    value = pinOrOtp,
                    onValueChange = { pinOrOtp = it.filter { ch -> ch.isDigit() }.take(8) },
                    label = { Text("Owner PIN or OTP (4-8 digits) *") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emergency_replace_pin_input")
                )
                Button(
                    onClick = { onVerifyPinOrOtp(pinOrOtp) },
                    enabled = !isBusy && pinOrOtp.length >= 4,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("emergency_replace_verify_pin_btn")
                ) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Verify PIN / OTP", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Surface(
                    color = SuccessContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Step 1 verified by server. Capture or upload the replacement reference photo now. The previous record will be preserved for audit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SuccessGreen,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                OutlinedTextField(
                    value = auditNotes,
                    onValueChange = { auditNotes = it },
                    label = { Text("Audit Reason / Notes (Optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("emergency_replace_notes_input")
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { onReplaceViaCamera(auditNotes) },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("emergency_replace_camera_btn")
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Live Camera", color = Color.White, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onReplaceViaGallery(auditNotes) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("emergency_replace_gallery_btn")
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Upload Photo", maxLines = 1)
                    }
                }
            }

            if (auditHistory.isNotEmpty()) {
                HorizontalDivider(color = CardBorder)
                Text(
                    text = "Reference Photo Audit Trail (${auditHistory.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                auditHistory.take(5).forEach { rec ->
                    Surface(
                        color = BackgroundSoft,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(
                                text = "${rec.auditId} • ${rec.verificationMethod} • ${dateFmt.format(Date(rec.replacedAtEpochMs))}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Previous record archived securely (${rec.previousPhotoUrl.take(40)})",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
