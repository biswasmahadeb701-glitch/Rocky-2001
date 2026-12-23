package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.WebsiteInfraEntity
import com.example.ui.theme.*
import com.example.website.ExpiryAlertEngine
import com.example.website.VoiceAlertNotifier
import com.example.website.WebsiteControlViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WebsiteDomainAndAlertsTab(
    viewModel: WebsiteControlViewModel,
    isBn: Boolean,
    canManageInfra: Boolean
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val evaluations by viewModel.expiryEvaluations.collectAsStateWithLifecycle()
    val alerts by viewModel.expiryAlerts.collectAsStateWithLifecycle()

    var editingInfra by remember { mutableStateOf<WebsiteInfraEntity?>(null) }
    var showAddInfra by remember { mutableStateOf(false) }

    var voiceEnabled by remember(settings.voiceAlertEnabled) { mutableStateOf(settings.voiceAlertEnabled) }
    var voiceLang by remember(settings.voiceAlertLanguage) { mutableStateOf(settings.voiceAlertLanguage) }
    var alarmSoundEnabled by remember(settings.alarmSoundEnabled) { mutableStateOf(settings.alarmSoundEnabled) }
    var alarmTone by remember(settings.alarmSoundTone) { mutableStateOf(settings.alarmSoundTone) }
    var speechRate by remember(settings.voiceSpeechRate) { mutableFloatStateOf(settings.voiceSpeechRate) }
    var cronEnabled by remember(settings.expiryCronEnabled) { mutableStateOf(settings.expiryCronEnabled) }
    var hasNotifPerm by remember { mutableStateOf(VoiceAlertNotifier.hasNotificationPermission(context)) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        viewModel.emitToast(if (granted) "High-priority alerts enabled" else "Notification permission denied")
    }

    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    if (showAddInfra || editingInfra != null) {
        InfraEditDialog(
            initial = editingInfra,
            onDismiss = { showAddInfra = false; editingInfra = null },
            onSave = { updated ->
                viewModel.saveInfraRecord(updated)
                showAddInfra = false
                editingInfra = null
            }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Notification Permission Banner (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPerm) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = WarningAmber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Expiry Push Alerts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Allow notifications for 30, 15, 7, 3 & 1 day renewal alarms.", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("Allow") }
                    }
                }
            }
        }

        // Domain, Hosting & SSL Management Header
        item {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isBn) "ডোমেইন, হোস্টিং ও SSL ম্যানেজমেন্ট" else "Domain, Hosting & SSL",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Automated daily check at 30, 15, 7, 3 & 1 day intervals",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (canManageInfra) {
                    FilledTonalButton(
                        onClick = { showAddInfra = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("web_add_infra_btn")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }
        }

        // Infra Cards
        items(evaluations, key = { it.infra.id }) { ev ->
            val rec = ev.infra
            val statusColor = when (ev.urgencyLevel) {
                "EXPIRED", "CRITICAL" -> ErrorRed
                "WARNING" -> WarningAmber
                "INFO" -> MaterialTheme.colorScheme.primary
                else -> if (ev.daysRemaining != null) SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(color = statusColor.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                            Text(
                                "${rec.recordType} • ${rec.renewalStatus}",
                                color = statusColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Text(
                            ExpiryAlertEngine.formatCountdownLabel(ev.daysRemaining),
                            color = statusColor,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(rec.serviceName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("Provider: ${rec.providerName}", style = MaterialTheme.typography.bodySmall)
                    if (rec.planOrAccountInfo.isNotBlank()) {
                        Text("Plan / Account: ${rec.planOrAccountInfo}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Registered: ${rec.registrationDateIso.ifBlank { "Not set" }}  •  Expires: ${rec.expiryDateIso.ifBlank { "Not set" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canManageInfra) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editingInfra = rec }) { Text("Edit Dates & Details") }
                            TextButton(onClick = { viewModel.deleteInfraRecord(rec) }) { Text("Delete", color = ErrorRed) }
                        }
                    }
                }
            }
        }

        // Daily Monitor & Bilingual Voice Alert Settings
        item {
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
                        Text(
                            if (isBn) "ভয়েস অ্যালার্ম ও অটো-চেক (TTS)" else "Voice Alarm & Daily Cron (TTS)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = { viewModel.runExpiryScanNow() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("web_run_expiry_scan_btn")
                        ) {
                            Text("Check Now")
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Background Expiry Job", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Last check: " + if (settings.lastExpiryCheckMillis > 0L) timeFmt.format(Date(settings.lastExpiryCheckMillis)) else "Pending",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = cronEnabled, enabled = canManageInfra, onCheckedChange = { cronEnabled = it })
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Voice Alert (TTS)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Announces remaining days in Bengali or English", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = voiceEnabled, enabled = canManageInfra, onCheckedChange = { voiceEnabled = it })
                    }

                    Text("Voice Alert Language", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = voiceLang == "bn",
                            onClick = { voiceLang = "bn" },
                            label = { Text("বাংলা (Bengali)") },
                            modifier = Modifier.testTag("voice_lang_bn")
                        )
                        FilterChip(
                            selected = voiceLang == "en",
                            onClick = { voiceLang = "en" },
                            label = { Text("English") },
                            modifier = Modifier.testTag("voice_lang_en")
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (voiceLang == "en") ExpiryAlertEngine.sampleEnglishAlert(3)
                            else ExpiryAlertEngine.sampleBengaliAlert(3),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Play Audible Alarm Sound", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = alarmSoundEnabled, enabled = canManageInfra, onCheckedChange = { alarmSoundEnabled = it })
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        listOf("ALARM", "NOTIFICATION", "RINGTONE", "BEEP").forEach { tone ->
                            FilterChip(selected = alarmTone == tone, onClick = { alarmTone = tone }, label = { Text(tone) })
                        }
                    }

                    Column {
                        Text("Voice Speed: ${"%.1f".format(speechRate)}x", style = MaterialTheme.typography.labelMedium)
                        Slider(value = speechRate, onValueChange = { speechRate = it }, valueRange = 0.7f..1.4f, enabled = canManageInfra)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { viewModel.testVoiceAlert(voiceLang, alarmSoundEnabled, alarmTone, speechRate) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("web_test_voice_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Voice")
                        }
                        Button(
                            onClick = { viewModel.saveVoiceSettings(voiceEnabled, voiceLang, alarmSoundEnabled, alarmTone, speechRate, cronEnabled) },
                            enabled = canManageInfra,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("web_save_voice_btn")
                        ) {
                            Text("Save Alerts")
                        }
                    }
                }
            }
        }

        // Deduplicated Expiry Alert History
        item {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Alert History (${alerts.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (alerts.any { !it.acknowledged }) {
                    TextButton(onClick = { viewModel.acknowledgeAllAlerts() }) { Text("Mark All Read") }
                }
            }
        }

        if (alerts.isEmpty()) {
            item {
                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No expiry notifications triggered yet. Add your real Domain, Hosting & SSL expiry dates above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(alerts, key = { it.id }) { alert ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, if (alert.acknowledged) MaterialTheme.colorScheme.outline else WarningAmber),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("${alert.serviceType} • ${alert.thresholdDays}d tier", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = WarningAmber)
                            Text(timeFmt.format(Date(alert.createdAtMillis)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (voiceLang == "en") alert.messageEn else alert.messageBn, style = MaterialTheme.typography.bodySmall)
                        if (!alert.acknowledged) {
                            TextButton(onClick = { viewModel.acknowledgeAlert(alert.id) }) { Text("Acknowledge") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InfraEditDialog(
    initial: WebsiteInfraEntity?,
    onDismiss: () -> Unit,
    onSave: (WebsiteInfraEntity) -> Unit
) {
    var recordType by remember { mutableStateOf(initial?.recordType ?: "DOMAIN") }
    var serviceName by remember { mutableStateOf(initial?.serviceName.orEmpty()) }
    var providerName by remember { mutableStateOf(initial?.providerName.orEmpty()) }
    var planInfo by remember { mutableStateOf(initial?.planOrAccountInfo.orEmpty()) }
    var regDate by remember { mutableStateOf(initial?.registrationDateIso.orEmpty()) }
    var expDate by remember { mutableStateOf(initial?.expiryDateIso.orEmpty()) }
    var autoRenew by remember { mutableStateOf(initial?.autoRenewEnabled ?: false) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    var pickingRegDate by remember { mutableStateOf(false) }
    var pickingExpDate by remember { mutableStateOf(false) }

    val isoFmt = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    if (pickingRegDate || pickingExpDate) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { pickingRegDate = false; pickingExpDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val formatted = isoFmt.format(Date(ms))
                        if (pickingRegDate) regDate = formatted else expDate = formatted
                    }
                    pickingRegDate = false
                    pickingExpDate = false
                }) { Text("Set Date") }
            },
            dismissButton = {
                TextButton(onClick = { pickingRegDate = false; pickingExpDate = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = state)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Infrastructure Record" else "Edit ${initial.recordType} Record") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("DOMAIN", "HOSTING", "SSL").forEach { t ->
                        FilterChip(selected = recordType == t, onClick = { recordType = t }, label = { Text(t) })
                    }
                }
                OutlinedTextField(value = serviceName, onValueChange = { serviceName = it }, label = { Text("Domain / Service Name") }, singleLine = true)
                OutlinedTextField(value = providerName, onValueChange = { providerName = it }, label = { Text("Registrar / Provider") }, singleLine = true)
                OutlinedTextField(value = planInfo, onValueChange = { planInfo = it }, label = { Text("Plan / Account (non-sensitive)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { pickingRegDate = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(regDate.ifBlank { "Start Date" }, maxLines = 1)
                    }
                    OutlinedButton(onClick = { pickingExpDate = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(expDate.ifBlank { "Expiry Date" }, maxLines = 1)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Auto-Renew Enabled")
                    Switch(checked = autoRenew, onCheckedChange = { autoRenew = it })
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, maxLines = 2)
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    (initial ?: WebsiteInfraEntity(recordType = recordType, serviceName = serviceName, providerName = providerName)).copy(
                        recordType = recordType,
                        serviceName = serviceName,
                        providerName = providerName,
                        planOrAccountInfo = planInfo,
                        registrationDateIso = regDate,
                        expiryDateIso = expDate,
                        autoRenewEnabled = autoRenew,
                        notes = notes
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
