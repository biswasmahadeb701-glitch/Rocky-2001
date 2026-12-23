package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WebsiteControlDao {

    // Domain, Hosting & SSL Infrastructure
    @Query("SELECT * FROM website_infra_records ORDER BY recordType ASC, serviceName ASC")
    fun observeInfraRecords(): Flow<List<WebsiteInfraEntity>>

    @Query("SELECT * FROM website_infra_records ORDER BY recordType ASC, serviceName ASC")
    suspend fun getAllInfraRecords(): List<WebsiteInfraEntity>

    @Query("SELECT COUNT(*) FROM website_infra_records")
    suspend fun getInfraCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInfraRecord(record: WebsiteInfraEntity): Long

    @Query("DELETE FROM website_infra_records WHERE id = :id")
    suspend fun deleteInfraRecord(id: Long)

    // Deduplicated Expiry Alert History
    @Query("SELECT * FROM expiry_alert_history ORDER BY createdAtMillis DESC, id DESC LIMIT 150")
    fun observeExpiryAlerts(): Flow<List<ExpiryAlertEntity>>

    @Query("SELECT COUNT(*) FROM expiry_alert_history WHERE dedupKey = :dedupKey")
    suspend fun countAlertByDedupKey(dedupKey: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExpiryAlert(alert: ExpiryAlertEntity): Long

    @Query("UPDATE expiry_alert_history SET acknowledged = 1 WHERE id = :id")
    suspend fun acknowledgeAlert(id: Long)

    @Query("UPDATE expiry_alert_history SET acknowledged = 1")
    suspend fun acknowledgeAllAlerts()

    @Query("DELETE FROM expiry_alert_history WHERE acknowledged = 1")
    suspend fun clearAcknowledgedAlerts()

    // Website Backup Snapshots
    @Query("SELECT * FROM website_backups ORDER BY createdAtMillis DESC, id DESC")
    fun observeBackups(): Flow<List<WebsiteBackupEntity>>

    @Query("SELECT * FROM website_backups WHERE id = :id LIMIT 1")
    suspend fun getBackupById(id: Long): WebsiteBackupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBackup(backup: WebsiteBackupEntity): Long

    @Query("DELETE FROM website_backups WHERE id = :id")
    suspend fun deleteBackup(id: Long)

    // Dynamic Website Form Fields
    @Query("SELECT * FROM website_form_fields ORDER BY formName ASC, sortOrder ASC, id ASC")
    fun observeFormFields(): Flow<List<WebsiteFormFieldEntity>>

    @Query("SELECT * FROM website_form_fields ORDER BY formName ASC, sortOrder ASC, id ASC")
    suspend fun getAllFormFields(): List<WebsiteFormFieldEntity>

    @Query("SELECT COUNT(*) FROM website_form_fields")
    suspend fun getFormFieldCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFormField(field: WebsiteFormFieldEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFormFields(fields: List<WebsiteFormFieldEntity>)

    @Update
    suspend fun updateFormField(field: WebsiteFormFieldEntity)

    @Query("DELETE FROM website_form_fields WHERE id = :id")
    suspend fun deleteFormField(id: Long)

    // Deployment & Build Management Records
    @Query("SELECT * FROM deployment_records ORDER BY createdAtMillis DESC, id DESC LIMIT 100")
    fun observeDeployments(): Flow<List<DeploymentRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDeployment(record: DeploymentRecordEntity): Long

    @Query("DELETE FROM deployment_records WHERE githubRunId = :runId AND githubRunId > 0")
    suspend fun deleteDeploymentByRunId(runId: Long)

    @Query("UPDATE deployment_records SET status = :status, summary = :summary, htmlUrl = :htmlUrl WHERE id = :id")
    suspend fun updateDeploymentStatus(id: Long, status: String, summary: String, htmlUrl: String)

    // RBAC Admin Users
    @Query("SELECT * FROM admin_users ORDER BY role ASC, displayName ASC")
    fun observeAdminUsers(): Flow<List<AdminUserEntity>>

    @Query("SELECT * FROM admin_users WHERE email = :email LIMIT 1")
    suspend fun getAdminUserByEmail(email: String): AdminUserEntity?

    @Query("SELECT COUNT(*) FROM admin_users")
    suspend fun getAdminUserCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAdminUser(user: AdminUserEntity): Long

    @Update
    suspend fun updateAdminUser(user: AdminUserEntity)

    @Query("DELETE FROM admin_users WHERE id = :id")
    suspend fun deleteAdminUser(id: Long)
}
