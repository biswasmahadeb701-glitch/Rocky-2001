package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.FollowedShopEntity
import com.example.data.local.ProductEntity
import com.example.l10n.AppStrings
import com.example.ui.components.BusinessLogoView
import com.example.ui.components.CameraSearchResultsDialog
import com.example.ui.components.MediaAssetPreviewStrip
import com.example.ui.components.ProductGridCard
import com.example.ui.components.RemoteConfigSyncBadge
import com.example.ui.components.rememberCameraSearchLauncher
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SortOption
import com.example.util.DeviceActions
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenAccount: () -> Unit,
    onOpenMyProducts: () -> Unit,
    onOpenCart: () -> Unit,
    onOpenProductDetail: (Long) -> Unit,
    onOpenSupplierStudio: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWebsite: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val products by viewModel.filteredProducts.collectAsStateWithLifecycle()
    val cartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val inStockOnly by viewModel.inStockOnly.collectAsStateWithLifecycle()
    val intlOnly by viewModel.internationalOnly.collectAsStateWithLifecycle()
    val cameraSearchState by viewModel.cameraSearchState.collectAsStateWithLifecycle()
    val publicMedia by viewModel.publicMediaAssets.collectAsStateWithLifecycle()
    val runtimeConfig by viewModel.runtimeConfig.collectAsStateWithLifecycle()
    val remoteConfigSyncState by viewModel.remoteConfigSyncState.collectAsStateWithLifecycle()

    val lang = settings.languageCode
    var showSortMenu by remember { mutableStateOf(false) }
    var showMicRationale by remember { mutableStateOf(false) }
    var activeCampaignIndex by remember { mutableIntStateOf(0) }
    val launchCameraSearch = rememberCameraSearchLauncher { imageUri ->
        viewModel.searchProductsByImage(imageUri)
    }

    CameraSearchResultsDialog(
        state = cameraSearchState,
        onDismiss = { viewModel.clearCameraSearch() },
        onRetryNewPhoto = { launchCameraSearch() },
        onSelectProduct = { prodId ->
            viewModel.clearCameraSearch()
            products.find { it.id == prodId }?.let { viewModel.markViewed(it) }
            onOpenProductDetail(prodId)
        },
        onToggleWishlist = { viewModel.toggleWishlist(it) }
    )

    val campaigns = remember {
        listOf(
            "Durga Puja & Kali Puja Mega Sale" to "UP TO 90% OFF",
            "Poila Boishakh & Diwali Collection" to "FLAT 50-80% OFF",
            "Christmas & December Mega Sale" to "LIVE SALE • FREE SHIPPING",
            "Happy New Year Festive Export Deals" to "DOMESTIC & GLOBAL"
        )
    }

    var countdownSeconds by remember { mutableIntStateOf(14325) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            countdownSeconds = if (countdownSeconds > 0) countdownSeconds - 1 else 14325
            if (countdownSeconds % 7 == 0) {
                activeCampaignIndex = (activeCampaignIndex + 1) % campaigns.size
            }
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) viewModel.setSearchQuery(spoken)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            try {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak product name...")
                }
                voiceLauncher.launch(intent)
            } catch (_: Exception) {
                viewModel.emitToast("Voice search unavailable on this device")
            }
        } else {
            viewModel.emitToast("Microphone permission denied")
        }
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { showMicRationale = false },
            title = { Text("Voice Search Permission") },
            text = { Text("SUBHOM ( M R B ) MARKET uses the microphone only when you tap voice search to find products hands-free.") },
            confirmButton = {
                Button(onClick = {
                    showMicRationale = false
                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showMicRationale = false }) { Text("Not Now") }
            }
        )
    }

    val categories = listOf(
        "All", "Sarees & Ethnic", "Jewelry & Accessories", "Festive Specials", "International Export"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Brand Bar
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onOpenAccount)
                            .padding(vertical = 2.dp)
                            .testTag("account_header_button")
                    ) {
                        BusinessLogoView(
                            logoUri = settings.businessLogoUri,
                            shapeType = settings.logoShape,
                            size = 38.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = settings.businessName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${settings.businessWebsite} • ${settings.businessPhone}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenMyProducts,
                        modifier = Modifier.testTag("home_wishlist_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FavoriteBorder,
                            contentDescription = "My Products & Wishlist",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    BadgedBox(
                        badge = {
                            if (cartItems.isNotEmpty()) {
                                Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                    Text("${cartItems.sumOf { it.quantity }}", color = MaterialTheme.colorScheme.onPrimary)
                                }
                            }
                        }
                    ) {
                        IconButton(
                            onClick = onOpenCart,
                            modifier = Modifier.testTag("home_cart_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ShoppingCart,
                                contentDescription = "Cart",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Visibility-only flags: keep underlying components, sync logic, and settings route intact.
                    val showCloudSyncBadge = false
                    val showSettingsIcon = false

                    if (showCloudSyncBadge) {
                        RemoteConfigSyncBadge(
                            syncState = remoteConfigSyncState,
                            onManualSync = { viewModel.syncRemoteConfig(manual = true) }
                        )
                    }

                    if (showSettingsIcon) {
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("home_settings_gear_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "My Application Settings",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Search & Voice Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = {
                        Text(
                            AppStrings.get(lang, "search_hint"),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.primary)
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                            if (runtimeConfig.showVoiceSearch) {
                                IconButton(
                                    onClick = { showMicRationale = true },
                                    modifier = Modifier.testTag("voice_search_button")
                                ) {
                                    Icon(Icons.Outlined.Mic, contentDescription = "Voice Search", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (runtimeConfig.showCameraSearch) {
                                IconButton(
                                    onClick = launchCameraSearch,
                                    modifier = Modifier.testTag("camera_search_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.PhotoCamera,
                                        contentDescription = AppStrings.get(lang, "camera_search"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_input")
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 165.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            runtimeConfig.homepageSectionOrder.forEach { sectionId ->
                when (sectionId) {
                    com.example.system.HomeSectionId.HERO -> if (runtimeConfig.showHeroBanner) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            val (campTitle, campBadge) = campaigns[activeCampaignIndex]
                            val effectiveTitle = runtimeConfig.homepageBannerTitle.ifBlank { campTitle }
                            val effectiveSub = runtimeConfig.homepageBannerSubtitle.ifBlank { "Festival Mega Sale • Direct Factory Prices" }
                            val hrs = countdownSeconds / 3600
                            val mins = (countdownSeconds % 3600) / 60
                            val secs = countdownSeconds % 60

                            Card(
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                            ) {
                                Box(modifier = Modifier.height(166.dp)) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_festival_banner),
                                        contentDescription = "Festival Mega Sale Banner",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.horizontalGradient(
                                                    colors = listOf(
                                                        FestiveCrimson.copy(alpha = 0.90f),
                                                        FestiveCrimson.copy(alpha = 0.65f),
                                                        Color.Transparent
                                                    )
                                                )
                                            )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Surface(color = FestiveGold, shape = RoundedCornerShape(6.dp)) {
                                                Text(
                                                    text = campBadge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF4A0000),
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                            Surface(color = Color.Black.copy(alpha = 0.55f), shape = RoundedCornerShape(6.dp)) {
                                                Text(
                                                    text = String.format("Ends %02d:%02d:%02d", hrs, mins, secs),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = FestiveGoldSoft,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }

                                        Column {
                                            Text(effectiveTitle, style = MaterialTheme.typography.headlineSmall, color = Color.White)
                                            Text(effectiveSub, style = MaterialTheme.typography.bodySmall, color = FestiveGoldSoft)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    com.example.system.HomeSectionId.QUICK_ACTIONS -> if (runtimeConfig.showQuickActions) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                QuickActionPill(
                                    icon = Icons.Outlined.Chat,
                                    label = AppStrings.get(lang, "whatsapp_order"),
                                    container = SuccessContainer,
                                    tint = SuccessGreen,
                                    onClick = {
                                        DeviceActions.openWhatsAppLink(
                                            context,
                                            settings.whatsappUrl,
                                            settings.businessPhone,
                                            "Hello ${settings.businessName}, I want to inquire about orders & bulk pricing."
                                        )
                                    }
                                )
                                Surface(
                                    onClick = { onOpenWebsite("https://${settings.businessWebsite}") },
                                    color = FestiveGoldSoft,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("home_website_icon_btn")
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Language,
                                            contentDescription = "Open ${settings.businessWebsite}",
                                            tint = WarningAmber,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    com.example.system.HomeSectionId.CATEGORIES -> if (runtimeConfig.showCategories) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    categories.forEach { cat ->
                                        FilterChip(
                                            selected = selectedCategory == cat,
                                            onClick = { viewModel.setCategory(cat) },
                                            label = { Text(cat) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                            )
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box {
                                        OutlinedButton(
                                            onClick = { showSortMenu = true },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Icon(Icons.Outlined.Sort, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(sortOption.label, style = MaterialTheme.typography.labelMedium)
                                        }
                                        DropdownMenu(
                                            expanded = showSortMenu,
                                            onDismissRequest = { showSortMenu = false }
                                        ) {
                                            SortOption.entries.forEach { opt ->
                                                DropdownMenuItem(
                                                    text = { Text(opt.label) },
                                                    onClick = {
                                                        viewModel.setSortOption(opt)
                                                        showSortMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    FilterChip(
                                        selected = inStockOnly,
                                        onClick = { viewModel.setInStockOnly(!inStockOnly) },
                                        label = { Text("In Stock", style = MaterialTheme.typography.labelMedium) }
                                    )
                                    FilterChip(
                                        selected = intlOnly,
                                        onClick = { viewModel.setInternationalOnly(!intlOnly) },
                                        label = { Text("Global Ship", style = MaterialTheme.typography.labelMedium) }
                                    )
                                }
                            }
                        }
                    }

                    com.example.system.HomeSectionId.CATALOG -> {
                        if (publicMedia.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("home_public_media_showcase")
                                ) {
                                    Box(modifier = Modifier.padding(12.dp)) {
                                        MediaAssetPreviewStrip(
                                            assets = publicMedia,
                                            title = "Public Uploads & Product Media (${publicMedia.size})"
                                        )
                                    }
                                }
                            }
                        }

                        if (products.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 24.dp)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp)
                                    ) {
                                        Icon(Icons.Outlined.SearchOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text("No matching products found", style = MaterialTheme.typography.titleMedium)
                                        Text("Try clearing filters or add products in Seller Studio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        } else {
                            items(products, key = { it.id }) { product ->
                                ProductGridCard(
                                    product = product,
                                    onClick = {
                                        viewModel.markViewed(product)
                                        onOpenProductDetail(product.id)
                                    },
                                    onToggleWishlist = { viewModel.toggleWishlist(product) },
                                    onQuickShare = {
                                        viewModel.shareProduct(product)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    container: Color,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = container,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = tint)
        }
    }
}

@Composable
fun CategoriesScreen(
    viewModel: MainViewModel,
    onNavigateHomeWithCategory: (String) -> Unit
) {
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val categorySpecs = listOf(
        Triple("Sarees & Ethnic", "Handloom Jamdani, Tangail & Festive Wear", Icons.Outlined.Checkroom),
        Triple("Jewelry & Accessories", "Filigree Gold, Jhumkas & Bridal Sets", Icons.Outlined.Diamond),
        Triple("Festive Specials", "Curated Festive Combos & Gift Sets", Icons.Outlined.TrendingUp),
        Triple("International Export", "Global Shipping Ready Goods", Icons.Outlined.Public)
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundSoft)
    ) {
        item {
            Text(
                "Browse Categories",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                "Curated collections from verified GST & EID suppliers",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        items(categorySpecs) { (cat, subtitle, icon) ->
            val count = products.count { it.category == cat }
            Card(
                onClick = { onNavigateHomeWithCategory(cat) },
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Surface(
                        color = MagentaLightContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, tint = MagentaPrimary)
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cat, style = MaterialTheme.typography.titleMedium)
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Surface(color = BackgroundSoft, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "$count items",
                            style = MaterialTheme.typography.labelMedium,
                            color = MagentaPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MallScreen(
    viewModel: MainViewModel,
    onOpenProductDetail: (Long) -> Unit
) {
    val shops by viewModel.followedShops.collectAsStateWithLifecycle()
    val products by viewModel.allProducts.collectAsStateWithLifecycle()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundSoft)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MagentaPrimary),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Verified, contentDescription = null, tint = FestiveGold)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Subhom Verified Mall",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Direct verified brands, GST-registered businesses & artisan co-ops.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }
        }

        items(shops, key = { it.id }) { shop ->
            ShopRowCard(
                shop = shop,
                onToggleFollow = { viewModel.toggleShopFollow(shop) }
            )
        }

        item {
            Text(
                "Featured Mall Products",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        items(products.filter { it.supplierGstVerified }, key = { "mall_${it.id}" }) { p ->
            Card(
                onClick = {
                    viewModel.markViewed(p)
                    onOpenProductDetail(p.id)
                },
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, CardBorder),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(p.title, style = MaterialTheme.typography.titleSmall)
                        Text(p.supplierName, style = MaterialTheme.typography.bodySmall, color = MagentaPrimary)
                        Text("₹${p.sellingPriceInr.toInt()} • ${p.discountPercent}% off", style = MaterialTheme.typography.labelLarge)
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "View")
                }
            }
        }
    }
}

@Composable
private fun ShopRowCard(shop: FollowedShopEntity, onToggleFollow: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Surface(
                color = MagentaLightContainer,
                shape = CircleShape,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Storefront, contentDescription = null, tint = MagentaPrimary)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(shop.shopName, style = MaterialTheme.typography.titleSmall)
                    if (shop.isGstVerified) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Filled.Verified, contentDescription = "Verified", tint = MagentaPrimary, modifier = Modifier.size(15.dp))
                    }
                }
                Text("${shop.category} • ${shop.city}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Text("★ ${shop.rating} • ${shop.followersCount} followers", style = MaterialTheme.typography.labelSmall, color = SuccessGreen)
            }
            OutlinedButton(
                onClick = onToggleFollow,
                border = BorderStroke(1.dp, MagentaPrimary),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (shop.isFollowed) MagentaLightContainer else Color.Transparent,
                    contentColor = MagentaPrimary
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(if (shop.isFollowed) "Following" else "Follow")
            }
        }
    }
}
