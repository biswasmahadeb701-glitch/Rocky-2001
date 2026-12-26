package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.OrderEntity
import com.example.data.local.SubhomDatabase
import com.example.gstsplit.BusinessGstStatus
import com.example.gstsplit.BuyerClassification
import com.example.gstsplit.SplitAccessGuard
import com.example.gstsplit.SplitAccessRole
import com.example.gstsplit.SplitInvoiceType
import com.example.gstsplit.SplitProfileAndTaxRepository
import com.example.gstsplit.SplitProfilePolicy
import com.example.gstsplit.SplitProfileType
import com.example.gstsplit.SplitTaxConfig
import com.example.gstsplit.SplitTaxConfigStore
import com.example.gstsplit.SplitValidationOutcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SplitProfileAndTaxTest {

    private lateinit var context: Context
    private lateinit var database: SubhomDatabase
    private lateinit var configStore: SplitTaxConfigStore
    private lateinit var repo: SplitProfileAndTaxRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, SubhomDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        configStore = SplitTaxConfigStore(context)
        repo = SplitProfileAndTaxRepository(database.splitDao(), configStore)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `business profile validation handles blank pending, active gstin, and rejects enrolment ids`() {
        val pending = SplitProfilePolicy.validateBusinessProfile("Subhom Traders", "")
        assertTrue(pending is SplitValidationOutcome.ValidBusiness)
        assertEquals(
            BusinessGstStatus.PENDING_NO_GST,
            (pending as SplitValidationOutcome.ValidBusiness).gstStatus
        )
        assertEquals("", pending.gstNumber)

        val active = SplitProfilePolicy.validateBusinessProfile("Subhom Traders", "19aabcm1234f1z5")
        assertTrue(active is SplitValidationOutcome.ValidBusiness)
        assertEquals(BusinessGstStatus.ACTIVE, (active as SplitValidationOutcome.ValidBusiness).gstStatus)
        assertEquals("19AABCM1234F1Z5", active.gstNumber)

        val badGstin = SplitProfilePolicy.validateBusinessProfile("Subhom Traders", "INVALID123")
        assertTrue(badGstin is SplitValidationOutcome.Invalid)

        val enrAsGstin = SplitProfilePolicy.validateBusinessProfile("Subhom Traders", "ENR-2026/01")
        assertTrue(enrAsGstin is SplitValidationOutcome.Invalid)
        assertTrue((enrAsGstin as SplitValidationOutcome.Invalid).message.contains("Enrolment ID"))

        val stuAsGstin = SplitProfilePolicy.validateBusinessProfile("Subhom Traders", "STU20260001")
        assertTrue(stuAsGstin is SplitValidationOutcome.Invalid)
    }

    @Test
    fun `student profile validation stays separate from gst rules`() {
        val valid = SplitProfilePolicy.validateStudentProfile("Aarav Sen", "enr-2026/01")
        assertTrue(valid is SplitValidationOutcome.ValidStudent)
        assertEquals("ENR-2026/01", (valid as SplitValidationOutcome.ValidStudent).enrolmentId)

        val invalidShort = SplitProfilePolicy.validateStudentProfile("Aarav Sen", "12")
        assertTrue(invalidShort is SplitValidationOutcome.Invalid)

        val invalidName = SplitProfilePolicy.validateStudentProfile("A", "ENR-2026/01")
        assertTrue(invalidName is SplitValidationOutcome.Invalid)
    }

    @Test
    fun `automatic toggle rules cover my product, reseller, and buyer b2b b2c`() {
        // My Product: Business Active GST -> GST_TAX_INVOICE with GST + TCS
        val bizActive = SplitProfilePolicy.computeProductTax(
            profileType = SplitProfileType.BUSINESS,
            businessGstStatus = BusinessGstStatus.ACTIVE,
            grossLineAmountInr = 1180.0,
            gstRatePercent = 18
        )
        assertEquals(SplitInvoiceType.GST_TAX_INVOICE, bizActive.invoiceType)
        assertEquals(1000.0, bizActive.taxableAmountInr, 0.01)
        assertEquals(180.0, bizActive.gstAmountInr, 0.01)
        assertEquals(10.0, bizActive.tcsAmountInr, 0.01)

        // My Product: Business Pending GST -> NORMAL_BILL_RECEIPT (no GST)
        val bizPending = SplitProfilePolicy.computeProductTax(
            profileType = SplitProfileType.BUSINESS,
            businessGstStatus = BusinessGstStatus.PENDING_NO_GST,
            grossLineAmountInr = 1180.0,
            gstRatePercent = 18
        )
        assertEquals(SplitInvoiceType.NORMAL_BILL_RECEIPT, bizPending.invoiceType)
        assertEquals(0.0, bizPending.gstAmountInr, 0.01)
        assertEquals(0.0, bizPending.tcsAmountInr, 0.01)

        // My Product: Student -> STUDENT_PRACTICE with discount and zero GST/TCS
        val studentCalc = SplitProfilePolicy.computeProductTax(
            profileType = SplitProfileType.STUDENT,
            businessGstStatus = BusinessGstStatus.ACTIVE, // ignored for student!
            grossLineAmountInr = 1000.0,
            gstRatePercent = 18
        )
        assertEquals(SplitInvoiceType.STUDENT_PRACTICE, studentCalc.invoiceType)
        assertEquals("student_ledger", studentCalc.ledgerScope)
        assertEquals(0.0, studentCalc.gstAmountInr, 0.01)
        assertEquals(0.0, studentCalc.tcsAmountInr, 0.01)
        assertEquals(50.0, studentCalc.discountAmountInr, 0.01)
        assertEquals(950.0, studentCalc.totalAmountInr, 0.01)

        // Reseller: Business Active vs Student ledger
        val bizResell = SplitProfilePolicy.computeResellerSplit(
            profileType = SplitProfileType.BUSINESS,
            businessGstStatus = BusinessGstStatus.ACTIVE,
            basePriceInr = 1000.0,
            resellerMarginInr = 300.0,
            commissionRatePercent = 10.0
        )
        assertEquals("RESELLER_PAYOUT", bizResell.logCategory)
        assertEquals(100.0, bizResell.commissionInr, 0.01)
        assertEquals(18.0, bizResell.gstOnCommissionInr, 0.01)
        assertEquals(10.0, bizResell.tcsAmountInr, 0.01)
        assertEquals(272.0, bizResell.netPayoutInr, 0.01)

        val studentResell = SplitProfilePolicy.computeResellerSplit(
            profileType = SplitProfileType.STUDENT,
            businessGstStatus = BusinessGstStatus.PENDING_NO_GST,
            basePriceInr = 1000.0,
            resellerMarginInr = 300.0
        )
        assertEquals("STUDENT_RESELLER_LEDGER", studentResell.logCategory)
        assertEquals(0.0, studentResell.commissionInr, 0.01)
        assertEquals(0.0, studentResell.gstOnCommissionInr, 0.01)
        assertEquals(0.0, studentResell.tcsAmountInr, 0.01)
        assertEquals(300.0, studentResell.netPayoutInr, 0.01)

        // Buyer B2B / B2C
        assertEquals(BuyerClassification.B2B, SplitProfilePolicy.classifyBuyer("19AABCM1234F1Z5"))
        assertEquals(BuyerClassification.B2C, SplitProfilePolicy.classifyBuyer(""))
        assertEquals(BuyerClassification.B2C, SplitProfilePolicy.classifyBuyer("ENR-2026/01"))

        // Invoice guard
        assertEquals(
            SplitInvoiceType.GST_TAX_INVOICE,
            SplitProfilePolicy.resolveBillType(SplitProfileType.BUSINESS, "19AABCM1234F1Z5")
        )
        assertEquals(
            SplitInvoiceType.NORMAL_BILL_RECEIPT,
            SplitProfilePolicy.resolveBillType(SplitProfileType.BUSINESS, "")
        )
        assertEquals(
            SplitInvoiceType.STUDENT_PRACTICE,
            SplitProfilePolicy.resolveBillType(SplitProfileType.STUDENT, "19AABCM1234F1Z5")
        )
    }

    @Test
    fun `split saves persist to separate tables, bump configVersion, and isolate admin reports`() = runTest {
        val initialVersion = configStore.configFlow.first().configVersion

        // 1. Save Business profile (Active GST)
        val bizRes = repo.saveBusinessProfile(
            actorRole = SplitAccessRole.USER,
            actorUserId = "user_biz_1",
            targetUserId = "user_biz_1",
            gstHolderName = "Subhom Enterprise",
            gstNumber = "19AABCM1234F1Z5"
        )
        assertTrue(bizRes.isSuccess)
        assertEquals(SplitProfilePolicy.SAVED_SUCCESS_MESSAGE, bizRes.getOrThrow().userMessage)
        assertEquals("Active", bizRes.getOrThrow().gstStatusLabel)

        // 2. Save Student profile (separate table; never in business_profiles)
        val stuRes = repo.saveStudentProfile(
            actorRole = SplitAccessRole.USER,
            actorUserId = "user_stu_1",
            targetUserId = "user_stu_1",
            studentName = "Riya Das",
            enrolmentId = "ENR-2026/09"
        )
        assertTrue(stuRes.isSuccess)
        assertEquals(SplitProfilePolicy.SAVED_SUCCESS_MESSAGE, stuRes.getOrThrow().userMessage)

        val bumpedVersion = configStore.configFlow.first().configVersion
        assertTrue(bumpedVersion >= initialVersion + 2)

        assertNotNull(database.splitDao().getBusinessProfile("user_biz_1"))
        assertNull(database.splitDao().getStudentProfile("user_biz_1"))
        assertNotNull(database.splitDao().getStudentProfile("user_stu_1"))
        assertNull(database.splitDao().getBusinessProfile("user_stu_1"))

        // 3. Cross-user write rejected for ordinary user
        val crossWrite = repo.saveBusinessProfile(
            actorRole = SplitAccessRole.USER,
            actorUserId = "user_biz_1",
            targetUserId = "other_user",
            gstHolderName = "Spoofed",
            gstNumber = ""
        )
        assertTrue(crossWrite.isFailure)
        assertTrue(crossWrite.exceptionOrNull() is SecurityException)

        // 4. Record 4 orders: Business Active Own (B2B), Business Pending Own (B2C),
        //    Business Active Reseller (B2C), Student Reseller
        val ts = 1767225600000L // 2026-01-01T00:00:00Z
        val monthKey = SplitProfilePolicy.monthKeyFromMillis(ts)

        repo.recordOrderIntoSplitTables(
            order = sampleOrder("ORD-BIZ-OWN", subtotal = 1180.0, ts = ts),
            userId = "user_biz_1",
            userName = "Subhom Enterprise",
            profileType = SplitProfileType.BUSINESS,
            businessGstin = "19AABCM1234F1Z5",
            buyerGstin = "27AABCU9603R1ZM",
            gstRatePercent = 18,
            isResellerOrder = false
        )
        repo.recordOrderIntoSplitTables(
            order = sampleOrder("ORD-BIZ-PENDING", subtotal = 500.0, ts = ts),
            userId = "user_biz_pending",
            userName = "New Shop",
            profileType = SplitProfileType.BUSINESS,
            businessGstin = "",
            buyerGstin = "",
            gstRatePercent = 18,
            isResellerOrder = false
        )
        repo.recordOrderIntoSplitTables(
            order = sampleOrder(
                "ORD-BIZ-RESELL",
                subtotal = 1300.0,
                baseSnapshot = 1000.0,
                marginSnapshot = 300.0,
                ts = ts
            ),
            userId = "user_biz_1",
            userName = "Subhom Enterprise",
            profileType = SplitProfileType.BUSINESS,
            businessGstin = "19AABCM1234F1Z5",
            buyerGstin = "",
            gstRatePercent = 18,
            isResellerOrder = true
        )
        repo.recordOrderIntoSplitTables(
            order = sampleOrder(
                "ORD-STU-RESELL",
                subtotal = 900.0,
                baseSnapshot = 700.0,
                marginSnapshot = 200.0,
                ts = ts
            ),
            userId = "user_stu_1",
            userName = "Riya Das",
            profileType = SplitProfileType.STUDENT,
            businessGstin = "ENR-2026/09", // must never yield GST_TAX_INVOICE
            buyerGstin = "",
            gstRatePercent = 18,
            isResellerOrder = true
        )

        // 5. Ordinary user is blocked from all Admin financial tables & reports
        val activeConfig = configStore.configFlow.first()
        assertTrue(SplitAccessGuard.shouldHideBillsForCaller(SplitAccessRole.USER, activeConfig))
        assertFalse(SplitAccessGuard.shouldHideBillsForCaller(SplitAccessRole.ADMIN, activeConfig))
        assertTrue(repo.getGstBillsGuarded(SplitAccessRole.USER, activeConfig).isFailure)
        assertTrue(repo.getSalesRecordsGuarded(SplitAccessRole.USER, activeConfig).isFailure)
        assertTrue(repo.getPayoutLogsGuarded(SplitAccessRole.USER, activeConfig).isFailure)
        assertTrue(repo.getMonthlyAdminReportGuarded(SplitAccessRole.USER, activeConfig, monthKey).isFailure)
        assertTrue(repo.exportMonthlyCsvGuarded(SplitAccessRole.USER, activeConfig, monthKey).isFailure)

        // 6. Admin receives 4 separated monthly GST reports strictly excluding Student records
        val bills = repo.getGstBillsGuarded(SplitAccessRole.ADMIN, activeConfig).getOrThrow()
        assertEquals(4, bills.size)
        assertEquals(
            SplitInvoiceType.NORMAL_BILL_RECEIPT.code,
            bills.first { it.orderNumber == "ORD-BIZ-PENDING" }.billType
        )
        assertEquals(
            SplitInvoiceType.STUDENT_PRACTICE.code,
            bills.first { it.orderNumber == "ORD-STU-RESELL" }.billType
        )

        val report = repo.getMonthlyAdminReportGuarded(SplitAccessRole.ADMIN, activeConfig, monthKey).getOrThrow()
        assertEquals(2, report.activeGstBillCount)
        assertEquals(1, report.normalReceiptCount)
        assertEquals(2, report.excludedStudentRecordCount) // 1 student sale + 1 student payout log

        // Own Product Sales: ONLY ORD-BIZ-OWN (B2B), excludes pending & student
        assertEquals(1, report.ownProductSales.recordCount)
        assertEquals(1, report.ownProductSales.b2bCount)
        assertEquals(0, report.ownProductSales.b2cCount)
        assertEquals(1000.0, report.ownProductSales.taxableAmountInr, 0.01)
        assertEquals(180.0, report.ownProductSales.gstAmountInr, 0.01)

        // Reseller Payouts & Commission/Margin: ONLY ORD-BIZ-RESELL, excludes student reseller
        assertEquals(1, report.resellerPayouts.recordCount)
        assertEquals(272.0, report.resellerPayouts.netPayoutInr, 0.01)
        assertEquals(100.0, report.commissionMargin.totalCommissionInr, 0.01)
        assertEquals(300.0, report.commissionMargin.totalMarginInr, 0.01)

        // TCS Summary: ONLY Business GST-active entries
        assertTrue(report.tcsSummary.totalTcsInr > 0.0)

        // Separate Student Ledger holds student activity completely isolated
        assertEquals(1, report.studentLedger.salesCount)
        assertEquals(1, report.studentLedger.resellerLogCount)
        assertEquals(200.0, report.studentLedger.totalStudentMarginInr, 0.01)

        // CSV Export contains all 4 sections
        val csv = repo.exportMonthlyCsvGuarded(SplitAccessRole.ADMIN, activeConfig, monthKey).getOrThrow()
        assertTrue(csv.contains("OWN_PRODUCT_SALES"))
        assertTrue(csv.contains("RESELLER_PAYOUTS"))
        assertTrue(csv.contains("COMMISSION_AND_MARGIN"))
        assertTrue(csv.contains("TCS_SUMMARY"))

        // 7. Disabling all flags restores safe legacy mode without losing records
        val legacyConfig = configStore.resetToLegacyDefaults()
        assertTrue(legacyConfig.isLegacyMode)
        assertFalse(SplitAccessGuard.shouldHideBillsForCaller(SplitAccessRole.USER, legacyConfig))
        assertTrue(SplitAccessGuard.canReadAdminFinancials(SplitAccessRole.USER, legacyConfig))
        assertEquals(4, database.splitDao().getAllGstBills().size)
    }

    private fun sampleOrder(
        orderNumber: String,
        subtotal: Double,
        baseSnapshot: Double = 0.0,
        marginSnapshot: Double = 0.0,
        ts: Long
    ) = OrderEntity(
        orderNumber = orderNumber,
        itemsSummary = "1x Test Item",
        subtotalInr = subtotal,
        gstAmountInr = 0.0,
        totalAmountInr = subtotal,
        paymentMethod = "UPI",
        paymentStatus = "VERIFIED_PAID",
        orderStatus = "Confirmed",
        shippingAddress = "Kolkata 700091",
        gstInvoiceNumber = "TMP-$orderNumber",
        basePriceSnapshot = baseSnapshot,
        resellerMarginSnapshot = marginSnapshot,
        createdAtMillis = ts
    )
}
