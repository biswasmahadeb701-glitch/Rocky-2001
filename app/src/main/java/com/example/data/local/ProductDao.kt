package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Room Data Access Object (DAO) for the [ProductEntity] inventory table.
 * Provides methods for inserting, updating, deleting, and querying products.
 */
@Dao
interface ProductDao {

    @Query("SELECT * FROM products ORDER BY createdAtMillis DESC")
    fun observeInventory(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products ORDER BY createdAtMillis DESC")
    suspend fun getInventoryList(): List<ProductEntity>

    @Query("SELECT * FROM products WHERE category = :category ORDER BY createdAtMillis DESC")
    fun observeInventoryByCategory(category: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    fun observeProductById(id: Long): Flow<ProductEntity?>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: Long): ProductEntity?

    @Query("SELECT * FROM products WHERE stockQty <= :threshold ORDER BY stockQty ASC")
    fun observeLowStockProducts(threshold: Int = 5): Flow<List<ProductEntity>>

    @Query("SELECT COUNT(*) FROM products")
    suspend fun getProductCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProduct(product: ProductEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProducts(products: List<ProductEntity>)

    @Update
    suspend fun updateProduct(product: ProductEntity)

    @Delete
    suspend fun deleteProduct(product: ProductEntity)

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProductById(id: Long)

    @Query("UPDATE products SET refund_enabled = :refundEnabled WHERE id = :productId")
    suspend fun updateRefundEnabled(productId: Long, refundEnabled: Boolean)

    @Query(
        "UPDATE products SET source_mode = :sourceMode, source_type = :sourceType, is_active = :isActive WHERE id = :productId"
    )
    suspend fun updateSourceMode(productId: Long, sourceMode: String, sourceType: String, isActive: Boolean)

    @Query(
        "DELETE FROM products " +
            "WHERE stockQty <= 0 AND outOfStockSinceMillis IS NOT NULL AND outOfStockSinceMillis <= :cutoffMillis"
    )
    suspend fun purgeExpiredOutOfStockProducts(cutoffMillis: Long): Int
}
