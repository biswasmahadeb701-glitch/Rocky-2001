package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.update.AppUpdateState
import com.example.update.RemoteVersionInfo
import com.example.util.DeviceActions
import java.io.File

@Composable
fun UpdateAvailableBanner(
    state: AppUpdateState,
    onOpenDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val remote = when (state) {
        is AppUpdateState.UpdateAvailable -> state.remote
        is AppUpdateState.ReadyToInstall -> state.remote
        is AppUpdateState.NeedsInstallPermission -> state.remote
        else -> null
    } ?: return

    Surface(
        color = MagentaLightContainer,
        border = BorderStroke(1.dp, MagentaSoftBorder),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable(onClick = onOpenDialog)
            .testTag("update_available_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MagentaPrimary)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "New Update Available • v${remote.versionName} (${remote.versionCode})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MagentaPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    remote.releaseNotes.ifBlank { "Tap to update SUBHOM ( M R B ) MARKET." },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1
                )
            }
            TextButton(onClick = onOpenDialog, modifier = Modifier.testTag("banner_update_now_btn")) {
                Text("Update Now", fontWeight = FontWeight.Bold, color = MagentaPrimary)
            }
        }
    }
}

@Composable
fun AppUpdateDialogHost(
    state: AppUpdateState,
    visible: Boolean,
    onDismiss: () -> Unit,
    onUpdateNow: (RemoteVersionInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onRetryCheck: () -> Unit,
    onInstallApk: (File, RemoteVersionInfo) -> Unit,
    onOpenInstallPermissionSettings: () -> Unit
) {
    if (!visible) return
    val context = LocalContext.current

    when (state) {
        is AppUpdateState.Checking -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Checking for Updates") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), color = MagentaPrimary)
                        Text("Fetching latest release metadata from GitHub...")
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            )
        }

        is AppUpdateState.UpdateAvailable -> {
            AlertDialog(
                onDismissRequest = { if (!state.isMandatory) onDismiss() },
                icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MagentaPrimary) },
                title = {
                    Text(
                        if (state.isMandatory) "Mandatory Update Required" else "New Update Available",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(color = MagentaLightContainer, shape = RoundedCornerShape(8.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    "Current: v${state.currentVersionName} (${state.currentVersionCode})",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    "New: v${state.remote.versionName} (${state.remote.versionCode})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MagentaPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (state.remote.releaseDate.isNotBlank() || state.remote.releaseChannel.isNotBlank()) {
                            Text(
                                "Channel: ${state.remote.releaseChannel.uppercase()} • ${state.remote.releaseDate.ifBlank { "Latest" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        Text("What's New:", style = MaterialTheme.typography.labelLarge)
                        Text(
                            state.remote.releaseNotes.ifBlank { "Performance improvements and bug fixes." },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Surface(
                            color = WarningAmber.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "Manual confirmation required: Nothing is downloaded or installed until you tap \"Confirm Download\".",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onUpdateNow(state.remote) },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        modifier = Modifier.testTag("update_now_button")
                    ) {
                        Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Confirm Download", color = Color.White)
                    }
                },
                dismissButton = {
                    if (!state.isMandatory) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("update_later_button")
                        ) { Text("Later") }
                    }
                }
            )
        }

        is AppUpdateState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Downloading Update v${state.remote.versionName}") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (state.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                                color = MagentaPrimary,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                "${state.progressPercent}% • ${formatBytes(state.bytesDownloaded)} / ${formatBytes(state.totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else {
                            LinearProgressIndicator(color = MagentaPrimary, modifier = Modifier.fillMaxWidth())
                            Text(
                                "Downloaded ${formatBytes(state.bytesDownloaded)}...",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onCancelDownload, modifier = Modifier.testTag("cancel_download_button")) {
                        Text("Cancel", color = ErrorRed)
                    }
                }
            )
        }

        is AppUpdateState.Verifying -> {
            AlertDialog(
                onDismissRequest = {},
                icon = { Icon(Icons.Outlined.Security, contentDescription = null, tint = MagentaPrimary) },
                title = { Text("Verifying APK Security") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), color = MagentaPrimary)
                        Text("Checking SHA-256 checksum, package name, and signing certificate...")
                    }
                },
                confirmButton = {}
            )
        }

        is AppUpdateState.NeedsInstallPermission -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Outlined.Security, contentDescription = null, tint = WarningAmber) },
                title = { Text("Allow App Installations") },
                text = {
                    Text(
                        "Android requires permission to install verified updates from SUBHOM ( M R B ) MARKET. Tap 'Open Settings', enable 'Allow from this source', then return and tap 'Install APK'.",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onOpenInstallPermissionSettings,
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                    ) { Text("Open Settings", color = Color.White) }
                },
                dismissButton = {
                    TextButton(onClick = { onInstallApk(state.apkFile, state.remote) }) {
                        Text("Install APK")
                    }
                }
            )
        }

        is AppUpdateState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Outlined.Security, contentDescription = null, tint = SuccessGreen) },
                title = { Text("Update Verified & Ready") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("v${state.remote.versionName} (${state.remote.versionCode}) passed signature and integrity checks.")
                        Text(
                            "SHA-256: ${state.computedSha256.take(16)}...",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onInstallApk(state.apkFile, state.remote) },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                        modifier = Modifier.testTag("install_apk_button")
                    ) { Text("Install APK", color = Color.White) }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            )
        }

        is AppUpdateState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = ErrorRed) },
                title = { Text("Update Failed") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(state.message, style = MaterialTheme.typography.bodySmall)
                        if (state.remote != null) {
                            Text(
                                "You can retry or download the APK directly in your browser.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (state.remote != null) onUpdateNow(state.remote) else onRetryCheck()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                    ) { Text("Retry", color = Color.White) }
                },
                dismissButton = {
                    Row {
                        if (state.remote != null) {
                            TextButton(onClick = { DeviceActions.openUrl(context, state.remote.apkUrl) }) {
                                Text("Browser Download")
                            }
                        }
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                }
            )
        }

        else -> Unit
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${"%.1f".format(kb)} KB"
    return "${"%.2f".format(kb / 1024.0)} MB"
}
