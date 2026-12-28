package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MergeType
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.backup.*
import com.example.firebase.FirestoreCloudRepository
import com.example.firebase.FirestoreRemoteSession
import com.example.firebase.FirestoreSecurityAuditLog
import com.example.firebase.rememberFirebaseCurrentUser
import com.example.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DataProtectionAndSecurityDialog(
    onDismiss: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember(context) {
        BackupProtectionManager(File(context.filesDir, BackupProtectionManager.ROOT_FOLDER_NAME))
    }
    val firebaseUser by rememberFirebaseCurrentUser()
    val cloudRepo = remember(context) { FirestoreCloudRepository(context) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf(DataProtectionSnapshot()) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }
    var bannerIsError by remember { mutableStateOf(false) }
    var showMergeInputDialog by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }

    val remoteSessions by remember(firebaseUser?.uid) {
        cloudRepo.observeMyRemoteSessions()
    }.collectAsState(initial = emptyList())

    val auditLogs by remember(firebaseUser?.uid) {
        cloudRepo.observeMySecurityAuditLogs()
    }.collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            manager.ensureInitialized()
            manager.getSnapshot()
        }
        snapshot = loaded
    }

    fun showNotice(message: String, isError: Boolean = false) {
        bannerMessage = message
        bannerIsError = isError
        onToast(message)
    }

    fun runBackupAction(block: () -> BackupTransactionResult) {
        if (isBusy) return
        isBusy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { block() }
            val nextSnap = withContext(Dispatchers.IO) { manager.getSnapshot() }
            snapshot = nextSnap
            isBusy = false
            when (result) {
                is BackupTransactionResult.Success -> showNotice(result.message, isError = false)
                is BackupTransactionResult.CancelledAndPreserved -> {
                    val rollbackText = if (result.rolledBackToPrevious) " Previous state restored." else " Existing data preserved."
                    showNotice("Cancelled (${result.failedStep}): ${result.reason}$rollbackText", isError = true)
                }
            }
        }
    }

    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val rawJson = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (_: Exception) {
                    null
                }
            }
            if (rawJson.isNullOrBlank()) {
                showNotice("Could not read selected JSON file.", isError = true)
                return@launch
            }
            runBackupAction {
                manager.performSafeMergeUpdate(
                    incomingJsonText = rawJson,
                    options = SafeMergeOptions(overwriteExistingRecords = false),
                    bumpType = VersionBumpType.PATCH,
                    operationNote = "Imported JSON via document picker"
                )
            }
        }
    }

    if (showMergeInputDialog) {
        SafeMergeInputDialog(
            onDismiss = { showMergeInputDialog = false },
            onImportFile = {
                showMergeInputDialog = false
                jsonFilePicker.launch(arrayOf("application/json", "text/plain"))
            },
            onMergeJson = { pastedJson, bumpType ->
                showMergeInputDialog = false
                runBackupAction {
                    manager.performSafeMergeUpdate(
                        incomingJsonText = pastedJson,
                        options = SafeMergeOptions(overwriteExistingRecords = false),
                        bumpType = bumpType,
                        operationNote = "Safe JSON merge (${bumpType.name.lowercase()} bump)"
                    )
                }
            }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f)
                .widthIn(max = 600.dp)
                .testTag("data_protection_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)
                ) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = MagentaPrimary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Backup, Restore & Security",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "SUBHOM ( M R B ) MARKET • Loss-Prevention & RBAC",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_data_protection_btn")) {
                        Icon(Icons.Outlined.Close, contentDescription = "Close")
                    }
                }

                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("tab_backup_restore"),
                        text = { Text("Backup & Restore", maxLines = 1) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("tab_security_access"),
                        text = { Text("Security & Access", maxLines = 1) }
                    )
                }

                if (bannerMessage != null) {
                    Surface(
                        color = if (bannerIsError) ErrorRed.copy(alpha = 0.1f) else SuccessGreen.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, if (bannerIsError) ErrorRed.copy(alpha = 0.4f) else SuccessGreen.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                if (bannerIsError) Icons.Outlined.ErrorOutline else Icons.Outlined.CheckCircleOutline,
                                contentDescription = null,
                                tint = if (bannerIsError) ErrorRed else SuccessGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                bannerMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (isBusy) {
                    LinearProgressIndicator(
                        color = MagentaPrimary,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (selectedTab == 0) {
                    BackupAndRestoreTab(
                        snapshot = snapshot,
                        isBusy = isBusy,
                        onBackupNow = {
                            runBackupAction {
                                manager.createManualBackup("Manual verified backup from app")
                            }
                        },
                        onVerifyLatest = {
                            scope.launch {
                                val summary = withContext(Dispatchers.IO) { manager.verifyAllBackups() }
                                if (summary.totalBackups == 0) {
                                    showNotice("No backups exist yet to verify.", isError = true)
                                } else {
                                    showNotice(
                                        if (summary.allValid) {
                                            "All ${summary.totalBackups} backup(s) verified OK • 0 corrupted."
                                        } else {
                                            "Integrity alert: ${summary.corruptedCount}/${summary.totalBackups} backup(s) failed SHA-256 verification!"
                                        },
                                        isError = !summary.allValid
                                    )
                                }
                            }
                        },
                        onOpenMerge = { showMergeInputDialog = true },
                        onVerifyVersion = { entry ->
                            scope.launch {
                                val report = withContext(Dispatchers.IO) { manager.verifyBackupEntry(entry) }
                                showNotice("${entry.version}: ${report.message}", isError = !report.valid)
                            }
                        },
                        onRestoreVersion = { entry ->
                            runBackupAction { manager.restoreBackup(entry.version) }
                        }
                    )
                } else {
                    SecurityAndConsentTab(
                        signedInEmail = firebaseUser?.email,
                        signedInUid = firebaseUser?.uid,
                        remoteSessions = remoteSessions,
                        auditLogs = auditLogs,
                        onApproveSession = { sessionId ->
                            scope.launch {
                                cloudRepo.grantRemoteSessionConsent(sessionId)
                                    .onSuccess { showNotice("Remote session consent granted.") }
                                    .onFailure { showNotice(it.message ?: "Consent failed.", isError = true) }
                            }
                        },
                        onRevokeSession = { sessionId ->
                            scope.launch {
                                cloudRepo.revokeRemoteSession(sessionId)
                                    .onSuccess { showNotice("Remote session terminated immediately.") }
                                    .onFailure { showNotice(it.message ?: "Revoke failed.", isError = true) }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupAndRestoreTab(
    snapshot: DataProtectionSnapshot,
    isBusy: Boolean,
    onBackupNow: () -> Unit,
    onVerifyLatest: () -> Unit,
    onOpenMerge: () -> Unit,
    onVerifyVersion: (BackupVersionEntry) -> Unit,
    onRestoreVersion: (BackupVersionEntry) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                border = BorderStroke(1.dp, if (snapshot.isHealthy) SuccessGreen.copy(alpha = 0.45f) else ErrorRed.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                if (snapshot.isHealthy) Icons.Outlined.Verified else Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = if (snapshot.isHealthy) SuccessGreen else ErrorRed,
                                modifier = Modifier.size(20.dp)
                            )
                            Text("Automatic Backup Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Surface(
                            color = if (snapshot.isHealthy) SuccessGreen.copy(alpha = 0.14f) else ErrorRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                snapshot.statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (snapshot.isHealthy) SuccessGreen else ErrorRed,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    InfoRow("Current File Version", snapshot.currentVersion)
                    InfoRow("Protected File", "${snapshot.currentFilePath} (${snapshot.currentRecordCount} records)")
                    InfoRow("Last Backup Timestamp", snapshot.lastBackupTimestampIso)
                    InfoRow("Latest Backup", snapshot.latestBackup?.relativeBackupPath ?: "None yet")
                    InfoRow("Merge Safety", "overwriteExistingRecords: false")
                    InfoRow("Folder Layout", "Current/ • Backups/ • History/")
                    Text(
                        snapshot.lastMergeStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onBackupNow,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("backup_now_btn")
                ) {
                    Icon(Icons.Outlined.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Backup", maxLines = 1, color = Color.White)
                }
                OutlinedButton(
                    onClick = onVerifyLatest,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("verify_backup_btn")
                ) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Verify All", maxLines = 1)
                }
            }
        }

        item {
            FilledTonalButton(
                onClick = onOpenMerge,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("safe_merge_import_btn")
            ) {
                Icon(Icons.AutoMirrored.Outlined.MergeType, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Safe Merge / Import JSON (No Overwrite)")
            }
        }

        item {
            Text(
                "Available Backup Versions (${snapshot.availableBackups.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (snapshot.availableBackups.isEmpty()) {
            item {
                Text(
                    "No backups recorded yet. Tap \"Backup\" to create a verified snapshot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else {
            items(snapshot.availableBackups, key = { it.relativeBackupPath }) { entry ->
                Card(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(entry.version, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MagentaPrimary)
                            Text("${entry.recordCount} records", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        Text(entry.backupFilename, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${entry.timestampVersionId} • ${entry.operationType.label}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text("${entry.timestampIso} • SHA-256: ${entry.sha256.take(16)}…", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            OutlinedButton(
                                onClick = { onVerifyVersion(entry) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Verify", maxLines = 1)
                            }
                            Button(
                                onClick = { onRestoreVersion(entry) },
                                enabled = !isBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("restore_backup_${entry.version}")
                            ) {
                                Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restore", maxLines = 1, color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Update History (${snapshot.updateHistory.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        items(snapshot.updateHistory.take(20), key = { it.id }) { log ->
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("${log.version} • ${log.operationType.label}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            log.status,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (log.status == "SUCCESS") SuccessGreen else ErrorRed,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(log.timestampIso, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SecurityAndConsentTab(
    signedInEmail: String?,
    signedInUid: String?,
    remoteSessions: List<FirestoreRemoteSession>,
    auditLogs: List<FirestoreSecurityAuditLog>,
    onApproveSession: (String) -> Unit,
    onRevokeSession: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Access Control & Role Enforcement", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    InfoRow("Account", signedInEmail ?: "Not signed in with Google")
                    InfoRow("Session Protection", "Backend-verified RBAC & instant revocation")
                    InfoRow("Client Role Claims", "Ignored (server enforces permissions)")
                    InfoRow("Remote Control Policy", "Explicit user consent required")
                }
            }
        }

        item {
            Text("Remote Access Consent & Active Sessions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }

        if (signedInUid.isNullOrBlank()) {
            item {
                Text(
                    "Sign in with Google via Cloud Sync to monitor or revoke remote sessions and inspect cloud security audit logs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else if (remoteSessions.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = SuccessGreen)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "No active or pending remote sessions. No controller can access your account without your explicit approval.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        } else {
            items(remoteSessions, key = { it.id }) { session ->
                Card(
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (session.status == "active") WarningAmber else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(session.controllerLabel.ifBlank { "Controller" }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            Text(session.status.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (session.status == "active") WarningAmber else TextSecondary)
                        }
                        Text("Purpose: ${session.purpose}", style = MaterialTheme.typography.bodySmall)
                        Text("Allowed Actions: ${session.allowedActions.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        if (session.status == "pending_consent" || session.status == "active") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                if (session.status == "pending_consent") {
                                    Button(
                                        onClick = { onApproveSession(session.id) },
                                        colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    ) {
                                        Text("Approve", color = Color.White, maxLines = 1)
                                    }
                                }
                                Button(
                                    onClick = { onRevokeSession(session.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Text("Terminate Now", color = Color.White, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Permission Transparency (Google Play)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Card(shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("• Photos/Media: Zero-permission Android Photo Picker & SAF (no broad media/storage permissions).", style = MaterialTheme.typography.bodySmall)
                    Text("• Camera & Microphone: Requested strictly when you tap camera upload, voice search, or owner verification.", style = MaterialTheme.typography.bodySmall)
                    Text("• Location & Notifications: Optional runtime permissions for delivery address fill & order alerts.", style = MaterialTheme.typography.bodySmall)
                    Text("• Remote Control: Zero hidden, silent, or background device control. Explicit consent & one-tap stop always enforced.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Text("Immutable Security Audit Logs (${auditLogs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }

        if (auditLogs.isEmpty()) {
            item {
                Text(
                    "No cloud security events logged for this account yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else {
            items(auditLogs, key = { it.id }) { log ->
                Card(
                    shape = RoundedCornerShape(8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(log.action, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text(log.outcome.uppercase(), style = MaterialTheme.typography.labelSmall, color = MagentaPrimary)
                        }
                        Text(log.details, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SafeMergeInputDialog(
    onDismiss: () -> Unit,
    onImportFile: () -> Unit,
    onMergeJson: (String, VersionBumpType) -> Unit
) {
    var selectedBump by remember { mutableStateOf(VersionBumpType.PATCH) }
    var jsonText by remember {
        mutableStateOf(
            """
            {
              "records": [
                { "id": "rec_001", "name": "Sample Record", "note": "Safe non-destructive merge" }
              ]
            }
            """.trimIndent()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Safe Merge / Import JSON") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "New records are safely added with overwriteExistingRecords = false. Existing records are never overwritten or deleted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Text("Version Bump", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    VersionBumpType.entries.forEach { bump ->
                        FilterChip(
                            selected = selectedBump == bump,
                            onClick = { selectedBump = bump },
                            label = { Text(bump.name.lowercase().replaceFirstChar { it.uppercase() }, maxLines = 1) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    label = { Text("JSON Payload") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("safe_merge_json_input")
                )
                OutlinedButton(
                    onClick = onImportFile,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pick JSON File")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onMergeJson(jsonText, selectedBump) },
                colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                modifier = Modifier.heightIn(min = 48.dp).testTag("confirm_safe_merge_btn")
            ) {
                Text("Backup & Merge", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Spacer(Modifier.width(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
