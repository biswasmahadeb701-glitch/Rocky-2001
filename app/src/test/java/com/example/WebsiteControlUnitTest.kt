package com.example

import com.example.data.local.WebsiteInfraEntity
import com.example.website.AdminPermission
import com.example.website.AdminRole
import com.example.website.ExpiryAlertEngine
import com.example.website.InputSanitizer
import com.example.website.PasswordHasher
import com.example.website.RbacPolicy
import com.example.website.TotpManager
import com.example.website.WebsiteControlAccessGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class WebsiteControlUnitTest {

    @Test
    fun rbacEnforcesLeastPrivilegePerRole() {
        assertTrue(RbacPolicy.hasPermission(AdminRole.SUPER_ADMIN, AdminPermission.TRIGGER_DEPLOYMENT))
        assertTrue(RbacPolicy.hasPermission(AdminRole.SUPER_ADMIN, AdminPermission.MANAGE_SECURITY_AND_RBAC))
        assertTrue(RbacPolicy.hasPermission(AdminRole.CONTENT_EDITOR, AdminPermission.EDIT_CONTENT_AND_BANNERS))
        assertFalse(RbacPolicy.hasPermission(AdminRole.CONTENT_EDITOR, AdminPermission.TRIGGER_DEPLOYMENT))
        assertFalse(RbacPolicy.hasPermission(AdminRole.CONTENT_EDITOR, AdminPermission.TOGGLE_MAINTENANCE))
        assertTrue(RbacPolicy.hasPermission(AdminRole.ORDER_MANAGER, AdminPermission.MANAGE_ORDERS))
        assertFalse(RbacPolicy.hasPermission(AdminRole.ORDER_MANAGER, AdminPermission.MANAGE_BACKUPS))
        assertTrue(RbacPolicy.hasPermission(AdminRole.VIEWER, AdminPermission.VIEW_DASHBOARD))
        assertFalse(RbacPolicy.hasPermission(AdminRole.VIEWER, AdminPermission.EDIT_CONTENT_AND_BANNERS))
    }

    @Test
    fun passwordHasherProducesVerifiableSaltedPbkdf2Hash() {
        val hash1 = PasswordHasher.hashPin("482910")
        val hash2 = PasswordHasher.hashPin("482910")
        assertTrue(hash1.startsWith("pbkdf2$"))
        assertTrue(hash1 != hash2) // unique random salt per hash
        assertTrue(PasswordHasher.verifyPin("482910", hash1))
        assertFalse(PasswordHasher.verifyPin("482911", hash1))
    }

    @Test
    fun totpGeneratesAndVerifiesSixDigitCodeAcrossDriftWindow() {
        val secret = TotpManager.generateSecretBase32()
        val fixedEpoch = 1_760_000_000L
        val code = TotpManager.generateCode(secret, fixedEpoch)
        assertEquals(6, code.length)
        assertTrue(code.all { it.isDigit() })
        assertTrue(TotpManager.verifyCode(secret, code, fixedEpoch))
        assertTrue(TotpManager.verifyCode(secret, code, fixedEpoch + 25L, windowSteps = 1))
        assertFalse(TotpManager.verifyCode(secret, "000000".takeIf { it != code } ?: "999999", fixedEpoch))
    }

    @Test
    fun inputSanitizerBlocksHtmlScriptAndSsrfUrls() {
        assertTrue(InputSanitizer.containsUnsafeMarkup("<script>alert(1)</script>"))
        assertTrue(InputSanitizer.containsUnsafeMarkup("<img src=x onerror=alert(1)>"))
        assertTrue(InputSanitizer.containsUnsafeMarkup("javascript:alert(1)"))
        assertFalse(InputSanitizer.containsUnsafeMarkup("Flat 25% Festive Sale! Free delivery."))

        val cleaned = InputSanitizer.sanitizePlainText("Hello <b>World</b> <script>evil()</script>")
        assertFalse(cleaned.contains("<script", ignoreCase = true))
        assertFalse(cleaned.contains("<b>", ignoreCase = true))

        assertTrue(InputSanitizer.validateSafeHttpsUrl("http://example.com").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://127.0.0.1/api").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://169.254.169.254/latest").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://192.168.1.5/admin").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://localhost:8443").isFailure)
        assertTrue(InputSanitizer.validateSafeHttpsUrl("https://mahadebrajlakshibiswassubhom.com/api").isSuccess)

        assertTrue(InputSanitizer.isValidGithubSegment("biswasmahadeb701-glitch"))
        assertFalse(InputSanitizer.isValidGithubSegment("../etc/passwd"))
    }

    @Test
    fun expiryEngineEvaluatesThresholdsDedupKeysAndBilingualVoiceText() {
        assertNull(ExpiryAlertEngine.matchThreshold(45))
        assertEquals(30, ExpiryAlertEngine.matchThreshold(30))
        assertEquals(30, ExpiryAlertEngine.matchThreshold(22))
        assertEquals(15, ExpiryAlertEngine.matchThreshold(15))
        assertEquals(7, ExpiryAlertEngine.matchThreshold(7))
        assertEquals(3, ExpiryAlertEngine.matchThreshold(3))
        assertEquals(1, ExpiryAlertEngine.matchThreshold(1))
        assertEquals(0, ExpiryAlertEngine.matchThreshold(0))
        assertEquals(0, ExpiryAlertEngine.matchThreshold(-4))

        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, 3)
        }
        val isoIn3Days = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        val infra = WebsiteInfraEntity(
            id = 7L,
            recordType = "DOMAIN",
            serviceName = "mahadebrajlakshibiswassubhom.com",
            providerName = "Registrar",
            expiryDateIso = isoIn3Days
        )
        val eval = ExpiryAlertEngine.evaluate(infra, now)
        assertEquals(3, eval.daysRemaining)
        assertEquals(3, eval.matchedThreshold)
        assertEquals("CRITICAL", eval.urgencyLevel)
        assertNotNull(eval.dedupKey)
        assertEquals("7_3_$isoIn3Days", eval.dedupKey)
        assertTrue(eval.messageBn.contains("৩"))
        assertTrue(eval.messageEn.contains("3 days"))

        assertEquals(
            "সতর্কতা! আপনার ওয়েবসাইটের ডোমেইন বা হোস্টিং-এর মেয়াদ আর ৩ দিন বাকি আছে। দ্রুত রিনিউ করুন।",
            ExpiryAlertEngine.sampleBengaliAlert(3)
        )
        assertEquals(
            "Warning! Your website domain or hosting subscription will expire in 3 days. Please renew it immediately.",
            ExpiryAlertEngine.sampleEnglishAlert(3)
        )
    }

    @Test
    fun accessGateEnforcesOwnerRoleFlagAndAllowlists() {
        // Logged out -> always hidden
        assertFalse(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = false,
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true
            )
        )
        // Customer role even with flag enabled -> hidden
        assertFalse(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = true,
                userRole = WebsiteControlAccessGate.CUSTOMER_ROLE,
                showWebsiteControlFlag = true
            )
        )
        // Owner role with flag disabled (default review mode) -> hidden
        assertFalse(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = true,
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = false
            )
        )
        // Owner role with flag enabled and no allowlist -> visible
        assertTrue(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = true,
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true
            )
        )
        // Email allowlist enforcement
        assertFalse(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = true,
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true,
                userEmail = "user@example.com",
                allowedOwnerEmailsCsv = "owner@example.com, admin@example.com"
            )
        )
        assertTrue(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = true,
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true,
                userEmail = "OWNER@EXAMPLE.COM",
                allowedOwnerEmailsCsv = "owner@example.com, admin@example.com"
            )
        )
        // Device ID allowlist enforcement
        assertFalse(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = true,
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true,
                deviceId = "other-device-123",
                allowedDeviceIdsCsv = "owner-device-abc, backup-device-xyz"
            )
        )
        assertTrue(
            WebsiteControlAccessGate.canShowWebsiteControl(
                isLoggedIn = true,
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true,
                deviceId = "owner-device-abc",
                allowedDeviceIdsCsv = "owner-device-abc, backup-device-xyz"
            )
        )
    }

    @Test
    fun accessGateBlocksAdminApiWithoutOwnerFlagAndToken() {
        assertFalse(
            WebsiteControlAccessGate.canCallAdminApi(
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true,
                bearerToken = ""
            )
        )
        assertFalse(
            WebsiteControlAccessGate.canCallAdminApi(
                userRole = WebsiteControlAccessGate.CUSTOMER_ROLE,
                showWebsiteControlFlag = true,
                bearerToken = "valid-jwt-token"
            )
        )
        assertFalse(
            WebsiteControlAccessGate.canCallAdminApi(
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = false,
                bearerToken = "valid-jwt-token"
            )
        )
        assertTrue(
            WebsiteControlAccessGate.canCallAdminApi(
                userRole = WebsiteControlAccessGate.OWNER_ROLE,
                showWebsiteControlFlag = true,
                bearerToken = "valid-jwt-token"
            )
        )
    }
}
