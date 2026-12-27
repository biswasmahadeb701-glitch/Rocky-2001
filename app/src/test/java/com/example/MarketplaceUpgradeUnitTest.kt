package com.example

import com.example.data.local.OrderEntity
import com.example.data.local.ProductEntity
import com.example.data.local.ResellOrderEntity
import com.example.data.repository.PendingOrderDetector
import com.example.data.repository.ProductAccessDecision
import com.example.data.repository.ProductRbacPolicy
import com.example.data.repository.ProductSourceMode
import com.example.data.repository.ProductSourceType
import com.example.data.repository.RefundEligibilityResult
import com.example.data.repository.RefundEligibilityValidator
import com.example.system.RemoteConfigEvaluation
import com.example.system.RemoteConfigSyncManager
import com.example.system.RuntimeAppConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketplaceUpgradeUnitTest {

    private fun sampleProduct(
        id: Long = 1L,
        title: String = "Royal Jamdani Saree",
        sourceType: String = "DROPSHIP",
        sourceMode: String = "resell",
        isActive: Boolean = true,
        refundEnabled: Boolean = true
    ) = ProductEntity(
        id = id,
        title = title,
        description = "Handloom",
        category = "Sarees & Ethnic",
        supplierName = "Biswas Looms",
        basePriceInr = 2000.0,
        discountPercent = 20,
        sellingPriceInr = 1600.0,
        stockQty = 10,
        sourceType = sourceType,
        isActive = isActive,
        sourceMode = sourceMode,
        refundEnabled = refundEnabled
    )

    private fun sampleOrder(
        orderNumber: String = "MRBS-100001",
        itemsSummary: String = "1x Royal Jamdani Saree (Free Size)",
        status: String = "Delivered",
        refundSnapshot: Boolean = true
    ) = OrderEntity(
        orderNumber = orderNumber,
        itemsSummary = itemsSummary,
        subtotalInr = 1600.0,
        gstAmountInr = 80.0,
        totalAmountInr = 1680.0,
        paymentMethod = "UPI",
        paymentStatus = "VERIFIED_PAID",
        orderStatus = status,
        shippingAddress = "Kolkata",
        gstInvoiceNumber = "GST-10001",
        refundEnabledSnapshot = refundSnapshot
    )

    @Test
    fun refundEligibility_blocksNonRefundableSnapshotOrProductOrGlobalFlag() {
        val eligibleOrder = sampleOrder(status = "Delivered", refundSnapshot = true)
        val refundableProduct = sampleProduct(refundEnabled = true)
        val nonRefundableProduct = sampleProduct(refundEnabled = false)

        assertTrue(
            RefundEligibilityValidator.canRequestRefund(eligibleOrder, listOf(refundableProduct), true)
                is RefundEligibilityResult.Eligible
        )
        val blockedSnapshot = RefundEligibilityValidator.canRequestRefund(
            sampleOrder(refundSnapshot = false),
            listOf(refundableProduct),
            true
        )
        assertTrue(blockedSnapshot is RefundEligibilityResult.Blocked)
        assertEquals("বর্তমানে রিফান্ড বন্ধ আছে", (blockedSnapshot as RefundEligibilityResult.Blocked).reason)

        val blockedProduct = RefundEligibilityValidator.canRequestRefund(eligibleOrder, listOf(nonRefundableProduct), true)
        assertTrue(blockedProduct is RefundEligibilityResult.Blocked)
        assertEquals("বর্তমানে রিফান্ড বন্ধ আছে", (blockedProduct as RefundEligibilityResult.Blocked).reason)

        val blockedGlobal = RefundEligibilityValidator.canRequestRefund(eligibleOrder, listOf(refundableProduct), false)
        assertTrue(blockedGlobal is RefundEligibilityResult.Blocked)
        assertEquals("বর্তমানে রিফান্ড বন্ধ আছে", (blockedGlobal as RefundEligibilityResult.Blocked).reason)

        assertTrue(
            RefundEligibilityValidator.canRequestRefund(
                sampleOrder(status = "Shipped"),
                listOf(refundableProduct),
                true
            ) is RefundEligibilityResult.Blocked
        )
    }

    @Test
    fun sourceMode_enforcesMutualExclusivityAndPurchaseBlocking() {
        assertEquals(ProductSourceType.DROPSHIP, ProductSourceMode.RESELL.mappedSourceType)
        assertTrue(ProductSourceMode.RESELL.allowsPurchase)
        assertTrue(ProductSourceMode.RESELL.mappedIsActive)

        assertEquals(ProductSourceType.OWN_STOCK, ProductSourceMode.MY_PRODUCT.mappedSourceType)
        assertTrue(ProductSourceMode.MY_PRODUCT.allowsPurchase)
        assertTrue(ProductSourceMode.MY_PRODUCT.mappedIsActive)

        assertFalse(ProductSourceMode.OFF.allowsPurchase)
        assertFalse(ProductSourceMode.OFF.mappedIsActive)

        val offProduct = sampleProduct(sourceMode = "off", isActive = false)
        assertEquals(ProductSourceMode.OFF, ProductSourceMode.fromProduct(offProduct))
    }

    @Test
    fun pendingOrderDetector_warnsOnlyForActiveOrders() {
        val prod = sampleProduct(id = 42L, title = "Royal Jamdani Saree")
        val delivered = sampleOrder(orderNumber = "MRBS-1", status = "Delivered")
        val packed = sampleOrder(orderNumber = "MRBS-2", status = "Packed")
        val ro = ResellOrderEntity(
            resellProductId = 1L,
            productId = 42L,
            orderNumber = "MRBS-3",
            productTitle = "Royal Jamdani Saree",
            originalUnitPriceInr = 1600.0,
            profitMarginInr = 200.0,
            finalResellUnitPriceInr = 1800.0,
            totalProfitInr = 200.0,
            paymentMethod = "UPI",
            orderStatus = "Confirmed",
            profitStatus = "PENDING"
        )
        val result = PendingOrderDetector.detectForProduct(prod, listOf(delivered, packed), listOf(ro))
        assertTrue(result.hasActiveOrders)
        assertEquals(2, result.activeOrderCount)
        assertTrue(result.buildWarningMessage(prod.title, ProductSourceMode.MY_PRODUCT).contains("MRBS-2"))
    }

    @Test
    fun rbacPolicy_blocksCustomerAndAllowsOwnerAdminSeller() {
        assertTrue(
            ProductRbacPolicy.canMutateProductConfig(false, "owner") is ProductAccessDecision.Denied
        )
        assertTrue(
            ProductRbacPolicy.canMutateProductConfig(true, "customer") is ProductAccessDecision.Denied
        )
        assertTrue(
            ProductRbacPolicy.canMutateProductConfig(true, "owner") is ProductAccessDecision.Allowed
        )
        assertTrue(
            ProductRbacPolicy.canMutateProductConfig(true, "admin") is ProductAccessDecision.Allowed
        )
        assertTrue(
            ProductRbacPolicy.canMutateProductConfig(true, "seller") is ProductAccessDecision.Allowed
        )
    }

    @Test
    fun remoteConfigSync_handlesVersioningUnknownFieldsCompatibilityAndInvalidJson() {
        val local = RuntimeAppConfig(configVersion = 2, themeMode = "DEFAULT")

        // Unknown fields tolerated and newer version applied
        val newerJson = """
            {
              "config_version": 5,
              "updated_at": "2026-12-24T12:00:00Z",
              "min_compatible_version": 1,
              "themeMode": "DARK",
              "feature_product_refund": false,
              "future_unknown_flag": true,
              "homepageSectionOrder": ["HERO","CATALOG"]
            }
        """.trimIndent()
        val applyEval = RemoteConfigSyncManager.evaluateRemotePayload(newerJson, local, appVersionCode = 19)
        assertTrue(applyEval is RemoteConfigEvaluation.ApplyUpdate)
        val updated = (applyEval as RemoteConfigEvaluation.ApplyUpdate).config
        assertEquals(5, updated.configVersion)
        assertEquals("DARK", updated.themeMode)
        assertFalse(updated.featureProductRefund)

        // Same version skipped
        val sameJson = """{"config_version":2,"themeMode":"DEFAULT"}"""
        assertTrue(
            RemoteConfigSyncManager.evaluateRemotePayload(sameJson, local, appVersionCode = 19)
                is RemoteConfigEvaluation.UpToDate
        )

        // Incompatible app version rejected
        val incompatibleJson = """{"config_version":9,"min_compatible_version":999,"themeMode":"DEFAULT"}"""
        assertTrue(
            RemoteConfigSyncManager.evaluateRemotePayload(incompatibleJson, local, appVersionCode = 19)
                is RemoteConfigEvaluation.Rejected
        )

        // Invalid JSON rejected without crash
        assertTrue(
            RemoteConfigSyncManager.evaluateRemotePayload("{bad json", local, appVersionCode = 19)
                is RemoteConfigEvaluation.Rejected
        )

        // Admin publish increments version
        val published = RemoteConfigSyncManager.buildAdminPublishedConfig(
            previous = local,
            nextDraft = local.copy(maintenanceMode = true),
            nowIsoUtc = "2026-12-24T20:00:00Z"
        )
        assertEquals(3, published.configVersion)
        assertEquals("2026-12-24T20:00:00Z", published.updatedAt)
        assertTrue(published.maintenanceMode)
    }
}
