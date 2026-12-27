package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import com.example.website.AdminPermission
import com.example.website.WebsiteControlViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebsiteControlCenterScreen(
    viewModel: WebsiteControlViewModel,
    initialTab: Int = 0,
    onBack: () -> Unit,
    onOpenProductListing: () -> Unit = {},
    onOpenOrders: () -> Unit = {},
    onOpenAiHealthConsole: () -> Unit = {},
    onOpenWebsitePreview: (String) -> Unit = {}
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val unreadAlerts by viewModel.unreadAlertCount.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 5)) }

    BackHandler { onBack() }

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val isBn = settings.languageCode == "bn"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("web_control_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (isBn) "ওয়েবসাইট কন্ট্রোল সেন্টার" else "Website Control Center",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = if (session.isAuthenticated) {
                                "${session.role.badgeLabel} • ${settings.businessWebsite}"
                            } else {
                                "Protected Admin Access • 2FA & RBAC"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (session.isAuthenticated) SuccessGreen else WarningAmber,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    if (session.isAuthenticated) {
                        IconButton(
                            onClick = onOpenAiHealthConsole,
                            modifier = Modifier.testTag("web_control_ai_health_btn")
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = "AI Auto-Update & Self-Healing")
                        }
                        IconButton(
                            onClick = { viewModel.logoutSession() },
                            modifier = Modifier.testTag("web_control_lock_btn")
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = "Lock Website Control Center")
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
            if (!session.isAuthenticated) {
                WebsiteAdminAuthGate(
                    hasConfiguredPin = settings.adminPinHash.isNotBlank(),
                    defaultEmail = settings.userEmail,
                    pendingTwoFactor = session.pendingTotpChallenge,
                    onSubmitPin = { email, pin -> viewModel.authenticateWithPin(email, pin) },
                    onVerifyTotp = { code -> viewModel.verifyTotpChallenge(code) }
                )
            } else {
                val tabs = remember(isBn, unreadAlerts) {
                    listOf(
                        if (isBn) "ড্যাশবোর্ড" else "Dashboard",
                        if (isBn) "কন্ট্রোল" else "Control",
                        if (unreadAlerts > 0) "Alerts ($unreadAlerts)" else (if (isBn) "ডোমেইন ও অ্যালার্ট" else "Domain & Alerts"),
                        if (isBn) "ডিপ্লয়" else "Deploy",
                        if (isBn) "সিকিউরিটি" else "Security",
                        if (isBn) "ওয়েবসাইট বিল্ডার" else "Website Builder"
                    )
                }

                ScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    tabs.forEachIndexed { idx, label ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = {
                                viewModel.recordUserActivity()
                                selectedTab = idx
                            },
                            text = { Text(label, maxLines = 1, fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Medium) },
                            icon = {
                                val icon = when (idx) {
                                    0 -> Icons.Outlined.Dashboard
                                    1 -> Icons.Outlined.Tune
                                    2 -> Icons.Outlined.NotificationsActive
                                    3 -> Icons.Outlined.RocketLaunch
                                    4 -> Icons.Outlined.Security
                                    else -> Icons.Outlined.Build
                                }
                                Icon(icon, contentDescription = null)
                            },
                            modifier = Modifier.testTag("web_control_tab_$idx")
                        )
                    }
                }

                when (selectedTab) {
                    0 -> WebsiteDashboardTab(
                        viewModel = viewModel,
                        isBn = isBn,
                        canToggleMaintenance = session.hasPermission(AdminPermission.TOGGLE_MAINTENANCE),
                        onNavigateTab = { selectedTab = it },
                        onOpenProductListing = onOpenProductListing,
                        onOpenOrders = onOpenOrders,
                        onOpenWebsitePreview = onOpenWebsitePreview
                    )
                    1 -> WebsiteContentAndFormsTab(
                        viewModel = viewModel,
                        isBn = isBn,
                        canEditContent = session.hasPermission(AdminPermission.EDIT_CONTENT_AND_BANNERS),
                        canManageOrders = session.hasPermission(AdminPermission.MANAGE_ORDERS),
                        canManageBackups = session.hasPermission(AdminPermission.MANAGE_BACKUPS),
                        onOpenProductListing = onOpenProductListing
                    )
                    2 -> WebsiteDomainAndAlertsTab(
                        viewModel = viewModel,
                        isBn = isBn,
                        canManageInfra = session.hasPermission(AdminPermission.MANAGE_INFRA_AND_ALERTS)
                    )
                    3 -> WebsiteDeployTab(
                        viewModel = viewModel,
                        canTriggerDeploy = session.hasPermission(AdminPermission.TRIGGER_DEPLOYMENT)
                    )
                    4 -> WebsiteSecurityTab(
                        viewModel = viewModel,
                        canManageSecurity = session.hasPermission(AdminPermission.MANAGE_SECURITY_AND_RBAC)
                    )
                    else -> WebsiteBuilderTab(
                        viewModel = viewModel,
                        isBn = isBn,
                        canBuildWebsite = session.hasPermission(AdminPermission.EDIT_CONTENT_AND_BANNERS) ||
                            session.hasPermission(AdminPermission.TRIGGER_DEPLOYMENT)
                    )
                }
            }
        }
    }
}

@Composable
private fun WebsiteAdminAuthGate(
    hasConfiguredPin: Boolean,
    defaultEmail: String,
    pendingTwoFactor: Boolean,
    onSubmitPin: (String, String) -> Result<String>,
    onVerifyTotp: (String) -> Result<Unit>
) {
    var email by remember(defaultEmail) { mutableStateOf(defaultEmail) }
    var pin by remember { mutableStateOf("") }
    var totpCode by remember { mutableStateOf("") }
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
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.widthIn(max = 440.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(22.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.size(60.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (pendingTwoFactor) Icons.Outlined.PhonelinkLock else Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                Text(
                    text = when {
                        pendingTwoFactor -> "Two-Factor Verification (2FA)"
                        hasConfiguredPin -> "Admin Control Panel Login"
                        else -> "Initialize Super Admin PIN"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when {
                        pendingTwoFactor -> "Enter the 6-digit verification code from your authenticator app to complete login."
                        hasConfiguredPin -> "Role-based authentication protects live website controls, domain alerts, backups, and deployments."
                        else -> "Set a 4–8 digit PIN (stored with salted PBKDF2-SHA256) to secure Website Control & Monitoring."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!pendingTwoFactor) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; errorMsg = null },
                        label = { Text("Admin Email") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("web_admin_email_input")
                    )
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8); errorMsg = null },
                        label = { Text(if (hasConfiguredPin) "Admin PIN" else "New 4–8 Digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("web_admin_pin_input")
                    )
                } else {
                    OutlinedTextField(
                        value = totpCode,
                        onValueChange = { totpCode = it.filter { c -> c.isDigit() }.take(6); errorMsg = null },
                        label = { Text("6-Digit 2FA Code") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("web_admin_totp_input")
                    )
                }

                errorMsg?.let { err ->
                    Text(err, color = ErrorRed, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
                }

                Button(
                    onClick = {
                        if (!pendingTwoFactor) {
                            onSubmitPin(email, pin).onFailure { errorMsg = it.message ?: "Authentication failed" }
                        } else {
                            onVerifyTotp(totpCode).onFailure { errorMsg = it.message ?: "Invalid 2FA code" }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("web_admin_login_btn")
                ) {
                    Text(
                        when {
                            pendingTwoFactor -> "Verify 2FA & Enter"
                            hasConfiguredPin -> "Authenticate & Open Panel"
                            else -> "Save Secure PIN & Enter"
                        }
                    )
                }
            }
        }
    }
}
