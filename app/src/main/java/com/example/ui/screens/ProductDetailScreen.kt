package com.example.ui.screens

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.repository.ProductSourceMode
import com.example.l10n.AppStrings
import com.example.ui.components.MediaAssetPreviewStrip
import com.example.ui.components.ProductVisual
import com.example.ui.components.rememberMediaPickerController
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProductDetailScreen(
    productId: Long,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onBuyNowNavigateCart: () -> Unit,
    onResellClick: (Long) -> Unit = {}
) {
    val product by viewModel.observeProduct(productId).collectAsStateWithLifecycle(initialValue = null)
    val reviews by viewModel.observeReviews(productId).collectAsStateWithLifecycle(initialValue = emptyList())
    val productMedia by viewModel.observeProductMedia(productId).collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    val splitConfig by viewModel.splitTaxConfig.collectAsStateWithLifecycle()
    val adminUnlocked by viewModel.adminController.adminUnlocked.collectAsStateWithLifecycle()
    val hideUserBills = com.example.gstsplit.SplitAccessGuard.shouldHideBillsForCaller(
        role = com.example.gstsplit.SplitAccessRole.fromSession(adminUnlocked, settings.userRole),
        config = splitConfig
    )
    val lang = settings.languageCode

    val currentProduct = product
    if (currentProduct == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Product Details") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { inner ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(inner),
                contentAlignment = Alignment.Center
            ) {
                Text("Product unavailable or auto-removed after 48h out of stock.", color = TextSecondary)
            }
        }
        return
    }

    LaunchedEffect(currentProduct.id) {
        viewModel.markViewed(currentProduct)
    }

    val variants = remember(currentProduct.variantsCsv) {
        currentProduct.variantsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Standard") }
    }
    var selectedVariant by remember(currentProduct.id) { mutableStateOf(variants.first()) }

    var reviewText by remember { mutableStateOf("") }
    var reviewRating by remember { mutableIntStateOf(5) }
    var reviewPhotoUri by remember { mutableStateOf<String?>(null) }
    val launchReviewPhotoPicker = rememberMediaPickerController("review") { uri ->
        reviewPhotoUri = uri
    }

    Scaffold(
        containerColor = SurfaceWhite,
        topBar = {
            TopAppBar(
                title = { Text("Product Details", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.toggleWishlist(currentProduct) }) {
                        Icon(
                            imageVector = if (currentProduct.isWishlisted) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Wishlist",
                            tint = if (currentProduct.isWishlisted) MagentaPrimary else TextSecondary
                        )
                    }
                    IconButton(onClick = { viewModel.shareProduct(currentProduct) }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share Product", tint = MagentaPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        },
        bottomBar = {
            val sourceMode = ProductSourceMode.fromProduct(currentProduct)
            val canPurchase = currentProduct.stockQty > 0 && sourceMode.allowsPurchase
            if (runtimeConfig.showResellButton || runtimeConfig.showBuyNowButton) {
                Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (runtimeConfig.showResellButton) {
                            OutlinedButton(
                                onClick = { onResellClick(currentProduct.id) },
                                enabled = canPurchase,
                                border = BorderStroke(
                                    1.5.dp,
                                    if (canPurchase) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                ),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("detail_resell_button")
                            ) {
                                Icon(
                                    Icons.Outlined.Sell,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    AppStrings.get(lang, "resell"),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }

                        if (runtimeConfig.showBuyNowButton) {
                            Button(
                                onClick = {
                                    viewModel.addToCart(currentProduct, selectedVariant)
                                    onBuyNowNavigateCart()
                                },
                                enabled = canPurchase,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("detail_buy_now")
                            ) {
                                Text(
                                    when {
                                        !sourceMode.allowsPurchase -> "Unavailable"
                                        currentProduct.stockQty > 0 -> AppStrings.get(lang, "buy_now")
                                        else -> AppStrings.get(lang, "out_of_stock")
                                    },
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SurfaceWhite)
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            ProductVisual(
                drawableKey = currentProduct.drawableKey,
                customImageUri = currentProduct.customImageUri,
                contentDescription = currentProduct.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
            )

            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(currentProduct.title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "₹${currentProduct.sellingPriceInr.roundToInt()}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MagentaPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "₹${currentProduct.basePriceInr.roundToInt()}",
                        fontSize = 15.sp,
                        color = TextSecondary,
                        textDecoration = TextDecoration.LineThrough
                    )
                    Spacer(Modifier.width(8.dp))
                    Surface(color = SuccessContainer, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            "${currentProduct.discountPercent}% OFF",
                            color = SuccessGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(color = SuccessContainer, shape = RoundedCornerShape(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(String.format("%.1f", currentProduct.rating), color = SuccessGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Icon(Icons.Filled.Star, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(13.dp))
                            Text(" (${currentProduct.reviewCount} ratings)", color = TextSecondary, fontSize = 12.sp)
                        }
                    }
                    if (currentProduct.supplierGstVerified && !hideUserBills) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Verified, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("GST Invoice (${currentProduct.gstRatePercent}%)", fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                    if (currentProduct.isInternationalShipping) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Public, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Intl Ship", fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                }

                val currentSourceMode = ProductSourceMode.fromProduct(currentProduct)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (currentProduct.refundEnabled && runtimeConfig.featureProductRefund) SuccessContainer
                        else Color(0xFFFEE2E2),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.testTag("detail_refund_policy_badge")
                    ) {
                        Text(
                            text = if (currentProduct.refundEnabled && runtimeConfig.featureProductRefund) {
                                "Refundable"
                            } else {
                                "Non-Refundable • ${com.example.data.repository.RefundEligibilityValidator.REFUNDS_DISABLED_MESSAGE_BN}"
                            },
                            color = if (currentProduct.refundEnabled && runtimeConfig.featureProductRefund) SuccessGreen else ErrorRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (!currentSourceMode.allowsPurchase) {
                        Surface(
                            color = Color(0xFFFEE2E2),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Temporarily Unavailable",
                                color = ErrorRed,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Text(
                    text = when {
                        !currentSourceMode.allowsPurchase -> "Product source is currently turned OFF — purchases disabled."
                        currentProduct.stockQty > 0 -> "In Stock: ${currentProduct.stockQty} units • Sold by ${currentProduct.supplierName}"
                        else -> "Out of stock — automatically removed after 2 days if not restocked."
                    },
                    fontSize = 13.sp,
                    color = if (currentProduct.stockQty > 0 && currentSourceMode.allowsPurchase) SuccessGreen else ErrorRed,
                    fontWeight = FontWeight.Medium
                )

                Text("Select Size / Variant", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    variants.forEach { variant ->
                        FilterChip(
                            selected = selectedVariant == variant,
                            onClick = { selectedVariant = variant },
                            label = { Text(variant) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MagentaLightContainer,
                                selectedLabelColor = MagentaPrimary
                            )
                        )
                    }
                }

                Text("Product Description", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(currentProduct.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)

                if (currentProduct.specifications.isNotBlank()) {
                    Text("Specifications", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Surface(
                        color = BackgroundSoft,
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            currentProduct.specifications,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (currentProduct.tagsCsv.isNotBlank()) {
                    val tags = currentProduct.tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    if (tags.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            tags.forEach { tag ->
                                Surface(color = MagentaLightContainer, shape = RoundedCornerShape(6.dp)) {
                                    Text(
                                        "#$tag",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MagentaPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (productMedia.isNotEmpty()) {
                    MediaAssetPreviewStrip(assets = productMedia)
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = CardBorder)

                // Customer Reviews + Upload Review Photo
                Text("Customer Reviews & Photos (${reviews.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                OutlinedTextField(
                    value = reviewText,
                    onValueChange = { reviewText = it },
                    label = { Text("Write your review...") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    (1..5).forEach { star ->
                        IconButton(onClick = { reviewRating = star }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = "$star stars",
                                tint = if (star <= reviewRating) FestiveGold else CardBorder
                            )
                        }
                    }
                    OutlinedButton(onClick = launchReviewPhotoPicker) {
                        Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp), tint = MagentaPrimary)
                        Spacer(Modifier.width(4.dp))
                        Text(if (reviewPhotoUri == null) "Add Photo" else "Photo Added", fontSize = 12.sp, color = MagentaPrimary)
                    }
                    Button(
                        onClick = {
                            if (reviewText.isNotBlank()) {
                                viewModel.addReview(currentProduct, reviewRating, reviewText.trim(), reviewPhotoUri)
                                reviewText = ""
                                reviewPhotoUri = null
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                    ) {
                        Text("Post", fontSize = 12.sp, color = Color.White)
                    }
                }

                reviews.forEach { rev ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BackgroundSoft),
                        border = BorderStroke(1.dp, CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(rev.reviewerName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("${rev.rating} ★", color = SuccessGreen, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Text(rev.comment, fontSize = 13.sp)
                            if (!rev.photoUri.isNullOrBlank()) {
                                AsyncImage(
                                    model = Uri.parse(rev.photoUri),
                                    contentDescription = "Review Photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
