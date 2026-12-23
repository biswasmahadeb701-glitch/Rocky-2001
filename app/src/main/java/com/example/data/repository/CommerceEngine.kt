package com.example.data.repository

import com.example.data.local.OrderEntity
import com.example.data.local.ProductEntity
import com.example.data.local.WalletLedgerEntryEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.util.UUID

enum class ProductSourceType(val code: String, val label: String) {
    DROPSHIP("DROPSHIP", "Dropship (Supplier)"),
    OWN_STOCK("OWN_STOCK", "Own Stock (Warehouse)");

    companion object {
        fun fromCode(raw: String?): ProductSourceType =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: DROPSHIP
    }
}

enum class FulfillmentMode(val code: String, val label: String) {
    PARTNER("PARTNER", "Delivery Partner"),
    SELF_OWNER("SELF_OWNER", "Self (Owner)"),
    SELF_RESELLER("SELF_RESELLER", "Self (Reseller)");

    companion object {
        fun fromCode(raw: String?): FulfillmentMode =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: PARTNER
    }
}

enum class PaymentReleaseStatus(val code: String, val label: String) {
    PENDING("PENDING", "Pending"),
    CONFIRMED("CONFIRMED", "Confirmed"),
    SHIPPED("SHIPPED", "Shipped"),
    DELIVERED("DELIVERED", "Delivered"),
    OTP_VERIFIED("OTP_VERIFIED", "OTP Verified"),
    RETURN_WINDOW("RETURN_WINDOW", "Return Window"),
    RELEASED("RELEASED", "Released"),
    RETURN_REQUESTED("RETURN_REQUESTED", "Return Requested"),
    REFUNDED("REFUNDED", "Refunded"),
    CANCELLED("CANCELLED", "Cancelled"),
    DISPUTED("DISPUTED", "Disputed");

    companion object {
        fun fromCode(raw: String?): PaymentReleaseStatus =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: PENDING
    }
}

enum class DeliveryVerificationStatus(val code: String, val label: String) {
    UNVERIFIED("UNVERIFIED", "Unverified"),
    OTP_VERIFIED("OTP_VERIFIED", "OTP Verified"),
    POD_UPLOADED("POD_UPLOADED", "POD Uploaded"),
    CONFIRMED("CONFIRMED", "Confirmed");

    fun isVerified(): Boolean = this != UNVERIFIED

    companion object {
        fun fromCode(raw: String?): DeliveryVerificationStatus =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: UNVERIFIED
    }
}

enum class BeneficiaryType(val code: String) {
    OWNER("OWNER"),
    RESELLER("RESELLER"),
    DELIVERY_PARTNER("DELIVERY_PARTNER"),
    SUPPLIER("SUPPLIER"),
    TAX("TAX"),
    PLATFORM("PLATFORM")
}

enum class LedgerTransactionType(val code: String) {
    PRODUCT_REVENUE_CREDIT("PRODUCT_REVENUE_CREDIT"),
    RESELLER_MARGIN_CREDIT("RESELLER_MARGIN_CREDIT"),
    DELIVERY_FEE_CREDIT("DELIVERY_FEE_CREDIT"),
    EMERGENCY_CHARGE_ALLOCATION("EMERGENCY_CHARGE_ALLOCATION"),
    SUPPLIER_PAYMENT_DEBIT("SUPPLIER_PAYMENT_DEBIT"),
    REFUND_DEBIT("REFUND_DEBIT"),
    RETURN_ADJUSTMENT("RETURN_ADJUSTMENT"),
    COMMISSION_CREDIT("COMMISSION_CREDIT"),
    WITHDRAWAL_DEBIT("WITHDRAWAL_DEBIT"),
    MANUAL_ADJUSTMENT("MANUAL_ADJUSTMENT"),
    CASH_RECONCILIATION_ADJUSTMENT("CASH_RECONCILIATION_ADJUSTMENT")
}

object MoneyMath {
    val ZERO: BigDecimal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
    private val HUNDRED = BigDecimal("100.00")

    fun bd(value: Double): BigDecimal =
        if (value.isNaN() || value.isInfinite()) ZERO
        else BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP)

    fun bd(value: Int): BigDecimal = BigDecimal.valueOf(value.toLong()).setScale(2, RoundingMode.HALF_UP)

    fun bdString(raw: String): BigDecimal? = try {
        BigDecimal(raw.trim()).setScale(2, RoundingMode.HALF_UP)
    } catch (_: Exception) {
        null
    }

    fun percentOf(amount: BigDecimal, percent: BigDecimal): BigDecimal =
        amount.multiply(percent).divide(HUNDRED, 2, RoundingMode.HALF_UP)

    fun clampMinZero(amount: BigDecimal): BigDecimal =
        if (amount.compareTo(ZERO) < 0) ZERO else amount.setScale(2, RoundingMode.HALF_UP)

    fun toDouble(amount: BigDecimal): Double =
        amount.setScale(2, RoundingMode.HALF_UP).toDouble()
}

data class PricingBreakdown(
    val sourceType: ProductSourceType,
    val fulfillmentMode: FulfillmentMode,
    val quantity: Int,
    val unitBasePrice: BigDecimal,
    val unitResellerMargin: BigDecimal,
    val deliveryCharge: BigDecimal,
    val deliveryMarkup: BigDecimal,
    val emergencyCharge: BigDecimal,
    val ownerCommissionRatePercent: BigDecimal,
    val customerSubtotal: BigDecimal,
    val customerDeliveryTotal: BigDecimal,
    val customerGrandTotal: BigDecimal,
    val supplierAmount: BigDecimal,
    val ownerEarning: BigDecimal,
    val resellerEarning: BigDecimal,
    val deliveryPartnerEarning: BigDecimal
) {
    fun isBalanced(): Boolean {
        val allocated = supplierAmount.add(ownerEarning).add(resellerEarning).add(deliveryPartnerEarning)
        return allocated.subtract(customerGrandTotal).abs().compareTo(BigDecimal("0.01")) <= 0
    }
}

sealed interface PricingValidationResult {
    data class Allowed(val summary: String) : PricingValidationResult
    data class Rejected(val reason: String) : PricingValidationResult
}

object ProductPricingGuard {
    fun effectiveBasePrice(product: ProductEntity): BigDecimal {
        val explicit = MoneyMath.bd(product.basePrice)
        return if (explicit.compareTo(MoneyMath.ZERO) > 0) explicit else MoneyMath.bd(product.sellingPriceInr)
    }

    fun validateOwnerUpdate(
        newBasePrice: BigDecimal,
        newDeliveryCharge: BigDecimal,
        newEmergencyCharge: BigDecimal,
        newCommissionRatePercent: BigDecimal
    ): PricingValidationResult {
        if (newBasePrice.compareTo(MoneyMath.ZERO) <= 0) {
            return PricingValidationResult.Rejected("Owner Base Price must be greater than ₹0.")
        }
        if (newDeliveryCharge.compareTo(MoneyMath.ZERO) < 0) {
            return PricingValidationResult.Rejected("Original delivery charge cannot be negative.")
        }
        if (newEmergencyCharge.compareTo(MoneyMath.ZERO) < 0) {
            return PricingValidationResult.Rejected("Emergency/additional charge cannot be negative.")
        }
        if (newCommissionRatePercent.compareTo(MoneyMath.ZERO) < 0 ||
            newCommissionRatePercent.compareTo(BigDecimal("90.00")) > 0
        ) {
            return PricingValidationResult.Rejected("Owner commission must be between 0% and 90%.")
        }
        return PricingValidationResult.Allowed("Owner pricing validated.")
    }

    fun validateResellerUpdate(
        protectedBasePrice: BigDecimal,
        attemptedBasePrice: BigDecimal,
        protectedDeliveryCharge: BigDecimal,
        attemptedDeliveryCharge: BigDecimal,
        newResellerMargin: BigDecimal,
        newDeliveryMarkup: BigDecimal
    ): PricingValidationResult {
        if (attemptedBasePrice.compareTo(protectedBasePrice) != 0) {
            return PricingValidationResult.Rejected(
                "Protected: Resellers cannot modify or reduce the Owner's Base Price (₹${protectedBasePrice.toPlainString()})."
            )
        }
        if (attemptedDeliveryCharge.compareTo(protectedDeliveryCharge) != 0) {
            return PricingValidationResult.Rejected(
                "Protected: Resellers cannot modify the original delivery cost (₹${protectedDeliveryCharge.toPlainString()})."
            )
        }
        if (newResellerMargin.compareTo(MoneyMath.ZERO) < 0) {
            return PricingValidationResult.Rejected("Reseller margin cannot be negative.")
        }
        if (newDeliveryMarkup.compareTo(MoneyMath.ZERO) < 0) {
            return PricingValidationResult.Rejected("Reseller delivery markup cannot be negative.")
        }
        return PricingValidationResult.Allowed("Reseller margin and delivery markup validated.")
    }
}

object RevenueDistributionEngine {
    /**
     * Exact BigDecimal three-party revenue distribution covering:
     * - DROPSHIP + PARTNER
     * - DROPSHIP + SELF_OWNER
     * - DROPSHIP + SELF_RESELLER
     * - OWN_STOCK + PARTNER
     * - OWN_STOCK + SELF_OWNER
     * - OWN_STOCK + SELF_RESELLER
     */
    fun calculate(
        sourceType: ProductSourceType,
        fulfillmentMode: FulfillmentMode,
        unitBasePrice: BigDecimal,
        unitResellerMargin: BigDecimal,
        deliveryCharge: BigDecimal,
        deliveryMarkup: BigDecimal,
        emergencyCharge: BigDecimal,
        ownerCommissionRatePercent: BigDecimal,
        quantity: Int = 1,
        hasReseller: Boolean = unitResellerMargin.compareTo(MoneyMath.ZERO) > 0 || deliveryMarkup.compareTo(MoneyMath.ZERO) > 0
    ): PricingBreakdown {
        val safeQty = quantity.coerceAtLeast(1)
        val qtyBd = MoneyMath.bd(safeQty)

        val baseTotal = MoneyMath.clampMinZero(unitBasePrice).multiply(qtyBd).setScale(2, RoundingMode.HALF_UP)
        val resellerMarginTotal = if (hasReseller) {
            MoneyMath.clampMinZero(unitResellerMargin).multiply(qtyBd).setScale(2, RoundingMode.HALF_UP)
        } else {
            MoneyMath.ZERO
        }
        val origDelivery = MoneyMath.clampMinZero(deliveryCharge)
        val extraDeliveryMarkup = if (hasReseller) MoneyMath.clampMinZero(deliveryMarkup) else MoneyMath.ZERO
        val emergency = MoneyMath.clampMinZero(emergencyCharge)

        val customerSubtotal = baseTotal.add(resellerMarginTotal)
        val customerDeliveryTotal = origDelivery.add(extraDeliveryMarkup)
        val customerGrandTotal = customerSubtotal.add(customerDeliveryTotal).add(emergency)

        // Product revenue split (supplier vs owner)
        val supplierAmount: BigDecimal
        val ownerProductShare: BigDecimal
        when (sourceType) {
            ProductSourceType.DROPSHIP -> {
                val safeRate = ownerCommissionRatePercent.coerceIn(MoneyMath.ZERO, BigDecimal("90.00"))
                ownerProductShare = MoneyMath.percentOf(baseTotal, safeRate)
                supplierAmount = MoneyMath.clampMinZero(baseTotal.subtract(ownerProductShare))
            }
            ProductSourceType.OWN_STOCK -> {
                supplierAmount = MoneyMath.ZERO
                ownerProductShare = baseTotal
            }
        }

        // Delivery fee split (determined strictly by fulfillment_mode)
        var ownerDeliveryShare = MoneyMath.ZERO
        var resellerDeliveryShare = MoneyMath.ZERO
        var partnerDeliveryShare = MoneyMath.ZERO

        when (fulfillmentMode) {
            FulfillmentMode.PARTNER -> {
                partnerDeliveryShare = origDelivery
            }
            FulfillmentMode.SELF_OWNER -> {
                ownerDeliveryShare = origDelivery
            }
            FulfillmentMode.SELF_RESELLER -> {
                resellerDeliveryShare = origDelivery
            }
        }

        // Emergency/special handling charge goes to owner by default; delivery markup goes to reseller.
        val ownerEarning = ownerProductShare.add(ownerDeliveryShare).add(emergency)
        val resellerEarning = resellerMarginTotal.add(extraDeliveryMarkup).add(resellerDeliveryShare)
        val deliveryPartnerEarning = partnerDeliveryShare

        return PricingBreakdown(
            sourceType = sourceType,
            fulfillmentMode = fulfillmentMode,
            quantity = safeQty,
            unitBasePrice = MoneyMath.clampMinZero(unitBasePrice),
            unitResellerMargin = if (hasReseller) MoneyMath.clampMinZero(unitResellerMargin) else MoneyMath.ZERO,
            deliveryCharge = origDelivery,
            deliveryMarkup = extraDeliveryMarkup,
            emergencyCharge = emergency,
            ownerCommissionRatePercent = ownerCommissionRatePercent.coerceIn(MoneyMath.ZERO, BigDecimal("90.00")),
            customerSubtotal = customerSubtotal,
            customerDeliveryTotal = customerDeliveryTotal,
            customerGrandTotal = customerGrandTotal,
            supplierAmount = supplierAmount,
            ownerEarning = ownerEarning,
            resellerEarning = resellerEarning,
            deliveryPartnerEarning = deliveryPartnerEarning
        )
    }

    fun calculateFromProduct(product: ProductEntity, quantity: Int = 1): PricingBreakdown {
        val base = ProductPricingGuard.effectiveBasePrice(product)
        return calculate(
            sourceType = ProductSourceType.fromCode(product.sourceType),
            fulfillmentMode = FulfillmentMode.fromCode(product.fulfillmentMode),
            unitBasePrice = base,
            unitResellerMargin = MoneyMath.bd(product.resellerMargin),
            deliveryCharge = MoneyMath.bd(product.deliveryCharge),
            deliveryMarkup = MoneyMath.bd(product.deliveryMarkup),
            emergencyCharge = MoneyMath.bd(product.emergencyCharge),
            ownerCommissionRatePercent = MoneyMath.bd(product.ownerCommissionRatePercent),
            quantity = quantity
        )
    }
}

data class ReleaseEligibilityReport(
    val eligible: Boolean,
    val deliveredOk: Boolean,
    val verificationOk: Boolean,
    val deliveryTimestampOk: Boolean,
    val returnWindowExpiredOk: Boolean,
    val noBlockingIssueOk: Boolean,
    val blockingReasons: List<String>
)

object PaymentReleasePolicy {
    const val DEFAULT_RETURN_WINDOW_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L // 7 days

    fun evaluate(order: OrderEntity, nowMillis: Long = System.currentTimeMillis()): ReleaseEligibilityReport {
        val releaseStatus = PaymentReleaseStatus.fromCode(order.paymentReleaseStatus)
        val verifStatus = DeliveryVerificationStatus.fromCode(order.deliveryVerificationStatus)
        val deliveredOk = order.orderStatus.equals("Delivered", ignoreCase = true) ||
            releaseStatus in setOf(
                PaymentReleaseStatus.DELIVERED,
                PaymentReleaseStatus.OTP_VERIFIED,
                PaymentReleaseStatus.RETURN_WINDOW
            )
        val verificationOk = verifStatus.isVerified()
        val deliveryTimestampOk = order.deliveredAtMillis != null && order.deliveredAtMillis > 0L
        val windowEnd = order.returnWindowEndAt
        val returnWindowExpiredOk = windowEnd != null && windowEnd > 0L && nowMillis >= windowEnd
        val noBlockingIssueOk = releaseStatus !in setOf(
            PaymentReleaseStatus.RETURN_REQUESTED,
            PaymentReleaseStatus.REFUNDED,
            PaymentReleaseStatus.CANCELLED,
            PaymentReleaseStatus.DISPUTED,
            PaymentReleaseStatus.RELEASED
        ) && !order.orderStatus.equals("Return Requested", ignoreCase = true) &&
            !order.orderStatus.equals("Cancelled", ignoreCase = true)

        val reasons = mutableListOf<String>()
        if (releaseStatus == PaymentReleaseStatus.RELEASED) {
            reasons.add("Already released to wallets (duplicate credit blocked).")
        } else {
            if (!deliveredOk) reasons.add("Order must be delivered first.")
            if (!verificationOk) reasons.add("OTP or proof-of-delivery verification pending.")
            if (!deliveryTimestampOk) reasons.add("Delivery confirmation timestamp missing.")
            if (!returnWindowExpiredOk) reasons.add("Return/dispute window has not expired yet.")
            if (releaseStatus in setOf(
                    PaymentReleaseStatus.RETURN_REQUESTED,
                    PaymentReleaseStatus.REFUNDED,
                    PaymentReleaseStatus.CANCELLED,
                    PaymentReleaseStatus.DISPUTED
                )
            ) {
                reasons.add("Blocked by active status: ${releaseStatus.label}.")
            }
        }

        return ReleaseEligibilityReport(
            eligible = deliveredOk && verificationOk && deliveryTimestampOk && returnWindowExpiredOk && noBlockingIssueOk,
            deliveredOk = deliveredOk,
            verificationOk = verificationOk,
            deliveryTimestampOk = deliveryTimestampOk,
            returnWindowExpiredOk = returnWindowExpiredOk,
            noBlockingIssueOk = noBlockingIssueOk,
            blockingReasons = reasons
        )
    }

    fun hashOtp(otp: String, orderNumber: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${orderNumber.trim()}:${otp.trim()}".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generateSixDigitOtp(): String {
        val num = (100000..999999).random()
        return num.toString()
    }

    /**
     * Generates idempotent, balanced central-ledger entries when releasing funds after all 5 gates pass.
     */
    fun buildReleaseLedgerEntries(
        order: OrderEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WalletLedgerEntryEntity> {
        val ownerEarn = MoneyMath.bd(order.ownerEarning)
        val resellerEarn = MoneyMath.bd(order.resellerEarning)
        val partnerEarn = MoneyMath.bd(order.deliveryPartnerEarning)
        val supplierAmt = MoneyMath.bd(order.supplierAmount)
        val emergencyAmt = MoneyMath.bd(order.emergencyChargeSnapshot)
        val totalRelease = ownerEarn.add(resellerEarn).add(partnerEarn).add(supplierAmt)
        if (totalRelease.compareTo(MoneyMath.ZERO) <= 0) return emptyList()

        val refId = "REL-${order.orderNumber}"
        val source = ProductSourceType.fromCode(order.sourceType)
        val mode = FulfillmentMode.fromCode(order.fulfillmentMode)
        val entries = mutableListOf<WalletLedgerEntryEntity>()

        // Clearing debit balances all beneficiary credits
        entries.add(
            WalletLedgerEntryEntity(
                idempotencyKey = "REL_ESCROW_DEBIT_${order.orderNumber}",
                accountType = "ESCROW_RELEASE_CLEARING",
                entryType = "DEBIT",
                amountInr = MoneyMath.toDouble(totalRelease),
                referenceOrderNumber = order.orderNumber,
                description = "Released escrow funds for ${order.orderNumber} (${source.code}/${mode.code})",
                createdAtMillis = nowMillis,
                transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                beneficiaryId = "PLATFORM_ESCROW",
                beneficiaryType = BeneficiaryType.PLATFORM.code,
                transactionType = LedgerTransactionType.MANUAL_ADJUSTMENT.code,
                status = "POSTED",
                referenceId = refId,
                relatedPartyInfo = "Order ${order.orderNumber}"
            )
        )

        if (ownerEarn.compareTo(MoneyMath.ZERO) > 0) {
            val txType = if (source == ProductSourceType.DROPSHIP) {
                LedgerTransactionType.COMMISSION_CREDIT.code
            } else {
                LedgerTransactionType.PRODUCT_REVENUE_CREDIT.code
            }
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "REL_OWNER_${order.orderNumber}",
                    accountType = "OWNER_WALLET",
                    entryType = "CREDIT",
                    amountInr = MoneyMath.toDouble(ownerEarn),
                    referenceOrderNumber = order.orderNumber,
                    description = "Owner release (${source.code}, incl. emergency ₹${emergencyAmt.toPlainString()})",
                    createdAtMillis = nowMillis,
                    transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = "OWNER_PRIMARY",
                    beneficiaryType = BeneficiaryType.OWNER.code,
                    transactionType = txType,
                    status = "POSTED",
                    referenceId = refId,
                    relatedPartyInfo = "Fulfillment: ${mode.code}"
                )
            )
        }

        if (resellerEarn.compareTo(MoneyMath.ZERO) > 0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "REL_RESELLER_${order.orderNumber}",
                    accountType = "RESELLER_WALLET",
                    entryType = "CREDIT",
                    amountInr = MoneyMath.toDouble(resellerEarn),
                    referenceOrderNumber = order.orderNumber,
                    description = "Reseller margin & eligible delivery release (${mode.code})",
                    createdAtMillis = nowMillis,
                    transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = "RESELLER_ACTIVE",
                    beneficiaryType = BeneficiaryType.RESELLER.code,
                    transactionType = LedgerTransactionType.RESELLER_MARGIN_CREDIT.code,
                    status = "POSTED",
                    referenceId = refId,
                    relatedPartyInfo = "Order ${order.orderNumber}"
                )
            )
        }

        if (partnerEarn.compareTo(MoneyMath.ZERO) > 0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "REL_PARTNER_${order.orderNumber}",
                    accountType = "DELIVERY_PARTNER_WALLET",
                    entryType = "CREDIT",
                    amountInr = MoneyMath.toDouble(partnerEarn),
                    referenceOrderNumber = order.orderNumber,
                    description = "Delivery partner fee release (${order.deliveryPartnerName})",
                    createdAtMillis = nowMillis,
                    transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = order.deliveryPartnerName.ifBlank { "PARTNER_DEFAULT" },
                    beneficiaryType = BeneficiaryType.DELIVERY_PARTNER.code,
                    transactionType = LedgerTransactionType.DELIVERY_FEE_CREDIT.code,
                    status = "POSTED",
                    referenceId = refId,
                    relatedPartyInfo = "Mode: ${mode.code}"
                )
            )
        }

        if (supplierAmt.compareTo(MoneyMath.ZERO) > 0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "REL_SUPPLIER_${order.orderNumber}",
                    accountType = "SUPPLIER_PAYABLE",
                    entryType = "CREDIT",
                    amountInr = MoneyMath.toDouble(supplierAmt),
                    referenceOrderNumber = order.orderNumber,
                    description = "Supplier base payable allocation for dropship order ${order.orderNumber}",
                    createdAtMillis = nowMillis,
                    transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = "SUPPLIER_POOL",
                    beneficiaryType = BeneficiaryType.SUPPLIER.code,
                    transactionType = LedgerTransactionType.SUPPLIER_PAYMENT_DEBIT.code,
                    status = "POSTED",
                    referenceId = refId,
                    relatedPartyInfo = "Source: DROPSHIP"
                )
            )
        }

        return entries
    }
}

object RefundReversalEngine {
    /**
     * Generates immutable reversal entries for full or partial refunds after release.
     */
    fun buildReversalEntries(
        order: OrderEntity,
        refundAmountInr: BigDecimal,
        reason: String,
        includeDeliveryAdjustment: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WalletLedgerEntryEntity> {
        val totalOrder = MoneyMath.bd(order.totalAmountInr)
        if (totalOrder.compareTo(MoneyMath.ZERO) <= 0 || refundAmountInr.compareTo(MoneyMath.ZERO) <= 0) {
            return emptyList()
        }
        val cappedRefund = refundAmountInr.min(totalOrder).setScale(2, RoundingMode.HALF_UP)
        val ratio = cappedRefund.divide(totalOrder, 6, RoundingMode.HALF_UP)
        val refTag = "REV-${order.orderNumber}-${(nowMillis % 100000)}"
        val entries = mutableListOf<WalletLedgerEntryEntity>()

        val ownerRev = MoneyMath.bd(order.ownerEarning).multiply(ratio).setScale(2, RoundingMode.HALF_UP)
        val resellerRev = MoneyMath.bd(order.resellerEarning).multiply(ratio).setScale(2, RoundingMode.HALF_UP)
        val partnerRev = if (includeDeliveryAdjustment) {
            MoneyMath.bd(order.deliveryPartnerEarning).multiply(ratio).setScale(2, RoundingMode.HALF_UP)
        } else {
            MoneyMath.ZERO
        }

        val totalDebits = ownerRev.add(resellerRev).add(partnerRev)
        if (totalDebits.compareTo(MoneyMath.ZERO) <= 0) return emptyList()

        if (ownerRev.compareTo(MoneyMath.ZERO) > 0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "${refTag}_OWNER",
                    accountType = "OWNER_WALLET",
                    entryType = "DEBIT",
                    amountInr = MoneyMath.toDouble(ownerRev),
                    referenceOrderNumber = order.orderNumber,
                    description = "Owner refund reversal: $reason",
                    createdAtMillis = nowMillis,
                    transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = "OWNER_PRIMARY",
                    beneficiaryType = BeneficiaryType.OWNER.code,
                    transactionType = LedgerTransactionType.REFUND_DEBIT.code,
                    status = "POSTED",
                    referenceId = refTag,
                    relatedPartyInfo = "Order ${order.orderNumber}"
                )
            )
        }
        if (resellerRev.compareTo(MoneyMath.ZERO) > 0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "${refTag}_RESELLER",
                    accountType = "RESELLER_WALLET",
                    entryType = "DEBIT",
                    amountInr = MoneyMath.toDouble(resellerRev),
                    referenceOrderNumber = order.orderNumber,
                    description = "Reseller commission reversal: $reason",
                    createdAtMillis = nowMillis,
                    transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = "RESELLER_ACTIVE",
                    beneficiaryType = BeneficiaryType.RESELLER.code,
                    transactionType = LedgerTransactionType.RETURN_ADJUSTMENT.code,
                    status = "POSTED",
                    referenceId = refTag,
                    relatedPartyInfo = "Order ${order.orderNumber}"
                )
            )
        }
        if (partnerRev.compareTo(MoneyMath.ZERO) > 0) {
            entries.add(
                WalletLedgerEntryEntity(
                    idempotencyKey = "${refTag}_PARTNER",
                    accountType = "DELIVERY_PARTNER_WALLET",
                    entryType = "DEBIT",
                    amountInr = MoneyMath.toDouble(partnerRev),
                    referenceOrderNumber = order.orderNumber,
                    description = "Delivery partner fee adjustment: $reason",
                    createdAtMillis = nowMillis,
                    transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = order.deliveryPartnerName.ifBlank { "PARTNER_DEFAULT" },
                    beneficiaryType = BeneficiaryType.DELIVERY_PARTNER.code,
                    transactionType = LedgerTransactionType.RETURN_ADJUSTMENT.code,
                    status = "POSTED",
                    referenceId = refTag,
                    relatedPartyInfo = "Order ${order.orderNumber}"
                )
            )
        }
        entries.add(
            WalletLedgerEntryEntity(
                idempotencyKey = "${refTag}_REFUND_CREDIT",
                accountType = "REFUND_PAYABLE",
                entryType = "CREDIT",
                amountInr = MoneyMath.toDouble(totalDebits),
                referenceOrderNumber = order.orderNumber,
                description = "Customer refund payable ($reason)",
                createdAtMillis = nowMillis,
                transactionId = "TX-${UUID.randomUUID().toString().take(8).uppercase()}",
                beneficiaryId = "CUSTOMER_REFUND",
                beneficiaryType = BeneficiaryType.PLATFORM.code,
                transactionType = LedgerTransactionType.REFUND_DEBIT.code,
                status = "POSTED",
                referenceId = refTag,
                relatedPartyInfo = "Order ${order.orderNumber}"
            )
        )
        return entries
    }
}

data class ThreePartyWalletSummary(
    val ownerWalletBalance: BigDecimal,
    val resellerWalletBalance: BigDecimal,
    val deliveryPartnerWalletBalance: BigDecimal,
    val supplierPayableBalance: BigDecimal,
    val heldUnreleasedTotal: BigDecimal
)

data class CodReconciliationRow(
    val orderNumber: String,
    val expectedCodInr: BigDecimal,
    val collectedCashInr: BigDecimal,
    val varianceInr: BigDecimal,
    val isMismatch: Boolean,
    val isReconciled: Boolean
)

object LedgerWalletCalculator {
    fun computeBalances(
        entries: List<WalletLedgerEntryEntity>,
        orders: List<OrderEntity>
    ): ThreePartyWalletSummary {
        fun netFor(accountMatcher: (WalletLedgerEntryEntity) -> Boolean): BigDecimal {
            var total = MoneyMath.ZERO
            for (entry in entries) {
                if (!accountMatcher(entry)) continue
                val amt = MoneyMath.bd(entry.amountInr)
                total = if (entry.entryType.equals("CREDIT", ignoreCase = true)) {
                    total.add(amt)
                } else {
                    total.subtract(amt)
                }
            }
            return total.setScale(2, RoundingMode.HALF_UP)
        }

        val ownerBal = netFor { it.accountType == "OWNER_WALLET" || it.accountType == "SELLER_WALLET" }
        val resellerBal = netFor { it.accountType == "RESELLER_WALLET" }
        val partnerBal = netFor { it.accountType == "DELIVERY_PARTNER_WALLET" }
        val supplierBal = netFor { it.accountType == "SUPPLIER_PAYABLE" }

        var held = MoneyMath.ZERO
        for (o in orders) {
            val rs = PaymentReleaseStatus.fromCode(o.paymentReleaseStatus)
            if (rs !in setOf(PaymentReleaseStatus.RELEASED, PaymentReleaseStatus.REFUNDED, PaymentReleaseStatus.CANCELLED)) {
                val snapSum = MoneyMath.bd(o.ownerEarning)
                    .add(MoneyMath.bd(o.resellerEarning))
                    .add(MoneyMath.bd(o.deliveryPartnerEarning))
                    .add(MoneyMath.bd(o.supplierAmount))
                held = held.add(if (snapSum.compareTo(MoneyMath.ZERO) > 0) snapSum else MoneyMath.bd(o.totalAmountInr))
            }
        }

        return ThreePartyWalletSummary(
            ownerWalletBalance = ownerBal,
            resellerWalletBalance = resellerBal,
            deliveryPartnerWalletBalance = partnerBal,
            supplierPayableBalance = supplierBal,
            heldUnreleasedTotal = held.setScale(2, RoundingMode.HALF_UP)
        )
    }

    fun buildCodReconciliation(orders: List<OrderEntity>): List<CodReconciliationRow> =
        orders.filter { it.paymentMethod.equals("COD", ignoreCase = true) }.map { o ->
            val expected = MoneyMath.bd(o.totalAmountInr)
            val collected = MoneyMath.bd(o.cashCollectedInr)
            val variance = collected.subtract(expected).setScale(2, RoundingMode.HALF_UP)
            CodReconciliationRow(
                orderNumber = o.orderNumber,
                expectedCodInr = expected,
                collectedCashInr = collected,
                varianceInr = variance,
                isMismatch = variance.abs().compareTo(BigDecimal("0.01")) > 0,
                isReconciled = o.cashReconciled
            )
        }
}
