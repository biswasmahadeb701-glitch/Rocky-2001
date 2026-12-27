package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.system.AdminChatEntry
import com.example.system.AiCommandUiState
import com.example.system.ConfigValidationResult
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminCommandAndHealthScreen(
    viewModel: MainViewModel,
    initialTab: Int = 0,
    onBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    val healthSnapshot by viewModel.healthSnapshot.collectAsStateWithLifecycle()
    val verificationReport by viewModel.verificationReport.collectAsStateWithLifecycle()
    val systemHealthLogs by viewModel.systemHealthLogs.collectAsStateWithLifecycle()
    val checkpoints by viewModel.configCheckpoints.collectAsStateWithLifecycle()

    val controller = viewModel.adminController
    val adminUnlocked by controller.adminUnlocked.collectAsStateWithLifecycle()
    val aiUiState by controller.uiState.collectAsStateWithLifecycle()
    val chatHistory by controller.chatHistory.collectAsStateWithLifecycle()
    val diagnosingLogId by controller.diagnosingLogId.collectAsStateWithLifecycle()

    val splitConfig by viewModel.splitTaxConfig.collectAsStateWithLifecycle()
    val splitBizProfiles by viewModel.splitBusinessProfiles.collectAsStateWithLifecycle()
    val splitStudentProfiles by viewModel.splitStudentProfiles.collectAsStateWithLifecycle()
    val splitGstBills by viewModel.splitGstBills.collectAsStateWithLifecycle()
    val splitReportMonth by viewModel.selectedSplitReportMonth.collectAsStateWithLifecycle()
    val adminGstBundle by viewModel.adminMonthlyGstBundle.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()
    val refundSettingUi by viewModel.refundSettingUiState.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 4)) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("AI Auto-Update & Self-Healing", fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            if (adminUnlocked) "Admin Verified • Firebase AI + Watchdog Active"
                            else "Admin Authentication Required",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (adminUnlocked) SuccessGreen else WarningAmber
                        )
                    }
                },
                actions = {
                    if (adminUnlocked) {
                        IconButton(onClick = { controller.lockAdminConsole() }) {
                            Icon(Icons.Outlined.Lock, contentDescription = "Lock Admin Console")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!adminUnlocked) {
                AdminPinLockGate(
                    hasConfiguredPin = settings.adminPinHash.isNotBlank(),
                    ownerEmail = settings.userEmail,
                    onSubmitPin = { pin -> controller.unlockOrSetupAdminPin(pin, settings.adminPinHash) }
                )
            } else {
                ScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                    edgePadding = 8.dp
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("AI Update Chat", maxLines = 1) },
                        icon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Self-Healing", maxLines = 1) },
                        icon = { Icon(Icons.Outlined.HealthAndSafety, contentDescription = null) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Checkpoints (${checkpoints.size})", maxLines = 1) },
                        icon = { Icon(Icons.Outlined.History, contentDescription = null) }
                    )
                    Tab(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        text = { Text("GST Reports", maxLines = 1) },
                        icon = { Icon(Icons.Outlined.ReceiptLong, contentDescription = null) },
                        modifier = Modifier.testTag("admin_gst_reports_tab_btn")
                    )
                    Tab(
                        selected = selectedTab == 4,
                        onClick = { selectedTab = 4 },
                        text = { Text("Refunds", maxLines = 1) },
                        icon = { Icon(Icons.Outlined.AssignmentReturn, contentDescription = null) },
                        modifier = Modifier.testTag("admin_refunds_tab_btn")
                    )
                }

                when (selectedTab) {
                    0 -> AiChatUpdaterTab(
                        chatHistory = chatHistory,
                        uiState = aiUiState,
                        onSendCommand = { cmd ->
                            controller.submitCommand(
                                commandText = cmd,
                                currentConfig = runtimeConfig,
                                codEnabled = settings.codEnabled,
                                onlineEnabled = settings.onlinePaymentEnabled
                            )
                        },
                        onApprovePreview = { preview -> controller.approvePreviewAndDeploy(preview) },
                        onDiscardPreview = { controller.dismissPreview() },
                        onTriggerOtaCheck = { viewModel.checkForAppUpdate(manual = true) }
                    )
                    1 -> SelfHealingDashboardTab(
                        healthSnapshot = healthSnapshot,
                        autoHealEnabled = settings.autoHealEnabled,
                        verificationReport = verificationReport,
                        logs = systemHealthLogs,
                        diagnosingLogId = diagnosingLogId,
                        onToggleAutoHeal = { viewModel.setAutoHealEnabled(it) },
                        onRunVerification = { viewModel.runSystemHealthCheck() },
                        onDiagnoseLogWithAi = { controller.diagnoseLogWithAi(it) },
                        onCheckAppUpdate = { viewModel.checkForAppUpdate(manual = true) }
                    )
                    2 -> CheckpointsRollbackTab(
                        checkpoints = checkpoints,
                        onRestoreCheckpoint = { controller.restoreCheckpoint(it) }
                    )
                    3 -> com.example.gstsplit.AdminGstReportsTab(
                        config = splitConfig,
                        selectedMonth = splitReportMonth,
                        businessProfiles = splitBizProfiles,
                        studentProfiles = splitStudentProfiles,
                        gstBills = splitGstBills,
                        bundle = adminGstBundle,
                        onUpdateFlags = { splitSave, hideBills, adminOnly ->
                            viewModel.updateSplitTaxFlags(splitSave, hideBills, adminOnly)
                        },
                        onResetLegacyMode = { viewModel.resetSplitTaxToLegacyMode() },
                        onSelectMonth = { viewModel.setSplitReportMonth(it) },
                        onExportCsv = { viewModel.exportAdminMonthlyGstCsv() }
                    )
                    else -> AdminRefundManagementTab(
                        globalRefundEnabled = runtimeConfig.featureProductRefund,
                        isSavingGlobal = refundSettingUi.isSaving,
                        statusMessage = refundSettingUi.lastSuccessMessage,
                        errorMessage = refundSettingUi.lastErrorMessage,
                        products = allProducts,
                        onToggleGlobalRefund = { viewModel.setFeatureProductRefundEnabled(it) },
                        onToggleProductRefund = { prod, enabled ->
                            viewModel.setProductRefundEnabled(prod, enabled)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminPinLockGate(
    hasConfiguredPin: Boolean,
    ownerEmail: String,
    onSubmitPin: (String) -> Result<Unit>
) {
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.widthIn(max = 440.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(20.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    }
                }
                Text(
                    text = if (hasConfiguredPin) "Admin Authentication Required" else "Create Owner Admin PIN",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (hasConfiguredPin) {
                        "Enter your Admin PIN to access AI live updates, system repair logs, and checkpoint rollbacks ($ownerEmail)."
                    } else {
                        "Protect AI auto-updates and self-healing controls. Set a 4–8 digit Admin PIN for $ownerEmail."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { next ->
                        pinInput = next.filter { it.isDigit() }.take(8)
                        errorMsg = null
                    },
                    label = { Text(if (hasConfiguredPin) "Admin PIN" else "New 4–8 Digit Admin PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_pin_input")
                )

                errorMsg?.let { err ->
                    Text(err, color = ErrorRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
                }

                Button(
                    onClick = {
                        onSubmitPin(pinInput).onFailure { errorMsg = it.message ?: "Invalid PIN" }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("admin_pin_submit")
                ) {
                    Text(if (hasConfiguredPin) "Unlock Admin Console" else "Save PIN & Unlock")
                }
            }
        }
    }
}

@Composable
private fun AiChatUpdaterTab(
    chatHistory: List<AdminChatEntry>,
    uiState: AiCommandUiState,
    onSendCommand: (String) -> Unit,
    onApprovePreview: (AiCommandUiState.PreviewReady) -> Unit,
    onDiscardPreview: () -> Unit,
    onTriggerOtaCheck: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val suggestions = remember {
        listOf(
            "Change the background color to black",
            "Restore default light theme",
            "Move categories to the top of homepage",
            "Hide Resell button on product page",
            "Add a new settings option for Express Packaging",
            "Run full self-repair check"
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Quick Suggestion Strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            suggestions.forEach { chipText ->
                AssistChip(
                    onClick = { inputText = chipText },
                    label = { Text(chipText, maxLines = 1) }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Transcript & Live Action Cards
        LazyColumn(
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(chatHistory, key = { it.id }) { msg ->
                val container = if (msg.isUser) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surface
                }
                val contentColor = if (msg.isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                Row(
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = container,
                        border = if (msg.isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.widthIn(max = 330.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (msg.scopeBadge != null) {
                                Text(
                                    msg.scopeBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (msg.isUser) contentColor else MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = contentColor)
                        }
                    }
                }
            }

            // Streaming indicator
            if (uiState is AiCommandUiState.Streaming) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                "Gemini is planning & validating your update... (${uiState.receivedChars} chars)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // Preview & Approval Card
            if (uiState is AiCommandUiState.PreviewReady) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_preview_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Preview & Approval Required", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(uiState.plan.changeSummary, style = MaterialTheme.typography.titleSmall)
                            uiState.diffLines.forEach { diff ->
                                Text("• $diff", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Safety check: ${uiState.plan.safetyNotes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                            if (uiState.validation is ConfigValidationResult.Invalid) {
                                Text(
                                    "Validation Error: ${uiState.validation.reasons.joinToString("; ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorRed
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = onDiscardPreview,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = { onApprovePreview(uiState) },
                                    enabled = uiState.validation is ConfigValidationResult.Valid,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("ai_apply_preview_btn")
                                ) {
                                    Text("Verify & Apply")
                                }
                            }
                        }
                    }
                }
            }

            // APK Build Required Card
            if (uiState is AiCommandUiState.ApkBuildRequired) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, WarningAmber),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Requires Compiled APK Release", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = WarningAmber)
                            Text(uiState.plan.codePatchGuidance, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(
                                onClick = onTriggerOtaCheck,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Check Signed OTA APK Release")
                            }
                        }
                    }
                }
            }

            // Error Card (Transparent Real Error Reporting)
            if (uiState is AiCommandUiState.Error) {
                item {
                    Surface(
                        color = Color(0xFFFEE2E2),
                        border = BorderStroke(1.dp, ErrorRed),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Icon(Icons.Outlined.ErrorOutline, contentDescription = "Error", tint = ErrorRed)
                            Text(uiState.message, color = ErrorRed, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // Chat Input Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Ask AI to update colors, layout, buttons, settings...") },
                    maxLines = 3,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_command_input")
                )
                FilledIconButton(
                    onClick = {
                        val cmd = inputText.trim()
                        if (cmd.isNotEmpty()) {
                            onSendCommand(cmd)
                            inputText = ""
                        }
                    },
                    enabled = inputText.isNotBlank() && uiState !is AiCommandUiState.Streaming,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ai_command_send")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send AI Update Command")
                }
            }
        }
    }
}

@Composable
private fun AdminRefundManagementTab(
    globalRefundEnabled: Boolean,
    isSavingGlobal: Boolean,
    statusMessage: String?,
    errorMessage: String?,
    products: List<com.example.data.local.ProductEntity>,
    onToggleGlobalRefund: (Boolean) -> Unit,
    onToggleProductRefund: (com.example.data.local.ProductEntity, Boolean) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_refund_management_tab")
    ) {
        item(key = "admin_global_refund_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(
                    if (globalRefundEnabled) 1.5.dp else 1.dp,
                    if (globalRefundEnabled) PinkToggleOnBorder else PinkToggleOffBorder
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Global Product Refund Control",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (globalRefundEnabled) PinkToggleOnDark else PinkToggleOffText
                        )
                        if (isSavingGlobal) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = PinkToggleOn
                            )
                        }
                    }
                    Text(
                        text = "Master switch synchronized with the Account Page, Orders, Checkout, and Product pages. Turning this OFF immediately disables all customer refund requests.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    com.example.ui.components.ProductRefundToggleRow(
                        refundEnabled = globalRefundEnabled,
                        enabled = !isSavingGlobal,
                        isLoading = isSavingGlobal,
                        onToggle = onToggleGlobalRefund,
                        testTag = "admin_global_refund_switch"
                    )
                    if (!globalRefundEnabled) {
                        Surface(
                            color = PinkToggleLightBg,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, PinkToggleOffBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = com.example.data.repository.RefundEligibilityValidator.REFUNDS_DISABLED_MESSAGE_BN,
                                color = PinkToggleOnDark,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                    statusMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
                    }
                    errorMessage?.let { err ->
                        Text(err, style = MaterialTheme.typography.labelSmall, color = ErrorRed)
                    }
                }
            }
        }

        item(key = "admin_per_product_refund_header") {
            Text(
                text = "Individual Product Refund Controls (${products.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(items = products, key = { it.id }) { prod ->
            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_product_refund_card_${prod.id}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = prod.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "${prod.category} • ₹${prod.sellingPriceInr.toInt()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                    com.example.ui.components.ProductRefundToggleRow(
                        refundEnabled = prod.refundEnabled,
                        enabled = globalRefundEnabled,
                        onToggle = { enabled -> onToggleProductRefund(prod, enabled) },
                        testTag = "admin_product_refund_switch_${prod.id}"
                    )
                }
            }
        }
    }
}

