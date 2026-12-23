package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.OrderEntity
import com.example.data.local.SubhomDatabase
import com.example.data.repository.FinancialLedgerCalculator
import com.example.update.ApkVerificationResult
import com.example.update.AppUpdateVerifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateAndLedgerTest {

    private lateinit var context: Context
    private lateinit var database: SubhomDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, SubhomDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `parseVersionJson supports apkUrl and downloadUrl and enforces https`() {
        val jsonWithApkUrl = """
            {
              "versionCode": 2,
              "versionName": "1.0.1",
              "releaseNotes": "Bug fixes",
              "apkUrl": "https://github.com/biswasmahadeb701-glitch/ROCKY-shopping-app/releases/latest/download/app-debug.apk",
              "minSupportedVersionCode": 1,
              "forceUpdate": false
            }
        """.trimIndent()
        val parsed1 = AppUpdateVerifier.parseVersionJson(jsonWithApkUrl)
        assertEquals(2, parsed1.versionCode)
        assertEquals("1.0.1", parsed1.versionName)
        assertTrue(parsed1.apkUrl.startsWith("https://"))

        val jsonWithDownloadUrl = """
            {
              "versionCode": 3,
              "versionName": "1.0.2",
              "downloadUrl": "https://example.com/app.apk",
              "minSupportedVersionCode": 3,
              "forceUpdate": false
            }
        """.trimIndent()
        val parsed2 = AppUpdateVerifier.parseVersionJson(jsonWithDownloadUrl)
        assertEquals(3, parsed2.versionCode)
        assertEquals("https://example.com/app.apk", parsed2.apkUrl)

        var threwOnHttp = false
        try {
            AppUpdateVerifier.parseVersionJson(
                """{"versionCode": 2, "versionName": "1.0.1", "apkUrl": "http://insecure.example.com/app.apk"}"""
            )
        } catch (_: IllegalArgumentException) {
            threwOnHttp = true
        }
        assertTrue(threwOnHttp)
    }

    @Test
    fun `evaluateUpdate detects optional and mandatory updates properly`() {
        val optionalRemote = AppUpdateVerifier.parseVersionJson(
            """{"versionCode": 2, "versionName": "1.0.1", "apkUrl": "https://example.com/v2.apk", "minSupportedVersionCode": 1, "forceUpdate": false}"""
        )
        val upToDate = AppUpdateVerifier.evaluateUpdate(optionalRemote, currentVersionCode = 2)
        assertFalse(upToDate.isUpdateAvailable)
        assertFalse(upToDate.isMandatory)

        val optionalAvail = AppUpdateVerifier.evaluateUpdate(optionalRemote, currentVersionCode = 1)
        assertTrue(optionalAvail.isUpdateAvailable)
        assertFalse(optionalAvail.isMandatory)

        val mandatoryRemote = AppUpdateVerifier.parseVersionJson(
            """{"versionCode": 4, "versionName": "1.2.0", "apkUrl": "https://example.com/v4.apk", "minSupportedVersionCode": 3, "forceUpdate": false}"""
        )
        val mandatoryDecision = AppUpdateVerifier.evaluateUpdate(mandatoryRemote, currentVersionCode = 1)
        assertTrue(mandatoryDecision.isUpdateAvailable)
        assertTrue(mandatoryDecision.isMandatory)
    }

    @Test
    fun `verifyDownloadedApk rejects sha256 mismatch and invalid apk archives`() {
        val tempFile = File(context.cacheDir, "fake_update.apk")
        tempFile.writeText("not-a-valid-apk-zip-archive")

        val shaMismatch = AppUpdateVerifier.verifyDownloadedApk(
            context = context,
            apkFile = tempFile,
            expectedPackageName = context.packageName,
            expectedMinVersionCode = 1,
            expectedSha256 = "0000000000000000000000000000000000000000000000000000000000000000"
        )
        assertTrue(shaMismatch is ApkVerificationResult.Rejected)
        assertTrue((shaMismatch as ApkVerificationResult.Rejected).reason.contains("SHA-256"))

        val actualSha = AppUpdateVerifier.computeSha256(tempFile)
        val invalidArchive = AppUpdateVerifier.verifyDownloadedApk(
            context = context,
            apkFile = tempFile,
            expectedPackageName = context.packageName,
            expectedMinVersionCode = 1,
            expectedSha256 = actualSha
        )
        assertTrue(invalidArchive is ApkVerificationResult.Rejected)
        tempFile.delete()
    }

    @Test
    fun `double-entry ledger balances order and refund and prevents duplicate posting`() = runTest {
        val dao = database.subhomDao()
        val order = OrderEntity(
            orderNumber = "MRBS-100201",
            itemsSummary = "1x Royal Jamdani Silk Saree",
            subtotalInr = 2199.0,
            gstAmountInr = 104.71,
            totalAmountInr = 2199.0,
            paymentMethod = "UPI",
            paymentStatus = "VERIFIED_PAID",
            orderStatus = "Confirmed",
            shippingAddress = "Kolkata 700091",
            gstInvoiceNumber = "GST-10201"
        )

        val entries = FinancialLedgerCalculator.buildOrderJournalEntries(order, resellerMarginTotalInr = 400.0)
        assertTrue(FinancialLedgerCalculator.isBalanced(entries))

        dao.insertLedgerEntries(entries)
        // Re-inserting with same idempotency keys must be ignored
        dao.insertLedgerEntries(entries)

        val stored = dao.observeLedgerEntries().first()
        assertEquals(entries.size, stored.size)
        assertTrue(FinancialLedgerCalculator.isBalanced(stored))

        // Add balanced refund reversal
        val reversals = FinancialLedgerCalculator.buildRefundReversalEntries(order)
        dao.insertLedgerEntries(reversals)
        val afterRefund = dao.observeLedgerEntries().first()
        assertEquals(entries.size + 2, afterRefund.size)
        assertTrue(FinancialLedgerCalculator.isBalanced(afterRefund))

        val csv = FinancialLedgerCalculator.exportCsv(afterRefund)
        assertTrue(csv.contains("MRBS-100201"))
        assertTrue(csv.contains("TAX_GST"))
        assertTrue(csv.contains("TAX_TCS_TDS"))
    }

    @Test
    fun `delete account permanently clears personal data in preferences and database`() = runTest {
        val dao = database.subhomDao()
        val prefs = com.example.data.local.AppPreferences(context)
        dao.insertOrder(
            OrderEntity(
                orderNumber = "MRBS-999001",
                itemsSummary = "1x Test Item",
                subtotalInr = 500.0,
                gstAmountInr = 23.81,
                totalAmountInr = 500.0,
                paymentMethod = "UPI",
                paymentStatus = "VERIFIED_PAID",
                orderStatus = "Confirmed",
                shippingAddress = "Kolkata",
                gstInvoiceNumber = "GST-99901"
            )
        )
        dao.upsertSupplierProfile(
            com.example.data.local.SupplierProfileEntity(
                businessName = "Test Seller",
                gstin = "19AABCM1234F1Z5",
                enrolmentId = "",
                hasGst = true,
                pickupAddress = "Kolkata",
                bankAccountNumber = "1234",
                ifscCode = "SBIN0001234",
                upiId = "test@upi",
                verificationStatus = "Verified"
            )
        )

        dao.clearOrders()
        dao.clearSupplierProfile()
        prefs.clearAllPersonalAccountData()

        assertTrue(dao.observeOrders().first().isEmpty())
        assertEquals(null, dao.observeSupplierProfile().first())
        val updatedSettings = prefs.settingsFlow.first()
        assertFalse(updatedSettings.isLoggedIn)
        assertTrue(updatedSettings.accountDeleted)
        assertEquals("", updatedSettings.userName)
        assertEquals("", updatedSettings.userPhone)
        assertEquals("", updatedSettings.userEmail)
        assertEquals("", updatedSettings.savedUpiId)
    }
}
