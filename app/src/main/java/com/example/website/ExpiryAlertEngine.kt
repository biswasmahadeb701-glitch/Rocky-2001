package com.example.website

import com.example.data.local.WebsiteInfraEntity
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class ExpiryEvaluation(
    val infra: WebsiteInfraEntity,
    val daysRemaining: Int?,
    val matchedThreshold: Int?,
    val isExpired: Boolean,
    val dedupKey: String?,
    val messageEn: String,
    val messageBn: String,
    val urgencyLevel: String // "NONE", "INFO", "WARNING", "CRITICAL", "EXPIRED"
)

/**
 * Pure-Kotlin expiry calculation, threshold matching (30/15/7/3/1 days),
 * deduplication key generation, and bilingual Bengali/English voice alert copy.
 */
object ExpiryAlertEngine {
    val ALERT_THRESHOLDS_DESC = listOf(30, 15, 7, 3, 1, 0)
    private val ISO_DATE_REGEX = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

    fun computeDaysRemaining(expiryDateIso: String, nowMillis: Long = System.currentTimeMillis()): Int? {
        val match = ISO_DATE_REGEX.matchEntire(expiryDateIso.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31) return null

        val utc = TimeZone.getTimeZone("UTC")
        val target = Calendar.getInstance(utc).apply {
            isLenient = false
            clear()
            set(year, month - 1, day, 0, 0, 0)
        }
        val targetDay = try {
            target.timeInMillis / 86_400_000L
        } catch (_: IllegalArgumentException) {
            return null
        }

        val todayCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayUtc = Calendar.getInstance(utc).apply {
            clear()
            set(
                todayCal.get(Calendar.YEAR),
                todayCal.get(Calendar.MONTH),
                todayCal.get(Calendar.DAY_OF_MONTH),
                0, 0, 0
            )
        }
        val todayDay = todayUtc.timeInMillis / 86_400_000L
        return (targetDay - todayDay).toInt()
    }

    /**
     * Maps remaining days to the active alert tier (30, 15, 7, 3, 1, or 0 for expired).
     */
    fun matchThreshold(daysRemaining: Int): Int? = when {
        daysRemaining <= 0 -> 0
        daysRemaining <= 1 -> 1
        daysRemaining <= 3 -> 3
        daysRemaining <= 7 -> 7
        daysRemaining <= 15 -> 15
        daysRemaining <= 30 -> 30
        else -> null
    }

    fun evaluate(infra: WebsiteInfraEntity, nowMillis: Long = System.currentTimeMillis()): ExpiryEvaluation {
        val days = computeDaysRemaining(infra.expiryDateIso, nowMillis)
        if (days == null) {
            return ExpiryEvaluation(
                infra = infra,
                daysRemaining = null,
                matchedThreshold = null,
                isExpired = false,
                dedupKey = null,
                messageEn = "${infra.serviceName} (${infra.recordType}) expiry date not set yet.",
                messageBn = "${infra.serviceName} (${infra.recordType}) মেয়াদের তারিখ এখনো সেট করা হয়নি।",
                urgencyLevel = "NONE"
            )
        }
        val threshold = matchThreshold(days)
        val urgency = when {
            days <= 0 -> "EXPIRED"
            days <= 3 -> "CRITICAL"
            days <= 7 -> "WARNING"
            days <= 30 -> "INFO"
            else -> "NONE"
        }
        val dedup = threshold?.let { "${infra.id}_${it}_${infra.expiryDateIso.trim()}" }
        return ExpiryEvaluation(
            infra = infra,
            daysRemaining = days,
            matchedThreshold = threshold,
            isExpired = days <= 0,
            dedupKey = dedup,
            messageEn = formatEnglishVoiceAlert(infra.serviceName, infra.recordType, days),
            messageBn = formatBengaliVoiceAlert(infra.serviceName, infra.recordType, days),
            urgencyLevel = urgency
        )
    }

    fun formatBengaliVoiceAlert(serviceName: String, serviceType: String, daysRemaining: Int): String {
        val label = when (serviceType.uppercase(Locale.ROOT)) {
            "DOMAIN" -> "ডোমেইন"
            "HOSTING" -> "হোস্টিং"
            "SSL" -> "SSL সার্টিফিকেট"
            else -> "ডোমেইন বা হোস্টিং"
        }
        val bnDays = toBengaliDigits(daysRemaining.coerceAtLeast(0))
        return if (daysRemaining <= 0) {
            "সতর্কতা! আপনার ওয়েবসাইটের $label ($serviceName)-এর মেয়াদ শেষ হয়ে গেছে। দ্রুত রিনিউ করুন।"
        } else {
            "সতর্কতা! আপনার ওয়েবসাইটের $label ($serviceName)-এর মেয়াদ আর $bnDays দিন বাকি আছে। দ্রুত রিনিউ করুন।"
        }
    }

    fun formatEnglishVoiceAlert(serviceName: String, serviceType: String, daysRemaining: Int): String {
        val label = when (serviceType.uppercase(Locale.ROOT)) {
            "DOMAIN" -> "domain"
            "HOSTING" -> "hosting subscription"
            "SSL" -> "SSL certificate"
            else -> "domain or hosting subscription"
        }
        return if (daysRemaining <= 0) {
            "Warning! Your website $label ($serviceName) has expired. Please renew it immediately."
        } else {
            val dayWord = if (daysRemaining == 1) "day" else "days"
            "Warning! Your website $label ($serviceName) will expire in $daysRemaining $dayWord. Please renew it immediately."
        }
    }

    fun sampleBengaliAlert(days: Int = 3): String =
        "সতর্কতা! আপনার ওয়েবসাইটের ডোমেইন বা হোস্টিং-এর মেয়াদ আর ${toBengaliDigits(days)} দিন বাকি আছে। দ্রুত রিনিউ করুন।"

    fun sampleEnglishAlert(days: Int = 3): String =
        "Warning! Your website domain or hosting subscription will expire in $days days. Please renew it immediately."

    fun toBengaliDigits(number: Int): String {
        val map = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        return number.toString().map { ch ->
            if (ch in '0'..'9') map[ch - '0'] else ch
        }.joinToString("")
    }

    fun formatCountdownLabel(daysRemaining: Int?): String = when {
        daysRemaining == null -> "Date not set"
        daysRemaining < 0 -> "Expired ${-daysRemaining}d ago"
        daysRemaining == 0 -> "Expires today!"
        daysRemaining == 1 -> "1 day left"
        else -> "$daysRemaining days left"
    }
}
