package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ResellOrderEntity
import com.example.data.local.ResellProductEntity
import com.example.data.repository.MarginValidationResult
import com.example.data.repository.ResellCalculator
import com.example.ui.components.ProductVisual
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.util.DeviceActions
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResellDashboardScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenProductDetail: (Long) -> Unit,
    onOpenResellProduct: (Long) -> Unit,
    onOpenWithdrawAccount: () -> Unit,
    onOpenBankDetails: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val summary by viewModel.resellDashboardSummary.collectAsStateWithLifecycle()
    val resellProducts by viewModel.resellProducts.collectAsStateWithLifecycle()
    val resellOrders by viewModel.resellOrders.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()
    val resellerBank by viewModel.resellerBankDetails.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var editingTarget by remember { mutableStateOf<ResellProductEntity?>(null) }
    var orderLinkTarget by remember { mutableStateOf<ResellProductEntity?>(null) }

    editingTarget?.let { target ->
        EditMarginDialog(
            resellProduct = target,
            onDismiss = { editingTarget = null },
            onSaveMargin = { newMargin ->
                viewModel.updateResellMargin(target, newMargin)
                editingTarget = null
            }
        )
    }

    orderLinkTarget?.let { target ->
        val prod = allProducts.find { it.id == target.productId }
        if (prod != null) {
            CustomerResellOrderDialog(
                resellProduct = target,
                product = prod,
                defaultAddress = settings.savedDeliveryAddress,
                onlineEnabled = settings.onlinePaymentEnabled,
                codEnabled = settings.codEnabled,
                onDismiss = { orderLinkTarget = null },
                onPlaceOrder = { variant, qty, address, scopeOpt, payMethod ->
                    viewModel.placeCustomerResellOrder(
                        resellProduct = target,
                        variant = variant,
                        quantity = qty,
                        address = address,
                        shippingScope = scopeOpt,
                        paymentMethod = payMethod
                    )
                    orderLinkTarget = null
                    selectedTab = 1
                }
            )
        }
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("resell_dashboard_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Resell Dashboard", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(
                        onClick = onOpenBankDetails,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("dashboard_bank_payout_btn")
                    ) {
                        Icon(Icons.Outlined.AccountBalance, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Bank & UPI", color = MagentaPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Summary Metrics Grid (6 Required Metrics)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DashboardKpiCard(
                            title = "Total Resell Products",
                            value = "${summary.totalResellProducts}",
                            icon = Icons.Outlined.Sell,
                            accentColor = MagentaPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        DashboardKpiCard(
                            title = "Total Orders",
                            value = "${summary.totalOrders}",
                            icon = Icons.Outlined.ShoppingBag,
                            accentColor = MagentaPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DashboardKpiCard(
                            title = "Pending Orders",
                            value = "${summary.pendingOrders}",
                            icon = Icons.Outlined.PendingActions,
                            accentColor = WarningAmber,
                            modifier = Modifier.weight(1f)
                        )
                        DashboardKpiCard(
                            title = "Completed Orders",
                            value = "${summary.completedOrders}",
                            icon = Icons.Outlined.TaskAlt,
                            accentColor = SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        DashboardKpiCard(
                            title = "Total Earned Profit",
                            value = "₹${summary.totalEarnedProfitInr.roundToInt()}",
                            icon = Icons.Outlined.TrendingUp,
                            accentColor = SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        DashboardKpiCard(
                            title = "Available Profit Balance",
                            value = "₹${summary.availableProfitBalanceInr.roundToInt()}",
                            icon = Icons.Outlined.AccountBalanceWallet,
                            accentColor = MagentaPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (summary.pendingProfitInr > 0.0) {
                        Surface(
                            color = Color(0xFFFFF8E1),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(18.dp))
                                Text(
                                    "₹${summary.pendingProfitInr.roundToInt()} pending profit from active COD orders (credits on delivery).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Reseller Bank Details & Payment Information Card (Masked last 4 digits only)
            item {
                ResellerBankDetailsCard(
                    details = resellerBank,
                    onEditClick = onOpenBankDetails,
                    showActionButton = true
                )
            }

            // Tab Switcher: Products vs Orders
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text("Resell Products (${resellProducts.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MagentaLightContainer,
                            selectedLabelColor = MagentaPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("resell_tab_products")
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text("Orders & Profit (${resellOrders.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MagentaLightContainer,
                            selectedLabelColor = MagentaPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("resell_tab_orders")
                    )
                }
            }

            if (selectedTab == 0) {
                if (resellProducts.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, CardBorder),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp)
                            ) {
                                Icon(Icons.Outlined.Sell, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(44.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("No resell products published yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Open any product and tap Resell beside Buy Now to set your profit margin and generate your unique link.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(resellProducts, key = { it.id }) { item ->
                        ResellProductManageCard(
                            item = item,
                            onCopyLink = {
                                clipboard.setText(AnnotatedString(item.resellLink))
                                viewModel.emitToast("Copied resell link!")
                            },
                            onShareLink = {
                                DeviceActions.shareText(
                                    context = context,
                                    subject = "${item.productTitle} — ₹${item.finalResellPriceInr.roundToInt()}",
                                    text = ResellCalculator.buildShareCopyText(item, settings.businessName)
                                )
                            },
                            onEditMargin = { editingTarget = item },
                            onOrderViaLink = { orderLinkTarget = item },
                            onTogglePublished = { viewModel.toggleResellPublished(item) },
                            onOpenProduct = { onOpenResellProduct(item.productId) }
                        )
                    }
                }
            } else {
                if (resellOrders.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            border = BorderStroke(1.dp, CardBorder),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp)
                            ) {
                                Icon(Icons.Outlined.ReceiptLong, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(44.dp))
                                Spacer(Modifier.height(8.dp))
                                Text("No resell orders yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Share your unique resell links or place a customer order via link to see live profit tracking here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(resellOrders, key = { it.id }) { ro ->
                        ResellOrderCard(
                            order = ro,
                            onOpenProduct = { onOpenProductDetail(ro.productId) },
                            onAdvanceStatus = { next -> viewModel.advanceResellOrderStatus(ro, next) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardKpiCard(
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = accentColor)
        }
    }
}

@Composable
private fun ResellProductManageCard(
    item: ResellProductEntity,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onEditMargin: () -> Unit,
    onOrderViaLink: () -> Unit,
    onTogglePublished: () -> Unit,
    onOpenProduct: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ProductVisual(
                    drawableKey = item.drawableKey,
                    customImageUri = item.customImageUri,
                    contentDescription = item.productTitle,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.productTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Original: ₹${item.originalPriceInr.roundToInt()}  •  Final: ₹${item.finalResellPriceInr.roundToInt()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MagentaPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Profit Margin: +₹${item.profitMarginInr.roundToInt()} • ${if (item.isPublished) "Published" else "Paused"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.isPublished) SuccessGreen else WarningAmber
                    )
                }
            }

            Text(
                item.resellLink,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onEditMargin, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text("Edit Margin", maxLines = 1)
                }
                OutlinedButton(onClick = onCopyLink, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text("Copy Link", maxLines = 1)
                }
                IconButton(onClick = onShareLink) {
                    Icon(Icons.Filled.Share, contentDescription = "Share Link", tint = MagentaPrimary)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onOrderViaLink,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text("Order via Link", color = Color.White, maxLines = 1)
                }
                OutlinedButton(onClick = onOpenProduct, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Settings", maxLines = 1)
                }
                OutlinedButton(onClick = onTogglePublished, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (item.isPublished) "Pause" else "Resume", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ResellOrderCard(
    order: ResellOrderEntity,
    onOpenProduct: () -> Unit,
    onAdvanceStatus: (String) -> Unit
) {
    val profitColor = when (order.profitStatus) {
        "CREDITED" -> SuccessGreen
        "CANCELLED" -> ErrorRed
        else -> WarningAmber
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(order.orderNumber, style = MaterialTheme.typography.titleSmall, color = MagentaPrimary, fontWeight = FontWeight.Bold)
                Surface(color = profitColor.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        "${order.orderStatus} • Profit ${order.profitStatus}",
                        color = profitColor,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text("${order.quantity}x ${order.productTitle} (${order.selectedVariant})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Original: ₹${order.originalUnitPriceInr.roundToInt()} → Resell: ₹${order.finalResellUnitPriceInr.roundToInt()} (${order.paymentMethod})",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Text(
                "Profit Earned: +₹${order.totalProfitInr.roundToInt()}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = profitColor
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenProduct, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text("View Product", maxLines = 1)
                }
                if (order.orderStatus != "Delivered" && order.orderStatus != "Return Requested") {
                    val next = when (order.orderStatus) {
                        "Confirmed" -> "Packed"
                        "Packed" -> "Shipped"
                        "Shipped" -> "Out for Delivery"
                        else -> "Delivered"
                    }
                    Button(
                        onClick = { onAdvanceStatus(next) },
                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text(if (next == "Delivered") "Mark Delivered" else "Mark $next", color = Color.White, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditMarginDialog(
    resellProduct: ResellProductEntity,
    onDismiss: () -> Unit,
    onSaveMargin: (Double) -> Unit
) {
    var marginText by remember { mutableStateOf(resellProduct.profitMarginInr.roundToInt().toString()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val previewMargin = marginText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val preview = ResellCalculator.calculateBreakdown(resellProduct.originalPriceInr, previewMargin)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profit Margin", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(resellProduct.productTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Original Product Price: ₹${preview.originalPriceInr.roundToInt()}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                OutlinedTextField(
                    value = marginText,
                    onValueChange = { raw ->
                        val filtered = raw.filter { it.isDigit() || it == '.' }
                        if (filtered.count { it == '.' } <= 1) {
                            marginText = filtered
                            errorMsg = null
                        }
                    },
                    label = { Text("New Profit Margin (₹)") },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "New Final Resell Price: ₹${preview.finalResellPriceInr.roundToInt()} (Profit +₹${preview.profitMarginInr.roundToInt()})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MagentaPrimary,
                    fontWeight = FontWeight.Bold
                )
                errorMsg?.let { Text(it, color = ErrorRed, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (val res = ResellCalculator.validateMarginInput(resellProduct.originalPriceInr, marginText)) {
                        is MarginValidationResult.Invalid -> errorMsg = res.reason
                        is MarginValidationResult.Valid -> onSaveMargin(res.breakdown.profitMarginInr)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
            ) {
                Text("Update Margin", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
