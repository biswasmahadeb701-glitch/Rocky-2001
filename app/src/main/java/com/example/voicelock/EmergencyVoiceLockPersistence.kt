package com.example.voicelock

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Single-row persistent mirror of the backend Emergency Voice Lock state.
 * Additive Room table (`emergency_lock_state`) — leaves all existing commerce tables untouched.
 *
 * Sensitive fields (`owner_verification_*`, `triggered_by_phrase_hash`, `activated_by_owner_email`,
 * `voice_profile_hash`) are NEVER projected to public UI or public API endpoints.
 */
@Entity(tableName = "emergency_lock_state")
data class EmergencyLockStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "singleton_id")
    val singletonId: Int = 1,
    @ColumnInfo(name = "owner_verification_locked")
    val ownerVerificationLocked: Boolean = false,
    @ColumnInfo(name = "owner_verification_expires_at_ms")
    val ownerVerificationExpiresAtMs: Long = 0L,
    @ColumnInfo(name = "website_control_locked")
    val websiteControlLocked: Boolean = false,
    @ColumnInfo(name = "website_control_expires_at_ms")
    val websiteControlExpiresAtMs: Long = 0L,
    @ColumnInfo(name = "duration_days")
    val durationDays: Int = 4,
    @ColumnInfo(name = "activated_at_ms")
    val activatedAtMs: Long = 0L,
    @ColumnInfo(name = "triggered_by_phrase_hash")
    val triggeredByPhraseHash: String = "",
    @ColumnInfo(name = "activated_by_owner_email")
    val activatedByOwnerEmail: String = "",
    @ColumnInfo(name = "server_clock_offset_ms")
    val serverClockOffsetMs: Long = 0L,
    @ColumnInfo(name = "last_synced_at_ms")
    val lastSyncedAtMs: Long = 0L,
    @ColumnInfo(name = "sync_source")
    val syncSource: String = "NONE",
    @ColumnInfo(name = "voice_profile_enrolled")
    val voiceProfileEnrolled: Boolean = false,
    @ColumnInfo(name = "voice_profile_hash")
    val voiceProfileHash: String = ""
)

fun EmergencyLockStateEntity.toSnapshot(): PrivateOwnerLockSnapshot = PrivateOwnerLockSnapshot(
    ownerVerificationLocked = ownerVerificationLocked,
    ownerVerificationExpiresAtEpochMs = ownerVerificationExpiresAtMs,
    websiteControlLocked = websiteControlLocked,
    websiteControlExpiresAtEpochMs = websiteControlExpiresAtMs,
    durationDays = durationDays,
    activatedAtEpochMs = activatedAtMs,
    triggeredByPhraseHash = triggeredByPhraseHash,
    activatedByOwnerEmail = activatedByOwnerEmail,
    serverClockOffsetMs = serverClockOffsetMs,
    lastSyncedAtEpochMs = lastSyncedAtMs,
    syncSource = syncSource,
    voiceProfileEnrolled = voiceProfileEnrolled,
    voiceProfileHash = voiceProfileHash
)

fun PrivateOwnerLockSnapshot.toEntity(): EmergencyLockStateEntity = EmergencyLockStateEntity(
    singletonId = 1,
    ownerVerificationLocked = ownerVerificationLocked,
    ownerVerificationExpiresAtMs = ownerVerificationExpiresAtEpochMs,
    websiteControlLocked = websiteControlLocked,
    websiteControlExpiresAtMs = websiteControlExpiresAtEpochMs,
    durationDays = durationDays,
    activatedAtMs = activatedAtEpochMs,
    triggeredByPhraseHash = triggeredByPhraseHash,
    activatedByOwnerEmail = activatedByOwnerEmail,
    serverClockOffsetMs = serverClockOffsetMs,
    lastSyncedAtMs = lastSyncedAtEpochMs,
    syncSource = syncSource,
    voiceProfileEnrolled = voiceProfileEnrolled,
    voiceProfileHash = voiceProfileHash
)

@Dao
interface EmergencyLockDao {
    @Query("SELECT * FROM emergency_lock_state WHERE singleton_id = 1 LIMIT 1")
    fun observeLockState(): Flow<EmergencyLockStateEntity?>

    @Query("SELECT * FROM emergency_lock_state WHERE singleton_id = 1 LIMIT 1")
    suspend fun getLockState(): EmergencyLockStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLockState(state: EmergencyLockStateEntity)
}
