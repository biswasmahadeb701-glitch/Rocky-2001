package com.example.media

import kotlin.math.roundToInt

data class ProductListingPricing(
    val basePriceInr: Double,
    val sellingPriceInr: Double,
    val discountPercent: Int
)

sealed class ProductListingValidation {
    data class Valid(
        val title: String,
        val category: String,
        val description: String,
        val pricing: ProductListingPricing,
        val stockQty: Int
    ) : ProductListingValidation()

    data class Invalid(val errorMessage: String) : ProductListingValidation()
}

object ProductListingValidator {

    fun validateForPublish(
        name: String,
        category: String,
        description: String,
        priceInput: String,
        discountPriceInput: String,
        stockInput: String,
        hasFailedUploads: Boolean
    ): ProductListingValidation {
        if (hasFailedUploads) {
            return ProductListingValidation.Invalid(
                "One or more media uploads failed. Please retry, replace, or remove failed files before publishing."
            )
        }
        val cleanName = name.trim()
        if (cleanName.isEmpty()) {
            return ProductListingValidation.Invalid("Please enter a Product Name.")
        }
        val cleanCategory = category.trim().ifEmpty { "General" }
        val basePrice = priceInput.trim().toDoubleOrNull()
        if (basePrice == null || basePrice <= 0.0) {
            return ProductListingValidation.Invalid("Please enter a valid Product Price greater than ₹0.")
        }
        val cleanDiscount = discountPriceInput.trim()
        val sellingPrice = if (cleanDiscount.isEmpty()) {
            basePrice
        } else {
            val parsedDiscount = cleanDiscount.toDoubleOrNull()
                ?: return ProductListingValidation.Invalid("Please enter a valid numeric Discount Price.")
            if (parsedDiscount <= 0.0) {
                return ProductListingValidation.Invalid("Discount Price must be greater than ₹0.")
            }
            if (parsedDiscount > basePrice) {
                return ProductListingValidation.Invalid("Discount Price cannot exceed Product Price.")
            }
            parsedDiscount
        }
        val stockQty = if (stockInput.trim().isEmpty()) {
            0
        } else {
            stockInput.trim().toIntOrNull()
                ?: return ProductListingValidation.Invalid("Please enter a valid numeric Stock Quantity.")
        }
        if (stockQty < 0) {
            return ProductListingValidation.Invalid("Stock Quantity cannot be negative.")
        }
        val discountPct = if (sellingPrice < basePrice) {
            (((basePrice - sellingPrice) / basePrice) * 100.0).roundToInt().coerceIn(1, 99)
        } else {
            0
        }
        return ProductListingValidation.Valid(
            title = cleanName,
            category = cleanCategory,
            description = description.trim().ifEmpty { cleanName },
            pricing = ProductListingPricing(
                basePriceInr = basePrice,
                sellingPriceInr = sellingPrice,
                discountPercent = discountPct
            ),
            stockQty = stockQty
        )
    }
}
