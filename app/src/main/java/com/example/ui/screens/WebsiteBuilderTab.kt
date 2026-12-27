package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.example.BuildConfig
import com.example.builder.BuilderStage
import com.example.ui.theme.*
import com.example.website.WebsiteControlViewModel

@Composable
internal fun WebsiteBuilderTab(
    viewModel: WebsiteControlViewModel,
    isBn: Boolean,
    canBuildWebsite: Boolean
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val builderState by viewModel.builderState.collectAsStateWithLifecycle()
    val web = builderState.website

    var heroTitle by remember(settings.websiteHeroTitle) { mutableStateOf(settings.websiteHeroTitle) }
    var heroSubtitle by remember(settings.websiteHeroSubtitle) { mutableStateOf(settings.websiteHeroSubtitle) }
    var heroBannerUrl by remember(settings.websiteHeroBannerUrl) { mutableStateOf(settings.websiteHeroBannerUrl) }
    var pricingNote by remember(settings.websitePricingAnnouncement) { mutableStateOf(settings.websitePricingAnnouncement) }
    var aboutText by remember(settings.websiteAboutText) { mutableStateOf(settings.websiteAboutText) }
    var footerText by remember(settings.websiteFooterText) { mutableStateOf(settings.websiteFooterText) }

    val statusColor = when (web.stage) {
        BuilderStage.COMPLETED -> SuccessGreen
        BuilderStage.VALIDATING, BuilderStage.BUILDING, BuilderStage.DEPLOYING -> MagentaPrimary
        BuilderStage.BLOCKED -> WarningAmber
        BuilderStage.FAILED -> ErrorRed
        BuilderStage.IDLE -> TextSecondary
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("website_builder_tab")
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isBn) "ওয়েবসাইট বিল্ডার" else "Website Builder",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${settings.businessWebsite} • v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = statusColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = web.stage.displayLabel,
                                color = statusColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = web.lastSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Last trigger: ${web.lastTriggerSource} • Completed runs: ${web.completedRunCount} • Workflow: ${web.workflowFile}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )

                    web.errorDetail?.let { err ->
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

                    HorizontalDivider(color = CardBorder)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-build on Update / Update Version",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Automatically validates, backs up, rebuilds & syncs website changes when Update commands run.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = builderState.autoTriggerOnUpdate,
                            onCheckedChange = { viewModel.setAutoBuilderTriggerEnabled(it) },
                            modifier = Modifier.testTag("website_builder_auto_trigger_switch")
                        )
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Website Build Configuration",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = heroTitle,
                        onValueChange = { heroTitle = it },
                        label = { Text("Hero Headline") },
                        enabled = canBuildWebsite && !web.isRunning,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = heroSubtitle,
                        onValueChange = { heroSubtitle = it },
                        label = { Text("Hero Subtitle / Offer Tagline") },
                        enabled = canBuildWebsite && !web.isRunning,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = heroBannerUrl,
                        onValueChange = { heroBannerUrl = it },
                        label = { Text("Banner Image URL (https:// only)") },
                        enabled = canBuildWebsite && !web.isRunning,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pricingNote,
                        onValueChange = { pricingNote = it },
                        label = { Text("Pricing Announcement") },
                        enabled = canBuildWebsite && !web.isRunning,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = aboutText,
                        onValueChange = { aboutText = it },
                        label = { Text("About Section Copy") },
                        enabled = canBuildWebsite && !web.isRunning,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = footerText,
                        onValueChange = { footerText = it },
                        label = { Text("Footer Notice") },
                        enabled = canBuildWebsite && !web.isRunning,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                viewModel.runWebsiteBuilder(
                                    heroTitle = heroTitle,
                                    heroSubtitle = heroSubtitle,
                                    heroBannerUrl = heroBannerUrl,
                                    pricingAnnouncement = pricingNote,
                                    aboutText = aboutText,
                                    footerText = footerText,
                                    triggerSource = "Manual"
                                )
                            },
                            enabled = canBuildWebsite && !web.isRunning,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("website_builder_run_btn")
                        ) {
                            if (web.isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Building...")
                            } else {
                                Icon(Icons.Outlined.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Build Website", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.runWebsiteBuilder(
                                    heroTitle = heroTitle,
                                    heroSubtitle = heroSubtitle,
                                    heroBannerUrl = heroBannerUrl,
                                    pricingAnnouncement = pricingNote,
                                    aboutText = aboutText,
                                    footerText = footerText,
                                    triggerSource = "Update Version"
                                )
                            },
                            enabled = canBuildWebsite && !web.isRunning,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("website_builder_sync_version_btn")
                        ) {
                            Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync v${BuildConfig.VERSION_NAME}", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
