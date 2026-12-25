package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val description: String,
    val category: String,
    val supplierName: String,
    val supplierGstVerified: Boolean = true,
    val basePriceInr: Double,
    val discountPercent: Int,
    val sellingPriceInr: Double,
    val defaultMarginInr: Double = 200.0,
    val gstRatePercent: Int = 12,
    val stockQty: Int,
    val outOfStockSinceMillis: Long? = null, // Auto-removed if > 48h (2 days) at 0 stock
    val isInternationalShipping: Boolean = true,
    val drawableKey: String = "saree", // "saree", "jewelry", "accessories", "banner"
    val customImageUri: String? = null,
    val rating: Double = 4.5,
    val reviewCount: Int = 42,
    val isWishlisted: Boolean = false,
    val isShared: Boolean = false,
    val sharedAtMillis: Long? = null,
    val isViewed: Boolean = false,
    val viewedAtMillis: Long? = null,
    val variantsCsv: String = "Free Size,Magenta/Gold",
    val specifications: String = "",
    val tagsCsv: String = "",
    val isLiveSalePinned: Boolean = false,
    val isPublicPublished: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(name = "source_type", defaultValue = "DROPSHIP")
    val sourceType: String = "DROPSHIP",
    @androidx.room.ColumnInfo(name = "base_price", defaultValue = "0.0")
    val basePrice: Double = 0.0,
    @androidx.room.ColumnInfo(name = "reseller_margin", defaultValue = "0.0")
    val resellerMargin: Double = 0.0,
    @androidx.room.ColumnInfo(name = "delivery_charge", defaultValue = "0.0")
    val deliveryCharge: Double = 0.0,
    @androidx.room.ColumnInfo(name = "delivery_markup", defaultValue = "0.0")
    val deliveryMarkup: Double = 0.0,
    @androidx.room.ColumnInfo(name = "emergency_charge", defaultValue = "0.0")
    val emergencyCharge: Double = 0.0,
    @androidx.room.ColumnInfo(name = "fulfillment_mode", defaultValue = "PARTNER")
    val fulfillmentMode: String = "PARTNER",
    @androidx.room.ColumnInfo(name = "is_active", defaultValue = "1")
    val isActive: Boolean = true,
    @androidx.room.ColumnInfo(name = "owner_commission_rate_percent", defaultValue = "10.0")
    val ownerCommissionRatePercent: Double = 10.0,
    @androidx.room.ColumnInfo(name = "refund_enabled", defaultValue = "1")
    val refundEnabled: Boolean = true,
    @androidx.room.ColumnInfo(name = "source_mode", defaultValue = "resell")
    val sourceMode: String = "resell" // "resell" | "my_product" | "off"
)

@Entity(tableName = "cart_items")
data class CartItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val productTitle: String,
    val unitPriceInr: Double,
    val resellerMarginInr: Double = 0.0,
    val selectedVariant: String,
    val quantity: Int = 1,
    val drawableKey: String = "saree",
    val customImageUri: String? = null,
    val gstRatePercent: Int = 12
)

@Entity(tableName = "orders")
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orderNumber: String,
    val itemsSummary: String,
    val subtotalInr: Double,
    val gstAmountInr: Double,
    val totalAmountInr: Double,
    val paymentMethod: String, // "UPI", "COD"
    val paymentStatus: String, // "VERIFIED_PAID", "COD_PENDING", "REFUNDED"
    val orderStatus: String,   // "Confirmed", "Packed", "Shipped", "Out for Delivery", "Delivered", "Return Requested"
    val shippingAddress: String,
    val shippingScope: String = "Domestic (India)", // or "International"
    val deliveryPartnerName: String = "Mahadev Rajlaxmi Biswas",
    val gstInvoiceNumber: String,
    val sellerGstinOrEid: String = "19AABCM1234F1Z5",
    val createdAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(name = "source_type", defaultValue = "DROPSHIP")
    val sourceType: String = "DROPSHIP",
    @androidx.room.ColumnInfo(name = "fulfillment_mode", defaultValue = "PARTNER")
    val fulfillmentMode: String = "PARTNER",
    @androidx.room.ColumnInfo(name = "base_price_snapshot", defaultValue = "0.0")
    val basePriceSnapshot: Double = 0.0,
    @androidx.room.ColumnInfo(name = "reseller_margin_snapshot", defaultValue = "0.0")
    val resellerMarginSnapshot: Double = 0.0,
    @androidx.room.ColumnInfo(name = "delivery_charge_snapshot", defaultValue = "0.0")
    val deliveryChargeSnapshot: Double = 0.0,
    @androidx.room.ColumnInfo(name = "delivery_markup_snapshot", defaultValue = "0.0")
    val deliveryMarkupSnapshot: Double = 0.0,
    @androidx.room.ColumnInfo(name = "emergency_charge_snapshot", defaultValue = "0.0")
    val emergencyChargeSnapshot: Double = 0.0,
    @androidx.room.ColumnInfo(name = "supplier_amount", defaultValue = "0.0")
    val supplierAmount: Double = 0.0,
    @androidx.room.ColumnInfo(name = "owner_earning", defaultValue = "0.0")
    val ownerEarning: Double = 0.0,
    @androidx.room.ColumnInfo(name = "reseller_earning", defaultValue = "0.0")
    val resellerEarning: Double = 0.0,
    @androidx.room.ColumnInfo(name = "delivery_partner_earning", defaultValue = "0.0")
    val deliveryPartnerEarning: Double = 0.0,
    @androidx.room.ColumnInfo(name = "payment_release_status", defaultValue = "PENDING")
    val paymentReleaseStatus: String = "PENDING",
    @androidx.room.ColumnInfo(name = "delivery_verification_status", defaultValue = "UNVERIFIED")
    val deliveryVerificationStatus: String = "UNVERIFIED",
    @androidx.room.ColumnInfo(name = "return_window_end_at")
    val returnWindowEndAt: Long? = null,
    @androidx.room.ColumnInfo(name = "delivery_otp_hash", defaultValue = "")
    val deliveryOtpHash: String = "",
    @androidx.room.ColumnInfo(name = "proof_of_delivery_ref", defaultValue = "")
    val proofOfDeliveryRef: String = "",
    @androidx.room.ColumnInfo(name = "delivered_at_millis")
    val deliveredAtMillis: Long? = null,
    @androidx.room.ColumnInfo(name = "cash_collected_inr", defaultValue = "0.0")
    val cashCollectedInr: Double = 0.0,
    @androidx.room.ColumnInfo(name = "cash_reconciled", defaultValue = "0")
    val cashReconciled: Boolean = false,
    @androidx.room.ColumnInfo(name = "refund_enabled_snapshot", defaultValue = "1")
    val refundEnabledSnapshot: Boolean = true
)

@Entity(tableName = "reviews")
data class ReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val reviewerName: String,
    val rating: Int,
    val comment: String,
    val photoUri: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "supplier_profile")
data class SupplierProfileEntity(
    @PrimaryKey val id: Int = 1,
    val hasGst: Boolean = true,
    val gstin: String = "",
    val enrolmentId: String = "",
    val panNumber: String = "",
    val businessName: String = "",
    val supplierName: String = "",
    val mobile: String = "",
    val email: String = "",
    val pickupAddress: String = "",
    val internationalExportEnabled: Boolean = true,
    val bankAccountNumber: String = "",
    val ifscCode: String = "",
    val upiId: String = "",
    val verificationStatus: String = "Incomplete", // "Incomplete", "Verified"
    val completedStep: Int = 0
)

@Entity(tableName = "delivery_partners")
data class DeliveryPartnerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val fullName: String,
    val phone: String,
    val vehicleType: String,
    val licenseNumber: String,
    val servicePincodes: String,
    val isAvailable: Boolean = true,
    val codCollectedInr: Double = 0.0,
    val photoUri: String? = null,
    val upiId: String = "",
    val bankAccountHolderName: String = "",
    val ifscCode: String = "",
    val bankAccountNumber: String = ""
)

@Entity(tableName = "followed_shops")
data class FollowedShopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val shopName: String,
    val category: String,
    val city: String,
    val rating: Double,
    val followersCount: Int,
    val isGstVerified: Boolean = true,
    val isFollowed: Boolean = true
)

@Entity(tableName = "inquiries")
data class InquiryMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val customerName: String,
    val message: String,
    val reply: String? = null,
    val channel: String = "In-App",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "wallet_ledger",
    indices = [androidx.room.Index(value = ["idempotencyKey"], unique = true)]
)
data class WalletLedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val idempotencyKey: String,
    val accountType: String, // "PAYMENT_RECEIVABLE", "SELLER_WALLET", "RESELLER_WALLET", "TAX_GST", "TAX_TCS_TDS"
    val entryType: String,   // "DEBIT" or "CREDIT"
    val amountInr: Double,
    val gstComponentInr: Double = 0.0,
    val tcsComponentInr: Double = 0.0,
    val tdsComponentInr: Double = 0.0,
    val referenceOrderNumber: String,
    val description: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(name = "transaction_id", defaultValue = "")
    val transactionId: String = "",
    @androidx.room.ColumnInfo(name = "beneficiary_id", defaultValue = "SYSTEM")
    val beneficiaryId: String = "SYSTEM",
    @androidx.room.ColumnInfo(name = "beneficiary_type", defaultValue = "PLATFORM")
    val beneficiaryType: String = "PLATFORM",
    @androidx.room.ColumnInfo(name = "transaction_type", defaultValue = "LEGACY")
    val transactionType: String = "LEGACY",
    @androidx.room.ColumnInfo(name = "status", defaultValue = "POSTED")
    val status: String = "POSTED",
    @androidx.room.ColumnInfo(name = "reference_id", defaultValue = "")
    val referenceId: String = "",
    @androidx.room.ColumnInfo(name = "related_party_info", defaultValue = "")
    val relatedPartyInfo: String = ""
)

@Entity(tableName = "update_history")
data class AppUpdateRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val versionCode: Int,
    val versionName: String,
    val releaseChannel: String,
    val sha256: String,
    val releaseNotes: String,
    val status: String, // "DETECTED", "VERIFIED", "INSTALL_LAUNCHED", "REJECTED", "UP_TO_DATE"
    val checkedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "media_assets")
data class MediaAssetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long? = null,
    val mediaType: String, // "PHOTO", "VIDEO", "AUDIO"
    val fileName: String,
    val mimeType: String,
    val localUri: String,
    val fileSizeBytes: Long,
    val durationMs: Long = 0L,
    val status: String = "UPLOADED", // "QUEUED", "UPLOADING", "UPLOADED", "FAILED", "CANCELLED"
    val progressPercent: Int = 100,
    val errorMessage: String? = null,
    val isPublicPublished: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "resell_products",
    indices = [
        androidx.room.Index(value = ["productId"], unique = true),
        androidx.room.Index(value = ["shareCode"], unique = true)
    ]
)
data class ResellProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val productTitle: String,
    val productCategory: String,
    val supplierName: String,
    val originalPriceInr: Double,
    val profitMarginInr: Double,
    val finalResellPriceInr: Double,
    val drawableKey: String = "saree",
    val customImageUri: String? = null,
    val gstRatePercent: Int = 12,
    val shareCode: String,
    val resellLink: String,
    val isPublished: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "resell_orders",
    indices = [androidx.room.Index(value = ["orderNumber"])]
)
data class ResellOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val resellProductId: Long,
    val productId: Long,
    val orderNumber: String,
    val productTitle: String,
    val selectedVariant: String = "Standard",
    val quantity: Int = 1,
    val originalUnitPriceInr: Double,
    val profitMarginInr: Double,
    val finalResellUnitPriceInr: Double,
    val totalProfitInr: Double,
    val paymentMethod: String, // "UPI" or "COD"
    val orderStatus: String,   // "Confirmed", "Packed", "Shipped", "Out for Delivery", "Delivered", "Return Requested"
    val profitStatus: String,  // "PENDING", "CREDITED", "CANCELLED"
    val customerAddress: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val settledAtMillis: Long? = null
)

@Entity(tableName = "system_health_logs")
data class SystemHealthLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val severity: String, // "INFO", "WARNING", "CRITICAL"
    val category: String, // "UI", "DATABASE", "NETWORK", "API", "AUTH", "SECURITY", "PERFORMANCE", "UPDATE", "STORAGE"
    val source: String,
    val issue: String,
    val rootCause: String,
    val repairAction: String,
    val verificationStatus: String = "VERIFIED", // "VERIFIED", "FAILED", "ROLLED_BACK", "PENDING"
    val aiDiagnosis: String? = null,
    val rolledBack: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "config_checkpoints")
data class ConfigCheckpointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val versionNumber: Int,
    val summary: String,
    val commandText: String,
    val configJson: String,
    val verifiedPassed: Boolean = true,
    val isActive: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "website_infra_records")
data class WebsiteInfraEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val recordType: String, // "DOMAIN", "HOSTING", "SSL"
    val serviceName: String,
    val providerName: String,
    val planOrAccountInfo: String = "",
    val registrationDateIso: String = "", // yyyy-MM-dd or empty when unconfigured
    val expiryDateIso: String = "",       // yyyy-MM-dd or empty when unconfigured
    val renewalStatus: String = "Active", // "Active", "Auto-Renew", "Pending Renewal", "Expired", "Not Configured"
    val autoRenewEnabled: Boolean = false,
    val notes: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "expiry_alert_history",
    indices = [androidx.room.Index(value = ["dedupKey"], unique = true)]
)
data class ExpiryAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dedupKey: String,
    val infraId: Long,
    val serviceType: String,
    val serviceName: String,
    val thresholdDays: Int,
    val daysRemaining: Int,
    val messageEn: String,
    val messageBn: String,
    val channel: String = "PUSH+VOICE",
    val acknowledged: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "website_backups")
data class WebsiteBackupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val backupType: String = "LOCAL_SNAPSHOT", // "LOCAL_SNAPSHOT", "REMOTE_API"
    val filePath: String = "",
    val sizeBytes: Long = 0L,
    val includedSections: String = "",
    val checksumSha256: String = "",
    val createdBy: String = "Admin",
    val status: String = "COMPLETED",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "website_form_fields")
data class WebsiteFormFieldEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val formName: String,
    val fieldLabel: String,
    val fieldType: String = "TEXT", // "TEXT", "PHONE", "EMAIL", "NUMBER", "TEXTAREA", "SELECT"
    val placeholder: String = "",
    val isRequired: Boolean = true,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "deployment_records")
data class DeploymentRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val workflowFile: String,
    val workflowTitle: String,
    val targetBranchOrTrack: String,
    val status: String, // "DISPATCHED", "IN_PROGRESS", "SUCCESS", "FAILED", "CANCELLED"
    val githubRunId: Long = 0L,
    val htmlUrl: String = "",
    val triggeredBy: String,
    val summary: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "admin_users",
    indices = [androidx.room.Index(value = ["email"], unique = true)]
)
data class AdminUserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val displayName: String,
    val email: String,
    val role: String, // "SUPER_ADMIN", "CONTENT_EDITOR", "ORDER_MANAGER", "VIEWER"
    val pinHash: String = "",
    val isActive: Boolean = true,
    val twoFactorEnabled: Boolean = false,
    val lastLoginMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "reseller_bank_details")
data class ResellerBankDetailsEntity(
    @PrimaryKey val id: Int = 1,
    val accountHolderName: String,
    val ifscCode: String,
    val encryptedAccountNumber: String,
    val accountNumberLast4: String,
    val encryptedUpiId: String,
    val upiIdDisplay: String,
    val verificationStatus: String = "SAVED",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "direct_payout_transactions",
    indices = [
        androidx.room.Index(value = ["idempotencyKey"], unique = true),
        androidx.room.Index(value = ["transactionId"], unique = true)
    ]
)
data class DirectPayoutTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val transactionId: String,
    val providerReferenceId: String = "",
    val idempotencyKey: String,
    val userRole: String, // "public_user" or "reseller"
    val amountInr: Double,
    val paymentMethod: String, // "BANK_TRANSFER" or "UPI"
    val destinationMasked: String, // NEVER full account number
    val status: String, // "SUCCESS", "PENDING", "FAILED"
    val failureReason: String = "",
    val walletDeducted: Boolean = false,
    val walletRefunded: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pricing_audit_logs",
    indices = [androidx.room.Index(value = ["productId"])]
)
data class PricingAuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: Long,
    val productTitle: String,
    val actorRole: String, // "OWNER" or "RESELLER"
    val fieldChanged: String, // e.g., "source_type", "base_price", "reseller_margin", "BLOCKED_BASE_PRICE_EDIT"
    val oldValue: String,
    val newValue: String,
    val outcome: String = "APPLIED", // "APPLIED" or "BLOCKED"
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(name = "actor_user_id", defaultValue = "")
    val actorUserId: String = ""
)



