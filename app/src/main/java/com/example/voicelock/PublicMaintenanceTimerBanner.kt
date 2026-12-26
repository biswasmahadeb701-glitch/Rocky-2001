package com.example.voicelock

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.WarningAmber
import kotlinx.coroutines.delay

/**
 * Simple PUBLIC countdown banner showing ONLY the generic website maintenance / restriction period
 * (Days, Hours, Minutes).
 *
 * STRICT PRIVACY:
 * - Never reveals Owner Verification lock, its name, its status, voice trigger, or any owner info.
 * - Normal customer shopping, orders, payments, shipping, and account updates remain unaffected.
 */
@Composable
fun PublicMaintenanceTimerBanner(
    publicState: PublicMaintenanceTimerState,
    modifier: Modifier = Modifier
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(publicState.restricted, publicState.expiresAtServerEpochMs) {
        if (!publicState.restricted) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000L) // Public view shows Days / Hours / Minutes only
        }
    }

    val countdown = publicState.countdown(nowMs)
    if (!countdown.isActive) return

    Surface(
        color = WarningAmber,
        modifier = modifier
            .fillMaxWidth()
            .testTag("public_maintenance_countdown_banner")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = "Scheduled maintenance timer",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Website maintenance • Ends in ${countdown.formatPublicSimple()}",
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
