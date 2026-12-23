package com.example.data.repository

import com.example.data.local.ResellOrderEntity
import com.example.data.local.ResellProductEntity
import kotlin.math.roundToLong

data class ResellPriceBreakdown(
    val originalPriceInr: Double,
    val profitMarginInr: Double,
    val finalResellPriceInr: Double,
    val expectedProfitInr: Double,
    val marginPercentOfOriginal: Int
)

data class ResellDashboardSummary(
    val totalResellProducts: Int,
    val totalOrders: Int,
    val pendingOrders: Int,
    val completedOrders: Int,
    val totalEarnedProfitInr: Double,
    val availableProfitBalanceInr: Double,
    val pendingProfitInr: Double
)

sealed interface MarginValidationResult {
    data class Valid(val breakdown: ResellPriceBreakdown) : MarginValidationResult
    data class Invalid(val reason: String) : MarginValidationResult
}

object ResellCalculator {

    private const val BASE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    /**
     * Computes Final Resell Price without ever mutating Original Product Price.
     */
    fun calculateBreakdown(
        originalPriceInr: Double,
        profitMarginInr: Double
    ): ResellPriceBreakdown {
        val safeOriginal = round2(originalPriceInr.coerceAtLeast(0.0))
        val safeMargin = round2(profitMarginInr.coerceAtLeast(0.0))
        val finalPrice = round2(safeOriginal + safeMargin)
        val pct = if (safeOriginal > 0.0) ((safeMargin / safeOriginal) * 100.0).roundToLong().toInt() else 0
        return ResellPriceBreakdown(
            originalPriceInr = safeOriginal,
            profitMarginInr = safeMargin,
            finalResellPriceInr = finalPrice,
            expectedProfitInr = safeMargin,
            marginPercentOfOriginal = pct
        )
    }

    fun validateMarginInput(
        originalPriceInr: Double,
        marginInput: String
    ): MarginValidationResult {
        val trimmed = marginInput.trim()
        if (trimmed.isEmpty()) {
            return MarginValidationResult.Invalid("Please enter your profit margin in ₹.")
        }
        val parsed = trimmed.toDoubleOrNull()
            ?: return MarginValidationResult.Invalid("Enter a valid numeric profit amount in ₹.")
        if (parsed <= 0.0) {
            return MarginValidationResult.Invalid("Profit margin must be greater than ₹0.")
        }
        if (parsed > 500_000.0) {
            return MarginValidationResult.Invalid("Profit margin cannot exceed ₹5,00,000 per unit.")
        }
        return MarginValidationResult.Valid(calculateBreakdown(originalPriceInr, parsed))
    }

    /**
     * Generates a deterministic yet unique share code per resell product and timestamp/salt.
     */
    fun generateUniqueShareCode(productId: Long, saltMillis: Long): String {
        val seed = (productId * 31_337L) xor saltMillis
        val positive = kotlin.math.abs(seed)
        val suffix = buildString {
            var v = positive
            repeat(6) {
                append(BASE_ALPHABET[(v % BASE_ALPHABET.length).toInt()])
                v /= BASE_ALPHABET.length
                if (v == 0L) v = positive + it + 17L
            }
        }
        return "RS$productId-$suffix"
    }

    fun buildResellLink(businessWebsite: String, shareCode: String): String {
        val cleanDomain = businessWebsite.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
            .ifBlank { "mahadebrajlakshibiswassubhom.com" }
        return "https://$cleanDomain/resell/$shareCode"
    }

    fun buildShareCopyText(
        resellProduct: ResellProductEntity,
        businessName: String
    ): String {
        val finalPrice = resellProduct.finalResellPriceInr.toInt()
        return buildString {
            append("${resellProduct.productTitle}\n")
            append("Special Resell Offer Price: ₹$finalPrice\n")
            append("Sold by Partner of $businessName (Original Seller: ${resellProduct.supplierName})\n")
            append("Order directly via my verified link:\n")
            append(resellProduct.resellLink)
        }
    }

    /**
     * Computes live dashboard KPIs from Room resell tables + live wallet balance.
     */
    fun computeDashboardSummary(
        resellProducts: List<ResellProductEntity>,
        resellOrders: List<ResellOrderEntity>,
        walletBalanceInr: Double
    ): ResellDashboardSummary {
        val publishedCount = resellProducts.count { it.isPublished }
        val totalOrders = resellOrders.size
        val completedOrders = resellOrders.count { it.orderStatus == "Delivered" }
        val pendingOrders = resellOrders.count {
            it.orderStatus != "Delivered" && it.orderStatus != "Return Requested"
        }
        val earnedProfit = round2(
            resellOrders
                .filter { it.profitStatus == "CREDITED" }
                .sumOf { it.totalProfitInr }
        )
        val pendingProfit = round2(
            resellOrders
                .filter { it.profitStatus == "PENDING" }
                .sumOf { it.totalProfitInr }
        )
        return ResellDashboardSummary(
            totalResellProducts = publishedCount,
            totalOrders = totalOrders,
            pendingOrders = pendingOrders,
            completedOrders = completedOrders,
            totalEarnedProfitInr = earnedProfit,
            availableProfitBalanceInr = round2(walletBalanceInr.coerceAtLeast(0.0)),
            pendingProfitInr = pendingProfit
        )
    }
}
