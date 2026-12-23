package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.ConfigCheckpointEntity
import com.example.data.local.SystemHealthLogEntity
import com.example.system.SystemVerificationReport
import com.example.ui.theme.*
import com.example.util.HealthSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun SelfHealingDashboardTab(
    healthSnapshot: HealthSnapshot,
    autoHealEnabled: Boolean,
    verificationReport: SystemVerificationReport?,
    logs: List<SystemHealthLogEntity>,
    diagnosingLogId: Long?,
    onToggleAutoHeal: (Boolean) -> Unit,
    onRunVerification: () -> Unit,
    onDiagnoseLogWithAi: (SystemHealthLogEntity) -> Unit,
    onCheckAppUpdate: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf("ALL") }
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm:ss", Locale.getDefault()) }

    val filteredLogs = remember(logs, selectedFilter) {
        when (selectedFilter) {
            "CRITICAL" -> logs.filter { it.severity == "CRITICAL" || it.severity == "WARNING" }
            "REPAIRED" -> logs.filter { it.rolledBack || it.repairAction.contains("repair", true) || it.repairAction.contains("rolled", true) }
            else -> logs
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // System Health Hero Card
        item {
            val statusColor = if (healthSnapshot.isHealthy) SuccessGreen else ErrorRed
            val statusBg = if (healthSnapshot.isHealthy) SuccessContainer else Color(0xFFFEE2E2)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = statusColor)
                            Text("Autonomous Health & Recovery", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Surface(color = statusBg, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = if (healthSnapshot.isHealthy) "HEALTHY" else "ALERT",
                                color = statusColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(healthSnapshot.lastStatusMessage, style = MaterialTheme.typography.bodySmall)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        TelemetryStatBox(
                            label = "Auto-Repairs",
                            value = "${healthSnapshot.recoveredCount}",
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatBox(
                            label = "Alerts",
                            value = "${healthSnapshot.criticalAlertsCount}",
                            modifier = Modifier.weight(1f)
                        )
                        TelemetryStatBox(
                            label = "JVM Heap",
                            value = "${healthSnapshot.usedMemoryMb}/${healthSnapshot.maxMemoryMb}MB",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Continuous Background Watchdog", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Monitors storage, ledger, pricing, config & dependencies every 45s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = autoHealEnabled, onCheckedChange = onToggleAutoHeal)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onRunVerification,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("admin_run_verify_btn")
                        ) {
                            Icon(Icons.Outlined.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Verify & Auto-Fix")
                        }
                        OutlinedButton(
                            onClick = onCheckAppUpdate,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Check APK Update")
                        }
                    }
                }
            }
        }

        // Automated Verification Suite Breakdown
        if (verificationReport != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Automated Verification Suite (${verificationReport.checks.count { it.passed }}/${verificationReport.checks.size} Passed)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        verificationReport.checks.forEach { chk ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = if (chk.passed) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                    contentDescription = if (chk.passed) "Passed" else "Failed",
                                    tint = if (chk.passed) SuccessGreen else ErrorRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${chk.name} (${chk.category})", style = MaterialTheme.typography.labelLarge)
                                    Text(chk.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Filter Chips for Audit Log
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL" to "All Events (${logs.size})", "CRITICAL" to "Warnings/Alerts", "REPAIRED" to "Auto-Repaired").forEach { (key, label) ->
                    FilterChip(
                        selected = selectedFilter == key,
                        onClick = { selectedFilter = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "No error or repair events match this filter yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filteredLogs, key = { it.id }) { log ->
                val sevColor = when (log.severity) {
                    "CRITICAL" -> ErrorRed
                    "WARNING" -> WarningAmber
                    else -> SuccessGreen
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(color = sevColor.copy(alpha = 0.14f), shape = RoundedCornerShape(5.dp)) {
                                Text(
                                    "${log.severity} • ${log.category}",
                                    color = sevColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                timeFmt.format(Date(log.createdAtMillis)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(log.issue, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Root cause: ${log.rootCause}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Action: ${log.repairAction} [${log.verificationStatus}]", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)

                        if (!log.aiDiagnosis.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Gemini Root-Cause Report:\n${log.aiDiagnosis}",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onDiagnoseLogWithAi(log) },
                                enabled = diagnosingLogId != log.id,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                if (diagnosingLogId == log.id) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Analyzing with Gemini...")
                                } else {
                                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Diagnose with Gemini AI")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CheckpointsRollbackTab(
    checkpoints: List<ConfigCheckpointEntity>,
    onRestoreCheckpoint: (ConfigCheckpointEntity) -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Configuration Checkpoints & Instant Rollback", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Every verified runtime update creates a restore checkpoint. If any update produces an unexpected issue, restore any previous verified snapshot in one tap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(checkpoints, key = { it.id }) { cp ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, if (cp.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("v${cp.versionNumber} • ${cp.summary}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            if (cp.isActive) {
                                Surface(color = SuccessContainer, shape = RoundedCornerShape(4.dp)) {
                                    Text(
                                        "ACTIVE",
                                        color = SuccessGreen,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text("Command: ${cp.commandText}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(timeFmt.format(Date(cp.createdAtMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!cp.isActive) {
                        OutlinedButton(
                            onClick = { onRestoreCheckpoint(cp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restore")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
