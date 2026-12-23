package com.example.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.Settings
import android.widget.MediaController
import android.widget.VideoView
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.local.MediaAssetEntity
import com.example.media.CopiedMediaInfo
import com.example.media.MediaKind
import com.example.media.MediaStorageHelper
import com.example.media.PermissionAccessStatus
import com.example.media.UploadStatus
import com.example.media.VoiceAudioRecorder
import com.example.media.resolvePermissionStatus
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MediaUploadStudioCard(
    assets: List<MediaAssetEntity>,
    onStageUris: (List<Uri>, MediaKind?) -> Unit,
    onStageRecordedAudio: (CopiedMediaInfo) -> Unit,
    onUploadAll: () -> Unit,
    onCancelUpload: (Long) -> Unit,
    onRetryUpload: (Long) -> Unit,
    onReplaceAsset: (Long, Uri) -> Unit,
    onDeleteAsset: (MediaAssetEntity) -> Unit,
    onShowMessage: (String) -> Unit,
    cameraEnabled: Boolean = true,
    galleryEnabled: Boolean = true,
    fileManagerEnabled: Boolean = true,
    videoRecordEnabled: Boolean = true,
    audioRecordEnabled: Boolean = true,
    onConfirmPublishPublicly: ((List<Long>) -> Unit)? = null,
    onMarkPermissionRequested: (camera: Boolean, mic: Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is android.app.Activity) break
            ctx = ctx.baseContext
        }
        ctx as? android.app.Activity
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshTick by remember { mutableIntStateOf(0) }
    var permCameraRequested by remember { mutableStateOf(false) }
    var permMicRequested by remember { mutableStateOf(false) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var replaceTargetId by remember { mutableStateOf<Long?>(null) }
    var previewAsset by remember { mutableStateOf<MediaAssetEntity?>(null) }
    var permissionGuideText by remember { mutableStateOf<String?>(null) }
    var deniedInlineMessage by remember { mutableStateOf<String?>(null) }
    var showConfirmPublicDialog by remember { mutableStateOf(false) }
    var showMediaAccessSheet by remember { mutableStateOf(false) }

    // Voice Audio Recording State
    val voiceRecorder = remember { VoiceAudioRecorder(context) }
    var isRecordingAudio by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.cancelRecording()
        }
    }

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

    val cameraStatus = resolvePermissionStatus(camGranted, permCameraRequested, camRationale)
    val videoStatus = resolvePermissionStatus(camGranted && micGranted, permCameraRequested || permMicRequested, camRationale || micRationale)
    val audioStatus = resolvePermissionStatus(micGranted, permMicRequested, micRationale)
    // Play-policy compliant: Android Photo Picker & SAF File Manager require zero runtime storage permissions.
    val galleryStatus = PermissionAccessStatus.ALLOWED
    val fileManagerStatus = PermissionAccessStatus.ALLOWED

    LaunchedEffect(camGranted, micGranted) {
        if (camGranted && micGranted) {
            deniedInlineMessage = null
        }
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

    // Launchers
    val galleryImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, MediaKind.PHOTO)
        }
    }

    val galleryVideosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, MediaKind.VIDEO)
        }
    }

    val audioFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, MediaKind.AUDIO)
        }
    }

    val fileManagerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageUris(uris, null)
        }
    }

    val replaceFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val id = replaceTargetId
        replaceTargetId = null
        if (uri != null && id != null) {
            onReplaceAsset(id, uri)
        }
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (ok && uri != null) {
            onStageUris(listOf(uri), MediaKind.PHOTO)
        }
    }

    val recordVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { ok ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (ok && uri != null) {
            onStageUris(listOf(uri), MediaKind.VIDEO)
        }
    }

    val allowAllPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permCameraRequested = true
        permMicRequested = true
        refreshTick++
        val camOk = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val micOk = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (camOk && micOk) {
            deniedInlineMessage = null
            onShowMessage("All media access permissions granted!")
        } else {
            val missing = buildList {
                if (!camOk) add("Camera")
                if (!micOk) add("Microphone")
            }.joinToString(" & ")
            val msg = "$missing permission was denied. Open Settings > Apps > Permissions to enable it, or use Gallery / File Manager."
            deniedInlineMessage = msg
            permissionGuideText = msg
        }
    }

    val photoPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permCameraRequested = true
        refreshTick++
        if (granted) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
            pendingCaptureUri = out
            takePhotoLauncher.launch(out)
        } else {
            val msg = "Camera permission is required to capture product photos. Enable Camera in Application Settings > Permissions or select photos from Gallery / File Manager."
            deniedInlineMessage = msg
            permissionGuideText = msg
        }
    }

    val videoPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        permCameraRequested = true
        permMicRequested = true
        refreshTick++
        val camOk = results[Manifest.permission.CAMERA] == true
        val micOk = results[Manifest.permission.RECORD_AUDIO] == true
        if (camOk && micOk) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.VIDEO)
            pendingCaptureUri = out
            recordVideoLauncher.launch(out)
        } else {
            val msg = "Camera and Microphone permissions are required to record videos with audio. Enable both in Application Settings > Permissions or pick videos from Gallery."
            deniedInlineMessage = msg
            permissionGuideText = msg
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permMicRequested = true
        refreshTick++
        if (granted) {
            voiceRecorder.startRecording()
                .onSuccess { isRecordingAudio = true }
                .onFailure { onShowMessage(it.message ?: "Unable to start microphone recording") }
        } else {
            val msg = "Microphone permission is required to record product audio. Enable Microphone in Application Settings > Permissions or select an audio file."
            deniedInlineMessage = msg
            permissionGuideText = msg
        }
    }

    fun startPhotoCapture() {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasCam) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
            pendingCaptureUri = out
            takePhotoLauncher.launch(out)
        } else {
            permCameraRequested = true
            onMarkPermissionRequested(true, false)
            photoPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun startVideoCapture() {
        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasCam && hasMic) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.VIDEO)
            pendingCaptureUri = out
            recordVideoLauncher.launch(out)
        } else {
            permCameraRequested = true
            permMicRequested = true
            onMarkPermissionRequested(true, true)
            videoPermLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    fun startAudioRecording() {
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            voiceRecorder.startRecording()
                .onSuccess { isRecordingAudio = true }
                .onFailure { onShowMessage(it.message ?: "Unable to start microphone recording") }
        } else {
            permMicRequested = true
            onMarkPermissionRequested(false, true)
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun requestAllAccessPermissions() {
        val missing = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO)
        }
        if (missing.isEmpty()) {
            deniedInlineMessage = null
            onShowMessage("All Access granted: Camera, Video, Audio, Gallery & File Manager are ready.")
        } else {
            onMarkPermissionRequested(
                missing.contains(Manifest.permission.CAMERA),
                missing.contains(Manifest.permission.RECORD_AUDIO)
            )
            allowAllPermLauncher.launch(missing.toTypedArray())
        }
    }

    permissionGuideText?.let { guide ->
        AlertDialog(
            onDismissRequest = { permissionGuideText = null },
            icon = { Icon(Icons.Outlined.Security, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Permission Needed") },
            text = { Text(guide, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(
                    onClick = {
                        permissionGuideText = null
                        try {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                ) { Text("Open Settings") }
            },
            dismissButton = {
                TextButton(onClick = { permissionGuideText = null }) { Text("Close") }
            }
        )
    }

    previewAsset?.let { currentPreview ->
        MediaPreviewDialog(
            asset = currentPreview,
            onDismiss = { previewAsset = null }
        )
    }

    if (showConfirmPublicDialog && onConfirmPublishPublicly != null) {
        val draftIds = assets.filter { it.status == UploadStatus.UPLOADED.name && !it.isPublicPublished }.map { it.id }
        AlertDialog(
            onDismissRequest = { showConfirmPublicDialog = false },
            icon = { Icon(Icons.Outlined.Public, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Confirm Public Media Publishing") },
            text = {
                Text(
                    "Publish ${draftIds.size} uploaded media item(s) to the public Community & Video Showcase so everyone using the app can view and play them?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmPublicDialog = false
                        onConfirmPublishPublicly(draftIds)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.testTag("confirm_publish_media_btn")
                ) {
                    Text("Confirm & Publish", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmPublicDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showMediaAccessSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMediaAccessSheet = false },
            containerColor = SurfaceWhite,
            modifier = Modifier.testTag("camera_media_access_sheet")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Camera & Media Access",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MagentaPrimary
                )
                Text(
                    "Choose any capture, recording, gallery, or file action below",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(Modifier.height(2.dp))

                MediaActionSheetRow(
                    icon = Icons.Outlined.PhotoCamera,
                    title = "Take Photos using Camera",
                    subtitle = "Capture high-quality product photos",
                    enabled = cameraEnabled,
                    testTag = "media_action_take_photo",
                    onClick = {
                        showMediaAccessSheet = false
                        if (cameraEnabled) startPhotoCapture()
                        else onShowMessage("Camera is turned off in Settings > Media Upload Options.")
                    }
                )
                MediaActionSheetRow(
                    icon = Icons.Outlined.Videocam,
                    title = "Record Videos",
                    subtitle = "Capture product demo videos with audio",
                    enabled = videoRecordEnabled,
                    testTag = "media_action_record_video",
                    onClick = {
                        showMediaAccessSheet = false
                        if (videoRecordEnabled) startVideoCapture()
                        else onShowMessage("Video Recording is turned off in Settings > Media Upload Options.")
                    }
                )
                MediaActionSheetRow(
                    icon = Icons.Outlined.PhotoLibrary,
                    title = "Select Photos from Gallery",
                    subtitle = "Pick one or more photos from your gallery",
                    enabled = galleryEnabled,
                    testTag = "media_action_pick_photos",
                    onClick = {
                        showMediaAccessSheet = false
                        if (galleryEnabled) {
                            galleryImagesLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        } else {
                            onShowMessage("Gallery is turned off in Settings > Media Upload Options.")
                        }
                    }
                )
                MediaActionSheetRow(
                    icon = Icons.Outlined.VideoLibrary,
                    title = "Select Videos from Gallery",
                    subtitle = "Pick existing videos from your gallery",
                    enabled = galleryEnabled,
                    testTag = "media_action_pick_videos",
                    onClick = {
                        showMediaAccessSheet = false
                        if (galleryEnabled) {
                            galleryVideosLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        } else {
                            onShowMessage("Gallery is turned off in Settings > Media Upload Options.")
                        }
                    }
                )
                MediaActionSheetRow(
                    icon = Icons.Outlined.FolderOpen,
                    title = "Browse and Select Files",
                    subtitle = "Images, videos, audio, PDFs & documents",
                    enabled = fileManagerEnabled,
                    testTag = "media_action_browse_files",
                    onClick = {
                        showMediaAccessSheet = false
                        if (fileManagerEnabled) {
                            fileManagerLauncher.launch(arrayOf("image/*", "video/*", "audio/*", "application/pdf", "text/*"))
                        } else {
                            onShowMessage("File Manager is turned off in Settings > Media Access.")
                        }
                    }
                )
                MediaActionSheetRow(
                    icon = Icons.Outlined.Mic,
                    title = "Record Audio",
                    subtitle = "Record a voice note using your microphone",
                    enabled = audioRecordEnabled && !isRecordingAudio,
                    testTag = "media_action_record_audio",
                    onClick = {
                        showMediaAccessSheet = false
                        if (!audioRecordEnabled) {
                            onShowMessage("Audio Recording is turned off in Settings > Media Upload Options.")
                        } else if (!isRecordingAudio) {
                            startAudioRecording()
                        }
                    }
                )
                MediaActionSheetRow(
                    icon = Icons.Outlined.AudioFile,
                    title = "Select Audio Files",
                    subtitle = "Choose saved MP3, WAV or M4A audio files",
                    enabled = fileManagerEnabled,
                    testTag = "media_action_select_audio",
                    onClick = {
                        showMediaAccessSheet = false
                        if (fileManagerEnabled) {
                            audioFileLauncher.launch(arrayOf("audio/*"))
                        } else {
                            onShowMessage("File Manager is turned off in Settings > Media Access.")
                        }
                    }
                )
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("media_upload_studio_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Media Upload Studio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MagentaPrimary
                    )
                    Text(
                        "Capture, record, preview & upload original-quality photos, videos & audio",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                if (assets.isNotEmpty()) {
                    Surface(color = MagentaLightContainer, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "${assets.count { it.status == UploadStatus.UPLOADED.name }}/${assets.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MagentaPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // ALL ACCESS section (Camera, Video, Audio, Gallery, File Manager)
            Surface(
                color = BackgroundSoft,
                border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.28f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("media_all_access_section")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.VerifiedUser,
                                contentDescription = "All Access",
                                tint = MagentaPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "ALL ACCESS",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MagentaPrimary
                            )
                        }
                        if (camGranted && micGranted) {
                            Surface(color = SuccessContainer, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    "All Ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SuccessGreen,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    // Camera, Video & Audio quick access row grouped at the top
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        QuickTopAccessTile(
                            icon = Icons.Outlined.PhotoCamera,
                            label = "Camera",
                            granted = camGranted,
                            modifier = Modifier.weight(1f),
                            onClick = { if (cameraEnabled) startPhotoCapture() else onShowMessage("Camera is turned off in Settings.") }
                        )
                        QuickTopAccessTile(
                            icon = Icons.Outlined.Videocam,
                            label = "Video",
                            granted = camGranted && micGranted,
                            modifier = Modifier.weight(1f),
                            onClick = { if (videoRecordEnabled) startVideoCapture() else onShowMessage("Video Recording is turned off in Settings.") }
                        )
                        QuickTopAccessTile(
                            icon = Icons.Outlined.Mic,
                            label = "Audio File",
                            granted = micGranted,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                if (fileManagerEnabled) audioFileLauncher.launch(arrayOf("audio/*"))
                                else onShowMessage("File Manager is turned off in Settings.")
                            }
                        )
                    }

                    // Compact list of all 5 required media access permissions
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        AccessPermissionPill("Camera Access", cameraStatus)
                        AccessPermissionPill("Video Access", videoStatus)
                        AccessPermissionPill("Audio Access", audioStatus)
                        AccessPermissionPill("Gallery Access", galleryStatus)
                        AccessPermissionPill("File Manager Access", fileManagerStatus)
                    }

                    if (!deniedInlineMessage.isNullOrBlank()) {
                        Surface(
                            color = Color(0xFFFEE2E2),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = deniedInlineMessage!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ErrorRed,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { openAppPermissionSettings(context) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Settings", color = ErrorRed, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    // Single "Allow All Access" button
                    Button(
                        onClick = { requestAllAccessPermissions() },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("allow_all_access_btn")
                    ) {
                        Icon(Icons.Outlined.LockOpen, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (camGranted && micGranted) "All Access Enabled" else "Allow All Access",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Single unified "Camera & Media Access" button opening all 7 features
                    OutlinedButton(
                        onClick = { showMediaAccessSheet = true },
                        border = BorderStroke(1.2.dp, MagentaPrimary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("camera_media_access_btn")
                    ) {
                        Icon(Icons.Outlined.PermMedia, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Camera & Media Access", color = MagentaPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Live Audio Recording Panel
            if (isRecordingAudio) {
                Surface(
                    color = ErrorRed.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_recording_panel")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(ErrorRed)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Recording Audio...", fontWeight = FontWeight.Bold, color = ErrorRed, fontSize = 13.sp)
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
                        ) {
                            Text("Cancel", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                isRecordingAudio = false
                                voiceRecorder.stopAndSave()
                                    .onSuccess { onStageRecordedAudio(it) }
                                    .onFailure { onShowMessage(it.message ?: "Failed to save recording") }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_audio_recording_btn")
                        ) {
                            Text("Save", color = Color.White)
                        }
                    }
                }
            }

            if (assets.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    assets.forEach { asset ->
                        MediaQueueRow(
                            asset = asset,
                            onPreview = { previewAsset = asset },
                            onReplace = {
                                replaceTargetId = asset.id
                                replaceFileLauncher.launch(arrayOf("image/*", "video/*", "audio/*", "application/pdf", "text/*"))
                            },
                            onCancel = { onCancelUpload(asset.id) },
                            onRetry = { onRetryUpload(asset.id) },
                            onDelete = { onDeleteAsset(asset) }
                        )
                    }
                }

                val hasPending = assets.any {
                    it.status == UploadStatus.QUEUED.name ||
                        it.status == UploadStatus.FAILED.name ||
                        it.status == UploadStatus.CANCELLED.name
                }
                if (hasPending) {
                    Button(
                        onClick = onUploadAll,
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("upload_all_media_btn")
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("Upload Pending Media", color = Color.White)
                    }
                }

                val readyUnpublished = assets.filter {
                    it.status == UploadStatus.UPLOADED.name && !it.isPublicPublished
                }
                if (readyUnpublished.isNotEmpty() && onConfirmPublishPublicly != null) {
                    Button(
                        onClick = { showConfirmPublicDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("request_publish_media_btn")
                    ) {
                        Icon(Icons.Outlined.Public, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("Confirm & Publish ${readyUnpublished.size} Media Publicly", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaQueueRow(
    asset: MediaAssetEntity,
    onPreview: () -> Unit,
    onReplace: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = BackgroundSoft,
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("media_asset_row_${asset.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MagentaLightContainer)
                        .clickable(onClick = onPreview)
                ) {
                    when (asset.mediaType) {
                        MediaKind.PHOTO.name -> {
                            AsyncImage(
                                model = Uri.parse(asset.localUri),
                                contentDescription = "Preview ${asset.fileName}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        MediaKind.VIDEO.name -> {
                            Icon(Icons.Outlined.PlayCircle, contentDescription = "Play video ${asset.fileName}", tint = MagentaPrimary, modifier = Modifier.size(30.dp))
                        }
                        MediaKind.DOCUMENT.name -> {
                            Icon(Icons.Outlined.Description, contentDescription = "View document ${asset.fileName}", tint = MagentaPrimary, modifier = Modifier.size(30.dp))
                        }
                        else -> {
                            Icon(Icons.Outlined.GraphicEq, contentDescription = "Play audio ${asset.fileName}", tint = MagentaPrimary, modifier = Modifier.size(30.dp))
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        asset.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val dur = MediaStorageHelper.formatDuration(asset.durationMs)
                    val metaText = buildString {
                        append(asset.mediaType)
                        append(" • ")
                        append(MediaStorageHelper.formatFileSize(asset.fileSizeBytes))
                        if (dur.isNotEmpty()) {
                            append(" • ")
                            append(dur)
                        }
                    }
                    Text(metaText, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    val statusColor = when (asset.status) {
                        UploadStatus.UPLOADED.name -> SuccessGreen
                        UploadStatus.FAILED.name -> ErrorRed
                        UploadStatus.CANCELLED.name -> WarningAmber
                        else -> MagentaPrimary
                    }
                    Text(
                        text = if (asset.status == UploadStatus.UPLOADING.name) {
                            "Uploading ${asset.progressPercent}%"
                        } else {
                            asset.status
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPreview) {
                        Icon(
                            imageVector = if (asset.mediaType == MediaKind.PHOTO.name) Icons.Outlined.Visibility else Icons.Outlined.PlayArrow,
                            contentDescription = "Preview ${asset.fileName}",
                            tint = MagentaPrimary
                        )
                    }
                    IconButton(onClick = onReplace) {
                        Icon(Icons.Outlined.SwapHoriz, contentDescription = "Replace ${asset.fileName}", tint = TextSecondary)
                    }
                    if (asset.status == UploadStatus.UPLOADING.name) {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Outlined.Cancel, contentDescription = "Cancel upload", tint = WarningAmber)
                        }
                    } else if (asset.status == UploadStatus.FAILED.name || asset.status == UploadStatus.CANCELLED.name) {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Retry upload", tint = MagentaPrimary)
                        }
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${asset.fileName}", tint = ErrorRed)
                    }
                }
            }

            if (asset.status == UploadStatus.UPLOADING.name || asset.status == UploadStatus.QUEUED.name) {
                LinearProgressIndicator(
                    progress = { (asset.progressPercent / 100f).coerceIn(0f, 1f) },
                    color = MagentaPrimary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (!asset.errorMessage.isNullOrBlank()) {
                Text(
                    asset.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = ErrorRed
                )
            }
        }
    }
}

@Composable
fun MediaAssetPreviewStrip(
    assets: List<MediaAssetEntity>,
    title: String = "Product Media Gallery (Photos, Videos & Audio)"
) {
    if (assets.isEmpty()) return
    var activeAsset by remember { mutableStateOf<MediaAssetEntity?>(null) }

    activeAsset?.let {
        MediaPreviewDialog(asset = it, onDismiss = { activeAsset = null })
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            assets.take(6).forEach { asset ->
                Surface(
                    onClick = { activeAsset = asset },
                    color = BackgroundSoft,
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .size(width = 96.dp, height = 88.dp)
                        .testTag("product_media_tile_${asset.id}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(6.dp)
                    ) {
                        when (asset.mediaType) {
                            MediaKind.PHOTO.name -> {
                                AsyncImage(
                                    model = Uri.parse(asset.localUri),
                                    contentDescription = asset.fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                            }
                            MediaKind.VIDEO.name -> {
                                Icon(Icons.Outlined.PlayCircle, contentDescription = "Play Video", tint = MagentaPrimary, modifier = Modifier.size(32.dp))
                            }
                            MediaKind.DOCUMENT.name -> {
                                Icon(Icons.Outlined.Description, contentDescription = "Open Document", tint = MagentaPrimary, modifier = Modifier.size(32.dp))
                            }
                            else -> {
                                Icon(Icons.Outlined.Audiotrack, contentDescription = "Play Audio", tint = MagentaPrimary, modifier = Modifier.size(32.dp))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            asset.mediaType,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MediaPreviewDialog(
    asset: MediaAssetEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(16.dp)
                .testTag("media_preview_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(asset.fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${asset.mediaType} • ${MediaStorageHelper.formatFileSize(asset.fileSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close preview")
                    }
                }

                when (asset.mediaType) {
                    MediaKind.PHOTO.name -> {
                        AsyncImage(
                            model = Uri.parse(asset.localUri),
                            contentDescription = asset.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 200.dp, max = 380.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BackgroundSoft)
                        )
                    }

                    MediaKind.VIDEO.name -> {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val controller = MediaController(ctx)
                                    controller.setAnchorView(this)
                                    setMediaController(controller)
                                    setVideoURI(Uri.parse(asset.localUri))
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = false
                                        start()
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }

                    MediaKind.DOCUMENT.name -> {
                        Surface(
                            color = BackgroundSoft,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(44.dp))
                                Text(asset.fileName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${asset.mimeType} • ${MediaStorageHelper.formatFileSize(asset.fileSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            val file = Uri.parse(asset.localUri).path?.let { java.io.File(it) }
                                            if (file != null && file.exists()) {
                                                val contentUri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    file
                                                )
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(contentUri, asset.mimeType)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(intent)
                                            }
                                        } catch (_: Exception) {
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Open Document", color = MagentaPrimary)
                                }
                            }
                        }
                    }

                    else -> {
                        AudioPlayerPreviewBox(localUri = asset.localUri, durationMs = asset.durationMs)
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text("Close Preview", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun AudioPlayerPreviewBox(localUri: String, durationMs: Long) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var totalMs by remember { mutableIntStateOf(durationMs.toInt().coerceAtLeast(1000)) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val player = remember(localUri) {
        try {
            MediaPlayer().apply {
                setDataSource(context, Uri.parse(localUri))
                prepare()
                totalMs = duration.coerceAtLeast(1000)
                setOnCompletionListener {
                    isPlaying = false
                    positionMs = 0
                }
            }
        } catch (t: Throwable) {
            errorMsg = t.message ?: "Unable to load audio player"
            null
        }
    }

    DisposableEffect(player) {
        onDispose {
            try {
                player?.stop()
                player?.release()
            } catch (_: Throwable) {
            }
        }
    }

    LaunchedEffect(isPlaying, player) {
        while (isPlaying && player != null) {
            positionMs = try {
                player.currentPosition
            } catch (_: Throwable) {
                positionMs
            }
            delay(250L)
        }
    }

    Surface(
        color = MagentaLightContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (errorMsg != null) {
                Text(errorMsg!!, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledIconButton(
                        onClick = {
                            if (player == null) return@FilledIconButton
                            if (isPlaying) {
                                player.pause()
                                isPlaying = false
                            } else {
                                player.start()
                                isPlaying = true
                            }
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = MagentaPrimary),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (isPlaying) "Pause Audio" else "Play Audio",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        LinearProgressIndicator(
                            progress = { (positionMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f) },
                            color = MagentaPrimary,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${MediaStorageHelper.formatDuration(positionMs.toLong()).ifEmpty { "00:00" }} / ${MediaStorageHelper.formatDuration(totalMs.toLong()).ifEmpty { "00:00" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTopAccessTile(
    icon: ImageVector,
    label: String,
    granted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SurfaceWhite,
        border = BorderStroke(1.dp, if (granted) SuccessGreen.copy(alpha = 0.5f) else CardBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.heightIn(min = 52.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (granted) SuccessGreen else MagentaPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AccessPermissionPill(
    label: String,
    status: PermissionAccessStatus
) {
    val (bg, fg) = when (status) {
        PermissionAccessStatus.ALLOWED -> SuccessContainer to SuccessGreen
        PermissionAccessStatus.DENIED -> Color(0xFFFEE2E2) to ErrorRed
        PermissionAccessStatus.NOT_GRANTED -> Color(0xFFFEF3C7) to WarningAmber
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = when (status) {
                    PermissionAccessStatus.ALLOWED -> Icons.Outlined.CheckCircle
                    PermissionAccessStatus.DENIED -> Icons.Outlined.ErrorOutline
                    PermissionAccessStatus.NOT_GRANTED -> Icons.Outlined.Schedule
                },
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "$label • ${status.label}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MediaActionSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = true,
        color = BackgroundSoft,
        border = BorderStroke(1.dp, if (enabled) CardBorder else CardBorder.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (enabled) MagentaLightContainer else CardBorder.copy(alpha = 0.4f))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (enabled) MagentaPrimary else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) TextPrimary else TextSecondary,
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
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = if (enabled) MagentaPrimary else TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

