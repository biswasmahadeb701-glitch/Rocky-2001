package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.builder.AutoBuilderState
import com.example.builder.BuilderStage
import com.example.ui.theme.*

@Composable
fun ApplicationBuilderCard(
    builderState: AutoBuilderState,
    isLocked: Boolean,
    onToggleAutoTrigger: (Boolean) -> Unit,
    onRunAppBuilder: () -> Unit,
    onRunUpdateVersionSync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val app = builderState.application
    val web = builderState.website
    val statusColor = when (app.stage) {
        BuilderStage.COMPLETED -> SuccessGreen
        BuilderStage.VALIDATING, BuilderStage.BUILDING, BuilderStage.DEPLOYING -> MagentaPrimary
        BuilderStage.BLOCKED -> WarningAmber
        BuilderStage.FAILED -> ErrorRed
        BuilderStage.IDLE -> TextSecondary
    }
    val anyRunning = app.isRunning || web.isRunning

    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.4f)),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("owner_application_builder_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BuildCircle,
                        contentDescription = null,
                        tint = MagentaPrimary
                    )
                    Column {
                        Text(
                            text = "Application Builder",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MagentaPrimary
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} • build #${BuildConfig.VERSION_CODE}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (isLocked) "Locked" else app.stage.displayLabel,
                        color = if (isLocked) WarningAmber else statusColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = app.lastSummary,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Text(
                text = "Workflow: ${app.workflowFile} • Last trigger: ${app.lastTriggerSource} • Completed: ${app.completedRunCount} • Website Builder: ${web.stage.displayLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )

            app.errorDetail?.let { err ->
                Surface(
                    color = ErrorRed.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        color = ErrorRed,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-build on Update / Update Version",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Automatically triggers Website & Application builds when Update commands execute.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = builderState.autoTriggerOnUpdate,
                    enabled = !isLocked,
                    onCheckedChange = onToggleAutoTrigger,
                    modifier = Modifier.testTag("owner_app_builder_auto_switch")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onRunAppBuilder,
                    enabled = !isLocked && !anyRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("owner_app_builder_run_btn")
                ) {
                    if (app.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Building...", color = Color.White, maxLines = 1)
                    } else {
                        Text("Build App", color = Color.White, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onRunUpdateVersionSync,
                    enabled = !isLocked && !anyRunning,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("owner_update_version_sync_btn")
                ) {
                    Text("Update Version", maxLines = 1)
                }
            }
        }
    }
}
