package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import com.example.website.AdminRole
import com.example.website.TotpManager
import com.example.website.WebsiteControlViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class WorkflowPreset(val file: String, val title: String, val defaultTarget: String, val desc: String)

private val PRESET_WORKFLOWS = listOf(
    WorkflowPreset("build-apk.yml", "Build & Test Android APK", "main", "Runs unit tests, verifies APK integrity & SHA-256"),
    WorkflowPreset("deploy.yml", "Google Play Release AAB", "internal", "Builds signed App Bundle and uploads to chosen track"),
    WorkflowPreset("expiry-monitor.yml", "Domain & SSL Cron Check", "main", "Inspects live TLS certificate expiry across 30/15/7/3/1d")
)

@Composable
internal fun WebsiteDeployTab(
    viewModel: WebsiteControlViewModel,
    canTriggerDeploy: Boolean
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val deployments by viewModel.deployments.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    var pendingWorkflow by remember { mutableStateOf<WorkflowPreset?>(null) }
    var targetBranchOrTrack by remember { mutableStateOf("internal") }

    pendingWorkflow?.let { wf ->
        AlertDialog(
            onDismissRequest = { pendingWorkflow = null },
            title = { Text("Approve Deployment Workflow") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Pre-flight checklist before dispatching ${wf.file} on ${settings.githubRepoOwner}/${settings.githubRepoName}:", style = MaterialTheme.typography.bodySmall)
                    Text("• RBAC permission verified\n• Automated tests run in CI before release\n• Release keys remain in GitHub Secrets", style = MaterialTheme.typography.labelSmall)
                    if (wf.file == "deploy.yml") {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("internal", "alpha", "beta", "production").forEach { tr ->
                                FilterChip(selected = targetBranchOrTrack == tr, onClick = { targetBranchOrTrack = tr }, label = { Text(tr) })
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = targetBranchOrTrack,
                            onValueChange = { targetBranchOrTrack = it },
                            label = { Text("Branch / Ref") },
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.triggerGithubDeployment(wf.file, wf.title, targetBranchOrTrack)
                    pendingWorkflow = null
                }) { Text("Approve & Dispatch") }
            },
            dismissButton = { TextButton(onClick = { pendingWorkflow = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("GitHub Actions Deployments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${settings.githubRepoOwner}/${settings.githubRepoName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(
                            onClick = { viewModel.refreshGithubRuns() },
                            enabled = !isSyncing,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("web_sync_runs_btn")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync Runs")
                        }
                    }

                    if (settings.encryptedGithubToken.isBlank()) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Connect an encrypted GitHub Actions token (actions:write) inside the Security tab to trigger workflows remotely.",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    PRESET_WORKFLOWS.forEach { wf ->
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(wf.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(wf.desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(wf.file, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Button(
                                    onClick = {
                                        targetBranchOrTrack = wf.defaultTarget
                                        pendingWorkflow = wf
                                    },
                                    enabled = canTriggerDeploy && !isSyncing,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Run")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Deployment History (${deployments.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (deployments.isEmpty()) {
            item {
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No deployment runs recorded yet. Tap Sync Runs or dispatch an approved workflow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(deployments, key = { it.id }) { dep ->
                val color = when (dep.status) {
                    "SUCCESS", "DISPATCHED" -> SuccessGreen
                    "FAILED" -> ErrorRed
                    else -> WarningAmber
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(dep.workflowTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                Text(dep.status, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                        Text("${dep.targetBranchOrTrack} • by ${dep.triggeredBy}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(dep.summary, style = MaterialTheme.typography.bodySmall)
                        Text(timeFmt.format(Date(dep.createdAtMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WebsiteSecurityTab(
    viewModel: WebsiteControlViewModel,
    canManageSecurity: Boolean
) {
    val clipboard = LocalClipboardManager.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pendingSecret by viewModel.pendingTotpSetupSecret.collectAsStateWithLifecycle()
    val users by viewModel.adminUsers.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()

    var apiBaseUrl by remember(settings.websiteApiBaseUrl) { mutableStateOf(settings.websiteApiBaseUrl) }
    var newApiToken by remember { mutableStateOf("") }
    var ghOwner by remember(settings.githubRepoOwner) { mutableStateOf(settings.githubRepoOwner) }
    var ghRepo by remember(settings.githubRepoName) { mutableStateOf(settings.githubRepoName) }
    var newGhToken by remember { mutableStateOf("") }
    var totpVerifyInput by remember { mutableStateOf("") }
    var showAddUserDialog by remember { mutableStateOf(false) }

    if (showAddUserDialog) {
        AddAdminUserDialog(
            onDismiss = { showAddUserDialog = false },
            onSave = { name, email, role, pin ->
                viewModel.saveAdminUser(name, email, role, pin)
                showAddUserDialog = false
            }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Two-Factor Authentication (RFC 6238 TOTP)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Two-Factor Authentication (2FA)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Surface(
                            color = if (settings.adminTwoFactorEnabled) SuccessContainer else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                if (settings.adminTwoFactorEnabled) "ENABLED" else "OFF",
                                color = if (settings.adminTwoFactorEnabled) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (!settings.adminTwoFactorEnabled && pendingSecret.isBlank()) {
                        Button(
                            onClick = { viewModel.generateTwoFactorSecret() },
                            enabled = canManageSecurity,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Setup Authenticator App (TOTP)") }
                    } else if (pendingSecret.isNotBlank()) {
                        val otpUri = TotpManager.buildOtpAuthUri(settings.userEmail, "SubhomControl", pendingSecret)
                        Text("Add this key to Google Authenticator / Authy:", style = MaterialTheme.typography.bodySmall)
                        Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                                Text(pendingSecret, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(otpUri))
                                    viewModel.emitToast("Copied authenticator setup URI")
                                }) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy 2FA secret URI")
                                }
                            }
                        }
                        OutlinedTextField(
                            value = totpVerifyInput,
                            onValueChange = { totpVerifyInput = it.filter { c -> c.isDigit() }.take(6) },
                            label = { Text("Enter 6-digit code to activate") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                if (viewModel.enableTwoFactorWithVerification(totpVerifyInput)) totpVerifyInput = ""
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Verify & Enable 2FA") }
                    } else {
                        OutlinedButton(
                            onClick = { viewModel.disableTwoFactor() },
                            enabled = canManageSecurity,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Disable 2FA", color = ErrorRed) }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Text("Session Auto-Logout Timeout", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 15, 30, 60).forEach { min ->
                            FilterChip(
                                selected = settings.sessionTimeoutMinutes == min,
                                onClick = { viewModel.updateSessionTimeout(min) },
                                enabled = canManageSecurity,
                                label = { Text("${min}m") }
                            )
                        }
                    }
                }
            }
        }

        // Centralized HTTPS API & GitHub Actions Secrets (AndroidKeyStore AES-GCM Encrypted)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Secure HTTPS API & GitHub Credentials", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Tokens are encrypted at rest with Android Keystore (AES-256-GCM) and never logged.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = apiBaseUrl,
                        onValueChange = { apiBaseUrl = it },
                        label = { Text("Website Admin API URL (https://...)") },
                        enabled = canManageSecurity,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newApiToken,
                        onValueChange = { newApiToken = it },
                        label = { Text(if (settings.encryptedApiToken.isNotBlank()) "Replace API Bearer Token" else "API Bearer Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        enabled = canManageSecurity,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = ghOwner, onValueChange = { ghOwner = it }, label = { Text("GitHub Owner") }, enabled = canManageSecurity, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = ghRepo, onValueChange = { ghRepo = it }, label = { Text("Repo Name") }, enabled = canManageSecurity, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = newGhToken,
                        onValueChange = { newGhToken = it },
                        label = { Text(if (settings.encryptedGithubToken.isNotBlank()) "Replace GitHub Actions PAT" else "GitHub Actions PAT") },
                        visualTransformation = PasswordVisualTransformation(),
                        enabled = canManageSecurity,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.saveApiAndGithubConfig(apiBaseUrl, newApiToken, ghOwner, ghRepo, newGhToken)
                            newApiToken = ""
                            newGhToken = ""
                        },
                        enabled = canManageSecurity,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text("Save Encrypted Credentials") }
                }
            }
        }

        // RBAC Admin Users
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Role-Based Access Control (${users.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (canManageSecurity) {
                            FilledTonalButton(onClick = { showAddUserDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Add User")
                            }
                        }
                    }
                    users.forEach { usr ->
                        Surface(color = MaterialTheme.colorScheme.background, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${usr.displayName} (${usr.role})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                    Text(usr.email, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = usr.isActive, enabled = canManageSecurity, onCheckedChange = { viewModel.toggleAdminUserActive(usr, it) })
                            }
                        }
                    }
                }
            }
        }

        // Security Audit Log Summary
        item {
            Text("Security & Activity Audit Log (${auditLogs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        items(auditLogs.take(10), key = { it.id }) { log ->
            Surface(color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${log.severity} • ${log.category} • ${log.source}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (log.severity == "WARNING" || log.severity == "CRITICAL") WarningAmber else MaterialTheme.colorScheme.primary)
                    Text(log.issue, style = MaterialTheme.typography.bodySmall)
                    Text(log.repairAction, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AddAdminUserDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, AdminRole, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(AdminRole.CONTENT_EDITOR) }
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add RBAC Admin User") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true)
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    AdminRole.entries.forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.badgeLabel) })
                    }
                }
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8) },
                    label = { Text("4–8 Digit Login PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(name, email, role, pin) }) { Text("Save User") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
