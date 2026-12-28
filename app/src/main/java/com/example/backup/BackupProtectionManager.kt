package com.example.backup

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Transaction-safe Automatic Backup, Safe Data Merging, Version Management & One-Click Restore System.
 *
 * Enforces the structured directory hierarchy under `rootDir`:
 * ```
 * <rootDir>/
 * ├── Current/
 * │   └── data.json
 * ├── Backups/
 * │   ├── v1.0.0/
 * │   │   ├── data_backup.json
 * │   │   ├── data_v1.0.0_2026-12-28_12-30-45.json
 * │   │   └── manifest.json
 * │   └── v1.0.1/
 * │       └── ...
 * └── History/
 *     └── update_log.json
 * ```
 *
 * Security & durability guarantees:
 * - Path traversal guard keeps every operation strictly inside `rootDir`.
 * - Mandatory verified backup BEFORE any write, merge, add, or restore.
 * - SHA-256 verification before proceeding AND after restoring.
 * - Atomic write-to-temp + fsync + replace with automatic rollback on any failure.
 * - Previous backups and historical versions are NEVER overwritten or deleted.
 */
class BackupProtectionManager(
    val rootDir: File,
    private val activeFileName: String = DEFAULT_DATA_FILE,
    private val clockNowMs: () -> Long = { System.currentTimeMillis() },
    private val beforeBackupWriteHook: ((File) -> Unit)? = null,
    private val beforeCommitWriteHook: ((File) -> Unit)? = null
) {
    val currentDir: File = File(rootDir, "Current")
    val backupsDir: File = File(rootDir, "Backups")
    val historyDir: File = File(rootDir, "History")
    val currentDataFile: File = File(currentDir, sanitizeFileName(activeFileName))
    val updateLogFile: File = File(historyDir, "update_log.json")
    private val versionStateFile: File = File(historyDir, "version_state.json")

    @Synchronized
    fun ensureInitialized(seedJson: String? = null): BackupTransactionResult {
        return try {
            ensureDirectories()
            if (!currentDataFile.exists()) {
                val initialJson = seedJson?.takeIf { it.isNotBlank() } ?: defaultSeedJson()
                val parsed = SafeDataMerger.validateJsonStructure(initialJson)
                    .getOrElse { return BackupTransactionResult.CancelledAndPreserved("Validate Seed Data", it.message ?: "Invalid initial JSON", false, null) }
                val pretty = prettyJson(parsed)
                atomicWriteText(currentDataFile, pretty)
                val initialVersion = SemanticVersion.INITIAL.formatted()
                val backupEntry = createVerifiedBackupInternal(
                    sourceContent = pretty,
                    versionLabel = initialVersion,
                    operationType = BackupOperationType.INITIAL_CREATE,
                    note = "Initial protected baseline snapshot"
                ).getOrElse { err ->
                    return BackupTransactionResult.CancelledAndPreserved("Create Baseline Backup", err.message ?: "Backup failed", false, null)
                }
                writeCurrentVersionState(initialVersion, backupEntry.sha256, backupEntry.recordCount)
                appendHistoryLog(
                    UpdateLogEntry(
                        id = UUID.randomUUID().toString(),
                        version = initialVersion,
                        timestampIso = backupEntry.timestampIso,
                        operationType = BackupOperationType.INITIAL_CREATE,
                        status = "SUCCESS",
                        backupPath = backupEntry.relativeBackupPath,
                        sha256 = backupEntry.sha256,
                        details = "Initialized ${currentDataFile.name} with verified baseline backup ${backupEntry.relativeBackupPath}",
                        addedRecords = backupEntry.recordCount
                    )
                )
                BackupTransactionResult.Success(
                    version = initialVersion,
                    operationType = BackupOperationType.INITIAL_CREATE,
                    backupEntry = backupEntry,
                    message = "Initialized at $initialVersion with verified baseline backup."
                )
            } else {
                val ver = readCurrentVersionString()
                BackupTransactionResult.Success(
                    version = ver,
                    operationType = BackupOperationType.MANUAL_BACKUP,
                    backupEntry = listBackups().firstOrNull(),
                    message = "Data protection active at $ver."
                )
            }
        } catch (e: Exception) {
            BackupTransactionResult.CancelledAndPreserved(
                failedStep = "Initialize",
                reason = e.message ?: "Unable to initialize backup folders.",
                rolledBackToPrevious = false,
                previousVersion = null
            )
        }
    }

    /**
     * Step-by-step transaction-safe update/merge:
     * 1. Detect existing file.
     * 2. Create separate backup inside Backups/<currentVersion>/ with unique timestamped filename.
     * 3. Verify backup integrity (SHA-256 + JSON validation).
     * 4. Import incoming file payload & validate syntax.
     * 5. Safely merge new data with existing data (`overwriteExistingRecords: false`).
     * 6. Validate merged result (syntax + non-shrinking record count invariant).
     * 7. Atomically save updated file to Current/data.json.
     * 8. Generate a new semantic version (v1.0.x / v1.x.0 / v2.0.0) & store snapshot.
     * 9. Record complete operation entry in History/update_log.json.
     * 10. Confirm successful completion (or rollback automatically on ANY failure).
     */
    @Synchronized
    fun performSafeMergeUpdate(
        incomingJsonText: String,
        options: SafeMergeOptions = SafeMergeOptions(overwriteExistingRecords = false),
        bumpType: VersionBumpType = VersionBumpType.PATCH,
        operationNote: String = "Safe data merge update"
    ): BackupTransactionResult {
        ensureDirectories()
        val previousVersion = readCurrentVersionString()
        val hadExisting = currentDataFile.exists()
        val previousContent = if (hadExisting) {
            try {
                currentDataFile.readText(Charsets.UTF_8)
            } catch (e: Exception) {
                return cancelAndLog("Step 1: Read Existing File", e.message ?: "Read failed", previousVersion, false)
            }
        } else {
            null
        }

        // Steps 2 & 3: Mandatory verified backup BEFORE any change
        var preUpdateBackup: BackupVersionEntry? = null
        if (hadExisting && previousContent != null) {
            val backupRes = createVerifiedBackupInternal(
                sourceContent = previousContent,
                versionLabel = allocateUniqueBackupFolderName(previousVersion),
                operationType = BackupOperationType.AUTO_PRE_UPDATE_BACKUP,
                note = "Pre-update safety backup before merge ($previousVersion)"
            )
            preUpdateBackup = backupRes.getOrElse { err ->
                return cancelAndLog(
                    "Step 2-3: Pre-Update Backup & Integrity Check",
                    "Backup failed (${err.message}); update cancelled to protect existing data.",
                    previousVersion,
                    false
                )
            }
            val verify = verifyBackupEntry(preUpdateBackup)
            if (!verify.valid) {
                return cancelAndLog(
                    "Step 3: Verify Backup Integrity",
                    "Pre-update backup integrity verification failed: ${verify.message}",
                    previousVersion,
                    false
                )
            }
        }

        // Step 4: Validate imported payload
        val incomingValidated = SafeDataMerger.validateJsonStructure(incomingJsonText)
            .getOrElse { err ->
                return cancelAndLog(
                    "Step 4: Import & Validate New File",
                    err.message ?: "Corrupted input JSON rejected.",
                    previousVersion,
                    false,
                    backupPath = preUpdateBackup?.relativeBackupPath.orEmpty()
                )
            }

        // Steps 5 & 6: Safe merge (default overwriteExistingRecords = false) & post-merge validation
        val mergeResult = if (hadExisting && previousContent != null) {
            SafeDataMerger.safeMerge(previousContent, incomingJsonText, options)
        } else {
            val pretty = prettyJson(incomingValidated)
            val count = SafeDataMerger.countRecords(incomingValidated)
            SafeMergeResult(
                success = true,
                mergedJson = pretty,
                existingRecordCount = 0,
                incomingRecordCount = count,
                addedCount = count,
                preservedCount = 0,
                duplicateSkippedCount = 0,
                explicitlyUpdatedCount = 0,
                summary = "Added new file safely with $count record(s)."
            )
        }

        if (!mergeResult.success) {
            return cancelAndLog(
                "Step 5-6: Safe Merge & Post-Merge Validation",
                mergeResult.validationErrors.joinToString("; ").ifBlank { mergeResult.summary },
                previousVersion,
                false,
                backupPath = preUpdateBackup?.relativeBackupPath.orEmpty()
            )
        }

        // Step 7: Atomic save to Current/data.json with rollback safety
        val nextVersion = if (hadExisting) {
            bumpSemanticVersion(previousVersion, bumpType).formatted()
        } else {
            SemanticVersion.INITIAL.formatted()
        }

        try {
            beforeCommitWriteHook?.invoke(currentDataFile)
            atomicWriteText(currentDataFile, mergeResult.mergedJson)
            // Confirm saved file parses cleanly and matches SHA-256
            val writtenText = currentDataFile.readText(Charsets.UTF_8)
            if (sha256(writtenText) != sha256(mergeResult.mergedJson)) {
                throw IOException("Post-write checksum mismatch on ${currentDataFile.name}.")
            }
        } catch (e: Exception) {
            val rolledBack = restoreRawContentOnFailure(hadExisting, previousContent)
            return cancelAndLog(
                "Step 7: Save Updated File",
                "Write interrupted (${e.message}); rolled back to previous valid state.",
                previousVersion,
                rolledBack,
                backupPath = preUpdateBackup?.relativeBackupPath.orEmpty()
            )
        }

        // Step 8: Store new version snapshot (NEVER overwrites previous backup versions)
        val opType = if (hadExisting) BackupOperationType.SAFE_MERGE_UPDATE else BackupOperationType.SAFE_FILE_ADD
        val newVersionBackup = createVerifiedBackupInternal(
            sourceContent = mergeResult.mergedJson,
            versionLabel = allocateUniqueBackupFolderName(nextVersion),
            operationType = opType,
            note = "$operationNote • ${mergeResult.summary}"
        ).getOrElse { err ->
            val rolledBack = restoreRawContentOnFailure(hadExisting, previousContent)
            return cancelAndLog(
                "Step 8: Create Version Snapshot",
                "Version snapshot creation failed (${err.message}); rolled back.",
                previousVersion,
                rolledBack,
                backupPath = preUpdateBackup?.relativeBackupPath.orEmpty()
            )
        }

        writeCurrentVersionState(nextVersion, newVersionBackup.sha256, newVersionBackup.recordCount)

        // Step 9: Record operation in History/update_log.json
        appendHistoryLog(
            UpdateLogEntry(
                id = UUID.randomUUID().toString(),
                version = nextVersion,
                timestampIso = newVersionBackup.timestampIso,
                operationType = opType,
                status = "SUCCESS",
                backupPath = newVersionBackup.relativeBackupPath,
                sha256 = newVersionBackup.sha256,
                details = "$operationNote (${mergeResult.summary})",
                addedRecords = mergeResult.addedCount,
                preservedRecords = mergeResult.preservedCount,
                duplicatesSkipped = mergeResult.duplicateSkippedCount
            )
        )

        // Step 10: Confirm successful completion
        return BackupTransactionResult.Success(
            version = nextVersion,
            operationType = opType,
            backupEntry = newVersionBackup,
            mergeResult = mergeResult,
            message = "Updated to $nextVersion safely. ${mergeResult.summary}"
        )
    }

    /**
     * Adds a new named JSON file safely into `Current/` with automatic backup of any existing file
     * and versioned history tracking.
     */
    @Synchronized
    fun addOrUpdateNamedFile(
        fileName: String,
        incomingJsonText: String,
        options: SafeMergeOptions = SafeMergeOptions(overwriteExistingRecords = false)
    ): BackupTransactionResult {
        val safeName = sanitizeFileName(fileName)
        val scopedManager = BackupProtectionManager(
            rootDir = rootDir,
            activeFileName = safeName,
            clockNowMs = clockNowMs,
            beforeBackupWriteHook = beforeBackupWriteHook,
            beforeCommitWriteHook = beforeCommitWriteHook
        )
        return scopedManager.performSafeMergeUpdate(
            incomingJsonText = incomingJsonText,
            options = options,
            bumpType = VersionBumpType.PATCH,
            operationNote = "Protected import for $safeName"
        )
    }

    /**
     * Creates a manual verified backup of the current `data.json` without modifying the active file.
     */
    @Synchronized
    fun createManualBackup(note: String = "Manual backup requested by user"): BackupTransactionResult {
        ensureDirectories()
        if (!currentDataFile.exists()) {
            return BackupTransactionResult.CancelledAndPreserved(
                failedStep = "Locate Current File",
                reason = "No active data file exists yet to back up.",
                rolledBackToPrevious = false,
                previousVersion = null
            )
        }
        val currentVersion = readCurrentVersionString()
        val content = currentDataFile.readText(Charsets.UTF_8)
        val folderName = allocateUniqueBackupFolderName("${currentVersion}_manual")
        val entry = createVerifiedBackupInternal(
            sourceContent = content,
            versionLabel = folderName,
            operationType = BackupOperationType.MANUAL_BACKUP,
            note = note
        ).getOrElse { err ->
            return cancelAndLog("Create Manual Backup", err.message ?: "Backup write failed.", currentVersion, false)
        }
        val verify = verifyBackupEntry(entry)
        if (!verify.valid) {
            return cancelAndLog("Verify Manual Backup", verify.message, currentVersion, false, entry.relativeBackupPath)
        }
        appendHistoryLog(
            UpdateLogEntry(
                id = UUID.randomUUID().toString(),
                version = entry.version,
                timestampIso = entry.timestampIso,
                operationType = BackupOperationType.MANUAL_BACKUP,
                status = "SUCCESS",
                backupPath = entry.relativeBackupPath,
                sha256 = entry.sha256,
                details = note,
                preservedRecords = entry.recordCount
            )
        )
        return BackupTransactionResult.Success(
            version = entry.version,
            operationType = BackupOperationType.MANUAL_BACKUP,
            backupEntry = entry,
            message = "Verified backup saved at ${entry.relativeBackupPath}."
        )
    }

    /**
     * One-Click Restore:
     * 1. Validates target backup integrity BEFORE touching Current/data.json.
     * 2. Automatically creates a safety backup of the CURRENT state first (never lost!).
     * 3. Restores the selected backup atomically without deleting any newer version.
     * 4. Verifies file integrity after restoration.
     * 5. Records the restore event in History/update_log.json.
     */
    @Synchronized
    fun restoreBackup(targetVersionFolder: String): BackupTransactionResult {
        ensureDirectories()
        val targetEntry = listBackups().firstOrNull {
            it.version == targetVersionFolder || it.relativeBackupPath.contains("/$targetVersionFolder/")
        } ?: return BackupTransactionResult.CancelledAndPreserved(
            failedStep = "Locate Backup",
            reason = "Backup version '$targetVersionFolder' was not found.",
            rolledBackToPrevious = false,
            previousVersion = readCurrentVersionString()
        )

        val preVerify = verifyBackupEntry(targetEntry)
        if (!preVerify.valid) {
            return cancelAndLog(
                "Pre-Restore Integrity Check",
                "Selected backup failed verification: ${preVerify.message}",
                readCurrentVersionString(),
                false,
                targetEntry.relativeBackupPath
            )
        }

        val restoreTargetFile = File(currentDir, sanitizeFileName(targetEntry.sourceFileName))
        val currentVersion = readCurrentVersionString()
        val hadCurrent = restoreTargetFile.exists()
        val currentContent = if (hadCurrent) restoreTargetFile.readText(Charsets.UTF_8) else null

        // Mandatory safety backup of CURRENT state before restoring
        var safetyBackup: BackupVersionEntry? = null
        if (hadCurrent && currentContent != null) {
            safetyBackup = createVerifiedBackupInternal(
                sourceContent = currentContent,
                versionLabel = allocateUniqueBackupFolderName("${currentVersion}_pre_restore"),
                operationType = BackupOperationType.PRE_RESTORE_SAFETY_BACKUP,
                note = "Protected current state ($currentVersion) of ${restoreTargetFile.name} before restoring ${targetEntry.version}"
            ).getOrElse { err ->
                return cancelAndLog(
                    "Pre-Restore Safety Backup",
                    "Could not protect current state (${err.message}). Restore cancelled.",
                    currentVersion,
                    false
                )
            }
        }

        val backupFile = safeResolveChild(rootDir, targetEntry.relativeBackupPath)
            ?: return cancelAndLog("Resolve Backup Path", "Blocked unsafe backup path.", currentVersion, false)
        val restoredPayload = backupFile.readText(Charsets.UTF_8)

        try {
            beforeCommitWriteHook?.invoke(restoreTargetFile)
            atomicWriteText(restoreTargetFile, restoredPayload)
            // Post-restore integrity check
            val postSha = sha256(restoreTargetFile.readText(Charsets.UTF_8))
            if (postSha != targetEntry.sha256) {
                throw IOException("Post-restore SHA-256 mismatch.")
            }
        } catch (e: Exception) {
            val rolledBack = try {
                if (hadCurrent && currentContent != null) {
                    atomicWriteText(restoreTargetFile, currentContent)
                    sha256(restoreTargetFile.readText(Charsets.UTF_8)) == sha256(currentContent)
                } else {
                    true
                }
            } catch (_: Exception) {
                false
            }
            return cancelAndLog(
                "Restore Write & Verify",
                "Restore failed (${e.message}); previous current state retained.",
                currentVersion,
                rolledBack,
                safetyBackup?.relativeBackupPath.orEmpty()
            )
        }

        if (restoreTargetFile.name == currentDataFile.name) {
            writeCurrentVersionState(targetEntry.version, targetEntry.sha256, targetEntry.recordCount)
        }
        appendHistoryLog(
            UpdateLogEntry(
                id = UUID.randomUUID().toString(),
                version = targetEntry.version,
                timestampIso = isoNow(),
                operationType = BackupOperationType.RESTORE,
                status = "SUCCESS",
                backupPath = targetEntry.relativeBackupPath,
                sha256 = targetEntry.sha256,
                details = "Restored ${targetEntry.version} to Current/${restoreTargetFile.name} (newer versions preserved; safety backup: ${safetyBackup?.relativeBackupPath ?: "none"})",
                preservedRecords = targetEntry.recordCount
            )
        )

        return BackupTransactionResult.Success(
            version = targetEntry.version,
            operationType = BackupOperationType.RESTORE,
            backupEntry = targetEntry,
            message = "Restored ${targetEntry.version} to Current/${restoreTargetFile.name} and verified integrity. All newer backups remain safely preserved."
        )
    }

    fun verifyBackupEntry(entry: BackupVersionEntry): BackupVerificationReport {
        val file = safeResolveChild(rootDir, entry.relativeBackupPath)
            ?: return BackupVerificationReport(
                version = entry.version,
                backupPath = entry.relativeBackupPath,
                valid = false,
                expectedSha256 = entry.sha256,
                actualSha256 = "",
                recordCount = 0,
                message = "Unsafe backup path rejected."
            )
        if (!file.exists() || file.length() <= 0L) {
            return BackupVerificationReport(
                version = entry.version,
                backupPath = entry.relativeBackupPath,
                valid = false,
                expectedSha256 = entry.sha256,
                actualSha256 = "",
                recordCount = 0,
                message = "Backup file is missing or empty."
            )
        }
        val content = try {
            file.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            return BackupVerificationReport(
                version = entry.version,
                backupPath = entry.relativeBackupPath,
                valid = false,
                expectedSha256 = entry.sha256,
                actualSha256 = "",
                recordCount = 0,
                message = "Failed to read backup file: ${e.message}"
            )
        }
        val actualSha = sha256(content)
        val parsed = SafeDataMerger.validateJsonStructure(content).getOrElse { err ->
            return BackupVerificationReport(
                version = entry.version,
                backupPath = entry.relativeBackupPath,
                valid = false,
                expectedSha256 = entry.sha256,
                actualSha256 = actualSha,
                recordCount = 0,
                message = "Corrupted backup JSON: ${err.message}"
            )
        }
        val shaMatch = entry.sha256.isBlank() || actualSha == entry.sha256
        return BackupVerificationReport(
            version = entry.version,
            backupPath = entry.relativeBackupPath,
            valid = shaMatch,
            expectedSha256 = entry.sha256,
            actualSha256 = actualSha,
            recordCount = SafeDataMerger.countRecords(parsed),
            message = if (shaMatch) "Verified OK • SHA-256 matches" else "Checksum mismatch! Backup may be modified."
        )
    }

    /**
     * Verifies SHA-256 and JSON structural integrity across every saved backup version.
     */
    fun verifyAllBackups(): BackupSuiteVerificationSummary {
        val reports = listBackups().map { verifyBackupEntry(it) }
        val validCount = reports.count { it.valid }
        return BackupSuiteVerificationSummary(
            totalBackups = reports.size,
            validCount = validCount,
            corruptedCount = reports.size - validCount,
            reports = reports
        )
    }

    fun listBackups(): List<BackupVersionEntry> {
        if (!backupsDir.exists()) return emptyList()
        return backupsDir.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { folder ->
                val manifestFile = File(folder, "manifest.json")
                if (!manifestFile.exists()) return@mapNotNull null
                try {
                    val obj = PureJsonCodec.parse(manifestFile.readText(Charsets.UTF_8)).getOrNull() as? Map<*, *> ?: return@mapNotNull null
                    BackupVersionEntry(
                        version = obj["version"]?.toString()?.ifEmpty { folder.name } ?: folder.name,
                        timestampId = obj["timestampId"]?.toString().orEmpty(),
                        timestampIso = obj["timestampIso"]?.toString().orEmpty(),
                        backupFilename = obj["backupFilename"]?.toString()?.ifEmpty { "data_backup.json" } ?: "data_backup.json",
                        relativeBackupPath = obj["relativeBackupPath"]?.toString()?.ifEmpty { "Backups/${folder.name}/data_backup.json" } ?: "Backups/${folder.name}/data_backup.json",
                        operationType = BackupOperationType.entries.firstOrNull {
                            it.code == obj["operationType"]?.toString()
                        } ?: BackupOperationType.MANUAL_BACKUP,
                        sha256 = obj["sha256"]?.toString().orEmpty(),
                        sizeBytes = (obj["sizeBytes"] as? Number)?.toLong() ?: obj["sizeBytes"]?.toString()?.toLongOrNull() ?: 0L,
                        recordCount = (obj["recordCount"] as? Number)?.toInt() ?: obj["recordCount"]?.toString()?.toIntOrNull() ?: 0,
                        sourceFileName = obj["sourceFileName"]?.toString()?.ifEmpty { currentDataFile.name } ?: currentDataFile.name,
                        note = obj["note"]?.toString().orEmpty()
                    )
                } catch (_: Exception) {
                    null
                }
            }
            ?.sortedByDescending { it.timestampIso }
            .orEmpty()
    }

    fun readUpdateHistory(): List<UpdateLogEntry> {
        if (!updateLogFile.exists()) return emptyList()
        return try {
            val arr = PureJsonCodec.parse(updateLogFile.readText(Charsets.UTF_8)).getOrNull() as? List<*> ?: return emptyList()
            buildList {
                for (i in arr.size - 1 downTo 0) {
                    val obj = arr[i] as? Map<*, *> ?: continue
                    add(
                        UpdateLogEntry(
                            id = obj["id"]?.toString().orEmpty(),
                            version = obj["version"]?.toString().orEmpty(),
                            timestampIso = obj["timestampIso"]?.toString().orEmpty(),
                            operationType = BackupOperationType.entries.firstOrNull {
                                it.code == obj["operationType"]?.toString()
                            } ?: BackupOperationType.MANUAL_BACKUP,
                            status = obj["status"]?.toString().orEmpty(),
                            backupPath = obj["backupPath"]?.toString().orEmpty(),
                            sha256 = obj["sha256"]?.toString().orEmpty(),
                            details = obj["details"]?.toString().orEmpty(),
                            addedRecords = (obj["addedRecords"] as? Number)?.toInt() ?: 0,
                            preservedRecords = (obj["preservedRecords"] as? Number)?.toInt() ?: 0,
                            duplicatesSkipped = (obj["duplicatesSkipped"] as? Number)?.toInt() ?: 0
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun readCurrentDataText(): String =
        if (currentDataFile.exists()) currentDataFile.readText(Charsets.UTF_8) else ""

    fun getSnapshot(lastNotification: String? = null): DataProtectionSnapshot {
        val backups = listBackups()
        val history = readUpdateHistory()
        val currentText = readCurrentDataText()
        val currentParsed = SafeDataMerger.validateJsonStructure(currentText).getOrNull()
        val latestBackup = backups.firstOrNull()
        return DataProtectionSnapshot(
            initialized = currentDataFile.exists(),
            statusLabel = if (currentDataFile.exists() && latestBackup != null) "Protected & Verified" else "Pending Setup",
            isHealthy = currentDataFile.exists() && (latestBackup == null || verifyBackupEntry(latestBackup).valid),
            currentVersion = readCurrentVersionString(),
            currentFilePath = "Current/${currentDataFile.name}",
            currentRecordCount = currentParsed?.let { SafeDataMerger.countRecords(it) } ?: 0,
            currentSha256 = if (currentText.isNotEmpty()) sha256(currentText) else "",
            lastBackupTimestampIso = latestBackup?.timestampIso ?: "No backup yet",
            latestBackup = latestBackup,
            lastMergeStatus = history.firstOrNull {
                it.operationType == BackupOperationType.SAFE_MERGE_UPDATE
            }?.details ?: "overwriteExistingRecords: false (Safe Mode Active)",
            availableBackups = backups,
            updateHistory = history,
            lastNotification = lastNotification
        )
    }

    private fun createVerifiedBackupInternal(
        sourceContent: String,
        versionLabel: String,
        operationType: BackupOperationType,
        note: String
    ): Result<BackupVersionEntry> {
        return try {
            val parsed = SafeDataMerger.validateJsonStructure(sourceContent)
                .getOrElse { return Result.failure(it) }
            val recordCount = SafeDataMerger.countRecords(parsed)
            val tsId = fileTimestamp()
            val tsIso = isoNow()
            val folder = File(backupsDir, sanitizeFileName(versionLabel))
            if (!folder.exists() && !folder.mkdirs()) {
                return Result.failure(IOException("Unable to create backup directory ${folder.name}."))
            }
            val canonicalBackup = File(folder, "data_backup.json")
            val uniqueName = "${currentDataFile.nameWithoutExtension}_${sanitizeFileName(versionLabel)}_${tsId}.json"
            val timestampedBackup = File(folder, uniqueName)

            beforeBackupWriteHook?.invoke(canonicalBackup)

            // Never overwrite existing backup files
            if (canonicalBackup.exists() || timestampedBackup.exists()) {
                return Result.failure(IOException("Backup target already exists for $versionLabel; refusing to overwrite."))
            }

            atomicWriteText(canonicalBackup, sourceContent)
            atomicWriteText(timestampedBackup, sourceContent)

            val expectedSha = sha256(sourceContent)
            val verifyCanonicalSha = sha256(canonicalBackup.readText(Charsets.UTF_8))
            val verifyUniqueSha = sha256(timestampedBackup.readText(Charsets.UTF_8))
            if (verifyCanonicalSha != expectedSha || verifyUniqueSha != expectedSha) {
                return Result.failure(IOException("Backup checksum verification failed after write."))
            }

            val entry = BackupVersionEntry(
                version = folder.name,
                timestampId = tsId,
                timestampIso = tsIso,
                backupFilename = uniqueName,
                relativeBackupPath = "Backups/${folder.name}/data_backup.json",
                operationType = operationType,
                sha256 = expectedSha,
                sizeBytes = sourceContent.toByteArray(Charsets.UTF_8).size.toLong(),
                recordCount = recordCount,
                sourceFileName = currentDataFile.name,
                note = note
            )
            val manifestMap = linkedMapOf<String, Any?>(
                "version" to entry.version,
                "timestampVersionId" to entry.timestampVersionId,
                "timestampId" to entry.timestampId,
                "timestampIso" to entry.timestampIso,
                "backupFilename" to entry.backupFilename,
                "relativeBackupPath" to entry.relativeBackupPath,
                "operationType" to entry.operationType.code,
                "sha256" to entry.sha256,
                "sizeBytes" to entry.sizeBytes,
                "recordCount" to entry.recordCount,
                "sourceFileName" to entry.sourceFileName,
                "note" to entry.note
            )
            atomicWriteText(File(folder, "manifest.json"), PureJsonCodec.formatPretty(manifestMap))
            Result.success(entry)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun restoreRawContentOnFailure(hadExisting: Boolean, previousContent: String?): Boolean {
        return try {
            if (hadExisting && previousContent != null) {
                atomicWriteText(currentDataFile, previousContent)
                sha256(currentDataFile.readText(Charsets.UTF_8)) == sha256(previousContent)
            } else {
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun cancelAndLog(
        failedStep: String,
        reason: String,
        previousVersion: String,
        rolledBack: Boolean,
        backupPath: String = ""
    ): BackupTransactionResult.CancelledAndPreserved {
        try {
            appendHistoryLog(
                UpdateLogEntry(
                    id = UUID.randomUUID().toString(),
                    version = previousVersion,
                    timestampIso = isoNow(),
                    operationType = if (rolledBack) BackupOperationType.ROLLBACK else BackupOperationType.ERROR_CANCELLED,
                    status = if (rolledBack) "ROLLED_BACK" else "CANCELLED",
                    backupPath = backupPath,
                    sha256 = "",
                    details = "$failedStep: $reason"
                )
            )
        } catch (_: Exception) {
            // Preserve original failure outcome even if logging encounters disk error
        }
        return BackupTransactionResult.CancelledAndPreserved(
            failedStep = failedStep,
            reason = reason,
            rolledBackToPrevious = rolledBack,
            previousVersion = previousVersion
        )
    }

    private fun appendHistoryLog(entry: UpdateLogEntry) {
        ensureDirectories()
        val list = if (updateLogFile.exists()) {
            val parsed = PureJsonCodec.parse(updateLogFile.readText(Charsets.UTF_8)).getOrNull() as? List<*>
            parsed?.toMutableList() ?: mutableListOf()
        } else {
            mutableListOf()
        }
        val entryMap = linkedMapOf<String, Any?>(
            "id" to entry.id,
            "version" to entry.version,
            "timestampIso" to entry.timestampIso,
            "operationType" to entry.operationType.code,
            "status" to entry.status,
            "backupPath" to entry.backupPath,
            "sha256" to entry.sha256,
            "details" to entry.details,
            "addedRecords" to entry.addedRecords,
            "preservedRecords" to entry.preservedRecords,
            "duplicatesSkipped" to entry.duplicatesSkipped
        )
        list.add(entryMap)
        atomicWriteText(updateLogFile, PureJsonCodec.formatPretty(list))
    }

    private fun writeCurrentVersionState(version: String, sha256: String, recordCount: Int) {
        val stateMap = linkedMapOf<String, Any?>(
            "currentVersion" to version,
            "sha256" to sha256,
            "recordCount" to recordCount,
            "updatedAtIso" to isoNow()
        )
        atomicWriteText(versionStateFile, PureJsonCodec.formatPretty(stateMap))
    }

    private fun readCurrentVersionString(): String {
        if (versionStateFile.exists()) {
            try {
                val obj = PureJsonCodec.parse(versionStateFile.readText(Charsets.UTF_8)).getOrNull() as? Map<*, *>
                val v = obj?.get("currentVersion")?.toString()?.trim().orEmpty()
                if (v.isNotEmpty()) return v
            } catch (_: Exception) {
                // fallback below
            }
        }
        return SemanticVersion.INITIAL.formatted()
    }

    private fun bumpSemanticVersion(current: String, bumpType: VersionBumpType): SemanticVersion {
        val base = SemanticVersion.parse(current)
            ?: SemanticVersion.parse(current.substringBefore("_"))
            ?: listBackups()
                .mapNotNull { SemanticVersion.parse(it.version.substringBefore("_")) }
                .maxOrNull()
            ?: SemanticVersion.INITIAL
        return when (bumpType) {
            VersionBumpType.MAJOR -> base.nextMajor()
            VersionBumpType.MINOR -> base.nextMinor()
            VersionBumpType.PATCH -> base.nextPatch()
        }
    }

    private fun allocateUniqueBackupFolderName(baseLabel: String): String {
        val safeBase = sanitizeFileName(baseLabel)
        val direct = File(backupsDir, safeBase)
        if (!direct.exists()) return safeBase
        val withTimestamp = "${safeBase}_${fileTimestamp()}"
        if (!File(backupsDir, withTimestamp).exists()) return withTimestamp
        var suffix = 2
        while (File(backupsDir, "${withTimestamp}_$suffix").exists()) {
            suffix++
        }
        return "${withTimestamp}_$suffix"
    }

    private fun ensureDirectories() {
        listOf(rootDir, currentDir, backupsDir, historyDir).forEach { dir ->
            if (!dir.exists() && !dir.mkdirs()) {
                throw IOException("Unable to create directory: ${dir.name}")
            }
        }
    }

    private fun atomicWriteText(target: File, content: String) {
        val parent = target.parentFile ?: throw IOException("Missing parent directory for ${target.name}")
        if (!parent.exists() && !parent.mkdirs()) {
            throw IOException("Unable to create parent directory for ${target.name}")
        }
        val tempFile = File(parent, ".${target.name}.${UUID.randomUUID().toString().take(8)}.tmp")
        try {
            FileOutputStream(tempFile).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.fd.sync()
            }
            if (!tempFile.renameTo(target)) {
                tempFile.copyTo(target, overwrite = true)
                tempFile.delete()
            }
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    private fun safeResolveChild(base: File, relativePath: String): File? {
        val clean = relativePath.trim().replace('\\', '/')
        if (clean.isEmpty() || clean.startsWith("/") || clean.contains("..")) return null
        val canonicalBase = base.canonicalFile
        val resolved = File(canonicalBase, clean).canonicalFile
        return if (resolved.path.startsWith(canonicalBase.path + File.separator)) resolved else null
    }

    private fun sanitizeFileName(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { DEFAULT_DATA_FILE }

    private fun prettyJson(parsed: Any): String = PureJsonCodec.formatPretty(parsed)

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun isoNow(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(clockNowMs()))

    private fun fileTimestamp(): String =
        SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(clockNowMs()))

    private fun defaultSeedJson(): String = PureJsonCodec.formatPretty(
        linkedMapOf<String, Any?>(
            "app" to "SUBHOM ( M R B ) MARKET",
            "overwriteExistingRecords" to false,
            "records" to emptyList<Any>()
        )
    )

    companion object {
        const val DEFAULT_DATA_FILE = "data.json"
        const val ROOT_FOLDER_NAME = "DataProtection"
    }
}
