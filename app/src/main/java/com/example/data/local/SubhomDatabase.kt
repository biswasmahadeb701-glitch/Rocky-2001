package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Database(
    entities = [
        ProductEntity::class,
        CartItemEntity::class,
        OrderEntity::class,
        ReviewEntity::class,
        SupplierProfileEntity::class,
        DeliveryPartnerEntity::class,
        FollowedShopEntity::class,
        InquiryMessageEntity::class,
        WalletLedgerEntryEntity::class,
        AppUpdateRecordEntity::class,
        MediaAssetEntity::class,
        ResellProductEntity::class,
        ResellOrderEntity::class,
        SystemHealthLogEntity::class,
        ConfigCheckpointEntity::class,
        WebsiteInfraEntity::class,
        ExpiryAlertEntity::class,
        WebsiteBackupEntity::class,
        WebsiteFormFieldEntity::class,
        DeploymentRecordEntity::class,
        AdminUserEntity::class,
        ResellerBankDetailsEntity::class,
        DirectPayoutTransactionEntity::class,
        PricingAuditLogEntity::class,
        com.example.gstsplit.BusinessProfileEntity::class,
        com.example.gstsplit.StudentProfileEntity::class,
        com.example.gstsplit.SalesRecordEntity::class,
        com.example.gstsplit.PayoutCommissionLogEntity::class,
        com.example.gstsplit.GstBillEntity::class,
        com.example.voicelock.EmergencyLockStateEntity::class
    ],
    version = 17,
    exportSchema = false
)
abstract class SubhomDatabase : RoomDatabase() {
    abstract fun subhomDao(): SubhomDao
    abstract fun productDao(): ProductDao
    abstract fun websiteControlDao(): WebsiteControlDao
    abstract fun splitDao(): com.example.gstsplit.SplitDao
    abstract fun emergencyLockDao(): com.example.voicelock.EmergencyLockDao

    companion object {
        @Volatile
        private var INSTANCE: SubhomDatabase? = null

        private val seedMutex = Mutex()

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `wallet_ledger` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `accountType` TEXT NOT NULL,
                        `entryType` TEXT NOT NULL,
                        `amountInr` REAL NOT NULL,
                        `gstComponentInr` REAL NOT NULL,
                        `tcsComponentInr` REAL NOT NULL,
                        `tdsComponentInr` REAL NOT NULL,
                        `referenceOrderNumber` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_wallet_ledger_idempotencyKey` ON `wallet_ledger` (`idempotencyKey`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `update_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `versionCode` INTEGER NOT NULL,
                        `versionName` TEXT NOT NULL,
                        `releaseChannel` TEXT NOT NULL,
                        `sha256` TEXT NOT NULL,
                        `releaseNotes` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `checkedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE products SET defaultMarginInr = 0.0")
                db.execSQL("UPDATE products SET category = 'Festive Specials' WHERE category = 'Dropship Specials'")
                db.execSQL("UPDATE cart_items SET resellerMarginInr = 0.0")
            }
        }

        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_assets` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `productId` INTEGER,
                        `mediaType` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `localUri` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `progressPercent` INTEGER NOT NULL,
                        `errorMessage` TEXT,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN isPublicPublished INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE media_assets ADD COLUMN isPublicPublished INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE products ADD COLUMN specifications TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN tagsCsv TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `resell_products` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `productId` INTEGER NOT NULL,
                        `productTitle` TEXT NOT NULL,
                        `productCategory` TEXT NOT NULL,
                        `supplierName` TEXT NOT NULL,
                        `originalPriceInr` REAL NOT NULL,
                        `profitMarginInr` REAL NOT NULL,
                        `finalResellPriceInr` REAL NOT NULL,
                        `drawableKey` TEXT NOT NULL,
                        `customImageUri` TEXT,
                        `gstRatePercent` INTEGER NOT NULL,
                        `shareCode` TEXT NOT NULL,
                        `resellLink` TEXT NOT NULL,
                        `isPublished` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_resell_products_productId` ON `resell_products` (`productId`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_resell_products_shareCode` ON `resell_products` (`shareCode`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `resell_orders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `resellProductId` INTEGER NOT NULL,
                        `productId` INTEGER NOT NULL,
                        `orderNumber` TEXT NOT NULL,
                        `productTitle` TEXT NOT NULL,
                        `selectedVariant` TEXT NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `originalUnitPriceInr` REAL NOT NULL,
                        `profitMarginInr` REAL NOT NULL,
                        `finalResellUnitPriceInr` REAL NOT NULL,
                        `totalProfitInr` REAL NOT NULL,
                        `paymentMethod` TEXT NOT NULL,
                        `orderStatus` TEXT NOT NULL,
                        `profitStatus` TEXT NOT NULL,
                        `customerAddress` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `settledAtMillis` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_resell_orders_orderNumber` ON `resell_orders` (`orderNumber`)"
                )
            }
        }

        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `system_health_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `severity` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `issue` TEXT NOT NULL,
                        `rootCause` TEXT NOT NULL,
                        `repairAction` TEXT NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        `aiDiagnosis` TEXT,
                        `rolledBack` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `config_checkpoints` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `versionNumber` INTEGER NOT NULL,
                        `summary` TEXT NOT NULL,
                        `commandText` TEXT NOT NULL,
                        `configJson` TEXT NOT NULL,
                        `verifiedPassed` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE delivery_partners SET fullName = 'Mahadev Rajlaxmi Biswas' WHERE fullName = 'Subhom Express Kolkata'"
                )
                db.execSQL(
                    "UPDATE orders SET deliveryPartnerName = 'Mahadev Rajlaxmi Biswas' WHERE deliveryPartnerName = 'Subhom Express Kolkata'"
                )
            }
        }

        val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE delivery_partners ADD COLUMN photoUri TEXT")
                db.execSQL("ALTER TABLE delivery_partners ADD COLUMN upiId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE delivery_partners ADD COLUMN bankAccountHolderName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE delivery_partners ADD COLUMN ifscCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE delivery_partners ADD COLUMN bankAccountNumber TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `website_infra_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `recordType` TEXT NOT NULL,
                        `serviceName` TEXT NOT NULL,
                        `providerName` TEXT NOT NULL,
                        `planOrAccountInfo` TEXT NOT NULL,
                        `registrationDateIso` TEXT NOT NULL,
                        `expiryDateIso` TEXT NOT NULL,
                        `renewalStatus` TEXT NOT NULL,
                        `autoRenewEnabled` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expiry_alert_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `dedupKey` TEXT NOT NULL,
                        `infraId` INTEGER NOT NULL,
                        `serviceType` TEXT NOT NULL,
                        `serviceName` TEXT NOT NULL,
                        `thresholdDays` INTEGER NOT NULL,
                        `daysRemaining` INTEGER NOT NULL,
                        `messageEn` TEXT NOT NULL,
                        `messageBn` TEXT NOT NULL,
                        `channel` TEXT NOT NULL,
                        `acknowledged` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_expiry_alert_history_dedupKey` ON `expiry_alert_history` (`dedupKey`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `website_backups` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `label` TEXT NOT NULL,
                        `backupType` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `includedSections` TEXT NOT NULL,
                        `checksumSha256` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `website_form_fields` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `formName` TEXT NOT NULL,
                        `fieldLabel` TEXT NOT NULL,
                        `fieldType` TEXT NOT NULL,
                        `placeholder` TEXT NOT NULL,
                        `isRequired` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `deployment_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `workflowFile` TEXT NOT NULL,
                        `workflowTitle` TEXT NOT NULL,
                        `targetBranchOrTrack` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `githubRunId` INTEGER NOT NULL,
                        `htmlUrl` TEXT NOT NULL,
                        `triggeredBy` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `admin_users` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `pinHash` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `twoFactorEnabled` INTEGER NOT NULL,
                        `lastLoginMillis` INTEGER,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_admin_users_email` ON `admin_users` (`email`)"
                )
            }
        }

        val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reseller_bank_details` (
                        `id` INTEGER NOT NULL PRIMARY KEY,
                        `accountHolderName` TEXT NOT NULL,
                        `ifscCode` TEXT NOT NULL,
                        `encryptedAccountNumber` TEXT NOT NULL,
                        `accountNumberLast4` TEXT NOT NULL,
                        `encryptedUpiId` TEXT NOT NULL,
                        `upiIdDisplay` TEXT NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `direct_payout_transactions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `transactionId` TEXT NOT NULL,
                        `providerReferenceId` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `userRole` TEXT NOT NULL,
                        `amountInr` REAL NOT NULL,
                        `paymentMethod` TEXT NOT NULL,
                        `destinationMasked` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `failureReason` TEXT NOT NULL,
                        `walletDeducted` INTEGER NOT NULL,
                        `walletRefunded` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_direct_payout_transactions_idempotencyKey` ON `direct_payout_transactions` (`idempotencyKey`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_direct_payout_transactions_transactionId` ON `direct_payout_transactions` (`transactionId`)"
                )
            }
        }

        val MIGRATION_13_14 = object : androidx.room.migration.Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Products: backward-compatible pricing, source_type & fulfillment_mode columns
                db.execSQL("ALTER TABLE `products` ADD COLUMN `source_type` TEXT NOT NULL DEFAULT 'DROPSHIP'")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `base_price` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `reseller_margin` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `delivery_charge` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `delivery_markup` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `emergency_charge` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `fulfillment_mode` TEXT NOT NULL DEFAULT 'PARTNER'")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `is_active` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `owner_commission_rate_percent` REAL NOT NULL DEFAULT 10.0")
                // Backfill base_price from existing sellingPriceInr for legacy products
                db.execSQL("UPDATE `products` SET `base_price` = `sellingPriceInr` WHERE `base_price` <= 0.0")

                // Orders: immutable snapshots, 3-party revenue shares, payment release & COD reconciliation
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `source_type` TEXT NOT NULL DEFAULT 'DROPSHIP'")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `fulfillment_mode` TEXT NOT NULL DEFAULT 'PARTNER'")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `base_price_snapshot` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `reseller_margin_snapshot` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `delivery_charge_snapshot` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `delivery_markup_snapshot` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `emergency_charge_snapshot` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `supplier_amount` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `owner_earning` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `reseller_earning` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `delivery_partner_earning` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `payment_release_status` TEXT NOT NULL DEFAULT 'PENDING'")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `delivery_verification_status` TEXT NOT NULL DEFAULT 'UNVERIFIED'")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `return_window_end_at` INTEGER")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `delivery_otp_hash` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `proof_of_delivery_ref` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `delivered_at_millis` INTEGER")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `cash_collected_inr` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `cash_reconciled` INTEGER NOT NULL DEFAULT 0")

                // Central Wallet Ledger: add structured beneficiary, transaction type & status columns
                db.execSQL("ALTER TABLE `wallet_ledger` ADD COLUMN `transaction_id` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `wallet_ledger` ADD COLUMN `beneficiary_id` TEXT NOT NULL DEFAULT 'SYSTEM'")
                db.execSQL("ALTER TABLE `wallet_ledger` ADD COLUMN `beneficiary_type` TEXT NOT NULL DEFAULT 'PLATFORM'")
                db.execSQL("ALTER TABLE `wallet_ledger` ADD COLUMN `transaction_type` TEXT NOT NULL DEFAULT 'LEGACY'")
                db.execSQL("ALTER TABLE `wallet_ledger` ADD COLUMN `status` TEXT NOT NULL DEFAULT 'POSTED'")
                db.execSQL("ALTER TABLE `wallet_ledger` ADD COLUMN `reference_id` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `wallet_ledger` ADD COLUMN `related_party_info` TEXT NOT NULL DEFAULT ''")

                // Pricing & Source Audit Trail Table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pricing_audit_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `productId` INTEGER NOT NULL,
                        `productTitle` TEXT NOT NULL,
                        `actorRole` TEXT NOT NULL,
                        `fieldChanged` TEXT NOT NULL,
                        `oldValue` TEXT NOT NULL,
                        `newValue` TEXT NOT NULL,
                        `outcome` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pricing_audit_logs_productId` ON `pricing_audit_logs` (`productId`)")
            }
        }

        val MIGRATION_14_15 = object : androidx.room.migration.Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `products` ADD COLUMN `refund_enabled` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `products` ADD COLUMN `source_mode` TEXT NOT NULL DEFAULT 'resell'")
                db.execSQL(
                    """
                    UPDATE `products`
                    SET `source_mode` = CASE
                        WHEN `is_active` = 0 THEN 'off'
                        WHEN `source_type` = 'OWN_STOCK' THEN 'my_product'
                        ELSE 'resell'
                    END
                    """.trimIndent()
                )
                db.execSQL("ALTER TABLE `orders` ADD COLUMN `refund_enabled_snapshot` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `pricing_audit_logs` ADD COLUMN `actor_user_id` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_15_16 = object : androidx.room.migration.Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `business_profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `gst_holder_name` TEXT NOT NULL,
                        `gst_number` TEXT NOT NULL,
                        `profile_type` TEXT NOT NULL,
                        `gst_status` TEXT NOT NULL,
                        `config_version` INTEGER NOT NULL,
                        `created_at_millis` INTEGER NOT NULL,
                        `updated_at_millis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_business_profiles_user_id` ON `business_profiles` (`user_id`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `student_profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `student_name` TEXT NOT NULL,
                        `enrolment_id` TEXT NOT NULL,
                        `profile_type` TEXT NOT NULL,
                        `config_version` INTEGER NOT NULL,
                        `created_at_millis` INTEGER NOT NULL,
                        `updated_at_millis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_student_profiles_user_id` ON `student_profiles` (`user_id`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sales_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `record_key` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `user_name` TEXT NOT NULL,
                        `profile_type` TEXT NOT NULL,
                        `sale_category` TEXT NOT NULL,
                        `buyer_type` TEXT NOT NULL,
                        `buyer_gstin` TEXT NOT NULL,
                        `order_number` TEXT NOT NULL,
                        `invoice_type` TEXT NOT NULL,
                        `invoice_number` TEXT NOT NULL,
                        `taxable_amount_inr` REAL NOT NULL,
                        `gst_rate_percent` INTEGER NOT NULL,
                        `gst_amount_inr` REAL NOT NULL,
                        `tcs_amount_inr` REAL NOT NULL,
                        `discount_amount_inr` REAL NOT NULL,
                        `total_amount_inr` REAL NOT NULL,
                        `business_gst_active` INTEGER NOT NULL,
                        `month_key` TEXT NOT NULL,
                        `created_at_millis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sales_records_record_key` ON `sales_records` (`record_key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_records_month_key` ON `sales_records` (`month_key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_records_profile_type` ON `sales_records` (`profile_type`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `payout_commission_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `record_key` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `user_name` TEXT NOT NULL,
                        `profile_type` TEXT NOT NULL,
                        `log_category` TEXT NOT NULL,
                        `order_number` TEXT NOT NULL,
                        `gross_amount_inr` REAL NOT NULL,
                        `commission_inr` REAL NOT NULL,
                        `margin_inr` REAL NOT NULL,
                        `gst_on_commission_inr` REAL NOT NULL,
                        `tcs_amount_inr` REAL NOT NULL,
                        `net_payout_inr` REAL NOT NULL,
                        `status` TEXT NOT NULL,
                        `month_key` TEXT NOT NULL,
                        `created_at_millis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_payout_commission_logs_record_key` ON `payout_commission_logs` (`record_key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_payout_commission_logs_month_key` ON `payout_commission_logs` (`month_key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_payout_commission_logs_profile_type` ON `payout_commission_logs` (`profile_type`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `gst_bills` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bill_number` TEXT NOT NULL,
                        `order_number` TEXT NOT NULL,
                        `user_id` TEXT NOT NULL,
                        `user_name` TEXT NOT NULL,
                        `profile_type` TEXT NOT NULL,
                        `bill_type` TEXT NOT NULL,
                        `seller_gstin` TEXT NOT NULL,
                        `buyer_type` TEXT NOT NULL,
                        `buyer_gstin` TEXT NOT NULL,
                        `taxable_amount_inr` REAL NOT NULL,
                        `gst_amount_inr` REAL NOT NULL,
                        `tcs_amount_inr` REAL NOT NULL,
                        `total_amount_inr` REAL NOT NULL,
                        `month_key` TEXT NOT NULL,
                        `created_at_millis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_gst_bills_bill_number` ON `gst_bills` (`bill_number`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_gst_bills_month_key` ON `gst_bills` (`month_key`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_gst_bills_profile_type` ON `gst_bills` (`profile_type`)")
            }
        }

        val MIGRATION_16_17 = object : androidx.room.migration.Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `emergency_lock_state` (
                        `singleton_id` INTEGER NOT NULL PRIMARY KEY,
                        `owner_verification_locked` INTEGER NOT NULL,
                        `owner_verification_expires_at_ms` INTEGER NOT NULL,
                        `website_control_locked` INTEGER NOT NULL,
                        `website_control_expires_at_ms` INTEGER NOT NULL,
                        `duration_days` INTEGER NOT NULL,
                        `activated_at_ms` INTEGER NOT NULL,
                        `triggered_by_phrase_hash` TEXT NOT NULL,
                        `activated_by_owner_email` TEXT NOT NULL,
                        `server_clock_offset_ms` INTEGER NOT NULL,
                        `last_synced_at_ms` INTEGER NOT NULL,
                        `sync_source` TEXT NOT NULL,
                        `voice_profile_enrolled` INTEGER NOT NULL,
                        `voice_profile_hash` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): SubhomDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SubhomDatabase::class.java,
                    "subhom_bazaar_db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16,
                        MIGRATION_16_17
                    )
                    .addCallback(SeedCallback())
                    .build()
                INSTANCE = instance
                instance
            }
        }

        private class SeedCallback : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                CoroutineScope(Dispatchers.IO).launch {
                    INSTANCE?.subhomDao()?.let { dao ->
                        seedInitialCatalog(dao)
                    }
                }
            }
        }

        suspend fun seedInitialCatalog(dao: SubhomDao) = seedMutex.withLock {
            if (dao.getProductCount() > 0) return@withLock
            val now = System.currentTimeMillis()
            val seedProducts = listOf(
                ProductEntity(
                    title = "Royal Jamdani Handloom Silk Saree",
                    description = "Authentic Kolkata Tant & Jamdani festive silk weave with pure gold zari border. Suitable for Durga Puja, weddings, and international gifting.",
                    category = "Sarees & Ethnic",
                    supplierName = "Biswas Heritage Looms, Kolkata",
                    supplierGstVerified = true,
                    basePriceInr = 3999.0,
                    discountPercent = 55,
                    sellingPriceInr = 1799.0,
                    defaultMarginInr = 0.0,
                    gstRatePercent = 5,
                    stockQty = 28,
                    isInternationalShipping = true,
                    drawableKey = "saree",
                    rating = 4.8,
                    reviewCount = 214,
                    isWishlisted = true,
                    isShared = true,
                    sharedAtMillis = now - 86_400_000L,
                    isViewed = true,
                    viewedAtMillis = now - 3_600_000L,
                    variantsCsv = "Free Size,Magenta Gold,Crimson Gold",
                    isLiveSalePinned = true
                ),
                ProductEntity(
                    title = "Bengali Gold Filigree Bridal Necklace Set",
                    description = "Handcrafted micro-gold plated filigree choker with matching jhumka earrings. Anti-tarnish festive finish with gift box.",
                    category = "Jewelry & Accessories",
                    supplierName = "Rajlakshi Jewels Studio",
                    supplierGstVerified = true,
                    basePriceInr = 2499.0,
                    discountPercent = 60,
                    sellingPriceInr = 999.0,
                    defaultMarginInr = 0.0,
                    gstRatePercent = 3,
                    stockQty = 42,
                    isInternationalShipping = true,
                    drawableKey = "jewelry",
                    rating = 4.7,
                    reviewCount = 168,
                    isWishlisted = true,
                    isViewed = true,
                    viewedAtMillis = now - 7_200_000L,
                    variantsCsv = "Standard,Antique Gold,Rose Gold",
                    isLiveSalePinned = true
                ),
                ProductEntity(
                    title = "Festive Ethnic Clutch, Mojari & Watch Combo",
                    description = "Curated 3-piece festive accessory set featuring embroidered mojari shoes, satin clutch, and rose-gold wristwatch.",
                    category = "Festive Specials",
                    supplierName = "Subhom Accessories Hub",
                    supplierGstVerified = true,
                    basePriceInr = 2999.0,
                    discountPercent = 50,
                    sellingPriceInr = 1499.0,
                    defaultMarginInr = 0.0,
                    gstRatePercent = 12,
                    stockQty = 19,
                    isInternationalShipping = true,
                    drawableKey = "accessories",
                    rating = 4.6,
                    reviewCount = 95,
                    isShared = true,
                    sharedAtMillis = now - 86_400_000L,
                    variantsCsv = "UK 6,UK 7,UK 8,Ivory Gold",
                    isLiveSalePinned = true
                ),
                ProductEntity(
                    title = "Poila Boishakh Festive Tangail Cotton Saree",
                    description = "Breathable pure cotton handloom saree in crimson and ivory weave. Direct factory pricing for boutiques and shoppers.",
                    category = "Sarees & Ethnic",
                    supplierName = "Shantipur Weavers Co-op",
                    supplierGstVerified = false,
                    basePriceInr = 1899.0,
                    discountPercent = 58,
                    sellingPriceInr = 799.0,
                    defaultMarginInr = 0.0,
                    gstRatePercent = 5,
                    stockQty = 54,
                    isInternationalShipping = false,
                    drawableKey = "saree",
                    rating = 4.5,
                    reviewCount = 87,
                    isViewed = true,
                    viewedAtMillis = now - 14_400_000L,
                    variantsCsv = "Free Size,Red Ivory"
                ),
                ProductEntity(
                    title = "Kundan Pearl Festive Bangles & Ring Set",
                    description = "Lightweight festive bangle stack with adjustable pearl ring. Ideal for Kali Puja, Diwali, and wedding gifting.",
                    category = "Jewelry & Accessories",
                    supplierName = "Rajlakshi Jewels Studio",
                    supplierGstVerified = true,
                    basePriceInr = 1299.0,
                    discountPercent = 62,
                    sellingPriceInr = 499.0,
                    defaultMarginInr = 0.0,
                    gstRatePercent = 3,
                    stockQty = 0, // Demonstrates Out-of-Stock badge & 48h auto-delete countdown
                    outOfStockSinceMillis = now - 10_800_000L, // 3 hours out of stock (kept for 45h more)
                    isInternationalShipping = true,
                    drawableKey = "jewelry",
                    rating = 4.4,
                    reviewCount = 63,
                    isWishlisted = true,
                    variantsCsv = "2.4,2.6,2.8"
                ),
                ProductEntity(
                    title = "Export-Grade Luxury Watch & Leather Wallet Set",
                    description = "Premium boxed gift set ready for domestic India & international export delivery across UK, US, UAE & Bangladesh.",
                    category = "International Export",
                    supplierName = "Mahadeb Global Exports",
                    supplierGstVerified = true,
                    basePriceInr = 4500.0,
                    discountPercent = 56,
                    sellingPriceInr = 1980.0,
                    defaultMarginInr = 0.0,
                    gstRatePercent = 18,
                    stockQty = 15,
                    isInternationalShipping = true,
                    drawableKey = "accessories",
                    rating = 4.9,
                    reviewCount = 132,
                    isShared = true,
                    sharedAtMillis = now - 172_800_000L,
                    variantsCsv = "Tan Brown,Midnight Black"
                )
            )
            dao.insertProducts(seedProducts)

            dao.insertShops(
                listOf(
                    FollowedShopEntity(
                        shopName = "Mahadeb Official Flagship",
                        category = "Sarees, Ethnic & Export",
                        city = "Kolkata, West Bengal",
                        rating = 4.9,
                        followersCount = 12400,
                        isGstVerified = true,
                        isFollowed = true
                    ),
                    FollowedShopEntity(
                        shopName = "Rajlakshi Jewels Studio",
                        category = "Filigree & Bridal Jewelry",
                        city = "Howrah, West Bengal",
                        rating = 4.8,
                        followersCount = 8750,
                        isGstVerified = true,
                        isFollowed = true
                    ),
                    FollowedShopEntity(
                        shopName = "Subhom Accessories Hub",
                        category = "Watches, Bags & Footwear",
                        city = "Salt Lake, Kolkata",
                        rating = 4.7,
                        followersCount = 6320,
                        isGstVerified = true,
                        isFollowed = false
                    ),
                    FollowedShopEntity(
                        shopName = "Shantipur Weavers Co-op",
                        category = "Non-GST (EID) Handloom",
                        city = "Nadia, West Bengal",
                        rating = 4.6,
                        followersCount = 4190,
                        isGstVerified = false,
                        isFollowed = false
                    )
                )
            )

            dao.insertDeliveryPartner(
                DeliveryPartnerEntity(
                    fullName = "Mahadev Rajlaxmi Biswas",
                    phone = "9073858424",
                    vehicleType = "Two-Wheeler & Mini Van",
                    licenseNumber = "WB-02-DL-2026901",
                    servicePincodes = "700001, 700091, 711101, All India",
                    isAvailable = true,
                    codCollectedInr = 0.0
                )
            )

            dao.upsertSupplierProfile(
                SupplierProfileEntity(
                    id = 1,
                    businessName = "Mahadeb Rajlakshi Biswas Subhom",
                    mobile = "9073858424",
                    email = "Biswasmhadeb701@gmail.com",
                    pickupAddress = "Kolkata, West Bengal, India",
                    verificationStatus = "Incomplete",
                    completedStep = 0
                )
            )

            dao.insertInquiry(
                InquiryMessageEntity(
                    customerName = "Ananya Sen (Kolkata)",
                    message = "Is bulk Jamdani saree delivery available for international orders?",
                    reply = "Yes! Tap Share on any product or contact 9073858424 on WhatsApp.",
                    channel = "WhatsApp"
                )
            )
        }
    }
}
