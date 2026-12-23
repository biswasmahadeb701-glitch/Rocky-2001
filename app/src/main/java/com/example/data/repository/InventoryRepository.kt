package com.example.data.repository

import com.example.data.local.CartItemEntity
import com.example.data.local.ProductDao
import com.example.data.local.ProductEntity
import kotlinx.coroutines.flow.Flow

/**
 * Room-backed inventory repository backed by [ProductDao], managing catalog items,
 * stock counts, low-stock monitoring, and the 48-hour out-of-stock auto-removal lifecycle.
 */
class InventoryRepository(
    private val productDao: ProductDao
) {
    val inventoryItems: Flow<List<ProductEntity>> = productDao.observeInventory()

    suspend fun getInventorySnapshot(): List<ProductEntity> = productDao.getInventoryList()

    fun observeProduct(productId: Long): Flow<ProductEntity?> = productDao.observeProductById(productId)

    fun observeByCategory(category: String): Flow<List<ProductEntity>> =
        productDao.observeInventoryByCategory(category)

    fun observeLowStockItems(threshold: Int = 5): Flow<List<ProductEntity>> =
        productDao.observeLowStockProducts(threshold)

    suspend fun getProduct(productId: Long): ProductEntity? = productDao.getProductById(productId)

    suspend fun upsertProduct(product: ProductEntity, nowMillis: Long = System.currentTimeMillis()): Long {
        val normalized = if (product.stockQty <= 0) {
            product.copy(
                stockQty = 0,
                outOfStockSinceMillis = product.outOfStockSinceMillis ?: nowMillis
            )
        } else {
            product.copy(outOfStockSinceMillis = null)
        }
        return productDao.insertProduct(normalized)
    }

    suspend fun updateStockQuantity(
        productId: Long,
        newStockQty: Int,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val existing = productDao.getProductById(productId) ?: return
        val boundedStock = newStockQty.coerceAtLeast(0)
        productDao.updateProduct(
            existing.copy(
                stockQty = boundedStock,
                outOfStockSinceMillis = if (boundedStock == 0) {
                    existing.outOfStockSinceMillis ?: nowMillis
                } else {
                    null
                }
            )
        )
    }

    suspend fun decrementStockForOrder(
        cart: List<CartItemEntity>,
        catalog: List<ProductEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        for (item in cart) {
            catalog.find { it.id == item.productId }?.let { prod ->
                val newStock = (prod.stockQty - item.quantity).coerceAtLeast(0)
                productDao.updateProduct(
                    prod.copy(
                        stockQty = newStock,
                        outOfStockSinceMillis = if (newStock == 0) (prod.outOfStockSinceMillis ?: nowMillis) else null
                    )
                )
            }
        }
    }

    suspend fun purgeExpiredOutOfStock(nowMillis: Long = System.currentTimeMillis()): Int {
        val cutoffMillis = nowMillis - TWO_DAYS_MILLIS
        return productDao.purgeExpiredOutOfStockProducts(cutoffMillis)
    }

    suspend fun deleteProduct(product: ProductEntity) {
        productDao.deleteProduct(product)
    }

    suspend fun deleteProduct(productId: Long) {
        productDao.deleteProductById(productId)
    }

    companion object {
        const val TWO_DAYS_MILLIS: Long = 48L * 60L * 60L * 1000L
    }
}
