package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.ProductEntity
import com.example.media.MediaKind
import com.example.ui.components.MediaAccessPermissionsCard
import com.example.ui.components.MediaUploadStudioCard
import com.example.ui.components.rememberMediaPickerController
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.util.DeviceActions
import com.example.util.PartnerDisplayFormatter
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import com.example.R
import com.example.ui.components.DeliveryPartnerPhotoField
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val supplierProfile by viewModel.supplierProfile.collectAsStateWithLifecycle()
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val mediaAssets by viewModel.mediaAssets.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    val businessName = supplierProfile?.businessName?.takeIf { it.isNotBlank() } ?: settings.businessName
    var feedback by remember { mutableStateOf<String?>(null) }

    // Product upload state
    var prodTitle by remember { mutableStateOf("") }
    var prodDesc by remember { mutableStateOf("") }
    var prodCategory by remember { mutableStateOf("Sarees & Ethnic") }
    var prodOrigPrice by remember { mutableStateOf("1499") }
    var prodDiscount by remember { mutableStateOf("40") }
    var prodStock by remember { mutableStateOf("15") }
    var prodIntl by remember { mutableStateOf(true) }
    var prodLiveSale by remember { mutableStateOf(true) }
    var prodPhotoUri by remember { mutableStateOf<String?>(null) }
    var showPublishConfirmDialog by remember { mutableStateOf(false) }
    var showMediaAccessPanel by remember { mutableStateOf(false) }

    val categories = listOf("Sarees & Ethnic", "Jewelry & Accessories", "Festive Specials", "International Export")

    val launchProdPhotoPicker = rememberMediaPickerController("product") { uri ->
        prodPhotoUri = uri
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                title = { Text("Supplier & Seller Studio", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("supplier_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("supplier_studio_emblem_card")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_supplier_seller_emblem),
                            contentDescription = "Mahadeb Rajlakshi Biswas Subhom - A Trusted Name - Ten Years",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .widthIn(max = 260.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .testTag("supplier_studio_emblem_image")
                        )
                    }
                }

                feedback?.let { msg ->
                    Card(colors = CardDefaults.cardColors(containerColor = SuccessContainer)) {
                        Text(msg, color = SuccessGreen, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
                    }
                }

                // Product Upload Studio with Camera + Photo Picker
                Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), border = BorderStroke(1.dp, CardBorder)) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Add New Product & Live Sale", fontWeight = FontWeight.Bold, color = MagentaPrimary)

                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (!prodPhotoUri.isNullOrBlank()) {
                                    AsyncImage(
                                        model = Uri.parse(prodPhotoUri),
                                        contentDescription = "Selected product photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                }
                                OutlinedButton(
                                    onClick = launchProdPhotoPicker,
                                    border = BorderStroke(1.dp, MagentaPrimary),
                                    modifier = Modifier.testTag("upload_product_photo_btn")
                                ) {
                                    Icon(Icons.Filled.AddAPhoto, contentDescription = null, tint = MagentaPrimary)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Camera / Gallery Photo", color = MagentaPrimary)
                                }
                            }

                            val stagedForProduct = remember(mediaAssets) {
                                mediaAssets.filter { it.productId == null }
                            }
                            OutlinedButton(
                                onClick = { showMediaAccessPanel = !showMediaAccessPanel },
                                border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("supplier_toggle_media_access_btn")
                            ) {
                                Text(
                                    if (showMediaAccessPanel) "Hide Device Media Permissions (Camera, Video, Audio, Gallery, Files)"
                                    else "Check Media Access & Permissions (Camera, Video, Audio, Gallery, Files)",
                                    color = MagentaPrimary,
                                    fontSize = 12.sp
                                )
                            }
                            if (showMediaAccessPanel) {
                                MediaAccessPermissionsCard(
                                    permCameraRequested = settings.permCameraRequested,
                                    permMicRequested = settings.permMicRequested,
                                    stagedCount = stagedForProduct.size,
                                    onMarkPermissionRequested = { cam, mic ->
                                        viewModel.markMediaPermissionRequested(camera = cam, mic = mic)
                                    },
                                    onStageUris = { uris, forced -> viewModel.stageMediaUris(uris, forced) },
                                    onStageRecordedAudio = { viewModel.stageRecordedAudio(it) },
                                    onShowMessage = { viewModel.emitToast(it) },
                                    onOpenProductUpload = null
                                )
                            }
                            MediaUploadStudioCard(
                                assets = stagedForProduct,
                                onStageUris = { uris, forced -> viewModel.stageMediaUris(uris, forced) },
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
                                onMarkPermissionRequested = { cam, mic ->
                                    viewModel.markMediaPermissionRequested(camera = cam, mic = mic)
                                }
                            )

                            OutlinedTextField(value = prodTitle, onValueChange = { prodTitle = it }, label = { Text("Product Title") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = prodDesc, onValueChange = { prodDesc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                categories.forEach { cat ->
                                    FilterChip(
                                        selected = prodCategory == cat,
                                        onClick = { prodCategory = cat },
                                        label = { Text(cat, fontSize = 11.sp) }
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = prodOrigPrice,
                                    onValueChange = { prodOrigPrice = it.filter { c -> c.isDigit() } },
                                    label = { Text("MRP (₹)") },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = prodDiscount,
                                    onValueChange = { prodDiscount = it.filter { c -> c.isDigit() } },
                                    label = { Text("Discount %") },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = prodStock,
                                    onValueChange = { prodStock = it.filter { c -> c.isDigit() } },
                                    label = { Text("Stock") },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = prodIntl, onCheckedChange = { prodIntl = it })
                                Text("International Shipping", fontSize = 12.sp)
                                Spacer(Modifier.width(12.dp))
                                Checkbox(checked = prodLiveSale, onCheckedChange = { prodLiveSale = it })
                                Text("Publish Live Sale!", fontSize = 12.sp)
                            }

                            if (showPublishConfirmDialog) {
                                val mrp = prodOrigPrice.toDoubleOrNull() ?: 999.0
                                val disc = (prodDiscount.toIntOrNull() ?: 0).coerceIn(0, 90)
                                val sell = (mrp * (100 - disc) / 100.0).coerceAtLeast(1.0)
                                val stock = prodStock.toIntOrNull() ?: 10
                                val unattachedMedia = mediaAssets.filter { it.productId == null }
                                AlertDialog(
                                    onDismissRequest = { showPublishConfirmDialog = false },
                                    icon = { Icon(Icons.Filled.Verified, contentDescription = null, tint = MagentaPrimary) },
                                    title = { Text("Confirm Public Product Upload") },
                                    text = {
                                        Text(
                                            "Publish \"${prodTitle.trim()}\" (₹${sell.roundToInt()}, ${unattachedMedia.size} attached media file(s)) so it becomes publicly visible across the app to all users?",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    confirmButton = {
                                        Button(
                                            onClick = {
                                                showPublishConfirmDialog = false
                                                val resolvedCustomImage = prodPhotoUri ?: unattachedMedia
                                                    .firstOrNull { it.mediaType == MediaKind.PHOTO.name }
                                                    ?.localUri
                                                viewModel.addOrUpdateProduct(
                                                    product = ProductEntity(
                                                        title = prodTitle.trim(),
                                                        description = prodDesc.ifBlank { "Quality product by $businessName." },
                                                        category = prodCategory,
                                                        supplierName = businessName,
                                                        supplierGstVerified = supplierProfile?.hasGst == true && !supplierProfile?.gstin.isNullOrBlank(),
                                                        basePriceInr = mrp,
                                                        discountPercent = disc,
                                                        sellingPriceInr = sell,
                                                        stockQty = stock,
                                                        outOfStockSinceMillis = if (stock == 0) System.currentTimeMillis() else null,
                                                        isInternationalShipping = prodIntl,
                                                        customImageUri = resolvedCustomImage,
                                                        isLiveSalePinned = prodLiveSale,
                                                        isPublicPublished = true
                                                    ),
                                                    attachMediaIds = unattachedMedia.map { it.id }
                                                )
                                                if (prodLiveSale && settings.upiSoundEnabled) {
                                                    scope.launch {
                                                        DeviceActions.playVerifiedPaymentChime(isUpi = true, tonePreset = settings.soundTone)
                                                    }
                                                }
                                                prodTitle = ""
                                                prodDesc = ""
                                                prodPhotoUri = null
                                                feedback = "Product confirmed & published publicly to live catalog!"
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                            modifier = Modifier.testTag("confirm_publish_product_btn")
                                        ) {
                                            Text("Confirm & Publish Publicly", color = Color.White)
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showPublishConfirmDialog = false }) { Text("Cancel") }
                                    }
                                )
                            }

                            Button(
                                onClick = {
                                    if (prodTitle.isBlank()) {
                                        viewModel.emitToast("Please enter a product title before publishing.")
                                    } else {
                                        showPublishConfirmDialog = true
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("publish_product_btn")
                            ) {
                                Text("Publish Product Publicly", color = Color.White)
                            }
                        }
                    }

                    // Existing Inventory List (Edit Stock / Delete)
                    Text("Manage Catalog Inventory (${products.size})", fontWeight = FontWeight.Bold)
                    products.forEach { p ->
                        Card(colors = CardDefaults.cardColors(containerColor = SurfaceWhite), border = BorderStroke(1.dp, CardBorder)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(p.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(
                                        "₹${p.sellingPriceInr.roundToInt()} (${p.discountPercent}% off) • Stock: ${p.stockQty}",
                                        fontSize = 12.sp,
                                        color = if (p.stockQty > 0) SuccessGreen else ErrorRed
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        val nextStock = if (p.stockQty > 0) 0 else 10
                                        viewModel.addOrUpdateProduct(
                                            p.copy(
                                                stockQty = nextStock,
                                                outOfStockSinceMillis = if (nextStock == 0) System.currentTimeMillis() else null
                                            )
                                        )
                                    }
                                ) {
                                    Text(if (p.stockQty > 0) "Mark 0" else "Restock", fontSize = 11.sp)
                                }
                                IconButton(onClick = { viewModel.deleteProduct(p.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete Product", tint = ErrorRed)
                                }
                            }
                        }
                    }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeliveryPartnerScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val partners by viewModel.deliveryPartners.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val activePartner = partners.firstOrNull()

    var loadedPartnerId by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var vehicle by remember { mutableStateOf("") }
    var upiId by remember { mutableStateOf("") }
    var bankHolderName by remember { mutableStateOf("") }
    var ifscCode by remember { mutableStateOf("") }
    var bankAccountNumber by remember { mutableStateOf("") }

    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var isSavingPhoto by remember { mutableStateOf(false) }
    var photoStatusMessage by remember { mutableStateOf<String?>(null) }
    var isPhotoStatusError by remember { mutableStateOf(false) }

    var isSavingDetails by remember { mutableStateOf(false) }
    var detailsStatusMessage by remember { mutableStateOf<String?>(null) }
    var isDetailsStatusError by remember { mutableStateOf(false) }

    LaunchedEffect(activePartner?.id) {
        if (activePartner != null && loadedPartnerId != activePartner.id) {
            loadedPartnerId = activePartner.id
            name = PartnerDisplayFormatter.normalizePartnerName(activePartner.fullName)
            phone = activePartner.phone
            vehicle = activePartner.vehicleType
            upiId = activePartner.upiId
            bankHolderName = activePartner.bankAccountHolderName
            ifscCode = activePartner.ifscCode
            bankAccountNumber = activePartner.bankAccountNumber
        }
    }

    val activeCount = remember(orders) {
        orders.count { it.orderStatus != "Delivered" && it.orderStatus != "Return Requested" }
    }
    val deliveredCount = remember(orders) {
        orders.count { it.orderStatus == "Delivered" }
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                title = { Text("Delivery Partner", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("delivery_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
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
            // Delivery Partner Dashboard Summary
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                DeliveryStatCard(
                    label = "Total Orders",
                    value = orders.size.toString(),
                    modifier = Modifier.weight(1f)
                )
                DeliveryStatCard(
                    label = "Active",
                    value = activeCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                DeliveryStatCard(
                    label = "Delivered",
                    value = deliveredCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("delivery_partner_details_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalShipping,
                            contentDescription = "Delivery truck",
                            tint = MagentaPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Delivery Partner Details",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }

                    NumberedPartnerDetailRow(
                        number = "1.",
                        label = "Full Name",
                        value = name,
                        placeholder = "Enter full name",
                        onValueChange = { name = it },
                        testTag = "partner_detail_name_input"
                    )
                    NumberedPartnerDetailRow(
                        number = "2.",
                        label = "Mobile Number",
                        value = phone,
                        placeholder = "Enter mobile number",
                        onValueChange = { phone = it },
                        testTag = "partner_detail_phone_input"
                    )
                    NumberedPartnerDetailRow(
                        number = "3.",
                        label = "Two-Wheeler (Number)",
                        value = vehicle,
                        placeholder = "Enter two-wheeler number",
                        onValueChange = { vehicle = it },
                        testTag = "partner_detail_vehicle_input"
                    )
                    DeliveryPartnerPhotoField(
                        number = "4.",
                        label = "Delivery Partner Photo",
                        savedPhotoUri = activePartner?.photoUri,
                        pendingPhotoUri = pendingPhotoUri,
                        isSaving = isSavingPhoto,
                        statusMessage = photoStatusMessage,
                        isStatusError = isPhotoStatusError,
                        onPendingPhotoSelected = { uri ->
                            pendingPhotoUri = uri
                        },
                        onSavePhoto = { uri ->
                            isSavingPhoto = true
                            photoStatusMessage = null
                            viewModel.saveDeliveryPartnerPhoto(
                                existingPartner = activePartner,
                                sourceUri = uri,
                                fallbackName = name,
                                fallbackPhone = phone,
                                fallbackVehicle = vehicle
                            ) { success, msg ->
                                isSavingPhoto = false
                                isPhotoStatusError = !success
                                photoStatusMessage = msg
                                if (success) {
                                    pendingPhotoUri = null
                                }
                            }
                        },
                        onFeedback = { message, isError ->
                            isPhotoStatusError = isError
                            photoStatusMessage = message
                        }
                    )
                    NumberedPartnerDetailRow(
                        number = "5.",
                        label = "UPI ID",
                        value = upiId,
                        placeholder = "Enter UPI ID (e.g. name@upi)",
                        onValueChange = {
                            upiId = it
                            detailsStatusMessage = null
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        testTag = "partner_detail_upi_input"
                    )
                    NumberedPartnerDetailRow(
                        number = "6.",
                        label = "Bank Account Holder Name",
                        value = bankHolderName,
                        placeholder = "Enter account holder name",
                        onValueChange = {
                            bankHolderName = it
                            detailsStatusMessage = null
                        },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        testTag = "partner_detail_bank_holder_input"
                    )
                    NumberedPartnerDetailRow(
                        number = "7.",
                        label = "IFSC Code",
                        value = ifscCode,
                        placeholder = "Enter IFSC code (e.g. SBIN0001234)",
                        onValueChange = {
                            ifscCode = PartnerDisplayFormatter.normalizeIfsc(it)
                            detailsStatusMessage = null
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            keyboardType = KeyboardType.Ascii
                        ),
                        supportingText = if (ifscCode.isNotEmpty() && ifscCode.length < 11) {
                            "${ifscCode.length}/11 characters"
                        } else null,
                        testTag = "partner_detail_ifsc_input"
                    )
                    NumberedPartnerDetailRow(
                        number = "8.",
                        label = "Bank Account Number",
                        value = bankAccountNumber,
                        placeholder = "Enter bank account number",
                        onValueChange = {
                            bankAccountNumber = PartnerDisplayFormatter.filterBankAccountDigits(it)
                            detailsStatusMessage = null
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        testTag = "partner_detail_bank_account_input"
                    )

                    if (!detailsStatusMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDetailsStatusError) Color(0xFFFFEBEE) else Color(0xFFE8F5E9),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("partner_details_status_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isDetailsStatusError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = if (isDetailsStatusError) Color(0xFFB71C1C) else Color(0xFF1B5E20),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = detailsStatusMessage.orEmpty(),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isDetailsStatusError) Color(0xFFB71C1C) else Color(0xFF1B5E20),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Button(
                        onClick = {
                            isSavingDetails = true
                            detailsStatusMessage = null
                            val photoToSave = pendingPhotoUri
                            viewModel.saveDeliveryPartnerDetails(
                                existingPartner = activePartner,
                                fullName = name,
                                phone = phone,
                                vehicle = vehicle,
                                upiId = upiId,
                                bankAccountHolderName = bankHolderName,
                                ifscCode = ifscCode,
                                bankAccountNumber = bankAccountNumber,
                                pendingPhotoUri = photoToSave
                            ) { success, msg ->
                                isSavingDetails = false
                                isDetailsStatusError = !success
                                detailsStatusMessage = msg
                                if (success && photoToSave != null) {
                                    pendingPhotoUri = null
                                    isPhotoStatusError = false
                                    photoStatusMessage = "Delivery Partner photo saved successfully"
                                }
                            }
                        },
                        enabled = !isSavingDetails && !isSavingPhoto,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MagentaPrimary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("partner_save_details_button")
                    ) {
                        if (isSavingDetails) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Saving Details...", fontWeight = FontWeight.SemiBold)
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Save & Update Details",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            if (orders.isNotEmpty() && partners.isNotEmpty()) {
                HorizontalDivider(color = CardBorder)
                Text("Assign Orders to Delivery Partner", fontWeight = FontWeight.Bold)
                orders.forEach { ord ->
                    val assignedDisplay = PartnerDisplayFormatter.normalizePartnerName(ord.deliveryPartnerName)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, CardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${ord.orderNumber} (${ord.orderStatus})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("Assigned: $assignedDisplay", fontSize = 12.sp, color = TextSecondary)
                            }
                            val firstAvail = partners.firstOrNull { it.isAvailable } ?: partners.first()
                            val firstAvailName = PartnerDisplayFormatter.normalizePartnerName(firstAvail.fullName)
                            OutlinedButton(onClick = { viewModel.assignDeliveryPartner(ord, firstAvailName) }) {
                                Text("Assign ${firstAvailName.substringBefore(" ")}", fontSize = 11.sp, color = MagentaPrimary)
                            }
                        }
                    }
                }
            } else if (orders.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LocalShipping,
                            contentDescription = null,
                            tint = MagentaPrimary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "No Orders Assigned Yet",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = "Orders ready for dispatch will appear here automatically.",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeliveryStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp)
        ) {
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MagentaPrimary
            )
            Text(
                text = label,
                fontSize = 11.sp,
                color = TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun NumberedPartnerDetailRow(
    number: String,
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    testTag: String,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    supportingText: String? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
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
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = placeholder,
                    fontSize = 14.sp,
                    color = TextSecondary
                )
            },
            supportingText = supportingText?.let { text ->
                { Text(text = text, fontSize = 11.sp, color = TextSecondary) }
            },
            keyboardOptions = keyboardOptions,
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SurfaceWhite,
                unfocusedContainerColor = SurfaceWhite,
                focusedBorderColor = MagentaPrimary,
                unfocusedBorderColor = CardBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp)
                .heightIn(min = 48.dp)
                .testTag(testTag)
        )
    }
}
