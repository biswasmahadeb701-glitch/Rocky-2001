package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import com.example.website.ExpiryAlertEngine
import com.example.website.WebsiteControlViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun WebsiteDashboardTab(
    viewModel: WebsiteControlViewModel,
    isBn: Boolean,
    canToggleMaintenance: Boolean,
    onNavigateTab: (Int) -> Unit,
    onOpenProductListing: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenWebsitePreview: (String) -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val health by viewModel.healthStatus.collectAsStateWithLifecycle()
    val isChecking by viewModel.isCheckingHealth.collectAsStateWithLifecycle()
    val evaluations by viewModel.expiryEvaluations.collectAsStateWithLifecycle()
    val alerts by viewModel.expiryAlerts.collectAsStateWithLifecycle()
    val backups by viewModel.backups.collectAsStateWithLifecycle()
    val deployments by viewModel.deployments.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()

    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    val domainEval = evaluations.firstOrNull { it.infra.recordType == "DOMAIN" }
    val hostingEval = evaluations.firstOrNull { it.infra.recordType == "HOSTING" }
    val sslEval = evaluations.firstOrNull { it.infra.recordType == "SSL" }
    val upcomingAlerts = evaluations.filter { it.daysRemaining != null && it.daysRemaining <= 30 }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Website Operational Status Hero Card
        item {
            val isOnline = health?.reachable == true
            val accentColor = when {
                settings.websiteMaintenanceMode -> WarningAmber
                health == null -> MaterialTheme.colorScheme.primary
                isOnline -> SuccessGreen
                else -> ErrorRed
            }
            val badgeLabel = when {
                settings.websiteMaintenanceMode -> "MAINTENANCE"
                health == null -> "CHECKING"
                isOnline -> "ONLINE"
                else -> "CHECK URL"
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "ওয়েবসাইট স্ট্যাটাস ও মনিটরিং" else "Live Website Operations",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = settings.businessWebsite,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(color = accentColor.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                            Text(
                                badgeLabel,
                                color = accentColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = when {
                            isChecking -> "Running HTTPS health probe..."
                            health != null -> health!!.message
                            else -> "Tap Ping to check live response time and HTTP status."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { viewModel.checkWebsiteHealthNow() },
                            enabled = !isChecking,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("web_ping_now_btn")
                        ) {
                            Icon(Icons.Outlined.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isChecking) "Checking..." else "Ping Live")
                        }
                        Button(
                            onClick = { onOpenWebsitePreview("https://${settings.businessWebsite}") },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("web_open_live_btn")
                        ) {
                            Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Site")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (isBn) "মেইনটেন্যান্স মোড" else "Maintenance Mode",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (canToggleMaintenance) "Pause live storefront updates safely"
                                else "Super Admin role required",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.websiteMaintenanceMode,
                            enabled = canToggleMaintenance,
                            onCheckedChange = { next ->
                                viewModel.toggleMaintenanceMode(next, settings.websiteMaintenanceMessage)
                            },
                            modifier = Modifier.testTag("web_maintenance_switch")
                        )
                    }

                    Surface(
                        color = if (settings.websiteApiBaseUrl.isBlank()) MaterialTheme.colorScheme.surfaceVariant else SuccessContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                if (settings.websiteApiBaseUrl.isBlank()) Icons.Outlined.CloudOff else Icons.Outlined.CloudDone,
                                contentDescription = null,
                                tint = if (settings.websiteApiBaseUrl.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else SuccessGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (settings.websiteApiBaseUrl.isBlank()) {
                                    "Local Sync Mode • Connect your HTTPS Backend API in Security to push updates directly to the live server."
                                } else {
                                    "Connected HTTPS API: ${settings.websiteApiBaseUrl}"
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        // Domain, Hosting & SSL Expiry Countdowns Row
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                InfraCountdownCard(
                    title = "Domain",
                    icon = Icons.Outlined.Dns,
                    daysRemaining = domainEval?.daysRemaining,
                    expiryIso = domainEval?.infra?.expiryDateIso.orEmpty(),
                    onClick = { onNavigateTab(2) },
                    modifier = Modifier.weight(1f)
                )
                InfraCountdownCard(
                    title = "Hosting",
                    icon = Icons.Outlined.CloudQueue,
                    daysRemaining = hostingEval?.daysRemaining,
                    expiryIso = hostingEval?.infra?.expiryDateIso.orEmpty(),
                    onClick = { onNavigateTab(2) },
                    modifier = Modifier.weight(1f)
                )
                InfraCountdownCard(
                    title = "SSL Cert",
                    icon = Icons.Outlined.Https,
                    daysRemaining = sslEval?.daysRemaining,
                    expiryIso = sslEval?.infra?.expiryDateIso.orEmpty(),
                    onClick = { onNavigateTab(2) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Upcoming Renewal Alerts
        if (upcomingAlerts.isNotEmpty() || alerts.any { !it.acknowledged }) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, WarningAmber),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = WarningAmber)
                                Text(
                                    if (isBn) "আসন্ন রিনিউয়াল সতর্কতা" else "Upcoming Renewal Alerts",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            TextButton(onClick = { onNavigateTab(2) }) { Text("Manage") }
                        }
                        upcomingAlerts.take(3).forEach { ev ->
                            Text(
                                "• ${ev.infra.recordType}: ${ev.infra.serviceName} — ${ExpiryAlertEngine.formatCountdownLabel(ev.daysRemaining)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if ((ev.daysRemaining ?: 99) <= 3) ErrorRed else WarningAmber
                            )
                        }
                    }
                }
            }
        }

        // Quick Stats Row
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                DashboardMetricTile("Products", "${products.size}", Icons.Outlined.Inventory2, Modifier.weight(1f))
                DashboardMetricTile("Orders", "${orders.size}", Icons.AutoMirrored.Outlined.ReceiptLong, Modifier.weight(1f))
                DashboardMetricTile("Backups", "${backups.size}", Icons.Outlined.Backup, Modifier.weight(1f))
            }
        }

        // Quick Management Shortcuts Grid
        item {
            Text(
                if (isBn) "দ্রুত কন্ট্রোল শর্টকাট" else "Website Management Shortcuts",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ShortcutTile("Content & Banners", Icons.AutoMirrored.Outlined.Article, { onNavigateTab(1) }, Modifier.weight(1f))
                    ShortcutTile("Products Studio", Icons.Outlined.Storefront, onOpenProductListing, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ShortcutTile("Customer Orders", Icons.Outlined.ShoppingBag, onOpenOrders, Modifier.weight(1f))
                    ShortcutTile("Domain & Voice", Icons.Outlined.RecordVoiceOver, { onNavigateTab(2) }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ShortcutTile("Deploy / Actions", Icons.Outlined.RocketLaunch, { onNavigateTab(3) }, Modifier.weight(1f))
                    ShortcutTile("2FA & RBAC", Icons.Outlined.AdminPanelSettings, { onNavigateTab(4) }, Modifier.weight(1f))
                }
            }
        }

        // Backup, Cache & Latest Deployment Snapshot
        item {
            val latestBackup = backups.firstOrNull()
            val latestDeploy = deployments.firstOrNull()
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Backup & Deployment Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Latest Backup: " + (latestBackup?.let { "${it.label} (${timeFmt.format(Date(it.createdAtMillis))})" } ?: "No snapshot yet"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Last Cache Clear: " + if (settings.lastCacheClearedMillis > 0L) timeFmt.format(Date(settings.lastCacheClearedMillis)) else "Never",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Latest Deployment: " + (latestDeploy?.let { "${it.workflowTitle} [${it.status}]" } ?: "No workflow run logged"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Recent Administrative Activity
        item {
            Text("Recent Administrative Activities", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        items(auditLogs.take(5), key = { it.id }) { log ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("${log.category} • ${log.source}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(timeFmt.format(Date(log.createdAtMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(log.issue, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Text(log.rootCause, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun InfraCountdownCard(
    title: String,
    icon: ImageVector,
    daysRemaining: Int?,
    expiryIso: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val color: Color = when {
        daysRemaining == null -> MaterialTheme.colorScheme.onSurfaceVariant
        daysRemaining <= 3 -> ErrorRed
        daysRemaining <= 15 -> WarningAmber
        else -> SuccessGreen
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = title, tint = color, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                text = when {
                    daysRemaining == null -> "Set date"
                    daysRemaining <= 0 -> "EXPIRED"
                    else -> "${daysRemaining}d"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Text(
                text = expiryIso.ifBlank { "Tap to edit" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DashboardMetricTile(label: String, value: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(10.dp)
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Column {
                Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ShortcutTile(label: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
