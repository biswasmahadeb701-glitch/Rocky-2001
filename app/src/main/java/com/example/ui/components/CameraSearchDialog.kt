package com.example.ui.components

import android.Manifest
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.media.MediaKind
import com.example.media.MediaStorageHelper
import com.example.media.VisualMatchTier
import com.example.ui.theme.*
import com.example.ui.viewmodel.CameraSearchState

@Composable
fun rememberCameraSearchLauncher(
    onImageReadyForSearch: (Uri) -> Unit
): () -> Unit {
    val context = LocalContext.current
    var showSourceDialog by remember { mutableStateOf(false) }
    var showCameraDeniedDialog by remember { mutableStateOf(false) }
    var pendingCamUri by remember { mutableStateOf<Uri?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImageReadyForSearch(uri)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val captured = pendingCamUri
        if (ok && captured != null) {
            onImageReadyForSearch(captured)
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
            pendingCamUri = out
            cameraLauncher.launch(out)
        } else {
            showCameraDeniedDialog = true
        }
    }

    fun startCameraFlow() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val out = MediaStorageHelper.createCameraCaptureUri(context, MediaKind.PHOTO)
            pendingCamUri = out
            cameraLauncher.launch(out)
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (showSourceDialog) {
        AlertDialog(
            onDismissRequest = { showSourceDialog = false },
            icon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Visual Camera Search", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Take a photo of a product or choose an image from your gallery to find exact or visually similar products in our catalog.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSourceDialog = false
                        startCameraFlow()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("camera_search_take_photo_btn")
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Take Photo")
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showSourceDialog = false
                        galleryPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    border = BorderStroke(1.dp, MagentaPrimary),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("camera_search_gallery_btn")
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp), tint = MagentaPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("Gallery", color = MagentaPrimary)
                }
            }
        )
    }

    if (showCameraDeniedDialog) {
        AlertDialog(
            onDismissRequest = { showCameraDeniedDialog = false },
            icon = { Icon(Icons.Outlined.NoPhotography, contentDescription = null, tint = ErrorRed) },
            title = { Text("Camera Permission Required") },
            text = {
                Text(
                    "Camera access is needed to take a product photo. You can enable Camera permission in Android Settings or upload an existing photo from Gallery instead.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCameraDeniedDialog = false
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
                TextButton(
                    onClick = {
                        showCameraDeniedDialog = false
                        galleryPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) { Text("Use Gallery") }
            }
        )
    }

    return { showSourceDialog = true }
}

@Composable
fun CameraSearchResultsDialog(
    state: CameraSearchState,
    onDismiss: () -> Unit,
    onRetryNewPhoto: () -> Unit,
    onSelectProduct: (Long) -> Unit,
    onToggleWishlist: (com.example.data.local.ProductEntity) -> Unit
) {
    if (state is CameraSearchState.Idle) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SurfaceWhite,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("camera_search_results_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = MagentaPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Visual Search Results",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close visual search")
                    }
                }

                when (state) {
                    is CameraSearchState.Analyzing -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AsyncImage(
                                model = state.imageUri,
                                contentDescription = "Captured search photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Analyzing image & matching products...", style = MaterialTheme.typography.titleSmall)
                                LinearProgressIndicator(
                                    color = MagentaPrimary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    is CameraSearchState.Results -> {
                        val response = state.response
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BackgroundSoft, RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        ) {
                            AsyncImage(
                                model = state.imageUri,
                                contentDescription = "Searched product image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                val badgeText = when (response.tier) {
                                    VisualMatchTier.EXACT_MATCH -> "Exact / Strong Matches Found (${response.matches.size})"
                                    VisualMatchTier.SIMILAR_MATCH -> "Closest Visually Similar Products (${response.matches.size})"
                                    VisualMatchTier.NO_MATCH -> "No Matching Products Found"
                                }
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (response.tier == VisualMatchTier.NO_MATCH) ErrorRed else MagentaPrimary
                                )
                                Text(
                                    text = "Detected: ${response.detectedSummary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        if (response.tier == VisualMatchTier.SIMILAR_MATCH) {
                            Surface(
                                color = MagentaLightContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Exact match unavailable — showing closest visually similar products.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MagentaPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (response.matches.isEmpty()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 20.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.SearchOff,
                                    contentDescription = null,
                                    tint = MagentaPrimary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    response.errorMessage
                                        ?: "No matching products found for this photo. Try a clearer angle or choose another image.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false)
                            ) {
                                items(response.matches, key = { it.product.id }) { match ->
                                    val product = match.product
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                                        border = BorderStroke(1.dp, CardBorder),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onSelectProduct(product.id) }
                                            .testTag("camera_match_card_${product.id}")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(10.dp)
                                        ) {
                                            ProductVisual(
                                                drawableKey = product.drawableKey,
                                                customImageUri = product.customImageUri,
                                                contentDescription = product.title,
                                                modifier = Modifier
                                                    .size(76.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(
                                                    product.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        "₹${product.sellingPriceInr.toInt()}",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MagentaPrimary
                                                    )
                                                    Text(
                                                        "₹${product.basePriceInr.toInt()}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        textDecoration = TextDecoration.LineThrough,
                                                        color = TextSecondary
                                                    )
                                                    Text(
                                                        "${product.discountPercent}% OFF",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = SuccessGreen
                                                    )
                                                }
                                                Text(
                                                    "${match.matchReason} • ★ ${String.format("%.1f", product.rating)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextSecondary
                                                )
                                            }
                                            IconButton(onClick = { onToggleWishlist(product) }) {
                                                Icon(
                                                    imageVector = if (product.isWishlisted) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                                                    contentDescription = "Wishlist ${product.title}",
                                                    tint = if (product.isWishlisted) MagentaPrimary else TextSecondary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onRetryNewPhoto,
                                border = BorderStroke(1.dp, MagentaPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.PhotoCamera, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Try Another", color = MagentaPrimary)
                            }
                            Button(
                                onClick = onDismiss,
                                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Done", color = Color.White)
                            }
                        }
                    }

                    CameraSearchState.Idle -> Unit
                }
            }
        }
    }
}
