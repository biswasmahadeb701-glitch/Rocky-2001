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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.WebsiteFormFieldEntity
import com.example.ui.theme.*
import com.example.website.WebsiteControlViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun WebsiteContentAndFormsTab(
    viewModel: WebsiteControlViewModel,
    isBn: Boolean,
    canEditContent: Boolean,
    canManageOrders: Boolean,
    canManageBackups: Boolean,
    onOpenProductListing: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val features by viewModel.featureFlags.collectAsStateWithLifecycle()
    val formFields by viewModel.formFields.collectAsStateWithLifecycle()
    val backups by viewModel.backups.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()

    var heroTitle by remember(settings.websiteHeroTitle) { mutableStateOf(settings.websiteHeroTitle) }
    var heroSubtitle by remember(settings.websiteHeroSubtitle) { mutableStateOf(settings.websiteHeroSubtitle) }
    var heroBannerUrl by remember(settings.websiteHeroBannerUrl) { mutableStateOf(settings.websiteHeroBannerUrl) }
    var pricingNote by remember(settings.websitePricingAnnouncement) { mutableStateOf(settings.websitePricingAnnouncement) }
    var aboutText by remember(settings.websiteAboutText) { mutableStateOf(settings.websiteAboutText) }
    var footerText by remember(settings.websiteFooterText) { mutableStateOf(settings.websiteFooterText) }
    var maintMessage by remember(settings.websiteMaintenanceMessage) { mutableStateOf(settings.websiteMaintenanceMessage) }
    var backupLabel by remember { mutableStateOf("") }
    var showAddFieldDialog by remember { mutableStateOf(false) }

    val timeFmt = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }

    if (showAddFieldDialog) {
        AddFormFieldDialog(
            onDismiss = { showAddFieldDialog = false },
            onSave = { form, label, type, placeholder, required ->
                viewModel.saveFormField(0L, form, label, type, placeholder, required)
                showAddFieldDialog = false
            }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Website Content & Banner Editor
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
                        Text(
                            if (isBn) "ওয়েবসাইট কনটেন্ট ও ব্যানার" else "Website Content & Banners",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = onOpenProductListing) {
                            Text("Products")
                        }
                    }
                    Text(
                        "All text is validated to block unsafe HTML/scripts and syncs cleanly to your HTTPS Website API.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = heroTitle,
                        onValueChange = { heroTitle = it },
                        label = { Text("Hero Headline") },
                        enabled = canEditContent,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = heroSubtitle,
                        onValueChange = { heroSubtitle = it },
                        label = { Text("Hero Subtitle / Offer Tagline") },
                        enabled = canEditContent,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = heroBannerUrl,
                        onValueChange = { heroBannerUrl = it },
                        label = { Text("Banner Image URL (https:// only)") },
                        enabled = canEditContent,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pricingNote,
                        onValueChange = { pricingNote = it },
                        label = { Text("Pricing & Offers Announcement") },
                        enabled = canEditContent,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = aboutText,
                        onValueChange = { aboutText = it },
                        label = { Text("Business / About Info") },
                        enabled = canEditContent,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = footerText,
                        onValueChange = { footerText = it },
                        label = { Text("Footer / Contact Notice") },
                        enabled = canEditContent,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.saveWebsiteContent(heroTitle, heroSubtitle, heroBannerUrl, pricingNote, aboutText, footerText)
                        },
                        enabled = canEditContent,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("web_save_content_btn")
                    ) {
                        Icon(Icons.Outlined.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save & Push Live Content")
                    }
                }
            }
        }

        // Website Feature Flags
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (isBn) "ফিচার চালু / বন্ধ করুন" else "Website Feature Toggles",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    features.forEach { flag ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(flag.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(flag.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = flag.enabled,
                                enabled = canEditContent,
                                onCheckedChange = { viewModel.toggleFeatureFlag(flag.key, it) }
                            )
                        }
                    }
                }
            }
        }

        // Customer Order Quick Controls
        if (orders.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Customer Order Controls (${orders.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        orders.take(5).forEach { ord ->
                            Surface(
                                color = MaterialTheme.colorScheme.background,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${ord.orderNumber} • ₹${ord.totalAmountInr.toInt()}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                        Text("${ord.orderStatus} (${ord.paymentMethod})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    if (canManageOrders && ord.orderStatus != "Delivered") {
                                        val nextStatus = when (ord.orderStatus) {
                                            "Confirmed" -> "Packed"
                                            "Packed" -> "Shipped"
                                            "Shipped" -> "Out for Delivery"
                                            else -> "Delivered"
                                        }
                                        TextButton(onClick = { viewModel.updateOrderStatus(ord, nextStatus) }) {
                                            Text("Mark $nextStatus")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Website Form Fields Builder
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
                        Text("Website Form Fields (${formFields.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        FilledTonalButton(
                            onClick = { showAddFieldDialog = true },
                            enabled = canEditContent,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Field")
                        }
                    }
                    formFields.forEach { field ->
                        FormFieldRow(
                            field = field,
                            enabled = canEditContent,
                            onToggle = { viewModel.toggleFormFieldEnabled(field, it) },
                            onDelete = { viewModel.deleteFormField(field) }
                        )
                    }
                }
            }
        }

        // Maintenance Message, Cache Clear & Website Backups
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Maintenance, Cache & Backups", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = maintMessage,
                        onValueChange = { maintMessage = it },
                        label = { Text("Maintenance Banner Message") },
                        enabled = canManageBackups,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { viewModel.toggleMaintenanceMode(!settings.websiteMaintenanceMode, maintMessage) },
                            enabled = canManageBackups,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (settings.websiteMaintenanceMode) "Turn Maint. OFF" else "Turn Maint. ON")
                        }
                        OutlinedButton(
                            onClick = { viewModel.clearWebsiteCache() },
                            enabled = canManageBackups && !isSyncing,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("web_clear_cache_btn")
                        ) {
                            Icon(Icons.Outlined.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear Cache")
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = backupLabel,
                            onValueChange = { backupLabel = it },
                            label = { Text("Snapshot Label") },
                            placeholder = { Text("Pre-sale backup") },
                            enabled = canManageBackups,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                viewModel.createBackupSnapshot(backupLabel)
                                backupLabel = ""
                            },
                            enabled = canManageBackups && !isSyncing,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("web_create_backup_btn")
                        ) {
                            Text("Backup")
                        }
                    }
                }
            }
        }

        items(backups, key = { it.id }) { bkp ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(bkp.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${bkp.sizeBytes} B", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${bkp.includedSections} • SHA:${bkp.checksumSha256}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${bkp.backupType} • ${timeFmt.format(Date(bkp.createdAtMillis))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (canManageBackups) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { viewModel.restoreBackup(bkp) }) { Text("Restore") }
                            TextButton(onClick = { viewModel.deleteBackup(bkp) }) { Text("Delete", color = ErrorRed) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormFieldRow(
    field: WebsiteFormFieldEntity,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("${field.formName} • ${field.fieldLabel}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Text("${field.fieldType}${if (field.isRequired) " • Required" else " • Optional"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = field.isEnabled, enabled = enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete, enabled = enabled) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete field", tint = ErrorRed)
            }
        }
    }
}

@Composable
private fun AddFormFieldDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Boolean) -> Unit
) {
    var formName by remember { mutableStateOf("Contact") }
    var label by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("TEXT") }
    var placeholder by remember { mutableStateOf("") }
    var required by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Website Form Field") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = formName, onValueChange = { formName = it }, label = { Text("Form Name (Contact, Support...)") }, singleLine = true)
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Field Label") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("TEXT", "PHONE", "EMAIL", "NUMBER").forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                    }
                }
                OutlinedTextField(value = placeholder, onValueChange = { placeholder = it }, label = { Text("Placeholder Hint") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Required field")
                    Switch(checked = required, onCheckedChange = { required = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(formName, label, type, placeholder, required) }) { Text("Save Field") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
