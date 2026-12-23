package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.example.R
import com.example.data.local.ProductEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.math.sqrt

enum class VisualMatchTier {
    EXACT_MATCH,
    SIMILAR_MATCH,
    NO_MATCH
}

data class VisualFeatureVector(
    val bins: DoubleArray,
    val avgBrightness: Double,
    val warmRatio: Double,
    val magentaRatio: Double,
    val darkRatio: Double,
    val summaryLabel: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VisualFeatureVector) return false
        return bins.contentEquals(other.bins) &&
            avgBrightness == other.avgBrightness &&
            summaryLabel == other.summaryLabel
    }

    override fun hashCode(): Int {
        var result = bins.contentHashCode()
        result = 31 * result + avgBrightness.hashCode()
        result = 31 * result + summaryLabel.hashCode()
        return result
    }
}

data class VisualProductMatch(
    val product: ProductEntity,
    val score: Double,
    val matchReason: String
)

data class VisualSearchResponse(
    val tier: VisualMatchTier,
    val detectedSummary: String,
    val matches: List<VisualProductMatch>,
    val errorMessage: String? = null
)

object VisualProductMatcher {

    private const val HIST_BINS = 18

    suspend fun searchByImageUri(
        context: Context,
        imageUri: Uri,
        catalog: List<ProductEntity>
    ): VisualSearchResponse = withContext(Dispatchers.IO) {
        if (catalog.isEmpty()) {
            return@withContext VisualSearchResponse(
                tier = VisualMatchTier.NO_MATCH,
                detectedSummary = "Catalog empty",
                matches = emptyList()
            )
        }

        val queryBitmap = decodeSampledBitmap(context, imageUri, 64, 64)
            ?: return@withContext VisualSearchResponse(
                tier = VisualMatchTier.NO_MATCH,
                detectedSummary = "Unreadable image",
                matches = emptyList(),
                errorMessage = "Could not read the selected image. Please try another photo."
            )

        val queryVector = extractVectorFromBitmap(queryBitmap)
        val uriHint = imageUri.toString().lowercase()

        val drawableVectorCache = mutableMapOf<Int, VisualFeatureVector?>()
        val scored = catalog.map { product ->
            val targetVector = resolveProductVector(context, product, drawableVectorCache)
            val visualScore = if (targetVector != null) {
                scoreSimilarity(queryVector, targetVector)
            } else {
                0.30
            }
            val keywordBoost = computeKeywordBoost(uriHint, product)
            val finalScore = (visualScore + keywordBoost).coerceIn(0.0, 0.99)
            val reason = when {
                finalScore >= 0.72 -> "Strong visual & color match (${(finalScore * 100).toInt()}%)"
                finalScore >= 0.45 -> "Visually similar tone & category (${(finalScore * 100).toInt()}%)"
                else -> "Closest catalog match (${(finalScore * 100).toInt()}%)"
            }
            VisualProductMatch(product = product, score = finalScore, matchReason = reason)
        }.sortedByDescending { it.score }

        val exactMatches = scored.filter { it.score >= 0.72 }
        if (exactMatches.isNotEmpty()) {
            return@withContext VisualSearchResponse(
                tier = VisualMatchTier.EXACT_MATCH,
                detectedSummary = queryVector.summaryLabel,
                matches = exactMatches
            )
        }

        val similarMatches = scored.filter { it.score >= 0.35 }.take(6)
        if (similarMatches.isNotEmpty()) {
            return@withContext VisualSearchResponse(
                tier = VisualMatchTier.SIMILAR_MATCH,
                detectedSummary = queryVector.summaryLabel,
                matches = similarMatches
            )
        }

        VisualSearchResponse(
            tier = VisualMatchTier.NO_MATCH,
            detectedSummary = queryVector.summaryLabel,
            matches = emptyList()
        )
    }

    fun scoreSimilarity(a: VisualFeatureVector, b: VisualFeatureVector): Double {
        val cosine = cosineSimilarity(a.bins, b.bins)
        val brightnessDiff = kotlin.math.abs(a.avgBrightness - b.avgBrightness)
        val warmDiff = kotlin.math.abs(a.warmRatio - b.warmRatio)
        val magentaDiff = kotlin.math.abs(a.magentaRatio - b.magentaRatio)
        val toneScore = (1.0 - (brightnessDiff * 0.45 + warmDiff * 0.30 + magentaDiff * 0.25)).coerceIn(0.0, 1.0)
        return (cosine * 0.72 + toneScore * 0.28).coerceIn(0.0, 1.0)
    }

    fun cosineSimilarity(a: DoubleArray, b: DoubleArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom <= 1e-9) 0.0 else (dot / denom).coerceIn(0.0, 1.0)
    }

    fun classifyMatchesForTest(
        query: VisualFeatureVector,
        candidates: List<Pair<ProductEntity, VisualFeatureVector>>
    ): VisualSearchResponse {
        if (candidates.isEmpty()) {
            return VisualSearchResponse(VisualMatchTier.NO_MATCH, query.summaryLabel, emptyList())
        }
        val scored = candidates.map { (product, vec) ->
            val score = scoreSimilarity(query, vec)
            VisualProductMatch(
                product = product,
                score = score,
                matchReason = "Visual match ${(score * 100).toInt()}%"
            )
        }.sortedByDescending { it.score }

        val exact = scored.filter { it.score >= 0.72 }
        if (exact.isNotEmpty()) {
            return VisualSearchResponse(VisualMatchTier.EXACT_MATCH, query.summaryLabel, exact)
        }
        val similar = scored.filter { it.score >= 0.35 }
        if (similar.isNotEmpty()) {
            return VisualSearchResponse(VisualMatchTier.SIMILAR_MATCH, query.summaryLabel, similar)
        }
        return VisualSearchResponse(VisualMatchTier.NO_MATCH, query.summaryLabel, emptyList())
    }

    private fun resolveProductVector(
        context: Context,
        product: ProductEntity,
        cache: MutableMap<Int, VisualFeatureVector?>
    ): VisualFeatureVector? {
        if (!product.customImageUri.isNullOrBlank()) {
            val bmp = decodeSampledBitmap(context, Uri.parse(product.customImageUri), 64, 64)
            if (bmp != null) return extractVectorFromBitmap(bmp)
        }
        val resId = when (product.drawableKey) {
            "jewelry" -> R.drawable.img_product_gold_jewelry
            "accessories" -> R.drawable.img_product_ethnic_accessories
            "banner" -> R.drawable.img_festival_banner
            else -> R.drawable.img_product_silk_saree
        }
        return cache.getOrPut(resId) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bmp = BitmapFactory.decodeResource(context.resources, resId, opts)
            bmp?.let { extractVectorFromBitmap(it) }
        }
    }

    private fun extractVectorFromBitmap(bitmap: Bitmap): VisualFeatureVector {
        val scaled = if (bitmap.width > 64 || bitmap.height > 64) {
            Bitmap.createScaledBitmap(bitmap, 64, 64, true)
        } else {
            bitmap
        }
        val bins = DoubleArray(HIST_BINS)
        val hsv = FloatArray(3)
        var brightnessSum = 0.0
        var warmCount = 0
        var magentaCount = 0
        var darkCount = 0
        val total = (scaled.width * scaled.height).coerceAtLeast(1)

        for (y in 0 until scaled.height) {
            for (x in 0 until scaled.width) {
                val pixel = scaled.getPixel(x, y)
                Color.colorToHSV(pixel, hsv)
                val hue = hsv[0]
                val sat = hsv[1]
                val value = hsv[2]
                brightnessSum += value

                if (value < 0.25f) darkCount++
                if (sat > 0.22f && (hue in 15f..60f)) warmCount++
                if (sat > 0.25f && (hue >= 290f || hue <= 15f)) magentaCount++

                val binIndex = when {
                    sat < 0.16f && value < 0.30f -> 15 // Dark neutral
                    sat < 0.16f && value < 0.72f -> 16 // Mid gray
                    sat < 0.16f -> 17 // Bright white/ivory
                    else -> ((hue / 360f) * 15f).toInt().coerceIn(0, 14)
                }
                bins[binIndex] += 1.0
            }
        }

        for (i in bins.indices) {
            bins[i] /= total.toDouble()
        }

        val warmRatio = warmCount.toDouble() / total
        val magentaRatio = magentaCount.toDouble() / total
        val darkRatio = darkCount.toDouble() / total
        val avgBrightness = brightnessSum / total

        val summary = buildString {
            when {
                magentaRatio >= 0.18 -> append("Crimson & Magenta Festive Tones")
                warmRatio >= 0.18 -> append("Gold & Warm Zari Tones")
                darkRatio >= 0.35 -> append("Classic Dark & Leather Tones")
                avgBrightness >= 0.72 -> append("Bright Ivory & Pearl Tones")
                else -> append("Balanced Multi-Tone Pattern")
            }
        }

        return VisualFeatureVector(
            bins = bins,
            avgBrightness = avgBrightness,
            warmRatio = warmRatio,
            magentaRatio = magentaRatio,
            darkRatio = darkRatio,
            summaryLabel = summary
        )
    }

    private fun computeKeywordBoost(uriHint: String, product: ProductEntity): Double {
        val tokens = (product.title + " " + product.category + " " + product.drawableKey)
            .lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 4 }
        val matched = tokens.count { uriHint.contains(it) }
        return (matched * 0.08).coerceAtMost(0.20)
    }

    private fun decodeSampledBitmap(context: Context, uri: Uri, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
            val inSampleSize = calculateInSampleSize(boundsOpts, reqW, reqH)
            val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun openStream(context: Context, uri: Uri): InputStream? {
        return when (uri.scheme) {
            "file" -> uri.path?.let { java.io.FileInputStream(it) }
            else -> context.contentResolver.openInputStream(uri)
        }
    }

    private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        val (height, width) = options.outHeight to options.outWidth
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
