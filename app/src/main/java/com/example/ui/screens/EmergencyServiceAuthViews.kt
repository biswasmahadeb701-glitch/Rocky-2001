package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*

/**
 * Business Profile Authentication form containing ONLY the three requested primary fields:
 * 1. Business Name
 * 2. Email Address
 * 3. Password
 * Includes Forgot Password email verification flow.
 * Strictly NO public or hidden Admin Login button.
 */
@Composable
fun EmergencyBusinessAuthCard(
    defaultBusinessName: String,
    isBusy: Boolean,
    onSubmitAuth: (businessName: String, email: String, password: String, isSignUp: Boolean) -> Unit,
    onOpenForgotPassword: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isSignUp by remember { mutableStateOf(false) }
    var businessName by remember(defaultBusinessName) { mutableStateOf(defaultBusinessName) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("emergency_auth_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Business Profile Authentication",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Sign in or register using your Business Name, Email Address, and Password. Roles are verified strictly on the server.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterChip(
                    selected = !isSignUp,
                    onClick = { isSignUp = false },
                    label = { Text("Login") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MagentaLightContainer,
                        selectedLabelColor = MagentaPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("emergency_auth_mode_login")
                )
                FilterChip(
                    selected = isSignUp,
                    onClick = { isSignUp = true },
                    label = { Text("Sign Up") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MagentaLightContainer,
                        selectedLabelColor = MagentaPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("emergency_auth_mode_signup")
                )
            }

            OutlinedTextField(
                value = businessName,
                onValueChange = { businessName = it },
                label = { Text("Business Name *") },
                leadingIcon = { Icon(Icons.Outlined.Business, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("emergency_business_name_input")
            )

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email Address *") },
                leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("emergency_email_input")
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password *") },
                leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (passwordVisible) "Hide password" else "Show password"
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("emergency_password_input")
            )

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(
                    onClick = onOpenForgotPassword,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("emergency_forgot_password_btn")
                ) {
                    Text("Forgot Password?", color = MagentaPrimary)
                }
            }

            Button(
                onClick = { onSubmitAuth(businessName, email, password, isSignUp) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("emergency_auth_submit_btn")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (isSignUp) "Create Business Profile" else "Sign In",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun EmergencyBiometricUnlockCard(
    businessName: String,
    email: String,
    biometricSupported: Boolean,
    onUnlockWithFingerprint: () -> Unit,
    onSignInWithPasswordInstead: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("emergency_biometric_unlock_card")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .background(MagentaLightContainer, RoundedCornerShape(32.dp))
            ) {
                Icon(
                    imageVector = Icons.Outlined.Fingerprint,
                    contentDescription = "Fingerprint unlock",
                    tint = MagentaPrimary,
                    modifier = Modifier.size(36.dp)
                )
            }
            Text(
                text = "Session Locked",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "$businessName ($email)\nBiometrics unlock your local session only. Owner permissions are always re-verified by the backend.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            if (biometricSupported) {
                Button(
                    onClick = onUnlockWithFingerprint,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("emergency_biometric_unlock_btn")
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Unlock with Fingerprint", color = Color.White)
                }
            }
            OutlinedButton(
                onClick = onSignInWithPasswordInstead,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("emergency_biometric_fallback_btn")
            ) {
                Text("Sign In with Password Instead")
            }
        }
    }
}

/**
 * Public-facing read-only overview of protected Owner recovery/verification controls.
 * Shown to unauthenticated and PUBLIC_USER sessions so real Owner credentials, settings,
 * and control panels remain strictly locked and invisible.
 */
@Composable
fun EmergencyLockedOwnerSecurityCard(
    modifier: Modifier = Modifier
) {
    val protectedFactors = remember {
        listOf(
            "Email Address" to Icons.Outlined.Email,
            "Password" to Icons.Outlined.Lock,
            "Photograph" to Icons.Outlined.PhotoCamera,
            "Face Scan" to Icons.Outlined.Face,
            "Fingerprint" to Icons.Outlined.Fingerprint,
            "Biometric Verification" to Icons.Outlined.VerifiedUser
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("emergency_locked_owner_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
                        .background(BackgroundSoft, RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Security,
                        contentDescription = "Protected Owner Security",
                        tint = TextSecondary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Owner Verification Controls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Duplicate Mode (Public Mode) • Owner verification required",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            Text(
                text = "Ordinary and public sessions only have access to authorized public options. Sensitive Owner credentials and platform controls stay completely hidden and locked until the Owner completes all required server and biometric checks.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            protectedFactors.forEach { (label, icon) ->
                Surface(
                    color = BackgroundSoft,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            color = SurfaceWhite,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, CardBorder)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = "Locked",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Owner Only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Multi-factor Owner Identity Gate shown ONLY after the server verifies the OWNER role via
 * Email Address & Password, until both Owner Photograph and hardware Biometric verification complete.
 */
@Composable
fun EmergencyOwnerIdentityGateCard(
    credentialsVerified: Boolean,
    photoVerified: Boolean,
    biometricVerified: Boolean,
    biometricSupported: Boolean,
    isBusy: Boolean,
    onVerifyPhotoCamera: () -> Unit,
    onVerifyPhotoGallery: () -> Unit,
    onVerifyBiometric: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("emergency_owner_verification_gate_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .background(WarningAmber.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Owner verification required",
                        tint = WarningAmber
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Complete Owner Verification",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "All three checks must pass to unlock full Owner controls",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            VerificationStepRow(
                title = "1. Registered Email & Password",
                subtitle = if (credentialsVerified) "Verified by server" else "Sign in required",
                verified = credentialsVerified
            )

            VerificationStepRow(
                title = "2. Owner Photograph Verification",
                subtitle = if (photoVerified) "Photograph verified by server" else "Upload or capture your Owner photograph",
                verified = photoVerified
            )
            if (!photoVerified) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onVerifyPhotoCamera,
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("emergency_owner_photo_camera_btn")
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onVerifyPhotoGallery,
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("emergency_owner_photo_gallery_btn")
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery", maxLines = 1)
                    }
                }
            }

            VerificationStepRow(
                title = "3. Fingerprint / Face Biometric Check",
                subtitle = when {
                    biometricVerified -> "Confirmed on this device"
                    biometricSupported -> "Scan your fingerprint or face to unlock Owner controls"
                    else -> "Biometric hardware not enrolled on this device"
                },
                verified = biometricVerified
            )
            if (!biometricVerified) {
                Button(
                    onClick = onVerifyBiometric,
                    enabled = !isBusy && biometricSupported,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("emergency_owner_biometric_verify_btn")
                ) {
                    Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Verify Fingerprint / Face", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun VerificationStepRow(
    title: String,
    subtitle: String,
    verified: Boolean
) {
    Surface(
        color = if (verified) SuccessContainer else BackgroundSoft,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (verified) SuccessGreen.copy(alpha = 0.35f) else CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                imageVector = if (verified) Icons.Outlined.CheckCircle else Icons.Outlined.Lock,
                contentDescription = if (verified) "Verified" else "Pending verification",
                tint = if (verified) SuccessGreen else WarningAmber,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (verified) SuccessGreen else TextSecondary
                )
            }
        }
    }
}

/**
 * Owner Step-Up Verification card shown strictly AFTER POST /api/auth/emergency/login confirms
 * the Owner's email & password and issues a short-lived challengeId.
 *
 * - Automatically displays Email Address and Password as verified (never re-prompts).
 * - Displays all 4 required verification stages: Photograph, Face Scan, Fingerprint, Biometric Verification.
 * - Live Camera capture ONLY (no gallery/static image selection).
 * - Keeps all Owner controls hidden/locked until the server returns ownerAccessToken.
 */
@Composable
fun EmergencyOwnerStepUpCard(
    stepUpState: com.example.emergency.OwnerStepUpState,
    biometricSupported: Boolean,
    isBusy: Boolean,
    onCaptureLivePhotograph: () -> Unit,
    onRunBiometricVerification: () -> Unit,
    onCancelAndReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val working = isBusy || stepUpState.isSubmitting
    val verifiedEmail = stepUpState.activeChallenge?.email.orEmpty()

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("emergency_owner_step_up_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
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
                        .background(MagentaLightContainer, RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Owner step-up verification",
                        tint = MagentaPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Owner Verification Controls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Complete live camera & biometric verification to unlock Owner controls",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            // Email & Password automatically verified by server challenge — never re-prompted
            VerificationStepRow(
                title = "Email Address",
                subtitle = if (verifiedEmail.isNotBlank()) "Verified by server ($verifiedEmail)" else "Verified by server",
                verified = stepUpState.emailVerified
            )
            VerificationStepRow(
                title = "Password",
                subtitle = "Verified by server challenge",
                verified = stepUpState.passwordVerified
            )

            HorizontalDivider(color = CardBorder)

            Text(
                text = "Required Step-Up Verification",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            // 4 explicit verification stages requested for Owner step-up
            VerificationStepRow(
                title = "1. Photograph",
                subtitle = when {
                    stepUpState.photographVerified -> "Live photograph verified by server"
                    stepUpState.photographCaptured -> "Live camera capture ready (awaiting server check)"
                    else -> "Capture a fresh live photograph using the camera only"
                },
                verified = stepUpState.photographCaptured || stepUpState.photographVerified
            )
            VerificationStepRow(
                title = "2. Face Scan",
                subtitle = if (stepUpState.faceScanVerified) "Face biometric check passed" else "Checked via live camera & device biometric",
                verified = stepUpState.faceScanVerified || stepUpState.serverConfirmed
            )
            VerificationStepRow(
                title = "3. Fingerprint",
                subtitle = if (stepUpState.fingerprintVerified) "Fingerprint check passed" else "Confirmed via Android Keystore biometric prompt",
                verified = stepUpState.fingerprintVerified || stepUpState.serverConfirmed
            )
            VerificationStepRow(
                title = "4. Biometric Verification",
                subtitle = when {
                    stepUpState.serverConfirmed -> "Verified by server — Owner token issued"
                    stepUpState.biometricVerified -> "Hardware signature created — confirming with server"
                    biometricSupported -> "Signs server challenge with device-bound EC P-256 key"
                    else -> "Strong biometric hardware is not enrolled on this device"
                },
                verified = stepUpState.biometricVerified || stepUpState.serverConfirmed
            )

            stepUpState.statusNote?.takeIf { it.isNotBlank() }?.let { note ->
                Surface(
                    color = BackgroundSoft,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            stepUpState.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Surface(
                    color = ErrorRed.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = ErrorRed,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (!stepUpState.photographCaptured) {
                Button(
                    onClick = onCaptureLivePhotograph,
                    enabled = !working,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("emergency_step_up_camera_btn")
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text("Capture Live Photograph (Camera Only)", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            } else {
                OutlinedButton(
                    onClick = onCaptureLivePhotograph,
                    enabled = !working,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("emergency_step_up_retake_camera_btn")
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Retake Live Photograph")
                }

                Button(
                    onClick = onRunBiometricVerification,
                    enabled = !working && biometricSupported,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("emergency_step_up_biometric_btn")
                ) {
                    if (working) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Outlined.Fingerprint, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Verify Face / Fingerprint & Unlock", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }

            TextButton(
                onClick = onCancelAndReset,
                enabled = !working,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("emergency_step_up_cancel_btn")
            ) {
                Text("Cancel & Reset Verification", color = ErrorRed)
            }
        }
    }
}
