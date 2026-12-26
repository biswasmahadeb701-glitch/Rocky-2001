package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SubhomDatabase
import com.example.emergency.EmergencyAccountRole
import com.example.emergency.EmergencyOwnerPermission
import com.example.emergency.EmergencySession
import com.example.voicelock.EmergencyLockDuration
import com.example.voicelock.EmergencyVoiceLockApiClient
import com.example.voicelock.EmergencyVoiceLockPolicy
import com.example.voicelock.EmergencyVoiceLockRepository
import com.example.voicelock.VoicePhraseMatchResult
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EmergencyVoiceLockTest {

    private lateinit var context: Context
    private lateinit var database: SubhomDatabase
    private lateinit var repo: EmergencyVoiceLockRepository

    private val verifiedOwnerSession: EmergencySession
        get() {
            val now = System.currentTimeMillis()
            return EmergencySession(
                userId = "owner-001",
                businessName = "Subhom Bazaar",
                email = "owner@example.com",
                role = EmergencyAccountRole.OWNER,
                permissions = EmergencyOwnerPermission.entries.toSet(),
                profilePhotoUrl = "https://example.com/owner.jpg",
                accessToken = "tok-owner-verified",
                expiresAtEpochMs = now + 3_600_000L,
                tokenRevoked = false,
                serverVerifiedAtEpochMs = now,
                lockedByBiometric = false,
                ownerPhotoVerifiedAtEpochMs = now,
                ownerBiometricVerifiedAtEpochMs = now
            )
        }

    private val publicUserSession: EmergencySession
        get() {
            val now = System.currentTimeMillis()
            return EmergencySession(
                userId = "pub-001",
                businessName = "Guest",
                email = "customer@example.com",
                role = EmergencyAccountRole.PUBLIC_USER,
                permissions = emptySet(),
                accessToken = "tok-public",
                expiresAtEpochMs = now + 3_600_000L,
                serverVerifiedAtEpochMs = now
            )
        }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, SubhomDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = EmergencyVoiceLockRepository(database.emergencyLockDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `exact 3 emergency phrases match and unrelated phrases are rejected`() {
        val m1 = EmergencyVoiceLockPolicy.matchEmergencyPhrase("I am Shubham and Mahadev not safe!")
        assertTrue(m1 is VoicePhraseMatchResult.Matched)
        assertEquals("I am Shubham and Mahadev not safe", (m1 as VoicePhraseMatchResult.Matched).canonicalPhrase)

        val m2 = EmergencyVoiceLockPolicy.matchEmergencyPhrase(listOf("random hello", "  shubham not safe. "))
        assertTrue(m2 is VoicePhraseMatchResult.Matched)
        assertEquals("Shubham not safe", (m2 as VoicePhraseMatchResult.Matched).canonicalPhrase)

        val m3 = EmergencyVoiceLockPolicy.matchEmergencyPhrase("i am not safe")
        assertTrue(m3 is VoicePhraseMatchResult.Matched)
        assertEquals("I am not safe", (m3 as VoicePhraseMatchResult.Matched).canonicalPhrase)

        assertTrue(EmergencyVoiceLockPolicy.matchEmergencyPhrase("hello world") is VoicePhraseMatchResult.NoMatch)
        assertTrue(EmergencyVoiceLockPolicy.matchEmergencyPhrase("I am safe") is VoicePhraseMatchResult.NoMatch)
        assertTrue(EmergencyVoiceLockPolicy.matchEmergencyPhrase("Shubham not safe please help now") is VoicePhraseMatchResult.NoMatch)
    }

    @Test
    fun `only 4 day and 6 day durations are allowed`() {
        assertTrue(EmergencyVoiceLockPolicy.isValidDurationDays(4))
        assertTrue(EmergencyVoiceLockPolicy.isValidDurationDays(6))
        assertFalse(EmergencyVoiceLockPolicy.isValidDurationDays(1))
        assertFalse(EmergencyVoiceLockPolicy.isValidDurationDays(5))
        assertFalse(EmergencyVoiceLockPolicy.isValidDurationDays(30))
    }

    @Test
    fun `unauthorized and unverified sessions cannot access or trigger voice lock`() = runTest {
        val enrollDeny = repo.saveVoiceEnrollmentHash(publicUserSession, "I am not safe")
        assertFalse(enrollDeny.success)
        assertEquals(403, enrollDeny.statusCode)

        val activateDeny = repo.activateByVoice(
            baseUrl = "",
            ownerSession = publicUserSession,
            transcriptCandidates = listOf("I am not safe"),
            duration = EmergencyLockDuration.FOUR_DAYS
        )
        assertFalse(activateDeny.success)
        assertEquals(403, activateDeny.statusCode)

        val unverifiedOwner = verifiedOwnerSession.copy(ownerBiometricVerifiedAtEpochMs = 0L)
        val unverifiedDeny = repo.activateByVoice(
            baseUrl = "",
            ownerSession = unverifiedOwner,
            transcriptCandidates = listOf("Shubham not safe"),
            duration = EmergencyLockDuration.SIX_DAYS
        )
        assertFalse(unverifiedDeny.success)
        assertEquals(403, unverifiedDeny.statusCode)

        val statusDeny = repo.refreshOwnerStatus("", publicUserSession)
        assertFalse(statusDeny.success)
        assertEquals(403, statusDeny.statusCode)
    }

    @Test
    fun `verified owner activates 4d and 6d locks with separate owner and public timers`() = runTest {
        val res4d = repo.activateByVoice(
            baseUrl = "",
            ownerSession = verifiedOwnerSession,
            transcriptCandidates = listOf("I am Shubham and Mahadev not safe"),
            duration = EmergencyLockDuration.FOUR_DAYS
        )
        assertTrue(res4d.success)
        val snap = repo.observePrivateLockState().first()
        assertTrue(snap.ownerVerificationLocked)
        assertTrue(snap.websiteControlLocked)
        assertEquals(4, snap.durationDays)

        val ownerCd = snap.ownerVerificationCountdown()
        val webCd = snap.websiteControlCountdown()
        assertTrue(ownerCd.isActive)
        assertTrue(webCd.isActive)
        assertTrue(ownerCd.formatOwnerDetailed().contains(":"))

        // Public projection hides Owner Verification completely & shows D H M only
        val pub = repo.observePublicMaintenanceState().first()
        assertTrue(pub.restricted)
        val pubText = pub.countdown().formatPublicSimple()
        assertTrue(pubText.contains("d ") && pubText.contains("h ") && pubText.endsWith("m"))
        assertFalse(pub.publicMessage.lowercase().contains("owner"))
        assertFalse(pub.publicMessage.lowercase().contains("voice"))
        assertFalse(pub.publicMessage.lowercase().contains("shubham"))

        // 6-day activation updates both locked sections
        val res6d = repo.activateByVoice(
            baseUrl = "",
            ownerSession = verifiedOwnerSession,
            transcriptCandidates = listOf("Shubham not safe"),
            duration = EmergencyLockDuration.SIX_DAYS
        )
        assertTrue(res6d.success)
        val snap6 = repo.getSnapshot()
        assertEquals(6, snap6.durationDays)
        assertTrue(snap6.ownerVerificationCountdown().days >= 5)

        // Deactivation rejects wrong confirmation text and public user
        assertFalse(repo.deactivateLock("", publicUserSession, "UNLOCK").success)
        assertFalse(repo.deactivateLock("", verifiedOwnerSession, "wrong").success)
        assertTrue(repo.deactivateLock("", verifiedOwnerSession, "UNLOCK").success)
        val afterUnlock = repo.getSnapshot()
        assertFalse(afterUnlock.isAnyLockActive())
    }

    @Test
    fun `server timestamp offset prevents device clock tampering and public parser strips private info`() {
        val deviceNow = 1_767_000_000_000L
        val realServerNow = 1_766_000_000_000L // Device clock jumped forward ~11.5 days
        val expiresAt = realServerNow + EmergencyLockDuration.FOUR_DAYS.durationMillis

        val parsedPub = EmergencyVoiceLockApiClient.parsePublicStatusJson(
            rawJson = """
                {
                  "restricted": true,
                  "restrictionExpiresAtEpochMs": $expiresAt,
                  "serverTimeEpochMs": $realServerNow,
                  "ownerVerificationLocked": true,
                  "triggeredByPhraseHash": "secret_should_be_ignored"
                }
            """.trimIndent(),
            deviceNowEpochMs = deviceNow
        )
        assertTrue(parsedPub.success)
        val pubState = parsedPub.data!!
        assertTrue(pubState.restricted)
        // Even though deviceNow > expiresAt, serverClockOffset keeps countdown active!
        assertTrue(pubState.countdown(deviceNow).isActive)
        assertEquals(4L, pubState.countdown(deviceNow).days)
        val oneSecLater = pubState.countdown(deviceNow + 1_000L)
        assertEquals(3L, oneSecLater.days)
        assertEquals(23L, oneSecLater.hours)
        assertEquals(59L, oneSecLater.minutes)
        assertEquals(59L, oneSecLater.seconds)
    }

    @Test
    fun `customer features remain operational during active emergency lock`() {
        val alwaysAllowed = listOf(
            "register", "login", "browse", "shopping", "cart",
            "orders", "payments", "shipping", "account_management",
            "update_gmail", "update_password"
        )
        alwaysAllowed.forEach { feature ->
            assertTrue("Expected $feature to remain operational", EmergencyVoiceLockPolicy.canCustomerFeatureOperate(feature))
        }
    }
}
