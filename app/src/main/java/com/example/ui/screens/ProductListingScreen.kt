package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.MediaAssetEntity
import com.example.data.local.ProductEntity
import com.example.media.MediaKind
import com.example.media.MediaStorageHelper
import com.example.media.ProductListingValidation
import com.example.media.ProductListingValidator
import com.example.media.UploadStatus
import com.example.ui.components.MediaAccessPermissionsCard
import com.example.ui.components.MediaPreviewDialog
import com.example.ui.components.MediaUploadStudioCard
import com.example.ui.components.openAppPermissionSettings
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProductListingScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onViewCatalog: () -> Unit
) {
    val context = LocalContext.current
    val mediaAssets by viewModel.mediaAssets.collectAsStateWithLifecycle()
    val drafts by viewModel.draftProducts.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val supplierProfile by viewModel.supplierProfile.collectAsStateWithLifecycle()

    var editingDraftId by remember { mutableStateOf<Long?>(null) }
    var productName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Sarees & Ethnic") }
    var description by remember { mutableStateOf("") }
    var priceInput by remember { mutableStateOf("") }
    var discountPriceInput by remember { mutableStateOf("") }
    var stockInput by remember { mutableStateOf("10") }
    var specifications by remember { mutableStateOf("") }
    var tagsInput by remember { mutableStateOf("") }
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()

    var validationError by remember { mutableStateOf<String?>(null) }
    var permissionGuideText by remember { mutableStateOf<String?>(null) }
    var publishedTitle by remember { mutableStateOf<String?>(null) }
    var draftSavedMessage by remember { mutableStateOf<String?>(null) }
    var previewAsset by remember { mutableStateOf<MediaAssetEntity?>(null) }
    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var replaceTargetId by remember { mutableStateOf<Long?>(null) }

    val listingMedia = remember(mediaAssets, editingDraftId) {
        mediaAssets.filter { asset ->
            asset.productId == null || (editingDraftId != null && asset.productId == editingDraftId)
        }
    }
    val productImages = remember(listingMedia) {
        listingMedia.filter { it.mediaType == MediaKind.PHOTO.name }
    }
    val productVideos = remember(listingMedia) {
        listingMedia.filter { it.mediaType == MediaKind.VIDEO.name }
    }
    val productAudio = remember(listingMedia) {
        listingMedia.filter { it.mediaType == MediaKind.AUDIO.name }
    }
    var showStudioPermissions by remember { mutableStateOf(false) }

    // Launchers
    val galleryMultiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12)
    ) { uris ->
        if (uris.isNotEmpty()) {
            validationError = null
            viewModel.stageMediaUris(uris, forcedKind = null, productId = editingDraftId)
        }
    }

    val galleryImagesOnlyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            validationError = null
            viewModel.stageMediaUris(uris, forcedKind = MediaKind.PHOTO, productId = editingDraftId)
        }
    }

    val galleryVideosOnlyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 6)
    ) { uris ->
        if (uris.isNotEmpty()) {
            validationError = null
            viewModel.stageMediaUris(uris, forcedKind = MediaKind.VIDEO, productId = editingDraftId)
        }
    }

    val fileManagerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            validationError = null
            viewModel.stageMediaUris(uris, forcedKind = null, productId = editingDraftId)
        }
    }

    val replaceMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val id = replaceTargetId
        replaceTargetId = null
        if (uri != null && id != null) {
            validationError = null
            viewModel.replaceMediaAsset(id, uri)
        }
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (ok && uri != null) {
            validationError = null
            viewModel.stageMediaUris(listOf(uri), forcedKind = MediaKind.PHOTO, productId = editingDraftId)
        }
    }

    val recordVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { ok ->
        val uri = pendingCaptureUri
        pendingCaptureUri = null
        if (ok && uri != null) {
            validationError = null
            viewModel.stageMediaUris(listOf(uri), forcedKind = MediaKind.VIDEO, productId = editingDraftId)
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
            pendingCaptureUri = out
            takePhotoLauncher.launch(out)
        } else {
            permissionGuideText = "Camera permission is needed to take product photos. Enable Camera in Device Settings or choose photos from Gallery."
        }
    }

    val videoPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val camOk = results[Manifest.permission.CAMERA] == true
        val micOk = results[Manifest.permission.RECORD_AUDIO] == true
        if (camOk && micOk) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.VIDEO)
            pendingCaptureUri = out
            recordVideoLauncher.launch(out)
        } else {
            permissionGuideText = "Camera & Microphone permissions are needed to record product videos. Enable them in Device Settings or pick videos from Gallery."
        }
    }

    fun openCameraForPhoto() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
            pendingCaptureUri = out
            takePhotoLauncher.launch(out)
        } else {
            viewModel.markMediaPermissionRequested(camera = true, mic = false)
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun openCameraForVideo() {
        val camOk = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (camOk && micOk) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.VIDEO)
            pendingCaptureUri = out
            recordVideoLauncher.launch(out)
        } else {
            viewModel.markMediaPermissionRequested(camera = true, mic = true)
            videoPermLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    fun clearForm() {
        editingDraftId = null
        productName = ""
        category = "Sarees & Ethnic"
        description = ""
        priceInput = ""
        discountPriceInput = ""
        stockInput = "10"
        specifications = ""
        tagsInput = ""
        validationError = null
    }

    previewAsset?.let { current ->
        MediaPreviewDialog(asset = current, onDismiss = { previewAsset = null })
    }

    permissionGuideText?.let { guide ->
        AlertDialog(
            onDismissRequest = { permissionGuideText = null },
            icon = { Icon(Icons.Outlined.Security, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Permission Required") },
            text = { Text(guide, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(
                    onClick = {
                        permissionGuideText = null
                        openAppPermissionSettings(context)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                ) { Text("Open Settings", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { permissionGuideText = null }) { Text("Close") }
            }
        )
    }

    publishedTitle?.let { title ->
        AlertDialog(
            onDismissRequest = { publishedTitle = null },
            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(36.dp)) },
            title = { Text("Product Published!", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "\"$title\" is now live and publicly visible across the catalog with its uploaded images and videos.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        publishedTitle = null
                        onViewCatalog()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.testTag("listing_view_catalog_btn")
                ) { Text("View Catalog", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { publishedTitle = null }) { Text("List Another") }
            }
        )
    }

    val presetCategories = listOf("Sarees & Ethnic", "Jewelry & Accessories", "Festive Specials", "International Export")

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("product_listing_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        text = "Product Listing (Supplier & Seller Studio)",
                        fontWeight = FontWeight.Bold,
                        maxLines = 2
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Saved Drafts Bar (if any exist)
            if (drafts.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Saved Drafts (${drafts.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MagentaPrimary)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            drafts.forEach { draft ->
                                val selected = editingDraftId == draft.id
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        editingDraftId = draft.id
                                        productName = draft.title
                                        category = draft.category
                                        description = draft.description
                                        priceInput = draft.basePriceInr.roundToInt().toString()
                                        discountPriceInput = if (draft.sellingPriceInr < draft.basePriceInr) draft.sellingPriceInr.roundToInt().toString() else ""
                                        stockInput = draft.stockQty.toString()
                                        specifications = draft.specifications
                                        tagsInput = draft.tagsCsv
                                        validationError = null
                                        draftSavedMessage = "Loaded draft: ${draft.title}"
                                    },
                                    label = { Text(draft.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }
            }

            // 2. Full Media Upload & Publisher Studio (Camera, Gallery, File Manager, Video & Audio)
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("listing_upload_options_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Studio Media & Publisher", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MagentaPrimary)
                    Text("Capture photos/videos, record audio, or pick multiple assets from Gallery & File Manager directly inside Studio.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        UploadOptionButton(
                            icon = Icons.Outlined.PhotoCamera,
                            label = "Open Camera",
                            testTag = "listing_open_camera_btn",
                            modifier = Modifier.weight(1f),
                            onClick = { openCameraForPhoto() }
                        )
                        UploadOptionButton(
                            icon = Icons.Outlined.Videocam,
                            label = "Record Video",
                            testTag = "listing_record_video_btn",
                            modifier = Modifier.weight(1f),
                            onClick = { openCameraForVideo() }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        UploadOptionButton(
                            icon = Icons.Outlined.PhotoLibrary,
                            label = "Choose from Gallery",
                            testTag = "listing_gallery_btn",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                galleryMultiLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            }
                        )
                        UploadOptionButton(
                            icon = Icons.Outlined.FolderOpen,
                            label = "Upload Files",
                            testTag = "listing_files_btn",
                            modifier = Modifier.weight(1f),
                            onClick = { fileManagerLauncher.launch(arrayOf("image/*", "video/*", "audio/*")) }
                        )
                    }

                    OutlinedButton(
                        onClick = { showStudioPermissions = !showStudioPermissions },
                        border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("studio_toggle_media_permissions_btn")
                    ) {
                        Icon(Icons.Outlined.Security, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (showStudioPermissions) "Hide Media Access & Permissions" else "Media Access & Permissions",
                            color = MagentaPrimary
                        )
                    }
                    if (showStudioPermissions) {
                        MediaAccessPermissionsCard(
                            permCameraRequested = settings.permCameraRequested,
                            permMicRequested = settings.permMicRequested,
                            stagedCount = listingMedia.size,
                            onMarkPermissionRequested = { cam, mic ->
                                viewModel.markMediaPermissionRequested(camera = cam, mic = mic)
                            },
                            onStageUris = { uris, forced -> viewModel.stageMediaUris(uris, forced, productId = editingDraftId) },
                            onStageRecordedAudio = { viewModel.stageRecordedAudio(it) },
                            onShowMessage = { viewModel.emitToast(it) },
                            onOpenProductUpload = null
                        )
                    }

                    MediaUploadStudioCard(
                        assets = listingMedia,
                        onStageUris = { uris, forced -> viewModel.stageMediaUris(uris, forced, productId = editingDraftId) },
                        onStageRecordedAudio = { viewModel.stageRecordedAudio(it) },
                        onUploadAll = { viewModel.uploadAllQueuedMedia() },
                        onCancelUpload = { viewModel.cancelMediaUpload(it) },
                        onRetryUpload = { viewModel.retryMediaUpload(it) },
                        onReplaceAsset = { id, newUri -> viewModel.replaceMediaAsset(id, newUri) },
                        onDeleteAsset = { viewModel.deleteMediaAsset(it) },
                        onShowMessage = { viewModel.emitToast(it) },
                        cameraEnabled = settings.mediaCameraEnabled,
                        galleryEnabled = settings.mediaGalleryEnabled,
                        fileManagerEnabled = settings.mediaFileManagerEnabled,
                        videoRecordEnabled = settings.mediaVideoRecordEnabled,
                        audioRecordEnabled = settings.mediaAudioRecordEnabled,
                        onConfirmPublishPublicly = { ids -> viewModel.confirmPublishMediaPublicly(ids) },
                        onMarkPermissionRequested = { cam, mic ->
                            viewModel.markMediaPermissionRequested(camera = cam, mic = mic)
                        }
                    )
                }
            }

            // Status / Validation Messages
            draftSavedMessage?.let { msg ->
                Surface(color = SuccessContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(msg, color = SuccessGreen, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(10.dp))
                }
            }
            validationError?.let { err ->
                Surface(
                    color = Color(0xFFFEE2E2),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("listing_error_banner")
                ) {
                    Text(err, color = ErrorRed, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.padding(10.dp))
                }
            }

            // 3. Product Images Section
            ListingMediaSectionCard(
                title = "Product Images (${productImages.size})",
                emptyText = "No product images added yet. Use Open Camera, Gallery, or Upload Files.",
                assets = productImages,
                onPreview = { previewAsset = it },
                onReplace = { asset ->
                    replaceTargetId = asset.id
                    replaceMediaLauncher.launch(arrayOf("image/*"))
                },
                onRemove = { viewModel.deleteMediaAsset(it) },
                onRetry = { viewModel.retryMediaUpload(it.id) },
                addActions = {
                    OutlinedButton(onClick = { openCameraForPhoto() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp), tint = MagentaPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Camera Photo", color = MagentaPrimary, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            galleryImagesOnlyLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp), tint = MagentaPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Add Images", color = MagentaPrimary, fontSize = 12.sp)
                    }
                }
            )

            // 4. Product Videos Section
            ListingMediaSectionCard(
                title = "Product Videos (${productVideos.size})",
                emptyText = "No product videos added yet. Use Record Video, Gallery, or Upload Files.",
                assets = productVideos,
                onPreview = { previewAsset = it },
                onReplace = { asset ->
                    replaceTargetId = asset.id
                    replaceMediaLauncher.launch(arrayOf("video/*"))
                },
                onRemove = { viewModel.deleteMediaAsset(it) },
                onRetry = { viewModel.retryMediaUpload(it.id) },
                addActions = {
                    OutlinedButton(onClick = { openCameraForVideo() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.Videocam, contentDescription = null, modifier = Modifier.size(16.dp), tint = MagentaPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Record Video", color = MagentaPrimary, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            galleryVideosOnlyLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Outlined.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp), tint = MagentaPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text("Add Videos", color = MagentaPrimary, fontSize = 12.sp)
                    }
                }
            )

            // 4b. Product Audio Clips Section (from Studio Audio Publisher / File Manager)
            if (productAudio.isNotEmpty()) {
                ListingMediaSectionCard(
                    title = "Product Audio (${productAudio.size})",
                    emptyText = "No audio clips attached yet.",
                    assets = productAudio,
                    onPreview = { previewAsset = it },
                    onReplace = { asset ->
                        replaceTargetId = asset.id
                        replaceMediaLauncher.launch(arrayOf("audio/*"))
                    },
                    onRemove = { viewModel.deleteMediaAsset(it) },
                    onRetry = { viewModel.retryMediaUpload(it.id) },
                    addActions = {
                        OutlinedButton(
                            onClick = { fileManagerLauncher.launch(arrayOf("audio/*")) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.AudioFile, contentDescription = null, modifier = Modifier.size(16.dp), tint = MagentaPrimary)
                            Spacer(Modifier.width(4.dp))
                            Text("Add Audio", color = MagentaPrimary, fontSize = 12.sp)
                        }
                    }
                )
            }

            // 5. Product Information Form
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("listing_product_form_card")
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Product Information", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MagentaPrimary)

                    OutlinedTextField(
                        value = productName,
                        onValueChange = { productName = it; validationError = null },
                        label = { Text("Product Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("listing_name_input")
                    )

                    Text("Product Category *", style = MaterialTheme.typography.labelLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    ) {
                        presetCategories.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MagentaLightContainer,
                                    selectedLabelColor = MagentaPrimary
                                )
                            )
                        }
                    }
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Custom or Selected Category") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("listing_category_input")
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Product Description") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().testTag("listing_description_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = priceInput,
                            onValueChange = { priceInput = it.filter { c -> c.isDigit() || c == '.' }; validationError = null },
                            label = { Text("Product Price (₹) *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("listing_price_input")
                        )
                        OutlinedTextField(
                            value = discountPriceInput,
                            onValueChange = { discountPriceInput = it.filter { c -> c.isDigit() || c == '.' }; validationError = null },
                            label = { Text("Discount Price (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("listing_discount_price_input")
                        )
                    }

                    OutlinedTextField(
                        value = stockInput,
                        onValueChange = { stockInput = it.filter { c -> c.isDigit() }; validationError = null },
                        label = { Text("Product Stock / Quantity *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("listing_stock_input")
                    )

                    OutlinedTextField(
                        value = specifications,
                        onValueChange = { specifications = it },
                        label = { Text("Product Specifications") },
                        placeholder = { Text("Material, Dimensions, Weight, Brand...") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("listing_specs_input")
                    )

                    OutlinedTextField(
                        value = tagsInput,
                        onValueChange = { tagsInput = it },
                        label = { Text("Product Tags (Optional)") },
                        placeholder = { Text("e.g. festive, handloom, silk") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("listing_tags_input")
                    )
                }
            }

            // 6. Save as Draft & Publish Product Actions
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val base = priceInput.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 0.0
                        val disc = discountPriceInput.toDoubleOrNull()?.takeIf { it > 0.0 && it <= base } ?: base
                        val pct = if (base > 0.0 && disc < base) (((base - disc) / base) * 100.0).roundToInt().coerceIn(1, 99) else 0
                        val stock = stockInput.toIntOrNull()?.coerceAtLeast(0) ?: 0
                        val primaryImg = productImages.firstOrNull { it.status == UploadStatus.UPLOADED.name }?.localUri
                            ?: productImages.firstOrNull()?.localUri
                        val supplierName = supplierProfile?.businessName?.ifBlank { settings.businessName } ?: settings.businessName

                        val existingDraft = editingDraftId?.let { id -> drafts.find { it.id == id } }
                        val resolvedMode = when {
                            existingDraft != null -> existingDraft.sourceMode
                            runtimeConfig.featureResellMode -> "resell"
                            runtimeConfig.featureMyProductMode -> "my_product"
                            else -> "off"
                        }
                        val resolvedSourceType = existingDraft?.sourceType
                            ?: if (resolvedMode == "my_product") "OWN_STOCK" else "DROPSHIP"
                        val resolvedIsActive = existingDraft?.isActive ?: (resolvedMode != "off")
                        val resolvedRefundEnabled = (existingDraft?.refundEnabled ?: true) && runtimeConfig.featureProductRefund

                        viewModel.addOrUpdateProduct(
                            product = ProductEntity(
                                id = editingDraftId ?: 0L,
                                title = productName.trim().ifEmpty { "Untitled Draft" },
                                description = description.trim(),
                                category = category.trim().ifEmpty { "Sarees & Ethnic" },
                                supplierName = supplierName,
                                basePriceInr = base,
                                discountPercent = pct,
                                sellingPriceInr = disc,
                                stockQty = stock,
                                outOfStockSinceMillis = if (stock == 0) System.currentTimeMillis() else null,
                                customImageUri = primaryImg,
                                specifications = specifications.trim(),
                                tagsCsv = tagsInput.trim(),
                                isPublicPublished = false,
                                sourceType = resolvedSourceType,
                                isActive = resolvedIsActive,
                                refundEnabled = resolvedRefundEnabled,
                                sourceMode = resolvedMode
                            ),
                            attachMediaIds = listingMedia.map { it.id }
                        )
                        draftSavedMessage = "Saved as Draft. You can continue editing or publish anytime."
                        clearForm()
                    },
                    border = BorderStroke(1.dp, MagentaPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("save_draft_btn")
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save as Draft", color = MagentaPrimary)
                }

                Button(
                    onClick = {
                        val hasFailed = listingMedia.any { it.status == UploadStatus.FAILED.name }
                        when (val res = ProductListingValidator.validateForPublish(
                            name = productName,
                            category = category,
                            description = description,
                            priceInput = priceInput,
                            discountPriceInput = discountPriceInput,
                            stockInput = stockInput,
                            hasFailedUploads = hasFailed
                        )) {
                            is ProductListingValidation.Invalid -> {
                                validationError = res.errorMessage
                            }
                            is ProductListingValidation.Valid -> {
                                validationError = null
                                val primaryImg = productImages.firstOrNull { it.status == UploadStatus.UPLOADED.name }?.localUri
                                    ?: productImages.firstOrNull()?.localUri
                                val supplierName = supplierProfile?.businessName?.ifBlank { settings.businessName } ?: settings.businessName

                                val existingDraft = editingDraftId?.let { id -> drafts.find { it.id == id } }
                                val resolvedMode = when {
                                    existingDraft != null -> existingDraft.sourceMode
                                    runtimeConfig.featureResellMode -> "resell"
                                    runtimeConfig.featureMyProductMode -> "my_product"
                                    else -> "off"
                                }
                                val resolvedSourceType = existingDraft?.sourceType
                                    ?: if (resolvedMode == "my_product") "OWN_STOCK" else "DROPSHIP"
                                val resolvedIsActive = existingDraft?.isActive ?: (resolvedMode != "off")
                                val resolvedRefundEnabled = (existingDraft?.refundEnabled ?: true) && runtimeConfig.featureProductRefund

                                viewModel.addOrUpdateProduct(
                                    product = ProductEntity(
                                        id = editingDraftId ?: 0L,
                                        title = res.title,
                                        description = res.description,
                                        category = res.category,
                                        supplierName = supplierName,
                                        supplierGstVerified = supplierProfile?.hasGst == true && !supplierProfile?.gstin.isNullOrBlank(),
                                        basePriceInr = res.pricing.basePriceInr,
                                        discountPercent = res.pricing.discountPercent,
                                        sellingPriceInr = res.pricing.sellingPriceInr,
                                        stockQty = res.stockQty,
                                        outOfStockSinceMillis = if (res.stockQty == 0) System.currentTimeMillis() else null,
                                        customImageUri = primaryImg,
                                        specifications = specifications.trim(),
                                        tagsCsv = tagsInput.trim(),
                                        isLiveSalePinned = res.pricing.discountPercent > 0,
                                        isPublicPublished = true,
                                        sourceType = resolvedSourceType,
                                        isActive = resolvedIsActive,
                                        refundEnabled = resolvedRefundEnabled,
                                        sourceMode = resolvedMode
                                    ),
                                    attachMediaIds = listingMedia.map { it.id }
                                )
                                draftSavedMessage = null
                                publishedTitle = res.title
                                clearForm()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("publish_listing_btn")
                ) {
                    Icon(Icons.Outlined.Publish, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Publish Product", color = Color.White)
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun UploadOptionButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = MagentaLightContainer,
        border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.28f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.heightIn(min = 52.dp).testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            Icon(icon, contentDescription = label, tint = MagentaPrimary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MagentaPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListingMediaSectionCard(
    title: String,
    emptyText: String,
    assets: List<MediaAssetEntity>,
    onPreview: (MediaAssetEntity) -> Unit,
    onReplace: (MediaAssetEntity) -> Unit,
    onRemove: (MediaAssetEntity) -> Unit,
    onRetry: (MediaAssetEntity) -> Unit,
    addActions: @Composable FlowRowScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
            if (assets.isEmpty()) {
                Text(emptyText, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            } else {
                assets.forEach { asset ->
                    Surface(
                        color = BackgroundSoft,
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MagentaLightContainer)
                                        .clickable { onPreview(asset) }
                                ) {
                                    if (asset.mediaType == MediaKind.PHOTO.name) {
                                        AsyncImage(
                                            model = Uri.parse(asset.localUri),
                                            contentDescription = asset.fileName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Outlined.PlayCircle, contentDescription = "Preview Video", tint = MagentaPrimary, modifier = Modifier.size(30.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(asset.fileName, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${MediaStorageHelper.formatFileSize(asset.fileSizeBytes)} • ${asset.status}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (asset.status == UploadStatus.FAILED.name) ErrorRed else TextSecondary
                                    )
                                }
                                IconButton(onClick = { onPreview(asset) }) {
                                    Icon(Icons.Outlined.Visibility, contentDescription = "Preview", tint = MagentaPrimary)
                                }
                                IconButton(onClick = { onReplace(asset) }) {
                                    Icon(Icons.Outlined.SwapHoriz, contentDescription = "Replace", tint = TextSecondary)
                                }
                                if (asset.status == UploadStatus.FAILED.name) {
                                    IconButton(onClick = { onRetry(asset) }) {
                                        Icon(Icons.Outlined.Refresh, contentDescription = "Retry Upload", tint = MagentaPrimary)
                                    }
                                }
                                IconButton(onClick = { onRemove(asset) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", tint = ErrorRed)
                                }
                            }
                            if (!asset.errorMessage.isNullOrBlank()) {
                                Text(asset.errorMessage, style = MaterialTheme.typography.labelSmall, color = ErrorRed)
                            }
                        }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                addActions()
            }
        }
    }
}
