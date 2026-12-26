package com.example.gstsplit

import com.example.data.local.OrderEntity
import kotlinx.coroutines.flow.Flow

data class SplitProfileSaveResult(
    val profileType: SplitProfileType,
    val configVersion: Int,
    val gstStatusLabel: String,
    val userMessage: String = SplitProfilePolicy.SAVED_SUCCESS_MESSAGE
)

/**
 * Isolated repository for split Business/Student profiles, automatic tax routing,
 * four separated database sections (+ gst_bills), and Admin-only reports.
 */
class SplitProfileAndTaxRepository(
    private val splitDao: SplitDao,
    private val configStore: SplitTaxConfigStore
) {
    val configFlow: Flow<SplitTaxConfig> = configStore.configFlow

    fun observeOwnBusinessProfile(userId: String): Flow<BusinessProfileEntity?> =
        splitDao.observeBusinessProfile(userId)

    fun observeOwnStudentProfile(userId: String): Flow<StudentProfileEntity?> =
        splitDao.observeStudentProfile(userId)

    fun observeAllBusinessProfiles(): Flow<List<BusinessProfileEntity>> =
        splitDao.observeAllBusinessProfiles()

    fun observeAllStudentProfiles(): Flow<List<StudentProfileEntity>> =
        splitDao.observeAllStudentProfiles()

    fun observeAdminSalesRecords(): Flow<List<SalesRecordEntity>> =
        splitDao.observeAllSalesRecords()

    fun observeAdminPayoutLogs(): Flow<List<PayoutCommissionLogEntity>> =
        splitDao.observeAllPayoutLogs()

    fun observeAdminGstBills(): Flow<List<GstBillEntity>> =
        splitDao.observeAllGstBills()

    suspend fun updateConfigFlags(
        splitSaveEnabled: Boolean,
        hideUserBills: Boolean,
        adminOnlyReports: Boolean
    ): SplitTaxConfig = configStore.updateFlags(splitSaveEnabled, hideUserBills, adminOnlyReports)

    suspend fun saveBusinessProfile(
        actorRole: SplitAccessRole,
        actorUserId: String,
        targetUserId: String,
        gstHolderName: String,
        gstNumber: String
    ): Result<SplitProfileSaveResult> {
        SplitAccessGuard.requireSelfOrAdmin(actorRole, actorUserId, targetUserId, "business_profiles")
            .onFailure { return Result.failure(it) }

        return when (val outcome = SplitProfilePolicy.validateBusinessProfile(gstHolderName, gstNumber)) {
            is SplitValidationOutcome.Invalid -> Result.failure(IllegalArgumentException(outcome.message))
            is SplitValidationOutcome.ValidBusiness -> {
                val now = System.currentTimeMillis()
                val nextVersion = configStore.bumpConfigVersion()
                val existing = splitDao.getBusinessProfile(targetUserId)
                splitDao.upsertBusinessProfile(
                    BusinessProfileEntity(
                        id = existing?.id ?: 0L,
                        userId = targetUserId,
                        gstHolderName = outcome.gstHolderName,
                        gstNumber = outcome.gstNumber,
                        profileType = SplitProfileType.BUSINESS.code,
                        gstStatus = outcome.gstStatus.label,
                        configVersion = nextVersion,
                        createdAtMillis = existing?.createdAtMillis ?: now,
                        updatedAtMillis = now
                    )
                )
                Result.success(
                    SplitProfileSaveResult(
                        profileType = SplitProfileType.BUSINESS,
                        configVersion = nextVersion,
                        gstStatusLabel = outcome.gstStatus.label
                    )
                )
            }
            is SplitValidationOutcome.ValidStudent ->
                Result.failure(IllegalStateException("Invalid outcome for business profile."))
        }
    }

    suspend fun saveStudentProfile(
        actorRole: SplitAccessRole,
        actorUserId: String,
        targetUserId: String,
        studentName: String,
        enrolmentId: String
    ): Result<SplitProfileSaveResult> {
        SplitAccessGuard.requireSelfOrAdmin(actorRole, actorUserId, targetUserId, "student_profiles")
            .onFailure { return Result.failure(it) }

        return when (val outcome = SplitProfilePolicy.validateStudentProfile(studentName, enrolmentId)) {
            is SplitValidationOutcome.Invalid -> Result.failure(IllegalArgumentException(outcome.message))
            is SplitValidationOutcome.ValidStudent -> {
                val now = System.currentTimeMillis()
                val nextVersion = configStore.bumpConfigVersion()
                val existing = splitDao.getStudentProfile(targetUserId)
                splitDao.upsertStudentProfile(
                    StudentProfileEntity(
                        id = existing?.id ?: 0L,
                        userId = targetUserId,
                        studentName = outcome.studentName,
                        enrolmentId = outcome.enrolmentId,
                        profileType = SplitProfileType.STUDENT.code,
                        configVersion = nextVersion,
                        createdAtMillis = existing?.createdAtMillis ?: now,
                        updatedAtMillis = now
                    )
                )
                Result.success(
                    SplitProfileSaveResult(
                        profileType = SplitProfileType.STUDENT,
                        configVersion = nextVersion,
                        gstStatusLabel = "N/A (Student)"
                    )
                )
            }
            is SplitValidationOutcome.ValidBusiness ->
                Result.failure(IllegalStateException("Invalid outcome for student profile."))
        }
    }

    /**
     * Records an order into separated sales_records, payout_commission_logs, and gst_bills
     * using automatic toggle rules for My Product, Reseller, and Buyer (B2B/B2C).
     */
    suspend fun recordOrderIntoSplitTables(
        order: OrderEntity,
        userId: String,
        userName: String,
        profileType: SplitProfileType,
        businessGstin: String,
        buyerGstin: String,
        gstRatePercent: Int,
        isResellerOrder: Boolean,
        commissionRatePercent: Double = 10.0
    ) {
        val monthKey = SplitProfilePolicy.monthKeyFromMillis(order.createdAtMillis)
        val buyerType = SplitProfilePolicy.classifyBuyer(buyerGstin)
        val gstStatus = if (profileType == SplitProfileType.BUSINESS) {
            SplitProfilePolicy.resolveBusinessGstStatus(businessGstin)
        } else {
            BusinessGstStatus.PENDING_NO_GST
        }
        val gstActive = profileType == SplitProfileType.BUSINESS && gstStatus == BusinessGstStatus.ACTIVE

        val prodCalc = SplitProfilePolicy.computeProductTax(
            profileType = profileType,
            businessGstStatus = gstStatus,
            grossLineAmountInr = order.subtotalInr,
            gstRatePercent = gstRatePercent
        )

        val saleCategory = when {
            profileType == SplitProfileType.STUDENT -> "STUDENT_LEDGER"
            isResellerOrder -> "RESELLER_SALE"
            else -> "OWN_PRODUCT"
        }

        val billType = SplitProfilePolicy.resolveBillType(
            profileType = profileType,
            businessGstin = if (profileType == SplitProfileType.BUSINESS) businessGstin else ""
        )
        val normalizedBillNumber = when (billType) {
            SplitInvoiceType.GST_TAX_INVOICE -> "TAX-${order.orderNumber}"
            SplitInvoiceType.NORMAL_BILL_RECEIPT -> "REC-${order.orderNumber}"
            SplitInvoiceType.STUDENT_PRACTICE -> "STU-${order.orderNumber}"
        }

        splitDao.insertSalesRecord(
            SalesRecordEntity(
                recordKey = "SALE_${order.orderNumber}_${profileType.code}",
                userId = userId,
                userName = userName,
                profileType = profileType.code,
                saleCategory = saleCategory,
                buyerType = buyerType.code,
                buyerGstin = if (buyerType == BuyerClassification.B2B) SplitProfilePolicy.normalizeGstin(buyerGstin) else "",
                orderNumber = order.orderNumber,
                invoiceType = billType.code,
                invoiceNumber = normalizedBillNumber,
                taxableAmountInr = prodCalc.taxableAmountInr,
                gstRatePercent = prodCalc.gstRatePercent,
                gstAmountInr = prodCalc.gstAmountInr,
                tcsAmountInr = prodCalc.tcsAmountInr,
                discountAmountInr = prodCalc.discountAmountInr,
                totalAmountInr = prodCalc.totalAmountInr,
                businessGstActive = gstActive,
                monthKey = monthKey,
                createdAtMillis = order.createdAtMillis
            )
        )

        splitDao.insertGstBill(
            GstBillEntity(
                billNumber = normalizedBillNumber,
                orderNumber = order.orderNumber,
                userId = userId,
                userName = userName,
                profileType = profileType.code,
                billType = billType.code,
                sellerGstin = if (gstActive) SplitProfilePolicy.normalizeGstin(businessGstin) else "",
                buyerType = buyerType.code,
                buyerGstin = if (buyerType == BuyerClassification.B2B) SplitProfilePolicy.normalizeGstin(buyerGstin) else "",
                taxableAmountInr = prodCalc.taxableAmountInr,
                gstAmountInr = prodCalc.gstAmountInr,
                tcsAmountInr = prodCalc.tcsAmountInr,
                totalAmountInr = prodCalc.totalAmountInr,
                monthKey = monthKey,
                createdAtMillis = order.createdAtMillis
            )
        )

        if (isResellerOrder || order.resellerMarginSnapshot > 0.0) {
            val split = SplitProfilePolicy.computeResellerSplit(
                profileType = profileType,
                businessGstStatus = gstStatus,
                basePriceInr = order.basePriceSnapshot.takeIf { it > 0.0 } ?: order.subtotalInr,
                resellerMarginInr = order.resellerMarginSnapshot,
                commissionRatePercent = commissionRatePercent
            )
            splitDao.insertPayoutLog(
                PayoutCommissionLogEntity(
                    recordKey = "PAYOUT_${order.orderNumber}_${profileType.code}",
                    userId = userId,
                    userName = userName,
                    profileType = profileType.code,
                    logCategory = split.logCategory,
                    orderNumber = order.orderNumber,
                    grossAmountInr = split.grossAmountInr,
                    commissionInr = split.commissionInr,
                    marginInr = split.marginInr,
                    gstOnCommissionInr = split.gstOnCommissionInr,
                    tcsAmountInr = split.tcsAmountInr,
                    netPayoutInr = split.netPayoutInr,
                    status = order.paymentReleaseStatus,
                    monthKey = monthKey,
                    createdAtMillis = order.createdAtMillis
                )
            )
        }
    }

    // --- Admin-Only Enforced Reads ---

    suspend fun getGstBillsGuarded(role: SplitAccessRole, config: SplitTaxConfig): Result<List<GstBillEntity>> {
        if (!SplitAccessGuard.canReadAdminFinancials(role, config)) {
            return SplitAccessGuard.requireAdmin(role, "gst_bills").map { emptyList() }
        }
        return Result.success(splitDao.getAllGstBills())
    }

    suspend fun getSalesRecordsGuarded(role: SplitAccessRole, config: SplitTaxConfig): Result<List<SalesRecordEntity>> {
        if (!SplitAccessGuard.canReadAdminFinancials(role, config)) {
            return SplitAccessGuard.requireAdmin(role, "sales_records").map { emptyList() }
        }
        return Result.success(splitDao.getAllSalesRecords())
    }

    suspend fun getPayoutLogsGuarded(role: SplitAccessRole, config: SplitTaxConfig): Result<List<PayoutCommissionLogEntity>> {
        if (!SplitAccessGuard.canReadAdminFinancials(role, config)) {
            return SplitAccessGuard.requireAdmin(role, "payout_commission_logs").map { emptyList() }
        }
        return Result.success(splitDao.getAllPayoutLogs())
    }

    suspend fun getMonthlyAdminReportGuarded(
        role: SplitAccessRole,
        config: SplitTaxConfig,
        monthKey: String
    ): Result<MonthlyAdminGstBundle> {
        if (!SplitAccessGuard.canReadAdminFinancials(role, config)) {
            return SplitAccessGuard.requireAdmin(role, "monthly_gst_reports").map {
                AdminGstReportGenerator.buildMonthlyBundle(monthKey, emptyList(), emptyList(), emptyList())
            }
        }
        val sales = splitDao.getSalesRecordsForMonth(monthKey)
        val payouts = splitDao.getPayoutLogsForMonth(monthKey)
        val bills = splitDao.getGstBillsForMonth(monthKey)
        return Result.success(
            AdminGstReportGenerator.buildMonthlyBundle(monthKey, sales, payouts, bills)
        )
    }

    suspend fun exportMonthlyCsvGuarded(
        role: SplitAccessRole,
        config: SplitTaxConfig,
        monthKey: String
    ): Result<String> = getMonthlyAdminReportGuarded(role, config, monthKey)
        .map { AdminGstReportGenerator.exportMonthlyCsv(it) }
}
