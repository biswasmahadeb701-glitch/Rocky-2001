package com.example.gstsplit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*
import com.example.util.DeviceActions

/**
 * Admin-only GST, Billing & Monthly Reconciliation tab shown strictly inside
 * the unlocked Admin Dashboard. Regular users (role = user) never see this view.
 */
@Composable
fun AdminGstReportsTab(
    config: SplitTaxConfig,
    selectedMonth: String,
    businessProfiles: List<BusinessProfileEntity>,
    studentProfiles: List<StudentProfileEntity>,
    gstBills: List<GstBillEntity>,
    bundle: MonthlyAdminGstBundle,
    onUpdateFlags: (splitSaveEnabled: Boolean, hideUserBills: Boolean, adminOnlyReports: Boolean) -> Unit,
    onResetLegacyMode: () -> Unit,
    onSelectMonth: (String) -> Unit,
    onExportCsv: () -> String?
) {
    val context = LocalContext.current
    var monthInput by remember(selectedMonth) { mutableStateOf(selectedMonth) }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_gst_reports_tab")
    ) {
        // 1. Separate Configuration System Toggle Panel
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Split Configuration System",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MagentaPrimary
                            )
                            Text(
                                "configVersion: v${config.configVersion} • " +
                                    if (config.isLegacyMode) "Legacy Mode" else "Split & Private Mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (config.isLegacyMode) WarningAmber else SuccessGreen
                            )
                        }
                        Icon(Icons.Outlined.Tune, contentDescription = null, tint = MagentaPrimary)
                    }

                    ConfigToggleRow(
                        title = "splitSaveEnabled",
                        subtitle = "Save Business & Student into separate database tables",
                        checked = config.splitSaveEnabled,
                        testTag = "config_toggle_split_save",
                        onCheckedChange = {
                            onUpdateFlags(it, config.hideUserBills, config.adminOnlyReports)
                        }
                    )
                    ConfigToggleRow(
                        title = "hideUserBills",
                        subtitle = "Hide invoices, tax breakdowns & downloads from regular users",
                        checked = config.hideUserBills,
                        testTag = "config_toggle_hide_bills",
                        onCheckedChange = {
                            onUpdateFlags(config.splitSaveEnabled, it, config.adminOnlyReports)
                        }
                    )
                    ConfigToggleRow(
                        title = "adminOnlyReports",
                        subtitle = "Restrict bills, sales, payouts & reports to role=admin",
                        checked = config.adminOnlyReports,
                        testTag = "config_toggle_admin_reports",
                        onCheckedChange = {
                            onUpdateFlags(config.splitSaveEnabled, config.hideUserBills, it)
                        }
                    )

                    OutlinedButton(
                        onClick = onResetLegacyMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("config_reset_legacy_btn")
                    ) {
                        Icon(Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Disable All Flags (Safe Legacy Mode)")
                    }
                }
            }
        }

        // 2. Separated Profile Overview
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SummaryMiniCard(
                    title = "Business Profiles",
                    primaryValue = "${businessProfiles.size}",
                    secondaryValue = "${businessProfiles.count { it.gstStatus == BusinessGstStatus.ACTIVE.label }} Active GST • " +
                        "${businessProfiles.count { it.gstStatus != BusinessGstStatus.ACTIVE.label }} Pending",
                    accent = MagentaPrimary,
                    modifier = Modifier.weight(1f)
                )
                SummaryMiniCard(
                    title = "Student Profiles",
                    primaryValue = "${studentProfiles.size}",
                    secondaryValue = "Excluded from GST reports",
                    accent = WarningAmber,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 3. Month Filter & CA Export
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Monthly GST Portal & CA Reconciliation",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = monthInput,
                            onValueChange = { monthInput = it.take(7) },
                            label = { Text("Month (YYYY-MM)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_gst_month_input")
                        )
                        Button(
                            onClick = { onSelectMonth(monthInput.trim()) },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("admin_gst_month_apply_btn")
                        ) {
                            Text("Apply", color = Color.White)
                        }
                    }

                    Surface(
                        color = SuccessContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Active Tax Invoices: ${bundle.activeGstBillCount} • " +
                                "Normal Receipts: ${bundle.normalReceiptCount} • " +
                                "Student Records Excluded: ${bundle.excludedStudentRecordCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SuccessGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Button(
                        onClick = {
                            onExportCsv()?.let { csv ->
                                DeviceActions.shareText(
                                    context,
                                    "GST Monthly Report ${bundle.monthKey}",
                                    csv
                                )
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("admin_gst_export_csv_btn")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("Export Monthly CA CSV (${bundle.monthKey})", color = Color.White)
                    }
                }
            }
        }

        // 4. Four Separate Official Business GST Reports (Students Strictly Excluded)
        item {
            ReportCard(
                title = "1. Own Product Sales (Active GST Only)",
                count = bundle.ownProductSales.recordCount,
                lines = listOf(
                    "B2B: ${bundle.ownProductSales.b2bCount} • B2C: ${bundle.ownProductSales.b2cCount}",
                    "Taxable: ₹${"%.2f".format(bundle.ownProductSales.taxableAmountInr)} • GST: ₹${"%.2f".format(bundle.ownProductSales.gstAmountInr)}",
                    "Total Sales: ₹${"%.2f".format(bundle.ownProductSales.totalAmountInr)}"
                )
            )
        }
        item {
            ReportCard(
                title = "2. Reseller Payouts (Business Only)",
                count = bundle.resellerPayouts.recordCount,
                lines = listOf(
                    "Gross Resell Value: ₹${"%.2f".format(bundle.resellerPayouts.grossAmountInr)}",
                    "GST on Commission: ₹${"%.2f".format(bundle.resellerPayouts.gstOnCommissionInr)}",
                    "Net Payout: ₹${"%.2f".format(bundle.resellerPayouts.netPayoutInr)}"
                )
            )
        }
        item {
            ReportCard(
                title = "3. Commission & Margin (Business Only)",
                count = bundle.commissionMargin.recordCount,
                lines = listOf(
                    "Total Commission: ₹${"%.2f".format(bundle.commissionMargin.totalCommissionInr)}",
                    "Total Margin: ₹${"%.2f".format(bundle.commissionMargin.totalMarginInr)}",
                    "GST on Commission: ₹${"%.2f".format(bundle.commissionMargin.gstOnCommissionInr)}"
                )
            )
        }
        item {
            ReportCard(
                title = "4. TCS Summary (Active GST Only)",
                count = bundle.tcsSummary.eligibleRecordCount,
                lines = listOf(
                    "Sales TCS: ₹${"%.2f".format(bundle.tcsSummary.salesTcsInr)}",
                    "Payout TCS: ₹${"%.2f".format(bundle.tcsSummary.payoutTcsInr)}",
                    "Total TCS Reserve: ₹${"%.2f".format(bundle.tcsSummary.totalTcsInr)}"
                )
            )
        }

        // 5. Completely Separated Student Ledger (Never Included in GST Reports)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Separate Student Ledger (Excluded from GST)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = WarningAmber
                    )
                    Text(
                        "Practice Sales: ${bundle.studentLedger.salesCount} • Reseller Logs: ${bundle.studentLedger.resellerLogCount}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Practice Total: ₹${"%.2f".format(bundle.studentLedger.totalPracticeAmountInr)} • " +
                            "Discount: ₹${"%.2f".format(bundle.studentLedger.totalDiscountInr)} • " +
                            "Margin: ₹${"%.2f".format(bundle.studentLedger.totalStudentMarginInr)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        // 6. Admin-Only Bills Preview (gst_bills)
        item {
            Text(
                "Generated Bills & Receipts (Admin Only • ${gstBills.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }
        if (gstBills.isEmpty()) {
            item {
                Text(
                    "No bills logged yet in split tables.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else {
            items(gstBills.take(20), key = { it.id }) { bill ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(bill.billNumber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                bill.billType,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (bill.billType == SplitInvoiceType.GST_TAX_INVOICE.code) SuccessGreen else TextSecondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            "${bill.userName} (${bill.profileType}) • ${bill.buyerType} • Order ${bill.orderNumber}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            "Taxable: ₹${"%.2f".format(bill.taxableAmountInr)} • GST: ₹${"%.2f".format(bill.gstAmountInr)} • Total: ₹${"%.2f".format(bill.totalAmountInr)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SummaryMiniCard(
    title: String,
    primaryValue: String,
    secondaryValue: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Text(primaryValue, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = accent)
            Text(secondaryValue, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
    }
}

@Composable
private fun ReportCard(
    title: String,
    count: Int,
    lines: List<String>
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("$count rec", style = MaterialTheme.typography.labelSmall, color = MagentaPrimary, fontWeight = FontWeight.SemiBold)
            }
            lines.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
    }
}
