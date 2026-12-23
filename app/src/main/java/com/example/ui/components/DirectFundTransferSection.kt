package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DirectPayoutTransactionEntity
import com.example.data.local.ResellerBankDetailsEntity
import com.example.data.repository.DirectPayoutAccessPolicy
import com.example.data.repository.PayoutMethod
import com.example.data.repository.PayoutStatus
import com.example.data.repository.ResellerBankValidator
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Direct Fund Transfer panel embedded directly inside the existing Bank & Payment Details screen.
 * No separate "Withdraw" section or duplicate account management is created.
 * Rendered strictly for Public Users and Resellers; hidden for Admin/Owner/other roles.
 */
@Composable
fun DirectFundTransferSection(
    availableWalletBalanceInr: Double,
    userRole: String,
    savedDetails: ResellerBankDetailsEntity?,
    transactions: List<DirectPayoutTransactionEntity>,
    isGatewayConfigured: Boolean,
    onInitiateTransfer: (amountInr: Double, method: PayoutMethod, onDone: (Result<DirectPayoutTransactionEntity>) -> Unit) -> Unit,
    onRefreshStatus: (transactionId: String) -> Unit,
    onScrollToBankForm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasBank = savedDetails != null && savedDetails.encryptedAccountNumber.isNotBlank() && savedDetails.ifscCode.isNotBlank()
    val hasUpi = savedDetails != null && (savedDetails.encryptedUpiId.isNotBlank() || savedDetails.upiIdDisplay.isNotBlank())

    var selectedMethod by remember(hasBank, hasUpi) {
        mutableStateOf(
            when {
                hasUpi -> PayoutMethod.UPI
                hasBank -> PayoutMethod.BANK_TRANSFER
                else -> PayoutMethod.UPI
            }
        )
    }
    var amountText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val roleLabel = DirectPayoutAccessPolicy.roleDisplayLabel(userRole)

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("direct_fund_transfer_section")
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.25f)),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Outlined.AccountBalanceWallet,
                            contentDescription = null,
                            tint = MagentaPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                "Direct Wallet Transfer",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Receive wallet funds in your linked account",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                    Surface(
                        color = MagentaLightContainer,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            roleLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MagentaPrimary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Surface(
                    color = BackgroundSoft,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column {
                            Text(
                                "Available Wallet Balance",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Text(
                                "₹${"%.2f".format(availableWalletBalanceInr.coerceAtLeast(0.0))}",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MagentaPrimary,
                                modifier = Modifier.testTag("direct_transfer_wallet_balance")
                            )
                        }
                        if (availableWalletBalanceInr >= DirectPayoutAccessPolicy.MIN_TRANSFER_INR) {
                            TextButton(
                                onClick = {
                                    amountText = "%.2f".format(availableWalletBalanceInr).removeSuffix(".00")
                                    errorMsg = null
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("direct_transfer_full_balance_btn")
                            ) {
                                Text("Full Balance", color = MagentaPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (!isGatewayConfigured) {
                    Surface(
                        color = WarningAmber.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Info,
                                contentDescription = null,
                                tint = WarningAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                "Connect your HTTPS Payout API URL and Bearer token to execute live Bank & UPI transfers. Failed attempts never deduct your wallet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                }

                if (!hasBank && !hasUpi) {
                    Text(
                        "Save your linked Bank Account or UPI ID above to enable direct fund transfers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedButton(
                        onClick = onScrollToBankForm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Complete Bank & UPI Setup", color = MagentaPrimary)
                    }
                } else {
                    Text(
                        "Choose Linked Destination",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilterChip(
                            selected = selectedMethod == PayoutMethod.UPI,
                            enabled = hasUpi,
                            onClick = {
                                selectedMethod = PayoutMethod.UPI
                                errorMsg = null
                            },
                            label = {
                                Text(
                                    if (hasUpi) "UPI" else "UPI (Unlinked)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("payout_method_upi_chip")
                        )
                        FilterChip(
                            selected = selectedMethod == PayoutMethod.BANK_TRANSFER,
                            enabled = hasBank,
                            onClick = {
                                selectedMethod = PayoutMethod.BANK_TRANSFER
                                errorMsg = null
                            },
                            label = {
                                Text(
                                    if (hasBank) "Bank A/C" else "Bank (Unlinked)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Outlined.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("payout_method_bank_chip")
                        )
                    }

                    // Show selected masked destination preview
                    savedDetails?.let { details ->
                        val preview = if (selectedMethod == PayoutMethod.BANK_TRANSFER) {
                            "To: ${details.accountHolderName} • ${ResellerBankValidator.maskAccountNumber(details.accountNumberLast4)} (${details.ifscCode})"
                        } else {
                            "To: ${details.upiIdDisplay}"
                        }
                        Text(
                            preview,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { raw ->
                            val filtered = raw.filter { it.isDigit() || it == '.' }
                            if (filtered.count { it == '.' } <= 1) {
                                amountText = filtered
                                errorMsg = null
                            }
                        },
                        label = { Text("Transfer Amount (₹)") },
                        placeholder = { Text("Enter amount to receive") },
                        prefix = { Text("₹ ") },
                        singleLine = true,
                        isError = errorMsg != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("direct_transfer_amount_input")
                    )

                    AnimatedVisibility(visible = errorMsg != null) {
                        Text(
                            errorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = ErrorRed
                        )
                    }

                    Button(
                        enabled = !isSubmitting,
                        onClick = {
                            val parsed = amountText.toDoubleOrNull() ?: 0.0
                            if (parsed < DirectPayoutAccessPolicy.MIN_TRANSFER_INR) {
                                errorMsg = "Enter a valid transfer amount (minimum ₹1)."
                                return@Button
                            }
                            if (parsed > availableWalletBalanceInr + 0.001) {
                                errorMsg = "Amount exceeds your available balance of ₹${"%.2f".format(availableWalletBalanceInr)}."
                                return@Button
                            }
                            isSubmitting = true
                            errorMsg = null
                            onInitiateTransfer(parsed, selectedMethod) { result ->
                                isSubmitting = false
                                result.onSuccess { tx ->
                                    val status = PayoutStatus.fromCode(tx.status)
                                    if (status == PayoutStatus.SUCCESS || status == PayoutStatus.PENDING) {
                                        amountText = ""
                                    } else if (tx.failureReason.isNotBlank()) {
                                        errorMsg = tx.failureReason
                                    }
                                }.onFailure { err ->
                                    errorMsg = err.message ?: "Transfer could not be initiated."
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("direct_transfer_submit_btn")
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Processing...", color = Color.White, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(
                                imageVector = if (selectedMethod == PayoutMethod.UPI) Icons.Outlined.QrCode2 else Icons.Outlined.AccountBalance,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (selectedMethod == PayoutMethod.UPI) "Transfer to Linked UPI" else "Transfer to Linked Bank",
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Complete Transfer Transaction History
        Card(
            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
            border = BorderStroke(1.dp, CardBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("direct_payout_history_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.History, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(20.dp))
                    Text(
                        "Transfer Transactions (${transactions.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (transactions.isEmpty()) {
                    Text(
                        "No direct fund transfers yet. Completed, pending, and failed transfer records appear here with transaction IDs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                } else {
                    transactions.take(20).forEachIndexed { index, tx ->
                        if (index > 0) HorizontalDivider(color = CardBorder)
                        DirectPayoutTransactionRow(
                            tx = tx,
                            onRefreshStatus = { onRefreshStatus(tx.transactionId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectPayoutTransactionRow(
    tx: DirectPayoutTransactionEntity,
    onRefreshStatus: () -> Unit
) {
    val status = PayoutStatus.fromCode(tx.status)
    val method = PayoutMethod.fromCode(tx.paymentMethod)
    val statusColor = when (status) {
        PayoutStatus.SUCCESS -> SuccessGreen
        PayoutStatus.PENDING -> WarningAmber
        PayoutStatus.FAILED -> ErrorRed
    }
    val dateLabel = remember(tx.createdAtMillis) {
        SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(tx.createdAtMillis))
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "₹${"%.2f".format(tx.amountInr)} • ${method.displayLabel}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Surface(
                color = statusColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    if (status == PayoutStatus.SUCCESS) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = statusColor, modifier = Modifier.size(12.dp))
                    }
                    Text(
                        status.displayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Text(
            "To: ${tx.destinationMasked}",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            "TXN: ${tx.transactionId}${if (tx.providerReferenceId.isNotBlank()) " • Ref: ${tx.providerReferenceId}" else ""}",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
        Text(dateLabel, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        if (tx.walletRefunded) {
            Text(
                "Wallet balance automatically refunded after provider failure.",
                style = MaterialTheme.typography.labelSmall,
                color = SuccessGreen,
                fontWeight = FontWeight.Medium
            )
        } else if (status == PayoutStatus.FAILED && tx.failureReason.isNotBlank()) {
            Text(
                tx.failureReason,
                style = MaterialTheme.typography.labelSmall,
                color = ErrorRed
            )
        }
        if (status == PayoutStatus.PENDING) {
            TextButton(
                onClick = onRefreshStatus,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("refresh_payout_${tx.transactionId}")
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Check Status", color = MagentaPrimary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
