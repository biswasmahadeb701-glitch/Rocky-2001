package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppPreferences
import com.example.data.local.CartItemEntity
import com.example.data.local.ProductDao
import com.example.data.local.ProductEntity
import com.example.data.local.SubhomDatabase
import com.example.data.repository.InventoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InventoryRepositoryTest {

    private lateinit var context: Context
    private lateinit var database: SubhomDatabase
    private lateinit var productDao: ProductDao
    private lateinit var repository: InventoryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, SubhomDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        productDao = database.productDao()
        repository = InventoryRepository(productDao)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `productDao inserts queries and deletes inventory items`() = runTest {
        val insertedId = productDao.insertProduct(
            ProductEntity(
                title = "Terracotta Craft Lamp",
                description = "Artisanal home decor",
                category = "Dropship Specials",
                supplierName = "Bankura Artisans",
                basePriceInr = 999.0,
                discountPercent = 20,
                sellingPriceInr = 799.0,
                stockQty = 8
            )
        )

        val list = productDao.getInventoryList()
        assertEquals(1, list.size)
        assertEquals("Terracotta Craft Lamp", list.first().title)

        val fetched = productDao.getProductById(insertedId)
        assertNotNull(fetched)

        productDao.deleteProduct(fetched!!)
        assertEquals(0, productDao.getInventoryList().size)
    }

    @Test
    fun `upsert updateStock and lowStock flow persist inventory accurately`() = runTest {
        val id = repository.upsertProduct(
            ProductEntity(
                title = "Jamdani Silk Saree",
                description = "Handloom festive saree",
                category = "Sarees & Ethnic",
                supplierName = "Biswas Looms",
                basePriceInr = 2500.0,
                discountPercent = 20,
                sellingPriceInr = 2000.0,
                stockQty = 12
            )
        )

        val saved = repository.getProduct(id)
        assertNotNull(saved)
        assertEquals(12, saved!!.stockQty)
        assertNull(saved.outOfStockSinceMillis)

        repository.updateStockQuantity(id, 3, nowMillis = 10_000L)
        val lowStock = repository.observeLowStockItems(threshold = 5).first()
        assertEquals(1, lowStock.size)
        assertEquals(3, lowStock.first().stockQty)
    }

    @Test
    fun `decrementStockForOrder and purgeExpiredOutOfStock enforce 48h rule`() = runTest {
        val t0 = 1_000_000L
        val id = repository.upsertProduct(
            ProductEntity(
                title = "Filigree Necklace",
                description = "Festive jewelry",
                category = "Jewelry & Accessories",
                supplierName = "Rajlakshi Studio",
                basePriceInr = 1500.0,
                discountPercent = 10,
                sellingPriceInr = 1350.0,
                stockQty = 2
            ),
            nowMillis = t0
        )

        val catalog = repository.inventoryItems.first()
        repository.decrementStockForOrder(
            cart = listOf(
                CartItemEntity(
                    productId = id,
                    productTitle = "Filigree Necklace",
                    unitPriceInr = 1350.0,
                    selectedVariant = "Gold",
                    quantity = 2
                )
            ),
            catalog = catalog,
            nowMillis = t0
        )

        val zeroed = repository.getProduct(id)
        assertNotNull(zeroed)
        assertEquals(0, zeroed!!.stockQty)
        assertEquals(t0, zeroed.outOfStockSinceMillis)

        // Not purged before 48h
        val purgedEarly = repository.purgeExpiredOutOfStock(nowMillis = t0 + InventoryRepository.TWO_DAYS_MILLIS - 1L)
        assertEquals(0, purgedEarly)

        // Purged after 48h
        val purgedAfter = repository.purgeExpiredOutOfStock(nowMillis = t0 + InventoryRepository.TWO_DAYS_MILLIS + 1L)
        assertEquals(1, purgedAfter)
        assertNull(repository.getProduct(id))
    }

    @Test
    fun `registerAccount persists user profile and delivery address`() = runTest {
        val prefs = AppPreferences(context)
        prefs.registerAccount(
            name = "Subhom Biswas",
            phone = "9073858424",
            email = "Biswasmhadeb701@gmail.com",
            address = "Park Street, Kolkata 700016"
        )
        val state = prefs.settingsFlow.first()
        assertTrue(state.isLoggedIn)
        assertEquals("Subhom Biswas", state.userName)
        assertEquals("Park Street, Kolkata 700016", state.savedDeliveryAddress)
    }
}
