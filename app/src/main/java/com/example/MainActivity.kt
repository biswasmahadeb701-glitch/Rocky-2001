package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.l10n.AppStrings
import com.example.system.RuntimeAppConfig
import com.example.ui.components.AppUpdateDialogHost
import com.example.ui.components.BusinessLogoView
import com.example.ui.components.ProductShareDialog
import com.example.ui.components.UpdateAvailableBanner
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.website.WebsiteControlViewModel
import kotlinx.coroutines.delay

sealed interface AppRoute {
    data object MainTabs : AppRoute
    data class ProductDetail(val productId: Long) : AppRoute
    data class MyProducts(val initialTab: Int = 0) : AppRoute
    data object Cart : AppRoute
    data object Account : AppRoute
    data class AccountSettings(
        val focusSocialSection: Boolean = false,
        val focusLogoSection: Boolean = false
    ) : AppRoute
    data object Supplier : AppRoute
    data object ProductListing : AppRoute
    data object DeliveryPartner : AppRoute
    data class ResellProduct(val productId: Long) : AppRoute
    data object ResellDashboard : AppRoute
    data object ResellerBankDetails : AppRoute
    data object CommerceControl : AppRoute
    data object EmergencyService : AppRoute
    data class AdminCommandAndHealth(val initialTab: Int = 0) : AppRoute
    data class WebsiteControlCenter(val initialTab: Int = 0) : AppRoute
    data class InAppWebView(val url: String, val title: String = "") : AppRoute
}

enum class MainTab(val titleKey: String) {
    HOME("nav_home"),
    CATEGORIES("nav_categories"),
    MALL("nav_mall"),
    VIDEO_FINDS("nav_video_finds"),
    ORDERS("nav_orders")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val runtimeConfig by vm.runtimeConfig.collectAsStateWithLifecycle()
            SubhomBazaarTheme(runtimeConfig = runtimeConfig) {
                SubhomBazaarRoot(vm = vm, runtimeConfig = runtimeConfig)
            }
        }
    }
}

@Composable
fun SubhomBazaarRoot(
    vm: MainViewModel = viewModel(),
    websiteVm: WebsiteControlViewModel = viewModel(),
    runtimeConfig: RuntimeAppConfig = RuntimeAppConfig()
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val canAccessWebsiteControl by websiteVm.canAccessWebsiteControl.collectAsStateWithLifecycle()
    val publicMaintenanceState by websiteVm.publicMaintenanceState.collectAsStateWithLifecycle()
    val shareTarget by vm.shareDialogProduct.collectAsStateWithLifecycle()
    val updateState by vm.updateState.collectAsStateWithLifecycle()
    val showUpdateDialog by vm.showUpdateDialog.collectAsStateWithLifecycle()

    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(850)
        showSplash = false
    }

    val backStack = remember { mutableStateListOf<AppRoute>(AppRoute.MainTabs) }
    var activeTab by remember { mutableStateOf(MainTab.HOME) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.syncRemoteConfig(manual = false)
                websiteVm.refreshPublicMaintenanceStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(settings.isLoggedIn, settings.websiteApiBaseUrl) {
        if (settings.isLoggedIn) {
            websiteVm.refreshRemoteFeatureFlags()
            vm.syncRemoteConfig(manual = false)
        } else {
            websiteVm.logoutSession("Signed out")
            backStack.clear()
            backStack.add(AppRoute.MainTabs)
            activeTab = MainTab.HOME
        }
    }

    LaunchedEffect(canAccessWebsiteControl) {
        if (!canAccessWebsiteControl) {
            websiteVm.logoutSession("Owner access disabled")
            backStack.removeAll { it is AppRoute.WebsiteControlCenter }
        }
    }

    fun pushRoute(route: AppRoute) {
        if (route is AppRoute.WebsiteControlCenter && !canAccessWebsiteControl) {
            return
        }
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
    }

    fun popRoute() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    val currentRoute = backStack.lastOrNull() ?: AppRoute.MainTabs

    if (backStack.size > 1) {
        BackHandler { popRoute() }
    }

    shareTarget?.let { target ->
        ProductShareDialog(
            product = target,
            supportPhone = settings.businessPhone,
            businessWebsite = settings.businessWebsite,
            facebookUrl = settings.facebookUrl,
            instagramUrl = settings.instagramUrl,
            whatsappUrl = settings.whatsappUrl,
            xTwitterUrl = settings.xTwitterUrl,
            telegramUrl = settings.telegramUrl,
            onDismiss = { vm.dismissShareDialog() },
            onShareRecorded = { vm.recordProductShare(target) }
        )
    }

    AppUpdateDialogHost(
        state = updateState,
        visible = showUpdateDialog,
        onDismiss = { vm.dismissUpdateDialog() },
        onUpdateNow = { remote -> vm.startAppUpdateDownload(remote) },
        onCancelDownload = { vm.cancelAppUpdateDownload() },
        onRetryCheck = { vm.checkForAppUpdate(manual = true) },
        onInstallApk = { file, remote -> vm.launchApkInstall(file, remote) },
        onOpenInstallPermissionSettings = {
            try {
                context.startActivity(vm.buildInstallPermissionSettingsIntent())
            } catch (_: Exception) {
                vm.emitToast("Please enable 'Install unknown apps' in Android Settings.")
            }
        }
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (!settings.isLoggedIn) {
            LoginGateScreen(
                businessName = runtimeConfig.loginHeaderText.ifBlank { settings.businessName },
                website = runtimeConfig.loginSubtitleText.ifBlank { settings.businessWebsite },
                logoUri = settings.businessLogoUri,
                logoShape = settings.logoShape,
                accountDeleted = settings.accountDeleted,
                onLoginSuccess = { name, contact ->
                    vm.loginWithDetails(name, contact)
                },
                onSignUpSuccess = { name, phone, email, address ->
                    vm.signUpWithDetails(name, phone, email, address)
                }
            )
        } else {
            when (currentRoute) {
                AppRoute.MainTabs -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val isWide = maxWidth >= 600.dp

                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.background,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            contentWindowInsets = WindowInsets.safeDrawing,
                            bottomBar = {
                                if (!isWide) {
                                    NavigationBar(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val selected = activeTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { activeTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = tabIcon(tab, selected),
                                                        contentDescription = AppStrings.get(settings.languageCode, tab.titleKey)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        AppStrings.get(settings.languageCode, tab.titleKey),
                                                        fontSize = 10.sp,
                                                        maxLines = 1
                                                    )
                                                },
                                                colors = NavigationBarItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                                ),
                                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (isWide) {
                                    NavigationRail(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxHeight()
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val selected = activeTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { activeTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = tabIcon(tab, selected),
                                                        contentDescription = AppStrings.get(settings.languageCode, tab.titleKey)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        AppStrings.get(settings.languageCode, tab.titleKey),
                                                        fontSize = 10.sp
                                                    )
                                                },
                                                colors = NavigationRailItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                                )
                                            )
                                        }
                                    }
                                }

                                Box(modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        if (settings.websiteMaintenanceMode || runtimeConfig.maintenanceMode) {
                                            Surface(
                                                color = WarningAmber,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("website_maintenance_banner")
                                            ) {
                                                Text(
                                                    text = "Maintenance: ${settings.websiteMaintenanceMessage}",
                                                    color = Color.White,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                        com.example.voicelock.PublicMaintenanceTimerBanner(
                                            publicState = publicMaintenanceState
                                        )
                                        UpdateAvailableBanner(
                                            state = updateState,
                                            onOpenDialog = { vm.openUpdateDialog() }
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            when (activeTab) {
                                                MainTab.HOME -> HomeScreen(
                                                    viewModel = vm,
                                                    onOpenAccount = { pushRoute(AppRoute.Account) },
                                                    onOpenMyProducts = { pushRoute(AppRoute.MyProducts(0)) },
                                                    onOpenCart = { pushRoute(AppRoute.Cart) },
                                                    onOpenProductDetail = { pushRoute(AppRoute.ProductDetail(it)) },
                                                    onOpenSupplierStudio = { pushRoute(AppRoute.Supplier) },
                                                    onOpenSettings = { pushRoute(AppRoute.AccountSettings(focusSocialSection = false)) },
                                                    onOpenWebsite = { url ->
                                                        pushRoute(
                                                            AppRoute.InAppWebView(
                                                                url = url,
                                                                title = settings.businessName
                                                            )
                                                        )
                                                    }
                                                )

                                                MainTab.CATEGORIES -> CategoriesScreen(
                                                    viewModel = vm,
                                                    onNavigateHomeWithCategory = { cat ->
                                                        vm.setCategory(cat)
                                                        activeTab = MainTab.HOME
                                                    }
                                                )

                                                MainTab.MALL -> MallScreen(
                                                    viewModel = vm,
                                                    onOpenProductDetail = { pushRoute(AppRoute.ProductDetail(it)) }
                                                )

                                                MainTab.VIDEO_FINDS -> VideoFindsScreen(
                                                    viewModel = vm,
                                                    onOpenProductDetail = { pushRoute(AppRoute.ProductDetail(it)) }
                                                )

                                                MainTab.ORDERS -> OrdersScreen(viewModel = vm)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                is AppRoute.ProductDetail -> {
                    ProductDetailScreen(
                        productId = currentRoute.productId,
                        viewModel = vm,
                        onBack = ::popRoute,
                        onBuyNowNavigateCart = { pushRoute(AppRoute.Cart) },
                        onResellClick = { pid -> pushRoute(AppRoute.ResellProduct(pid)) }
                    )
                }

                is AppRoute.MyProducts -> {
                    MyProductsScreen(
                        viewModel = vm,
                        initialTabIndex = currentRoute.initialTab,
                        onBack = ::popRoute,
                        onOpenSearch = {
                            backStack.clear()
                            backStack.add(AppRoute.MainTabs)
                            activeTab = MainTab.HOME
                        },
                        onOpenCart = { pushRoute(AppRoute.Cart) },
                        onOpenProductDetail = { pushRoute(AppRoute.ProductDetail(it)) }
                    )
                }

                AppRoute.Cart -> {
                    CartCheckoutScreen(
                        viewModel = vm,
                        onBack = ::popRoute,
                        onOrderPlaced = {
                            backStack.clear()
                            backStack.add(AppRoute.MainTabs)
                            activeTab = MainTab.ORDERS
                        }
                    )
                }

                AppRoute.Account -> {
                    AccountScreen(
                        viewModel = vm,
                        onBack = ::popRoute,
                        onOpenSearch = {
                            backStack.clear()
                            backStack.add(AppRoute.MainTabs)
                            activeTab = MainTab.HOME
                        },
                        onOpenCart = { pushRoute(AppRoute.Cart) },
                        onOpenMyProducts = { tab -> pushRoute(AppRoute.MyProducts(tab)) },
                        onOpenSupplierOnboarding = { pushRoute(AppRoute.Supplier) },
                        onOpenAccountSettings = { pushRoute(AppRoute.AccountSettings(focusSocialSection = false)) },
                        onOpenSocialLinks = { pushRoute(AppRoute.AccountSettings(focusSocialSection = true)) },
                        onOpenLogoStudio = { pushRoute(AppRoute.AccountSettings(focusLogoSection = true)) },
                        onOpenFollowedShops = {
                            backStack.clear()
                            backStack.add(AppRoute.MainTabs)
                            activeTab = MainTab.MALL
                        },
                        onOpenPublicUpload = { pushRoute(AppRoute.ProductListing) },
                        onOpenProductListing = { pushRoute(AppRoute.ProductListing) },
                        onOpenResellDashboard = { pushRoute(AppRoute.ResellDashboard) },
                        onOpenAdminConsole = { pushRoute(AppRoute.AdminCommandAndHealth(0)) },
                        onOpenWebsiteControl = { pushRoute(AppRoute.WebsiteControlCenter(0)) },
                        showWebsiteControl = canAccessWebsiteControl,
                        onOpenDeliveryPartner = { pushRoute(AppRoute.DeliveryPartner) },
                        onOpenResellerBankDetails = { pushRoute(AppRoute.ResellerBankDetails) },
                        onOpenCommerceControl = { pushRoute(AppRoute.CommerceControl) },
                        onOpenEmergencyService = { pushRoute(AppRoute.EmergencyService) }
                    )
                }

                is AppRoute.AccountSettings -> {
                    AccountSettingsScreen(
                        viewModel = vm,
                        focusSocialSection = currentRoute.focusSocialSection,
                        focusLogoSection = currentRoute.focusLogoSection,
                        onOpenPublicUpload = { pushRoute(AppRoute.ProductListing) },
                        onOpenAdminConsole = { pushRoute(AppRoute.AdminCommandAndHealth(1)) },
                        onOpenWebsiteControl = { pushRoute(AppRoute.WebsiteControlCenter(0)) },
                        showWebsiteControl = canAccessWebsiteControl,
                        onOpenDeliveryPartner = { pushRoute(AppRoute.DeliveryPartner) },
                        onBack = ::popRoute
                    )
                }

                is AppRoute.AdminCommandAndHealth -> {
                    AdminCommandAndHealthScreen(
                        viewModel = vm,
                        initialTab = currentRoute.initialTab,
                        onBack = ::popRoute
                    )
                }

                is AppRoute.WebsiteControlCenter -> {
                    if (canAccessWebsiteControl) {
                        WebsiteControlCenterScreen(
                            viewModel = websiteVm,
                            initialTab = currentRoute.initialTab,
                            onBack = ::popRoute,
                            onOpenProductListing = { pushRoute(AppRoute.ProductListing) },
                            onOpenOrders = {
                                backStack.clear()
                                backStack.add(AppRoute.MainTabs)
                                activeTab = MainTab.ORDERS
                            },
                            onOpenAiHealthConsole = { pushRoute(AppRoute.AdminCommandAndHealth(0)) },
                            onOpenWebsitePreview = { url ->
                                pushRoute(AppRoute.InAppWebView(url = url, title = settings.businessName))
                            }
                        )
                    } else {
                        LaunchedEffect(Unit) { popRoute() }
                    }
                }

                AppRoute.Supplier -> {
                    SupplierScreen(
                        viewModel = vm,
                        onBack = ::popRoute
                    )
                }

                AppRoute.ProductListing -> {
                    ProductListingScreen(
                        viewModel = vm,
                        onBack = ::popRoute,
                        onViewCatalog = {
                            backStack.clear()
                            backStack.add(AppRoute.MainTabs)
                            activeTab = MainTab.HOME
                        }
                    )
                }

                AppRoute.DeliveryPartner -> {
                    DeliveryPartnerScreen(
                        viewModel = vm,
                        onBack = ::popRoute
                    )
                }

                is AppRoute.ResellProduct -> {
                    ResellProductScreen(
                        productId = currentRoute.productId,
                        viewModel = vm,
                        onBack = ::popRoute,
                        onOpenDashboard = { pushRoute(AppRoute.ResellDashboard) },
                        onNavigateCart = { pushRoute(AppRoute.Cart) },
                        onOpenResellerBankDetails = { pushRoute(AppRoute.ResellerBankDetails) }
                    )
                }

                AppRoute.ResellDashboard -> {
                    ResellDashboardScreen(
                        viewModel = vm,
                        onBack = ::popRoute,
                        onOpenProductDetail = { pid -> pushRoute(AppRoute.ProductDetail(pid)) },
                        onOpenResellProduct = { pid -> pushRoute(AppRoute.ResellProduct(pid)) },
                        onOpenWithdrawAccount = { pushRoute(AppRoute.ResellerBankDetails) },
                        onOpenBankDetails = { pushRoute(AppRoute.ResellerBankDetails) }
                    )
                }

                AppRoute.ResellerBankDetails -> {
                    ResellerBankDetailsScreen(
                        viewModel = vm,
                        onBack = ::popRoute
                    )
                }

                AppRoute.CommerceControl -> {
                    CommerceControlScreen(
                        viewModel = vm,
                        onBack = ::popRoute,
                        onOpenBankDetails = { pushRoute(AppRoute.ResellerBankDetails) }
                    )
                }

                AppRoute.EmergencyService -> {
                    val liveBuilderState by vm.builderState.collectAsStateWithLifecycle()
                    EmergencyServiceScreen(
                        onBack = ::popRoute,
                        onOpenWebsiteControl = {
                            if (canAccessWebsiteControl) pushRoute(AppRoute.WebsiteControlCenter(0))
                        },
                        onOpenCommerceControl = { pushRoute(AppRoute.CommerceControl) },
                        builderState = liveBuilderState,
                        onToggleAutoBuilder = { vm.setAutoBuilderTriggerEnabled(it) },
                        onRunApplicationBuilder = { vm.triggerApplicationBuilder(triggerSource = "Owner Control") },
                        onRunUpdateVersionSync = { vm.executeUpdateVersionBuilders(triggerSource = "Update Version") }
                    )
                }

                is AppRoute.InAppWebView -> {
                    InAppWebViewScreen(
                        initialUrl = currentRoute.url,
                        screenTitle = currentRoute.title,
                        internalHost = settings.businessWebsite,
                        onBack = ::popRoute
                    )
                }
            }
        }

        // Branded Splash Overlay
        AnimatedVisibility(
            visible = showSplash,
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SurfaceWhite),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    BusinessLogoView(
                        logoUri = settings.businessLogoUri,
                        shapeType = settings.logoShape,
                        size = 92.dp
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = settings.businessName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MagentaPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = settings.businessWebsite,
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: MainTab, selected: Boolean) = when (tab) {
    MainTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
    MainTab.CATEGORIES -> if (selected) Icons.Filled.GridView else Icons.Outlined.GridView
    MainTab.MALL -> if (selected) Icons.Filled.Storefront else Icons.Outlined.Storefront
    MainTab.VIDEO_FINDS -> if (selected) Icons.Filled.PlayCircle else Icons.Outlined.PlayCircle
    MainTab.ORDERS -> if (selected) Icons.Filled.Inventory2 else Icons.Outlined.Inventory2
}

@Composable
private fun LoginGateScreen(
    businessName: String,
    website: String,
    logoUri: String?,
    logoShape: String,
    accountDeleted: Boolean,
    onLoginSuccess: (String, String) -> Unit,
    onSignUpSuccess: (String, String, String, String) -> Unit
) {
    var isSignUpMode by remember { mutableStateOf(false) }
    var name by remember(accountDeleted) { mutableStateOf(if (accountDeleted) "" else "Mahadeb Biswas") }
    var contact by remember(accountDeleted) { mutableStateOf(if (accountDeleted) "" else "9073858424") }
    var signUpEmail by remember(accountDeleted) { mutableStateOf(if (accountDeleted) "" else "Biswasmhadeb701@gmail.com") }
    var signUpAddress by remember(accountDeleted) { mutableStateOf(if (accountDeleted) "" else "Salt Lake Sector V, Kolkata 700091") }
    var otpSent by remember { mutableStateOf(false) }
    var otp by remember(accountDeleted) { mutableStateOf(if (accountDeleted) "" else "123456") }
    var validationError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                BusinessLogoView(logoUri = logoUri, shapeType = logoShape, size = 72.dp)
                Text(businessName, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                Text(website, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (accountDeleted) {
                    Surface(
                        color = SuccessContainer,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("account_deleted_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = "Account deleted",
                                tint = SuccessGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Account deactivated. All personal details and associated data have been permanently deleted.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SuccessGreen
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilterChip(
                        selected = !isSignUpMode,
                        onClick = {
                            isSignUpMode = false
                            otpSent = false
                            validationError = null
                        },
                        label = { Text("Login") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MagentaLightContainer,
                            selectedLabelColor = MagentaPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("auth_mode_login")
                    )
                    FilterChip(
                        selected = isSignUpMode,
                        onClick = {
                            isSignUpMode = true
                            otpSent = false
                            validationError = null
                        },
                        label = { Text("Sign Up") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MagentaLightContainer,
                            selectedLabelColor = MagentaPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("auth_mode_signup")
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; validationError = null },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = contact,
                    onValueChange = { contact = it; validationError = null },
                    label = { Text(if (isSignUpMode) "Mobile Number" else "Mobile Number or Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isSignUpMode) {
                    OutlinedTextField(
                        value = signUpEmail,
                        onValueChange = { signUpEmail = it; validationError = null },
                        label = { Text("Email Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = signUpAddress,
                        onValueChange = { signUpAddress = it },
                        label = { Text("Default Delivery Address (Optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (otpSent) {
                    OutlinedTextField(
                        value = otp,
                        onValueChange = { otp = it; validationError = null },
                        label = { Text("Enter 6-Digit Verification OTP") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        color = ErrorRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Button(
                    onClick = {
                        when {
                            name.isBlank() || contact.isBlank() -> {
                                validationError = "Please enter your name and mobile/email."
                            }
                            isSignUpMode && signUpEmail.isBlank() -> {
                                validationError = "Please enter your email address to create an account."
                            }
                            !otpSent -> {
                                otpSent = true
                                validationError = null
                            }
                            otp.length < 4 -> {
                                validationError = "Please enter at least 4 digits for OTP verification."
                            }
                            isSignUpMode -> {
                                onSignUpSuccess(
                                    name.trim(),
                                    contact.trim(),
                                    signUpEmail.trim(),
                                    signUpAddress.trim()
                                )
                            }
                            else -> {
                                onLoginSuccess(name.trim(), contact.trim())
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MagentaPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("login_continue_button")
                ) {
                    val btnLabel = when {
                        !otpSent && isSignUpMode -> "Send OTP & Create Account"
                        !otpSent -> "Send OTP & Continue"
                        isSignUpMode -> "Verify OTP & Sign Up"
                        else -> "Verify OTP & Login"
                    }
                    Text(btnLabel, color = Color.White)
                }
            }
        }
    }
}
