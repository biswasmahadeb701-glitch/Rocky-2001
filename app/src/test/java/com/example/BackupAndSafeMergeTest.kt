package com.example

import com.example.backup.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class BackupAndSafeMergeTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newManager(
        clockMs: () -> Long = { System.currentTimeMillis() },
        beforeBackupWriteHook: ((File) -> Unit)? = null,
        beforeCommitWriteHook: ((File) -> Unit)? = null
    ): BackupProtectionManager {
        val root = tempFolder.newFolder("dp_${System.nanoTime()}")
        return BackupProtectionManager(
            rootDir = root,
            clockNowMs = clockMs,
            beforeBackupWriteHook = beforeBackupWriteHook,
            beforeCommitWriteHook = beforeCommitWriteHook
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun readRecords(json: String): List<Map<String, Any?>> {
        val root = PureJsonCodec.parse(json).getOrThrow() as Map<String, Any?>
        return root["records"] as List<Map<String, Any?>>
    }

    @Test
    fun scenario1_addingNewFileCreatesInitialVersionAndVerifiedBaselineBackup() {
        val mgr = newManager()
        val seed = """{"records":[{"id":"p1","name":"Jamdani Saree","price":1500}]}"""
        val res = mgr.performSafeMergeUpdate(seed)
        assertTrue(res is BackupTransactionResult.Success)
        val ok = res as BackupTransactionResult.Success
        assertEquals("v1.0.0", ok.version)
        assertTrue(mgr.currentDataFile.exists())
        assertTrue(File(mgr.backupsDir, "v1.0.0/data_backup.json").exists())
        assertTrue(mgr.updateLogFile.exists())
        assertTrue(mgr.verifyBackupEntry(ok.backupEntry!!).valid)
    }

    @Test
    fun scenario2_updatingExistingFileCreatesPreUpdateBackupAndIncrementsVersion() {
        var ts = 1_700_000_000_000L
        val mgr = newManager(clockMs = { ts += 1000L; ts })
        mgr.ensureInitialized("""{"records":[{"id":"p1","name":"Silk Saree"}]}""")

        val incoming = """{"records":[{"id":"p2","name":"Cotton Kurta"}]}"""
        val res = mgr.performSafeMergeUpdate(incoming)
        assertTrue(res is BackupTransactionResult.Success)
        val ok = res as BackupTransactionResult.Success
        assertEquals("v1.0.1", ok.version)
        assertEquals(1, ok.mergeResult?.addedCount)
        assertEquals(1, ok.mergeResult?.preservedCount)
        assertTrue(mgr.listBackups().size >= 2)
    }

    @Test
    fun scenario3And4_safeMergePreservesExistingRecordsAndSkipsDuplicates() {
        val existing = """{"records":[{"id":"p1","name":"Original Saree","price":1200}]}"""
        val incoming = """
            {
              "records": [
                {"id":"p1","name":"Attempted Overwrite","price":999},
                {"id":"p2","name":"New Panjabi","price":800}
              ]
            }
        """.trimIndent()

        val result = SafeDataMerger.safeMerge(existing, incoming, SafeMergeOptions(overwriteExistingRecords = false))
        assertTrue(result.success)
        assertEquals(1, result.addedCount)
        assertEquals(1, result.duplicateSkippedCount)
        assertEquals(1, result.preservedCount)
        assertEquals(0, result.explicitlyUpdatedCount)

        val records = readRecords(result.mergedJson)
        assertEquals(2, records.size)
        // Existing record p1 MUST remain untouched
        assertEquals("Original Saree", records[0]["name"])
        assertEquals(1200L, records[0]["price"])
        // New record p2 appended safely
        assertEquals("New Panjabi", records[1]["name"])
    }

    @Test
    fun scenario5_corruptedInputFileIsRejectedWithoutTouchingOriginalData() {
        val mgr = newManager()
        val initial = """{"records":[{"id":"p1","name":"Safe Item"}]}"""
        mgr.ensureInitialized(initial)
        val before = mgr.readCurrentDataText()

        val res = mgr.performSafeMergeUpdate("{not valid json ::: !!!")
        assertTrue(res is BackupTransactionResult.CancelledAndPreserved)
        assertEquals(before, mgr.readCurrentDataText())
        assertTrue(mgr.readUpdateHistory().any { it.status == "CANCELLED" })
    }

    @Test
    fun scenario6_backupCreationFailureCancelsUpdateImmediately() {
        var failBackup = false
        val mgr = newManager(
            beforeBackupWriteHook = {
                if (failBackup) throw IOException("Simulated disk full during backup")
            }
        )
        mgr.ensureInitialized("""{"records":[{"id":"p1","name":"Original"}]}""")
        val before = mgr.readCurrentDataText()

        failBackup = true
        val res = mgr.performSafeMergeUpdate("""{"records":[{"id":"p2","name":"Should Not Write"}]}""")
        assertTrue(res is BackupTransactionResult.CancelledAndPreserved)
        assertEquals(before, mgr.readCurrentDataText())
    }

    @Test
    fun scenario7_restoreOlderVersionBacksUpCurrentStateAndPreservesNewerVersions() {
        var ts = 1_700_000_000_000L
        val mgr = newManager(clockMs = { ts += 2000L; ts })
        mgr.ensureInitialized("""{"records":[{"id":"p1","name":"V1 Item"}]}""")
        val v1Backup = mgr.listBackups().first { it.version == "v1.0.0" }

        mgr.performSafeMergeUpdate("""{"records":[{"id":"p2","name":"V2 Item"}]}""")
        val v2Snapshot = mgr.listBackups().first { it.version.startsWith("v1.0.1") }

        val restoreRes = mgr.restoreBackup(v1Backup.version)
        assertTrue(restoreRes is BackupTransactionResult.Success)

        // Current data now matches V1
        val restoredArr = readRecords(mgr.readCurrentDataText())
        assertEquals(1, restoredArr.size)
        assertEquals("V1 Item", restoredArr[0]["name"])

        // Newer version v1.0.1 AND a pre-restore safety backup are BOTH preserved!
        val allBackups = mgr.listBackups()
        assertTrue(allBackups.any { it.version == v2Snapshot.version })
        assertTrue(allBackups.any { it.operationType == BackupOperationType.PRE_RESTORE_SAFETY_BACKUP })
    }

    @Test
    fun scenario8And9_interruptedWriteRollsBackAndLosesZeroExistingData() {
        var failCommit = false
        var ts = 1_700_000_000_000L
        val mgr = newManager(
            clockMs = { ts += 1000L; ts },
            beforeCommitWriteHook = {
                if (failCommit) throw IOException("Simulated power loss mid-write")
            }
        )
        mgr.ensureInitialized("""{"records":[{"id":"p1","name":"Keep Me"},{"id":"p2","name":"Keep Me Too"}]}""")
        val expected = mgr.readCurrentDataText()

        failCommit = true
        val res = mgr.performSafeMergeUpdate("""{"records":[{"id":"p3","name":"New"}]}""")
        assertTrue(res is BackupTransactionResult.CancelledAndPreserved)
        val cancelled = res as BackupTransactionResult.CancelledAndPreserved
        assertTrue(cancelled.rolledBackToPrevious)
        assertEquals(expected, mgr.readCurrentDataText())
        assertEquals(2, readRecords(mgr.readCurrentDataText()).size)
    }

    @Test
    fun scenario9_verifyAllBackupsDetectsTamperedFileAndRefusesRestore() {
        var ts = 1_700_000_000_000L
        val mgr = newManager(clockMs = { ts += 1500L; ts })
        mgr.ensureInitialized("""{"records":[{"id":"p1","name":"Clean V1"}]}""")
        val v1Entry = mgr.listBackups().first { it.version == "v1.0.0" }
        mgr.performSafeMergeUpdate("""{"records":[{"id":"p2","name":"Clean V2"}]}""")

        // Tamper directly with v1.0.0 backup file
        File(mgr.rootDir, v1Entry.relativeBackupPath).writeText("""{"records":[{"id":"p1","name":"Tampered"}]}""")

        val suite = mgr.verifyAllBackups()
        assertFalse(suite.allValid)
        assertTrue(suite.corruptedCount >= 1)

        val restoreAttempt = mgr.restoreBackup(v1Entry.version)
        assertTrue(restoreAttempt is BackupTransactionResult.CancelledAndPreserved)
        // Current data remains completely untouched at V2
        assertEquals(2, readRecords(mgr.readCurrentDataText()).size)
    }

    @Test
    fun scenario10_majorMinorVersionBumpsAndNamedFileIsolation() {
        var ts = 1_700_000_000_000L
        val mgr = newManager(clockMs = { ts += 1500L; ts })
        mgr.ensureInitialized("""{"records":[{"id":"main1","name":"Main File"}]}""")
        val mainContentBefore = mgr.readCurrentDataText()

        val minorRes = mgr.performSafeMergeUpdate(
            """{"records":[{"id":"main2","name":"Minor Addition"}]}""",
            bumpType = VersionBumpType.MINOR
        ) as BackupTransactionResult.Success
        assertEquals("v1.1.0", minorRes.version)
        assertTrue(minorRes.backupEntry!!.timestampVersionId.startsWith("backup_"))

        val majorRes = mgr.performSafeMergeUpdate(
            """{"records":[{"id":"main3","name":"Major Update"}]}""",
            bumpType = VersionBumpType.MAJOR
        ) as BackupTransactionResult.Success
        assertEquals("v2.0.0", majorRes.version)

        // Add separate named file and restore it without overwriting unrelated Current/data.json
        val mainBeforeNamed = mgr.readCurrentDataText()
        val namedRes = mgr.addOrUpdateNamedFile(
            "catalog.json",
            """{"records":[{"id":"c1","name":"Catalog Item"}]}"""
        ) as BackupTransactionResult.Success
        assertTrue(File(mgr.currentDir, "catalog.json").exists())
        val restoreNamed = mgr.restoreBackup(namedRes.backupEntry!!.version)
        assertTrue(restoreNamed is BackupTransactionResult.Success)
        assertEquals(mainBeforeNamed, mgr.readCurrentDataText())
        assertNotEquals(mainContentBefore, mainBeforeNamed)
    }
}
