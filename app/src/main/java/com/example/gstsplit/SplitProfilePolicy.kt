package com.example.gstsplit

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SplitProfileType(val code: String) {
    BUSINESS("business"),
    STUDENT("student");

    companion object {
        fun fromCode(raw: String?): SplitProfileType =
            if (raw?.trim().equals("student", ignoreCase = true)) STUDENT else BUSINESS
    }
}

enum class BusinessGstStatus(val label: String) {
    ACTIVE("Active"),
    PENDING_NO_GST("Pending / No GST")
}

enum class BuyerClassification(val code: String) {
    B2B("B2B"),
    B2C("B2C")
}

enum class SplitInvoiceType(val code: String, val displayLabel: String) {
    GST_TAX_INVOICE("GST_TAX_INVOICE", "GST Tax Invoice"),
    NORMAL_BILL_RECEIPT("NORMAL_BILL_RECEIPT", "Normal Bill / Receipt"),
    STUDENT_PRACTICE("STUDENT_PRACTICE", "Student Practice Receipt")
}

sealed interface SplitValidationOutcome {
    data class ValidBusiness(
        val gstHolderName: String,
        val gstNumber: String,
        val gstStatus: BusinessGstStatus
    ) : SplitValidationOutcome

    data class ValidStudent(
        val studentName: String,
        val enrolmentId: String
    ) : SplitValidationOutcome

    data class Invalid(
        val field: String,
        val message: String
    ) : SplitValidationOutcome
}

data class ProductTaxComputation(
    val profileType: SplitProfileType,
    val invoiceType: SplitInvoiceType,
    val ledgerScope: String, // "business_gst", "business_normal", or "student_ledger"
    val taxableAmountInr: Double,
    val gstRatePercent: Int,
    val gstAmountInr: Double,
    val tcsAmountInr: Double,
    val discountAmountInr: Double,
    val totalAmountInr: Double
)

data class ResellerSplitComputation(
    val profileType: SplitProfileType,
    val logCategory: String, // "RESELLER_PAYOUT", "COMMISSION_MARGIN", or "STUDENT_RESELLER_LEDGER"
    val grossAmountInr: Double,
    val commissionInr: Double,
    val marginInr: Double,
    val gstOnCommissionInr: Double,
    val tcsAmountInr: Double,
    val netPayoutInr: Double
)

/**
 * Separate validation & automatic toggle rules engine.
 * - Zero manual mode popups required from users.
 * - Student Enrolment ID is NEVER treated as a GST Number.
 * - GST Tax Invoice is NEVER generated without Active & valid 15-char GSTIN.
 */
object SplitProfilePolicy {
    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")
    private val ENROLMENT_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9/_-]{3,31}$")
    private const val DEFAULT_TCS_RATE_PERCENT = 1.0
    private const val DEFAULT_STUDENT_DISCOUNT_PERCENT = 5.0
    private const val DEFAULT_GST_ON_COMMISSION_PERCENT = 18.0

    const val SAVED_SUCCESS_MESSAGE = "Information Saved Successfully."

    fun normalizeGstin(raw: String): String =
        raw.trim().uppercase(Locale.US).filter { it.isLetterOrDigit() }

    fun isValidGstin(raw: String?): Boolean {
        val clean = normalizeGstin(raw.orEmpty())
        return clean.length == 15 && GSTIN_REGEX.matches(clean)
    }

    fun resolveBusinessGstStatus(gstin: String?): BusinessGstStatus =
        if (isValidGstin(gstin)) BusinessGstStatus.ACTIVE else BusinessGstStatus.PENDING_NO_GST

    fun classifyBuyer(buyerGstin: String?): BuyerClassification =
        if (isValidGstin(buyerGstin)) BuyerClassification.B2B else BuyerClassification.B2C

    /**
     * Separate validation strictly for Business profiles.
     * - Allows empty/unavailable GSTIN -> BusinessGstStatus.PENDING_NO_GST
     * - Valid 15-char GSTIN -> BusinessGstStatus.ACTIVE
     * - Rejects malformed GSTINs or Student Enrolment ID formats.
     */
    fun validateBusinessProfile(
        gstHolderName: String,
        gstNumber: String
    ): SplitValidationOutcome {
        val cleanName = gstHolderName.replace(Regex("[<>\"';]"), "").trim().take(80)
        val cleanGstin = gstNumber.trim().uppercase(Locale.US)
        if (cleanName.length < 2) {
            return SplitValidationOutcome.Invalid("name", "GST Holder Name is required (min 2 characters).")
        }
        if (cleanGstin.isEmpty()) {
            return SplitValidationOutcome.ValidBusiness(
                gstHolderName = cleanName,
                gstNumber = "",
                gstStatus = BusinessGstStatus.PENDING_NO_GST
            )
        }
        // Explicitly prevent Student Enrolment IDs (e.g. ENR-2026/01) from being accepted as GSTIN.
        if (cleanGstin.contains("/") || cleanGstin.contains("-") || cleanGstin.contains("_") ||
            cleanGstin.startsWith("ENR") || cleanGstin.startsWith("STU")
        ) {
            return SplitValidationOutcome.Invalid(
                "gstin",
                "Enrolment IDs cannot be saved as a GST Number."
            )
        }
        val normalized = normalizeGstin(cleanGstin)
        if (!isValidGstin(normalized)) {
            return SplitValidationOutcome.Invalid(
                "gstin",
                "Enter a valid 15-character GSTIN (e.g., 19AABCM1234F1Z5) or leave blank for Pending / No GST."
            )
        }
        return SplitValidationOutcome.ValidBusiness(
            gstHolderName = cleanName,
            gstNumber = normalized,
            gstStatus = BusinessGstStatus.ACTIVE
        )
    }

    /**
     * Separate validation strictly for Student profiles.
     * Enrolment ID is stored separately and NEVER mapped into GSTIN fields.
     */
    fun validateStudentProfile(
        studentName: String,
        enrolmentId: String
    ): SplitValidationOutcome {
        val cleanName = studentName.replace(Regex("[<>\"';]"), "").trim().take(80)
        val cleanEid = enrolmentId.trim().uppercase(Locale.US).take(32)
        if (cleanName.length < 2) {
            return SplitValidationOutcome.Invalid("name", "Student Name is required (min 2 characters).")
        }
        if (cleanEid.length < 4 || !ENROLMENT_REGEX.matches(cleanEid)) {
            return SplitValidationOutcome.Invalid(
                "enrolmentId",
                "Enter a valid Enrolment ID (min 4 characters; letters, numbers, '/', '-', '_')."
            )
        }
        return SplitValidationOutcome.ValidStudent(
            studentName = cleanName,
            enrolmentId = cleanEid
        )
    }

    /**
     * Automatic Toggle Rule — My Product:
     * - Business + Active GSTIN -> Business GST calculation + GST Tax Invoice
     * - Business + Pending/No GST -> Normal Bill / Receipt (0% GST invoice blocked)
     * - Student -> Non-GST practice / discount calculation in student_ledger
     */
    fun computeProductTax(
        profileType: SplitProfileType,
        businessGstStatus: BusinessGstStatus,
        grossLineAmountInr: Double,
        gstRatePercent: Int,
        studentDiscountPercent: Double = DEFAULT_STUDENT_DISCOUNT_PERCENT
    ): ProductTaxComputation {
        val safeGross = grossLineAmountInr.coerceAtLeast(0.0)
        return when (profileType) {
            SplitProfileType.STUDENT -> {
                val discount = round2(safeGross * (studentDiscountPercent.coerceIn(0.0, 50.0) / 100.0))
                val net = round2((safeGross - discount).coerceAtLeast(0.0))
                ProductTaxComputation(
                    profileType = SplitProfileType.STUDENT,
                    invoiceType = SplitInvoiceType.STUDENT_PRACTICE,
                    ledgerScope = "student_ledger",
                    taxableAmountInr = net,
                    gstRatePercent = 0,
                    gstAmountInr = 0.0,
                    tcsAmountInr = 0.0,
                    discountAmountInr = discount,
                    totalAmountInr = net
                )
            }
            SplitProfileType.BUSINESS -> {
                if (businessGstStatus == BusinessGstStatus.ACTIVE && gstRatePercent > 0) {
                    val taxable = round2((safeGross * 100.0) / (100.0 + gstRatePercent))
                    val gst = round2(safeGross - taxable)
                    val tcs = round2(taxable * (DEFAULT_TCS_RATE_PERCENT / 100.0))
                    ProductTaxComputation(
                        profileType = SplitProfileType.BUSINESS,
                        invoiceType = SplitInvoiceType.GST_TAX_INVOICE,
                        ledgerScope = "business_gst",
                        taxableAmountInr = taxable,
                        gstRatePercent = gstRatePercent,
                        gstAmountInr = gst,
                        tcsAmountInr = tcs,
                        discountAmountInr = 0.0,
                        totalAmountInr = round2(safeGross)
                    )
                } else {
                    ProductTaxComputation(
                        profileType = SplitProfileType.BUSINESS,
                        invoiceType = SplitInvoiceType.NORMAL_BILL_RECEIPT,
                        ledgerScope = "business_normal",
                        taxableAmountInr = round2(safeGross),
                        gstRatePercent = 0,
                        gstAmountInr = 0.0,
                        tcsAmountInr = 0.0,
                        discountAmountInr = 0.0,
                        totalAmountInr = round2(safeGross)
                    )
                }
            }
        }
    }

    /**
     * Automatic Toggle Rule — Reseller:
     * - Business -> Separate reseller GST, commission, and margin calculation
     * - Student -> Stored strictly in student reseller ledger (no GST/TCS)
     */
    fun computeResellerSplit(
        profileType: SplitProfileType,
        businessGstStatus: BusinessGstStatus,
        basePriceInr: Double,
        resellerMarginInr: Double,
        commissionRatePercent: Double = 10.0
    ): ResellerSplitComputation {
        val safeBase = basePriceInr.coerceAtLeast(0.0)
        val safeMargin = resellerMarginInr.coerceAtLeast(0.0)
        val gross = round2(safeBase + safeMargin)
        return when (profileType) {
            SplitProfileType.STUDENT -> ResellerSplitComputation(
                profileType = SplitProfileType.STUDENT,
                logCategory = "STUDENT_RESELLER_LEDGER",
                grossAmountInr = gross,
                commissionInr = 0.0,
                marginInr = round2(safeMargin),
                gstOnCommissionInr = 0.0,
                tcsAmountInr = 0.0,
                netPayoutInr = round2(safeMargin)
            )
            SplitProfileType.BUSINESS -> {
                val commission = round2(safeBase * (commissionRatePercent.coerceIn(0.0, 50.0) / 100.0))
                val gstActive = businessGstStatus == BusinessGstStatus.ACTIVE
                val gstOnCommission = if (gstActive) {
                    round2(commission * (DEFAULT_GST_ON_COMMISSION_PERCENT / 100.0))
                } else {
                    0.0
                }
                val tcs = if (gstActive) round2(safeBase * (DEFAULT_TCS_RATE_PERCENT / 100.0)) else 0.0
                val netPayout = round2((safeMargin - gstOnCommission - tcs).coerceAtLeast(0.0))
                ResellerSplitComputation(
                    profileType = SplitProfileType.BUSINESS,
                    logCategory = "RESELLER_PAYOUT",
                    grossAmountInr = gross,
                    commissionInr = commission,
                    marginInr = round2(safeMargin),
                    gstOnCommissionInr = gstOnCommission,
                    tcsAmountInr = tcs,
                    netPayoutInr = netPayout
                )
            }
        }
    }

    /**
     * Invoice guard: only Active & valid GST Business profiles may generate GST Tax Invoices.
     */
    fun resolveBillType(
        profileType: SplitProfileType,
        businessGstin: String?
    ): SplitInvoiceType = when (profileType) {
        SplitProfileType.STUDENT -> SplitInvoiceType.STUDENT_PRACTICE
        SplitProfileType.BUSINESS -> if (isValidGstin(businessGstin)) {
            SplitInvoiceType.GST_TAX_INVOICE
        } else {
            SplitInvoiceType.NORMAL_BILL_RECEIPT
        }
    }

    fun monthKeyFromMillis(millis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        return fmt.format(Date(millis))
    }

    fun round2(value: Double): Double =
        BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
}
