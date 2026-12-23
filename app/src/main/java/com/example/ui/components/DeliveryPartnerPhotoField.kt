package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.ui.theme.*
import com.example.util.DeviceActions

private val SuccessGreenBg = Color(0xFFE8F5E9)
private val SuccessGreenFg = Color(0xFF1B5E20)
private val WarningAmberBg = Color(0xFFFFF3E0)
private val WarningAmberFg = Color(0xFFE65100)
private val ErrorRedBg = Color(0xFFFFEBEE)
private val ErrorRedFg = Color(0xFFB71C1C)

/**
 * Reusable numbered photo upload field for Delivery Partner Details.
 * Supports live Camera capture (runtime CAMERA permission), zero-permission Android Photo Picker,
 * live preview before saving, permanent internal-storage save action, and change/retake anytime.
 */
@Composable
fun DeliveryPartnerPhotoField(
    number: String,
    label: String,
    savedPhotoUri: String?,
    pendingPhotoUri: Uri?,
    isSaving: Boolean,
    statusMessage: String?,
    isStatusError: Boolean,
    onPendingPhotoSelected: (Uri?) -> Unit,
    onSavePhoto: (Uri) -> Unit,
    onFeedback: (message: String, isError: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var cameraTempUri by remember { mutableStateOf<Uri?>(null) }
    var showPermissionDeniedDialog by remember { mutableStateOf(false) }
    var showSourcePickerDialog by remember { mutableStateOf(false) }
    var permissionDeniedBanner by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { captured ->
        val uri = cameraTempUri
        if (captured && uri != null) {
            permissionDeniedBanner = false
            onPendingPhotoSelected(uri)
            onFeedback("Photo captured. Tap Save Photo to save it permanently.", false)
        } else if (!captured) {
            onFeedback("Camera capture cancelled.", false)
        }
    }

    val launchCamera: () -> Unit = {
        runCatching {
            val outUri = DeviceActions.createCameraOutputUri(context)
            cameraTempUri = outUri
            takePictureLauncher.launch(outUri)
        }.onFailure {
            onFeedback("Unable to open camera on this device. Try choosing from Gallery.", true)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedBanner = false
            launchCamera()
        } else {
            permissionDeniedBanner = true
            showPermissionDeniedDialog = true
            onFeedback("Camera permission denied. Allow Camera in Settings or choose from Gallery.", true)
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            permissionDeniedBanner = false
            onPendingPhotoSelected(uri)
            onFeedback("Photo selected. Tap Save Photo to save it permanently.", false)
        }
    }

    val onTakePhotoClick: () -> Unit = {
        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCamera) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val onChooseGalleryClick: () -> Unit = {
        runCatching {
            galleryPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }.onFailure {
            onFeedback("Unable to open Gallery picker. Please try again.", true)
        }
    }

    val previewModel: Any? = pendingPhotoUri ?: savedPhotoUri?.takeIf { it.isNotBlank() }
    val hasAnyPhoto = previewModel != null

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = number,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.width(24.dp)
            )
            Text(
                text = label,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Preview Card
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = BackgroundSoft,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (pendingPhotoUri != null) MagentaPrimary else CardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("partner_photo_preview_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceWhite)
                            .border(1.dp, CardBorder, RoundedCornerShape(12.dp))
                    ) {
                        if (previewModel != null) {
                            AsyncImage(
                                model = previewModel,
                                contentDescription = if (pendingPhotoUri != null) {
                                    "Delivery Partner photo preview"
                                } else {
                                    "Saved Delivery Partner photo"
                                },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("partner_photo_preview_image")
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = "No delivery partner photo uploaded",
                                    tint = MagentaPrimary.copy(alpha = 0.65f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No Photo",
                                    fontSize = 11.sp,
                                    color = TextSecondary
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when {
                            pendingPhotoUri != null -> {
                                Surface(
                                    color = WarningAmberBg,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "Preview (Not Saved)",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = WarningAmberFg,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = "Review your photo and tap Save Photo to update your profile.",
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    lineHeight = 16.sp
                                )
                            }

                            !savedPhotoUri.isNullOrBlank() -> {
                                Surface(
                                    color = SuccessGreenBg,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = SuccessGreenFg,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Saved Photo",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SuccessGreenFg
                                        )
                                    }
                                }
                                Text(
                                    text = "Displayed on your Delivery Partner profile. Tap Change or Retake anytime.",
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    lineHeight = 16.sp
                                )
                            }

                            else -> {
                                Text(
                                    text = "Upload Partner Photo",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Take a live photo using Camera or choose an existing photo from Gallery.",
                                    fontSize = 12.sp,
                                    color = TextSecondary,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }
            }

            // Primary Camera & Gallery Actions
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onTakePhotoClick,
                    enabled = !isSaving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MagentaPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("partner_take_photo_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Take Photo",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onChooseGalleryClick,
                    enabled = !isSaving,
                    border = BorderStroke(1.dp, MagentaPrimary),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("partner_choose_gallery_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        tint = MagentaPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Gallery",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MagentaPrimary,
                        maxLines = 1
                    )
                }
            }

            // Save Photo & Change/Retake controls
            if (pendingPhotoUri != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { onSavePhoto(pendingPhotoUri) },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MagentaDark,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("partner_save_photo_btn")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Saving...", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Save Photo", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    OutlinedButton(
                        onClick = { showSourcePickerDialog = true },
                        enabled = !isSaving,
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("partner_retake_photo_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Retake", fontSize = 13.sp, color = TextPrimary, maxLines = 1)
                    }
                }
            } else if (hasAnyPhoto) {
                OutlinedButton(
                    onClick = { showSourcePickerDialog = true },
                    enabled = !isSaving,
                    border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.6f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("partner_change_photo_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = MagentaPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Change or Retake Photo",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MagentaPrimary
                    )
                }
            }

            // Feedback Banner (success, error, or permission denial)
            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isStatusError) ErrorRedBg else SuccessGreenBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("partner_photo_status_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isStatusError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = if (isStatusError) ErrorRedFg else SuccessGreenFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = statusMessage,
                                fontSize = 12.sp,
                                color = if (isStatusError) ErrorRedFg else SuccessGreenFg,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (permissionDeniedBanner && isStatusError) {
                            TextButton(
                                onClick = { openAppPermissionSettings(context) },
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .heightIn(min = 48.dp)
                                    .testTag("partner_open_camera_settings_btn")
                            ) {
                                Text(
                                    text = "Open Settings",
                                    color = MagentaPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPermissionDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDeniedDialog = false },
            title = { Text("Camera Permission Needed", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "To capture a live Delivery Partner photo, please allow Camera access in app settings. You can also select an existing photo from Gallery without Camera permission."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionDeniedDialog = false
                        openAppPermissionSettings(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionDeniedDialog = false
                        onChooseGalleryClick()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Use Gallery", color = MagentaPrimary)
                }
            }
        )
    }

    if (showSourcePickerDialog) {
        AlertDialog(
            onDismissRequest = { showSourcePickerDialog = false },
            title = { Text("Change or Retake Photo", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Choose how you would like to update your Delivery Partner photo:",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Button(
                        onClick = {
                            showSourcePickerDialog = false
                            onTakePhotoClick()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Take Photo (Camera)")
                    }
                    OutlinedButton(
                        onClick = {
                            showSourcePickerDialog = false
                            onChooseGalleryClick()
                        },
                        border = BorderStroke(1.dp, MagentaPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(
                            Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            tint = MagentaPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Choose from Gallery", color = MagentaPrimary)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { showSourcePickerDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}
