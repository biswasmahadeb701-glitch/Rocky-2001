package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ProductEntity
import com.example.data.local.ResellProductEntity
import com.example.data.repository.MarginValidationResult
import com.example.data.repository.ResellCalculator
import com.example.ui.components.ProductVisual
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.util.DeviceActions
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ResellProductScreen(
    productId: Long,
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenDashboard: () -> Unit,
    onNavigateCart: () -> Unit,
    onOpenResellerBankDetails: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val product by viewModel.observeProduct(productId).collectAsStateWithLifecycle(initialValue = null)
    val existingResell by viewModel.observeResellProduct(productId).collectAsStateWithLifecycle(initialValue = null)
    val resellerBank by viewModel.resellerBankDetails.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val splitConfig by viewModel.splitTaxConfig.collectAsStateWithLifecycle()
    val adminUnlocked by viewModel.adminController.adminUnlocked.collectAsStateWithLifecycle()
    val hideUserBills = com.example.gstsplit.SplitAccessGuard.shouldHideBillsForCaller(
        role = com.example.gstsplit.SplitAccessRole.fromSession(adminUnlocked, settings.userRole),
        config = splitConfig
    )

    val currentProduct = product
    if (currentProduct == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Resell Product") },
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
                Text("Product not found.", color = TextSecondary)
            }
        }
        return
    }

    var marginInput by remember(currentProduct.id, existingResell?.id) {
        mutableStateOf(
            existingResell?.profitMarginInr?.takeIf { it > 0.0 }?.toInt()?.toString() ?: "100"
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }
    var pendingOrderTarget by remember { mutableStateOf<ResellProductEntity?>(null) }

    pendingOrderTarget?.let { targetResell ->
        CustomerResellOrderDialog(
            resellProduct = targetResell,
            product = currentProduct,
            defaultAddress = settings.savedDeliveryAddress,
            onlineEnabled = settings.onlinePaymentEnabled,
            codEnabled = settings.codEnabled,
            onDismiss = { pendingOrderTarget = null },
            onPlaceOrder = { variant, qty, address, scopeOpt, payMethod ->
                viewModel.placeCustomerResellOrder(
                    resellProduct = targetResell,
                    variant = variant,
                    quantity = qty,
                    address = address,
                    shippingScope = scopeOpt,
                    paymentMethod = payMethod
                )
                pendingOrderTarget = null
            }
        )
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("resell_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Resell Product", fontWeight = FontWeight.Bold, maxLines = 1) },
                actions = {
                    TextButton(
                        onClick = onOpenDashboard,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("resell_open_dashboard_top")
                    ) {
                        Icon(Icons.Outlined.Analytics, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Dashboard", color = MagentaPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp)
        ) {
            // Reseller Payout Status Banner
            Surface(
                color = if (resellerBank != null) SuccessGreen.copy(alpha = 0.08f) else MagentaLightContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (resellerBank != null) SuccessGreen.copy(alpha = 0.3f) else MagentaPrimary.copy(alpha = 0.25f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = if (resellerBank != null) Icons.Outlined.VerifiedUser else Icons.Outlined.AccountBalance,
                        contentDescription = null,
                        tint = if (resellerBank != null) SuccessGreen else MagentaPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (resellerBank != null) "Payout Account Ready" else "Add Bank Details for Payouts",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (resellerBank != null) SuccessGreen else MagentaPrimary
                        )
                        Text(
                            text = resellerBank?.let {
                                "A/C ${com.example.data.repository.ResellerBankValidator.maskAccountNumber(it.accountNumberLast4)} • ${it.upiIdDisplay}"
                            } ?: "Enter Bank Account, IFSC & UPI ID to receive reselling profits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = onOpenResellerBankDetails,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("resell_product_bank_btn")
                    ) {
                        Text(
                            if (resellerBank != null) "Edit" else "Add",
                            color = if (resellerBank != null) SuccessGreen else MagentaPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 1. Original Product & Seller Information Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProductVisual(
                            drawableKey = currentProduct.drawableKey,
                            customImageUri = currentProduct.customImageUri,
                            contentDescription = currentProduct.title,
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                currentProduct.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                "Original Product Price: ₹${currentProduct.sellingPriceInr.roundToInt()}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MagentaPrimary
                            )
                            Text(
                                "${currentProduct.category} • In Stock: ${currentProduct.stockQty} units",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Star, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(14.dp))
                                Text("${String.format("%.1f", currentProduct.rating)} (${currentProduct.reviewCount})", style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                                if (!hideUserBills) {
                                    Text("• GST ${currentProduct.gstRatePercent}%", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = CardBorder)

                    Text("Available Product Details", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    Text(currentProduct.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text(
                        "Variants: ${currentProduct.variantsCsv} • ${if (currentProduct.isInternationalShipping) "Domestic & International Shipping" else "Domestic India Shipping"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )

                    Surface(
                        color = BackgroundSoft,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.Verified,
                                contentDescription = null,
                                tint = if (currentProduct.supplierGstVerified) MagentaPrimary else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Seller Information", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Text(currentProduct.supplierName, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(
                                    if (currentProduct.supplierGstVerified) "GST Verified Supplier • ${settings.businessName}"
                                    else "Verified Marketplace Partner • ${settings.businessName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // 2. Add Your Profit Margin Card
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Add Your Profit Margin", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Enter your custom profit amount in Indian Rupees (₹). Your Original Product Price remains ₹${currentProduct.sellingPriceInr.roundToInt()} unchanged.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    OutlinedTextField(
                        value = marginInput,
                        onValueChange = { raw ->
                            val filtered = raw.filter { it.isDigit() || it == '.' }
                            if (filtered.count { it == '.' } <= 1) {
                                marginInput = filtered
                                validationError = null
                            }
                        },
                        label = { Text("Your Profit Margin (₹)") },
                        prefix = { Text("₹ ", fontWeight = FontWeight.Bold) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("resell_margin_input")
                    )

                    validationError?.let { err ->
                        Text(err, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                    }

                    Button(
                        onClick = {
                            when (val check = ResellCalculator.validateMarginInput(currentProduct.sellingPriceInr, marginInput)) {
                                is MarginValidationResult.Invalid -> validationError = check.reason
                                is MarginValidationResult.Valid -> {
                                    validationError = null
                                    viewModel.saveResellProduct(currentProduct, check.breakdown.profitMarginInr) { saved ->
                                        pendingOrderTarget = saved
                                    }
                                }
                            }
                        },
                        enabled = currentProduct.stockQty > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("book_confirm_order_btn")
                    ) {
                        Icon(Icons.Outlined.ShoppingBag, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Book / Confirm Order",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 3. Unique Resell Link, Promote & Customer Purchase Flow
            existingResell?.let { resell ->
                val shareText = ResellCalculator.buildShareCopyText(resell, settings.businessName)
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SuccessGreen)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Your Unique Resell Link is Active", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    "Final Price ₹${resell.finalResellPriceInr.roundToInt()} • Margin +₹${resell.profitMarginInr.roundToInt()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        Surface(
                            color = BackgroundSoft,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Outlined.Link, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    resell.resellLink,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MagentaPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(resell.resellLink))
                                        viewModel.emitToast("Resell link copied!")
                                    },
                                    modifier = Modifier.testTag("copy_resell_link_btn")
                                ) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy Resell Link", tint = MagentaPrimary)
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    DeviceActions.shareText(
                                        context = context,
                                        subject = "${resell.productTitle} — ₹${resell.finalResellPriceInr.roundToInt()}",
                                        text = shareText
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("share_resell_link_btn")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share", color = MagentaPrimary, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    DeviceActions.openWhatsAppBusiness(context, settings.businessPhone, shareText)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Chat, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("WhatsApp", color = SuccessGreen, maxLines = 1)
                            }
                        }

                        HorizontalDivider(color = CardBorder)

                        Button(
                            onClick = { pendingOrderTarget = resell },
                            enabled = currentProduct.stockQty > 0,
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("order_via_resell_link_btn")
                        ) {
                            Icon(Icons.Outlined.ShoppingBag, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Place Customer Order via Link (₹${resell.finalResellPriceInr.roundToInt()})",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    val firstVariant = currentProduct.variantsCsv.split(",").firstOrNull()?.trim().orEmpty().ifBlank { "Standard" }
                                    viewModel.addResellItemToCart(currentProduct, resell, firstVariant)
                                    onNavigateCart()
                                },
                                enabled = currentProduct.stockQty > 0,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Add Resell to Cart", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = onOpenDashboard,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text("Resell Dashboard", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomerResellOrderDialog(
    resellProduct: ResellProductEntity,
    product: ProductEntity,
    defaultAddress: String,
    onlineEnabled: Boolean,
    codEnabled: Boolean,
    onDismiss: () -> Unit,
    onPlaceOrder: (variant: String, qty: Int, address: String, shippingScope: String, paymentMethod: String) -> Unit
) {
    val variants = remember(product.variantsCsv) {
        product.variantsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf("Standard") }
    }
    var selectedVariant by remember { mutableStateOf(variants.first()) }
    var quantity by remember { mutableIntStateOf(1) }
    var address by remember { mutableStateOf(defaultAddress.ifBlank { "Salt Lake Sector V, Kolkata 700091" }) }
    var shippingScope by remember { mutableStateOf("Domestic (India)") }
    var paymentMethod by remember {
        mutableStateOf(
            when {
                onlineEnabled -> "UPI"
                codEnabled -> "COD"
                else -> "UPI"
            }
        )
    }

    val totalPayable = ResellCalculator.round2(resellProduct.finalResellPriceInr * quantity)
    val totalProfit = ResellCalculator.round2(resellProduct.profitMarginInr * quantity)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customer Order via Resell Link", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(product.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Surface(color = MagentaLightContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text(
                            "Customer Price: ₹${resellProduct.finalResellPriceInr.roundToInt()} / unit",
                            fontWeight = FontWeight.Bold,
                            color = MagentaPrimary
                        )
                        Text(
                            "Your Profit Earned: ₹${totalProfit.roundToInt()} (for $quantity unit${if (quantity > 1) "s" else ""})",
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreen,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Text("Variant", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    variants.forEach { variant ->
                        FilterChip(
                            selected = selectedVariant == variant,
                            onClick = { selectedVariant = variant },
                            label = { Text(variant, fontSize = 12.sp) }
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Quantity (Max ${product.stockQty})", style = MaterialTheme.typography.labelMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (quantity > 1) quantity-- }) {
                            Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = "Decrease quantity")
                        }
                        Text("$quantity", fontWeight = FontWeight.Bold)
                        IconButton(onClick = { if (quantity < product.stockQty) quantity++ }) {
                            Icon(Icons.Outlined.AddCircleOutline, contentDescription = "Increase quantity")
                        }
                    }
                }

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Customer Delivery Address") },
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Payment Method", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onlineEnabled) {
                        FilterChip(
                            selected = paymentMethod == "UPI",
                            onClick = { paymentMethod = "UPI" },
                            label = { Text("UPI (Instant Credit)") }
                        )
                    }
                    if (codEnabled) {
                        FilterChip(
                            selected = paymentMethod == "COD",
                            onClick = { paymentMethod = "COD" },
                            label = { Text("COD") }
                        )
                    }
                }
                Text(
                    if (paymentMethod == "UPI") "UPI settles immediately and adds ₹${totalProfit.roundToInt()} to Available Profit Balance."
                    else "COD profit settles automatically when order reaches Delivered status.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (address.isNotBlank()) {
                        onPlaceOrder(selectedVariant, quantity, address.trim(), shippingScope, paymentMethod)
                    }
                },
                enabled = address.isNotBlank() && product.stockQty >= quantity,
                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                modifier = Modifier.testTag("confirm_customer_resell_order_btn")
            ) {
                Text("Confirm ₹${totalPayable.roundToInt()}", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
