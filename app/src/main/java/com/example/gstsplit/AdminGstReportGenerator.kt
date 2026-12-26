package com.example.gstsplit

/**
 * Admin-only monthly GST & reconciliation reports for CA / GST portal filing.
 * All 4 official GST reports STRICTLY exclude every record where profile_type == "student".
 */
data class OwnProductSalesReport(
    val recordCount: Int = 0,
    val b2bCount: Int = 0,
    val b2cCount: Int = 0,
    val taxableAmountInr: Double = 0.0,
    val gstAmountInr: Double = 0.0,
    val totalAmountInr: Double = 0.0
)

data class ResellerPayoutsReport(
    val recordCount: Int = 0,
    val grossAmountInr: Double = 0.0,
    val netPayoutInr: Double = 0.0,
    val gstOnCommissionInr: Double = 0.0
)

data class CommissionMarginReport(
    val recordCount: Int = 0,
    val totalCommissionInr: Double = 0.0,
    val totalMarginInr: Double = 0.0,
    val gstOnCommissionInr: Double = 0.0
)

data class TcsSummaryReport(
    val eligibleRecordCount: Int = 0,
    val salesTcsInr: Double = 0.0,
    val payoutTcsInr: Double = 0.0,
    val totalTcsInr: Double = 0.0
)

data class StudentLedgerSummary(
    val salesCount: Int = 0,
    val resellerLogCount: Int = 0,
    val totalPracticeAmountInr: Double = 0.0,
    val totalDiscountInr: Double = 0.0,
    val totalStudentMarginInr: Double = 0.0
)

data class MonthlyAdminGstBundle(
    val monthKey: String,
    val activeGstBillCount: Int,
    val normalReceiptCount: Int,
    val excludedStudentRecordCount: Int,
    val ownProductSales: OwnProductSalesReport,
    val resellerPayouts: ResellerPayoutsReport,
    val commissionMargin: CommissionMarginReport,
    val tcsSummary: TcsSummaryReport,
    val studentLedger: StudentLedgerSummary
)

object AdminGstReportGenerator {

    fun buildMonthlyBundle(
        monthKey: String,
        salesRecords: List<SalesRecordEntity>,
        payoutLogs: List<PayoutCommissionLogEntity>,
        bills: List<GstBillEntity>
    ): MonthlyAdminGstBundle {
        val monthSales = salesRecords.filter { it.monthKey == monthKey }
        val monthPayouts = payoutLogs.filter { it.monthKey == monthKey }
        val monthBills = bills.filter { it.monthKey == monthKey }

        // STRICT EXCLUSION: Student records NEVER enter official Business GST reports.
        val businessSales = monthSales.filter {
            it.profileType.equals(SplitProfileType.BUSINESS.code, ignoreCase = true)
        }
        val activeGstBusinessSales = businessSales.filter {
            it.businessGstActive && it.invoiceType == SplitInvoiceType.GST_TAX_INVOICE.code
        }
        val studentSales = monthSales.filter {
            it.profileType.equals(SplitProfileType.STUDENT.code, ignoreCase = true)
        }

        val businessPayouts = monthPayouts.filter {
            it.profileType.equals(SplitProfileType.BUSINESS.code, ignoreCase = true)
        }
        val studentPayouts = monthPayouts.filter {
            it.profileType.equals(SplitProfileType.STUDENT.code, ignoreCase = true)
        }

        val ownSales = activeGstBusinessSales.filter { it.saleCategory == "OWN_PRODUCT" }
        val ownProductReport = OwnProductSalesReport(
            recordCount = ownSales.size,
            b2bCount = ownSales.count { it.buyerType == BuyerClassification.B2B.code },
            b2cCount = ownSales.count { it.buyerType == BuyerClassification.B2C.code },
            taxableAmountInr = SplitProfilePolicy.round2(ownSales.sumOf { it.taxableAmountInr }),
            gstAmountInr = SplitProfilePolicy.round2(ownSales.sumOf { it.gstAmountInr }),
            totalAmountInr = SplitProfilePolicy.round2(ownSales.sumOf { it.totalAmountInr })
        )

        val resellerPayoutEntries = businessPayouts.filter { it.logCategory == "RESELLER_PAYOUT" }
        val resellerPayoutsReport = ResellerPayoutsReport(
            recordCount = resellerPayoutEntries.size,
            grossAmountInr = SplitProfilePolicy.round2(resellerPayoutEntries.sumOf { it.grossAmountInr }),
            netPayoutInr = SplitProfilePolicy.round2(resellerPayoutEntries.sumOf { it.netPayoutInr }),
            gstOnCommissionInr = SplitProfilePolicy.round2(resellerPayoutEntries.sumOf { it.gstOnCommissionInr })
        )

        val commEntries = businessPayouts.filter {
            it.logCategory == "COMMISSION_MARGIN" || it.logCategory == "RESELLER_PAYOUT"
        }
        val commReport = CommissionMarginReport(
            recordCount = commEntries.size,
            totalCommissionInr = SplitProfilePolicy.round2(commEntries.sumOf { it.commissionInr }),
            totalMarginInr = SplitProfilePolicy.round2(commEntries.sumOf { it.marginInr }),
            gstOnCommissionInr = SplitProfilePolicy.round2(commEntries.sumOf { it.gstOnCommissionInr })
        )

        val salesTcs = SplitProfilePolicy.round2(activeGstBusinessSales.sumOf { it.tcsAmountInr })
        val payoutTcs = SplitProfilePolicy.round2(businessPayouts.sumOf { it.tcsAmountInr })
        val tcsReport = TcsSummaryReport(
            eligibleRecordCount = activeGstBusinessSales.count { it.tcsAmountInr > 0.0 } +
                businessPayouts.count { it.tcsAmountInr > 0.0 },
            salesTcsInr = salesTcs,
            payoutTcsInr = payoutTcs,
            totalTcsInr = SplitProfilePolicy.round2(salesTcs + payoutTcs)
        )

        val studentSummary = StudentLedgerSummary(
            salesCount = studentSales.size,
            resellerLogCount = studentPayouts.size,
            totalPracticeAmountInr = SplitProfilePolicy.round2(studentSales.sumOf { it.totalAmountInr }),
            totalDiscountInr = SplitProfilePolicy.round2(studentSales.sumOf { it.discountAmountInr }),
            totalStudentMarginInr = SplitProfilePolicy.round2(studentPayouts.sumOf { it.marginInr })
        )

        val activeTaxBills = monthBills.count {
            it.profileType == SplitProfileType.BUSINESS.code &&
                it.billType == SplitInvoiceType.GST_TAX_INVOICE.code
        }
        val normalReceipts = monthBills.count {
            it.billType == SplitInvoiceType.NORMAL_BILL_RECEIPT.code
        }

        return MonthlyAdminGstBundle(
            monthKey = monthKey,
            activeGstBillCount = activeTaxBills,
            normalReceiptCount = normalReceipts,
            excludedStudentRecordCount = studentSales.size + studentPayouts.size,
            ownProductSales = ownProductReport,
            resellerPayouts = resellerPayoutsReport,
            commissionMargin = commReport,
            tcsSummary = tcsReport,
            studentLedger = studentSummary
        )
    }

    fun exportMonthlyCsv(bundle: MonthlyAdminGstBundle): String = buildString {
        appendLine("Section,Month,Count,MetricA,MetricB,MetricC,Notes")
        appendLine(
            "OWN_PRODUCT_SALES,${bundle.monthKey},${bundle.ownProductSales.recordCount}," +
                "Taxable=${bundle.ownProductSales.taxableAmountInr}," +
                "GST=${bundle.ownProductSales.gstAmountInr}," +
                "Total=${bundle.ownProductSales.totalAmountInr}," +
                "B2B=${bundle.ownProductSales.b2bCount}|B2C=${bundle.ownProductSales.b2cCount}|StudentsExcluded=${bundle.excludedStudentRecordCount}"
        )
        appendLine(
            "RESELLER_PAYOUTS,${bundle.monthKey},${bundle.resellerPayouts.recordCount}," +
                "Gross=${bundle.resellerPayouts.grossAmountInr}," +
                "NetPayout=${bundle.resellerPayouts.netPayoutInr}," +
                "GstOnComm=${bundle.resellerPayouts.gstOnCommissionInr}," +
                "BusinessOnly"
        )
        appendLine(
            "COMMISSION_AND_MARGIN,${bundle.monthKey},${bundle.commissionMargin.recordCount}," +
                "Commission=${bundle.commissionMargin.totalCommissionInr}," +
                "Margin=${bundle.commissionMargin.totalMarginInr}," +
                "GstOnComm=${bundle.commissionMargin.gstOnCommissionInr}," +
                "BusinessOnly"
        )
        appendLine(
            "TCS_SUMMARY,${bundle.monthKey},${bundle.tcsSummary.eligibleRecordCount}," +
                "SalesTCS=${bundle.tcsSummary.salesTcsInr}," +
                "PayoutTCS=${bundle.tcsSummary.payoutTcsInr}," +
                "TotalTCS=${bundle.tcsSummary.totalTcsInr}," +
                "ForGstPortalAndCA"
        )
    }
}
