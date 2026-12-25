package com.example.data.repository

import com.example.data.local.OrderEntity
import com.example.data.local.ProductEntity
import com.example.data.local.ResellOrderEntity
import com.example.system.MiniJson

/**
 * Mutually exclusive 3-state product sourcing mode (Module 2):
 * - RESELL ("resell"): Supplier sourcing, dropshipping, commission/profit margin & third-party dispatch.
 * - MY_PRODUCT ("my_product"): Own inventory, direct shipping, 100% owner revenue less platform fees.
 * - OFF ("off"): Disables both modes, marks product inactive/unassigned, and blocks storefront purchases.
 */
enum class ProductSourceMode(
    val code: String,
    val label: String,
    val shortDescription: String
) {
    RESELL(
        code = "resell",
        label = "Resell",
        shortDescription = "Supplier dropshipping & reseller margin active"
    ),
    MY_PRODUCT(
        code = "my_product",
        label = "My Product",
        shortDescription = "Own inventory & direct shipping active"
    ),
    OFF(
        code = "off",
        label = "OFF",
        shortDescription = "Inactive / no source assigned — purchases disabled"
    );

    val allowsPurchase: Boolean get() = this != OFF
    val mappedSourceType: ProductSourceType
        get() = when (this) {
            MY_PRODUCT -> ProductSourceType.OWN_STOCK
            RESELL, OFF -> ProductSourceType.DROPSHIP
        }
    val mappedIsActive: Boolean get() = this != OFF

    companion object {
        fun fromCode(raw: String?): ProductSourceMode = when (raw?.trim()?.lowercase()) {
            "my_product", "own_stock", "own" -> MY_PRODUCT
            "off", "none", "disabled", "inactive" -> OFF
            "resell", "dropship" -> RESELL
            else -> RESELL
        }

        fun fromProduct(product: ProductEntity): ProductSourceMode = when {
            !product.isActive -> OFF
            product.sourceMode.equals("off", ignoreCase = true) -> OFF
            product.sourceMode.equals("my_product", ignoreCase = true) -> MY_PRODUCT
            product.sourceType.equals("OWN_STOCK", ignoreCase = true) -> MY_PRODUCT
            else -> RESELL
        }
    }
}

sealed interface ProductAccessDecision {
    data object Allowed : ProductAccessDecision
    data class Denied(val reason: String) : ProductAccessDecision
}

/**
 * Role-based access control guard for product refund & source-mode mutations (Module 3).
 * Fail-closed: regular customers, guests, or signed-out sessions cannot mutate product configuration.
 */
object ProductRbacPolicy {
    private val PRIVILEGED_ROLES = setOf(
        "owner",
        "admin",
        "super_admin",
        "seller",
        "reseller_admin"
    )

    fun canMutateProductConfig(
        isLoggedIn: Boolean,
        userRole: String,
        ownerAccessEnabled: Boolean = false
    ): ProductAccessDecision {
        if (!isLoggedIn) {
            return ProductAccessDecision.Denied("Sign in with an authorized Owner, Admin, or Seller account.")
        }
        val normalized = userRole.trim().lowercase()
        if (normalized in PRIVILEGED_ROLES || ownerAccessEnabled) {
            return ProductAccessDecision.Allowed
        }
        return ProductAccessDecision.Denied(
            "Permission denied: role '${userRole.ifBlank { "customer" }}' cannot modify product refund or source settings."
        )
    }

    fun isSourceModeAllowedByFlags(
        mode: ProductSourceMode,
        resellFlagEnabled: Boolean,
        myProductFlagEnabled: Boolean
    ): ProductAccessDecision = when (mode) {
        ProductSourceMode.RESELL ->
            if (resellFlagEnabled) ProductAccessDecision.Allowed
            else ProductAccessDecision.Denied("Resell mode is currently disabled by live remote configuration.")
        ProductSourceMode.MY_PRODUCT ->
            if (myProductFlagEnabled) ProductAccessDecision.Allowed
            else ProductAccessDecision.Denied("My Product mode is currently disabled by live remote configuration.")
        ProductSourceMode.OFF -> ProductAccessDecision.Allowed
    }
}

sealed interface RefundEligibilityResult {
    data object Eligible : RefundEligibilityResult
    data class Blocked(val reason: String) : RefundEligibilityResult
}

/**
 * Enforces refund eligibility on both UI display and ViewModel/Repository execution (Module 1).
 */
object RefundEligibilityValidator {
    private val TERMINAL_OR_INELIGIBLE_STATUSES = setOf(
        "return requested",
        "refunded",
        "cancelled",
        "canceled"
    )

    fun canRequestRefund(
        order: OrderEntity,
        linkedProducts: List<ProductEntity>,
        globalRefundFeatureEnabled: Boolean = true
    ): RefundEligibilityResult {
        if (!globalRefundFeatureEnabled) {
            return RefundEligibilityResult.Blocked("Refunds are currently disabled by store configuration.")
        }
        val normalizedStatus = order.orderStatus.trim().lowercase()
        if (normalizedStatus in TERMINAL_OR_INELIGIBLE_STATUSES) {
            return RefundEligibilityResult.Blocked("Order ${order.orderNumber} is already '${order.orderStatus}'.")
        }
        if (normalizedStatus != "delivered") {
            return RefundEligibilityResult.Blocked("Refunds can only be requested after delivery.")
        }
        if (!order.refundEnabledSnapshot) {
            return RefundEligibilityResult.Blocked("Non-Refundable: refunds were disabled when this order was placed.")
        }
        if (linkedProducts.any { !it.refundEnabled }) {
            return RefundEligibilityResult.Blocked("Non-Refundable: this product does not allow refunds.")
        }
        return RefundEligibilityResult.Eligible
    }

    fun canShowReturnButton(
        order: OrderEntity,
        allProducts: List<ProductEntity>,
        globalRefundFeatureEnabled: Boolean = true
    ): Boolean {
        val matching = PendingOrderDetector.findProductsReferencedByOrder(order, allProducts)
        return canRequestRefund(order, matching, globalRefundFeatureEnabled) is RefundEligibilityResult.Eligible
    }
}

data class PendingOrderCheckResult(
    val activeOrderCount: Int,
    val sampleOrderNumbers: List<String>
) {
    val hasActiveOrders: Boolean get() = activeOrderCount > 0

    fun buildWarningMessage(productTitle: String, targetMode: ProductSourceMode): String {
        val refs = sampleOrderNumbers.take(3).joinToString(", ")
        return "$activeOrderCount active/pending order(s) reference \"$productTitle\" ($refs). " +
            "Switching source mode to ${targetMode.label} may affect pending fulfillment. " +
            "Existing order snapshots & accounting records will remain unchanged. Continue?"
    }
}

/**
 * Detects pending/active orders referencing a product before source_mode mutations (Module 2).
 */
object PendingOrderDetector {
    private val ACTIVE_ORDER_STATUSES = setOf(
        "pending",
        "processing",
        "confirmed",
        "packed",
        "shipped",
        "out for delivery"
    )

    fun isOrderActive(status: String): Boolean = status.trim().lowercase() in ACTIVE_ORDER_STATUSES

    fun findProductsReferencedByOrder(order: OrderEntity, products: List<ProductEntity>): List<ProductEntity> {
        val summaryLower = order.itemsSummary.lowercase()
        return products.filter { p ->
            p.title.isNotBlank() && summaryLower.contains(p.title.lowercase())
        }
    }

    fun detectForProduct(
        product: ProductEntity,
        orders: List<OrderEntity>,
        resellOrders: List<ResellOrderEntity>
    ): PendingOrderCheckResult {
        val matchedOrderNumbers = linkedSetOf<String>()
        val titleLower = product.title.trim().lowercase()

        orders.forEach { order ->
            if (isOrderActive(order.orderStatus) &&
                titleLower.isNotEmpty() &&
                order.itemsSummary.lowercase().contains(titleLower)
            ) {
                matchedOrderNumbers += order.orderNumber
            }
        }
        resellOrders.forEach { ro ->
            if (ro.productId == product.id && isOrderActive(ro.orderStatus)) {
                matchedOrderNumbers += ro.orderNumber
            }
        }
        return PendingOrderCheckResult(
            activeOrderCount = matchedOrderNumbers.size,
            sampleOrderNumbers = matchedOrderNumbers.toList()
        )
    }
}

object ProductPolicyApiPayloadBuilder {
    fun buildRefundToggleJson(
        productId: Long,
        productTitle: String,
        previousValue: Boolean,
        newValue: Boolean,
        actorUserId: String,
        actorRole: String,
        timestampMillis: Long
    ): String = buildString {
        append('{')
        append("\"product_id\":$productId,")
        append("\"product_title\":\"${MiniJson.escape(productTitle)}\",")
        append("\"refund_enabled\":$newValue,")
        append("\"previous_value\":$previousValue,")
        append("\"new_value\":$newValue,")
        append("\"user_id\":\"${MiniJson.escape(actorUserId)}\",")
        append("\"actor_role\":\"${MiniJson.escape(actorRole)}\",")
        append("\"timestamp\":$timestampMillis")
        append('}')
    }

    fun buildSourceModeJson(
        productId: Long,
        productTitle: String,
        previousMode: ProductSourceMode,
        newMode: ProductSourceMode,
        actorUserId: String,
        actorRole: String,
        timestampMillis: Long
    ): String = buildString {
        append('{')
        append("\"product_id\":$productId,")
        append("\"product_title\":\"${MiniJson.escape(productTitle)}\",")
        append("\"source_mode\":\"${newMode.code}\",")
        append("\"previous_value\":\"${previousMode.code}\",")
        append("\"new_value\":\"${newMode.code}\",")
        append("\"is_active\":${newMode.mappedIsActive},")
        append("\"user_id\":\"${MiniJson.escape(actorUserId)}\",")
        append("\"actor_role\":\"${MiniJson.escape(actorRole)}\",")
        append("\"timestamp\":$timestampMillis")
        append('}')
    }
}
