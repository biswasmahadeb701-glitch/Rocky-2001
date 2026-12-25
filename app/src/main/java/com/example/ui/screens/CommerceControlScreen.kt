package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.OrderEntity
import com.example.data.local.ProductEntity
import com.example.data.repository.*
import com.example.ui.components.ProductRefundToggleRow
import com.example.ui.components.ProductSourceModeSelector
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommerceControlScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenBankDetails: () -> Unit = {}
) {
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val ledger by viewModel.ledgerEntries.collectAsStateWithLifecycle()
    val walletSummary by viewModel.threePartyWalletSummary.collectAsStateWithLifecycle()
    val codRows by viewModel.codReconciliationRows.collectAsStateWithLifecycle()
    val auditLogs by viewModel.pricingAuditLogs.collectAsStateWithLifecycle()
    val cacheStatus by viewModel.cacheV2Status.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val savedBankDetails by viewModel.resellerBankDetails.collectAsStateWithLifecycle()
    val canUseDirectPayout by viewModel.canUseDirectPayout.collectAsStateWithLifecycle()
    val payoutTransactions by viewModel.directPayoutTransactions.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(2) }
    val tabs = listOf("Pricing & Source", "Release & OTP", "Wallets & Ledger", "Audit & Cache")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("commerce_control_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("Withdraw", fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            "Dropship • Own Stock • 3-Party Split • ${cacheStatus.namespace}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                edgePadding = 8.dp
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, maxLines = 1) },
                        modifier = Modifier.testTag("commerce_tab_$idx")
                    )
                }
            }

            when (selectedTab) {
                0 -> PricingAndSourceTab(products = products, viewModel = viewModel)
                1 -> OrderReleaseTab(orders = orders, viewModel = viewModel)
                2 -> WalletsAndLedgerTab(
                    summary = walletSummary,
                    ledger = ledger,
                    codRows = codRows,
                    orders = orders,
                    viewModel = viewModel,
                    canUseDirectPayout = canUseDirectPayout,
                    availableWalletBalanceInr = settings.walletBalanceInr,
                    userRole = settings.userRole,
                    savedBankDetails = savedBankDetails,
                    payoutTransactions = payoutTransactions,
                    isGatewayConfigured = settings.websiteApiBaseUrl.isNotBlank() && settings.encryptedApiToken.isNotBlank(),
                    onOpenBankDetails = onOpenBankDetails
                )
                else -> AuditAndCacheTab(
                    auditLogs = auditLogs,
                    cacheStatus = cacheStatus,
                    onRefreshCache = { viewModel.refreshCacheV2Pricing() }
                )
            }
        }
    }
}

@Composable
private fun PricingAndSourceTab(
    products: List<ProductEntity>,
    viewModel: MainViewModel
) {
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    var editingProduct by remember { mutableStateOf<ProductEntity?>(null) }
    var pendingModeWarning by remember {
        mutableStateOf<Triple<ProductEntity, ProductSourceMode, PendingOrderCheckResult>?>(null)
    }

    pendingModeWarning?.let { (prod, targetMode, check) ->
        AlertDialog(
            onDismissRequest = { pendingModeWarning = null },
            icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = WarningAmber) },
            title = { Text("Active Orders Found", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    check.buildWarningMessage(prod.title, targetMode),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setProductSourceMode(prod, targetMode)
                        pendingModeWarning = null
                    },
                    modifier = Modifier.testTag("confirm_source_mode_change_btn")
                ) {
                    Text("Change Anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingModeWarning = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    editingProduct?.let { prod ->
        ProductPricingEditorDialog(
            product = prod,
            onDismiss = { editingProduct = null },
            onSaveOwner = { src, mode, base, del, emg, comm, active ->
                viewModel.updateProductCommerceConfig(prod, src, mode, base, del, emg, comm, active)
                editingProduct = null
            },
            onSaveReseller = { attemptedBase, attemptedDel, margin, markup ->
                viewModel.updateResellerPricing(prod, attemptedBase, attemptedDel, margin, markup)
                editingProduct = null
            }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Switch any product between DROPSHIP and OWN_STOCK safely. Existing orders keep their original price & source snapshots.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        items(products, key = { it.id }) { prod ->
            val preview = remember(prod) { RevenueDistributionEngine.calculateFromProduct(prod, 1) }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prod.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${preview.sourceType.code} • ${preview.fulfillmentMode.code} • Stock: ${prod.stockQty}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        FilledTonalButton(
                            onClick = { editingProduct = prod },
                            modifier = Modifier.testTag("edit_pricing_btn_${prod.id}")
                        ) {
                            Text("Configure")
                        }
                    }
                    HorizontalDivider(color = CardBorder)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Base: ₹${preview.unitBasePrice.toPlainString()}", style = MaterialTheme.typography.bodySmall)
                        Text("Margin: ₹${preview.unitResellerMargin.toPlainString()}", style = MaterialTheme.typography.bodySmall)
                        Text("Del: ₹${preview.deliveryCharge.toPlainString()}+${preview.deliveryMarkup.toPlainString()}", style = MaterialTheme.typography.bodySmall)
                        Text("Emg: ₹${preview.emergencyCharge.toPlainString()}", style = MaterialTheme.typography.bodySmall)
                    }
                    Surface(
                        color = BackgroundSoft,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Owner ₹${preview.ownerEarning.toPlainString()}", style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                            Text("Reseller ₹${preview.resellerEarning.toPlainString()}", style = MaterialTheme.typography.labelSmall)
                            Text("Partner ₹${preview.deliveryPartnerEarning.toPlainString()}", style = MaterialTheme.typography.labelSmall)
                            if (preview.supplierAmount.compareTo(MoneyMath.ZERO) > 0) {
                                Text("Supplier ₹${preview.supplierAmount.toPlainString()}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }
                    }
                    ProductRefundToggleRow(
                        refundEnabled = prod.refundEnabled,
                        enabled = runtimeConfig.featureProductRefund,
                        onToggle = { enabled -> viewModel.setProductRefundEnabled(prod, enabled) },
                        testTag = "admin_refund_switch_${prod.id}"
                    )
                    ProductSourceModeSelector(
                        selectedMode = ProductSourceMode.fromProduct(prod),
                        resellEnabled = runtimeConfig.featureResellMode,
                        myProductEnabled = runtimeConfig.featureMyProductMode,
                        onSelect = { nextMode ->
                            if (nextMode != ProductSourceMode.fromProduct(prod)) {
                                viewModel.checkPendingOrdersForProduct(prod) { check ->
                                    if (check.hasActiveOrders) {
                                        pendingModeWarning = Triple(prod, nextMode, check)
                                    } else {
                                        viewModel.setProductSourceMode(prod, nextMode)
                                    }
                                }
                            }
                        },
                        testTagPrefix = "admin_source_mode_${prod.id}"
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductPricingEditorDialog(
    product: ProductEntity,
    onDismiss: () -> Unit,
    onSaveOwner: (ProductSourceType, FulfillmentMode, java.math.BigDecimal, java.math.BigDecimal, java.math.BigDecimal, java.math.BigDecimal, Boolean) -> Unit,
    onSaveReseller: (java.math.BigDecimal, java.math.BigDecimal, java.math.BigDecimal, java.math.BigDecimal) -> Unit
) {
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Owner Controls, 1 = Reseller Markup
    var source by remember { mutableStateOf(ProductSourceType.fromCode(product.sourceType)) }
    var fulfillment by remember { mutableStateOf(FulfillmentMode.fromCode(product.fulfillmentMode)) }
    var basePrice by remember { mutableStateOf(ProductPricingGuard.effectiveBasePrice(product).toPlainString()) }
    var deliveryCharge by remember { mutableStateOf(MoneyMath.bd(product.deliveryCharge).toPlainString()) }
    var emergencyCharge by remember { mutableStateOf(MoneyMath.bd(product.emergencyCharge).toPlainString()) }
    var commRate by remember { mutableStateOf(MoneyMath.bd(product.ownerCommissionRatePercent).toPlainString()) }
    var resellerMargin by remember { mutableStateOf(MoneyMath.bd(product.resellerMargin).toPlainString()) }
    var deliveryMarkup by remember { mutableStateOf(MoneyMath.bd(product.deliveryMarkup).toPlainString()) }
    var isActive by remember { mutableStateOf(product.isActive) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configure Pricing & Source", maxLines = 1) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = modeTab == 0, onClick = { modeTab = 0; errorMsg = null }, label = { Text("Owner") })
                    FilterChip(selected = modeTab == 1, onClick = { modeTab = 1; errorMsg = null }, label = { Text("Reseller") })
                }
                if (modeTab == 0) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProductSourceType.entries.forEach { st ->
                            FilterChip(selected = source == st, onClick = { source = st }, label = { Text(st.code) })
                        }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FulfillmentMode.entries.forEach { fm ->
                            FilterChip(selected = fulfillment == fm, onClick = { fulfillment = fm }, label = { Text(fm.code) })
                        }
                    }
                    OutlinedTextField(value = basePrice, onValueChange = { basePrice = it }, label = { Text("Base Price (Protected ₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = deliveryCharge, onValueChange = { deliveryCharge = it }, label = { Text("Original Delivery Cost (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = emergencyCharge, onValueChange = { emergencyCharge = it }, label = { Text("Emergency / Handling Charge (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    if (source == ProductSourceType.DROPSHIP) {
                        OutlinedTextField(value = commRate, onValueChange = { commRate = it }, label = { Text("Owner Commission (%)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isActive, onCheckedChange = { isActive = it })
                        Text("Active Listing (is_active)")
                    }
                } else {
                    Text(
                        "Resellers cannot lower Base Price or Original Delivery Cost. Attempts are blocked & audited.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(value = basePrice, onValueChange = { basePrice = it }, label = { Text("Base Price (Protected ₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = deliveryCharge, onValueChange = { deliveryCharge = it }, label = { Text("Original Delivery Cost (Protected ₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = resellerMargin, onValueChange = { resellerMargin = it }, label = { Text("Reseller Margin (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = deliveryMarkup, onValueChange = { deliveryMarkup = it }, label = { Text("Delivery Markup (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                }
                errorMsg?.let { Text(it, color = ErrorRed, style = MaterialTheme.typography.labelSmall) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (modeTab == 0) {
                    val b = MoneyMath.bdString(basePrice)
                    val d = MoneyMath.bdString(deliveryCharge)
                    val e = MoneyMath.bdString(emergencyCharge)
                    val c = MoneyMath.bdString(commRate)
                    if (b == null || d == null || e == null || c == null) {
                        errorMsg = "Enter valid numeric values."
                    } else onSaveOwner(source, fulfillment, b, d, e, c, isActive)
                } else {
                    val ab = MoneyMath.bdString(basePrice)
                    val ad = MoneyMath.bdString(deliveryCharge)
                    val m = MoneyMath.bdString(resellerMargin)
                    val mk = MoneyMath.bdString(deliveryMarkup)
                    if (ab == null || ad == null || m == null || mk == null) {
                        errorMsg = "Enter valid numeric values."
                    } else onSaveReseller(ab, ad, m, mk)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun OrderReleaseTab(
    orders: List<OrderEntity>,
    viewModel: MainViewModel
) {
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    var verifyTarget by remember { mutableStateOf<OrderEntity?>(null) }
    var refundTarget by remember { mutableStateOf<OrderEntity?>(null) }
    var latestGeneratedOtp by remember { mutableStateOf<Pair<String, String>?>(null) }

    latestGeneratedOtp?.let { (orderNo, otp) ->
        AlertDialog(
            onDismissRequest = { latestGeneratedOtp = null },
            title = { Text("Delivery OTP • $orderNo") },
            text = { Text("Share this one-time code with the customer to confirm delivery: $otp\n(Only the SHA-256 hash is stored in the database.)") },
            confirmButton = { Button(onClick = { latestGeneratedOtp = null }) { Text("Done") } }
        )
    }

    verifyTarget?.let { order ->
        var otpInput by remember { mutableStateOf("") }
        var podRef by remember { mutableStateOf("") }
        var windowDays by remember { mutableStateOf("7") }
        AlertDialog(
            onDismissRequest = { verifyTarget = null },
            title = { Text("Verify Delivery • ${order.orderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = otpInput, onValueChange = { otpInput = it }, label = { Text("6-Digit OTP") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    OutlinedTextField(value = podRef, onValueChange = { podRef = it }, label = { Text("Or Proof-of-Delivery Ref") }, singleLine = true)
                    OutlinedTextField(value = windowDays, onValueChange = { windowDays = it }, label = { Text("Return Window (days)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.verifyOrderDelivery(order, otpInput, podRef, windowDays.toIntOrNull() ?: 7)
                    verifyTarget = null
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { verifyTarget = null }) { Text("Cancel") } }
        )
    }

    refundTarget?.let { order ->
        var amountInput by remember { mutableStateOf(MoneyMath.bd(order.totalAmountInr).toPlainString()) }
        var reasonInput by remember { mutableStateOf("Customer return") }
        var includeDelivery by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { refundTarget = null },
            title = { Text("Refund & Reversal • ${order.orderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amountInput, onValueChange = { amountInput = it }, label = { Text("Refund Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = reasonInput, onValueChange = { reasonInput = it }, label = { Text("Reason") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeDelivery, onCheckedChange = { includeDelivery = it })
                        Text("Reverse delivery partner fee share")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = MoneyMath.bdString(amountInput) ?: MoneyMath.ZERO
                    viewModel.processPartialOrFullRefund(order, amt, reasonInput, includeDelivery)
                    refundTarget = null
                }) { Text("Post Reversal") }
            },
            dismissButton = { TextButton(onClick = { refundTarget = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (orders.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No orders yet. Place an order to see pricing snapshots, OTP verification, and 5-gate payment release.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        }
        items(orders, key = { it.id }) { order ->
            val report = remember(order) { PaymentReleasePolicy.evaluate(order) }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(order.orderNumber, fontWeight = FontWeight.Bold)
                        AssistChip(onClick = {}, label = { Text(order.paymentReleaseStatus) })
                    }
                    Text(
                        "Snapshot: ${order.sourceType} • ${order.fulfillmentMode} • Verification: ${order.deliveryVerificationStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Owner ₹${MoneyMath.bd(order.ownerEarning).toPlainString()} | Reseller ₹${MoneyMath.bd(order.resellerEarning).toPlainString()} | Partner ₹${MoneyMath.bd(order.deliveryPartnerEarning).toPlainString()} | Supplier ₹${MoneyMath.bd(order.supplierAmount).toPlainString()}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (!report.eligible && report.blockingReasons.isNotEmpty()) {
                        Text("Locked: ${report.blockingReasons.first()}", style = MaterialTheme.typography.labelSmall, color = WarningAmber)
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.generateOrderDeliveryOtp(order) { otp -> latestGeneratedOtp = order.orderNumber to otp } }) {
                            Text("Send OTP")
                        }
                        OutlinedButton(onClick = { verifyTarget = order }) {
                            Text("Verify POD/OTP")
                        }
                        Button(enabled = report.eligible, onClick = { viewModel.releaseOrderFunds(order) }) {
                            Text("Release Funds")
                        }
                        if (runtimeConfig.featureProductRefund) {
                            TextButton(
                                onClick = { refundTarget = order },
                                modifier = Modifier.testTag("order_refund_reverse_btn_${order.id}")
                            ) {
                                Text("Refund/Reverse", color = ErrorRed)
                            }
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .testTag("order_refunds_off_badge_${order.id}")
                            ) {
                                Text(
                                    text = "Refunds OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
