package com.example.gstsplit

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Separate table: business_profiles
 * Stores Business registration records with profile_type = "business".
 * Never holds Student Enrolment IDs.
 */
@Entity(
    tableName = "business_profiles",
    indices = [Index(value = ["user_id"], unique = true)]
)
data class BusinessProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "gst_holder_name") val gstHolderName: String,
    @ColumnInfo(name = "gst_number") val gstNumber: String = "",
    @ColumnInfo(name = "profile_type") val profileType: String = SplitProfileType.BUSINESS.code,
    @ColumnInfo(name = "gst_status") val gstStatus: String = BusinessGstStatus.PENDING_NO_GST.label,
    @ColumnInfo(name = "config_version") val configVersion: Int = 1,
    @ColumnInfo(name = "created_at_millis") val createdAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at_millis") val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Separate table: student_profiles
 * Stores Student registration records with profile_type = "student".
 * Enrolment ID is NEVER stored or treated as a GST Number.
 */
@Entity(
    tableName = "student_profiles",
    indices = [Index(value = ["user_id"], unique = true)]
)
data class StudentProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "student_name") val studentName: String,
    @ColumnInfo(name = "enrolment_id") val enrolmentId: String,
    @ColumnInfo(name = "profile_type") val profileType: String = SplitProfileType.STUDENT.code,
    @ColumnInfo(name = "config_version") val configVersion: Int = 1,
    @ColumnInfo(name = "created_at_millis") val createdAtMillis: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "updated_at_millis") val updatedAtMillis: Long = System.currentTimeMillis()
)

/**
 * Separate table: sales_records (ADMIN ONLY)
 * Keeps personal/own product sales, reseller sales, and student ledger entries completely isolated.
 * Always saves user_id, user_name, and profile_type with every record.
 */
@Entity(
    tableName = "sales_records",
    indices = [
        Index(value = ["record_key"], unique = true),
        Index(value = ["month_key"]),
        Index(value = ["profile_type"])
    ]
)
data class SalesRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "record_key") val recordKey: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "user_name") val userName: String,
    @ColumnInfo(name = "profile_type") val profileType: String, // "business" or "student"
    @ColumnInfo(name = "sale_category") val saleCategory: String, // "OWN_PRODUCT", "RESELLER_SALE", "STUDENT_LEDGER"
    @ColumnInfo(name = "buyer_type") val buyerType: String, // "B2B" or "B2C"
    @ColumnInfo(name = "buyer_gstin") val buyerGstin: String = "",
    @ColumnInfo(name = "order_number") val orderNumber: String,
    @ColumnInfo(name = "invoice_type") val invoiceType: String, // "GST_TAX_INVOICE", "NORMAL_BILL_RECEIPT", "STUDENT_PRACTICE"
    @ColumnInfo(name = "invoice_number") val invoiceNumber: String,
    @ColumnInfo(name = "taxable_amount_inr") val taxableAmountInr: Double,
    @ColumnInfo(name = "gst_rate_percent") val gstRatePercent: Int,
    @ColumnInfo(name = "gst_amount_inr") val gstAmountInr: Double,
    @ColumnInfo(name = "tcs_amount_inr") val tcsAmountInr: Double,
    @ColumnInfo(name = "discount_amount_inr") val discountAmountInr: Double = 0.0,
    @ColumnInfo(name = "total_amount_inr") val totalAmountInr: Double,
    @ColumnInfo(name = "business_gst_active") val businessGstActive: Boolean,
    @ColumnInfo(name = "month_key") val monthKey: String, // "YYYY-MM"
    @ColumnInfo(name = "created_at_millis") val createdAtMillis: Long = System.currentTimeMillis()
)

/**
 * Separate table: payout_commission_logs (ADMIN ONLY)
 * Stores reseller payouts, commission & margin logs, and isolated student reseller ledger entries.
 */
@Entity(
    tableName = "payout_commission_logs",
    indices = [
        Index(value = ["record_key"], unique = true),
        Index(value = ["month_key"]),
        Index(value = ["profile_type"])
    ]
)
data class PayoutCommissionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "record_key") val recordKey: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "user_name") val userName: String,
    @ColumnInfo(name = "profile_type") val profileType: String, // "business" or "student"
    @ColumnInfo(name = "log_category") val logCategory: String, // "RESELLER_PAYOUT", "COMMISSION_MARGIN", "STUDENT_RESELLER_LEDGER"
    @ColumnInfo(name = "order_number") val orderNumber: String,
    @ColumnInfo(name = "gross_amount_inr") val grossAmountInr: Double,
    @ColumnInfo(name = "commission_inr") val commissionInr: Double,
    @ColumnInfo(name = "margin_inr") val marginInr: Double,
    @ColumnInfo(name = "gst_on_commission_inr") val gstOnCommissionInr: Double,
    @ColumnInfo(name = "tcs_amount_inr") val tcsAmountInr: Double,
    @ColumnInfo(name = "net_payout_inr") val netPayoutInr: Double,
    @ColumnInfo(name = "status") val status: String = "PENDING",
    @ColumnInfo(name = "month_key") val monthKey: String, // "YYYY-MM"
    @ColumnInfo(name = "created_at_millis") val createdAtMillis: Long = System.currentTimeMillis()
)

/**
 * Separate table: gst_bills (ADMIN ONLY)
 * Never stores a valid GST_TAX_INVOICE unless business GST registration is Active and valid.
 */
@Entity(
    tableName = "gst_bills",
    indices = [
        Index(value = ["bill_number"], unique = true),
        Index(value = ["month_key"]),
        Index(value = ["profile_type"])
    ]
)
data class GstBillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "bill_number") val billNumber: String,
    @ColumnInfo(name = "order_number") val orderNumber: String,
    @ColumnInfo(name = "user_id") val userId: String,
    @ColumnInfo(name = "user_name") val userName: String,
    @ColumnInfo(name = "profile_type") val profileType: String, // "business" or "student"
    @ColumnInfo(name = "bill_type") val billType: String, // "GST_TAX_INVOICE", "NORMAL_BILL_RECEIPT", "STUDENT_PRACTICE"
    @ColumnInfo(name = "seller_gstin") val sellerGstin: String = "",
    @ColumnInfo(name = "buyer_type") val buyerType: String, // "B2B" or "B2C"
    @ColumnInfo(name = "buyer_gstin") val buyerGstin: String = "",
    @ColumnInfo(name = "taxable_amount_inr") val taxableAmountInr: Double,
    @ColumnInfo(name = "gst_amount_inr") val gstAmountInr: Double,
    @ColumnInfo(name = "tcs_amount_inr") val tcsAmountInr: Double,
    @ColumnInfo(name = "total_amount_inr") val totalAmountInr: Double,
    @ColumnInfo(name = "month_key") val monthKey: String,
    @ColumnInfo(name = "created_at_millis") val createdAtMillis: Long = System.currentTimeMillis()
)
