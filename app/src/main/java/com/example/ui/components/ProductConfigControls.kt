package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.repository.ProductSourceMode
import com.example.system.RemoteConfigSyncState
import com.example.ui.theme.*

/**
 * Reusable per-product "Product Refund: ON / OFF" switch (Module 1).
 */
@Composable
fun ProductRefundToggleRow(
    refundEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String = "product_refund_switch"
) {
    Surface(
        color = if (refundEnabled) SuccessContainer.copy(alpha = 0.55f) else Color(0xFFFEE2E2).copy(alpha = 0.65f),
        border = BorderStroke(
            1.dp,
            if (refundEnabled) SuccessGreen.copy(alpha = 0.35f) else ErrorRed.copy(alpha = 0.35f)
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Product Refund: ${if (refundEnabled) "ON" else "OFF"}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (refundEnabled) SuccessGreen else ErrorRed
                )
                Text(
                    text = if (refundEnabled) "Customers can request refunds after delivery"
                    else "Non-Refundable — refund requests hidden & blocked",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = refundEnabled,
                enabled = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}

/**
 * Mutually exclusive 3-state product source mode selector (Module 2):
 * Resell | My Product | OFF
 */
@Composable
fun ProductSourceModeSelector(
    selectedMode: ProductSourceMode,
    onSelect: (ProductSourceMode) -> Unit,
    modifier: Modifier = Modifier,
    resellEnabled: Boolean = true,
    myProductEnabled: Boolean = true,
    testTagPrefix: String = "source_mode"
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Product Source Mode",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Surface(
            color = BackgroundSoft,
            border = BorderStroke(1.dp, CardBorder),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            ) {
                ProductSourceMode.entries.forEach { mode ->
                    val isSelected = selectedMode == mode
                    val isAllowed = when (mode) {
                        ProductSourceMode.RESELL -> resellEnabled
                        ProductSourceMode.MY_PRODUCT -> myProductEnabled
                        ProductSourceMode.OFF -> true
                    }
                    val bgColor = when {
                        isSelected && mode == ProductSourceMode.OFF -> ErrorRed.copy(alpha = 0.14f)
                        isSelected && mode == ProductSourceMode.MY_PRODUCT -> SuccessContainer
                        isSelected -> MagentaLightContainer
                        else -> Color.Transparent
                    }
                    val fgColor = when {
                        !isAllowed -> TextSecondary.copy(alpha = 0.45f)
                        isSelected && mode == ProductSourceMode.OFF -> ErrorRed
                        isSelected && mode == ProductSourceMode.MY_PRODUCT -> SuccessGreen
                        isSelected -> MagentaPrimary
                        else -> TextSecondary
                    }
                    val borderColor = when {
                        isSelected && mode == ProductSourceMode.OFF -> ErrorRed.copy(alpha = 0.5f)
                        isSelected && mode == ProductSourceMode.MY_PRODUCT -> SuccessGreen.copy(alpha = 0.5f)
                        isSelected -> MagentaPrimary.copy(alpha = 0.5f)
                        else -> Color.Transparent
                    }
                    Surface(
                        color = bgColor,
                        border = if (isSelected) BorderStroke(1.dp, borderColor) else null,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = isAllowed) { onSelect(mode) }
                            .testTag("${testTagPrefix}_${mode.code}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = fgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = selectedMode.shortDescription,
            style = MaterialTheme.typography.labelSmall,
            color = if (selectedMode == ProductSourceMode.OFF) ErrorRed else TextSecondary
        )
    }
}

/**
 * Compact status pill for Remote Configuration / CMS Live Sync (Module 4).
 */
@Composable
fun RemoteConfigSyncBadge(
    syncState: RemoteConfigSyncState,
    onManualSync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (label, tint, icon) = when (syncState) {
        RemoteConfigSyncState.Idle -> Triple("Config", TextSecondary, Icons.Outlined.CloudQueue)
        RemoteConfigSyncState.Syncing -> Triple("Syncing…", MagentaPrimary, Icons.Outlined.Sync)
        is RemoteConfigSyncState.UpdateAvailable -> Triple(
            "Update v${syncState.remoteVersion}",
            WarningAmber,
            Icons.Outlined.CloudDownload
        )
        is RemoteConfigSyncState.Synced -> Triple(
            "v${syncState.version}",
            SuccessGreen,
            Icons.Outlined.CloudDone
        )
        is RemoteConfigSyncState.OfflineFallback -> Triple(
            "Offline v${syncState.cachedVersion}",
            WarningAmber,
            Icons.Outlined.CloudOff
        )
        is RemoteConfigSyncState.Error -> Triple("Sync Err", ErrorRed, Icons.Outlined.ErrorOutline)
    }
    Surface(
        onClick = onManualSync,
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("remote_config_sync_badge")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "Sync remote configuration",
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = tint,
                maxLines = 1
            )
        }
    }
}
