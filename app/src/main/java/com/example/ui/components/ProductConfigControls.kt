package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
 * Reusable "Product Refund: ON / OFF" card & toggle switch styled with the Pink theme.
 */
@Composable
fun ProductRefundToggleRow(
    refundEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    testTag: String = "product_refund_switch",
    footer: (@Composable ColumnScope.() -> Unit)? = null
) {
    val containerColor = if (refundEnabled) PinkToggleLightBg.copy(alpha = 0.72f) else PinkToggleSoftBg
    val borderColor = if (refundEnabled) PinkToggleOnBorder else PinkToggleOffBorder
    val borderWidth = if (refundEnabled) 1.5.dp else 1.dp
    val titleColor = if (refundEnabled) PinkToggleOnDark else PinkToggleOffText
    val statusBadgeBg = if (refundEnabled) PinkToggleOn else PinkToggleOffTrack
    val statusBadgeFg = if (refundEnabled) SurfaceWhite else PinkToggleOffText

    Surface(
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Product Refund: ${if (refundEnabled) "ON" else "OFF"}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = titleColor
                        )
                        Surface(
                            color = statusBadgeBg,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = if (refundEnabled) "ON" else "OFF",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusBadgeFg,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = if (refundEnabled) {
                            "Customers can request refunds after delivery"
                        } else {
                            "Non-Refundable — refund requests hidden & blocked"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (refundEnabled) PinkToggleOnDark.copy(alpha = 0.85f) else TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = PinkToggleOn
                        )
                    }
                    Switch(
                        checked = refundEnabled,
                        enabled = enabled,
                        onCheckedChange = onToggle,
                        thumbContent = if (refundEnabled) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = PinkToggleOn,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        } else null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SurfaceWhite,
                            checkedTrackColor = PinkToggleOn,
                            checkedBorderColor = PinkToggleOnDark,
                            checkedIconColor = PinkToggleOn,
                            uncheckedThumbColor = PinkToggleOffThumb,
                            uncheckedTrackColor = PinkToggleOffTrack,
                            uncheckedBorderColor = PinkToggleOffBorder,
                            disabledCheckedThumbColor = SurfaceWhite.copy(alpha = 0.9f),
                            disabledCheckedTrackColor = PinkToggleOn.copy(alpha = 0.38f),
                            disabledCheckedBorderColor = PinkToggleOn.copy(alpha = 0.38f),
                            disabledCheckedIconColor = PinkToggleOn.copy(alpha = 0.6f),
                            disabledUncheckedThumbColor = PinkDisabledThumb,
                            disabledUncheckedTrackColor = PinkDisabledTrack,
                            disabledUncheckedBorderColor = PinkDisabledBorder
                        ),
                        modifier = Modifier.testTag(testTag)
                    )
                }
            }
            footer?.invoke(this)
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
