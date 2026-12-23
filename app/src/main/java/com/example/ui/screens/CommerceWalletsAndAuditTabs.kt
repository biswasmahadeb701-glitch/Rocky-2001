package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.DirectPayoutTransactionEntity
import com.example.data.local.OrderEntity
import com.example.data.local.PricingAuditLogEntity
import com.example.data.local.ResellerBankDetailsEntity
import com.example.data.local.WalletLedgerEntryEntity
import com.example.ui.components.DirectFundTransferSection
import com.example.data.repository.CodReconciliationRow
import com.example.data.repository.MoneyMath
import com.example.data.repository.ThreePartyWalletSummary
import com.example.system.CacheVersionManager
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WalletsAndLedgerTab(
    summary: ThreePartyWalletSummary,
    ledger: List<WalletLedgerEntryEntity>,
    codRows: List<CodReconciliationRow>,
    orders: List<OrderEntity>,
    viewModel: MainViewModel,
    canUseDirectPayout: Boolean = false,
    availableWalletBalanceInr: Double = 0.0,
    userRole: String = "customer",
    savedBankDetails: ResellerBankDetailsEntity? = null,
    payoutTransactions: List<DirectPayoutTransactionEntity> = emptyList(),
    isGatewayConfigured: Boolean = false,
    onOpenBankDetails: () -> Unit = {}
) {
    var reconcileTarget by remember { mutableStateOf<OrderEntity?>(null) }
    val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }

    reconcileTarget?.let { order ->
        var collectedInput by remember { mutableStateOf(MoneyMath.bd(order.totalAmountInr).toPlainString()) }
        AlertDialog(
            onDismissRequest = { reconcileTarget = null },
            title = { Text("COD Cash Reconciliation • ${order.orderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Expected COD: ₹${MoneyMath.bd(order.totalAmountInr).toPlainString()}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = collectedInput,
                        onValueChange = { collectedInput = it },
                        label = { Text("Actual Cash Collected (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = MoneyMath.bdString(collectedInput) ?: MoneyMath.ZERO
                    viewModel.reconcileCodCash(order, amt)
                    reconcileTarget = null
                }) { Text("Reconcile") }
            },
            dismissButton = { TextButton(onClick = { reconcileTarget = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (canUseDirectPayout) {
            item {
                DirectFundTransferSection(
                    availableWalletBalanceInr = availableWalletBalanceInr,
                    userRole = userRole,
                    savedDetails = savedBankDetails,
                    transactions = payoutTransactions,
                    isGatewayConfigured = isGatewayConfigured,
                    onInitiateTransfer = { amount, method, onDone ->
                        viewModel.initiateDirectPayout(
                            amountInr = amount,
                            method = method,
                            onResult = onDone
                        )
                    },
                    onRefreshStatus = { txId -> viewModel.refreshDirectPayoutStatus(txId) },
                    onScrollToBankForm = onOpenBankDetails
                )
            }
        }
        item {
            Text("Independent Wallets (Ledger-Derived)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WalletStatCard("Owner Wallet", "₹${summary.ownerWalletBalance.toPlainString()}", SuccessGreen, Modifier.weight(1f))
                WalletStatCard("Reseller Wallet", "₹${summary.resellerWalletBalance.toPlainString()}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WalletStatCard("Delivery Partner", "₹${summary.deliveryPartnerWalletBalance.toPlainString()}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                WalletStatCard("Held (Locked)", "₹${summary.heldUnreleasedTotal.toPlainString()}", WarningAmber, Modifier.weight(1f))
            }
        }

        if (codRows.isNotEmpty()) {
            item {
                Text("COD Cash Reconciliation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(codRows, key = { it.orderNumber }) { row ->
                val linkedOrder = orders.find { it.orderNumber == row.orderNumber }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (row.isMismatch) ErrorRed else CardBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(row.orderNumber, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Expected ₹${row.expectedCodInr.toPlainString()} • Collected ₹${row.collectedCashInr.toPlainString()} • Var ₹${row.varianceInr.toPlainString()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (row.isMismatch) ErrorRed else SuccessGreen
                            )
                        }
                        if (linkedOrder != null) {
                            OutlinedButton(onClick = { reconcileTarget = linkedOrder }) { Text("Match Cash") }
                        }
                    }
                }
            }
        }

        item {
            Text("Central Immutable Ledger (${ledger.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        items(ledger.take(50), key = { it.id }) { entry ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${entry.accountType} • ${entry.transactionType}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(entry.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text("${entry.referenceOrderNumber} • ${dateFmt.format(Date(entry.createdAtMillis))}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Text(
                        "${if (entry.entryType == "CREDIT") "+" else "-"}₹${MoneyMath.bd(entry.amountInr).toPlainString()}",
                        fontWeight = FontWeight.Bold,
                        color = if (entry.entryType == "CREDIT") SuccessGreen else ErrorRed
                    )
                }
            }
        }
    }
}

@Composable
private fun WalletStatCard(title: String, value: String, accent: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}

@Composable
fun AuditAndCacheTab(
    auditLogs: List<PricingAuditLogEntity>,
    cacheStatus: CacheVersionManager.CacheStatus,
    onRefreshCache: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Cached, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Cache Namespace: ${cacheStatus.namespace}", fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "App vCode: ${cacheStatus.cachedVersionCode} • Pricing Epoch #${cacheStatus.pricingEpoch} • Catalog Epoch #${cacheStatus.catalogEpoch}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(cacheStatus.lastReason, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onRefreshCache,
                        modifier = Modifier.testTag("refresh_cache_v2_btn")
                    ) {
                        Text("Invalidate Stale Pricing Cache")
                    }
                }
            }
        }

        item {
            Text("Pricing & Source Audit Log (${auditLogs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }

        if (auditLogs.isEmpty()) {
            item {
                Text("All owner/reseller pricing edits and blocked base-price attempts appear here immutably.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        } else {
            items(auditLogs, key = { it.id }) { log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (log.outcome == "BLOCKED") ErrorRed else CardBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${log.actorRole} • ${log.fieldChanged}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                            Text(log.outcome, color = if (log.outcome == "BLOCKED") ErrorRed else SuccessGreen, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                        Text(log.productTitle, style = MaterialTheme.typography.bodySmall)
                        Text("${log.oldValue} -> ${log.newValue}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        if (log.notes.isNotBlank()) Text(log.notes, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text(dateFmt.format(Date(log.createdAtMillis)), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                }
            }
        }
    }
}
