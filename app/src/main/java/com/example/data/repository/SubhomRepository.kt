package com.example.data.repository

import com.example.data.local.*
import kotlinx.coroutines.flow.Flow

class SubhomRepository(
    private val dao: SubhomDao,
    val preferences: AppPreferences,
    val inventoryRepository: InventoryRepository
) {
    val products: Flow<List<ProductEntity>> = inventoryRepository.inventoryItems
    val lowStockProducts: Flow<List<ProductEntity>> = inventoryRepository.observeLowStockItems()
    val cartItems: Flow<List<CartItemEntity>> = dao.observeCartItems()
    val orders: Flow<List<OrderEntity>> = dao.observeOrders()
    val supplierProfile: Flow<SupplierProfileEntity?> = dao.observeSupplierProfile()
    val deliveryPartners: Flow<List<DeliveryPartnerEntity>> = dao.observeDeliveryPartners()
    val followedShops: Flow<List<FollowedShopEntity>> = dao.observeFollowedShops()
    val inquiries: Flow<List<InquiryMessageEntity>> = dao.observeInquiries()
    val ledgerEntries: Flow<List<WalletLedgerEntryEntity>> = dao.observeLedgerEntries()
    val updateHistory: Flow<List<AppUpdateRecordEntity>> = dao.observeUpdateHistory()
    val mediaAssets: Flow<List<MediaAssetEntity>> = dao.observeAllMediaAssets()
    val publicMediaAssets: Flow<List<MediaAssetEntity>> = dao.observePublicMediaAssets()
    val resellProducts: Flow<List<ResellProductEntity>> = dao.observeResellProducts()
    val resellOrders: Flow<List<ResellOrderEntity>> = dao.observeResellOrders()
    val systemHealthLogs: Flow<List<SystemHealthLogEntity>> = dao.observeSystemHealthLogs()
    val configCheckpoints: Flow<List<ConfigCheckpointEntity>> = dao.observeConfigCheckpoints()
    val resellerBankDetails: Flow<ResellerBankDetailsEntity?> = dao.observeResellerBankDetails()
    val directPayoutTransactions: Flow<List<DirectPayoutTransactionEntity>> = dao.observeDirectPayoutTransactions()
    val pricingAuditLogs: Flow<List<PricingAuditLogEntity>> = dao.observePricingAuditLogs()
    val settings: Flow<UserSettingsState> = preferences.settingsFlow

    fun observeProduct(id: Long): Flow<ProductEntity?> = inventoryRepository.observeProduct(id)
    fun observeResellProduct(productId: Long): Flow<ResellProductEntity?> =
        dao.observeResellProductByProductId(productId)
    fun observeReviews(productId: Long): Flow<List<ReviewEntity>> = dao.observeReviewsForProduct(productId)
    fun observeProductMedia(productId: Long): Flow<List<MediaAssetEntity>> = dao.observeMediaForProduct(productId)

    /**
     * Enforces the 2-day (48-hour) out-of-stock auto-removal rule.
     */
    suspend fun purgeExpiredOutOfStock(): Int = inventoryRepository.purgeExpiredOutOfStock()

    suspend fun addOrUpdateProduct(product: ProductEntity): Long =
        inventoryRepository.upsertProduct(product)

    suspend fun updateProductStock(productId: Long, newStockQty: Int) =
        inventoryRepository.updateStockQuantity(productId, newStockQty)

    suspend fun deleteProduct(productId: Long) = inventoryRepository.deleteProduct(productId)

    suspend fun toggleWishlist(product: ProductEntity) {
        dao.updateProduct(product.copy(isWishlisted = !product.isWishlisted))
    }

    suspend fun markProductShared(product: ProductEntity) {
        dao.updateProduct(
            product.copy(
                isShared = true,
                sharedAtMillis = System.currentTimeMillis(),
                defaultMarginInr = 0.0
            )
        )
    }

    suspend fun markProductViewed(product: ProductEntity) {
        dao.updateProduct(
            product.copy(
                isViewed = true,
                viewedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun addToCart(product: ProductEntity, variant: String): Result<Unit> {
        val mode = ProductSourceMode.fromProduct(product)
        if (!mode.allowsPurchase) {
            return Result.failure(
                IllegalStateException("This product is currently unavailable for purchase (Source Mode: OFF).")
            )
        }
        val existing = dao.findCartItem(product.id, variant)
        if (existing != null) {
            dao.updateCartItem(
                existing.copy(
                    quantity = existing.quantity + 1,
                    resellerMarginInr = 0.0
                )
            )
        } else {
            dao.insertCartItem(
                CartItemEntity(
                    productId = product.id,
                    productTitle = product.title,
                    unitPriceInr = product.sellingPriceInr,
                    resellerMarginInr = 0.0,
                    selectedVariant = variant,
                    quantity = 1,
                    drawableKey = product.drawableKey,
                    customImageUri = product.customImageUri,
                    gstRatePercent = product.gstRatePercent
                )
            )
        }
        return Result.success(Unit)
    }

    suspend fun updateCartQty(item: CartItemEntity, delta: Int) {
        val next = item.quantity + delta
        if (next <= 0) dao.deleteCartItem(item.id)
        else dao.updateCartItem(item.copy(quantity = next))
    }

    suspend fun removeCartItem(id: Long) = dao.deleteCartItem(id)

    suspend fun saveOrUpdateResellProduct(
        product: ProductEntity,
        profitMarginInr: Double,
        businessWebsite: String
    ): ResellProductEntity {
        val now = System.currentTimeMillis()
        val breakdown = ResellCalculator.calculateBreakdown(product.sellingPriceInr, profitMarginInr)
        val existing = dao.getResellProductByProductId(product.id)
        return if (existing != null) {
            val updated = existing.copy(
                productTitle = product.title,
                productCategory = product.category,
                supplierName = product.supplierName,
                originalPriceInr = breakdown.originalPriceInr,
                profitMarginInr = breakdown.profitMarginInr,
                finalResellPriceInr = breakdown.finalResellPriceInr,
                drawableKey = product.drawableKey,
                customImageUri = product.customImageUri,
                gstRatePercent = product.gstRatePercent,
                isPublished = true,
                updatedAtMillis = now
            )
            dao.updateResellProduct(updated)
            updated
        } else {
            val code = ResellCalculator.generateUniqueShareCode(product.id, now)
            val link = ResellCalculator.buildResellLink(businessWebsite, code)
            val created = ResellProductEntity(
                productId = product.id,
                productTitle = product.title,
                productCategory = product.category,
                supplierName = product.supplierName,
                originalPriceInr = breakdown.originalPriceInr,
                profitMarginInr = breakdown.profitMarginInr,
                finalResellPriceInr = breakdown.finalResellPriceInr,
                drawableKey = product.drawableKey,
                customImageUri = product.customImageUri,
                gstRatePercent = product.gstRatePercent,
                shareCode = code,
                resellLink = link,
                isPublished = true,
                createdAtMillis = now,
                updatedAtMillis = now
            )
            val insertedId = dao.insertResellProduct(created)
            created.copy(id = insertedId)
        }
    }

    suspend fun updateResellMargin(
        resellProduct: ResellProductEntity,
        newMarginInr: Double
    ): ResellProductEntity {
        val breakdown = ResellCalculator.calculateBreakdown(resellProduct.originalPriceInr, newMarginInr)
        val updated = resellProduct.copy(
            profitMarginInr = breakdown.profitMarginInr,
            finalResellPriceInr = breakdown.finalResellPriceInr,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.updateResellProduct(updated)
        return updated
    }

    suspend fun toggleResellPublished(resellProduct: ResellProductEntity) {
        dao.updateResellProduct(
            resellProduct.copy(
                isPublished = !resellProduct.isPublished,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteResellProduct(id: Long) {
        dao.deleteResellProductById(id)
    }

    suspend fun addResellProductToCart(
        product: ProductEntity,
        resellProduct: ResellProductEntity,
        variant: String
    ): Result<Unit> {
        val mode = ProductSourceMode.fromProduct(product)
        if (!mode.allowsPurchase) {
            return Result.failure(
                IllegalStateException("This product is currently unavailable for purchase (Source Mode: OFF).")
            )
        }
        val existing = dao.findCartItem(product.id, variant)
        if (existing != null) {
            dao.updateCartItem(
                existing.copy(
                    quantity = existing.quantity + 1,
                    unitPriceInr = product.sellingPriceInr,
                    resellerMarginInr = resellProduct.profitMarginInr
                )
            )
        } else {
            dao.insertCartItem(
                CartItemEntity(
                    productId = product.id,
                    productTitle = product.title,
                    unitPriceInr = product.sellingPriceInr,
                    resellerMarginInr = resellProduct.profitMarginInr,
                    selectedVariant = variant,
                    quantity = 1,
                    drawableKey = product.drawableKey,
                    customImageUri = product.customImageUri,
                    gstRatePercent = product.gstRatePercent
                )
            )
        }
        return Result.success(Unit)
    }

    suspend fun placeOrder(
        cart: List<CartItemEntity>,
        allProducts: List<ProductEntity>,
        address: String,
        shippingScope: String,
        paymentMethod: String,
        sellerGstinOrEid: String,
        clearCartAfterOrder: Boolean = true
    ): OrderEntity {
        val subtotal = cart.sumOf { (it.unitPriceInr + it.resellerMarginInr) * it.quantity }
        val gstAmount = cart.sumOf {
            val lineTotal = it.unitPriceInr * it.quantity
            (lineTotal * it.gstRatePercent) / (100.0 + it.gstRatePercent)
        }
        val resellerMarginTotal = ResellCalculator.round2(
            cart.sumOf { it.resellerMarginInr * it.quantity }
        )

        // Block checkout if any cart product has been switched to Source Mode OFF
        val disabledItems = cart.mapNotNull { item ->
            val p = allProducts.find { it.id == item.productId }
            if (p != null && !ProductSourceMode.fromProduct(p).allowsPurchase) p.title else null
        }
        if (disabledItems.isNotEmpty()) {
            throw IllegalStateException(
                "Cannot place order: ${disabledItems.joinToString(", ")} is unavailable (Source Mode: OFF)."
            )
        }

        // Aggregate exact BigDecimal PRD pricing snapshots & 3-party revenue shares
        val primaryProduct = cart.firstOrNull()?.let { first -> allProducts.find { it.id == first.productId } }
        val orderRefundableSnapshot = cart.all { item ->
            val p = allProducts.find { it.id == item.productId }
            p?.refundEnabled ?: true
        }
        val snapSource = ProductSourceType.fromCode(primaryProduct?.sourceType)
        val snapMode = FulfillmentMode.fromCode(primaryProduct?.fulfillmentMode)
        val baseDelivery = if (shippingScope.startsWith("International")) {
            java.math.BigDecimal("450.00")
        } else {
            MoneyMath.bd(primaryProduct?.deliveryCharge ?: 0.0)
        }
        val deliveryMarkupBd = MoneyMath.bd(primaryProduct?.deliveryMarkup ?: 0.0)
        val emergencyBd = MoneyMath.bd(primaryProduct?.emergencyCharge ?: 0.0)
        val commRateBd = MoneyMath.bd(primaryProduct?.ownerCommissionRatePercent ?: 10.0)

        var baseTotalBd = MoneyMath.ZERO
        var marginTotalBd = MoneyMath.ZERO
        for (item in cart) {
            val qtyBd = MoneyMath.bd(item.quantity)
            baseTotalBd = baseTotalBd.add(MoneyMath.bd(item.unitPriceInr).multiply(qtyBd))
            marginTotalBd = marginTotalBd.add(MoneyMath.bd(item.resellerMarginInr).multiply(qtyBd))
        }
        val dist = RevenueDistributionEngine.calculate(
            sourceType = snapSource,
            fulfillmentMode = snapMode,
            unitBasePrice = baseTotalBd,
            unitResellerMargin = marginTotalBd,
            deliveryCharge = baseDelivery,
            deliveryMarkup = deliveryMarkupBd,
            emergencyCharge = emergencyBd,
            ownerCommissionRatePercent = commRateBd,
            quantity = 1,
            hasReseller = marginTotalBd.compareTo(MoneyMath.ZERO) > 0 || deliveryMarkupBd.compareTo(MoneyMath.ZERO) > 0
        )

        val total = MoneyMath.toDouble(dist.customerGrandTotal)
        val now = System.currentTimeMillis()
        val orderNum = "MRBS-${(now % 1_000_000).toString().padStart(6, '0')}"
        val invoiceNum = "GST-${(now % 100_000).toString().padStart(5, '0')}"
        val summary = cart.joinToString(", ") { "${it.quantity}x ${it.productTitle} (${it.selectedVariant})" }
        val paymentStatus = when (paymentMethod) {
            "COD" -> "COD_PENDING"
            else -> "VERIFIED_PAID"
        }

        val order = OrderEntity(
            orderNumber = orderNum,
            itemsSummary = summary,
            subtotalInr = MoneyMath.toDouble(dist.customerSubtotal),
            gstAmountInr = gstAmount,
            totalAmountInr = total,
            paymentMethod = paymentMethod,
            paymentStatus = paymentStatus,
            orderStatus = "Confirmed",
            shippingAddress = address,
            shippingScope = shippingScope,
            gstInvoiceNumber = invoiceNum,
            sellerGstinOrEid = sellerGstinOrEid.ifBlank { "19AABCM1234F1Z5" },
            createdAtMillis = now,
            sourceType = snapSource.code,
            fulfillmentMode = snapMode.code,
            basePriceSnapshot = MoneyMath.toDouble(baseTotalBd),
            resellerMarginSnapshot = MoneyMath.toDouble(marginTotalBd),
            deliveryChargeSnapshot = MoneyMath.toDouble(dist.deliveryCharge),
            deliveryMarkupSnapshot = MoneyMath.toDouble(dist.deliveryMarkup),
            emergencyChargeSnapshot = MoneyMath.toDouble(dist.emergencyCharge),
            supplierAmount = MoneyMath.toDouble(dist.supplierAmount),
            ownerEarning = MoneyMath.toDouble(dist.ownerEarning),
            resellerEarning = MoneyMath.toDouble(dist.resellerEarning),
            deliveryPartnerEarning = MoneyMath.toDouble(dist.deliveryPartnerEarning),
            paymentReleaseStatus = PaymentReleaseStatus.CONFIRMED.code,
            deliveryVerificationStatus = DeliveryVerificationStatus.UNVERIFIED.code,
            refundEnabledSnapshot = orderRefundableSnapshot
        )
        dao.insertOrder(order)

        // Decrement product stock & stamp out-of-stock timestamp if stock hits 0
        inventoryRepository.decrementStockForOrder(cart, allProducts, now)
        // Record balanced double-entry accounting ledger entries (idempotent via unique key)
        val journalEntries = FinancialLedgerCalculator.buildOrderJournalEntries(
            order = order,
            resellerMarginTotalInr = resellerMarginTotal
        )
        dao.insertLedgerEntries(journalEntries)

        // Track resell orders as PENDING — funds unlock ONLY after delivery OTP/POD verification & return window expiry
        cart.filter { it.resellerMarginInr > 0.0 }.forEach { item ->
            val linkedResell = dao.getResellProductByProductId(item.productId)
            val totalProfit = ResellCalculator.round2(item.resellerMarginInr * item.quantity)
            val unitFinal = ResellCalculator.round2(item.unitPriceInr + item.resellerMarginInr)
            dao.insertResellOrder(
                ResellOrderEntity(
                    resellProductId = linkedResell?.id ?: 0L,
                    productId = item.productId,
                    orderNumber = orderNum,
                    productTitle = item.productTitle,
                    selectedVariant = item.selectedVariant,
                    quantity = item.quantity,
                    originalUnitPriceInr = item.unitPriceInr,
                    profitMarginInr = item.resellerMarginInr,
                    finalResellUnitPriceInr = unitFinal,
                    totalProfitInr = totalProfit,
                    paymentMethod = paymentMethod,
                    orderStatus = "Confirmed",
                    profitStatus = "PENDING",
                    customerAddress = address,
                    createdAtMillis = now,
                    settledAtMillis = null
                )
            )
        }

        if (clearCartAfterOrder) {
            dao.clearCart()
        }
        return order
    }

    suspend fun placeCustomerResellOrder(
        resellProduct: ResellProductEntity,
        product: ProductEntity,
        allProducts: List<ProductEntity>,
        variant: String,
        quantity: Int,
        address: String,
        shippingScope: String,
        paymentMethod: String,
        sellerGstinOrEid: String
    ): OrderEntity {
        val safeQty = quantity.coerceAtLeast(1)
        val syntheticItem = CartItemEntity(
            productId = product.id,
            productTitle = product.title,
            unitPriceInr = product.sellingPriceInr,
            resellerMarginInr = resellProduct.profitMarginInr,
            selectedVariant = variant,
            quantity = safeQty,
            drawableKey = product.drawableKey,
            customImageUri = product.customImageUri,
            gstRatePercent = product.gstRatePercent
        )
        return placeOrder(
            cart = listOf(syntheticItem),
            allProducts = allProducts,
            address = address,
            shippingScope = shippingScope,
            paymentMethod = paymentMethod,
            sellerGstinOrEid = sellerGstinOrEid,
            clearCartAfterOrder = false
        )
    }

    suspend fun advanceOrderStatus(order: OrderEntity, nextStatus: String) {
        val mappedRelease = when (nextStatus) {
            "Shipped", "Out for Delivery" -> PaymentReleaseStatus.SHIPPED.code
            "Delivered" -> PaymentReleaseStatus.DELIVERED.code
            "Return Requested" -> PaymentReleaseStatus.RETURN_REQUESTED.code
            "Cancelled" -> PaymentReleaseStatus.CANCELLED.code
            else -> order.paymentReleaseStatus
        }
        val now = System.currentTimeMillis()
        dao.updateOrder(
            order.copy(
                orderStatus = nextStatus,
                paymentReleaseStatus = if (order.paymentReleaseStatus == PaymentReleaseStatus.RELEASED.code) {
                    order.paymentReleaseStatus
                } else mappedRelease,
                deliveredAtMillis = if (nextStatus == "Delivered") (order.deliveredAtMillis ?: now) else order.deliveredAtMillis
            )
        )
        // Never auto-credit wallets just on status tap; keep resell orders PENDING until OTP/POD + return window pass.
        dao.getResellOrdersByOrderNumber(order.orderNumber).forEach { ro ->
            dao.updateResellOrder(ro.copy(orderStatus = nextStatus))
        }
    }

    suspend fun advanceResellOrderStatus(resellOrder: ResellOrderEntity, nextStatus: String) {
        dao.updateOrderStatusByNumber(resellOrder.orderNumber, nextStatus)
        dao.updateResellOrder(resellOrder.copy(orderStatus = nextStatus))
    }

    suspend fun assignDeliveryPartner(order: OrderEntity, partnerName: String) {
        dao.updateOrder(order.copy(deliveryPartnerName = partnerName))
    }

    suspend fun requestOrderReturn(
        order: OrderEntity,
        allProducts: List<ProductEntity>,
        globalRefundFeatureEnabled: Boolean = true
    ): Result<Unit> {
        val linked = PendingOrderDetector.findProductsReferencedByOrder(order, allProducts)
        when (val check = RefundEligibilityValidator.canRequestRefund(order, linked, globalRefundFeatureEnabled)) {
            is RefundEligibilityResult.Blocked -> return Result.failure(IllegalStateException(check.reason))
            RefundEligibilityResult.Eligible -> Unit
        }
        dao.updateOrder(
            order.copy(
                orderStatus = "Return Requested",
                paymentStatus = "REFUND_INITIATED",
                paymentReleaseStatus = PaymentReleaseStatus.RETURN_REQUESTED.code
            )
        )
        dao.insertLedgerEntries(FinancialLedgerCalculator.buildRefundReversalEntries(order))
        dao.getResellOrdersByOrderNumber(order.orderNumber).forEach { ro ->
            dao.updateResellOrder(ro.copy(orderStatus = "Return Requested", profitStatus = "CANCELLED"))
        }
        return Result.success(Unit)
    }

    suspend fun checkPendingOrdersForProduct(product: ProductEntity): PendingOrderCheckResult {
        val orders = dao.getAllOrdersList()
        val resellOrders = dao.getResellOrdersForProduct(product.id)
        return PendingOrderDetector.detectForProduct(product, orders, resellOrders)
    }

    suspend fun updateProductRefundEnabled(
        product: ProductEntity,
        enabled: Boolean,
        settings: UserSettingsState,
        globalRefundFeatureEnabled: Boolean = true,
        bearerToken: String = ""
    ): Result<ProductEntity> {
        val access = ProductRbacPolicy.canMutateProductConfig(
            isLoggedIn = settings.isLoggedIn,
            userRole = settings.userRole,
            ownerAccessEnabled = settings.showWebsiteControlFlag
        )
        val actorId = settings.userEmail.ifBlank { settings.userName }.ifBlank { "unknown" }
        val now = System.currentTimeMillis()
        if (access is ProductAccessDecision.Denied) {
            dao.insertPricingAuditLog(
                PricingAuditLogEntity(
                    productId = product.id,
                    productTitle = product.title,
                    actorRole = settings.userRole.uppercase().ifBlank { "CUSTOMER" },
                    fieldChanged = "BLOCKED_REFUND_TOGGLE",
                    oldValue = product.refundEnabled.toString(),
                    newValue = enabled.toString(),
                    outcome = "BLOCKED",
                    notes = access.reason,
                    createdAtMillis = now,
                    actorUserId = actorId
                )
            )
            return Result.failure(SecurityException(access.reason))
        }
        if (enabled && !globalRefundFeatureEnabled) {
            return Result.failure(IllegalStateException("Product Refund feature flag is disabled by remote configuration."))
        }
        val prev = product.refundEnabled
        val updated = product.copy(refundEnabled = enabled)
        dao.updateProduct(updated)
        dao.insertPricingAuditLog(
            PricingAuditLogEntity(
                productId = product.id,
                productTitle = product.title,
                actorRole = settings.userRole.uppercase().ifBlank { "OWNER" },
                fieldChanged = "refund_enabled",
                oldValue = prev.toString(),
                newValue = enabled.toString(),
                outcome = "APPLIED",
                notes = if (enabled) "Refund workflow enabled" else "Marked Non-Refundable",
                createdAtMillis = now,
                actorUserId = actorId
            )
        )
        if (settings.websiteApiBaseUrl.isNotBlank() && bearerToken.isNotBlank()) {
            val payload = ProductPolicyApiPayloadBuilder.buildRefundToggleJson(
                productId = product.id,
                productTitle = product.title,
                previousValue = prev,
                newValue = enabled,
                actorUserId = actorId,
                actorRole = settings.userRole,
                timestampMillis = now
            )
            com.example.website.WebsiteControlApiClient.pushJsonToAdminApi(
                baseUrl = settings.websiteApiBaseUrl,
                endpointPath = "/api/products/${product.id}/refund",
                bearerToken = bearerToken,
                jsonBody = payload,
                method = "PATCH"
            )
        }
        return Result.success(updated)
    }

    suspend fun updateProductSourceMode(
        product: ProductEntity,
        targetMode: ProductSourceMode,
        settings: UserSettingsState,
        resellFlagEnabled: Boolean = true,
        myProductFlagEnabled: Boolean = true,
        bearerToken: String = ""
    ): Result<ProductEntity> {
        val access = ProductRbacPolicy.canMutateProductConfig(
            isLoggedIn = settings.isLoggedIn,
            userRole = settings.userRole,
            ownerAccessEnabled = settings.showWebsiteControlFlag
        )
        val actorId = settings.userEmail.ifBlank { settings.userName }.ifBlank { "unknown" }
        val now = System.currentTimeMillis()
        val prevMode = ProductSourceMode.fromProduct(product)
        if (access is ProductAccessDecision.Denied) {
            dao.insertPricingAuditLog(
                PricingAuditLogEntity(
                    productId = product.id,
                    productTitle = product.title,
                    actorRole = settings.userRole.uppercase().ifBlank { "CUSTOMER" },
                    fieldChanged = "BLOCKED_SOURCE_MODE_EDIT",
                    oldValue = prevMode.code,
                    newValue = targetMode.code,
                    outcome = "BLOCKED",
                    notes = access.reason,
                    createdAtMillis = now,
                    actorUserId = actorId
                )
            )
            return Result.failure(SecurityException(access.reason))
        }
        val flagCheck = ProductRbacPolicy.isSourceModeAllowedByFlags(targetMode, resellFlagEnabled, myProductFlagEnabled)
        if (flagCheck is ProductAccessDecision.Denied) {
            return Result.failure(IllegalStateException(flagCheck.reason))
        }
        val updated = product.copy(
            sourceMode = targetMode.code,
            sourceType = targetMode.mappedSourceType.code,
            isActive = targetMode.mappedIsActive
        )
        dao.updateProduct(updated)
        dao.insertPricingAuditLog(
            PricingAuditLogEntity(
                productId = product.id,
                productTitle = product.title,
                actorRole = settings.userRole.uppercase().ifBlank { "OWNER" },
                fieldChanged = "source_mode",
                oldValue = prevMode.code,
                newValue = targetMode.code,
                outcome = "APPLIED",
                notes = "Mutually exclusive source mode updated. Historical orders unchanged.",
                createdAtMillis = now,
                actorUserId = actorId
            )
        )
        if (settings.websiteApiBaseUrl.isNotBlank() && bearerToken.isNotBlank()) {
            val payload = ProductPolicyApiPayloadBuilder.buildSourceModeJson(
                productId = product.id,
                productTitle = product.title,
                previousMode = prevMode,
                newMode = targetMode,
                actorUserId = actorId,
                actorRole = settings.userRole,
                timestampMillis = now
            )
            com.example.website.WebsiteControlApiClient.pushJsonToAdminApi(
                baseUrl = settings.websiteApiBaseUrl,
                endpointPath = "/api/products/${product.id}/source-mode",
                bearerToken = bearerToken,
                jsonBody = payload,
                method = "PATCH"
            )
        }
        return Result.success(updated)
    }

    suspend fun updateProductCommerceConfig(
        product: ProductEntity,
        sourceType: ProductSourceType,
        fulfillmentMode: FulfillmentMode,
        basePrice: java.math.BigDecimal,
        deliveryCharge: java.math.BigDecimal,
        emergencyCharge: java.math.BigDecimal,
        ownerCommissionRatePercent: java.math.BigDecimal,
        isActive: Boolean
    ): Result<ProductEntity> {
        val check = ProductPricingGuard.validateOwnerUpdate(
            newBasePrice = basePrice,
            newDeliveryCharge = deliveryCharge,
            newEmergencyCharge = emergencyCharge,
            newCommissionRatePercent = ownerCommissionRatePercent
        )
        if (check is PricingValidationResult.Rejected) {
            dao.insertPricingAuditLog(
                PricingAuditLogEntity(
                    productId = product.id,
                    productTitle = product.title,
                    actorRole = "OWNER",
                    fieldChanged = "COMMERCE_CONFIG",
                    oldValue = "${product.sourceType}/${product.fulfillmentMode}",
                    newValue = "${sourceType.code}/${fulfillmentMode.code}",
                    outcome = "BLOCKED",
                    notes = check.reason
                )
            )
            return Result.failure(IllegalArgumentException(check.reason))
        }
        val oldBase = ProductPricingGuard.effectiveBasePrice(product)
        val updated = product.copy(
            sourceType = sourceType.code,
            fulfillmentMode = fulfillmentMode.code,
            basePrice = MoneyMath.toDouble(basePrice),
            sellingPriceInr = MoneyMath.toDouble(basePrice),
            deliveryCharge = MoneyMath.toDouble(deliveryCharge),
            emergencyCharge = MoneyMath.toDouble(emergencyCharge),
            ownerCommissionRatePercent = MoneyMath.toDouble(ownerCommissionRatePercent),
            isActive = isActive
        )
        dao.updateProduct(updated)
        if (product.sourceType != sourceType.code) {
            dao.insertPricingAuditLog(
                PricingAuditLogEntity(
                    productId = product.id,
                    productTitle = product.title,
                    actorRole = "OWNER",
                    fieldChanged = "source_type",
                    oldValue = product.sourceType,
                    newValue = sourceType.code,
                    notes = "Historical order snapshots remain unchanged."
                )
            )
        }
        if (product.fulfillmentMode != fulfillmentMode.code) {
            dao.insertPricingAuditLog(
                PricingAuditLogEntity(
                    productId = product.id,
                    productTitle = product.title,
                    actorRole = "OWNER",
                    fieldChanged = "fulfillment_mode",
                    oldValue = product.fulfillmentMode,
                    newValue = fulfillmentMode.code
                )
            )
        }
        if (oldBase.compareTo(basePrice) != 0 ||
            MoneyMath.bd(product.deliveryCharge).compareTo(deliveryCharge) != 0 ||
            MoneyMath.bd(product.emergencyCharge).compareTo(emergencyCharge) != 0
        ) {
            dao.insertPricingAuditLog(
                PricingAuditLogEntity(
                    productId = product.id,
                    productTitle = product.title,
                    actorRole = "OWNER",
                    fieldChanged = "base_delivery_emergency",
                    oldValue = "Base ₹${oldBase.toPlainString()}, Del ₹${product.deliveryCharge}, Emg ₹${product.emergencyCharge}",
                    newValue = "Base ₹${basePrice.toPlainString()}, Del ₹${deliveryCharge.toPlainString()}, Emg ₹${emergencyCharge.toPlainString()}"
                )
            )
        }
        return Result.success(updated)
    }

    suspend fun updateResellerPricing(
        product: ProductEntity,
        attemptedBasePrice: java.math.BigDecimal,
        attemptedDeliveryCharge: java.math.BigDecimal,
        newResellerMargin: java.math.BigDecimal,
        newDeliveryMarkup: java.math.BigDecimal
    ): Result<ProductEntity> {
        val protectedBase = ProductPricingGuard.effectiveBasePrice(product)
        val protectedDelivery = MoneyMath.bd(product.deliveryCharge)
        val check = ProductPricingGuard.validateResellerUpdate(
            protectedBasePrice = protectedBase,
            attemptedBasePrice = attemptedBasePrice,
            protectedDeliveryCharge = protectedDelivery,
            attemptedDeliveryCharge = attemptedDeliveryCharge,
            newResellerMargin = newResellerMargin,
            newDeliveryMarkup = newDeliveryMarkup
        )
        if (check is PricingValidationResult.Rejected) {
            dao.insertPricingAuditLog(
                PricingAuditLogEntity(
                    productId = product.id,
                    productTitle = product.title,
                    actorRole = "RESELLER",
                    fieldChanged = "BLOCKED_PROTECTED_PRICE_EDIT",
                    oldValue = "Base ₹${protectedBase.toPlainString()}, Del ₹${protectedDelivery.toPlainString()}",
                    newValue = "Base ₹${attemptedBasePrice.toPlainString()}, Del ₹${attemptedDeliveryCharge.toPlainString()}",
                    outcome = "BLOCKED",
                    notes = check.reason
                )
            )
            return Result.failure(IllegalArgumentException(check.reason))
        }
        val updated = product.copy(
            resellerMargin = MoneyMath.toDouble(newResellerMargin),
            deliveryMarkup = MoneyMath.toDouble(newDeliveryMarkup)
        )
        dao.updateProduct(updated)
        dao.insertPricingAuditLog(
            PricingAuditLogEntity(
                productId = product.id,
                productTitle = product.title,
                actorRole = "RESELLER",
                fieldChanged = "reseller_margin_markup",
                oldValue = "Margin ₹${product.resellerMargin}, Markup ₹${product.deliveryMarkup}",
                newValue = "Margin ₹${newResellerMargin.toPlainString()}, Markup ₹${newDeliveryMarkup.toPlainString()}"
            )
        )
        return Result.success(updated)
    }

    suspend fun generateOrderDeliveryOtp(order: OrderEntity): String {
        val otp = PaymentReleasePolicy.generateSixDigitOtp()
        val otpHash = PaymentReleasePolicy.hashOtp(otp, order.orderNumber)
        dao.updateOrder(order.copy(deliveryOtpHash = otpHash))
        return otp
    }

    suspend fun verifyOrderDelivery(
        order: OrderEntity,
        otpInput: String,
        proofOfDeliveryRef: String,
        returnWindowDays: Int = 7
    ): Result<OrderEntity> {
        val now = System.currentTimeMillis()
        val cleanOtp = otpInput.trim()
        val cleanPod = proofOfDeliveryRef.trim()
        val hasValidOtp = cleanOtp.isNotEmpty() &&
            order.deliveryOtpHash.isNotBlank() &&
            PaymentReleasePolicy.hashOtp(cleanOtp, order.orderNumber) == order.deliveryOtpHash
        val hasValidPod = cleanPod.length >= 4

        if (!hasValidOtp && !hasValidPod) {
            return Result.failure(
                IllegalArgumentException("Enter the valid 6-digit Delivery OTP or a Proof-of-Delivery reference (min 4 chars).")
            )
        }
        val verifStatus = if (hasValidOtp) DeliveryVerificationStatus.OTP_VERIFIED else DeliveryVerificationStatus.POD_UPLOADED
        val windowEnd = now + (returnWindowDays.coerceAtLeast(0) * 24L * 60L * 60L * 1000L)
        val updated = order.copy(
            orderStatus = "Delivered",
            deliveryVerificationStatus = verifStatus.code,
            paymentReleaseStatus = PaymentReleaseStatus.RETURN_WINDOW.code,
            proofOfDeliveryRef = cleanPod.ifBlank { order.proofOfDeliveryRef },
            deliveredAtMillis = order.deliveredAtMillis ?: now,
            returnWindowEndAt = windowEnd
        )
        dao.updateOrder(updated)
        return Result.success(updated)
    }

    suspend fun tryReleaseOrderFunds(order: OrderEntity, nowMillis: Long = System.currentTimeMillis()): Result<OrderEntity> {
        val fresh = dao.getOrderByNumber(order.orderNumber) ?: order
        val eligibility = PaymentReleasePolicy.evaluate(fresh, nowMillis)
        if (!eligibility.eligible) {
            return Result.failure(IllegalStateException(eligibility.blockingReasons.firstOrNull() ?: "Release conditions not met."))
        }
        val releaseEntries = PaymentReleasePolicy.buildReleaseLedgerEntries(fresh, nowMillis)
        if (releaseEntries.isEmpty()) {
            return Result.failure(IllegalStateException("No releasable earnings found for this order."))
        }
        val inserted = dao.insertLedgerEntries(releaseEntries)
        val anyNew = inserted.any { it != -1L }
        val updated = fresh.copy(paymentReleaseStatus = PaymentReleaseStatus.RELEASED.code)
        dao.updateOrder(updated)
        if (anyNew) {
            val unlockAmount = MoneyMath.bd(fresh.resellerEarning)
            if (unlockAmount.compareTo(MoneyMath.ZERO) > 0) {
                preferences.addWalletCredit(MoneyMath.toDouble(unlockAmount))
            }
            dao.getResellOrdersByOrderNumber(fresh.orderNumber).forEach { ro ->
                if (ro.profitStatus == "PENDING") {
                    dao.updateResellOrder(ro.copy(orderStatus = "Delivered", profitStatus = "CREDITED", settledAtMillis = nowMillis))
                }
            }
        }
        return Result.success(updated)
    }

    suspend fun processPartialOrFullRefund(
        order: OrderEntity,
        refundAmount: java.math.BigDecimal,
        reason: String,
        includeDeliveryAdjustment: Boolean,
        settings: UserSettingsState? = null,
        globalRefundFeatureEnabled: Boolean = true
    ): Result<OrderEntity> {
        if (!globalRefundFeatureEnabled) {
            return Result.failure(
                IllegalStateException("Product Refund is currently OFF in Settings. Refund requests are disabled.")
            )
        }
        if (settings != null) {
            val access = ProductRbacPolicy.canMutateProductConfig(
                isLoggedIn = settings.isLoggedIn,
                userRole = settings.userRole,
                ownerAccessEnabled = settings.showWebsiteControlFlag
            )
            if (access is ProductAccessDecision.Denied) {
                return Result.failure(SecurityException(access.reason))
            }
        }
        if (refundAmount.compareTo(MoneyMath.ZERO) <= 0) {
            return Result.failure(IllegalArgumentException("Enter a valid refund amount greater than ₹0."))
        }
        val revEntries = RefundReversalEngine.buildReversalEntries(
            order = order,
            refundAmountInr = refundAmount,
            reason = reason.ifBlank { "Order return/refund" },
            includeDeliveryAdjustment = includeDeliveryAdjustment
        )
        dao.insertLedgerEntries(revEntries)
        val isFull = refundAmount.compareTo(MoneyMath.bd(order.totalAmountInr)) >= 0
        val updated = order.copy(
            orderStatus = if (isFull) "Returned & Refunded" else "Partial Refund",
            paymentStatus = if (isFull) "REFUNDED" else "PARTIALLY_REFUNDED",
            paymentReleaseStatus = PaymentReleaseStatus.REFUNDED.code
        )
        dao.updateOrder(updated)
        dao.getResellOrdersByOrderNumber(order.orderNumber).forEach { ro ->
            dao.updateResellOrder(ro.copy(profitStatus = "CANCELLED"))
        }
        return Result.success(updated)
    }

    suspend fun reconcileCodCash(
        order: OrderEntity,
        collectedAmount: java.math.BigDecimal
    ): Result<OrderEntity> {
        if (collectedAmount.compareTo(MoneyMath.ZERO) < 0) {
            return Result.failure(IllegalArgumentException("Collected cash cannot be negative."))
        }
        val expected = MoneyMath.bd(order.totalAmountInr)
        val variance = collectedAmount.subtract(expected).abs()
        val matched = variance.compareTo(java.math.BigDecimal("0.01")) <= 0
        val updated = order.copy(
            cashCollectedInr = MoneyMath.toDouble(collectedAmount),
            cashReconciled = matched,
            paymentStatus = if (matched) "VERIFIED_PAID" else "COD_MISMATCH"
        )
        dao.updateOrder(updated)
        val now = System.currentTimeMillis()
        val refId = "CODREC-${order.orderNumber}"
        dao.insertLedgerEntries(
            listOf(
                WalletLedgerEntryEntity(
                    idempotencyKey = "COD_REC_DEBIT_${order.orderNumber}_${now % 10000}",
                    accountType = "COD_CASH_CLEARING",
                    entryType = "DEBIT",
                    amountInr = MoneyMath.toDouble(collectedAmount),
                    referenceOrderNumber = order.orderNumber,
                    description = if (matched) "COD cash matched for ${order.orderNumber}" else "COD mismatch (Collected ₹${collectedAmount.toPlainString()} vs Expected ₹${expected.toPlainString()})",
                    createdAtMillis = now,
                    transactionId = "TX-${java.util.UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = order.deliveryPartnerName.ifBlank { "PARTNER" },
                    beneficiaryType = BeneficiaryType.DELIVERY_PARTNER.code,
                    transactionType = LedgerTransactionType.CASH_RECONCILIATION_ADJUSTMENT.code,
                    status = "POSTED",
                    referenceId = refId,
                    relatedPartyInfo = "Expected ₹${expected.toPlainString()}"
                ),
                WalletLedgerEntryEntity(
                    idempotencyKey = "COD_REC_CREDIT_${order.orderNumber}_${now % 10000}",
                    accountType = "COD_RECEIVABLE",
                    entryType = "CREDIT",
                    amountInr = MoneyMath.toDouble(collectedAmount),
                    referenceOrderNumber = order.orderNumber,
                    description = "COD receivable settlement entry for ${order.orderNumber}",
                    createdAtMillis = now,
                    transactionId = "TX-${java.util.UUID.randomUUID().toString().take(8).uppercase()}",
                    beneficiaryId = "PLATFORM",
                    beneficiaryType = BeneficiaryType.PLATFORM.code,
                    transactionType = LedgerTransactionType.CASH_RECONCILIATION_ADJUSTMENT.code,
                    status = "POSTED",
                    referenceId = refId,
                    relatedPartyInfo = "Order ${order.orderNumber}"
                )
            )
        )
        return Result.success(updated)
    }

    suspend fun recordUpdateAudit(record: AppUpdateRecordEntity) {
        dao.insertUpdateRecord(record)
    }

    suspend fun addReview(product: ProductEntity, reviewer: String, rating: Int, comment: String, photoUri: String?) {
        dao.insertReview(
            ReviewEntity(
                productId = product.id,
                reviewerName = reviewer,
                rating = rating,
                comment = comment,
                photoUri = photoUri
            )
        )
        val newCount = product.reviewCount + 1
        val newAvg = ((product.rating * product.reviewCount) + rating) / newCount
        dao.updateProduct(product.copy(rating = newAvg, reviewCount = newCount))
    }

    suspend fun saveSupplierProfile(profile: SupplierProfileEntity) = dao.upsertSupplierProfile(profile)

    suspend fun addDeliveryPartner(partner: DeliveryPartnerEntity) = dao.insertDeliveryPartner(partner)
    suspend fun updateDeliveryPartner(partner: DeliveryPartnerEntity) = dao.updateDeliveryPartner(partner)
    suspend fun togglePartnerAvailability(partner: DeliveryPartnerEntity) =
        dao.updateDeliveryPartner(partner.copy(isAvailable = !partner.isAvailable))

    suspend fun toggleShopFollow(shop: FollowedShopEntity) {
        val nextFollowed = !shop.isFollowed
        val nextCount = if (nextFollowed) shop.followersCount + 1 else (shop.followersCount - 1).coerceAtLeast(0)
        dao.updateShop(shop.copy(isFollowed = nextFollowed, followersCount = nextCount))
    }

    suspend fun sendInquiry(name: String, message: String, channel: String) {
        dao.insertInquiry(
            InquiryMessageEntity(
                customerName = name,
                message = message,
                channel = channel
            )
        )
    }

    suspend fun replyToInquiry(inquiry: InquiryMessageEntity, reply: String) {
        dao.updateInquiry(inquiry.copy(reply = reply))
    }

    suspend fun withdrawFromWallet(amount: Double, destination: String): Result<String> {
        if (amount <= 0.0) {
            return Result.failure(IllegalArgumentException("Enter a valid withdrawal amount."))
        }
        val deducted = preferences.withdrawWalletBalance(amount)
        if (!deducted) {
            return Result.failure(IllegalStateException("Insufficient wallet balance for withdrawal."))
        }
        val now = System.currentTimeMillis()
        val refId = "WD-${(now % 1_000_000).toString().padStart(6, '0')}"
        val entries = FinancialLedgerCalculator.buildWithdrawalEntries(
            amountInr = amount,
            destination = destination,
            referenceId = refId,
            nowMillis = now
        )
        dao.insertLedgerEntries(entries)
        return Result.success(refId)
    }

    suspend fun insertMediaAsset(asset: MediaAssetEntity): Long = dao.insertMediaAsset(asset)
    suspend fun updateMediaAsset(asset: MediaAssetEntity) = dao.updateMediaAsset(asset)
    suspend fun deleteMediaAsset(id: Long) = dao.deleteMediaAssetById(id)
    suspend fun linkMediaAssetsToProduct(ids: List<Long>, productId: Long, isPublicPublished: Boolean = true) {
        if (ids.isNotEmpty()) {
            if (isPublicPublished) {
                dao.linkMediaAssetsToProduct(ids, productId)
            } else {
                dao.linkDraftMediaToProduct(ids, productId)
            }
        }
    }
    suspend fun publishMediaAssets(ids: List<Long>) {
        if (ids.isNotEmpty()) dao.publishMediaAssets(ids)
    }

    suspend fun insertSystemHealthLog(log: SystemHealthLogEntity): Long {
        val id = dao.insertSystemHealthLog(log)
        dao.trimOldHealthLogs()
        return id
    }

    suspend fun updateSystemHealthLog(log: SystemHealthLogEntity) = dao.updateSystemHealthLog(log)

    suspend fun saveConfigCheckpoint(
        summary: String,
        commandText: String,
        configJson: String,
        verifiedPassed: Boolean
    ): ConfigCheckpointEntity {
        val nextVersion = dao.getMaxCheckpointVersion() + 1
        dao.clearActiveCheckpoints()
        val entity = ConfigCheckpointEntity(
            versionNumber = nextVersion,
            summary = summary,
            commandText = commandText,
            configJson = configJson,
            verifiedPassed = verifiedPassed,
            isActive = true
        )
        val id = dao.insertConfigCheckpoint(entity)
        preferences.setRuntimeConfigJson(configJson)
        return entity.copy(id = id)
    }

    suspend fun restoreCheckpoint(checkpoint: ConfigCheckpointEntity) {
        dao.clearActiveCheckpoints()
        dao.markCheckpointActive(checkpoint.id)
        preferences.setRuntimeConfigJson(checkpoint.configJson)
    }

    suspend fun getActiveCheckpoint(): ConfigCheckpointEntity? = dao.getActiveConfigCheckpoint()

    suspend fun saveResellerBankDetails(
        input: ResellerBankFormInput,
        existingCreatedAtMillis: Long? = null
    ): Result<ResellerBankDetailsEntity> {
        val validation = ResellerBankValidator.validateAll(input)
        if (validation is ResellerBankValidationResult.Invalid) {
            return Result.failure(
                IllegalArgumentException(validation.errors.firstErrorMessage() ?: "Please correct all required fields.")
            )
        }
        val valid = (validation as ResellerBankValidationResult.Valid).details
        val encryptedAcc = com.example.website.SecureTokenStore.encrypt(valid.accountNumber)
        val encryptedUpi = com.example.website.SecureTokenStore.encrypt(valid.upiId)
        if (encryptedAcc.isBlank() || encryptedUpi.isBlank()) {
            return Result.failure(
                IllegalStateException("Unable to encrypt bank details securely on this device.")
            )
        }
        val now = System.currentTimeMillis()
        val entity = ResellerBankDetailsEntity(
            id = 1,
            accountHolderName = valid.accountHolderName,
            ifscCode = valid.ifscCode,
            encryptedAccountNumber = encryptedAcc,
            accountNumberLast4 = valid.accountNumberLast4,
            encryptedUpiId = encryptedUpi,
            upiIdDisplay = valid.upiId,
            verificationStatus = "SAVED",
            createdAtMillis = existingCreatedAtMillis ?: now,
            updatedAtMillis = now
        )
        dao.upsertResellerBankDetails(entity)
        // Store only the masked last 4 digits in preferences — never plaintext full account number.
        preferences.updateBankUpi(
            holder = valid.accountHolderName,
            accLast4 = valid.accountNumberLast4,
            ifsc = valid.ifscCode,
            upiId = valid.upiId
        )
        return Result.success(entity)
    }

    suspend fun initiateDirectPayout(
        settingsState: UserSettingsState,
        bankDetails: ResellerBankDetailsEntity?,
        amountInr: Double,
        method: PayoutMethod,
        apiBaseUrl: String,
        bearerToken: String
    ): Result<DirectPayoutTransactionEntity> {
        val hasSavedBank = bankDetails != null &&
            bankDetails.encryptedAccountNumber.isNotBlank() &&
            bankDetails.ifscCode.isNotBlank()
        val hasSavedUpi = bankDetails != null &&
            (bankDetails.encryptedUpiId.isNotBlank() || bankDetails.upiIdDisplay.isNotBlank())

        val validation = DirectPayoutAccessPolicy.validateTransferRequest(
            DirectPayoutRequestInput(
                isLoggedIn = settingsState.isLoggedIn,
                userRole = settingsState.userRole,
                amountInr = amountInr,
                availableWalletBalanceInr = settingsState.walletBalanceInr,
                method = method,
                hasSavedBankAccount = hasSavedBank,
                hasSavedUpiId = hasSavedUpi
            )
        )
        if (validation is DirectPayoutValidationResult.Invalid) {
            return Result.failure(IllegalArgumentException(validation.reason))
        }
        val valid = validation as DirectPayoutValidationResult.Valid
        val safeDetails = bankDetails
            ?: return Result.failure(IllegalStateException("Save your Bank Account or UPI ID first."))

        val decryptedAccount = if (method == PayoutMethod.BANK_TRANSFER) {
            com.example.website.SecureTokenStore.decrypt(safeDetails.encryptedAccountNumber)
        } else {
            ""
        }
        val decryptedUpi = if (method == PayoutMethod.UPI) {
            com.example.website.SecureTokenStore.decrypt(safeDetails.encryptedUpiId)
                .ifBlank { safeDetails.upiIdDisplay }
        } else {
            ""
        }
        if (method == PayoutMethod.BANK_TRANSFER && decryptedAccount.isBlank()) {
            return Result.failure(
                IllegalStateException("Unable to decrypt saved Bank Account. Please re-save your bank details.")
            )
        }
        if (method == PayoutMethod.UPI && decryptedUpi.isBlank()) {
            return Result.failure(
                IllegalStateException("Unable to read saved UPI ID. Please re-save your payment details.")
            )
        }

        val now = System.currentTimeMillis()
        val dateTag = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date(now))
        val suffix = java.util.UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        val transactionId = "DFT-$dateTag-$suffix"
        val idempotencyKey = java.util.UUID.randomUUID().toString()
        val destinationMasked = if (method == PayoutMethod.BANK_TRANSFER) {
            "${ResellerBankValidator.maskAccountNumber(safeDetails.accountNumberLast4)} (${safeDetails.ifscCode})"
        } else {
            safeDetails.upiIdDisplay
        }

        val apiResult = DirectPayoutApiClient.initiateDirectPayout(
            baseUrl = apiBaseUrl,
            bearerToken = bearerToken,
            payload = DirectPayoutApiPayload(
                transactionId = transactionId,
                idempotencyKey = idempotencyKey,
                userRole = valid.normalizedRole,
                amountInr = valid.roundedAmountInr,
                method = method,
                accountHolderName = safeDetails.accountHolderName,
                accountNumber = decryptedAccount,
                ifscCode = safeDetails.ifscCode,
                upiId = decryptedUpi
            )
        )

        val walletAction = DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(
            previousStatus = null,
            newStatus = apiResult.status
        )
        var finalStatus = apiResult.status
        var failureReason = if (apiResult.status == PayoutStatus.FAILED) apiResult.message else ""
        var deducted = false

        if (walletAction == WalletMutationAction.DEDUCT) {
            val didDeduct = preferences.withdrawWalletBalance(valid.roundedAmountInr)
            if (didDeduct) {
                deducted = true
                dao.insertLedgerEntries(
                    FinancialLedgerCalculator.buildDirectPayoutEntries(
                        amountInr = valid.roundedAmountInr,
                        paymentMethod = method.code,
                        destinationMasked = destinationMasked,
                        transactionId = transactionId,
                        userRole = valid.normalizedRole,
                        nowMillis = now
                    )
                )
            } else {
                // Concurrent balance change prevented safe deduction — never leave unbacked debit.
                finalStatus = PayoutStatus.FAILED
                failureReason = "Insufficient available wallet balance at confirmation time."
            }
        }

        val record = DirectPayoutTransactionEntity(
            transactionId = transactionId,
            providerReferenceId = apiResult.providerReferenceId,
            idempotencyKey = idempotencyKey,
            userRole = valid.normalizedRole,
            amountInr = valid.roundedAmountInr,
            paymentMethod = method.code,
            destinationMasked = destinationMasked,
            status = finalStatus.code,
            failureReason = failureReason,
            walletDeducted = deducted,
            walletRefunded = false,
            createdAtMillis = now,
            updatedAtMillis = System.currentTimeMillis()
        )
        val insertedId = dao.insertDirectPayout(record)
        return Result.success(record.copy(id = insertedId))
    }

    suspend fun refreshDirectPayoutStatus(
        transactionId: String,
        apiBaseUrl: String,
        bearerToken: String
    ): Result<DirectPayoutTransactionEntity> {
        val existing = dao.getDirectPayoutByTransactionId(transactionId)
            ?: return Result.failure(IllegalArgumentException("Transaction not found."))
        val prevStatus = PayoutStatus.fromCode(existing.status)
        if (prevStatus != PayoutStatus.PENDING) {
            return Result.success(existing)
        }
        val apiResult = DirectPayoutApiClient.fetchPayoutStatus(apiBaseUrl, bearerToken, transactionId)
        val nextStatus = apiResult.status
        val action = DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(prevStatus, nextStatus)

        var refunded = existing.walletRefunded
        if (action == WalletMutationAction.REFUND_REVERSAL && existing.walletDeducted && !existing.walletRefunded) {
            preferences.addWalletCredit(existing.amountInr)
            dao.insertLedgerEntries(
                FinancialLedgerCalculator.buildDirectPayoutReversalEntries(
                    amountInr = existing.amountInr,
                    paymentMethod = existing.paymentMethod,
                    destinationMasked = existing.destinationMasked,
                    transactionId = existing.transactionId,
                    userRole = existing.userRole
                )
            )
            refunded = true
        }
        val updated = existing.copy(
            status = nextStatus.code,
            providerReferenceId = apiResult.providerReferenceId.ifBlank { existing.providerReferenceId },
            failureReason = if (nextStatus == PayoutStatus.FAILED) apiResult.message else existing.failureReason,
            walletRefunded = refunded,
            updatedAtMillis = System.currentTimeMillis()
        )
        dao.updateDirectPayout(updated)
        return Result.success(updated)
    }

    suspend fun deleteAllPersonalData() {
        dao.clearCart()
        dao.clearOrders()
        dao.clearReviews()
        dao.clearSupplierProfile()
        dao.clearDeliveryPartners()
        dao.clearInquiries()
        dao.clearWalletLedger()
        dao.clearUpdateHistory()
        dao.clearMediaAssets()
        dao.clearResellProducts()
        dao.clearResellOrders()
        dao.clearResellerBankDetails()
        dao.clearDirectPayoutTransactions()
        dao.resetProductActivity()
        dao.resetFollowedShops()
        preferences.clearAllPersonalAccountData()
    }
}
