package com.example.data.repository

import com.example.data.local.OrderEntity
import com.example.data.local.WalletLedgerEntryEntity
import kotlin.math.roundToLong

object FinancialLedgerCalculator {

    private fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    /**
     * Generates a balanced double-entry journal for an order:
     * DEBIT  : PAYMENT_RECEIVABLE (totalAmountInr)
     * CREDIT : TAX_GST            (gstAmountInr)
     * CREDIT : TAX_TCS_TDS        (1% TCS on taxable value for e-commerce compliance)
     * CREDIT : RESELLER_WALLET    (resellerMarginInr, if > 0)
     * CREDIT : SELLER_WALLET      (residual balancing credit so DEBIT == CREDIT exactly)
     */
    fun buildOrderJournalEntries(
        order: OrderEntity,
        resellerMarginTotalInr: Double
    ): List<WalletLedgerEntryEntity> {
        val total = round2(order.totalAmountInr)
        val gst = round2(order.gstAmountInr.coerceIn(0.0, total))
        val taxable = round2((total - gst).coerceAtLeast(0.0))
        val tcs = round2(taxable * 0.01) // 1% GST TCS on taxable supply
        val tds = round2(taxable * 0.001) // 0.1% Section 194-O e-commerce TDS tracking
        val taxReserve = round2(tcs + tds)
        val margin = round2(resellerMarginTotalInr.coerceIn(0.0, (total - gst - taxReserve).coerceAtLeast(0.0)))
        val sellerNet = round2((total - gst - taxReserve - margin).coerceAtLeast(0.0))

        val entries = mutableListOf(
            WalletLedgerEntryEntity(
                idempotencyKey = "ORDER_DEBIT_${order.orderNumber}",
                accountType = if (order.paymentMethod == "COD") "COD_RECEIVABLE" else "PAYMENT_RECEIVABLE",
                entryType = "DEBIT",
                amountInr = total,
                gstComponentInr = gst,
                tcsComponentInr = tcs,
                tdsComponentInr = tds,
                referenceOrderNumber = order.orderNumber,
                description = "Order ${order.orderNumber} (${order.paymentMethod})",
                createdAtMillis = order.createdAtMillis
            ),
            WalletLedgerEntryEntity(
                idempotencyKey = "ORDER_SELLER_${order.orderNumber}",
                accountType = "SELLER_WALLET",
                entryType = "CREDIT",
                amountInr = sellerNet,
                gstComponentInr = gst,
                tcsComponentInr = tcs,
                tdsComponentInr = tds,
                referenceOrderNumber = order.orderNumber,
                description = "Seller net settlement for ${order.orderNumber}",
                createdAtMillis = order.createdAtMillis
            )
        )

        if (gst > 0.0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "ORDER_GST_${order.orderNumber}",
                    accountType = "TAX_GST",
                    entryType = "CREDIT",
                    amountInr = gst,
                    gstComponentInr = gst,
                    referenceOrderNumber = order.orderNumber,
                    description = "GST Invoice ${order.gstInvoiceNumber}",
                    createdAtMillis = order.createdAtMillis
                )
            )
        }

        if (taxReserve > 0.0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "ORDER_TCS_TDS_${order.orderNumber}",
                    accountType = "TAX_TCS_TDS",
                    entryType = "CREDIT",
                    amountInr = taxReserve,
                    tcsComponentInr = tcs,
                    tdsComponentInr = tds,
                    referenceOrderNumber = order.orderNumber,
                    description = "TCS (1%) & TDS (0.1%) statutory reserve for ${order.orderNumber}",
                    createdAtMillis = order.createdAtMillis
                )
            )
        }

        if (margin > 0.0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "ORDER_MARGIN_${order.orderNumber}",
                    accountType = "RESELLER_WALLET",
                    entryType = "CREDIT",
                    amountInr = margin,
                    referenceOrderNumber = order.orderNumber,
                    description = "Reseller dropship margin for ${order.orderNumber}",
                    createdAtMillis = order.createdAtMillis
                )
            )
        }

        return entries
    }

    /**
     * Generates a balanced reversal journal when an order return/refund is initiated.
     */
    fun buildRefundReversalEntries(
        order: OrderEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WalletLedgerEntryEntity> {
        val total = round2(order.totalAmountInr)
        return listOf(
            WalletLedgerEntryEntity(
                idempotencyKey = "REFUND_DEBIT_${order.orderNumber}",
                accountType = "SELLER_WALLET",
                entryType = "DEBIT",
                amountInr = total,
                referenceOrderNumber = order.orderNumber,
                description = "Return & refund reversal debit for ${order.orderNumber}",
                createdAtMillis = nowMillis
            ),
            WalletLedgerEntryEntity(
                idempotencyKey = "REFUND_CREDIT_${order.orderNumber}",
                accountType = "REFUND_PAYABLE",
                entryType = "CREDIT",
                amountInr = total,
                referenceOrderNumber = order.orderNumber,
                description = "Customer refund payable for ${order.orderNumber}",
                createdAtMillis = nowMillis
            )
        )
    }

    /**
     * Generates a balanced double-entry journal when a user withdraws funds from their wallet.
     */
    fun buildWithdrawalEntries(
        amountInr: Double,
        destination: String,
        referenceId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WalletLedgerEntryEntity> {
        val amount = round2(amountInr.coerceAtLeast(0.0))
        if (amount <= 0.0) return emptyList()
        return listOf(
            WalletLedgerEntryEntity(
                idempotencyKey = "WITHDRAW_DEBIT_$referenceId",
                accountType = "SELLER_WALLET",
                entryType = "DEBIT",
                amountInr = amount,
                referenceOrderNumber = referenceId,
                description = "Wallet withdrawal debit ($referenceId) to $destination",
                createdAtMillis = nowMillis
            ),
            WalletLedgerEntryEntity(
                idempotencyKey = "WITHDRAW_CREDIT_$referenceId",
                accountType = "BANK_WITHDRAWAL_PAYOUT",
                entryType = "CREDIT",
                amountInr = amount,
                referenceOrderNumber = referenceId,
                description = "Bank/UPI payout to $destination ($referenceId)",
                createdAtMillis = nowMillis
            )
        )
    }

    /**
     * Generates a balanced double-entry journal when a direct payout to Bank or UPI is accepted/completed.
     */
    fun buildDirectPayoutEntries(
        amountInr: Double,
        paymentMethod: String,
        destinationMasked: String,
        transactionId: String,
        userRole: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WalletLedgerEntryEntity> {
        val amount = round2(amountInr.coerceAtLeast(0.0))
        if (amount <= 0.0) return emptyList()
        val walletAccount = if (userRole == DirectPayoutAccessPolicy.ROLE_RESELLER) {
            "RESELLER_WALLET"
        } else {
            "PUBLIC_USER_WALLET"
        }
        return listOf(
            WalletLedgerEntryEntity(
                idempotencyKey = "PAYOUT_DEBIT_$transactionId",
                accountType = walletAccount,
                entryType = "DEBIT",
                amountInr = amount,
                referenceOrderNumber = transactionId,
                description = "Direct $paymentMethod transfer ($transactionId) to $destinationMasked",
                createdAtMillis = nowMillis
            ),
            WalletLedgerEntryEntity(
                idempotencyKey = "PAYOUT_CREDIT_$transactionId",
                accountType = if (paymentMethod == PayoutMethod.BANK_TRANSFER.code) "DIRECT_BANK_PAYOUT" else "DIRECT_UPI_PAYOUT",
                entryType = "CREDIT",
                amountInr = amount,
                referenceOrderNumber = transactionId,
                description = "Direct $paymentMethod payout to $destinationMasked ($transactionId)",
                createdAtMillis = nowMillis
            )
        )
    }

    /**
     * Generates a balanced reversal journal when a previously accepted PENDING payout later fails.
     */
    fun buildDirectPayoutReversalEntries(
        amountInr: Double,
        paymentMethod: String,
        destinationMasked: String,
        transactionId: String,
        userRole: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WalletLedgerEntryEntity> {
        val amount = round2(amountInr.coerceAtLeast(0.0))
        if (amount <= 0.0) return emptyList()
        val walletAccount = if (userRole == DirectPayoutAccessPolicy.ROLE_RESELLER) {
            "RESELLER_WALLET"
        } else {
            "PUBLIC_USER_WALLET"
        }
        return listOf(
            WalletLedgerEntryEntity(
                idempotencyKey = "PAYOUT_REV_DEBIT_$transactionId",
                accountType = if (paymentMethod == PayoutMethod.BANK_TRANSFER.code) "DIRECT_BANK_PAYOUT" else "DIRECT_UPI_PAYOUT",
                entryType = "DEBIT",
                amountInr = amount,
                referenceOrderNumber = transactionId,
                description = "Reversal for failed $paymentMethod payout ($transactionId)",
                createdAtMillis = nowMillis
            ),
            WalletLedgerEntryEntity(
                idempotencyKey = "PAYOUT_REV_CREDIT_$transactionId",
                accountType = walletAccount,
                entryType = "CREDIT",
                amountInr = amount,
                referenceOrderNumber = transactionId,
                description = "Wallet refund for failed direct payout ($transactionId) to $destinationMasked",
                createdAtMillis = nowMillis
            )
        )
    }

    fun isBalanced(entries: List<WalletLedgerEntryEntity>): Boolean {
        val debits = round2(entries.filter { it.entryType == "DEBIT" }.sumOf { it.amountInr })
        val credits = round2(entries.filter { it.entryType == "CREDIT" }.sumOf { it.amountInr })
        return kotlin.math.abs(debits - credits) < 0.01
    }

    fun exportCsv(entries: List<WalletLedgerEntryEntity>): String {
        val header = "Id,OrderNumber,AccountType,EntryType,AmountINR,GST,TCS,TDS,IdempotencyKey,Description"
        val rows = entries.joinToString("\n") { e ->
            val safeDesc = e.description.replace("\"", "\"\"")
            "${e.id},${e.referenceOrderNumber},${e.accountType},${e.entryType},${"%.2f".format(e.amountInr)},${"%.2f".format(e.gstComponentInr)},${"%.2f".format(e.tcsComponentInr)},${"%.2f".format(e.tdsComponentInr)},${e.idempotencyKey},\"$safeDesc\""
        }
        return if (rows.isEmpty()) header else "$header\n$rows"
    }
}
