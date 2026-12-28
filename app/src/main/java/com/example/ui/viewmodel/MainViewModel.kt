package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.*
import com.example.data.repository.FinancialLedgerCalculator
import com.example.data.repository.InventoryRepository
import com.example.data.repository.ResellCalculator
import com.example.data.repository.ResellDashboardSummary
import com.example.data.repository.SubhomRepository
import com.example.media.CopiedMediaInfo
import com.example.media.MediaKind
import com.example.media.MediaStorageHelper
import com.example.media.UploadStatus
import com.example.media.VisualProductMatcher
import com.example.media.VisualSearchResponse
import com.example.ai.AdminAiRepository
import com.example.system.AdminCommandController
import com.example.system.ConfigValidationResult
import com.example.system.RuntimeAppConfig
import com.example.system.RuntimeConfigValidator
import com.example.system.SelfHealingEngine
import com.example.system.SystemVerificationReport
import com.example.update.*
import com.example.util.AppHealthMonitor
import com.example.util.DeviceActions
import com.example.util.HealthSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface CameraSearchState {
    data object Idle : CameraSearchState
    data class Analyzing(val imageUri: Uri) : CameraSearchState
    data class Results(val imageUri: Uri, val response: VisualSearchResponse) : CameraSearchState
}

enum class SortOption(val label: String) {
    NEWEST("Newest"),
    POPULAR("Popular"),
    PRICE_LOW("Price: Low to High"),
    PRICE_HIGH("Price: High to Low")
}

data class RefundSettingUiState(
    val isSaving: Boolean = false,
    val lastSuccessMessage: String? = null,
    val lastErrorMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = SubhomDatabase.getInstance(application)
    private val prefs = AppPreferences(application)
    private val inventoryRepo = InventoryRepository(db.productDao())
    private val repo = SubhomRepository(db.subhomDao(), prefs, inventoryRepo)
    private val splitConfigStore = com.example.gstsplit.SplitTaxConfigStore(application)
    val splitTaxRepo = com.example.gstsplit.SplitProfileAndTaxRepository(db.splitDao(), splitConfigStore)
    private val updateManager = AppUpdateManager(application)
    private var downloadJob: Job? = null

    val settings: StateFlow<UserSettingsState> = repo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettingsState())

    val runtimeConfig: StateFlow<RuntimeAppConfig> = settings
        .map { RuntimeAppConfig.fromJson(it.runtimeConfigJson) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RuntimeAppConfig())

    val systemHealthLogs: StateFlow<List<SystemHealthLogEntity>> = repo.systemHealthLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val configCheckpoints: StateFlow<List<ConfigCheckpointEntity>> = repo.configCheckpoints
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allProducts: StateFlow<List<ProductEntity>> = repo.products
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val draftProducts: StateFlow<List<ProductEntity>> = allProducts
        .map { list -> list.filter { !it.isPublicPublished } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lowStockProducts: StateFlow<List<ProductEntity>> = repo.lowStockProducts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cartItems: StateFlow<List<CartItemEntity>> = repo.cartItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val orders: StateFlow<List<OrderEntity>> = repo.orders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val supplierProfile: StateFlow<SupplierProfileEntity?> = repo.supplierProfile
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val deliveryPartners: StateFlow<List<DeliveryPartnerEntity>> = repo.deliveryPartners
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val followedShops: StateFlow<List<FollowedShopEntity>> = repo.followedShops
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val inquiries: StateFlow<List<InquiryMessageEntity>> = repo.inquiries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ledgerEntries: StateFlow<List<WalletLedgerEntryEntity>> = repo.ledgerEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val updateHistory: StateFlow<List<AppUpdateRecordEntity>> = repo.updateHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mediaAssets: StateFlow<List<MediaAssetEntity>> = repo.mediaAssets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val publicMediaAssets: StateFlow<List<MediaAssetEntity>> = repo.publicMediaAssets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val resellProducts: StateFlow<List<ResellProductEntity>> = repo.resellProducts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val resellOrders: StateFlow<List<ResellOrderEntity>> = repo.resellOrders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val resellerBankDetails: StateFlow<ResellerBankDetailsEntity?> = repo.resellerBankDetails
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val directPayoutTransactions: StateFlow<List<DirectPayoutTransactionEntity>> = repo.directPayoutTransactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val canUseDirectPayout: StateFlow<Boolean> = settings
        .map { com.example.data.repository.DirectPayoutAccessPolicy.canUseDirectPayout(it.isLoggedIn, it.userRole) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val pricingAuditLogs: StateFlow<List<PricingAuditLogEntity>> = repo.pricingAuditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val threePartyWalletSummary: StateFlow<com.example.data.repository.ThreePartyWalletSummary> = combine(
        ledgerEntries,
        orders
    ) { entries, orderList ->
        com.example.data.repository.LedgerWalletCalculator.computeBalances(entries, orderList)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.example.data.repository.ThreePartyWalletSummary(
            ownerWalletBalance = com.example.data.repository.MoneyMath.ZERO,
            resellerWalletBalance = com.example.data.repository.MoneyMath.ZERO,
            deliveryPartnerWalletBalance = com.example.data.repository.MoneyMath.ZERO,
            supplierPayableBalance = com.example.data.repository.MoneyMath.ZERO,
            heldUnreleasedTotal = com.example.data.repository.MoneyMath.ZERO
        )
    )

    val codReconciliationRows: StateFlow<List<com.example.data.repository.CodReconciliationRow>> = orders
        .map { com.example.data.repository.LedgerWalletCalculator.buildCodReconciliation(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _cacheV2Status = MutableStateFlow(com.example.system.CacheVersionManager.readStatus(application))
    val cacheV2Status: StateFlow<com.example.system.CacheVersionManager.CacheStatus> = _cacheV2Status.asStateFlow()

    private val _remoteConfigSyncState = MutableStateFlow<com.example.system.RemoteConfigSyncState>(
        com.example.system.RemoteConfigSyncState.Idle
    )
    val remoteConfigSyncState: StateFlow<com.example.system.RemoteConfigSyncState> = _remoteConfigSyncState.asStateFlow()

    val resellDashboardSummary: StateFlow<ResellDashboardSummary> = combine(
        resellProducts,
        resellOrders,
        settings
    ) { products, ordersList, currentSettings ->
        ResellCalculator.computeDashboardSummary(
            resellProducts = products,
            resellOrders = ordersList,
            walletBalanceInr = currentSettings.walletBalanceInr
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        ResellDashboardSummary(0, 0, 0, 0, 0.0, 0.0, 0.0)
    )

    private val uploadJobs = mutableMapOf<Long, Job>()

    private val _cameraSearchState = MutableStateFlow<CameraSearchState>(CameraSearchState.Idle)
    val cameraSearchState: StateFlow<CameraSearchState> = _cameraSearchState.asStateFlow()

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _manualBuildStatus = MutableStateFlow(
        ManualBuildStatus(
            stage = ManualBuildStage.PENDING_APPROVAL,
            pendingChangesSummary = listOf(
                "Manual update & download control (auto-updates disabled)",
                "Manual build confirmation workflow with explicit approval",
                "Product Refund Settings persistence feedback & refund action guards"
            ),
            statusMessage = "Pending administrator approval. No build, download, or deployment runs automatically."
        )
    )
    val manualBuildStatus: StateFlow<ManualBuildStatus> = _manualBuildStatus.asStateFlow()

    private val _refundSettingUiState = MutableStateFlow(RefundSettingUiState())
    val refundSettingUiState: StateFlow<RefundSettingUiState> = _refundSettingUiState.asStateFlow()

    private var manualBuildJob: Job? = null

    val healthSnapshot: StateFlow<HealthSnapshot> = AppHealthMonitor.snapshot

    private val _verificationReport = MutableStateFlow<SystemVerificationReport?>(null)
    val verificationReport: StateFlow<SystemVerificationReport?> = _verificationReport.asStateFlow()

    val builderState: StateFlow<com.example.builder.AutoBuilderState> =
        com.example.builder.AutoBuilderHub.state

    val adminController = AdminCommandController(
        app = application,
        scope = viewModelScope,
        repo = repo,
        prefs = prefs,
        aiRepo = AdminAiRepository(),
        onToast = { emitToast(it) },
        onRunVerification = { reason -> runFullVerificationAndSelfHeal(reason) },
        onAutoTriggerBuilders = { triggerSource, summary, triggerWebsite, triggerApp ->
            if (triggerWebsite && triggerApp) {
                executeUpdateVersionBuilders(triggerSource = triggerSource, summary = summary)
            } else if (triggerWebsite) {
                triggerWebsiteBuilderSync(triggerSource = triggerSource, summary = summary)
            } else if (triggerApp) {
                triggerApplicationBuilder(triggerSource = triggerSource, summary = summary)
            }
        }
    )

    private val safeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        val msg = throwable.message ?: throwable::class.java.simpleName
        AppHealthMonitor.recordRecovered(
            source = "ViewModel",
            issue = msg,
            recoveryAction = "Isolated coroutine error and preserved app state"
        )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repo.insertSystemHealthLog(
                    SystemHealthLogEntity(
                        severity = "WARNING",
                        category = "RUNTIME",
                        source = "ViewModelWatchdog",
                        issue = msg,
                        rootCause = throwable::class.java.name,
                        repairAction = "Isolated coroutine failure without disrupting UI",
                        verificationStatus = "VERIFIED"
                    )
                )
            } catch (_: Throwable) {
            }
        }
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.NEWEST)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    private val _inStockOnly = MutableStateFlow(false)
    val inStockOnly: StateFlow<Boolean> = _inStockOnly.asStateFlow()

    private val _internationalOnly = MutableStateFlow(false)
    val internationalOnly: StateFlow<Boolean> = _internationalOnly.asStateFlow()

    private val _shareDialogProduct = MutableStateFlow<ProductEntity?>(null)
    val shareDialogProduct: StateFlow<ProductEntity?> = _shareDialogProduct.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    val filteredProducts: StateFlow<List<ProductEntity>> = combine(
        allProducts,
        _searchQuery,
        _selectedCategory,
        _sortOption,
        _inStockOnly,
        _internationalOnly
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val products = values[0] as List<ProductEntity>
        val query = (values[1] as String).trim()
        val category = values[2] as String
        val sort = values[3] as SortOption
        val inStock = values[4] as Boolean
        val intl = values[5] as Boolean

        products.filter { p ->
            p.isPublicPublished &&
                (query.isEmpty() ||
                    p.title.contains(query, ignoreCase = true) ||
                    p.category.contains(query, ignoreCase = true) ||
                    p.supplierName.contains(query, ignoreCase = true)) &&
                (category == "All" || p.category.equals(category, ignoreCase = true)) &&
                (!inStock || p.stockQty > 0) &&
                (!intl || p.isInternationalShipping)
        }.let { list ->
            when (sort) {
                SortOption.NEWEST -> list.sortedByDescending { it.createdAtMillis }
                SortOption.POPULAR -> list.sortedByDescending { it.reviewCount }
                SortOption.PRICE_LOW -> list.sortedBy { it.sellingPriceInr }
                SortOption.PRICE_HIGH -> list.sortedByDescending { it.sellingPriceInr }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch(safeExceptionHandler) {
            _cacheV2Status.value = com.example.system.CacheVersionManager.syncAndMigrate(
                getApplication(),
                BuildConfig.VERSION_CODE
            )
            SubhomDatabase.seedInitialCatalog(db.subhomDao())
            val purged = repo.purgeExpiredOutOfStock()
            if (purged > 0) {
                emitToast("$purged expired out-of-stock item(s) removed after 48 hours")
            }
            val currentSettings = prefs.settingsFlow.first()
            if (repo.getActiveCheckpoint() == null) {
                repo.saveConfigCheckpoint(
                    summary = "Baseline SUBHOM ( M R B ) MARKET Design",
                    commandText = "Initial factory setup",
                    configJson = currentSettings.runtimeConfigJson.ifBlank { RuntimeAppConfig().toJson() },
                    verifiedPassed = true
                )
            }
            runFullVerificationAndSelfHeal("Startup Watchdog")
            // Automatic update checks/downloads are disabled; updates run strictly via manual admin action.
            syncRemoteConfig(manual = false)

            // Continuous background monitoring & self-healing watchdog loop
            while (true) {
                delay(45_000L)
                val latest = prefs.settingsFlow.first()
                if (latest.autoHealEnabled) {
                    runFullVerificationAndSelfHeal("Continuous Watchdog", recordCleanLog = false)
                }
            }
        }
    }

    fun emitToast(message: String) {
        _toastEvents.tryEmit(message)
    }

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun setCategory(cat: String) { _selectedCategory.value = cat }
    fun setSortOption(opt: SortOption) { _sortOption.value = opt }
    fun setInStockOnly(enabled: Boolean) { _inStockOnly.value = enabled }
    fun setInternationalOnly(enabled: Boolean) { _internationalOnly.value = enabled }

    fun observeProduct(id: Long): Flow<ProductEntity?> = repo.observeProduct(id)
    fun observeResellProduct(productId: Long): Flow<ResellProductEntity?> = repo.observeResellProduct(productId)
    fun observeReviews(productId: Long): Flow<List<ReviewEntity>> = repo.observeReviews(productId)

    fun saveResellProduct(
        product: ProductEntity,
        profitMarginInr: Double,
        onSaved: (ResellProductEntity) -> Unit = {}
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            val saved = repo.saveOrUpdateResellProduct(
                product = product,
                profitMarginInr = profitMarginInr,
                businessWebsite = settings.value.businessWebsite
            )
            emitToast("Resell price ₹${saved.finalResellPriceInr.toInt()} published (+₹${saved.profitMarginInr.toInt()} margin)")
            onSaved(saved)
        }
    }

    fun updateResellMargin(resellProduct: ResellProductEntity, newMarginInr: Double) {
        viewModelScope.launch(safeExceptionHandler) {
            val updated = repo.updateResellMargin(resellProduct, newMarginInr)
            emitToast("Margin updated: ₹${updated.profitMarginInr.toInt()} • Final Price ₹${updated.finalResellPriceInr.toInt()}")
        }
    }

    fun toggleResellPublished(resellProduct: ResellProductEntity) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.toggleResellPublished(resellProduct)
            emitToast(if (!resellProduct.isPublished) "Resell listing active" else "Resell listing paused")
        }
    }

    fun addResellItemToCart(product: ProductEntity, resellProduct: ResellProductEntity, variant: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.addResellProductToCart(product, resellProduct, variant)
            emitToast("Added resold item at ₹${resellProduct.finalResellPriceInr.toInt()} to Cart")
        }
    }

    fun placeCustomerResellOrder(
        resellProduct: ResellProductEntity,
        variant: String,
        quantity: Int,
        address: String,
        shippingScope: String,
        paymentMethod: String
    ) {
        val product = allProducts.value.find { it.id == resellProduct.productId } ?: return
        if (product.stockQty < quantity) {
            emitToast("Only ${product.stockQty} unit(s) available in stock")
            return
        }
        val currentSettings = settings.value
        val supplier = supplierProfile.value
        val gstOrEid = when {
            supplier?.hasGst == true && supplier.gstin.isNotBlank() -> supplier.gstin
            supplier?.enrolmentId?.isNotBlank() == true -> "EID: ${supplier.enrolmentId}"
            else -> "19AABCM1234F1Z5"
        }
        viewModelScope.launch(safeExceptionHandler) {
            val order = repo.placeCustomerResellOrder(
                resellProduct = resellProduct,
                product = product,
                allProducts = allProducts.value,
                variant = variant,
                quantity = quantity,
                address = address,
                shippingScope = shippingScope,
                paymentMethod = paymentMethod,
                sellerGstinOrEid = gstOrEid
            )
            recordOrderInSplitTablesIfEnabled(
                order = order,
                gstRatePercent = product.gstRatePercent,
                isResellerOrder = true
            )
            val earnedProfit = ResellCalculator.round2(resellProduct.profitMarginInr * quantity)
            if (paymentMethod == "UPI" && currentSettings.upiSoundEnabled) {
                DeviceActions.playVerifiedPaymentChime(isUpi = true, tonePreset = currentSettings.soundTone)
            } else if (paymentMethod == "COD" && currentSettings.codSoundEnabled) {
                DeviceActions.playVerifiedPaymentChime(isUpi = false, tonePreset = currentSettings.soundTone)
            }
            val profitNote = if (paymentMethod == "UPI") {
                "₹${earnedProfit.toInt()} profit credited to your Resell Balance!"
            } else {
                "₹${earnedProfit.toInt()} profit will credit upon COD delivery."
            }
            if (currentSettings.orderConfirmNotif) {
                DeviceActions.showLocalNotification(
                    getApplication(),
                    "Resell Order ${order.orderNumber}",
                    "${quantity}x ${product.title} • $profitNote"
                )
            }
            emitToast("Resell order ${order.orderNumber} placed! $profitNote")
        }
    }

    fun advanceResellOrderStatus(resellOrder: ResellOrderEntity, nextStatus: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.advanceResellOrderStatus(resellOrder, nextStatus)
            if (nextStatus == "Delivered" && resellOrder.profitStatus == "PENDING") {
                emitToast("Delivered! ₹${resellOrder.totalProfitInr.toInt()} profit credited to your Available Profit Balance.")
            } else {
                emitToast("Resell order updated to $nextStatus")
            }
        }
    }

    fun toggleWishlist(product: ProductEntity) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.toggleWishlist(product)
            emitToast(if (!product.isWishlisted) "Added to Wishlist" else "Removed from Wishlist")
        }
    }

    fun markViewed(product: ProductEntity) {
        viewModelScope.launch(safeExceptionHandler) { repo.markProductViewed(product) }
    }

    fun shareProduct(product: ProductEntity) {
        _shareDialogProduct.value = product
        viewModelScope.launch(safeExceptionHandler) {
            repo.markProductShared(product)
        }
    }

    fun recordProductShare(product: ProductEntity) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.markProductShared(product)
            emitToast("Shared ${product.title}")
        }
    }

    fun dismissShareDialog() {
        _shareDialogProduct.value = null
    }

    fun addToCart(product: ProductEntity, variant: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.addToCart(product, variant)
                .onSuccess {
                    emitToast("Added ${product.title} to Cart")
                }
                .onFailure { err ->
                    emitToast(err.message ?: "This product is currently unavailable for purchase.")
                }
        }
    }

    fun updateCartQty(item: CartItemEntity, delta: Int) {
        viewModelScope.launch(safeExceptionHandler) { repo.updateCartQty(item, delta) }
    }

    fun placeOrder(address: String, shippingScope: String, paymentMethod: String) {
        val currentCart = cartItems.value
        if (currentCart.isEmpty()) return
        val currentSettings = settings.value
        val supplier = supplierProfile.value
        val gstOrEid = when {
            supplier?.hasGst == true && supplier.gstin.isNotBlank() -> supplier.gstin
            supplier?.enrolmentId?.isNotBlank() == true -> "EID: ${supplier.enrolmentId}"
            else -> "19AABCM1234F1Z5"
        }

        viewModelScope.launch(safeExceptionHandler) {
            val order = repo.placeOrder(
                cart = currentCart,
                allProducts = allProducts.value,
                address = address,
                shippingScope = shippingScope,
                paymentMethod = paymentMethod,
                sellerGstinOrEid = gstOrEid
            )
            val avgGstRate = currentCart.firstOrNull()?.gstRatePercent ?: 12
            val isResell = currentCart.any { it.resellerMarginInr > 0.0 }
            recordOrderInSplitTablesIfEnabled(
                order = order,
                gstRatePercent = avgGstRate,
                isResellerOrder = isResell
            )
            val hideBills = com.example.gstsplit.SplitAccessGuard.shouldHideBillsForCaller(
                role = currentSplitRole(),
                config = splitTaxConfig.value
            )
            val isUpiOrOnline = paymentMethod == "UPI"
            if (isUpiOrOnline && currentSettings.upiSoundEnabled) {
                DeviceActions.playVerifiedPaymentChime(isUpi = true, tonePreset = currentSettings.soundTone)
            } else if (paymentMethod == "COD" && currentSettings.codSoundEnabled) {
                DeviceActions.playVerifiedPaymentChime(isUpi = false, tonePreset = currentSettings.soundTone)
            }
            if (currentSettings.orderConfirmNotif) {
                val notifBody = if (hideBills) {
                    "₹${order.totalAmountInr.toInt()} via $paymentMethod"
                } else {
                    "₹${order.totalAmountInr.toInt()} via $paymentMethod • Invoice ${order.gstInvoiceNumber}"
                }
                DeviceActions.showLocalNotification(
                    getApplication(),
                    "Order Confirmed • ${order.orderNumber}",
                    notifBody
                )
            }
            emitToast(
                if (hideBills) "Order ${order.orderNumber} confirmed!"
                else "Order ${order.orderNumber} confirmed! GST Bill ready."
            )
        }
    }

    fun advanceOrderStatus(order: OrderEntity, nextStatus: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.advanceOrderStatus(order, nextStatus)
            if (settings.value.dispatchNotif) {
                DeviceActions.showLocalNotification(
                    getApplication(),
                    "Order ${order.orderNumber}: $nextStatus",
                    order.itemsSummary
                )
            }
            emitToast("Order updated to $nextStatus")
        }
    }

    fun assignDeliveryPartner(order: OrderEntity, partnerName: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.assignDeliveryPartner(order, partnerName)
            emitToast("Assigned $partnerName to ${order.orderNumber}")
        }
    }

    fun requestReturn(order: OrderEntity) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.requestOrderReturn(
                order = order,
                allProducts = allProducts.value,
                globalRefundFeatureEnabled = runtimeConfig.value.featureProductRefund
            ).onSuccess {
                emitToast("Return & refund requested for ${order.orderNumber}")
            }.onFailure { err ->
                emitToast(err.message ?: "Refund is not eligible for this order.")
            }
        }
    }

    fun addReview(product: ProductEntity, rating: Int, comment: String, photoUri: String?) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.addReview(product, settings.value.userName, rating, comment, photoUri)
            emitToast("Review published!")
        }
    }

    fun saveSupplierProfile(profile: SupplierProfileEntity) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.saveSupplierProfile(profile)
            emitToast("Supplier verification saved")
        }
    }

    fun saveGstRegistration(
        category: com.example.data.repository.GstUserCategory,
        gstin: String,
        enrolmentId: String,
        holderName: String = "",
        onSaved: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            val validation = if (holderName.isNotBlank()) {
                com.example.data.repository.GstRegistrationValidator.validateWithRequiredName(
                    category = category,
                    holderNameInput = holderName,
                    gstinInput = gstin,
                    enrolmentIdInput = enrolmentId
                )
            } else {
                com.example.data.repository.GstRegistrationValidator.validate(category, gstin, enrolmentId)
            }
            when (val result = validation) {
                is com.example.data.repository.GstValidationResult.Invalid -> {
                    emitToast(result.fieldError)
                    onSaved(false)
                }
                is com.example.data.repository.GstValidationResult.Valid -> {
                    val existing = supplierProfile.value ?: SupplierProfileEntity(
                        id = 1,
                        businessName = settings.value.businessName,
                        mobile = settings.value.businessPhone,
                        email = settings.value.businessEmail
                    )
                    val updated = existing.copy(
                        hasGst = result.category == com.example.data.repository.GstUserCategory.BUSINESSMAN,
                        supplierName = result.holderName.ifBlank { existing.supplierName },
                        gstin = result.gstin,
                        enrolmentId = result.enrolmentId,
                        verificationStatus = if (existing.verificationStatus == "Verified") "Verified" else "Saved"
                    )
                    repo.saveSupplierProfile(updated)
                    val activeConfig = splitTaxConfig.value
                    if (activeConfig.splitSaveEnabled) {
                        val userId = currentSplitUserId()
                        val callerRole = currentSplitRole()
                        val splitResult = if (result.category == com.example.data.repository.GstUserCategory.BUSINESSMAN) {
                            splitTaxRepo.saveBusinessProfile(
                                actorRole = callerRole,
                                actorUserId = userId,
                                targetUserId = userId,
                                gstHolderName = result.holderName.ifBlank { updated.supplierName.ifBlank { settings.value.userName } },
                                gstNumber = result.gstin
                            )
                        } else {
                            splitTaxRepo.saveStudentProfile(
                                actorRole = callerRole,
                                actorUserId = userId,
                                targetUserId = userId,
                                studentName = result.holderName.ifBlank { updated.supplierName.ifBlank { settings.value.userName } },
                                enrolmentId = result.enrolmentId
                            )
                        }
                        splitResult.onFailure { err ->
                            emitToast(err.message ?: "Unable to save profile.")
                            onSaved(false)
                            return@launch
                        }
                        emitToast(com.example.gstsplit.SplitProfilePolicy.SAVED_SUCCESS_MESSAGE)
                        onSaved(true)
                    } else {
                        val label = if (result.category == com.example.data.repository.GstUserCategory.BUSINESSMAN) {
                            val who = if (result.holderName.isNotBlank()) "${result.holderName} • " else ""
                            "GST details saved for Businessman (${who}${result.gstin})"
                        } else {
                            val who = if (result.holderName.isNotBlank()) "${result.holderName} • " else ""
                            "Enrolment details saved for Student (${who}${result.enrolmentId})"
                        }
                        emitToast(label)
                        onSaved(true)
                    }
                }
            }
        }
    }

    fun addOrUpdateProduct(product: ProductEntity, attachMediaIds: List<Long> = emptyList()) {
        viewModelScope.launch(safeExceptionHandler) {
            val savedId = repo.addOrUpdateProduct(product)
            if (attachMediaIds.isNotEmpty()) {
                repo.linkMediaAssetsToProduct(
                    ids = attachMediaIds,
                    productId = savedId,
                    isPublicPublished = product.isPublicPublished
                )
            }
            if (product.isPublicPublished && product.isLiveSalePinned && settings.value.liveSaleNotif) {
                DeviceActions.showLocalNotification(
                    getApplication(),
                    "LIVE SALE • ${product.title}",
                    "Now at ₹${product.sellingPriceInr.toInt()} (${product.discountPercent}% OFF)"
                )
            }
            emitToast(
                if (product.isPublicPublished) "Published: ${product.title}"
                else "Draft saved: ${product.title}"
            )
        }
    }

    fun observeProductMedia(productId: Long): Flow<List<MediaAssetEntity>> =
        repo.observeProductMedia(productId)

    fun searchProductsByImage(uri: Uri) {
        viewModelScope.launch(safeExceptionHandler) {
            _cameraSearchState.value = CameraSearchState.Analyzing(uri)
            val catalog = allProducts.value.filter { it.isPublicPublished }
            val response = VisualProductMatcher.searchByImageUri(getApplication(), uri, catalog)
            _cameraSearchState.value = CameraSearchState.Results(uri, response)
        }
    }

    fun confirmPublishMediaPublicly(assetIds: List<Long>) {
        if (assetIds.isEmpty()) return
        viewModelScope.launch(safeExceptionHandler) {
            repo.publishMediaAssets(assetIds)
            emitToast("${assetIds.size} media item(s) published publicly!")
        }
    }

    fun setMediaOptionEnabled(keyName: String, enabled: Boolean) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.updateMediaOptionToggle(keyName, enabled)
        }
    }

    fun markMediaPermissionRequested(camera: Boolean = false, mic: Boolean = false) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.markPermissionRequested(camera = camera, mic = mic)
        }
    }

    fun clearCameraSearch() {
        _cameraSearchState.value = CameraSearchState.Idle
    }

    fun stageMediaUris(
        uris: List<Uri>,
        forcedKind: MediaKind? = null,
        productId: Long? = null,
        autoUpload: Boolean = true
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch(safeExceptionHandler) {
            var addedCount = 0
            for (uri in uris) {
                val res = MediaStorageHelper.inspectAndCopyMedia(getApplication(), uri, forcedKind)
                res.onSuccess { info ->
                    val insertedId = repo.insertMediaAsset(
                        MediaAssetEntity(
                            productId = productId,
                            mediaType = info.mediaKind.name,
                            fileName = info.fileName,
                            mimeType = info.mimeType,
                            localUri = info.localUri,
                            fileSizeBytes = info.fileSizeBytes,
                            durationMs = info.durationMs,
                            status = UploadStatus.QUEUED.name,
                            progressPercent = 0
                        )
                    )
                    addedCount++
                    if (autoUpload) {
                        startMediaUpload(insertedId)
                    }
                }.onFailure { err ->
                    repo.insertMediaAsset(
                        MediaAssetEntity(
                            productId = productId,
                            mediaType = (forcedKind ?: MediaKind.PHOTO).name,
                            fileName = uri.lastPathSegment ?: "media_file",
                            mimeType = "*/*",
                            localUri = uri.toString(),
                            fileSizeBytes = 0L,
                            durationMs = 0L,
                            status = UploadStatus.FAILED.name,
                            progressPercent = 0,
                            errorMessage = err.message ?: "Validation failed"
                        )
                    )
                    emitToast(err.message ?: "Could not add selected media file")
                }
            }
            if (addedCount > 0) {
                emitToast("$addedCount media file(s) staged")
            }
        }
    }

    fun stageRecordedAudio(copied: CopiedMediaInfo, productId: Long? = null, autoUpload: Boolean = true) {
        viewModelScope.launch(safeExceptionHandler) {
            val insertedId = repo.insertMediaAsset(
                MediaAssetEntity(
                    productId = productId,
                    mediaType = copied.mediaKind.name,
                    fileName = copied.fileName,
                    mimeType = copied.mimeType,
                    localUri = copied.localUri,
                    fileSizeBytes = copied.fileSizeBytes,
                    durationMs = copied.durationMs,
                    status = UploadStatus.QUEUED.name,
                    progressPercent = 0
                )
            )
            if (autoUpload) {
                startMediaUpload(insertedId)
            }
            emitToast("Audio recording added")
        }
    }

    fun startMediaUpload(assetId: Long) {
        if (uploadJobs[assetId]?.isActive == true) return
        val job = viewModelScope.launch(safeExceptionHandler) {
            try {
                val asset = mediaAssets.value.find { it.id == assetId } ?: return@launch
                if (asset.localUri.isBlank()) {
                    repo.updateMediaAsset(
                        asset.copy(
                            status = UploadStatus.FAILED.name,
                            progressPercent = 0,
                            errorMessage = "Missing local media file."
                        )
                    )
                    return@launch
                }
                repo.updateMediaAsset(
                    asset.copy(
                        status = UploadStatus.UPLOADING.name,
                        progressPercent = 15,
                        errorMessage = null
                    )
                )
                val verified = withContext(Dispatchers.IO) {
                    val parsed = Uri.parse(asset.localUri)
                    if (parsed.scheme == "file") {
                        val file = parsed.path?.let { File(it) }
                        file != null && file.exists() && file.length() > 0L
                    } else {
                        true
                    }
                }
                if (!verified) {
                    repo.updateMediaAsset(
                        asset.copy(
                            status = UploadStatus.FAILED.name,
                            progressPercent = 0,
                            errorMessage = "Media file not accessible. Tap Retry or Replace."
                        )
                    )
                    return@launch
                }
                for (pct in listOf(40, 75, 100)) {
                    delay(140L)
                    val latest = mediaAssets.value.find { it.id == assetId } ?: asset
                    repo.updateMediaAsset(
                        latest.copy(
                            status = if (pct == 100) UploadStatus.UPLOADED.name else UploadStatus.UPLOADING.name,
                            progressPercent = pct,
                            errorMessage = null
                        )
                    )
                }
            } catch (_: CancellationException) {
                val latest = mediaAssets.value.find { it.id == assetId }
                if (latest != null && latest.status != UploadStatus.UPLOADED.name) {
                    repo.updateMediaAsset(
                        latest.copy(
                            status = UploadStatus.CANCELLED.name,
                            errorMessage = "Upload cancelled by user."
                        )
                    )
                }
            } finally {
                uploadJobs.remove(assetId)
            }
        }
        uploadJobs[assetId] = job
    }

    fun uploadAllQueuedMedia() {
        val pending = mediaAssets.value.filter {
            it.status == UploadStatus.QUEUED.name ||
                it.status == UploadStatus.FAILED.name ||
                it.status == UploadStatus.CANCELLED.name
        }
        if (pending.isEmpty()) {
            emitToast("All staged media files are already uploaded")
            return
        }
        pending.forEach { startMediaUpload(it.id) }
    }

    fun cancelMediaUpload(assetId: Long) {
        uploadJobs[assetId]?.cancel()
        uploadJobs.remove(assetId)
        viewModelScope.launch(safeExceptionHandler) {
            val latest = mediaAssets.value.find { it.id == assetId } ?: return@launch
            repo.updateMediaAsset(
                latest.copy(
                    status = UploadStatus.CANCELLED.name,
                    errorMessage = "Upload cancelled."
                )
            )
        }
    }

    fun retryMediaUpload(assetId: Long) {
        viewModelScope.launch(safeExceptionHandler) {
            val latest = mediaAssets.value.find { it.id == assetId } ?: return@launch
            if (latest.fileSizeBytes <= 0L) {
                emitToast("Original file is invalid; please Replace this item.")
                return@launch
            }
            startMediaUpload(assetId)
        }
    }

    fun replaceMediaAsset(assetId: Long, newUri: Uri) {
        uploadJobs[assetId]?.cancel()
        uploadJobs.remove(assetId)
        viewModelScope.launch(safeExceptionHandler) {
            val existing = mediaAssets.value.find { it.id == assetId } ?: return@launch
            val res = MediaStorageHelper.inspectAndCopyMedia(getApplication(), newUri)
            res.onSuccess { info ->
                MediaStorageHelper.deleteLocalMediaFile(existing.localUri)
                repo.updateMediaAsset(
                    existing.copy(
                        mediaType = info.mediaKind.name,
                        fileName = info.fileName,
                        mimeType = info.mimeType,
                        localUri = info.localUri,
                        fileSizeBytes = info.fileSizeBytes,
                        durationMs = info.durationMs,
                        status = UploadStatus.QUEUED.name,
                        progressPercent = 0,
                        errorMessage = null
                    )
                )
                startMediaUpload(assetId)
                emitToast("Replaced ${existing.fileName}")
            }.onFailure { err ->
                emitToast(err.message ?: "Failed to replace media file")
            }
        }
    }

    fun deleteMediaAsset(asset: MediaAssetEntity) {
        uploadJobs[asset.id]?.cancel()
        uploadJobs.remove(asset.id)
        viewModelScope.launch(safeExceptionHandler) {
            MediaStorageHelper.deleteLocalMediaFile(asset.localUri)
            repo.deleteMediaAsset(asset.id)
            emitToast("Removed ${asset.fileName}")
        }
    }

    fun updateProductStock(productId: Long, newStockQty: Int) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.updateProductStock(productId, newStockQty)
            emitToast("Inventory stock updated")
        }
    }

    fun deleteProduct(productId: Long) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.deleteProduct(productId)
            emitToast("Product removed from catalog")
        }
    }

    fun registerDeliveryPartner(fullName: String, phone: String, vehicle: String, license: String, pincodes: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.addDeliveryPartner(
                DeliveryPartnerEntity(
                    fullName = fullName,
                    phone = phone,
                    vehicleType = vehicle,
                    licenseNumber = license,
                    servicePincodes = pincodes
                )
            )
            emitToast("Delivery partner $fullName registered")
        }
    }

    fun togglePartnerAvailability(partner: DeliveryPartnerEntity) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.togglePartnerAvailability(partner)
        }
    }

    fun saveDeliveryPartnerPhoto(
        existingPartner: DeliveryPartnerEntity?,
        sourceUri: Uri,
        fallbackName: String,
        fallbackPhone: String,
        fallbackVehicle: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            val copyResult = DeviceActions.copyUriToInternalStorageResult(
                context = getApplication(),
                sourceUri = sourceUri,
                prefix = "delivery_partner"
            )
            copyResult.fold(
                onSuccess = { savedLocalUri ->
                    val oldPhotoUri = existingPartner?.photoUri
                    if (existingPartner != null) {
                        repo.updateDeliveryPartner(existingPartner.copy(photoUri = savedLocalUri))
                    } else {
                        repo.addDeliveryPartner(
                            DeliveryPartnerEntity(
                                fullName = fallbackName.trim().ifEmpty { "Delivery Partner" },
                                phone = fallbackPhone.trim(),
                                vehicleType = fallbackVehicle.trim(),
                                licenseNumber = "",
                                servicePincodes = "All India",
                                photoUri = savedLocalUri
                            )
                        )
                    }
                    // Clean up replaced internal photo file if it differs from the new one.
                    if (!oldPhotoUri.isNullOrBlank() && oldPhotoUri != savedLocalUri && oldPhotoUri.startsWith("file://")) {
                        runCatching {
                            val oldFile = java.io.File(Uri.parse(oldPhotoUri).path ?: "")
                            val imagesDir = java.io.File(getApplication<Application>().filesDir, "images")
                            if (oldFile.exists() && oldFile.parentFile == imagesDir) {
                                oldFile.delete()
                            }
                        }
                    }
                    val message = "Delivery Partner photo saved successfully"
                    emitToast(message)
                    onResult(true, message)
                },
                onFailure = { err ->
                    val message = err.message ?: "Unable to save photo. Please try again."
                    emitToast(message)
                    onResult(false, message)
                }
            )
        }
    }

    fun saveDeliveryPartnerDetails(
        existingPartner: DeliveryPartnerEntity?,
        fullName: String,
        phone: String,
        vehicle: String,
        upiId: String,
        bankAccountHolderName: String,
        ifscCode: String,
        bankAccountNumber: String,
        pendingPhotoUri: Uri? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            val cleanIfsc = com.example.util.PartnerDisplayFormatter.normalizeIfsc(ifscCode)
            val cleanAccount = com.example.util.PartnerDisplayFormatter.filterBankAccountDigits(bankAccountNumber)
            val payoutError = com.example.util.PartnerDisplayFormatter.validatePayoutDetails(
                upiId = upiId,
                ifscCode = cleanIfsc,
                bankAccountNumber = cleanAccount
            )
            if (payoutError != null) {
                emitToast(payoutError)
                onResult(false, payoutError)
                return@launch
            }

            var resolvedPhotoUri = existingPartner?.photoUri
            if (pendingPhotoUri != null) {
                val copyResult = DeviceActions.copyUriToInternalStorageResult(
                    context = getApplication(),
                    sourceUri = pendingPhotoUri,
                    prefix = "delivery_partner"
                )
                val newUri = copyResult.getOrNull()
                if (newUri == null) {
                    val errMsg = copyResult.exceptionOrNull()?.message ?: "Unable to save photo. Please try again."
                    emitToast(errMsg)
                    onResult(false, errMsg)
                    return@launch
                }
                resolvedPhotoUri = newUri
            }

            val oldPhotoUri = existingPartner?.photoUri
            if (existingPartner != null) {
                repo.updateDeliveryPartner(
                    existingPartner.copy(
                        fullName = fullName.trim().ifEmpty { existingPartner.fullName },
                        phone = phone.trim(),
                        vehicleType = vehicle.trim(),
                        photoUri = resolvedPhotoUri,
                        upiId = upiId.trim(),
                        bankAccountHolderName = bankAccountHolderName.trim(),
                        ifscCode = cleanIfsc,
                        bankAccountNumber = cleanAccount
                    )
                )
            } else {
                repo.addDeliveryPartner(
                    DeliveryPartnerEntity(
                        fullName = fullName.trim().ifEmpty { "Delivery Partner" },
                        phone = phone.trim(),
                        vehicleType = vehicle.trim(),
                        licenseNumber = "",
                        servicePincodes = "All India",
                        photoUri = resolvedPhotoUri,
                        upiId = upiId.trim(),
                        bankAccountHolderName = bankAccountHolderName.trim(),
                        ifscCode = cleanIfsc,
                        bankAccountNumber = cleanAccount
                    )
                )
            }

            if (pendingPhotoUri != null && !oldPhotoUri.isNullOrBlank() && oldPhotoUri != resolvedPhotoUri && oldPhotoUri.startsWith("file://")) {
                runCatching {
                    val oldFile = java.io.File(Uri.parse(oldPhotoUri).path ?: "")
                    val imagesDir = java.io.File(getApplication<Application>().filesDir, "images")
                    if (oldFile.exists() && oldFile.parentFile == imagesDir) {
                        oldFile.delete()
                    }
                }
            }

            val message = "Delivery Partner details saved"
            emitToast(message)
            onResult(true, message)
        }
    }

    fun toggleShopFollow(shop: FollowedShopEntity) {
        viewModelScope.launch(safeExceptionHandler) { repo.toggleShopFollow(shop) }
    }

    fun sendInquiry(message: String, channel: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.sendInquiry(settings.value.userName, message, channel)
            emitToast("Inquiry sent to Support")
        }
    }

    fun replyToInquiry(inquiry: InquiryMessageEntity, reply: String) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.replyToInquiry(inquiry, reply)
            emitToast("Reply saved")
        }
    }

    fun setLanguage(code: String) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.setLanguage(code)
            emitToast("Language updated")
        }
    }

    fun setLoggedIn(loggedIn: Boolean) {
        viewModelScope.launch(safeExceptionHandler) { prefs.setLoggedIn(loggedIn) }
    }

    fun loginWithDetails(name: String, phoneOrEmail: String) {
        viewModelScope.launch(safeExceptionHandler) {
            val isEmail = phoneOrEmail.contains("@")
            val cur = settings.value
            prefs.updateProfile(
                name = name,
                phone = if (!isEmail) phoneOrEmail else cur.userPhone,
                email = if (isEmail) phoneOrEmail else cur.userEmail
            )
            prefs.setLoggedIn(true)
            emitToast("Welcome back, $name")
        }
    }

    fun signUpWithDetails(name: String, phone: String, email: String, address: String) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.registerAccount(
                name = name.trim(),
                phone = phone.trim(),
                email = email.trim(),
                address = address.trim()
            )
            emitToast("Account created! Welcome to SUBHOM ( M R B ) MARKET, ${name.trim()}")
        }
    }

    fun saveDeliveryAddress(address: String) {
        if (address.isBlank()) return
        viewModelScope.launch(safeExceptionHandler) {
            prefs.saveDeliveryAddress(address.trim())
            emitToast("Delivery address saved")
        }
    }

    fun updateUserAvatar(uri: Uri) {
        viewModelScope.launch(safeExceptionHandler) {
            val copied = DeviceActions.copyUriToInternalStorage(getApplication(), uri, "avatar")
            prefs.setUserAvatar(copied)
            emitToast("Profile photo updated")
        }
    }

    fun updateBusinessContact(name: String, phone: String, email: String) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.updateBusinessContact(name.trim(), phone.trim(), email.trim())
            emitToast("Business details saved")
        }
    }

    fun updateBusinessLogo(uri: Uri?, shape: String) {
        viewModelScope.launch(safeExceptionHandler) {
            val savedUri = if (uri != null) {
                DeviceActions.copyUriToInternalStorage(getApplication(), uri, "logo")
            } else {
                settings.value.businessLogoUri
            }
            prefs.setBusinessLogo(savedUri, shape)
            emitToast("Business logo updated across app")
        }
    }

    fun resetBusinessLogo() {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.setBusinessLogo(null, "CIRCLE")
            emitToast("Default logo restored")
        }
    }

    fun applyAppLauncherPreset(preset: String) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.setLauncherPreset(preset)
            DeviceActions.applyLauncherPreset(getApplication(), preset)
            emitToast("App launcher icon theme set to $preset")
        }
    }

    fun setPaymentToggles(cod: Boolean, online: Boolean) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.setPaymentToggles(cod, online)
            emitToast("Payment settings updated")
        }
    }

    fun updateBankUpi(holder: String, accLast4: String, ifsc: String, upiId: String) {
        viewModelScope.launch(safeExceptionHandler) {
            val safeLast4 = com.example.data.repository.ResellerBankValidator.extractLast4(accLast4)
            prefs.updateBankUpi(holder.trim(), safeLast4, ifsc.trim().uppercase(), upiId.trim())
            emitToast("Bank & UPI details saved")
        }
    }

    fun saveResellerBankDetails(
        accountHolderName: String,
        ifscCode: String,
        accountNumber: String,
        confirmAccountNumber: String,
        upiId: String,
        onResult: (Result<ResellerBankDetailsEntity>) -> Unit = {}
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            val input = com.example.data.repository.ResellerBankFormInput(
                accountHolderName = accountHolderName,
                ifscCode = ifscCode,
                accountNumber = accountNumber,
                confirmAccountNumber = confirmAccountNumber,
                upiId = upiId
            )
            val result = repo.saveResellerBankDetails(
                input = input,
                existingCreatedAtMillis = resellerBankDetails.value?.createdAtMillis
            )
            result.onSuccess {
                emitToast("Bank & payment details saved securely")
            }.onFailure { err ->
                emitToast(err.message ?: "Unable to save bank details.")
            }
            onResult(result)
        }
    }

    fun setNotificationToggle(key: String, enabled: Boolean) {
        viewModelScope.launch(safeExceptionHandler) { prefs.updateNotificationSetting(key, enabled) }
    }

    fun setSoundTone(tone: String) {
        viewModelScope.launch(safeExceptionHandler) { prefs.setSoundTone(tone) }
    }

    fun testPaymentSound(isUpi: Boolean) {
        viewModelScope.launch(safeExceptionHandler) {
            DeviceActions.playVerifiedPaymentChime(isUpi, settings.value.soundTone)
            emitToast(if (isUpi) "Playing verified UPI payment alert" else "Playing Cash on Delivery alert")
        }
    }

    fun checkForAppUpdate(manual: Boolean = true, overrideUrl: String? = null) {
        val url = (overrideUrl ?: settings.value.updateFeedUrl).trim()
        if (!updateManager.isNetworkConnected()) {
            if (manual) {
                _updateState.value = AppUpdateState.Error("No internet connection. Connect and tap Retry.", null, true)
                _showUpdateDialog.value = true
            }
            return
        }
        viewModelScope.launch(safeExceptionHandler) {
            _updateState.value = AppUpdateState.Checking
            try {
                val remote = updateManager.fetchRemoteVersion(url)
                val decision = AppUpdateVerifier.evaluateUpdate(remote, BuildConfig.VERSION_CODE)
                if (decision.isUpdateAvailable) {
                    _updateState.value = AppUpdateState.UpdateAvailable(
                        remote = remote,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        isMandatory = decision.isMandatory
                    )
                    _showUpdateDialog.value = true
                    repo.recordUpdateAudit(
                        AppUpdateRecordEntity(
                            versionCode = remote.versionCode,
                            versionName = remote.versionName,
                            releaseChannel = remote.releaseChannel,
                            sha256 = remote.sha256,
                            releaseNotes = remote.releaseNotes,
                            status = "DETECTED"
                        )
                    )
                    DeviceActions.showLocalNotification(
                        getApplication(),
                        "New Update Available • v${remote.versionName}",
                        remote.releaseNotes.ifBlank { "Tap to download and install the latest version." }
                    )
                } else {
                    _updateState.value = AppUpdateState.UpToDate(
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        checkedAtMillis = System.currentTimeMillis()
                    )
                    if (manual) {
                        emitToast("You are on the latest version (v${BuildConfig.VERSION_NAME})")
                    }
                }
            } catch (e: Exception) {
                if (manual) {
                    _updateState.value = AppUpdateState.Error(
                        message = e.message ?: "Unable to check for updates.",
                        remote = null,
                        canRetry = true
                    )
                    _showUpdateDialog.value = true
                } else {
                    _updateState.value = AppUpdateState.Idle
                }
            }
        }
    }

    fun openUpdateDialog() {
        _showUpdateDialog.value = true
    }

    fun dismissUpdateDialog() {
        val current = _updateState.value
        val isMandatory = current is AppUpdateState.UpdateAvailable && current.isMandatory
        if (!isMandatory) {
            _showUpdateDialog.value = false
        }
    }

    fun startAppUpdateDownload(remote: RemoteVersionInfo) {
        if (downloadJob?.isActive == true) return
        _showUpdateDialog.value = true
        downloadJob = viewModelScope.launch(safeExceptionHandler) {
            _updateState.value = AppUpdateState.Downloading(remote, 0, 0L, -1L)
            try {
                val result = updateManager.downloadAndVerifyApk(
                    remote = remote,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    onProgress = { pct, bytes, total ->
                        _updateState.value = AppUpdateState.Downloading(remote, pct, bytes, total)
                    },
                    onVerifying = {
                        _updateState.value = AppUpdateState.Verifying(remote)
                    }
                )
                when (val verification = result.verification) {
                    is ApkVerificationResult.Verified -> {
                        repo.recordUpdateAudit(
                            AppUpdateRecordEntity(
                                versionCode = remote.versionCode,
                                versionName = remote.versionName,
                                releaseChannel = remote.releaseChannel,
                                sha256 = verification.sha256,
                                releaseNotes = remote.releaseNotes,
                                status = "VERIFIED"
                            )
                        )
                        if (updateManager.canRequestPackageInstalls()) {
                            _updateState.value = AppUpdateState.ReadyToInstall(remote, result.apkFile, verification.sha256)
                            launchApkInstall(result.apkFile, remote)
                        } else {
                            _updateState.value = AppUpdateState.NeedsInstallPermission(remote, result.apkFile, verification.sha256)
                        }
                    }
                    is ApkVerificationResult.Rejected -> {
                        repo.recordUpdateAudit(
                            AppUpdateRecordEntity(
                                versionCode = remote.versionCode,
                                versionName = remote.versionName,
                                releaseChannel = remote.releaseChannel,
                                sha256 = remote.sha256,
                                releaseNotes = verification.reason,
                                status = "REJECTED"
                            )
                        )
                        _updateState.value = AppUpdateState.Error(verification.reason, remote, canRetry = true)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _updateState.value = AppUpdateState.UpdateAvailable(
                    remote = remote,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    isMandatory = AppUpdateVerifier.evaluateUpdate(remote, BuildConfig.VERSION_CODE).isMandatory
                )
                emitToast("Update download cancelled")
            } catch (e: Exception) {
                _updateState.value = AppUpdateState.Error(
                    message = e.message ?: "Download failed. Please retry.",
                    remote = remote,
                    canRetry = true
                )
            }
        }
    }

    fun cancelAppUpdateDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun launchApkInstall(apkFile: File, remote: RemoteVersionInfo) {
        if (!updateManager.canRequestPackageInstalls()) {
            val sha = (_updateState.value as? AppUpdateState.ReadyToInstall)?.computedSha256
                ?: (_updateState.value as? AppUpdateState.NeedsInstallPermission)?.computedSha256
                ?: remote.sha256
            _updateState.value = AppUpdateState.NeedsInstallPermission(remote, apkFile, sha)
            return
        }
        val launched = updateManager.launchApkInstaller(apkFile)
        if (launched) {
            viewModelScope.launch(safeExceptionHandler) {
                repo.recordUpdateAudit(
                    AppUpdateRecordEntity(
                        versionCode = remote.versionCode,
                        versionName = remote.versionName,
                        releaseChannel = remote.releaseChannel,
                        sha256 = remote.sha256,
                        releaseNotes = remote.releaseNotes,
                        status = "INSTALL_LAUNCHED"
                    )
                )
            }
        } else {
            _updateState.value = AppUpdateState.Error(
                "Could not launch Android package installer.",
                remote,
                canRetry = true
            )
        }
    }

    fun buildInstallPermissionSettingsIntent() = updateManager.buildInstallPermissionIntent()

    fun setUpdateFeedUrl(url: String) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.setUpdateFeedUrl(url)
            emitToast("Update feed URL saved")
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.setAutoCheckUpdates(false)
            if (enabled) {
                emitToast("Automatic updates are disabled by administrator policy. Use manual update checks.")
            } else {
                emitToast("Manual update control active.")
            }
        }
    }

    fun requestBuildApproval(changesSummary: List<String>) {
        val next = ManualBuildStateMachine.markChangesPending(
            current = _manualBuildStatus.value,
            changes = changesSummary
        )
        _manualBuildStatus.value = next
    }

    fun confirmAndStartManualBuild() {
        val current = _manualBuildStatus.value
        val confirmed = ManualBuildStateMachine.confirmAndStart(current)
        if (confirmed == null) {
            emitToast("A build is already in progress. Duplicate build requests are blocked.")
            return
        }
        val currentSettings = settings.value
        if (!currentSettings.isLoggedIn) {
            _manualBuildStatus.value = ManualBuildStateMachine.markFailed(
                current = current,
                errorMessage = "Please sign in as administrator before confirming a build."
            )
            emitToast("Administrator sign-in required to start a build.")
            return
        }
        val access = com.example.data.repository.ProductRbacPolicy.canMutateProductConfig(
            isLoggedIn = currentSettings.isLoggedIn,
            userRole = currentSettings.userRole,
            ownerAccessEnabled = currentSettings.showWebsiteControlFlag
        )
        if (access is com.example.data.repository.ProductAccessDecision.Denied) {
            _manualBuildStatus.value = ManualBuildStateMachine.markFailed(
                current = current,
                errorMessage = access.reason
            )
            emitToast(access.reason)
            return
        }

        _manualBuildStatus.value = confirmed
        manualBuildJob?.cancel()
        manualBuildJob = viewModelScope.launch(safeExceptionHandler) {
            val ghToken = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedGithubToken)
            if (ghToken.isBlank()) {
                _manualBuildStatus.value = ManualBuildStateMachine.markFailed(
                    current = _manualBuildStatus.value,
                    errorMessage = "GitHub Actions token is not configured in Website Control Security Settings. Build remains pending until configured or triggered manually."
                )
                emitToast("Build dispatch requires a GitHub Actions token.")
                return@launch
            }
            _manualBuildStatus.value = ManualBuildStateMachine.markBuilding(
                current = _manualBuildStatus.value,
                message = "Dispatching approved workflow 'build-apk.yml' on main...",
                progressPercent = 40
            )
            val res = com.example.website.WebsiteControlApiClient.dispatchGithubWorkflow(
                owner = currentSettings.githubRepoOwner,
                repo = currentSettings.githubRepoName,
                workflowFile = "build-apk.yml",
                ref = "main",
                token = ghToken
            )
            if (res.success) {
                _manualBuildStatus.value = ManualBuildStateMachine.markCompleted(
                    current = _manualBuildStatus.value,
                    message = "Approved build workflow dispatched to GitHub Actions (HTTP ${res.statusCode}). Download only after manually reviewing the release."
                )
                emitToast("Build workflow dispatched.")
            } else {
                _manualBuildStatus.value = ManualBuildStateMachine.markFailed(
                    current = _manualBuildStatus.value,
                    errorMessage = res.message
                )
                emitToast("Build dispatch failed: ${res.message}")
            }
        }
    }

    fun cancelManualBuild() {
        manualBuildJob?.cancel()
        manualBuildJob = null
        _manualBuildStatus.value = ManualBuildStateMachine.cancel(_manualBuildStatus.value)
        emitToast("Build cancelled. No update or download was started.")
    }

    fun setAutoBuilderTriggerEnabled(enabled: Boolean) {
        com.example.builder.AutoBuilderHub.setAutoTriggerOnUpdate(enabled)
        emitToast(
            if (enabled) "Auto-build on Update / Update Version enabled"
            else "Auto-build paused (manual builder runs remain available)"
        )
    }

    fun executeUpdateVersionBuilders(
        triggerSource: String = "Update Version",
        summary: String = "Synchronized website & application update"
    ) {
        triggerWebsiteBuilderSync(triggerSource = triggerSource, summary = summary)
        triggerApplicationBuilder(triggerSource = triggerSource, summary = summary)
    }

    fun triggerWebsiteBuilderSync(
        triggerSource: String = "Manual",
        summary: String = "Website build & sync"
    ) {
        val currentSettings = settings.value
        val hasAccess = currentSettings.isLoggedIn &&
            (com.example.data.repository.ProductRbacPolicy.canMutateProductConfig(
                isLoggedIn = currentSettings.isLoggedIn,
                userRole = currentSettings.userRole,
                ownerAccessEnabled = currentSettings.showWebsiteControlFlag
            ) is com.example.data.repository.ProductAccessDecision.Allowed)
        val versionCode = BuildConfig.VERSION_CODE
        val versionName = BuildConfig.VERSION_NAME

        val validating = com.example.builder.AutoBuilderStateMachine.startValidation(
            current = com.example.builder.AutoBuilderHub.state.value.website,
            triggerSource = triggerSource,
            versionCode = versionCode,
            versionName = versionName
        ) ?: run {
            emitToast("Website Builder is already running.")
            return
        }
        com.example.builder.AutoBuilderHub.updateWebsite { validating }

        val check = com.example.builder.AutoBuilderValidator.validateWebsiteBuild(
            heroTitle = currentSettings.websiteHeroTitle,
            bannerUrl = currentSettings.websiteHeroBannerUrl,
            apiBaseUrl = currentSettings.websiteApiBaseUrl,
            githubOwner = currentSettings.githubRepoOwner,
            githubRepo = currentSettings.githubRepoName,
            hasPermission = hasAccess,
            versionCode = versionCode,
            versionName = versionName
        )
        if (check is com.example.builder.AutoBuilderValidationResult.Invalid) {
            val reason = check.reasons.joinToString(" ")
            com.example.builder.AutoBuilderHub.updateWebsite {
                com.example.builder.AutoBuilderStateMachine.markBlocked(it, reason)
            }
            emitToast("Website Builder blocked: $reason")
            return
        }

        viewModelScope.launch(safeExceptionHandler) {
            try {
                com.example.builder.AutoBuilderHub.updateWebsite {
                    com.example.builder.AutoBuilderStateMachine.markDeploying(
                        it,
                        "Auto-syncing website build for v$versionName (#$versionCode)..."
                    )
                }
                val ghToken = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedGithubToken)
                val dispatched: Boolean
                val detail: String
                if (ghToken.isNotBlank()) {
                    val res = com.example.website.WebsiteControlApiClient.dispatchGithubWorkflow(
                        owner = currentSettings.githubRepoOwner,
                        repo = currentSettings.githubRepoName,
                        workflowFile = "deploy.yml",
                        ref = "main",
                        token = ghToken,
                        inputsJson = "{\"track\":\"production\",\"release_status\":\"draft\"}"
                    )
                    dispatched = res.success
                    detail = if (res.success) {
                        "Auto-dispatched website deploy.yml (HTTP ${res.statusCode}) for v$versionName (#$versionCode)."
                    } else {
                        "Website validated locally; remote deploy failed: ${res.message}"
                    }
                } else {
                    dispatched = false
                    detail = "Validated & queued v$versionName (#$versionCode) locally ($summary). Add GitHub token in Website Control → Security for cloud deploy."
                }
                com.example.builder.AutoBuilderHub.updateWebsite {
                    com.example.builder.AutoBuilderStateMachine.markCompleted(
                        current = it,
                        summary = detail,
                        versionCode = versionCode,
                        versionName = versionName,
                        remoteDispatched = dispatched
                    )
                }
                emitToast("Website Builder synced (v$versionName)")
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: "Website builder error"
                com.example.builder.AutoBuilderHub.updateWebsite {
                    com.example.builder.AutoBuilderStateMachine.markFailed(it, msg)
                }
                emitToast("Website Builder failed — live site preserved: $msg")
            }
        }
    }

    fun triggerApplicationBuilder(
        triggerSource: String = "Manual",
        summary: String = "Application build & sync"
    ) {
        val currentSettings = settings.value
        val hasAccess = currentSettings.isLoggedIn &&
            (com.example.data.repository.ProductRbacPolicy.canMutateProductConfig(
                isLoggedIn = currentSettings.isLoggedIn,
                userRole = currentSettings.userRole,
                ownerAccessEnabled = currentSettings.showWebsiteControlFlag
            ) is com.example.data.repository.ProductAccessDecision.Allowed)
        val versionCode = BuildConfig.VERSION_CODE
        val versionName = BuildConfig.VERSION_NAME

        val validating = com.example.builder.AutoBuilderStateMachine.startValidation(
            current = com.example.builder.AutoBuilderHub.state.value.application,
            triggerSource = triggerSource,
            versionCode = versionCode,
            versionName = versionName
        ) ?: run {
            emitToast("Application Builder is already running.")
            return
        }
        com.example.builder.AutoBuilderHub.updateApplication { validating }

        viewModelScope.launch(safeExceptionHandler) {
            try {
                // Automated health verification before building/applying update
                val report = runFullVerificationAndSelfHeal("Application Builder ($triggerSource)")
                val check = com.example.builder.AutoBuilderValidator.validateApplicationBuild(
                    versionCode = versionCode,
                    versionName = versionName,
                    githubOwner = currentSettings.githubRepoOwner,
                    githubRepo = currentSettings.githubRepoName,
                    hasPermission = hasAccess,
                    healthCheckPassed = report.allPassed
                )
                if (check is com.example.builder.AutoBuilderValidationResult.Invalid) {
                    val reason = check.reasons.joinToString(" ")
                    com.example.builder.AutoBuilderHub.updateApplication {
                        com.example.builder.AutoBuilderStateMachine.markBlocked(it, reason)
                    }
                    emitToast("Application Builder blocked: $reason")
                    return@launch
                }

                com.example.builder.AutoBuilderHub.updateApplication {
                    com.example.builder.AutoBuilderStateMachine.markBuilding(
                        it,
                        "Verified ${report.checks.size}/${report.checks.size} checks; preparing v$versionName (#$versionCode)..."
                    )
                }

                // Save safe checkpoint for instant rollback before applying release workflow
                repo.saveConfigCheckpoint(
                    summary = "App Builder v$versionName (#$versionCode) via $triggerSource",
                    commandText = summary,
                    configJson = currentSettings.runtimeConfigJson.ifBlank { RuntimeAppConfig().toJson() },
                    verifiedPassed = true
                )

                val ghToken = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedGithubToken)
                val dispatched: Boolean
                val detail: String
                if (ghToken.isNotBlank()) {
                    val res = com.example.website.WebsiteControlApiClient.dispatchGithubWorkflow(
                        owner = currentSettings.githubRepoOwner,
                        repo = currentSettings.githubRepoName,
                        workflowFile = "build-apk.yml",
                        ref = "main",
                        token = ghToken
                    )
                    dispatched = res.success
                    detail = if (res.success) {
                        "Verified & dispatched build-apk.yml (HTTP ${res.statusCode}) for v$versionName (#$versionCode)."
                    } else {
                        "Verified & checkpointed locally; GitHub build dispatch failed: ${res.message}"
                    }
                } else {
                    dispatched = false
                    detail = "Verified & checkpointed v$versionName (#$versionCode) locally. Add GitHub token in Website Control → Security for cloud APK rebuild."
                }

                com.example.builder.AutoBuilderHub.updateApplication {
                    com.example.builder.AutoBuilderStateMachine.markCompleted(
                        current = it,
                        summary = detail,
                        versionCode = versionCode,
                        versionName = versionName,
                        remoteDispatched = dispatched
                    )
                }
                emitToast("Application Builder completed (v$versionName)")
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = e.message ?: "Application builder error"
                com.example.builder.AutoBuilderHub.updateApplication {
                    com.example.builder.AutoBuilderStateMachine.markFailed(it, msg)
                }
                emitToast("Application Builder failed — live app preserved: $msg")
            }
        }
    }

    fun getAppSigningFingerprint(): String {
        val app = getApplication<Application>()
        return AppUpdateVerifier.getInstalledSigningCertDigests(app.packageManager, app.packageName)
            .firstOrNull() ?: "Unavailable"
    }

    fun exportFinancialLedgerCsv(): String = FinancialLedgerCalculator.exportCsv(ledgerEntries.value)

    fun updateSocialPlatformLinks(
        facebook: String,
        instagram: String,
        whatsapp: String,
        xTwitter: String,
        youtube: String,
        telegram: String
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.updateSocialPlatformLinks(
                facebook = facebook,
                instagram = instagram,
                whatsapp = whatsapp,
                xTwitter = xTwitter,
                youtube = youtube,
                telegram = telegram
            )
            emitToast("Social media & video platform links saved")
        }
    }

    suspend fun runFullVerificationAndSelfHeal(
        reason: String,
        recordCleanLog: Boolean = true
    ): SystemVerificationReport {
        val currentSettings = prefs.settingsFlow.first()
        var currentCfg = RuntimeAppConfig.fromJson(currentSettings.runtimeConfigJson)
        val repairs = mutableListOf<String>()

        // Repair 1: Ensure valid runtime config; auto-rollback if corrupted
        if (RuntimeConfigValidator.validate(currentCfg) is ConfigValidationResult.Invalid) {
            val fallbackCheckpoint = repo.getActiveCheckpoint()
            if (fallbackCheckpoint != null) {
                repo.restoreCheckpoint(fallbackCheckpoint)
                currentCfg = RuntimeAppConfig.fromJson(fallbackCheckpoint.configJson)
                repairs += "Auto-rolled back corrupted UI config to checkpoint v${fallbackCheckpoint.versionNumber}"
            } else {
                currentCfg = RuntimeAppConfig()
                prefs.setRuntimeConfigJson(currentCfg.toJson())
                repairs += "Reset invalid UI config to safe factory defaults"
            }
        }

        // Repair 2: Ensure at least one payment method remains enabled for checkout safety
        var effectiveCod = currentSettings.codEnabled
        var effectiveOnline = currentSettings.onlinePaymentEnabled
        if (!effectiveCod && !effectiveOnline) {
            effectiveCod = true
            prefs.setPaymentToggles(cod = true, online = effectiveOnline)
            repairs += "Re-enabled COD because all checkout methods were disabled"
        }

        // Repair 3: Storage, update .part cache cleanup & catalog check
        SubhomDatabase.seedInitialCatalog(db.subhomDao())
        val productCount = db.subhomDao().getProductCount()
        val storageRepairs = AppHealthMonitor.runSelfCheck(getApplication(), productCount)
        if (storageRepairs > 0) {
            repairs += "Cleaned/initialized $storageRepairs storage item(s)"
        }

        val purged = repo.purgeExpiredOutOfStock()
        if (purged > 0) {
            repairs += "Purged $purged expired 48h out-of-stock item(s)"
        }

        val ledger = ledgerEntries.value
        val resellList = resellProducts.value
        val baseReport = SelfHealingEngine.verifySystemInvariants(
            config = currentCfg,
            ledgerEntries = ledger,
            resellProducts = resellList,
            updateFeedUrl = currentSettings.updateFeedUrl,
            codEnabled = effectiveCod,
            onlinePaymentEnabled = effectiveOnline
        )
        val finalReport = baseReport.copy(repairsApplied = repairs)
        _verificationReport.value = finalReport

        AppHealthMonitor.updateVerificationStatus(
            allPassed = finalReport.allPassed,
            summary = if (finalReport.allPassed) {
                "Verified • ${finalReport.checks.size}/${finalReport.checks.size} checks passed • $productCount products"
            } else {
                finalReport.criticalAlert ?: "Verification detected issues"
            }
        )

        if (repairs.isNotEmpty() || !finalReport.allPassed || recordCleanLog) {
            repo.insertSystemHealthLog(
                SystemHealthLogEntity(
                    severity = if (!finalReport.allPassed) "CRITICAL" else if (repairs.isNotEmpty()) "WARNING" else "INFO",
                    category = if (!finalReport.allPassed) "SECURITY" else if (repairs.isNotEmpty()) "STORAGE" else "PERFORMANCE",
                    source = reason,
                    issue = if (!finalReport.allPassed) {
                        finalReport.criticalAlert ?: "Verification failure"
                    } else if (repairs.isNotEmpty()) {
                        "Detected & auto-repaired ${repairs.size} runtime issue(s)"
                    } else {
                        "Automated verification suite (${finalReport.checks.size} checks)"
                    },
                    rootCause = finalReport.checks.filter { !it.passed }.joinToString("; ") { it.detail }
                        .ifBlank { "Routine system health audit" },
                    repairAction = repairs.joinToString("; ").ifBlank { "No repair needed • All checks green" },
                    verificationStatus = if (finalReport.allPassed) "VERIFIED" else "FAILED",
                    rolledBack = repairs.any { it.contains("rolled back", ignoreCase = true) }
                )
            )
        }
        return finalReport
    }

    fun setAutoHealEnabled(enabled: Boolean) {
        viewModelScope.launch(safeExceptionHandler) {
            prefs.setAutoHealEnabled(enabled)
            emitToast(if (enabled) "Continuous self-healing enabled" else "Continuous watchdog paused")
        }
    }

    fun runSystemHealthCheck() {
        viewModelScope.launch(safeExceptionHandler) {
            val report = runFullVerificationAndSelfHeal("Manual Health & Verification")
            val msg = if (report.allPassed) {
                "All ${report.checks.size} verification checks passed" +
                    if (report.repairsApplied.isNotEmpty()) " (${report.repairsApplied.size} auto-repaired)" else ""
            } else {
                report.criticalAlert ?: "Verification flagged an issue"
            }
            emitToast(msg)
        }
    }

    fun deleteAccountAndPersonalData() {
        viewModelScope.launch(safeExceptionHandler) {
            repo.deleteAllPersonalData()
            DeviceActions.clearPersonalFiles(getApplication())
            emitToast("Your account has been deactivated and all personal data deleted.")
        }
    }

    fun initiateDirectPayout(
        amountInr: Double,
        method: com.example.data.repository.PayoutMethod,
        onResult: (Result<DirectPayoutTransactionEntity>) -> Unit = {}
    ) {
        val currentSettings = settings.value
        if (!com.example.data.repository.DirectPayoutAccessPolicy.canUseDirectPayout(currentSettings.isLoggedIn, currentSettings.userRole)) {
            val err = IllegalAccessException("Direct fund transfers are available only for Public Users and Resellers.")
            emitToast(err.message ?: "Access denied.")
            onResult(Result.failure(err))
            return
        }
        viewModelScope.launch(safeExceptionHandler) {
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            val result = repo.initiateDirectPayout(
                settingsState = currentSettings,
                bankDetails = resellerBankDetails.value,
                amountInr = amountInr,
                method = method,
                apiBaseUrl = currentSettings.websiteApiBaseUrl,
                bearerToken = token
            )
            result.onSuccess { tx ->
                when (com.example.data.repository.PayoutStatus.fromCode(tx.status)) {
                    com.example.data.repository.PayoutStatus.SUCCESS -> {
                        if (currentSettings.orderConfirmNotif) {
                            DeviceActions.showLocalNotification(
                                getApplication(),
                                "Direct Transfer Successful • ${tx.transactionId}",
                                "₹${"%.2f".format(tx.amountInr)} sent to ${tx.destinationMasked}"
                            )
                        }
                        emitToast("₹${"%.2f".format(tx.amountInr)} transferred (${tx.transactionId})")
                    }
                    com.example.data.repository.PayoutStatus.PENDING -> {
                        emitToast("Transfer accepted & pending confirmation (${tx.transactionId})")
                    }
                    com.example.data.repository.PayoutStatus.FAILED -> {
                        emitToast(tx.failureReason.ifBlank { "Direct transfer failed (${tx.transactionId})." })
                    }
                }
            }.onFailure { err ->
                emitToast(err.message ?: "Unable to process direct transfer.")
            }
            onResult(result)
        }
    }

    fun refreshDirectPayoutStatus(transactionId: String) {
        val currentSettings = settings.value
        viewModelScope.launch(safeExceptionHandler) {
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            val res = repo.refreshDirectPayoutStatus(
                transactionId = transactionId,
                apiBaseUrl = currentSettings.websiteApiBaseUrl,
                bearerToken = token
            )
            res.onSuccess { tx ->
                val statusLabel = com.example.data.repository.PayoutStatus.fromCode(tx.status).displayLabel
                emitToast(
                    if (tx.walletRefunded) "Payout failed — ₹${"%.2f".format(tx.amountInr)} refunded to wallet."
                    else "Transfer ${tx.transactionId}: $statusLabel"
                )
            }.onFailure { err ->
                emitToast(err.message ?: "Unable to refresh transfer status.")
            }
        }
    }

    fun withdrawFromWallet(amount: Double) {
        // Legacy internal entrypoint kept guarded — routes strictly through Direct Payout RBAC rules.
        val defaultMethod = if (resellerBankDetails.value?.upiIdDisplay?.isNotBlank() == true || settings.value.savedUpiId.isNotBlank()) {
            com.example.data.repository.PayoutMethod.UPI
        } else {
            com.example.data.repository.PayoutMethod.BANK_TRANSFER
        }
        initiateDirectPayout(amountInr = amount, method = defaultMethod)
    }

    // --- PRD Commerce, Pricing, Delivery OTP, Release Gate & Reconciliation Actions ---

    fun updateProductCommerceConfig(
        product: ProductEntity,
        sourceType: com.example.data.repository.ProductSourceType,
        fulfillmentMode: com.example.data.repository.FulfillmentMode,
        basePrice: java.math.BigDecimal,
        deliveryCharge: java.math.BigDecimal,
        emergencyCharge: java.math.BigDecimal,
        ownerCommissionRatePercent: java.math.BigDecimal,
        isActive: Boolean
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.updateProductCommerceConfig(
                product = product,
                sourceType = sourceType,
                fulfillmentMode = fulfillmentMode,
                basePrice = basePrice,
                deliveryCharge = deliveryCharge,
                emergencyCharge = emergencyCharge,
                ownerCommissionRatePercent = ownerCommissionRatePercent,
                isActive = isActive
            ).onSuccess {
                _cacheV2Status.value = com.example.system.CacheVersionManager.invalidatePricingCache(
                    getApplication(),
                    "Owner updated ${product.title} (${sourceType.code}/${fulfillmentMode.code})"
                )
                emitToast("Updated ${product.title}: ${sourceType.code} • ${fulfillmentMode.code}")
            }.onFailure { err ->
                emitToast(err.message ?: "Unable to update product pricing.")
            }
        }
    }

    fun updateResellerPricing(
        product: ProductEntity,
        attemptedBasePrice: java.math.BigDecimal,
        attemptedDeliveryCharge: java.math.BigDecimal,
        newResellerMargin: java.math.BigDecimal,
        newDeliveryMarkup: java.math.BigDecimal
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.updateResellerPricing(
                product = product,
                attemptedBasePrice = attemptedBasePrice,
                attemptedDeliveryCharge = attemptedDeliveryCharge,
                newResellerMargin = newResellerMargin,
                newDeliveryMarkup = newDeliveryMarkup
            ).onSuccess {
                _cacheV2Status.value = com.example.system.CacheVersionManager.invalidatePricingCache(
                    getApplication(),
                    "Reseller margin/markup updated for ${product.title}"
                )
                emitToast("Reseller margin & delivery markup updated.")
            }.onFailure { err ->
                emitToast(err.message ?: "Protected pricing rule blocked this change.")
            }
        }
    }

    fun generateOrderDeliveryOtp(order: OrderEntity, onGenerated: (String) -> Unit) {
        viewModelScope.launch(safeExceptionHandler) {
            val otp = repo.generateOrderDeliveryOtp(order)
            emitToast("Delivery OTP generated for ${order.orderNumber}")
            onGenerated(otp)
        }
    }

    fun verifyOrderDelivery(
        order: OrderEntity,
        otpInput: String,
        proofOfDeliveryRef: String,
        returnWindowDays: Int = 7
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.verifyOrderDelivery(order, otpInput, proofOfDeliveryRef, returnWindowDays)
                .onSuccess {
                    emitToast("Delivery verified! Return window active (${returnWindowDays}d).")
                }.onFailure { err ->
                    emitToast(err.message ?: "Delivery verification failed.")
                }
        }
    }

    fun releaseOrderFunds(order: OrderEntity) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.tryReleaseOrderFunds(order)
                .onSuccess {
                    emitToast("Funds released idempotently to eligible wallets for ${order.orderNumber}.")
                }.onFailure { err ->
                    emitToast(err.message ?: "Order is not eligible for wallet release yet.")
                }
        }
    }

    fun processPartialOrFullRefund(
        order: OrderEntity,
        refundAmount: java.math.BigDecimal,
        reason: String,
        includeDeliveryAdjustment: Boolean
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.processPartialOrFullRefund(
                order = order,
                refundAmount = refundAmount,
                reason = reason,
                includeDeliveryAdjustment = includeDeliveryAdjustment,
                settings = settings.value,
                globalRefundFeatureEnabled = runtimeConfig.value.featureProductRefund
            )
                .onSuccess {
                    emitToast("Refund reversal recorded in ledger for ${order.orderNumber}.")
                }.onFailure { err ->
                    emitToast(err.message ?: "Unable to process refund.")
                }
        }
    }

    fun reconcileCodCash(order: OrderEntity, collectedAmount: java.math.BigDecimal) {
        viewModelScope.launch(safeExceptionHandler) {
            repo.reconcileCodCash(order, collectedAmount)
                .onSuccess { updated ->
                    emitToast(
                        if (updated.cashReconciled) "COD cash matched for ${order.orderNumber}."
                        else "COD mismatch flagged for ${order.orderNumber} — check ledger."
                    )
                }.onFailure { err ->
                    emitToast(err.message ?: "Unable to reconcile COD cash.")
                }
        }
    }

    fun refreshCacheV2Pricing(reason: String = "Manual cache_v2 refresh") {
        _cacheV2Status.value = com.example.system.CacheVersionManager.invalidatePricingCache(getApplication(), reason)
        emitToast("cache_v2 refreshed. Permanent ledger & order history preserved.")
    }

    // --- Modules 1, 2, 3 & 4: Per-Product Refund Toggle, 3-State Source Mode & Live Remote Config Sync ---

    fun setProductRefundEnabled(product: ProductEntity, enabled: Boolean) {
        val currentSettings = settings.value
        viewModelScope.launch(safeExceptionHandler) {
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            repo.updateProductRefundEnabled(
                product = product,
                enabled = enabled,
                settings = currentSettings,
                globalRefundFeatureEnabled = runtimeConfig.value.featureProductRefund,
                bearerToken = token
            ).onSuccess {
                val label = if (enabled) "ON (Refundable)" else "OFF (Non-Refundable)"
                emitToast("${product.title}: Product Refund set to $label")
            }.onFailure { err ->
                emitToast(err.message ?: "Unable to update refund setting.")
            }
        }
    }

    fun checkPendingOrdersForProduct(
        product: ProductEntity,
        onResult: (com.example.data.repository.PendingOrderCheckResult) -> Unit
    ) {
        viewModelScope.launch(safeExceptionHandler) {
            val check = repo.checkPendingOrdersForProduct(product)
            onResult(check)
        }
    }

    fun setProductSourceMode(
        product: ProductEntity,
        targetMode: com.example.data.repository.ProductSourceMode
    ) {
        val currentSettings = settings.value
        val cfg = runtimeConfig.value
        viewModelScope.launch(safeExceptionHandler) {
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            repo.updateProductSourceMode(
                product = product,
                targetMode = targetMode,
                settings = currentSettings,
                resellFlagEnabled = cfg.featureResellMode,
                myProductFlagEnabled = cfg.featureMyProductMode,
                bearerToken = token
            ).onSuccess {
                _cacheV2Status.value = com.example.system.CacheVersionManager.invalidatePricingCache(
                    getApplication(),
                    "Source mode changed to ${targetMode.code} for ${product.title}"
                )
                emitToast("${product.title}: Source Mode set to ${targetMode.label}")
            }.onFailure { err ->
                emitToast(err.message ?: "Unable to update source mode.")
            }
        }
    }

    fun setFeatureMyProductMode(enabled: Boolean) {
        updateRuntimeConfigFlag(
            label = "My Product",
            flagKey = "feature_my_product_mode",
            sourceArea = "Account",
            enabled = enabled
        ) { prev, next -> prev.copy(featureMyProductMode = next) }
    }

    fun setFeatureResellMode(enabled: Boolean) {
        updateRuntimeConfigFlag(
            label = "Resell Product",
            flagKey = "feature_resell_mode",
            sourceArea = "Account",
            enabled = enabled
        ) { prev, next -> prev.copy(featureResellMode = next) }
    }

    fun clearRefundSettingFeedback() {
        _refundSettingUiState.value = _refundSettingUiState.value.copy(
            lastSuccessMessage = null,
            lastErrorMessage = null
        )
    }

    fun setFeatureProductRefundEnabled(enabled: Boolean) {
        if (_refundSettingUiState.value.isSaving) {
            emitToast("Please wait — saving Product Refund setting...")
            return
        }
        val currentSettings = settings.value
        if (!currentSettings.isLoggedIn) {
            _refundSettingUiState.value = RefundSettingUiState(
                isSaving = false,
                lastErrorMessage = "Please sign in to change Product Refund settings."
            )
            emitToast("Please sign in to change Product Refund settings.")
            return
        }

        viewModelScope.launch(safeExceptionHandler) {
            val previous = RuntimeAppConfig.fromJson(currentSettings.runtimeConfigJson)
            val previousJson = previous.toJson()
            val previousSyncState = _remoteConfigSyncState.value
            val previousLabel = if (previous.featureProductRefund) "ON" else "OFF"
            val updatedDraft = previous.copy(featureProductRefund = enabled)
            val nextConfig = com.example.system.RemoteConfigSyncManager.buildAdminPublishedConfig(previous, updatedDraft)
            val json = nextConfig.toJson()
            val statusLabel = if (enabled) "ON" else "OFF"
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            val hasRemoteApi = currentSettings.websiteApiBaseUrl.isNotBlank() && token.isNotBlank()

            // Optimistic UI update: apply immediately across Account Page, Settings, Admin Panel, Orders & Product Detail
            _refundSettingUiState.value = RefundSettingUiState(isSaving = true)
            prefs.setRuntimeConfigJson(json)

            try {
                if (hasRemoteApi) {
                    val res = com.example.website.WebsiteControlApiClient.pushJsonToAdminApi(
                        baseUrl = currentSettings.websiteApiBaseUrl,
                        endpointPath = "/api/config/remote",
                        bearerToken = token,
                        jsonBody = json,
                        method = "PUT"
                    )
                    if (!res.success) {
                        // Rollback optimistic change on backend rejection/failure
                        prefs.setRuntimeConfigJson(previousJson)
                        _remoteConfigSyncState.value = previousSyncState
                        _refundSettingUiState.value = RefundSettingUiState(
                            isSaving = false,
                            lastErrorMessage = "Could not save to backend (${res.message}). Reverted to $previousLabel."
                        )
                        emitToast("Product Refund update failed — reverted to $previousLabel.")
                        return@launch
                    }
                }

                repo.saveConfigCheckpoint(
                    summary = "Product Refund set to $statusLabel (Settings)",
                    commandText = "feature_product_refund=$enabled at ${nextConfig.updatedAt}",
                    configJson = json,
                    verifiedPassed = true
                )
                _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.Synced(
                    version = nextConfig.configVersion,
                    updatedAt = nextConfig.updatedAt,
                    sourceLabel = if (hasRemoteApi) "Live CMS" else "Local Cache"
                )
                val msg = if (hasRemoteApi) {
                    "Product Refund saved as $statusLabel and synced with backend (v${nextConfig.configVersion})."
                } else {
                    "Product Refund saved locally as $statusLabel (v${nextConfig.configVersion}). Connect HTTPS API to sync with server."
                }
                _refundSettingUiState.value = RefundSettingUiState(
                    isSaving = false,
                    lastSuccessMessage = msg
                )
                val syncNote = if (hasRemoteApi) "Synced to server" else "Saved locally"
                emitToast("Product Refund: $statusLabel • $syncNote")
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                // Rollback optimistic change on unexpected persistence/network exception
                prefs.setRuntimeConfigJson(previousJson)
                _remoteConfigSyncState.value = previousSyncState
                _refundSettingUiState.value = RefundSettingUiState(
                    isSaving = false,
                    lastErrorMessage = "Update failed (${e.message ?: "unexpected error"}). Reverted to $previousLabel."
                )
                emitToast("Product Refund update failed — reverted to $previousLabel.")
            }
        }
    }

    private fun updateRuntimeConfigFlag(
        label: String,
        flagKey: String,
        sourceArea: String,
        enabled: Boolean,
        mutate: (RuntimeAppConfig, Boolean) -> RuntimeAppConfig
    ) {
        val currentSettings = settings.value
        if (!currentSettings.isLoggedIn) {
            emitToast("Please sign in to change $label settings.")
            return
        }
        viewModelScope.launch(safeExceptionHandler) {
            val previous = RuntimeAppConfig.fromJson(currentSettings.runtimeConfigJson)
            val updatedDraft = mutate(previous, enabled)
            val nextConfig = com.example.system.RemoteConfigSyncManager.buildAdminPublishedConfig(previous, updatedDraft)
            val json = nextConfig.toJson()
            prefs.setRuntimeConfigJson(json)
            repo.saveConfigCheckpoint(
                summary = "$label set to ${if (enabled) "ON" else "OFF"} ($sourceArea)",
                commandText = "$flagKey=$enabled at ${nextConfig.updatedAt}",
                configJson = json,
                verifiedPassed = true
            )
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            var syncNote = "Saved locally"
            if (currentSettings.websiteApiBaseUrl.isNotBlank() && token.isNotBlank()) {
                val res = com.example.website.WebsiteControlApiClient.pushJsonToAdminApi(
                    baseUrl = currentSettings.websiteApiBaseUrl,
                    endpointPath = "/api/config/remote",
                    bearerToken = token,
                    jsonBody = json,
                    method = "PUT"
                )
                syncNote = if (res.success) "Synced to server" else "Saved locally (sync pending)"
            }
            _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.Synced(
                version = nextConfig.configVersion,
                updatedAt = nextConfig.updatedAt,
                sourceLabel = if (syncNote == "Synced to server") "Live CMS" else "Local Cache"
            )
            emitToast("$label: ${if (enabled) "ON" else "OFF"} • $syncNote")
        }
    }

    fun syncRemoteConfig(manual: Boolean = false) {
        val currentSettings = settings.value
        val localConfig = RuntimeAppConfig.fromJson(currentSettings.runtimeConfigJson)
        val baseUrl = currentSettings.websiteApiBaseUrl.trim()
        if (baseUrl.isBlank()) {
            _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.Synced(
                version = localConfig.configVersion,
                updatedAt = localConfig.updatedAt,
                sourceLabel = "Local Cache"
            )
            if (manual) {
                emitToast("Using local config v${localConfig.configVersion}. Connect HTTPS API in Website Control for cloud sync.")
            }
            return
        }
        viewModelScope.launch(safeExceptionHandler) {
            _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.Syncing
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            val fetchRes = com.example.system.RemoteConfigSyncManager.fetchRemoteConfigJson(baseUrl, token)
            fetchRes.onSuccess { rawJson ->
                when (
                    val eval = com.example.system.RemoteConfigSyncManager.evaluateRemotePayload(
                        rawJson = rawJson,
                        localConfig = localConfig,
                        appVersionCode = BuildConfig.VERSION_CODE
                    )
                ) {
                    is com.example.system.RemoteConfigEvaluation.ApplyUpdate -> {
                        val newJson = eval.config.toJson()
                        prefs.setRuntimeConfigJson(newJson)
                        repo.saveConfigCheckpoint(
                            summary = "Remote Config Sync v${eval.config.configVersion}",
                            commandText = "Synced from HTTPS CMS",
                            configJson = newJson,
                            verifiedPassed = true
                        )
                        _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.Synced(
                            version = eval.config.configVersion,
                            updatedAt = eval.config.updatedAt,
                            sourceLabel = "Live CMS"
                        )
                        emitToast("Live configuration updated to v${eval.config.configVersion}")
                    }
                    is com.example.system.RemoteConfigEvaluation.UpToDate -> {
                        _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.Synced(
                            version = eval.currentVersion,
                            updatedAt = localConfig.updatedAt,
                            sourceLabel = "Live CMS"
                        )
                        if (manual) emitToast("Configuration is up to date (v${eval.currentVersion}).")
                    }
                    is com.example.system.RemoteConfigEvaluation.Rejected -> {
                        _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.OfflineFallback(
                            cachedVersion = localConfig.configVersion,
                            reason = eval.reason
                        )
                        if (manual) emitToast(eval.reason)
                    }
                }
            }.onFailure { err ->
                val reason = err.message ?: "Network unavailable"
                _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.OfflineFallback(
                    cachedVersion = localConfig.configVersion,
                    reason = reason
                )
                if (manual) emitToast("Offline fallback (v${localConfig.configVersion}): $reason")
            }
        }
    }

    fun publishRemoteConfigFromAdmin(nextDraft: RuntimeAppConfig) {
        val currentSettings = settings.value
        val access = com.example.data.repository.ProductRbacPolicy.canMutateProductConfig(
            isLoggedIn = currentSettings.isLoggedIn,
            userRole = currentSettings.userRole,
            ownerAccessEnabled = currentSettings.showWebsiteControlFlag
        )
        if (access is com.example.data.repository.ProductAccessDecision.Denied) {
            emitToast(access.reason)
            return
        }
        viewModelScope.launch(safeExceptionHandler) {
            val previous = RuntimeAppConfig.fromJson(currentSettings.runtimeConfigJson)
            val published = com.example.system.RemoteConfigSyncManager.buildAdminPublishedConfig(previous, nextDraft)
            when (val valid = com.example.system.RuntimeConfigValidator.validate(published)) {
                is com.example.system.ConfigValidationResult.Invalid -> {
                    emitToast(valid.reasons.joinToString("; "))
                    return@launch
                }
                com.example.system.ConfigValidationResult.Valid -> Unit
            }
            val json = published.toJson()
            prefs.setRuntimeConfigJson(json)
            repo.saveConfigCheckpoint(
                summary = "Admin Published Config v${published.configVersion}",
                commandText = "Published at ${published.updatedAt}",
                configJson = json,
                verifiedPassed = true
            )
            val token = com.example.website.SecureTokenStore.decrypt(currentSettings.encryptedApiToken)
            var sourceLabel = "Local Cache"
            if (currentSettings.websiteApiBaseUrl.isNotBlank() && token.isNotBlank()) {
                val res = com.example.website.WebsiteControlApiClient.pushJsonToAdminApi(
                    baseUrl = currentSettings.websiteApiBaseUrl,
                    endpointPath = "/api/config/remote",
                    bearerToken = token,
                    jsonBody = json,
                    method = "PUT"
                )
                if (res.success) sourceLabel = "Live CMS"
            }
            _remoteConfigSyncState.value = com.example.system.RemoteConfigSyncState.Synced(
                version = published.configVersion,
                updatedAt = published.updatedAt,
                sourceLabel = sourceLabel
            )
            emitToast("Published config v${published.configVersion} ($sourceLabel)")
        }
    }

    // Separate Split Profile, GST Privacy & Admin-Only Reporting Integration
    val splitTaxConfig: StateFlow<com.example.gstsplit.SplitTaxConfig> = splitTaxRepo.configFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.gstsplit.SplitTaxConfig())

    val splitBusinessProfiles: StateFlow<List<com.example.gstsplit.BusinessProfileEntity>> =
        splitTaxRepo.observeAllBusinessProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val splitStudentProfiles: StateFlow<List<com.example.gstsplit.StudentProfileEntity>> =
        splitTaxRepo.observeAllStudentProfiles()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val splitSalesRecords: StateFlow<List<com.example.gstsplit.SalesRecordEntity>> =
        splitTaxRepo.observeAdminSalesRecords()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val splitPayoutLogs: StateFlow<List<com.example.gstsplit.PayoutCommissionLogEntity>> =
        splitTaxRepo.observeAdminPayoutLogs()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val splitGstBills: StateFlow<List<com.example.gstsplit.GstBillEntity>> =
        splitTaxRepo.observeAdminGstBills()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedSplitReportMonth = MutableStateFlow(com.example.gstsplit.SplitProfilePolicy.monthKeyFromMillis())
    val selectedSplitReportMonth: StateFlow<String> = _selectedSplitReportMonth.asStateFlow()

    val adminMonthlyGstBundle: StateFlow<com.example.gstsplit.MonthlyAdminGstBundle> = combine(
        selectedSplitReportMonth,
        splitSalesRecords,
        splitPayoutLogs,
        splitGstBills
    ) { month, sales, payouts, bills ->
        com.example.gstsplit.AdminGstReportGenerator.buildMonthlyBundle(month, sales, payouts, bills)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.example.gstsplit.AdminGstReportGenerator.buildMonthlyBundle(
            com.example.gstsplit.SplitProfilePolicy.monthKeyFromMillis(),
            emptyList(),
            emptyList(),
            emptyList()
        )
    )

    fun currentSplitRole(): com.example.gstsplit.SplitAccessRole =
        com.example.gstsplit.SplitAccessRole.fromSession(
            adminUnlocked = adminController.adminUnlocked.value,
            userRole = settings.value.userRole
        )

    private fun currentSplitUserId(): String =
        settings.value.userEmail.trim().lowercase().ifBlank { "local_user" }

    fun setSplitReportMonth(monthKey: String) {
        if (Regex("^\\d{4}-\\d{2}$").matches(monthKey)) {
            _selectedSplitReportMonth.value = monthKey
        } else {
            emitToast("Enter month as YYYY-MM (e.g., 2026-12)")
        }
    }

    fun updateSplitTaxFlags(
        splitSaveEnabled: Boolean,
        hideUserBills: Boolean,
        adminOnlyReports: Boolean
    ) {
        if (com.example.gstsplit.SplitAccessGuard.requireAdmin(currentSplitRole(), "split_tax_config").isFailure) {
            emitToast("Admin authentication required to change configuration flags.")
            return
        }
        viewModelScope.launch(safeExceptionHandler) {
            val updated = splitTaxRepo.updateConfigFlags(splitSaveEnabled, hideUserBills, adminOnlyReports)
            emitToast("Configuration updated (configVersion v${updated.configVersion})")
        }
    }

    fun resetSplitTaxToLegacyMode() {
        updateSplitTaxFlags(
            splitSaveEnabled = false,
            hideUserBills = false,
            adminOnlyReports = false
        )
    }

    fun exportAdminMonthlyGstCsv(): String? {
        val role = currentSplitRole()
        val cfg = splitTaxConfig.value
        if (!com.example.gstsplit.SplitAccessGuard.canReadAdminFinancials(role, cfg)) {
            emitToast("Access denied: GST reports are Admin-only.")
            return null
        }
        return com.example.gstsplit.AdminGstReportGenerator.exportMonthlyCsv(adminMonthlyGstBundle.value)
    }

    private suspend fun recordOrderInSplitTablesIfEnabled(
        order: OrderEntity,
        gstRatePercent: Int,
        isResellerOrder: Boolean
    ) {
        if (!splitTaxConfig.value.splitSaveEnabled) return
        val supplier = supplierProfile.value
        val profileType = when {
            supplier?.hasGst == false && supplier.enrolmentId.isNotBlank() ->
                com.example.gstsplit.SplitProfileType.STUDENT
            else -> com.example.gstsplit.SplitProfileType.BUSINESS
        }
        val activeGstin = if (profileType == com.example.gstsplit.SplitProfileType.BUSINESS) {
            supplier?.gstin.orEmpty()
        } else {
            ""
        }
        splitTaxRepo.recordOrderIntoSplitTables(
            order = order,
            userId = currentSplitUserId(),
            userName = supplier?.supplierName?.ifBlank { settings.value.userName } ?: settings.value.userName,
            profileType = profileType,
            businessGstin = activeGstin,
            buyerGstin = "",
            gstRatePercent = gstRatePercent,
            isResellerOrder = isResellerOrder
        )
    }
}
