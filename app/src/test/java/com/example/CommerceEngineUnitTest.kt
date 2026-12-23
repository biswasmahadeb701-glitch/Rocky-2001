package com.example

import com.example.data.local.OrderEntity
import com.example.data.local.WalletLedgerEntryEntity
import com.example.data.repository.*
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class CommerceEngineUnitTest {

    @Test
    fun scenario1_ownStockSelfOwner_allocatesProductAndDeliveryToOwner() {
        val b = RevenueDistributionEngine.calculate(
            sourceType = ProductSourceType.OWN_STOCK,
            fulfillmentMode = FulfillmentMode.SELF_OWNER,
            unitBasePrice = BigDecimal("1000.00"),
            unitResellerMargin = BigDecimal("150.00"),
            deliveryCharge = BigDecimal("80.00"),
            deliveryMarkup = BigDecimal("20.00"),
            emergencyCharge = BigDecimal("50.00"),
            ownerCommissionRatePercent = BigDecimal("10.00"),
            quantity = 1,
            hasReseller = true
        )
        assertTrue(b.isBalanced())
        assertEquals(BigDecimal("0.00"), b.supplierAmount)
        assertEquals(BigDecimal("1130.00"), b.ownerEarning) // 1000 base + 80 delivery + 50 emergency
        assertEquals(BigDecimal("170.00"), b.resellerEarning) // 150 margin + 20 delivery markup
        assertEquals(BigDecimal("0.00"), b.deliveryPartnerEarning)
        assertEquals(BigDecimal("1300.00"), b.customerGrandTotal)
    }

    @Test
    fun scenario2_dropshipPartner_splitsSupplierOwnerResellerPartner() {
        val b = RevenueDistributionEngine.calculate(
            sourceType = ProductSourceType.DROPSHIP,
            fulfillmentMode = FulfillmentMode.PARTNER,
            unitBasePrice = BigDecimal("1000.00"),
            unitResellerMargin = BigDecimal("200.00"),
            deliveryCharge = BigDecimal("60.00"),
            deliveryMarkup = BigDecimal("30.00"),
            emergencyCharge = BigDecimal("40.00"),
            ownerCommissionRatePercent = BigDecimal("12.00"),
            quantity = 1,
            hasReseller = true
        )
        assertTrue(b.isBalanced())
        assertEquals(BigDecimal("880.00"), b.supplierAmount) // 1000 - 12%
        assertEquals(BigDecimal("160.00"), b.ownerEarning) // 120 commission + 40 emergency
        assertEquals(BigDecimal("230.00"), b.resellerEarning) // 200 margin + 30 delivery markup
        assertEquals(BigDecimal("60.00"), b.deliveryPartnerEarning)
    }

    @Test
    fun scenario3_dropshipSelfReseller_givesDeliveryFeeToReseller() {
        val b = RevenueDistributionEngine.calculate(
            sourceType = ProductSourceType.DROPSHIP,
            fulfillmentMode = FulfillmentMode.SELF_RESELLER,
            unitBasePrice = BigDecimal("500.00"),
            unitResellerMargin = BigDecimal("100.00"),
            deliveryCharge = BigDecimal("70.00"),
            deliveryMarkup = BigDecimal("10.00"),
            emergencyCharge = BigDecimal("0.00"),
            ownerCommissionRatePercent = BigDecimal("10.00"),
            quantity = 2,
            hasReseller = true
        )
        assertTrue(b.isBalanced())
        assertEquals(BigDecimal("900.00"), b.supplierAmount) // 1000 - 10%
        assertEquals(BigDecimal("100.00"), b.ownerEarning)
        assertEquals(BigDecimal("280.00"), b.resellerEarning) // 200 margin + 10 markup + 70 delivery
        assertEquals(BigDecimal("0.00"), b.deliveryPartnerEarning)
    }

    @Test
    fun scenario4_ownStockPartner_splitsOwnerAndPartner() {
        val b = RevenueDistributionEngine.calculate(
            sourceType = ProductSourceType.OWN_STOCK,
            fulfillmentMode = FulfillmentMode.PARTNER,
            unitBasePrice = BigDecimal("750.00"),
            unitResellerMargin = BigDecimal("0.00"),
            deliveryCharge = BigDecimal("55.00"),
            deliveryMarkup = BigDecimal("0.00"),
            emergencyCharge = BigDecimal("25.00"),
            ownerCommissionRatePercent = BigDecimal("15.00"),
            quantity = 1,
            hasReseller = false
        )
        assertTrue(b.isBalanced())
        assertEquals(BigDecimal("0.00"), b.supplierAmount)
        assertEquals(BigDecimal("775.00"), b.ownerEarning)
        assertEquals(BigDecimal("0.00"), b.resellerEarning)
        assertEquals(BigDecimal("55.00"), b.deliveryPartnerEarning)
    }

    @Test
    fun pricingGuard_blocksResellerFromModifyingBaseOrDeliveryCost() {
        val blockedBase = ProductPricingGuard.validateResellerUpdate(
            protectedBasePrice = BigDecimal("1000.00"),
            attemptedBasePrice = BigDecimal("950.00"),
            protectedDeliveryCharge = BigDecimal("60.00"),
            attemptedDeliveryCharge = BigDecimal("60.00"),
            newResellerMargin = BigDecimal("150.00"),
            newDeliveryMarkup = BigDecimal("20.00")
        )
        assertTrue(blockedBase is PricingValidationResult.Rejected)

        val blockedDelivery = ProductPricingGuard.validateResellerUpdate(
            protectedBasePrice = BigDecimal("1000.00"),
            attemptedBasePrice = BigDecimal("1000.00"),
            protectedDeliveryCharge = BigDecimal("60.00"),
            attemptedDeliveryCharge = BigDecimal("40.00"),
            newResellerMargin = BigDecimal("150.00"),
            newDeliveryMarkup = BigDecimal("20.00")
        )
        assertTrue(blockedDelivery is PricingValidationResult.Rejected)

        val allowed = ProductPricingGuard.validateResellerUpdate(
            protectedBasePrice = BigDecimal("1000.00"),
            attemptedBasePrice = BigDecimal("1000.00"),
            protectedDeliveryCharge = BigDecimal("60.00"),
            attemptedDeliveryCharge = BigDecimal("60.00"),
            newResellerMargin = BigDecimal("220.00"),
            newDeliveryMarkup = BigDecimal("25.00")
        )
        assertTrue(allowed is PricingValidationResult.Allowed)
    }

    @Test
    fun paymentReleasePolicy_enforcesAllFiveConditionsAndBalancesLedger() {
        val now = 1_700_000_000_000L
        val locked = OrderEntity(
            orderNumber = "MRBS-1001",
            itemsSummary = "1x Saree",
            subtotalInr = 1200.0,
            gstAmountInr = 60.0,
            totalAmountInr = 1260.0,
            paymentMethod = "UPI",
            paymentStatus = "VERIFIED_PAID",
            orderStatus = "Delivered",
            shippingAddress = "Kolkata",
            gstInvoiceNumber = "GST-1001",
            sourceType = "DROPSHIP",
            fulfillmentMode = "PARTNER",
            supplierAmount = 900.0,
            ownerEarning = 100.0,
            resellerEarning = 200.0,
            deliveryPartnerEarning = 60.0,
            paymentReleaseStatus = "RETURN_WINDOW",
            deliveryVerificationStatus = "OTP_VERIFIED",
            deliveredAtMillis = now - 10_000L,
            returnWindowEndAt = now + 86_400_000L
        )
        assertFalse(PaymentReleasePolicy.evaluate(locked, now).eligible)

        val eligible = locked.copy(returnWindowEndAt = now - 1_000L)
        assertTrue(PaymentReleasePolicy.evaluate(eligible, now).eligible)

        val releaseEntries = PaymentReleasePolicy.buildReleaseLedgerEntries(eligible, now)
        assertTrue(FinancialLedgerCalculator.isBalanced(releaseEntries))

        val alreadyReleased = eligible.copy(paymentReleaseStatus = "RELEASED")
        assertFalse(PaymentReleasePolicy.evaluate(alreadyReleased, now).eligible)
    }

    @Test
    fun refundReversal_andWalletBalance_andCodReconciliation() {
        val order = OrderEntity(
            orderNumber = "MRBS-2002",
            itemsSummary = "1x Watch",
            subtotalInr = 1000.0,
            gstAmountInr = 100.0,
            totalAmountInr = 1060.0,
            paymentMethod = "COD",
            paymentStatus = "COD_PENDING",
            orderStatus = "Delivered",
            shippingAddress = "Howrah",
            gstInvoiceNumber = "GST-2002",
            sourceType = "OWN_STOCK",
            fulfillmentMode = "PARTNER",
            ownerEarning = 800.0,
            resellerEarning = 200.0,
            deliveryPartnerEarning = 60.0,
            paymentReleaseStatus = "RELEASED",
            cashCollectedInr = 1000.0,
            cashReconciled = false
        )
        val release = PaymentReleasePolicy.buildReleaseLedgerEntries(order)
        val partialRefund = RefundReversalEngine.buildReversalEntries(
            order = order,
            refundAmountInr = BigDecimal("530.00"),
            reason = "Partial return",
            includeDeliveryAdjustment = true
        )
        assertTrue(FinancialLedgerCalculator.isBalanced(partialRefund))

        val summary = LedgerWalletCalculator.computeBalances(release + partialRefund, listOf(order))
        assertEquals(BigDecimal("400.00"), summary.ownerWalletBalance)
        assertEquals(BigDecimal("100.00"), summary.resellerWalletBalance)
        assertEquals(BigDecimal("30.00"), summary.deliveryPartnerWalletBalance)

        val codRows = LedgerWalletCalculator.buildCodReconciliation(listOf(order))
        assertEquals(1, codRows.size)
        assertTrue(codRows.first().isMismatch)
        assertEquals(BigDecimal("-60.00"), codRows.first().varianceInr)
    }
}
