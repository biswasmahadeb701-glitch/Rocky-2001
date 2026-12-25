package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SubhomDao {
    // Products
    @Query("SELECT * FROM products ORDER BY createdAtMillis DESC")
    fun observeAllProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    fun observeProductById(id: Long): Flow<ProductEntity?>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE stockQty <= :threshold ORDER BY stockQty ASC")
    fun observeLowStockProducts(threshold: Int = 5): Flow<List<ProductEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: ProductEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(products: List<ProductEntity>)

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProductById(id: Long)

    // 2-Day (48 hours) Out-of-Stock Auto-Delete Rule
    @Query("DELETE FROM products WHERE stockQty <= 0 AND outOfStockSinceMillis IS NOT NULL AND outOfStockSinceMillis <= :cutoffMillis")
    suspend fun purgeExpiredOutOfStockProducts(cutoffMillis: Long): Int

    @Query("SELECT COUNT(*) FROM products")
    suspend fun getProductCount(): Int

    // Cart
    @Query("SELECT * FROM cart_items ORDER BY id DESC")
    fun observeCartItems(): Flow<List<CartItemEntity>>

    @Query("SELECT * FROM cart_items WHERE productId = :productId AND selectedVariant = :variant LIMIT 1")
    suspend fun findCartItem(productId: Long, variant: String): CartItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCartItem(item: CartItemEntity)

    @Update
    suspend fun updateCartItem(item: CartItemEntity)

    @Query("DELETE FROM cart_items WHERE id = :id")
    suspend fun deleteCartItem(id: Long)

    @Query("DELETE FROM cart_items")
    suspend fun clearCart()

    // Orders
    @Query("SELECT * FROM orders ORDER BY createdAtMillis DESC")
    fun observeOrders(): Flow<List<OrderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrder(order: OrderEntity): Long

    @Update
    suspend fun updateOrder(order: OrderEntity)

    @Query("UPDATE orders SET orderStatus = :orderStatus WHERE orderNumber = :orderNumber")
    suspend fun updateOrderStatusByNumber(orderNumber: String, orderStatus: String)

    // Reviews
    @Query("SELECT * FROM reviews WHERE productId = :productId ORDER BY createdAtMillis DESC")
    fun observeReviewsForProduct(productId: Long): Flow<List<ReviewEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReview(review: ReviewEntity)

    // Supplier Onboarding
    @Query("SELECT * FROM supplier_profile WHERE id = 1")
    fun observeSupplierProfile(): Flow<SupplierProfileEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSupplierProfile(profile: SupplierProfileEntity)

    // Delivery Partners
    @Query("SELECT * FROM delivery_partners ORDER BY id DESC")
    fun observeDeliveryPartners(): Flow<List<DeliveryPartnerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeliveryPartner(partner: DeliveryPartnerEntity)

    @Update
    suspend fun updateDeliveryPartner(partner: DeliveryPartnerEntity)

    // Followed Shops / Mall
    @Query("SELECT * FROM followed_shops ORDER BY followersCount DESC")
    fun observeFollowedShops(): Flow<List<FollowedShopEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertShops(shops: List<FollowedShopEntity>)

    @Update
    suspend fun updateShop(shop: FollowedShopEntity)

    // Customer Inquiries
    @Query("SELECT * FROM inquiries ORDER BY createdAtMillis DESC")
    fun observeInquiries(): Flow<List<InquiryMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInquiry(inquiry: InquiryMessageEntity)

    @Update
    suspend fun updateInquiry(inquiry: InquiryMessageEntity)

    // Double-Entry Wallet Ledger
    @Query("SELECT * FROM wallet_ledger ORDER BY createdAtMillis DESC, id DESC")
    fun observeLedgerEntries(): Flow<List<WalletLedgerEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLedgerEntries(entries: List<WalletLedgerEntryEntity>): List<Long>

    @Query("SELECT COUNT(*) FROM wallet_ledger WHERE referenceOrderNumber = :orderNumber")
    suspend fun countLedgerEntriesForOrder(orderNumber: String): Int

    // App Update Audit History
    @Query("SELECT * FROM update_history ORDER BY checkedAtMillis DESC, id DESC")
    fun observeUpdateHistory(): Flow<List<AppUpdateRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUpdateRecord(record: AppUpdateRecordEntity)

    // Account Deletion & Personal Data Erasure
    @Query("DELETE FROM orders")
    suspend fun clearOrders()

    @Query("DELETE FROM reviews")
    suspend fun clearReviews()

    @Query("DELETE FROM supplier_profile")
    suspend fun clearSupplierProfile()

    @Query("DELETE FROM delivery_partners")
    suspend fun clearDeliveryPartners()

    @Query("DELETE FROM inquiries")
    suspend fun clearInquiries()

    @Query("DELETE FROM wallet_ledger")
    suspend fun clearWalletLedger()

    @Query("DELETE FROM update_history")
    suspend fun clearUpdateHistory()

    @Query("UPDATE products SET isWishlisted = 0, isShared = 0, sharedAtMillis = NULL, isViewed = 0, viewedAtMillis = NULL")
    suspend fun resetProductActivity()

    @Query("UPDATE followed_shops SET isFollowed = 0")
    suspend fun resetFollowedShops()

    // Media Assets (Photos, Videos, Audio)
    @Query("SELECT * FROM media_assets ORDER BY createdAtMillis DESC, id DESC")
    fun observeAllMediaAssets(): Flow<List<MediaAssetEntity>>

    @Query("SELECT * FROM media_assets WHERE isPublicPublished = 1 ORDER BY createdAtMillis DESC, id DESC")
    fun observePublicMediaAssets(): Flow<List<MediaAssetEntity>>

    @Query("SELECT * FROM media_assets WHERE productId = :productId AND isPublicPublished = 1 ORDER BY createdAtMillis DESC, id DESC")
    fun observeMediaForProduct(productId: Long): Flow<List<MediaAssetEntity>>

    @Query("SELECT * FROM media_assets WHERE productId = :productId ORDER BY createdAtMillis DESC, id DESC")
    fun observeAllMediaForProduct(productId: Long): Flow<List<MediaAssetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaAsset(asset: MediaAssetEntity): Long

    @Update
    suspend fun updateMediaAsset(asset: MediaAssetEntity)

    @Query("DELETE FROM media_assets WHERE id = :id")
    suspend fun deleteMediaAssetById(id: Long)

    @Query("UPDATE media_assets SET productId = :productId, isPublicPublished = 1 WHERE id IN (:ids)")
    suspend fun linkMediaAssetsToProduct(ids: List<Long>, productId: Long)

    @Query("UPDATE media_assets SET productId = :productId, isPublicPublished = 0 WHERE id IN (:ids)")
    suspend fun linkDraftMediaToProduct(ids: List<Long>, productId: Long)

    @Query("UPDATE media_assets SET isPublicPublished = 1 WHERE id IN (:ids)")
    suspend fun publishMediaAssets(ids: List<Long>)

    @Query("DELETE FROM media_assets")
    suspend fun clearMediaAssets()

    // Resell Products
    @Query("SELECT * FROM resell_products ORDER BY updatedAtMillis DESC, id DESC")
    fun observeResellProducts(): Flow<List<ResellProductEntity>>

    @Query("SELECT * FROM resell_products WHERE productId = :productId LIMIT 1")
    fun observeResellProductByProductId(productId: Long): Flow<ResellProductEntity?>

    @Query("SELECT * FROM resell_products WHERE productId = :productId LIMIT 1")
    suspend fun getResellProductByProductId(productId: Long): ResellProductEntity?

    @Query("SELECT * FROM resell_products WHERE id = :id LIMIT 1")
    suspend fun getResellProductById(id: Long): ResellProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertResellProduct(item: ResellProductEntity): Long

    @Update
    suspend fun updateResellProduct(item: ResellProductEntity)

    @Query("DELETE FROM resell_products WHERE id = :id")
    suspend fun deleteResellProductById(id: Long)

    @Query("DELETE FROM resell_products")
    suspend fun clearResellProducts()

    // Resell Orders & Profit Tracking
    @Query("SELECT * FROM resell_orders ORDER BY createdAtMillis DESC, id DESC")
    fun observeResellOrders(): Flow<List<ResellOrderEntity>>

    @Query("SELECT * FROM resell_orders WHERE orderNumber = :orderNumber")
    suspend fun getResellOrdersByOrderNumber(orderNumber: String): List<ResellOrderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertResellOrder(order: ResellOrderEntity): Long

    @Update
    suspend fun updateResellOrder(order: ResellOrderEntity)

    @Query("DELETE FROM resell_orders")
    suspend fun clearResellOrders()

    // System Health & Self-Healing Audit Logs
    @Query("SELECT * FROM system_health_logs ORDER BY createdAtMillis DESC, id DESC LIMIT 120")
    fun observeSystemHealthLogs(): Flow<List<SystemHealthLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSystemHealthLog(log: SystemHealthLogEntity): Long

    @Update
    suspend fun updateSystemHealthLog(log: SystemHealthLogEntity)

    @Query("DELETE FROM system_health_logs WHERE id NOT IN (SELECT id FROM system_health_logs ORDER BY createdAtMillis DESC, id DESC LIMIT 200)")
    suspend fun trimOldHealthLogs()

    // Runtime Config Checkpoints & Rollback History
    @Query("SELECT * FROM config_checkpoints ORDER BY versionNumber DESC, id DESC LIMIT 50")
    fun observeConfigCheckpoints(): Flow<List<ConfigCheckpointEntity>>

    @Query("SELECT * FROM config_checkpoints WHERE isActive = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getActiveConfigCheckpoint(): ConfigCheckpointEntity?

    @Query("SELECT COALESCE(MAX(versionNumber), 0) FROM config_checkpoints")
    suspend fun getMaxCheckpointVersion(): Int

    @Query("UPDATE config_checkpoints SET isActive = 0")
    suspend fun clearActiveCheckpoints()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConfigCheckpoint(checkpoint: ConfigCheckpointEntity): Long

    @Query("UPDATE config_checkpoints SET isActive = 1 WHERE id = :checkpointId")
    suspend fun markCheckpointActive(checkpointId: Long)

    // Reseller Bank Details & Payment Information
    @Query("SELECT * FROM reseller_bank_details WHERE id = 1 LIMIT 1")
    fun observeResellerBankDetails(): Flow<ResellerBankDetailsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertResellerBankDetails(details: ResellerBankDetailsEntity)

    @Query("DELETE FROM reseller_bank_details")
    suspend fun clearResellerBankDetails()

    // Direct Fund Transfer Transactions
    @Query("SELECT * FROM direct_payout_transactions ORDER BY createdAtMillis DESC, id DESC")
    fun observeDirectPayoutTransactions(): Flow<List<DirectPayoutTransactionEntity>>

    @Query("SELECT * FROM direct_payout_transactions WHERE transactionId = :transactionId LIMIT 1")
    suspend fun getDirectPayoutByTransactionId(transactionId: String): DirectPayoutTransactionEntity?

    @Query("SELECT * FROM direct_payout_transactions WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getDirectPayoutByIdempotencyKey(key: String): DirectPayoutTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDirectPayout(tx: DirectPayoutTransactionEntity): Long

    @Update
    suspend fun updateDirectPayout(tx: DirectPayoutTransactionEntity)

    @Query("DELETE FROM direct_payout_transactions")
    suspend fun clearDirectPayoutTransactions()

    // Order Snapshot Lookup
    @Query("SELECT * FROM orders WHERE orderNumber = :orderNumber LIMIT 1")
    suspend fun getOrderByNumber(orderNumber: String): OrderEntity?

    @Query("SELECT * FROM orders ORDER BY createdAtMillis DESC")
    suspend fun getAllOrdersList(): List<OrderEntity>

    @Query("SELECT * FROM resell_orders WHERE productId = :productId ORDER BY createdAtMillis DESC")
    suspend fun getResellOrdersForProduct(productId: Long): List<ResellOrderEntity>

    // Pricing & Source Audit Trail (immutable)
    @Query("SELECT * FROM pricing_audit_logs ORDER BY createdAtMillis DESC, id DESC LIMIT 200")
    fun observePricingAuditLogs(): Flow<List<PricingAuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPricingAuditLog(log: PricingAuditLogEntity): Long
}
