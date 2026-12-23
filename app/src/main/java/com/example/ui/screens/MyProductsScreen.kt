package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.l10n.AppStrings
import com.example.ui.components.ProductGridCard
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyProductsScreen(
    viewModel: MainViewModel,
    initialTabIndex: Int = 0,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCart: () -> Unit,
    onOpenProductDetail: (Long) -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val lang = settings.languageCode

    var selectedTab by remember(initialTabIndex) { mutableIntStateOf(initialTabIndex.coerceIn(0, 2)) }
    var inStockOnly by remember { mutableStateOf(false) }

    val tabLabels = listOf(
        AppStrings.get(lang, "wishlist"),
        AppStrings.get(lang, "shared_products_tab"),
        AppStrings.get(lang, "recently_viewed_tab")
    )

    val dateFmt = remember { SimpleDateFormat("MMMM d", Locale.ENGLISH) }

    val groupedProducts = remember(products, selectedTab, inStockOnly, lang) {
        val filtered = products.filter { p ->
            val matchesTab = when (selectedTab) {
                0 -> p.isWishlisted
                1 -> p.isShared
                else -> p.isViewed
            }
            matchesTab && (!inStockOnly || p.stockQty > 0)
        }
        filtered.groupBy { p ->
            val ts = when (selectedTab) {
                1 -> p.sharedAtMillis ?: p.createdAtMillis
                2 -> p.viewedAtMillis ?: p.createdAtMillis
                else -> p.createdAtMillis
            }
            val dateLabel = dateFmt.format(Date(ts))
            when (selectedTab) {
                1 -> if (lang == "bn") "$dateLabel-তে শেয়ার করা হয়েছে" else "Shared on $dateLabel"
                2 -> if (lang == "bn") "$dateLabel-তে দেখা হয়েছে" else "Viewed on $dateLabel"
                else -> if (lang == "bn") "$dateLabel-তে সংরক্ষিত" else "Saved on $dateLabel"
            }
        }
    }

    Scaffold(
        containerColor = SurfaceWhite,
        topBar = {
            TopAppBar(
                title = { Text(AppStrings.get(lang, "my_products"), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("my_products_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                    IconButton(onClick = onOpenCart) {
                        Icon(Icons.Filled.ShoppingCart, contentDescription = "Cart")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceWhite)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(SurfaceWhite)
        ) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = SurfaceWhite,
                contentColor = MagentaPrimary,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = MagentaPrimary,
                        height = 3.dp
                    )
                }
            ) {
                tabLabels.forEachIndexed { idx, title ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = title,
                                fontSize = 13.sp,
                                fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Medium,
                                color = if (selectedTab == idx) MagentaPrimary else TextSecondary
                            )
                        },
                        modifier = Modifier.testTag("my_products_tab_$idx")
                    )
                }
            }

            // In-Stock Filter Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = AppStrings.get(lang, "in_stock_only"),
                    fontSize = 13.sp,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = inStockOnly,
                    onCheckedChange = { inStockOnly = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = MagentaPrimary),
                    modifier = Modifier.testTag("my_products_in_stock_switch")
                )
            }
            HorizontalDivider(color = CardBorder)

            if (groupedProducts.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No products in ${tabLabels[selectedTab]} yet.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 165.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    groupedProducts.forEach { (dateHeader, itemsList) ->
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = dateHeader,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = TextSecondary,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                            )
                        }
                        items(itemsList, key = { "${selectedTab}_${it.id}" }) { product ->
                            ProductGridCard(
                                product = product,
                                onClick = {
                                    viewModel.markViewed(product)
                                    onOpenProductDetail(product.id)
                                },
                                onToggleWishlist = { viewModel.toggleWishlist(product) },
                                onQuickShare = { viewModel.shareProduct(product) }
                            )
                        }
                    }
                }
            }
        }
    }
}
