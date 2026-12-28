package com.example.backup

/**
 * Semantic version model supporting v1.0.0 -> v1.0.1 -> v1.1.0 -> v2.0.0 increments.
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int
) : Comparable<SemanticVersion> {
    init {
        require(major >= 0 && minor >= 0 && patch >= 0) { "Version segments must be non-negative." }
    }

    fun formatted(): String = "v$major.$minor.$patch"

    fun nextPatch(): SemanticVersion = copy(patch = patch + 1)
    fun nextMinor(): SemanticVersion = copy(minor = minor + 1, patch = 0)
    fun nextMajor(): SemanticVersion = copy(major = major + 1, minor = 0, patch = 0)

    override fun compareTo(other: SemanticVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

    companion object {
        val INITIAL = SemanticVersion(1, 0, 0)
        private val SEMVER_REGEX = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")

        fun parse(raw: String?): SemanticVersion? {
            val match = SEMVER_REGEX.matchEntire(raw?.trim().orEmpty()) ?: return null
            return SemanticVersion(
                major = match.groupValues[1].toIntOrNull() ?: return null,
                minor = match.groupValues[2].toIntOrNull() ?: return null,
                patch = match.groupValues[3].toIntOrNull() ?: return null
            )
        }
    }
}

enum class VersionBumpType {
    PATCH,
    MINOR,
    MAJOR
}

enum class BackupOperationType(val code: String, val label: String) {
    INITIAL_CREATE("initial_create", "Initial File Created"),
    MANUAL_BACKUP("manual_backup", "Manual Verified Backup"),
    AUTO_PRE_UPDATE_BACKUP("auto_pre_update_backup", "Auto Backup Before Update"),
    SAFE_MERGE_UPDATE("safe_merge_update", "Safe Merge Update"),
    SAFE_FILE_ADD("safe_file_add", "Safe New File Added"),
    PRE_RESTORE_SAFETY_BACKUP("pre_restore_safety_backup", "Pre-Restore Safety Backup"),
    RESTORE("restore", "One-Click Restore"),
    ROLLBACK("rollback", "Automatic Transaction Rollback"),
    ERROR_CANCELLED("error_cancelled", "Cancelled on Error")
}

/**
 * Mandatory safe-merge configuration: `overwriteExistingRecords` defaults strictly to `false`.
 */
data class SafeMergeOptions(
    val overwriteExistingRecords: Boolean = false,
    val primaryKeyCandidates: List<String> = listOf(
        "id",
        "uid",
        "user_id",
        "product_id",
        "orderNumber",
        "order_number",
        "sku",
        "code",
        "email"
    ),
    val allowAuthorizedOverwriteKeys: Set<String> = emptySet()
)

/**
 * Result of a safe merge operation with full accounting of preserved, added, and duplicate records.
 */
data class SafeMergeResult(
    val success: Boolean,
    val mergedJson: String,
    val existingRecordCount: Int,
    val incomingRecordCount: Int,
    val addedCount: Int,
    val preservedCount: Int,
    val duplicateSkippedCount: Int,
    val explicitlyUpdatedCount: Int,
    val validationErrors: List<String> = emptyList(),
    val summary: String = ""
)

/**
 * Metadata entry for a single immutable backup snapshot under `Backups/<version>/`.
 */
data class BackupVersionEntry(
    val version: String,
    val timestampId: String,
    val timestampIso: String,
    val backupFilename: String,
    val relativeBackupPath: String,
    val operationType: BackupOperationType,
    val sha256: String,
    val sizeBytes: Long,
    val recordCount: Int,
    val sourceFileName: String = "data.json",
    val note: String = ""
) {
    val timestampVersionId: String
        get() = if (timestampId.isNotBlank()) "backup_$timestampId" else version
}

/**
 * Append-only operation record persisted in `History/update_log.json`.
 */
data class UpdateLogEntry(
    val id: String,
    val version: String,
    val timestampIso: String,
    val operationType: BackupOperationType,
    val status: String,
    val backupPath: String,
    val sha256: String,
    val details: String,
    val addedRecords: Int = 0,
    val preservedRecords: Int = 0,
    val duplicatesSkipped: Int = 0
)

data class BackupVerificationReport(
    val version: String,
    val backupPath: String,
    val valid: Boolean,
    val expectedSha256: String,
    val actualSha256: String,
    val recordCount: Int,
    val message: String
)

data class BackupSuiteVerificationSummary(
    val totalBackups: Int,
    val validCount: Int,
    val corruptedCount: Int,
    val reports: List<BackupVerificationReport>
) {
    val allValid: Boolean get() = totalBackups > 0 && corruptedCount == 0
}

/**
 * Result returned by every transaction-protected update, merge, backup, or restore operation.
 */
sealed interface BackupTransactionResult {
    data class Success(
        val version: String,
        val operationType: BackupOperationType,
        val backupEntry: BackupVersionEntry?,
        val mergeResult: SafeMergeResult? = null,
        val message: String
    ) : BackupTransactionResult

    data class CancelledAndPreserved(
        val failedStep: String,
        val reason: String,
        val rolledBackToPrevious: Boolean,
        val previousVersion: String?
    ) : BackupTransactionResult
}

data class DataProtectionSnapshot(
    val initialized: Boolean = false,
    val statusLabel: String = "Ready",
    val isHealthy: Boolean = true,
    val currentVersion: String = SemanticVersion.INITIAL.formatted(),
    val currentFilePath: String = "Current/data.json",
    val currentRecordCount: Int = 0,
    val currentSha256: String = "",
    val lastBackupTimestampIso: String = "No backup yet",
    val latestBackup: BackupVersionEntry? = null,
    val lastMergeStatus: String = "overwriteExistingRecords: false (Safe Mode Active)",
    val availableBackups: List<BackupVersionEntry> = emptyList(),
    val updateHistory: List<UpdateLogEntry> = emptyList(),
    val lastNotification: String? = null
)
