package com.example.gstsplit

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SplitDao {
    // --- business_profiles ---
    @Query("SELECT * FROM business_profiles WHERE user_id = :userId LIMIT 1")
    fun observeBusinessProfile(userId: String): Flow<BusinessProfileEntity?>

    @Query("SELECT * FROM business_profiles WHERE user_id = :userId LIMIT 1")
    suspend fun getBusinessProfile(userId: String): BusinessProfileEntity?

    @Query("SELECT * FROM business_profiles ORDER BY updated_at_millis DESC")
    fun observeAllBusinessProfiles(): Flow<List<BusinessProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBusinessProfile(profile: BusinessProfileEntity): Long

    // --- student_profiles ---
    @Query("SELECT * FROM student_profiles WHERE user_id = :userId LIMIT 1")
    fun observeStudentProfile(userId: String): Flow<StudentProfileEntity?>

    @Query("SELECT * FROM student_profiles WHERE user_id = :userId LIMIT 1")
    suspend fun getStudentProfile(userId: String): StudentProfileEntity?

    @Query("SELECT * FROM student_profiles ORDER BY updated_at_millis DESC")
    fun observeAllStudentProfiles(): Flow<List<StudentProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStudentProfile(profile: StudentProfileEntity): Long

    // --- sales_records (Admin-only via SplitAccessGuard) ---
    @Query("SELECT * FROM sales_records ORDER BY created_at_millis DESC")
    fun observeAllSalesRecords(): Flow<List<SalesRecordEntity>>

    @Query("SELECT * FROM sales_records ORDER BY created_at_millis DESC")
    suspend fun getAllSalesRecords(): List<SalesRecordEntity>

    @Query("SELECT * FROM sales_records WHERE month_key = :monthKey ORDER BY created_at_millis DESC")
    suspend fun getSalesRecordsForMonth(monthKey: String): List<SalesRecordEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSalesRecord(record: SalesRecordEntity): Long

    // --- payout_commission_logs (Admin-only via SplitAccessGuard) ---
    @Query("SELECT * FROM payout_commission_logs ORDER BY created_at_millis DESC")
    fun observeAllPayoutLogs(): Flow<List<PayoutCommissionLogEntity>>

    @Query("SELECT * FROM payout_commission_logs ORDER BY created_at_millis DESC")
    suspend fun getAllPayoutLogs(): List<PayoutCommissionLogEntity>

    @Query("SELECT * FROM payout_commission_logs WHERE month_key = :monthKey ORDER BY created_at_millis DESC")
    suspend fun getPayoutLogsForMonth(monthKey: String): List<PayoutCommissionLogEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPayoutLog(log: PayoutCommissionLogEntity): Long

    // --- gst_bills (Admin-only via SplitAccessGuard) ---
    @Query("SELECT * FROM gst_bills ORDER BY created_at_millis DESC")
    fun observeAllGstBills(): Flow<List<GstBillEntity>>

    @Query("SELECT * FROM gst_bills ORDER BY created_at_millis DESC")
    suspend fun getAllGstBills(): List<GstBillEntity>

    @Query("SELECT * FROM gst_bills WHERE month_key = :monthKey ORDER BY created_at_millis DESC")
    suspend fun getGstBillsForMonth(monthKey: String): List<GstBillEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertGstBill(bill: GstBillEntity): Long
}
