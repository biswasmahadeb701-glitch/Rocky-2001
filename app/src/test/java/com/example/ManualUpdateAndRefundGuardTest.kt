package com.example

import com.example.data.local.UserSettingsState
import com.example.system.RuntimeAppConfig
import com.example.system.RuntimeConfigValidator
import com.example.update.ManualBuildStage
import com.example.update.ManualBuildStateMachine
import com.example.update.ManualBuildStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualUpdateAndRefundGuardTest {

    @Test
    fun userSettings_autoCheckUpdates_defaultsToFalse() {
        val settings = UserSettingsState()
        assertFalse("Automatic update checks must default to false", settings.autoCheckUpdates)
    }

    @Test
    fun manualBuildStateMachine_enforcesPendingApprovalAndBlocksDuplicates() {
        val initial = ManualBuildStatus()
        assertEquals(ManualBuildStage.IDLE, initial.stage)

        val pending = ManualBuildStateMachine.markChangesPending(
            current = initial,
            changes = listOf("Manual update control", "Product Refund UI states"),
            nowMillis = 100L
        )
        assertEquals(ManualBuildStage.PENDING_APPROVAL, pending.stage)
        assertEquals(2, pending.pendingChangesSummary.size)
        assertTrue(pending.canConfirmBuild)
        assertTrue(pending.canCancelBuild)

        val confirmed = ManualBuildStateMachine.confirmAndStart(pending, nowMillis = 200L)
        assertNotNull(confirmed)
        assertEquals(ManualBuildStage.BUILD_CONFIRMED, confirmed!!.stage)
        assertTrue(confirmed.isBuildInProgress)

        // Duplicate confirm while in progress must return null
        val duplicate = ManualBuildStateMachine.confirmAndStart(confirmed, nowMillis = 250L)
        assertNull("Duplicate build confirmation must be blocked", duplicate)

        val building = ManualBuildStateMachine.markBuilding(confirmed, progressPercent = 50, nowMillis = 300L)
        assertEquals(ManualBuildStage.BUILDING, building.stage)
        assertEquals(50, building.progressPercent)
        assertNull(ManualBuildStateMachine.confirmAndStart(building, nowMillis = 350L))

        val cancelled = ManualBuildStateMachine.cancel(building, nowMillis = 400L)
        assertEquals(ManualBuildStage.CANCELLED, cancelled.stage)
        assertFalse(cancelled.isBuildInProgress)
        assertTrue(cancelled.canConfirmBuild)

        val completed = ManualBuildStateMachine.markCompleted(building, nowMillis = 500L)
        assertEquals(ManualBuildStage.BUILD_COMPLETED, completed.stage)
        assertEquals(100, completed.progressPercent)

        val failed = ManualBuildStateMachine.markFailed(building, errorMessage = "Missing token", nowMillis = 600L)
        assertEquals(ManualBuildStage.BUILD_FAILED, failed.stage)
        assertEquals("Missing token", failed.errorDetail)
    }

    @Test
    fun runtimeAppConfig_supportsRefundEnabledAliasAndDiff() {
        val canonicalJson = """{"config_version":2,"feature_product_refund":false}"""
        val canonicalParsed = RuntimeAppConfig.fromJson(canonicalJson)
        assertFalse(canonicalParsed.featureProductRefund)

        val aliasJson = """{"config_version":3,"refundEnabled":false}"""
        val aliasParsed = RuntimeAppConfig.fromJson(aliasJson)
        assertFalse(aliasParsed.featureProductRefund)

        val diff = RuntimeConfigValidator.describeDiff(
            previous = RuntimeAppConfig(featureProductRefund = true),
            next = RuntimeAppConfig(featureProductRefund = false)
        )
        assertTrue(diff.any { it.contains("Product Refund: OFF") })
    }

    @Test
    fun runtimeAppConfig_refundOnOffOnRoundTrip_doesNotAffectMyProductOrResell() {
        val initial = RuntimeAppConfig(
            configVersion = 5,
            featureProductRefund = true,
            featureMyProductMode = true,
            featureResellMode = false
        )
        val turnedOff = RuntimeAppConfig.fromJson(
            initial.copy(configVersion = 6, featureProductRefund = false).toJson()
        )
        assertFalse(turnedOff.featureProductRefund)
        assertTrue(turnedOff.featureMyProductMode)
        assertFalse(turnedOff.featureResellMode)

        val turnedOnAgain = RuntimeAppConfig.fromJson(
            turnedOff.copy(configVersion = 7, featureProductRefund = true).toJson()
        )
        assertTrue(turnedOnAgain.featureProductRefund)
        assertTrue(turnedOnAgain.featureMyProductMode)
        assertFalse(turnedOnAgain.featureResellMode)
    }

    @Test
    fun refundEligibilityValidator_respectsGlobalOnOffSwitch() {
        val order = com.example.data.local.OrderEntity(
            id = 1L,
            orderNumber = "ORD-REFUND-1",
            itemsSummary = "1x Test Saree",
            subtotalInr = 950.0,
            gstAmountInr = 49.0,
            totalAmountInr = 999.0,
            paymentMethod = "COD",
            paymentStatus = "VERIFIED_PAID",
            orderStatus = "Delivered",
            shippingAddress = "Kolkata",
            gstInvoiceNumber = "GST-10002",
            refundEnabledSnapshot = true
        )
        val product = com.example.data.local.ProductEntity(
            id = 1L,
            title = "Test Saree",
            description = "Silk",
            category = "Sarees",
            supplierName = "Supplier",
            basePriceInr = 1200.0,
            discountPercent = 10,
            sellingPriceInr = 999.0,
            stockQty = 5,
            refundEnabled = true
        )

        // ON -> Eligible
        assertEquals(
            com.example.data.repository.RefundEligibilityResult.Eligible,
            com.example.data.repository.RefundEligibilityValidator.canRequestRefund(
                order = order,
                linkedProducts = listOf(product),
                globalRefundFeatureEnabled = true
            )
        )
        assertTrue(
            com.example.data.repository.RefundEligibilityValidator.canShowReturnButton(
                order = order,
                allProducts = listOf(product),
                globalRefundFeatureEnabled = true
            )
        )

        // OFF -> Blocked with Bengali message
        val blocked = com.example.data.repository.RefundEligibilityValidator.canRequestRefund(
            order = order,
            linkedProducts = listOf(product),
            globalRefundFeatureEnabled = false
        )
        assertTrue(blocked is com.example.data.repository.RefundEligibilityResult.Blocked)
        assertEquals(
            com.example.data.repository.RefundEligibilityValidator.REFUNDS_DISABLED_MESSAGE_BN,
            (blocked as com.example.data.repository.RefundEligibilityResult.Blocked).reason
        )
        assertFalse(
            com.example.data.repository.RefundEligibilityValidator.canShowReturnButton(
                order = order,
                allProducts = listOf(product),
                globalRefundFeatureEnabled = false
            )
        )

        // ON again -> Eligible
        assertTrue(
            com.example.data.repository.RefundEligibilityValidator.canShowReturnButton(
                order = order,
                allProducts = listOf(product),
                globalRefundFeatureEnabled = true
            )
        )
    }
}
