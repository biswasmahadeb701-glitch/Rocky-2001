package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.OrderEntity
import com.example.ui.components.ProductVisual
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.util.DeviceActions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartCheckoutScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOrderPlaced: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cart by viewModel.cartItems.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    var address by remember(settings.savedDeliveryAddress) {
        mutableStateOf(settings.savedDeliveryAddress)
    }
    var shippingScope by remember { mutableStateOf("Domestic (India)") }
    var paymentMethod by remember(settings.onlinePaymentEnabled, settings.codEnabled) {
        mutableStateOf(
            when {
                settings.onlinePaymentEnabled -> "UPI"
                settings.codEnabled -> "COD"
                else -> ""
            }
        )
    }
    var showLocationRationale by remember { mutableStateOf(false) }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.any { it }) {
            scope.launch {
                val resolved = DeviceActions.getApproximateAddressFromLocation(context)
                if (!resolved.isNullOrBlank()) address = resolved
            }
        } else {
            viewModel.emitToast("Location permission denied")
        }
    }

    if (showLocationRationale) {
        AlertDialog(
            onDismissRequest = { showLocationRationale = false },
            title = { Text("Delivery Location Access") },
            text = { Text("Allow location access only to auto-fill your current city and pincode for delivery.") },
            confirmButton = {
                Button(onClick = {
                    showLocationRationale = false
                    locationLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                            Manifest.permission.ACCESS_FINE_LOCATION
                        )
                    )
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showLocationRationale = false }) { Text("Enter Manually") }
            }
        )
    }

    val subtotal = cart.sumOf { (it.unitPriceInr + it.resellerMarginInr) * it.quantity }
    val shippingFee = if (shippingScope.startsWith("International")) 450.0 else 0.0
    val total = subtotal + shippingFee

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Cart & Checkout", fontWeight = FontWeight.Bold) }
            )
        },
        bottomBar = {
            if (cart.isNotEmpty()) {
                Surface(color = SurfaceWhite, shadowElevation = 8.dp) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(14.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Total Payable", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Text("₹${total.toInt()}", style = MaterialTheme.typography.titleLarge, color = MagentaPrimary)
                        }
                        val canPlaceOrder = address.isNotBlank() && paymentMethod.isNotBlank()
                        Button(
                            onClick = {
                                if (canPlaceOrder) {
                                    viewModel.saveDeliveryAddress(address)
                                    viewModel.placeOrder(address, shippingScope, paymentMethod)
                                    onOrderPlaced()
                                }
                            },
                            enabled = canPlaceOrder,
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("place_order_button")
                        ) {
                            Text("Confirm Order", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (cart.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.ShoppingCart, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(56.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Your cart is empty", style = MaterialTheme.typography.titleMedium)
                    Text("Add sarees, jewelry or accessories to checkout", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                items(cart, key = { it.id }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(10.dp)
                        ) {
                            ProductVisual(
                                drawableKey = item.drawableKey,
                                customImageUri = item.customImageUri,
                                contentDescription = item.productTitle,
                                modifier = Modifier
                                    .size(70.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.productTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text("Variant: ${item.selectedVariant}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                val effectivePrice = (item.unitPriceInr + item.resellerMarginInr).toInt()
                                Text("₹$effectivePrice", fontWeight = FontWeight.Bold, color = MagentaPrimary)
                                if (item.resellerMarginInr > 0.0) {
                                    Text(
                                        "Resell Price (Includes ₹${item.resellerMarginInr.toInt()} Margin)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SuccessGreen
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { viewModel.updateCartQty(item, -1) }) {
                                    Icon(Icons.Outlined.RemoveCircleOutline, contentDescription = "Decrease")
                                }
                                Text("${item.quantity}", fontWeight = FontWeight.Bold)
                                IconButton(onClick = { viewModel.updateCartQty(item, 1) }) {
                                    Icon(Icons.Outlined.AddCircleOutline, contentDescription = "Increase")
                                }
                            }
                        }
                    }
                }

                // Shipping Address & Domestic/International
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Delivery Address", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { viewModel.saveDeliveryAddress(address) }) {
                                        Text("Save")
                                    }
                                    TextButton(onClick = { showLocationRationale = true }) {
                                        Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Use GPS")
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = address,
                                onValueChange = { address = it },
                                label = { Text("Full Address & Pincode") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Domestic (India)", "International Export").forEach { scopeOpt ->
                                    FilterChip(
                                        selected = shippingScope == scopeOpt,
                                        onClick = { shippingScope = scopeOpt },
                                        label = { Text(scopeOpt) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Payment Methods
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Payment Method", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(6.dp))
                            if (settings.onlinePaymentEnabled) {
                                PaymentOptionRow("UPI (GPay / PhonePe / Paytm)", paymentMethod == "UPI") {
                                    paymentMethod = "UPI"
                                }
                            }
                            if (settings.codEnabled) {
                                PaymentOptionRow("Cash on Delivery (COD)", paymentMethod == "COD") {
                                    paymentMethod = "COD"
                                }
                            }
                            if (!settings.onlinePaymentEnabled && !settings.codEnabled) {
                                Text(
                                    "UPI & COD are currently paused in Account Settings.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WarningAmber
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentOptionRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            colors = RadioButtonDefaults.colors(selectedColor = MagentaPrimary)
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun OrdersScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val splitConfig by viewModel.splitTaxConfig.collectAsStateWithLifecycle()
    val adminUnlocked by viewModel.adminController.adminUnlocked.collectAsStateWithLifecycle()
    val hideUserBills = com.example.gstsplit.SplitAccessGuard.shouldHideBillsForCaller(
        role = com.example.gstsplit.SplitAccessRole.fromSession(adminUnlocked, settings.userRole),
        config = splitConfig
    )
    var selectedInvoiceOrder by remember { mutableStateOf<OrderEntity?>(null) }

    if (!hideUserBills) {
        selectedInvoiceOrder?.let { ord ->
            AlertDialog(
                onDismissRequest = { selectedInvoiceOrder = null },
                title = { Text("GST Tax Invoice • ${ord.gstInvoiceNumber}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(settings.businessName, fontWeight = FontWeight.Bold)
                        Text("Phone: ${settings.businessPhone} | ${settings.businessEmail}", style = MaterialTheme.typography.bodySmall)
                        Text("Seller GSTIN/EID: ${ord.sellerGstinOrEid}", style = MaterialTheme.typography.bodySmall, color = MagentaPrimary)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text("Order: ${ord.orderNumber}", fontWeight = FontWeight.SemiBold)
                        Text(ord.itemsSummary, style = MaterialTheme.typography.bodySmall)
                        Text("Taxable + GST Included: ₹${"%.2f".format(ord.gstAmountInr)}", style = MaterialTheme.typography.bodySmall)
                        Text("Total Paid/Due: ₹${ord.totalAmountInr.toInt()} (${ord.paymentMethod})", fontWeight = FontWeight.Bold)
                        Text("Ship To: ${ord.shippingAddress}", style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val copy = "GST Invoice ${ord.gstInvoiceNumber}\n${settings.businessName}\nOrder ${ord.orderNumber}\nItems: ${ord.itemsSummary}\nTotal: ₹${ord.totalAmountInr.toInt()} (GST: ₹${"%.2f".format(ord.gstAmountInr)})"
                            DeviceActions.openWhatsAppBusiness(context, settings.businessPhone, copy)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                    ) {
                        Text("Share WhatsApp Copy")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { selectedInvoiceOrder = null }) { Text("Close") }
                }
            )
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundSoft)
    ) {
        item {
            Text("My Orders & Tracking", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (hideUserBills) "Live order status & delivery tracking"
                else "Live status, GST invoice copies & delivery tracking",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        if (orders.isEmpty()) {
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
                            .padding(28.dp)
                    ) {
                        Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("No orders placed yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (hideUserBills) "Checkout from your cart to track live delivery status"
                            else "Checkout from your cart to generate live tracking & GST invoice",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(orders, key = { it.id }) { ord ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(ord.orderNumber, style = MaterialTheme.typography.titleSmall, color = MagentaPrimary)
                            Surface(color = SuccessContainer, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    ord.orderStatus,
                                    color = SuccessGreen,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(ord.itemsSummary, style = MaterialTheme.typography.bodyMedium)
                        Text("₹${ord.totalAmountInr.toInt()} • ${ord.paymentMethod} (${ord.paymentStatus})", style = MaterialTheme.typography.labelLarge)
                        Text("${ord.shippingScope} • Partner: ${com.example.util.PartnerDisplayFormatter.normalizePartnerName(ord.deliveryPartnerName)}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!hideUserBills) {
                                OutlinedButton(
                                    onClick = { selectedInvoiceOrder = ord },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("GST Bill", maxLines = 1)
                                }
                            }
                            if (ord.orderStatus != "Delivered" && ord.orderStatus != "Return Requested") {
                                Button(
                                    onClick = {
                                        val next = when (ord.orderStatus) {
                                            "Confirmed" -> "Packed"
                                            "Packed" -> "Shipped"
                                            "Shipped" -> "Out for Delivery"
                                            else -> "Delivered"
                                        }
                                        viewModel.advanceOrderStatus(ord, next)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Track Next", maxLines = 1)
                                }
                            } else if (ord.orderStatus == "Delivered") {
                                val canRefund = com.example.data.repository.RefundEligibilityValidator.canShowReturnButton(
                                    order = ord,
                                    allProducts = allProducts,
                                    globalRefundFeatureEnabled = runtimeConfig.featureProductRefund
                                )
                                if (canRefund) {
                                    OutlinedButton(
                                        onClick = { viewModel.requestReturn(ord) },
                                        modifier = Modifier.weight(1f).testTag("order_return_btn_${ord.id}")
                                    ) {
                                        Text("Return", maxLines = 1)
                                    }
                                } else {
                                    Surface(
                                        color = Color(0xFFFEE2E2),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 40.dp).testTag("order_non_refundable_${ord.id}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                            Text(
                                                text = com.example.data.repository.RefundEligibilityValidator.REFUNDS_DISABLED_MESSAGE_BN,
                                                color = ErrorRed,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
