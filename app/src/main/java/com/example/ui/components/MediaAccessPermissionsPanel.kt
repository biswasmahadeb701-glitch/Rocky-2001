package com.example.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.media.CopiedMediaInfo
import com.example.media.MediaKind
import com.example.media.MediaStorageHelper
import com.example.media.PermissionAccessStatus
import com.example.media.VoiceAudioRecorder
import com.example.media.resolvePermissionStatus
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun MediaAccessPermissionsCard(
    permCameraRequested: Boolean,
    permMicRequested: Boolean,
    stagedCount: Int,
    onMarkPermissionRequested: (camera: Boolean, mic: Boolean) -> Unit,
    onStageUris: (List<Uri>, MediaKind?) -> Unit,
    onStageRecordedAudio: (CopiedMediaInfo) -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenProductUpload: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshTick by remember { mutableIntStateOf(0) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var showVideoChoiceDialog by remember { mutableStateOf(false) }
    var showAudioChoiceDialog by remember { mutableStateOf(false) }
    var deniedGuideMessage by remember { mutableStateOf<String?>(null) }

    // Inline Voice Audio Recording State
    val voiceRecorder = remember { VoiceAudioRecorder(context) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose { voiceRecorder.cancelRecording() }
    }

    LaunchedEffect(isRecordingAudio) {
        if (isRecordingAudio) {
            recordingSeconds = 0
            while (isRecordingAudio) {
                delay(1000L)
                recordingSeconds++
            }
        }
    }

    // Re-evaluate live permissions every time user returns from Android App Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val camGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }
    val micGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    val camRationale = remember(refreshTick, activity) {
        activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)
    }
    val micRationale = remember(refreshTick, activity) {
        activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
    }

    val cameraStatus = resolvePermissionStatus(
        granted = camGranted,
        previouslyRequested = permCameraRequested,
        shouldShowRationale = camRationale
    )
    val videoStatus = resolvePermissionStatus(
        granted = camGranted && micGranted,
        previouslyRequested = permCameraRequested || permMicRequested,
        shouldShowRationale = camRationale || micRationale
    )
    val audioStatus = resolvePermissionStatus(
        granted = micGranted,
        previouslyRequested = permMicRequested,
        shouldShowRationale = micRationale
    )
    // Android Photo Picker and System SAF File Picker do not require runtime storage permissions
    val galleryStatus = PermissionAccessStatus.ALLOWED
    val fileStatus = PermissionAccessStatus.ALLOWED

    // Activity Result Launchers
    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (ok && uri != null) {
            onStageUris(listOf(uri), MediaKind.PHOTO)
            onShowMessage("Photo captured & staged for Product Upload")
        }
    }

    val recordVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { ok ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (ok && uri != null) {
            onStageUris(listOf(uri), MediaKind.VIDEO)
            onShowMessage("Video recorded & staged for Product Upload")
        }
    }

    val galleryMultiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, null)
        }
    }

    val galleryVideoOnlyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, MediaKind.VIDEO)
        }
    }

    val fileManagerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, null)
        }
    }

    val audioFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, MediaKind.AUDIO)
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshTick++
        if (granted) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
            pendingCaptureUri = out
            takePhotoLauncher.launch(out)
        } else {
            deniedGuideMessage = "Camera permission is denied. Enable Camera in Device Settings to capture product photos."
        }
    }

    val videoPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        refreshTick++
        val cOk = results[Manifest.permission.CAMERA] == true
        val mOk = results[Manifest.permission.RECORD_AUDIO] == true
        if (cOk && mOk) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.VIDEO)
            pendingCaptureUri = out
            recordVideoLauncher.launch(out)
        } else {
            deniedGuideMessage = "Camera & Microphone permissions are needed to record product videos. Enable them in Device Settings or pick a video from Gallery."
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshTick++
        if (granted) {
            voiceRecorder.startRecording()
                .onSuccess { isRecordingAudio = true }
                .onFailure { onShowMessage(it.message ?: "Unable to start microphone") }
        } else {
            deniedGuideMessage = "Microphone permission is denied. Enable Microphone in Device Settings or upload an audio file from storage."
        }
    }

    if (showVideoChoiceDialog) {
        AlertDialog(
            onDismissRequest = { showVideoChoiceDialog = false },
            icon = { Icon(Icons.Outlined.Videocam, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Video Access") },
            text = { Text("Record a new product video with camera or select an existing video from your Gallery.") },
            confirmButton = {
                Button(
                    onClick = {
                        showVideoChoiceDialog = false
                        val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.VIDEO)
                        pendingCaptureUri = out
                        recordVideoLauncher.launch(out)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                ) { Text("Record Video", color = Color.White) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showVideoChoiceDialog = false
                        galleryVideoOnlyLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    }
                ) { Text("Select Video") }
            }
        )
    }

    if (showAudioChoiceDialog) {
        AlertDialog(
            onDismissRequest = { showAudioChoiceDialog = false },
            icon = { Icon(Icons.Outlined.Mic, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Audio Access") },
            text = { Text("Record product voice audio using your microphone or upload an existing audio file.") },
            confirmButton = {
                Button(
                    onClick = {
                        showAudioChoiceDialog = false
                        voiceRecorder.startRecording()
                            .onSuccess { isRecordingAudio = true }
                            .onFailure { onShowMessage(it.message ?: "Unable to start microphone") }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                ) { Text("Record Audio", color = Color.White) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAudioChoiceDialog = false
                        audioFileLauncher.launch(arrayOf("audio/*"))
                    }
                ) { Text("Upload Audio File") }
            }
        )
    }

    deniedGuideMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { deniedGuideMessage = null },
            icon = { Icon(Icons.Outlined.Settings, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Permission Required") },
            text = { Text(msg, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(
                    onClick = {
                        deniedGuideMessage = null
                        openAppPermissionSettings(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                ) { Text("Open Device Settings", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { deniedGuideMessage = null }) { Text("Close") }
            }
        )
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("media_access_permissions_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Media Access & Permissions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MagentaPrimary
            )
            Text(
                text = "Quick access for Product Upload & Listing. Tap any option to grant permission or attach media.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            // 1. Camera Access
            MediaAccessOptionRow(
                icon = Icons.Outlined.PhotoCamera,
                title = "Camera Access",
                subtitle = "Capture product photos directly",
                status = cameraStatus,
                testTag = "media_access_camera_row",
                openSettingsTag = "open_settings_camera_btn",
                onClick = {
                    if (camGranted) {
                        val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
                        pendingCaptureUri = out
                        takePhotoLauncher.launch(out)
                    } else {
                        onMarkPermissionRequested(true, false)
                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                onOpenSettings = { openAppPermissionSettings(context) }
            )

            // 2. Video Access
            MediaAccessOptionRow(
                icon = Icons.Outlined.Videocam,
                title = "Video Access",
                subtitle = "Record or select product videos",
                status = videoStatus,
                testTag = "media_access_video_row",
                openSettingsTag = "open_settings_video_btn",
                onClick = {
                    if (camGranted && micGranted) {
                        showVideoChoiceDialog = true
                    } else {
                        onMarkPermissionRequested(true, true)
                        videoPermLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                    }
                },
                onOpenSettings = { openAppPermissionSettings(context) }
            )

            // 3. Audio Access
            MediaAccessOptionRow(
                icon = Icons.Outlined.Mic,
                title = "Audio Access",
                subtitle = "Record voice notes or upload audio",
                status = audioStatus,
                testTag = "media_access_audio_row",
                openSettingsTag = "open_settings_audio_btn",
                onClick = {
                    if (micGranted) {
                        showAudioChoiceDialog = true
                    } else {
                        onMarkPermissionRequested(false, true)
                        audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onOpenSettings = { openAppPermissionSettings(context) }
            )

            // Live audio recording strip if user started recording from Audio Access
            if (isRecordingAudio) {
                Surface(
                    color = ErrorRed.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(ErrorRed)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Recording Product Audio", fontWeight = FontWeight.Bold, color = ErrorRed, fontSize = 13.sp)
                            Text(
                                "Elapsed: ${MediaStorageHelper.formatDuration(recordingSeconds * 1000L)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        TextButton(
                            onClick = {
                                isRecordingAudio = false
                                voiceRecorder.cancelRecording()
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("Cancel", color = TextSecondary) }
                        Button(
                            onClick = {
                                isRecordingAudio = false
                                voiceRecorder.stopAndSave()
                                    .onSuccess {
                                        onStageRecordedAudio(it)
                                        onShowMessage("Audio saved to Product Upload")
                                    }
                                    .onFailure { onShowMessage(it.message ?: "Failed to save audio") }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("Save", color = Color.White) }
                    }
                }
            }

            // 4. Gallery Access
            MediaAccessOptionRow(
                icon = Icons.Outlined.PhotoLibrary,
                title = "Gallery Access",
                subtitle = "Upload photos & videos from gallery",
                status = galleryStatus,
                testTag = "media_access_gallery_row",
                onClick = {
                    galleryMultiLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                onOpenSettings = { openAppPermissionSettings(context) }
            )

            // 5. File Access
            MediaAccessOptionRow(
                icon = Icons.Outlined.FolderOpen,
                title = "File Access",
                subtitle = "Browse documents, images, video & audio",
                status = fileStatus,
                testTag = "media_access_file_row",
                onClick = {
                    fileManagerLauncher.launch(arrayOf("image/*", "video/*", "audio/*", "application/pdf", "text/*"))
                },
                onOpenSettings = { openAppPermissionSettings(context) }
            )

            if (onOpenProductUpload != null) {
                Button(
                    onClick = onOpenProductUpload,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_open_public_upload_btn")
                ) {
                    Icon(Icons.Outlined.Storefront, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (stagedCount > 0) "Open Product Listing & Publish ($stagedCount Staged)"
                        else "Upload & Publish New Public Product",
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaAccessOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    status: PermissionAccessStatus,
    testTag: String,
    openSettingsTag: String? = null,
    onClick: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val (badgeBg, badgeFg) = when (status) {
        PermissionAccessStatus.ALLOWED -> SuccessContainer to SuccessGreen
        PermissionAccessStatus.DENIED -> Color(0xFFFEE2E2) to ErrorRed
        PermissionAccessStatus.NOT_GRANTED -> Color(0xFFFEF3C7) to WarningAmber
    }

    Surface(
        color = BackgroundSoft,
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MagentaLightContainer)
                ) {
                    Icon(icon, contentDescription = title, tint = MagentaPrimary, modifier = Modifier.size(20.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = status.label,
                        color = badgeFg,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (status == PermissionAccessStatus.DENIED) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Permission denied in Android",
                        style = MaterialTheme.typography.labelSmall,
                        color = ErrorRed
                    )
                    OutlinedButton(
                        onClick = onOpenSettings,
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (openSettingsTag != null) Modifier.testTag(openSettingsTag) else Modifier)
                    ) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Open Settings", tint = ErrorRed, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open Settings", color = ErrorRed, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

fun openAppPermissionSettings(context: Context) {
    try {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
