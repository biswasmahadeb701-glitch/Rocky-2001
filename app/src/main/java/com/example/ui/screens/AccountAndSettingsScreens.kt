package com.example.ui.screens

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.AssignmentReturn
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.data.repository.FinancialLedgerCalculator
import com.example.l10n.AppStrings
import com.example.ui.components.BusinessLogoView
import com.example.ui.components.GstRegistrationCard
import com.example.ui.components.MediaAccessPermissionsCard
import com.example.ui.components.MediaUploadStudioCard
import com.example.ui.components.ProductRefundToggleRow
import com.example.data.repository.GstRegistrationValidator
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.update.AppUpdateState
import com.example.update.AppUpdateVerifier
import com.example.update.ManualBuildStage
import com.example.update.ManualBuildStatus
import androidx.credentials.CredentialManager
import com.example.firebase.FirebaseCloudSyncDialog
import com.example.firebase.rememberFirebaseCurrentUser
import com.example.firebase.signOutFromFirebase
import com.example.util.DeviceActions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCart: () -> Unit,
    onOpenMyProducts: (Int) -> Unit,
    onOpenSupplierOnboarding: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onOpenSocialLinks: () -> Unit = {},
    onOpenLogoStudio: () -> Unit = {},
    onOpenFollowedShops: () -> Unit,
    onOpenProductListing: () -> Unit = {},
    onOpenPublicUpload: () -> Unit = onOpenProductListing,
    onOpenResellDashboard: () -> Unit = {},
    onOpenAdminConsole: () -> Unit = {},
    onOpenWebsiteControl: () -> Unit = {},
    showWebsiteControl: Boolean = false,
    onOpenDeliveryPartner: () -> Unit = {},
    onOpenResellerBankDetails: () -> Unit = {},
    onOpenCommerceControl: () -> Unit = {},
    onOpenEmergencyService: () -> Unit = {}
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val supplier by viewModel.supplierProfile.collectAsStateWithLifecycle()
    val resellerBank by viewModel.resellerBankDetails.collectAsStateWithLifecycle()
    val canUseDirectPayout by viewModel.canUseDirectPayout.collectAsStateWithLifecycle()
    val inquiries by viewModel.inquiries.collectAsStateWithLifecycle()
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    val refundSettingUi by viewModel.refundSettingUiState.collectAsStateWithLifecycle()
    val lang = settings.languageCode

    var showLanguageSheet by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showLegalDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var showGstInfoDialog by remember { mutableStateOf(false) }
    var showCloudSyncDialog by remember { mutableStateOf(false) }
    var showDataProtectionDialog by remember { mutableStateOf(false) }
    var showAvatarRationale by remember { mutableStateOf(false) }
    var pendingCamUri by remember { mutableStateOf<Uri?>(null) }
    val firebaseUser by rememberFirebaseCurrentUser()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()
    val gstinDisplay = GstRegistrationValidator.formatSummary(
        hasGst = supplier?.hasGst ?: true,
        gstin = supplier?.gstin.orEmpty(),
        enrolmentId = supplier?.enrolmentId.orEmpty(),
        holderName = supplier?.supplierName.orEmpty()
    )
    // UI-only visibility toggle: hides the duplicate "Account Settings / Media Access & App Settings"
    // row from the Account menu while preserving the top-bar settings gear button, route, and features.
    val showDuplicateAccountSettingsRow = false

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.updateUserAvatar(uri) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok -> if (ok) pendingCamUri?.let { viewModel.updateUserAvatar(it) } }

    val camPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val out = DeviceActions.createCameraOutputUri(context)
            pendingCamUri = out
            cameraLauncher.launch(out)
        } else {
            viewModel.emitToast("Camera permission denied")
        }
    }

    if (showAvatarRationale) {
        AlertDialog(
            onDismissRequest = { showAvatarRationale = false },
            title = { Text("Update Profile Photo") },
            text = { Text("Choose a photo from your device gallery using Android Photo Picker or take a new photo with the camera.") },
            confirmButton = {
                Button(onClick = {
                    showAvatarRationale = false
                    avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Gallery") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAvatarRationale = false
                    camPermLauncher.launch(Manifest.permission.CAMERA)
                }) { Text("Camera") }
            }
        )
    }

    if (showLanguageSheet) {
        ModalBottomSheet(onDismissRequest = { showLanguageSheet = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    "Select Language / ভাষা নির্বাচন করুন",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
                AppStrings.supportedLanguages.forEach { appLang ->
                    val selected = settings.languageCode == appLang.code
                    ListTileRow(
                        title = "${appLang.nativeName} (${appLang.englishName})",
                        selected = selected,
                        onClick = {
                            viewModel.setLanguage(appLang.code)
                            showLanguageSheet = false
                        }
                    )
                }
            }
        }
    }

    if (showHelpDialog) {
        var inquiryText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            title = { Text("Help Center & Customer Inquiries") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${settings.businessName}\nPhone: ${settings.businessPhone}\nEmail: ${settings.businessEmail}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            DeviceActions.openWhatsAppBusiness(context, settings.businessPhone, "Support inquiry from ${settings.userName}")
                        }) { Text("WhatsApp") }
                        OutlinedButton(onClick = { DeviceActions.dialPhone(context, settings.businessPhone) }) { Text("Call") }
                        OutlinedButton(onClick = { DeviceActions.sendEmail(context, settings.businessEmail, "Support Request") }) { Text("Email") }
                    }
                    OutlinedTextField(
                        value = inquiryText,
                        onValueChange = { inquiryText = it },
                        label = { Text("Send message to Support") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    inquiries.take(2).forEach { inq ->
                        Surface(color = BackgroundSoft, shape = RoundedCornerShape(8.dp)) {
                            Column(modifier = Modifier.padding(8.dp).fillMaxWidth()) {
                                Text("Q: ${inq.message}", style = MaterialTheme.typography.bodySmall)
                                Text("A: ${inq.reply ?: "Support will reply shortly"}", style = MaterialTheme.typography.labelSmall, color = MagentaPrimary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (inquiryText.isNotBlank()) {
                            viewModel.sendInquiry(inquiryText, "In-App")
                            inquiryText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                ) { Text("Send") }
            },
            dismissButton = { TextButton(onClick = { showHelpDialog = false }) { Text("Close") } }
        )
    }

    if (showLegalDialog) {
        AlertDialog(
            onDismissRequest = { showLegalDialog = false },
            title = { Text("Legal, Privacy & Indian E-Commerce Compliance") },
            text = {
                Text(
                    "Platform: ${settings.businessName} (${settings.businessWebsite})\n\n" +
                        "• Data & Permissions: Camera, Photo Picker, Location, Microphone, and Notifications are requested strictly with user consent.\n" +
                        "• Seller Compliance: Supports GSTIN-registered businesses and eligible intra-state non-GST sellers via GST Enrolment ID (EID).\n" +
                        "• Contact Grievance Officer: ${settings.businessEmail} | ${settings.businessPhone}",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = { TextButton(onClick = { showLegalDialog = false }) { Text("OK") } }
        )
    }

    if (showGstInfoDialog) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showGstInfoDialog = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GstRegistrationCard(
                    supplier = supplier,
                    onSave = { category, holderName, gstin, enrolmentId ->
                        viewModel.saveGstRegistration(category, gstin, enrolmentId, holderName) { ok ->
                            if (ok) showGstInfoDialog = false
                        }
                    },
                    title = "GST Registration",
                    fixedBottomSaveButton = true,
                    modifier = Modifier.heightIn(max = 620.dp)
                )
                Surface(
                    color = SurfaceWhite,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    TextButton(
                        onClick = { showGstInfoDialog = false },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Close")
                    }
                }
            }
        }
    }

    if (showCloudSyncDialog) {
        FirebaseCloudSyncDialog(
            onDismiss = { showCloudSyncDialog = false },
            onMessage = { msg -> viewModel.emitToast(msg) }
        )
    }

    if (showDataProtectionDialog) {
        com.example.ui.components.DataProtectionAndSecurityDialog(
            onDismiss = { showDataProtectionDialog = false },
            onToast = { msg -> viewModel.emitToast(msg) }
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text(AppStrings.get(lang, "logout")) },
            text = { Text("Do you want to log out of ${settings.userName}'s session?") },
            confirmButton = {
                Button(
                    onClick = {
                        signOutFromFirebase(credentialManager, scope)
                        viewModel.setLoggedIn(false)
                        showLogoutDialog = false
                        viewModel.emitToast("Logged out")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) { Text("Logout") }
            },
            dismissButton = { TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteAccountDialog) {
        DeleteAccountConfirmationDialog(
            onDismiss = { showDeleteAccountDialog = false },
            onConfirmDelete = {
                showDeleteAccountDialog = false
                viewModel.deleteAccountAndPersonalData()
            }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(AppStrings.get(lang, "account"), fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search")
                    }
                    IconButton(onClick = onOpenCart) {
                        Icon(Icons.Outlined.ShoppingCart, contentDescription = "Cart")
                    }
                    // Visibility-only flag: keep underlying Account Settings screen and route intact.
                    val showAccountSettingsIcon = false
                    if (showAccountSettingsIcon) {
                        IconButton(
                            onClick = onOpenAccountSettings,
                            modifier = Modifier.testTag("account_settings_gear_button")
                        ) {
                            Icon(Icons.Outlined.Settings, contentDescription = "My Application Settings")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Profile Header
            item {
                Surface(color = SurfaceWhite, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        if (!settings.isLoggedIn) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("You are signed out", style = MaterialTheme.typography.titleMedium)
                                Button(
                                    onClick = { viewModel.setLoggedIn(true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                                ) { Text("Sign In") }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clickable { showAvatarRationale = true }
                                ) {
                                    if (!settings.userAvatarUri.isNullOrBlank()) {
                                        AsyncImage(
                                            model = settings.userAvatarUri,
                                            contentDescription = "Profile Photo",
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Surface(
                                            color = MagentaLightContainer,
                                            shape = CircleShape,
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Outlined.Person, contentDescription = null, tint = MagentaPrimary, modifier = Modifier.size(32.dp))
                                            }
                                        }
                                    }
                                    Surface(
                                        color = MagentaPrimary,
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .align(Alignment.BottomEnd)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Outlined.PhotoCamera, contentDescription = "Change Photo", tint = Color.White, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(settings.userName, style = MaterialTheme.typography.titleLarge)
                                    Text("ID: MRBS-CUST-8424 • ${settings.userPhone}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                                IconButton(onClick = onOpenAccountSettings) {
                                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Edit Account")
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Shortcut Card: Help Center
                        AccountShortcutCard(
                            icon = Icons.Outlined.HeadsetMic,
                            label = AppStrings.get(lang, "help_center"),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showHelpDialog = true }
                        )
                    }
                }
            }

            // Section: My Payments
            item { Spacer(modifier = Modifier.height(8.dp)) }
            item { SectionHeader(AppStrings.get(lang, "my_payments")) }
            item {
                val activeUpi = resellerBank?.upiIdDisplay?.takeIf { it.isNotBlank() } ?: settings.savedUpiId
                val accDisplay = (resellerBank?.accountNumberLast4 ?: settings.bankAccountLast4)
                    .takeUnless { it.isBlank() || it == "8424" }
                    ?.let { " • A/C ${com.example.data.repository.ResellerBankValidator.maskAccountNumber(it)}" }
                    .orEmpty()
                val subtitle = if (activeUpi.isBlank() && accDisplay.isBlank()) {
                    "Add bank account, IFSC & UPI for reseller payouts"
                } else {
                    "$activeUpi$accDisplay".removePrefix(" • ")
                }
                AccountMenuRow(
                    icon = Icons.Outlined.AccountBalance,
                    title = AppStrings.get(lang, "bank_upi"),
                    subtitle = subtitle,
                    badge = if (resellerBank != null) "Saved" else null,
                    onClick = onOpenResellerBankDetails,
                    testTag = "reseller_bank_menu_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.ReceiptLong,
                    title = AppStrings.get(lang, "payments_refunds"),
                    onClick = { viewModel.emitToast("All verified UPI & refund records are up to date") }
                )
            }

            // Section: My Activity
            item { Spacer(modifier = Modifier.height(8.dp)) }
            item { SectionHeader(AppStrings.get(lang, "my_activity")) }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Translate,
                    title = AppStrings.get(lang, "change_language"),
                    trailingText = AppStrings.supportedLanguages.find { it.code == lang }?.nativeName ?: "English",
                    onClick = { showLanguageSheet = true },
                    testTag = "change_language_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.FavoriteBorder,
                    title = AppStrings.get(lang, "wishlisted_products"),
                    onClick = { onOpenMyProducts(0) }
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Share,
                    title = AppStrings.get(lang, "shared_products"),
                    onClick = { onOpenMyProducts(1) }
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.StoreMallDirectory,
                    title = AppStrings.get(lang, "followed_shops"),
                    badge = AppStrings.get(lang, "new_badge"),
                    onClick = onOpenFollowedShops
                )
            }

            // Section: Others (Notice: Account Settings lives cleanly HERE, no standalone Settings outside Account)
            item { Spacer(modifier = Modifier.height(8.dp)) }
            item { SectionHeader(AppStrings.get(lang, "others")) }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Savings,
                    title = AppStrings.get(lang, "wallet_balance"),
                    subtitle = if (canUseDirectPayout) "Tap to transfer directly to linked Bank or UPI" else null,
                    trailingText = "₹${settings.walletBalanceInr.toInt()}",
                    onClick = {
                        if (canUseDirectPayout) {
                            onOpenCommerceControl()
                        } else {
                            viewModel.emitToast("Wallet Balance: ₹${settings.walletBalanceInr.toInt()}")
                        }
                    },
                    testTag = "wallet_balance_row"
                )
            }
            item {
                val supStatus = supplier?.verificationStatus ?: "Incomplete"
                AccountMenuRow(
                    icon = Icons.Outlined.Storefront,
                    title = AppStrings.get(lang, "become_supplier"),
                    badge = if (supStatus == "Verified") AppStrings.get(lang, "verified_badge") else AppStrings.get(lang, "incomplete_badge"),
                    onClick = onOpenSupplierOnboarding,
                    testTag = "become_supplier_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.LocalShipping,
                    title = AppStrings.get(lang, "delivery_partner"),
                    onClick = onOpenDeliveryPartner,
                    testTag = "delivery_partner_row"
                )
            }
            // "Public Product & Media Upload" menu option is hidden; all Camera, Gallery,
            // File Manager, and Video/Audio Publisher tools live inside Product Listing Studio.
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.PostAdd,
                    title = "Product Listing (Supplier & Seller Studio)",
                    subtitle = "Upload photos & videos, enter details & publish",
                    onClick = onOpenProductListing,
                    testTag = "product_listing_row"
                )
            }
            item {
                AccountToggleRow(
                    icon = Icons.Outlined.Inventory2,
                    title = "My Product",
                    subtitle = if (runtimeConfig.featureMyProductMode) {
                        "ON • Own inventory & direct shipping enabled"
                    } else {
                        "OFF • Own inventory mode disabled"
                    },
                    checked = runtimeConfig.featureMyProductMode,
                    enabled = settings.isLoggedIn,
                    onCheckedChange = { viewModel.setFeatureMyProductMode(it) },
                    rowTestTag = "account_my_product_toggle_row",
                    switchTestTag = "account_my_product_switch"
                )
            }
            item {
                AccountToggleRow(
                    icon = Icons.Outlined.Autorenew,
                    title = "Resell Product",
                    subtitle = if (runtimeConfig.featureResellMode) {
                        "ON • Supplier dropshipping & reseller margin enabled"
                    } else {
                        "OFF • Resell product mode disabled"
                    },
                    checked = runtimeConfig.featureResellMode,
                    enabled = settings.isLoggedIn,
                    onCheckedChange = { viewModel.setFeatureResellMode(it) },
                    rowTestTag = "account_resell_product_toggle_row",
                    switchTestTag = "account_resell_product_switch"
                )
            }
            item {
                AccountToggleRow(
                    icon = Icons.AutoMirrored.Outlined.AssignmentReturn,
                    title = "Product Refund",
                    subtitle = if (runtimeConfig.featureProductRefund) {
                        "ON • Customers can request refunds after delivery"
                    } else {
                        "OFF • ${com.example.data.repository.RefundEligibilityValidator.REFUNDS_DISABLED_MESSAGE_BN}"
                    },
                    secondarySubtitle = "Managed by store Owner/Admin",
                    checked = runtimeConfig.featureProductRefund,
                    enabled = settings.isLoggedIn && !refundSettingUi.isSaving,
                    onCheckedChange = { viewModel.setFeatureProductRefundEnabled(it) },
                    rowTestTag = "account_product_refund_list_toggle_row",
                    switchTestTag = "account_product_refund_list_switch"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Sell,
                    title = AppStrings.get(lang, "resell_dashboard"),
                    subtitle = "Resell products, share links, orders & profit balance",
                    onClick = onOpenResellDashboard,
                    testTag = "resell_dashboard_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.AccountBalanceWallet,
                    title = "Withdraw",
                    subtitle = "Dropship/Own-Stock, 3-party split, OTP release, COD & cache_v2",
                    badge = "v2",
                    onClick = onOpenCommerceControl,
                    testTag = "commerce_control_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Emergency,
                    title = "Emergency Service",
                    subtitle = "Business profile auth, biometric unlock, cloud recovery & priority support",
                    badge = "New",
                    iconTint = ErrorRed,
                    onClick = onOpenEmergencyService,
                    testTag = "emergency_service_menu_row"
                )
            }
            if (showDuplicateAccountSettingsRow) {
                item {
                    AccountMenuRow(
                        icon = Icons.Outlined.ManageAccounts,
                        title = AppStrings.get(lang, "account_settings"),
                        subtitle = "Media Access (Camera, Video, Audio, Gallery, Files) & App Settings",
                        onClick = onOpenAccountSettings,
                        testTag = "account_settings_row"
                    )
                }
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Receipt,
                    title = "GST Number",
                    subtitle = gstinDisplay,
                    showChevron = true,
                    onClick = { showGstInfoDialog = true },
                    testTag = "gst_number_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = "Change Brand Logo & App Icon",
                    subtitle = "Update app logo anytime from Camera, Gallery or File Manager",
                    onClick = onOpenLogoStudio,
                    testTag = "change_brand_logo_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Share,
                    title = AppStrings.get(lang, "social_media_platforms"),
                    subtitle = "Facebook, Instagram, WhatsApp, X, YouTube & Telegram",
                    onClick = onOpenSocialLinks,
                    testTag = "social_media_platforms_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = if (firebaseUser != null) Icons.Outlined.CloudDone else Icons.Outlined.CloudQueue,
                    title = if (lang == "bn") "ক্লাউড সিঙ্ক (Firebase)" else "Cloud Sync (Firebase)",
                    subtitle = if (firebaseUser != null) {
                        "Connected • ${firebaseUser?.email ?: firebaseUser?.uid.orEmpty()}"
                    } else {
                        "Sign in with Google for Firestore cloud sync"
                    },
                    badge = if (firebaseUser != null) "Connected" else "Google",
                    onClick = { showCloudSyncDialog = true },
                    testTag = "firebase_cloud_sync_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.VerifiedUser,
                    title = if (lang == "bn") "ব্যাকআপ, রিস্টোর ও নিরাপত্তা" else "Backup, Restore & Security",
                    subtitle = if (lang == "bn") "অটো ব্যাকআপ, সেফ মার্জ, ভার্সন হিস্টোরি ও রিমোট কনসেন্ট" else "Auto backup, safe merge, versions, one-click restore & access consent",
                    badge = "Safe",
                    onClick = { showDataProtectionDialog = true },
                    testTag = "data_protection_security_row"
                )
            }
            if (showWebsiteControl) {
                item {
                    AccountMenuRow(
                        icon = Icons.Outlined.AdminPanelSettings,
                        title = if (lang == "bn") "ওয়েবসাইট কন্ট্রোল ও মনিটরিং" else "Website Control & Monitoring",
                        subtitle = "Domain/SSL expiry, Bengali & English voice alerts, backups, GitHub deploy & 2FA",
                        badge = "Owner",
                        onClick = onOpenWebsiteControl,
                        testTag = "website_control_row"
                    )
                }
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.HealthAndSafety,
                    title = "AI Auto-Update & Self-Healing",
                    subtitle = "Admin AI chat updater, health diagnostics & rollback checkpoints",
                    badge = "Admin",
                    onClick = onOpenAdminConsole,
                    testTag = "ai_update_health_row"
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Stars,
                    title = AppStrings.get(lang, "credits"),
                    trailingText = "₹${settings.creditsBalanceInr.toInt()}",
                    onClick = { viewModel.emitToast("Available Credits: ₹${settings.creditsBalanceInr.toInt()}") }
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Gavel,
                    title = AppStrings.get(lang, "legal_policies"),
                    onClick = { showLegalDialog = true }
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.Logout,
                    title = AppStrings.get(lang, "logout"),
                    iconTint = ErrorRed,
                    onClick = { showLogoutDialog = true }
                )
            }
            item {
                AccountMenuRow(
                    icon = Icons.Outlined.DeleteForever,
                    title = AppStrings.get(lang, "delete_account"),
                    subtitle = "Permanently erase profile, orders, bank & UPI details",
                    iconTint = ErrorRed,
                    testTag = "delete_account_row",
                    onClick = { showDeleteAccountDialog = true }
                )
            }

            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp)
                ) {
                    Text("I ❤️ INDIA", style = MaterialTheme.typography.titleSmall, color = MagentaPrimary)
                    Text(
                        "${settings.businessName} • ${settings.businessWebsite}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun ListTileRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MagentaPrimary else TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(Icons.Filled.CheckCircle, contentDescription = "Selected", tint = MagentaPrimary)
        }
    }
}

@Composable
private fun AccountShortcutCard(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp, horizontal = 8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MagentaPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Surface(color = SurfaceWhite, modifier = Modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun AccountMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    trailingText: String? = null,
    iconTint: Color = TextPrimary,
    showChevron: Boolean = true,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Surface(
        color = SurfaceWhite,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                        if (badge != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(color = MagentaLightContainer, shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    badge,
                                    color = MagentaPrimary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
                if (trailingText != null) {
                    Text(trailingText, style = MaterialTheme.typography.labelLarge, color = MagentaPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                if (showChevron) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
            }
            HorizontalDivider(color = CardBorder, thickness = 0.6.dp)
        }
    }
}

@Composable
private fun AccountToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    rowTestTag: String,
    switchTestTag: String,
    secondarySubtitle: String? = null
) {
    Surface(
        color = SurfaceWhite,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTestTag)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) MagentaPrimary else TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = if (checked) SuccessContainer else ErrorRed.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = if (checked) "ON" else "OFF",
                                color = if (checked) SuccessGreen else ErrorRed,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (!secondarySubtitle.isNullOrBlank()) {
                        Text(
                            text = secondarySubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary.copy(alpha = 0.78f)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = checked,
                    enabled = enabled,
                    onCheckedChange = onCheckedChange,
                    modifier = Modifier.testTag(switchTestTag)
                )
            }
            HorizontalDivider(color = CardBorder, thickness = 0.6.dp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AccountSettingsScreen(
    viewModel: MainViewModel,
    focusSocialSection: Boolean = false,
    focusLogoSection: Boolean = false,
    onOpenPublicUpload: () -> Unit = {},
    onOpenAdminConsole: () -> Unit = {},
    onOpenWebsiteControl: () -> Unit = {},
    showWebsiteControl: Boolean = false,
    onOpenDeliveryPartner: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val supplier by viewModel.supplierProfile.collectAsStateWithLifecycle()
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    val inquiries by viewModel.inquiries.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val updateHistory by viewModel.updateHistory.collectAsStateWithLifecycle()
    val manualBuildStatus by viewModel.manualBuildStatus.collectAsStateWithLifecycle()
    val refundSettingUi by viewModel.refundSettingUiState.collectAsStateWithLifecycle()
    val ledgerEntries by viewModel.ledgerEntries.collectAsStateWithLifecycle()
    val splitConfig by viewModel.splitTaxConfig.collectAsStateWithLifecycle()
    val adminUnlocked by viewModel.adminController.adminUnlocked.collectAsStateWithLifecycle()
    val canViewFinancialReports = com.example.gstsplit.SplitAccessGuard.canReadAdminFinancials(
        role = com.example.gstsplit.SplitAccessRole.fromSession(adminUnlocked, settings.userRole),
        config = splitConfig
    )
    val healthSnapshot by viewModel.healthSnapshot.collectAsStateWithLifecycle()
    val mediaAssets by viewModel.mediaAssets.collectAsStateWithLifecycle()
    val gstinDisplay = GstRegistrationValidator.formatSummary(
        hasGst = supplier?.hasGst ?: true,
        gstin = supplier?.gstin.orEmpty(),
        enrolmentId = supplier?.enrolmentId.orEmpty(),
        holderName = supplier?.supplierName.orEmpty()
    )

    var bizName by remember(settings.businessName) { mutableStateOf(settings.businessName) }
    var bizPhone by remember(settings.businessPhone) { mutableStateOf(settings.businessPhone) }
    var bizEmail by remember(settings.businessEmail) { mutableStateOf(settings.businessEmail) }
    var feedUrlDraft by remember(settings.updateFeedUrl) { mutableStateOf(settings.updateFeedUrl) }
    var facebookDraft by remember(settings.facebookUrl) { mutableStateOf(settings.facebookUrl) }
    var instagramDraft by remember(settings.instagramUrl) { mutableStateOf(settings.instagramUrl) }
    var whatsappDraft by remember(settings.whatsappUrl) { mutableStateOf(settings.whatsappUrl) }
    var xTwitterDraft by remember(settings.xTwitterUrl) { mutableStateOf(settings.xTwitterUrl) }
    var youtubeDraft by remember(settings.youtubeUrl) { mutableStateOf(settings.youtubeUrl) }
    var telegramDraft by remember(settings.telegramUrl) { mutableStateOf(settings.telegramUrl) }
    var selectedShape by remember(settings.logoShape) { mutableStateOf(settings.logoShape) }
    var pendingLogoUri by remember { mutableStateOf<Uri?>(null) }
    var showNotifPermDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var showReviewChangesDialog by remember { mutableStateOf(false) }
    var showConfirmBuildDialog by remember { mutableStateOf(false) }
    var showConfirmUpdateCheckDialog by remember { mutableStateOf(false) }

    var pendingCamLogoUri by remember { mutableStateOf<Uri?>(null) }

    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingLogoUri = uri
            viewModel.updateBusinessLogo(uri, selectedShape)
        }
    }

    val logoFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingLogoUri = uri
            viewModel.updateBusinessLogo(uri, selectedShape)
        }
    }

    val logoCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingCamLogoUri
        pendingCamLogoUri = null
        if (ok && uri != null) {
            pendingLogoUri = uri
            viewModel.updateBusinessLogo(uri, selectedShape)
        }
    }

    val logoCamPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val out = DeviceActions.createCameraOutputUri(context)
            pendingCamLogoUri = out
            logoCameraLauncher.launch(out)
        } else {
            viewModel.emitToast("Camera permission denied. Enable Camera or pick from Gallery / File.")
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.emitToast(if (granted) "Push notifications enabled" else "Notifications permission denied")
    }

    if (showNotifPermDialog && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AlertDialog(
            onDismissRequest = { showNotifPermDialog = false },
            title = { Text("Enable Live Sale & Order Notifications") },
            text = { Text("Allow notifications for verified UPI/COD alerts, order updates, and Festival Live Sales.") },
            confirmButton = {
                Button(onClick = {
                    showNotifPermDialog = false
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Allow") }
            },
            dismissButton = { TextButton(onClick = { showNotifPermDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDeleteAccountDialog) {
        DeleteAccountConfirmationDialog(
            onDismiss = { showDeleteAccountDialog = false },
            onConfirmDelete = {
                showDeleteAccountDialog = false
                viewModel.deleteAccountAndPersonalData()
            }
        )
    }

    if (showReviewChangesDialog) {
        AlertDialog(
            onDismissRequest = { showReviewChangesDialog = false },
            icon = { Icon(Icons.Outlined.Description, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Review Pending Changes", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        ManualBuildStatus.BUILDING_EXPLANATION,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    HorizontalDivider(color = CardBorder)
                    if (manualBuildStatus.pendingChangesSummary.isEmpty()) {
                        Text("No pending changes listed.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        manualBuildStatus.pendingChangesSummary.forEach { change ->
                            Text("• $change", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Surface(
                        color = WarningAmber.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "No ZIP file, APK download, build, or deployment will start automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showReviewChangesDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                ) { Text("Close", color = Color.White) }
            }
        )
    }

    if (showConfirmBuildDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmBuildDialog = false },
            icon = { Icon(Icons.Outlined.Build, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Confirm Manual Build?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "You are about to manually trigger the approved build workflow (build-apk.yml on branch main).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        ManualBuildStatus.BUILDING_EXPLANATION,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        "This action requires a valid GitHub Actions token configured in Security Settings. Nothing will be auto-installed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarningAmber
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmBuildDialog = false
                        viewModel.confirmAndStartManualBuild()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.testTag("dialog_confirm_build_btn")
                ) { Text("Confirm & Build", color = Color.White) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmBuildDialog = false },
                    modifier = Modifier.testTag("dialog_cancel_build_btn")
                ) { Text("Cancel") }
            }
        )
    }

    if (showConfirmUpdateCheckDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmUpdateCheckDialog = false },
            icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MagentaPrimary) },
            title = { Text("Check Approved Update Feed?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This will read version metadata only from:\n$feedUrlDraft\n\nNo APK or ZIP file will be downloaded unless you confirm again in the update dialog.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmUpdateCheckDialog = false
                        viewModel.checkForAppUpdate(manual = true, overrideUrl = feedUrlDraft)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier.testTag("dialog_confirm_update_check_btn")
                ) { Text("Check Metadata", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmUpdateCheckDialog = false }) { Text("Cancel") }
            }
        )
    }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    LaunchedEffect(focusSocialSection, focusLogoSection) {
        when {
            focusLogoSection -> listState.animateScrollToItem(if (focusSocialSection) 8 else 7)
            focusSocialSection -> listState.animateScrollToItem(6)
        }
    }

    Scaffold(
        containerColor = BackgroundSoft,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("My Application Settings", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Organized Account Settings Menu (exact requested labels & order)
            item(key = "account_settings_ordered_menu") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("account_settings_ordered_menu_card")
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Account Settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MagentaPrimary,
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp)
                        )
                        OrderedSettingRow(
                            number = 1,
                            icon = Icons.Outlined.Receipt,
                            title = "GST Number",
                            subtitle = gstinDisplay,
                            onClick = { scope.launch { listState.animateScrollToItem(2) } },
                            testTag = "ordered_setting_gst_number"
                        )
                        HorizontalDivider(color = CardBorder, modifier = Modifier.padding(horizontal = 14.dp))
                        OrderedSettingRow(
                            number = 2,
                            icon = Icons.Outlined.PermMedia,
                            title = "Media Access",
                            subtitle = "Camera, Video, Audio, Gallery & Files",
                            onClick = { scope.launch { listState.animateScrollToItem(3) } },
                            testTag = "ordered_setting_media_access"
                        )
                        HorizontalDivider(color = CardBorder, modifier = Modifier.padding(horizontal = 14.dp))
                        OrderedSettingRow(
                            number = 3,
                            icon = Icons.Outlined.PostAdd,
                            title = "Supplier & Seller Studio (Media & Listing)",
                            subtitle = "Camera, Gallery, Files, Video/Audio Publisher & Drafts",
                            onClick = onOpenPublicUpload,
                            testTag = "ordered_setting_upload_publish"
                        )
                        HorizontalDivider(color = CardBorder, modifier = Modifier.padding(horizontal = 14.dp))
                        OrderedSettingRow(
                            number = 4,
                            icon = Icons.Outlined.ManageAccounts,
                            title = "Business Contact & Profile",
                            subtitle = "Manage business phone, email & profile",
                            onClick = { scope.launch { listState.animateScrollToItem(4) } },
                            testTag = "ordered_setting_business_contact"
                        )
                        HorizontalDivider(color = CardBorder, modifier = Modifier.padding(horizontal = 14.dp))
                        OrderedSettingRow(
                            number = 5,
                            icon = Icons.Outlined.Storefront,
                            title = "Business Name: Mahadev Rajlaxmi Biswas",
                            subtitle = "Official registered business name",
                            onClick = { scope.launch { listState.animateScrollToItem(4) } },
                            testTag = "ordered_setting_business_name"
                        )
                    }
                }
            }

            // Delivery Partner menu item (moved from Home Page into My Application Settings)
            item {
                Card(
                    onClick = onOpenDeliveryPartner,
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, MagentaPrimary.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("settings_delivery_partner_item")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MagentaLightContainer)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeliveryDining,
                                contentDescription = "Delivery Partner",
                                tint = MagentaPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Delivery Partner",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Open delivery partner dashboard & order dispatch",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = "Open Delivery Partner",
                            tint = MagentaPrimary
                        )
                    }
                }
            }

            // GST Registration (Businessman + GST Holder Name & Number | Student + Student Name & Enrolment ID)
            item {
                GstRegistrationCard(
                    supplier = supplier,
                    onSave = { category, holderName, gstin, enrolmentId ->
                        viewModel.saveGstRegistration(category, gstin, enrolmentId, holderName)
                    },
                    title = "GST Registration",
                    modifier = Modifier.testTag("settings_gst_number_card")
                )
            }

            // 0. Dedicated Upper-Left Media Access & Permissions (Camera, Video, Audio, Gallery, Files)
            item {
                MediaAccessPermissionsCard(
                    permCameraRequested = settings.permCameraRequested,
                    permMicRequested = settings.permMicRequested,
                    stagedCount = mediaAssets.count { it.productId == null },
                    onMarkPermissionRequested = { cam, mic ->
                        viewModel.markMediaPermissionRequested(camera = cam, mic = mic)
                    },
                    onStageUris = { uris, forced -> viewModel.stageMediaUris(uris, forced) },
                    onStageRecordedAudio = { viewModel.stageRecordedAudio(it) },
                    onShowMessage = { viewModel.emitToast(it) },
                    onOpenProductUpload = onOpenPublicUpload
                )
            }

            // 1. Editable Business Phone & Email
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Business Contact & Profile", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                        OutlinedTextField(value = bizName, onValueChange = { bizName = it }, label = { Text("Business Name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = bizPhone, onValueChange = { bizPhone = it }, label = { Text("Registered Phone Number") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = bizEmail, onValueChange = { bizEmail = it }, label = { Text("Business Email Address") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = { viewModel.updateBusinessContact(bizName, bizPhone, bizEmail) },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Save Business Contact") }
                    }
                }
            }

            // Product Refund ON/OFF (relocated from Product Listing Studio into Main Settings)
            item(key = "settings_product_refund_card") {
                val refundAccess = com.example.data.repository.ProductRbacPolicy.canMutateProductConfig(
                    isLoggedIn = settings.isLoggedIn,
                    userRole = settings.userRole,
                    ownerAccessEnabled = settings.showWebsiteControlFlag
                )
                val canToggleRefund = refundAccess is com.example.data.repository.ProductAccessDecision.Allowed
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(
                        if (runtimeConfig.featureProductRefund) 1.5.dp else 1.dp,
                        if (runtimeConfig.featureProductRefund) PinkToggleOnBorder else PinkToggleOffBorder
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_product_refund_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Product Refund",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (runtimeConfig.featureProductRefund) PinkToggleOnDark else PinkToggleOffText
                            )
                            if (refundSettingUi.isSaving) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = PinkToggleOn
                                    )
                                    Text(
                                        text = "Saving...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PinkToggleOnDark
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Controls whether product refund requests are enabled across the store, checkout, order management, and new listings. When OFF, refund actions are hidden and blocked.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        ProductRefundToggleRow(
                            refundEnabled = runtimeConfig.featureProductRefund,
                            enabled = canToggleRefund && !refundSettingUi.isSaving,
                            isLoading = refundSettingUi.isSaving,
                            onToggle = { viewModel.setFeatureProductRefundEnabled(it) },
                            testTag = "settings_product_refund_switch"
                        )
                        if (!runtimeConfig.featureProductRefund) {
                            Text(
                                text = com.example.data.repository.RefundEligibilityValidator.REFUNDS_DISABLED_MESSAGE_BN,
                                color = PinkToggleOnDark,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("settings_refund_disabled_bn_text")
                            )
                        }
                        if (!canToggleRefund) {
                            Text(
                                text = "Managed by store Owner/Admin",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        refundSettingUi.lastSuccessMessage?.let { msg ->
                            Surface(
                                color = SuccessContainer,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_product_refund_success")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Saved",
                                        tint = SuccessGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SuccessGreen,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        refundSettingUi.lastErrorMessage?.let { err ->
                            Surface(
                                color = ErrorRed.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_product_refund_error")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.WarningAmber,
                                        contentDescription = "Save error",
                                        tint = ErrorRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ErrorRed,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Social Media & Video Platforms (shown only when opened from the original Social Media & Video Platforms menu item)
            if (focusSocialSection) {
                item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("social_media_platforms_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "SOCIAL MEDIA & VIDEO PLATFORMS",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MagentaPrimary
                        )
                        Text(
                            "Account Settings • Please add your social media and video platform links in the designated spaces below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        SocialLinkField(
                            label = "1. Facebook",
                            placeholder = "Paste Your Link Here",
                            value = facebookDraft,
                            onValueChange = { facebookDraft = it },
                            onOpen = { DeviceActions.openSocialLink(context, facebookDraft, "https://www.facebook.com/") },
                            testTag = "social_facebook_input"
                        )
                        SocialLinkField(
                            label = "2. Instagram",
                            placeholder = "Paste Your Link Here",
                            value = instagramDraft,
                            onValueChange = { instagramDraft = it },
                            onOpen = { DeviceActions.openSocialLink(context, instagramDraft, "https://www.instagram.com/") },
                            testTag = "social_instagram_input"
                        )
                        SocialLinkField(
                            label = "3. WhatsApp",
                            placeholder = "Paste Your Link Here",
                            value = whatsappDraft,
                            onValueChange = { whatsappDraft = it },
                            onOpen = { DeviceActions.openWhatsAppLink(context, whatsappDraft, settings.businessPhone, "Hello!") },
                            testTag = "social_whatsapp_input"
                        )
                        SocialLinkField(
                            label = "4. X (Twitter)",
                            placeholder = "Paste Your Link Here",
                            value = xTwitterDraft,
                            onValueChange = { xTwitterDraft = it },
                            onOpen = { DeviceActions.openSocialLink(context, xTwitterDraft, "https://x.com/") },
                            testTag = "social_x_input"
                        )
                        SocialLinkField(
                            label = "5. YouTube",
                            placeholder = "Paste Your Link Here",
                            value = youtubeDraft,
                            onValueChange = { youtubeDraft = it },
                            onOpen = { DeviceActions.openSocialLink(context, youtubeDraft, "https://www.youtube.com/") },
                            testTag = "social_youtube_input"
                        )
                        SocialLinkField(
                            label = "6. Telegram",
                            placeholder = "Paste Your Link Here",
                            value = telegramDraft,
                            onValueChange = { telegramDraft = it },
                            onOpen = { DeviceActions.openSocialLink(context, telegramDraft, "https://t.me/") },
                            testTag = "social_telegram_input"
                        )

                        Button(
                            onClick = {
                                viewModel.updateSocialPlatformLinks(
                                    facebook = facebookDraft,
                                    instagram = instagramDraft,
                                    whatsapp = whatsappDraft,
                                    xTwitter = xTwitterDraft,
                                    youtube = youtubeDraft,
                                    telegram = telegramDraft
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_social_links_button")
                        ) {
                            Text("Save Social & Video Links", color = Color.White)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { DeviceActions.openSocialLink(context, facebookDraft, "https://www.facebook.com/") }, modifier = Modifier.weight(1f)) { Text("Facebook", maxLines = 1) }
                            OutlinedButton(onClick = { DeviceActions.openSocialLink(context, instagramDraft, "https://www.instagram.com/") }, modifier = Modifier.weight(1f)) { Text("Instagram", maxLines = 1) }
                            OutlinedButton(onClick = { DeviceActions.openWhatsAppLink(context, whatsappDraft, settings.businessPhone, "Hello!") }, modifier = Modifier.weight(1f)) { Text("WhatsApp", maxLines = 1) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { DeviceActions.openSocialLink(context, xTwitterDraft, "https://x.com/") }, modifier = Modifier.weight(1f)) { Text("X", maxLines = 1) }
                            OutlinedButton(onClick = { DeviceActions.openSocialLink(context, youtubeDraft, "https://www.youtube.com/") }, modifier = Modifier.weight(1f)) { Text("YouTube", maxLines = 1) }
                            OutlinedButton(onClick = { DeviceActions.openSocialLink(context, telegramDraft, "https://t.me/") }, modifier = Modifier.weight(1f)) { Text("Telegram", maxLines = 1) }
                        }
                    }
                }
            }
            }

            // 3. Media Upload Options & Public Product Publisher (Camera, Gallery, File Manager, Video, Audio)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("settings_media_upload_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "MEDIA UPLOAD & PUBLIC PRODUCT OPTIONS",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MagentaPrimary
                        )
                        Text(
                            "Enable and use Camera, Gallery, File Manager, Video Recording, and Audio Recording to capture or upload product media.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )

                        SwitchRow("Camera Access (Product Photos)", settings.mediaCameraEnabled) {
                            viewModel.setMediaOptionEnabled("camera", it)
                        }
                        SwitchRow("Gallery Access (Photos & Videos)", settings.mediaGalleryEnabled) {
                            viewModel.setMediaOptionEnabled("gallery", it)
                        }
                        SwitchRow("File Access (Documents, Images, Video & Audio)", settings.mediaFileManagerEnabled) {
                            viewModel.setMediaOptionEnabled("file_manager", it)
                        }
                        SwitchRow("Video Recording (With Audio)", settings.mediaVideoRecordEnabled) {
                            viewModel.setMediaOptionEnabled("video_record", it)
                        }
                        SwitchRow("Audio Recording (Microphone)", settings.mediaAudioRecordEnabled) {
                            viewModel.setMediaOptionEnabled("audio_record", it)
                        }

                        MediaUploadStudioCard(
                            assets = mediaAssets.filter { it.productId == null },
                            onStageUris = { uris, forced -> viewModel.stageMediaUris(uris, forced) },
                            onStageRecordedAudio = { viewModel.stageRecordedAudio(it) },
                            onUploadAll = { viewModel.uploadAllQueuedMedia() },
                            onCancelUpload = { viewModel.cancelMediaUpload(it) },
                            onRetryUpload = { viewModel.retryMediaUpload(it) },
                            onReplaceAsset = { id, newUri -> viewModel.replaceMediaAsset(id, newUri) },
                            onDeleteAsset = { viewModel.deleteMediaAsset(it) },
                            onShowMessage = { viewModel.emitToast(it) },
                            cameraEnabled = settings.mediaCameraEnabled,
                            galleryEnabled = settings.mediaGalleryEnabled,
                            fileManagerEnabled = settings.mediaFileManagerEnabled,
                            videoRecordEnabled = settings.mediaVideoRecordEnabled,
                            audioRecordEnabled = settings.mediaAudioRecordEnabled,
                            onConfirmPublishPublicly = { ids -> viewModel.confirmPublishMediaPublicly(ids) },
                            onMarkPermissionRequested = { cam, mic ->
                                viewModel.markMediaPermissionRequested(camera = cam, mic = mic)
                            }
                        )

                        Button(
                            onClick = onOpenPublicUpload,
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_open_public_upload_btn")
                        ) {
                            Icon(Icons.Outlined.Storefront, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("Open Product Listing Studio", color = Color.White)
                        }
                    }
                }
            }

            // 4. Business Logo & Custom App Icon Studio
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("logo_customization_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Business Logo & App Icon Customization", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            BusinessLogoView(
                                logoUri = pendingLogoUri?.toString() ?: settings.businessLogoUri,
                                shapeType = selectedShape,
                                size = 60.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Official Brand Logo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Select from Camera, Gallery, or File Manager anytime — updates immediately across app.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.markMediaPermissionRequested(camera = true, mic = false)
                                    val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        val out = DeviceActions.createCameraOutputUri(context)
                                        pendingCamLogoUri = out
                                        logoCameraLauncher.launch(out)
                                    } else {
                                        logoCamPermLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("select_logo_camera_btn")
                            ) { Text("Camera") }
                            OutlinedButton(
                                onClick = {
                                    logoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("select_logo_gallery_btn")
                            ) { Text("Gallery") }
                            OutlinedButton(
                                onClick = {
                                    logoFilePicker.launch(arrayOf("image/*"))
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("select_logo_file_btn")
                            ) { Text("Image File") }
                            TextButton(
                                onClick = {
                                    pendingLogoUri = null
                                    selectedShape = "CIRCLE"
                                    viewModel.resetBusinessLogo()
                                },
                                modifier = Modifier.heightIn(min = 48.dp).testTag("reset_logo_btn")
                            ) { Text("Reset Official") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("CIRCLE", "ROUNDED", "BADGE").forEach { sh ->
                                FilterChip(
                                    selected = selectedShape == sh,
                                    onClick = {
                                        selectedShape = sh
                                        viewModel.updateBusinessLogo(pendingLogoUri, sh)
                                    },
                                    label = { Text(sh) }
                                )
                            }
                        }
                        Button(
                            onClick = { viewModel.updateBusinessLogo(pendingLogoUri, selectedShape) },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Save & Apply Business Logo", color = Color.White) }

                        HorizontalDivider()
                        Text("Installed Launcher Icon Theme", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("DEFAULT" to "Ivory Crest", "FESTIVE" to "Festive Red", "ROYAL" to "Royal Plum").forEach { (preset, label) ->
                                FilterChip(
                                    selected = settings.launcherPreset == preset,
                                    onClick = { viewModel.applyAppLauncherPreset(preset) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Payment Settings ON/OFF
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Checkout Payment Controls", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                        SwitchRow("Cash on Delivery (COD)", settings.codEnabled) {
                            viewModel.setPaymentToggles(it, settings.onlinePaymentEnabled)
                        }
                        SwitchRow("UPI Payment (GPay / PhonePe / Paytm)", settings.onlinePaymentEnabled) {
                            viewModel.setPaymentToggles(settings.codEnabled, it)
                        }
                    }
                }
            }

            // 4. All 11 Notification & Sound Alert Toggles + Test Buttons
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Notification & Sound Alerts", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                TextButton(onClick = { showNotifPermDialog = true }) { Text("Enable OS Alerts") }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("CHIME", "BELL", "CLASSIC").forEach { tone ->
                                FilterChip(
                                    selected = settings.soundTone == tone,
                                    onClick = { viewModel.setSoundTone(tone) },
                                    label = { Text(tone) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                            OutlinedButton(onClick = { viewModel.testPaymentSound(isUpi = true) }, modifier = Modifier.weight(1f)) {
                                Text("Test UPI Sound", maxLines = 1)
                            }
                            OutlinedButton(onClick = { viewModel.testPaymentSound(isUpi = false) }, modifier = Modifier.weight(1f)) {
                                Text("Test COD Sound", maxLines = 1)
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                        SwitchRow("UPI Payment Sound Alerts", settings.upiSoundEnabled) { viewModel.setNotificationToggle("upi_sound", it) }
                        SwitchRow("Cash on Delivery Sound Alerts", settings.codSoundEnabled) { viewModel.setNotificationToggle("cod_sound", it) }
                        SwitchRow("Order Confirmation Notifications", settings.orderConfirmNotif) { viewModel.setNotificationToggle("order_confirm", it) }
                        SwitchRow("Dispatch & Delivery Notifications", settings.dispatchNotif) { viewModel.setNotificationToggle("dispatch", it) }
                        SwitchRow("Discount & Special Offer Alerts", settings.discountNotif) { viewModel.setNotificationToggle("discount", it) }
                        SwitchRow("Live Sale Notifications", settings.liveSaleNotif) { viewModel.setNotificationToggle("live_sale", it) }
                        SwitchRow("Live Video Notifications", settings.liveVideoNotif) { viewModel.setNotificationToggle("live_video", it) }
                        SwitchRow("YouTube Notifications", settings.youtubeNotif) { viewModel.setNotificationToggle("youtube", it) }
                        SwitchRow("Facebook Notifications", settings.facebookNotif) { viewModel.setNotificationToggle("facebook", it) }
                        SwitchRow("Instagram Notifications", settings.instagramNotif) { viewModel.setNotificationToggle("instagram", it) }
                        SwitchRow("Telegram & X Notifications", settings.telegramXNotif) { viewModel.setNotificationToggle("telegram_x", it) }
                    }
                }
            }


            // 6. Customer Inquiries & Call Center Replies
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Customer Inquiries & Call Center", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                        if (inquiries.isEmpty()) {
                            Text("No customer messages yet.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        } else {
                            inquiries.forEach { inq ->
                                var replyDraft by remember(inq.id, inq.reply) { mutableStateOf(inq.reply ?: "") }
                                Surface(color = BackgroundSoft, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("${inq.customerName} (${inq.channel})", style = MaterialTheme.typography.labelLarge, color = MagentaPrimary)
                                        Text(inq.message, style = MaterialTheme.typography.bodySmall)
                                        OutlinedTextField(
                                            value = replyDraft,
                                            onValueChange = { replyDraft = it },
                                            label = { Text("Official Reply") },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Button(
                                            onClick = {
                                                if (replyDraft.isNotBlank()) {
                                                    viewModel.replyToInquiry(inq, replyDraft.trim())
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary)
                                        ) {
                                            Text("Save Reply", color = Color.White)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 7. APK Updates & Release Manager (GitHub Actions + version.json)
            item {
                val signingFp = remember { viewModel.getAppSigningFingerprint() }
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("apk_update_manager_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("App Updates & Manual Build Control", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                        Text(
                            "Installed: v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE}) • ${BuildConfig.APPLICATION_ID}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Signing Cert SHA-256: ${signingFp.take(24)}...",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Surface(
                            color = MagentaLightContainer,
                            border = BorderStroke(1.dp, MagentaSoftBorder),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("manual_update_policy_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = "Manual update control active",
                                    tint = MagentaPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Manual Update Control Active • Automatic downloads, rebuilds, and installs are disabled.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MagentaPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        HorizontalDivider(color = CardBorder, modifier = Modifier.padding(vertical = 4.dp))

                        // Manual Build Confirmation Section
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Manual Build Approval",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            val (pillBg, pillFg) = when (manualBuildStatus.stage) {
                                ManualBuildStage.BUILD_COMPLETED -> SuccessContainer to SuccessGreen
                                ManualBuildStage.BUILD_FAILED -> ErrorRed.copy(alpha = 0.12f) to ErrorRed
                                ManualBuildStage.BUILDING,
                                ManualBuildStage.BUILD_CONFIRMED -> MagentaLightContainer to MagentaPrimary
                                ManualBuildStage.PENDING_APPROVAL,
                                ManualBuildStage.CHANGES_DETECTED -> WarningAmber.copy(alpha = 0.14f) to WarningAmber
                                else -> BackgroundSoft to TextSecondary
                            }
                            Surface(
                                color = pillBg,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("manual_build_stage_pill")
                            ) {
                                Text(
                                    text = manualBuildStatus.stage.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pillFg,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = ManualBuildStatus.BUILDING_EXPLANATION,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = manualBuildStatus.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                        if (manualBuildStatus.isBuildInProgress) {
                            LinearProgressIndicator(
                                progress = { (manualBuildStatus.progressPercent / 100f).coerceIn(0.05f, 1f) },
                                color = MagentaPrimary,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        manualBuildStatus.errorDetail?.let { err ->
                            Surface(
                                color = ErrorRed.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ErrorRed,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { showReviewChangesDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("review_changes_button")
                            ) {
                                Text("Review Changes", maxLines = 1)
                            }
                            if (manualBuildStatus.canCancelBuild) {
                                OutlinedButton(
                                    onClick = { viewModel.cancelManualBuild() },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("cancel_manual_build_button")
                                ) {
                                    Text("Cancel", color = ErrorRed, maxLines = 1)
                                }
                            }
                        }
                        Button(
                            onClick = { showConfirmBuildDialog = true },
                            enabled = manualBuildStatus.canConfirmBuild && !manualBuildStatus.isBuildInProgress,
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("confirm_build_button")
                        ) {
                            Text(
                                text = when (manualBuildStatus.stage) {
                                    ManualBuildStage.BUILDING,
                                    ManualBuildStage.BUILD_CONFIRMED -> "Building..."
                                    ManualBuildStage.BUILD_COMPLETED -> "Build Dispatched"
                                    else -> "Confirm & Build"
                                },
                                color = Color.White
                            )
                        }

                        HorizontalDivider(color = CardBorder, modifier = Modifier.padding(vertical = 4.dp))

                        OutlinedTextField(
                            value = feedUrlDraft,
                            onValueChange = { feedUrlDraft = it },
                            label = { Text("Approved GitHub Raw version.json URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.setUpdateFeedUrl(feedUrlDraft) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Save URL") }
                            OutlinedButton(
                                onClick = {
                                    feedUrlDraft = AppUpdateVerifier.DEFAULT_VERSION_JSON_URL
                                    viewModel.setUpdateFeedUrl(AppUpdateVerifier.DEFAULT_VERSION_JSON_URL)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Reset Default") }
                        }
                        Button(
                            onClick = { showConfirmUpdateCheckDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("check_updates_now_button")
                        ) {
                            val label = when (updateState) {
                                is AppUpdateState.Checking -> "Checking..."
                                is AppUpdateState.UpdateAvailable -> "Update Available • Review"
                                else -> "Check Approved Update Feed"
                            }
                            Text(label, color = Color.White)
                        }
                        val statusText = when (val st = updateState) {
                            is AppUpdateState.UpToDate -> "Status: Up to date (v${st.currentVersionName})"
                            is AppUpdateState.UpdateAvailable -> "Status: Update v${st.remote.versionName} (${st.remote.versionCode}) available — awaiting manual confirmation"
                            is AppUpdateState.Error -> "Status: ${st.message}"
                            else -> "Status: Manual mode ready (no automatic downloads)"
                        }
                        Text(statusText, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        if (updateHistory.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text("Recent Update Audit Log", style = MaterialTheme.typography.labelLarge)
                            updateHistory.take(3).forEach { rec ->
                                Text(
                                    "• v${rec.versionName} (${rec.versionCode}) — ${rec.status}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // 8. Double-Entry Financial Ledger & Tax Statement Export (Admin Only when adminOnlyReports is enabled)
            if (canViewFinancialReports) item {
                val isBalanced = FinancialLedgerCalculator.isBalanced(ledgerEntries)
                val totalDebits = ledgerEntries.filter { it.entryType == "DEBIT" }.sumOf { it.amountInr }
                val totalCredits = ledgerEntries.filter { it.entryType == "CREDIT" }.sumOf { it.amountInr }
                val totalGst = ledgerEntries.filter { it.accountType == "TAX_GST" }.sumOf { it.amountInr }
                val totalTcsTds = ledgerEntries.filter { it.accountType == "TAX_TCS_TDS" }.sumOf { it.amountInr }

                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("financial_ledger_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Financial Ledger & GST/TCS/TDS", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                            Surface(
                                color = if (isBalanced) SuccessContainer else Color(0xFFFEE2E2),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    if (isBalanced) "Balanced" else "Check",
                                    color = if (isBalanced) SuccessGreen else ErrorRed,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            "Debits: ₹${"%.2f".format(totalDebits)} • Credits: ₹${"%.2f".format(totalCredits)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "GST Tax Reserve: ₹${"%.2f".format(totalGst)} • TCS/TDS Reserve: ₹${"%.2f".format(totalTcsTds)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        OutlinedButton(
                            onClick = {
                                val csv = viewModel.exportFinancialLedgerCsv()
                                DeviceActions.shareText(context, "SUBHOM ( M R B ) MARKET Ledger CSV", csv)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Export Ledger CSV (${ledgerEntries.size} entries)")
                        }
                    }
                }
            }

            // 9. System Health & Automatic Error Recovery Monitor
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("system_health_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("System Health & Auto-Recovery", style = MaterialTheme.typography.titleMedium, color = MagentaPrimary)
                            Surface(
                                color = SuccessContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    if (healthSnapshot.isHealthy) "Healthy" else "Recovering",
                                    color = SuccessGreen,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(healthSnapshot.lastStatusMessage, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Auto-recovered events this session: ${healthSnapshot.recoveredCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        OutlinedButton(
                            onClick = { viewModel.runSystemHealthCheck() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_health_check_button")
                        ) {
                            Text("Run System Health & Storage Check")
                        }
                        if (showWebsiteControl) {
                            Button(
                                onClick = onOpenWebsiteControl,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("open_website_control_btn")
                            ) {
                                Text("Open Website Control & Monitoring", color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                        OutlinedButton(
                            onClick = onOpenAdminConsole,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("open_ai_admin_console_btn")
                        ) {
                            Text("Open AI Auto-Update & Health Console")
                        }
                    }
                }
            }

            if (runtimeConfig.customSettingsOptions.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("custom_ai_settings_card")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Custom AI Settings Options", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            runtimeConfig.customSettingsOptions.forEach { opt ->
                                Surface(
                                    color = MaterialTheme.colorScheme.background,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(opt.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        if (opt.subtitle.isNotBlank()) {
                                            Text(opt.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 10. Account Deactivation & Permanent Data Deletion
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("delete_account_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Account Deactivation & Data Deletion", style = MaterialTheme.typography.titleMedium, color = ErrorRed)
                        Text(
                            "Permanently deactivate your account and erase all personal details, orders, inquiries, bank & UPI info, and local files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Button(
                            onClick = { showDeleteAccountDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("delete_account_settings_btn")
                        ) {
                            Text("Delete Account & Personal Data", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteAccountConfirmationDialog(
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.DeleteForever, contentDescription = null, tint = ErrorRed) },
        title = { Text("Delete Account & Erase All Data") },
        text = {
            Text(
                "This will permanently deactivate your account and erase all personal details, " +
                    "saved addresses, orders, reviews, supplier/delivery profiles, inquiries, " +
                    "bank & UPI details, wallet ledger, social links, and local image/cache files. " +
                    "This action cannot be undone.",
                style = MaterialTheme.typography.bodySmall
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(containerColor = ErrorRed),
                modifier = Modifier.testTag("confirm_delete_account_btn")
            ) {
                Text("Delete Permanently", color = Color.White)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_delete_account_btn")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun SocialLinkField(
    label: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    onOpen: () -> Unit,
    testTag: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear $label", tint = TextSecondary)
                    }
                }
                IconButton(onClick = onOpen) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open $label", tint = MagentaPrimary)
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChanged,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = MagentaPrimary)
        )
    }
}

@Composable
private fun OrderedSettingRow(
    number: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MagentaLightContainer)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MagentaPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$number. $title",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = "Open $title",
            tint = TextSecondary
        )
    }
}
