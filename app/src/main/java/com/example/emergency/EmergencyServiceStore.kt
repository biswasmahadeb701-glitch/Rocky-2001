package com.example.emergency

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.system.MiniJson
import com.example.website.SecureTokenStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.emergencyDataStore by preferencesDataStore(name = "emergency_service_store")

data class EmergencyPersistedState(
    val session: EmergencySession = EmergencySession(),
    val biometricEnabled: Boolean = false,
    val accountPhotoUrls: Map<String, String> = emptyMap(),
    val transferHistory: List<OwnershipTransferRecord> = emptyList(),
    val backups: List<EmergencyBackupSnapshot> = emptyList(),
    val lastWebsiteSyncEpochMs: Long = 0L,
    val lastWebsiteSyncStatus: String = "Not synced yet",
    val referencePhotoUrl: String = "",
    val photoAuditHistory: List<OwnerPhotoAuditRecord> = emptyList(),
    val modeSyncStatus: ModeSyncStatus = ModeSyncStatus()
)

/**
 * Isolated encrypted DataStore for the modular Emergency Service feature.
 * Access tokens are encrypted via Android Keystore AES-256-GCM (SecureTokenStore).
 * Passwords are NEVER stored locally. Existing Room schema and AppPreferences remain untouched.
 */
class EmergencyServiceStore(private val context: Context) {

    private object Keys {
        val USER_ID = stringPreferencesKey("es_user_id")
        val BIZ_NAME = stringPreferencesKey("es_biz_name")
        val EMAIL = stringPreferencesKey("es_email")
        val ROLE = stringPreferencesKey("es_role")
        val PERMISSIONS_CSV = stringPreferencesKey("es_permissions_csv")
        val IMMUTABLE_DOMAIN = stringPreferencesKey("es_immutable_domain")
        val ENC_ACCESS_TOKEN = stringPreferencesKey("es_enc_access_token")
        val EXPIRES_AT = longPreferencesKey("es_expires_at")
        val TOKEN_REVOKED = booleanPreferencesKey("es_token_revoked")
        val SERVER_VERIFIED_AT = longPreferencesKey("es_server_verified_at")
        val OWNER_PHOTO_VERIFIED_AT = longPreferencesKey("es_owner_photo_verified_at")
        val OWNER_BIO_VERIFIED_AT = longPreferencesKey("es_owner_bio_verified_at")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("es_biometric_enabled")
        val PHOTO_MAP_JSON = stringPreferencesKey("es_account_photo_urls_json")
        val TRANSFERS_JSON = stringPreferencesKey("es_ownership_transfers_json")
        val BACKUPS_JSON = stringPreferencesKey("es_cloud_backups_json")
        val LAST_SYNC_MS = longPreferencesKey("es_last_website_sync_ms")
        val LAST_SYNC_STATUS = stringPreferencesKey("es_last_website_sync_status")
        val REFERENCE_PHOTO_URL = stringPreferencesKey("es_owner_ref_photo_url")
        val PHOTO_AUDIT_JSON = stringPreferencesKey("es_owner_photo_audit_json")
        val LAST_MODE_SYNC_MS = longPreferencesKey("es_last_mode_sync_ms")
        val LAST_MODE_SYNC_STATUS = stringPreferencesKey("es_last_mode_sync_status")
    }

    val stateFlow: Flow<EmergencyPersistedState> = context.emergencyDataStore.data.map { prefs ->
        val email = prefs[Keys.EMAIL].orEmpty()
        val photoMap = parseStringMap(prefs[Keys.PHOTO_MAP_JSON].orEmpty())
        val accountKey = EmergencySecurityPolicy.computeAccountKey(email)
        val role = EmergencyAccountRole.fromServerCode(prefs[Keys.ROLE])
        val permCodes = prefs[Keys.PERMISSIONS_CSV].orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val decryptedToken = SecureTokenStore.decrypt(prefs[Keys.ENC_ACCESS_TOKEN].orEmpty())
        val revoked = prefs[Keys.TOKEN_REVOKED] ?: false
        val expiresAt = prefs[Keys.EXPIRES_AT] ?: 0L
        val bioEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false
        val locked = bioEnabled && decryptedToken.isNotBlank() && !revoked && expiresAt > System.currentTimeMillis()
        val session = EmergencySession(
            userId = prefs[Keys.USER_ID].orEmpty(),
            businessName = prefs[Keys.BIZ_NAME].orEmpty(),
            email = email,
            role = role,
            permissions = EmergencySecurityPolicy.extractPermissionsForVerifiedRole(role, permCodes),
            profilePhotoUrl = photoMap[accountKey].orEmpty(),
            immutableDomain = EmergencySecurityPolicy.enforceImmutableDomain(prefs[Keys.IMMUTABLE_DOMAIN]),
            accessToken = decryptedToken,
            expiresAtEpochMs = expiresAt,
            tokenRevoked = revoked,
            serverVerifiedAtEpochMs = prefs[Keys.SERVER_VERIFIED_AT] ?: 0L,
            lockedByBiometric = locked,
            ownerPhotoVerifiedAtEpochMs = prefs[Keys.OWNER_PHOTO_VERIFIED_AT] ?: 0L,
            ownerBiometricVerifiedAtEpochMs = prefs[Keys.OWNER_BIO_VERIFIED_AT] ?: 0L
        )
        EmergencyPersistedState(
            session = session,
            biometricEnabled = bioEnabled,
            accountPhotoUrls = photoMap,
            transferHistory = parseTransfers(prefs[Keys.TRANSFERS_JSON].orEmpty()),
            backups = parseBackups(prefs[Keys.BACKUPS_JSON].orEmpty()),
            lastWebsiteSyncEpochMs = prefs[Keys.LAST_SYNC_MS] ?: 0L,
            lastWebsiteSyncStatus = prefs[Keys.LAST_SYNC_STATUS] ?: "Not synced yet",
            referencePhotoUrl = prefs[Keys.REFERENCE_PHOTO_URL].orEmpty(),
            photoAuditHistory = parsePhotoAudits(prefs[Keys.PHOTO_AUDIT_JSON].orEmpty()),
            modeSyncStatus = ModeSyncStatus(
                lastSyncedAtEpochMs = prefs[Keys.LAST_MODE_SYNC_MS] ?: 0L,
                ownerLayerProtected = true,
                publicLayerSynced = true,
                statusText = prefs[Keys.LAST_MODE_SYNC_STATUS]
                    ?: "Separate security layers active • Sync ready"
            )
        )
    }

    suspend fun saveAuthenticatedSession(session: EmergencySession) {
        val encToken = SecureTokenStore.encrypt(session.accessToken)
        context.emergencyDataStore.edit { prefs ->
            prefs[Keys.USER_ID] = session.userId
            prefs[Keys.BIZ_NAME] = session.businessName
            prefs[Keys.EMAIL] = session.email.trim().lowercase()
            prefs[Keys.ROLE] = session.role.serverCode
            prefs[Keys.PERMISSIONS_CSV] = session.permissions.joinToString(",") { it.code }
            prefs[Keys.IMMUTABLE_DOMAIN] = EmergencySecurityPolicy.enforceImmutableDomain(
                existingDomain = prefs[Keys.IMMUTABLE_DOMAIN],
                requestedDomain = session.immutableDomain
            )
            prefs[Keys.ENC_ACCESS_TOKEN] = encToken
            prefs[Keys.EXPIRES_AT] = session.expiresAtEpochMs
            prefs[Keys.TOKEN_REVOKED] = false
            prefs[Keys.SERVER_VERIFIED_AT] = session.serverVerifiedAtEpochMs
            // Reset multi-factor verification on every fresh sign-in so one account never inherits another's proof.
            prefs[Keys.OWNER_PHOTO_VERIFIED_AT] = if (session.role == EmergencyAccountRole.OWNER) {
                session.ownerPhotoVerifiedAtEpochMs
            } else {
                0L
            }
            prefs[Keys.OWNER_BIO_VERIFIED_AT] = 0L

            if (session.profilePhotoUrl.isNotBlank()) {
                val map = parseStringMap(prefs[Keys.PHOTO_MAP_JSON].orEmpty()).toMutableMap()
                map[session.accountKey] = session.profilePhotoUrl
                prefs[Keys.PHOTO_MAP_JSON] = encodeStringMap(map)
            }
        }
    }

    suspend fun updateVerifiedRoleAndPermissions(
        role: EmergencyAccountRole,
        permissions: Set<EmergencyOwnerPermission>,
        businessName: String,
        profilePhotoUrl: String,
        verifiedAtEpochMs: Long,
        photoVerifiedAtEpochMs: Long? = null
    ) {
        context.emergencyDataStore.edit { prefs ->
            prefs[Keys.ROLE] = role.serverCode
            prefs[Keys.PERMISSIONS_CSV] = EmergencySecurityPolicy
                .extractPermissionsForVerifiedRole(role, permissions.map { it.code })
                .joinToString(",") { it.code }
            if (businessName.isNotBlank()) prefs[Keys.BIZ_NAME] = businessName
            prefs[Keys.SERVER_VERIFIED_AT] = verifiedAtEpochMs
            if (role != EmergencyAccountRole.OWNER) {
                // Fail closed: downgrading or non-owner role immediately clears owner verification proofs.
                prefs[Keys.OWNER_PHOTO_VERIFIED_AT] = 0L
                prefs[Keys.OWNER_BIO_VERIFIED_AT] = 0L
            } else if (photoVerifiedAtEpochMs != null) {
                prefs[Keys.OWNER_PHOTO_VERIFIED_AT] = photoVerifiedAtEpochMs
            }
            if (profilePhotoUrl.isNotBlank()) {
                val key = EmergencySecurityPolicy.computeAccountKey(prefs[Keys.EMAIL].orEmpty())
                val map = parseStringMap(prefs[Keys.PHOTO_MAP_JSON].orEmpty()).toMutableMap()
                map[key] = profilePhotoUrl
                prefs[Keys.PHOTO_MAP_JSON] = encodeStringMap(map)
            }
        }
    }

    suspend fun recordOwnerPhotoVerified(email: String, photoUrl: String, verifiedAtEpochMs: Long) {
        val key = EmergencySecurityPolicy.computeAccountKey(email)
        context.emergencyDataStore.edit { prefs ->
            val currentRole = EmergencyAccountRole.fromServerCode(prefs[Keys.ROLE])
            if (currentRole == EmergencyAccountRole.OWNER && photoUrl.isNotBlank()) {
                val map = parseStringMap(prefs[Keys.PHOTO_MAP_JSON].orEmpty()).toMutableMap()
                map[key] = photoUrl.trim()
                prefs[Keys.PHOTO_MAP_JSON] = encodeStringMap(map)
                prefs[Keys.OWNER_PHOTO_VERIFIED_AT] = verifiedAtEpochMs
            }
        }
    }

    suspend fun recordOwnerBiometricVerified(verifiedAtEpochMs: Long) {
        context.emergencyDataStore.edit { prefs ->
            val currentRole = EmergencyAccountRole.fromServerCode(prefs[Keys.ROLE])
            val revoked = prefs[Keys.TOKEN_REVOKED] ?: false
            if (currentRole == EmergencyAccountRole.OWNER && !revoked) {
                prefs[Keys.OWNER_BIO_VERIFIED_AT] = verifiedAtEpochMs
            }
        }
    }

    /**
     * Replaces the registered Owner reference photo while preserving the previous
     * photo URL record in the append-only audit trail.
     */
    suspend fun replaceOwnerReferencePhotoWithAudit(
        record: OwnerPhotoAuditRecord,
        email: String
    ) {
        val key = EmergencySecurityPolicy.computeAccountKey(email)
        context.emergencyDataStore.edit { prefs ->
            val currentRole = EmergencyAccountRole.fromServerCode(prefs[Keys.ROLE])
            val revoked = prefs[Keys.TOKEN_REVOKED] ?: false
            if (currentRole == EmergencyAccountRole.OWNER && !revoked && record.newPhotoUrl.isNotBlank()) {
                val map = parseStringMap(prefs[Keys.PHOTO_MAP_JSON].orEmpty()).toMutableMap()
                map[key] = record.newPhotoUrl.trim()
                prefs[Keys.PHOTO_MAP_JSON] = encodeStringMap(map)
                prefs[Keys.REFERENCE_PHOTO_URL] = record.newPhotoUrl.trim()
                prefs[Keys.OWNER_PHOTO_VERIFIED_AT] = record.replacedAtEpochMs
                val audits = parsePhotoAudits(prefs[Keys.PHOTO_AUDIT_JSON].orEmpty()).toMutableList()
                audits.add(0, record)
                prefs[Keys.PHOTO_AUDIT_JSON] = encodePhotoAudits(audits.take(50))
            }
        }
    }

    suspend fun recordModeSyncStatus(status: ModeSyncStatus) {
        context.emergencyDataStore.edit { prefs ->
            prefs[Keys.LAST_MODE_SYNC_MS] = status.lastSyncedAtEpochMs
            prefs[Keys.LAST_MODE_SYNC_STATUS] = status.statusText
        }
    }

    suspend fun saveAccountPhotoUrl(email: String, url: String) {
        val key = EmergencySecurityPolicy.computeAccountKey(email)
        context.emergencyDataStore.edit { prefs ->
            val map = parseStringMap(prefs[Keys.PHOTO_MAP_JSON].orEmpty()).toMutableMap()
            map[key] = url.trim()
            prefs[Keys.PHOTO_MAP_JSON] = encodeStringMap(map)
        }
    }

    suspend fun updateBusinessName(businessName: String) {
        context.emergencyDataStore.edit { prefs ->
            prefs[Keys.BIZ_NAME] = businessName.trim()
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.emergencyDataStore.edit { prefs ->
            prefs[Keys.BIOMETRIC_ENABLED] = enabled
        }
    }

    suspend fun recordWebsiteSync(status: String, syncedAtEpochMs: Long) {
        context.emergencyDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_STATUS] = status
            prefs[Keys.LAST_SYNC_MS] = syncedAtEpochMs
        }
    }

    suspend fun appendTransferRecord(record: OwnershipTransferRecord) {
        context.emergencyDataStore.edit { prefs ->
            val existing = parseTransfers(prefs[Keys.TRANSFERS_JSON].orEmpty()).toMutableList()
            existing.add(0, record)
            prefs[Keys.TRANSFERS_JSON] = encodeTransfers(existing.take(30))
        }
    }

    suspend fun appendBackupSnapshot(snapshot: EmergencyBackupSnapshot) {
        context.emergencyDataStore.edit { prefs ->
            val existing = parseBackups(prefs[Keys.BACKUPS_JSON].orEmpty()).toMutableList()
            existing.add(0, snapshot)
            prefs[Keys.BACKUPS_JSON] = encodeBackups(existing.take(25))
        }
    }

    suspend fun revokeAndClearSession() {
        context.emergencyDataStore.edit { prefs ->
            prefs.remove(Keys.ENC_ACCESS_TOKEN)
            prefs[Keys.ROLE] = EmergencyAccountRole.PUBLIC_USER.serverCode
            prefs[Keys.PERMISSIONS_CSV] = ""
            prefs[Keys.EXPIRES_AT] = 0L
            prefs[Keys.TOKEN_REVOKED] = true
            prefs[Keys.SERVER_VERIFIED_AT] = 0L
            prefs[Keys.OWNER_PHOTO_VERIFIED_AT] = 0L
            prefs[Keys.OWNER_BIO_VERIFIED_AT] = 0L
            prefs[Keys.BIOMETRIC_ENABLED] = false
        }
    }

    private fun parseStringMap(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return try {
            MiniJson.parseObject(raw).mapValues { it.value?.toString().orEmpty() }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeStringMap(map: Map<String, String>): String = buildString {
        append('{')
        append(map.entries.joinToString(",") { (k, v) ->
            "\"${MiniJson.escape(k)}\":\"${MiniJson.escape(v)}\""
        })
        append('}')
    }

    private fun parseTransfers(raw: String): List<OwnershipTransferRecord> {
        if (raw.isBlank()) return emptyList()
        return try {
            val root = MiniJson.parseObject(raw)
            @Suppress("UNCHECKED_CAST")
            (root["items"] as? List<Map<String, Any?>>).orEmpty().map { m ->
                OwnershipTransferRecord(
                    transferId = m["transferId"]?.toString().orEmpty(),
                    previousOwnerEmail = m["previousOwnerEmail"]?.toString().orEmpty(),
                    newOwnerEmail = m["newOwnerEmail"]?.toString().orEmpty(),
                    immutableDomain = EmergencySecurityPolicy.enforceImmutableDomain(m["immutableDomain"]?.toString()),
                    transferredAtEpochMs = m["transferredAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L,
                    previousTokensRevoked = (m["previousTokensRevoked"] as? Boolean) ?: true,
                    websiteSynced = (m["websiteSynced"] as? Boolean) ?: false,
                    notes = m["notes"]?.toString().orEmpty()
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeTransfers(items: List<OwnershipTransferRecord>): String = buildString {
        append("{\"items\":[")
        append(items.joinToString(",") { r ->
            "{" +
                "\"transferId\":\"${MiniJson.escape(r.transferId)}\"," +
                "\"previousOwnerEmail\":\"${MiniJson.escape(r.previousOwnerEmail)}\"," +
                "\"newOwnerEmail\":\"${MiniJson.escape(r.newOwnerEmail)}\"," +
                "\"immutableDomain\":\"${MiniJson.escape(r.immutableDomain)}\"," +
                "\"transferredAtEpochMs\":\"${r.transferredAtEpochMs}\"," +
                "\"previousTokensRevoked\":${r.previousTokensRevoked}," +
                "\"websiteSynced\":${r.websiteSynced}," +
                "\"notes\":\"${MiniJson.escape(r.notes)}\"" +
                "}"
        })
        append("]}")
    }

    private fun parseBackups(raw: String): List<EmergencyBackupSnapshot> {
        if (raw.isBlank()) return emptyList()
        return try {
            val root = MiniJson.parseObject(raw)
            @Suppress("UNCHECKED_CAST")
            (root["items"] as? List<Map<String, Any?>>).orEmpty().map { m ->
                EmergencyBackupSnapshot(
                    backupId = m["backupId"]?.toString().orEmpty(),
                    accountKey = m["accountKey"]?.toString().orEmpty(),
                    businessName = m["businessName"]?.toString().orEmpty(),
                    email = m["email"]?.toString().orEmpty(),
                    profilePhotoUrl = m["profilePhotoUrl"]?.toString().orEmpty(),
                    roleCode = m["roleCode"]?.toString().orEmpty(),
                    permissionsCsv = m["permissionsCsv"]?.toString().orEmpty(),
                    immutableDomain = EmergencySecurityPolicy.enforceImmutableDomain(m["immutableDomain"]?.toString()),
                    appVersionName = m["appVersionName"]?.toString().orEmpty(),
                    buildNumber = m["buildNumber"]?.toString()?.toIntOrNull() ?: 0,
                    createdAtEpochMs = m["createdAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L,
                    status = m["status"]?.toString().orEmpty()
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodeBackups(items: List<EmergencyBackupSnapshot>): String = buildString {
        append("{\"items\":[")
        append(items.joinToString(",") { b ->
            "{" +
                "\"backupId\":\"${MiniJson.escape(b.backupId)}\"," +
                "\"accountKey\":\"${MiniJson.escape(b.accountKey)}\"," +
                "\"businessName\":\"${MiniJson.escape(b.businessName)}\"," +
                "\"email\":\"${MiniJson.escape(b.email)}\"," +
                "\"profilePhotoUrl\":\"${MiniJson.escape(b.profilePhotoUrl)}\"," +
                "\"roleCode\":\"${MiniJson.escape(b.roleCode)}\"," +
                "\"permissionsCsv\":\"${MiniJson.escape(b.permissionsCsv)}\"," +
                "\"immutableDomain\":\"${MiniJson.escape(b.immutableDomain)}\"," +
                "\"appVersionName\":\"${MiniJson.escape(b.appVersionName)}\"," +
                "\"buildNumber\":\"${b.buildNumber}\"," +
                "\"createdAtEpochMs\":\"${b.createdAtEpochMs}\"," +
                "\"status\":\"${MiniJson.escape(b.status)}\"" +
                "}"
        })
        append("]}")
    }

    private fun parsePhotoAudits(raw: String): List<OwnerPhotoAuditRecord> {
        if (raw.isBlank()) return emptyList()
        return try {
            val root = MiniJson.parseObject(raw)
            @Suppress("UNCHECKED_CAST")
            (root["items"] as? List<Map<String, Any?>>).orEmpty().map { m ->
                OwnerPhotoAuditRecord(
                    auditId = m["auditId"]?.toString().orEmpty(),
                    accountKey = m["accountKey"]?.toString().orEmpty(),
                    previousPhotoUrl = m["previousPhotoUrl"]?.toString().orEmpty(),
                    newPhotoUrl = m["newPhotoUrl"]?.toString().orEmpty(),
                    replacedAtEpochMs = m["replacedAtEpochMs"]?.toString()?.toLongOrNull() ?: 0L,
                    verificationMethod = m["verificationMethod"]?.toString().orEmpty(),
                    notes = m["notes"]?.toString().orEmpty()
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun encodePhotoAudits(items: List<OwnerPhotoAuditRecord>): String = buildString {
        append("{\"items\":[")
        append(items.joinToString(",") { a ->
            "{" +
                "\"auditId\":\"${MiniJson.escape(a.auditId)}\"," +
                "\"accountKey\":\"${MiniJson.escape(a.accountKey)}\"," +
                "\"previousPhotoUrl\":\"${MiniJson.escape(a.previousPhotoUrl)}\"," +
                "\"newPhotoUrl\":\"${MiniJson.escape(a.newPhotoUrl)}\"," +
                "\"replacedAtEpochMs\":\"${a.replacedAtEpochMs}\"," +
                "\"verificationMethod\":\"${MiniJson.escape(a.verificationMethod)}\"," +
                "\"notes\":\"${MiniJson.escape(a.notes)}\"" +
                "}"
        })
        append("]}")
    }
}
