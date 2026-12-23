package com.example.util

object PartnerDisplayFormatter {
    const val DEFAULT_PARTNER_NAME = "Mahadev Rajlaxmi Biswas"
    private const val LEGACY_PARTNER_NAME = "Subhom Express Kolkata"
    const val DEFAULT_PARTNER_BRANCH_LABEL = "(Export Kolkata)"
    const val ALL_INDIA_LABEL = "All India"

    fun normalizePartnerName(rawName: String): String {
        val trimmed = rawName.trim()
        return if (trimmed.isEmpty() || trimmed.equals(LEGACY_PARTNER_NAME, ignoreCase = true)) {
            DEFAULT_PARTNER_NAME
        } else {
            trimmed
        }
    }

    fun extractPinCodes(servicePincodes: String): String {
        return servicePincodes
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals(ALL_INDIA_LABEL, ignoreCase = true) }
            .joinToString(", ")
    }

    fun shouldShowAllIndia(servicePincodes: String): Boolean {
        return servicePincodes.contains(ALL_INDIA_LABEL, ignoreCase = true) ||
            servicePincodes.trim().isEmpty()
    }

    fun normalizeIfsc(raw: String): String {
        return raw.uppercase().filter { it.isLetterOrDigit() }.take(11)
    }

    fun filterBankAccountDigits(raw: String): String {
        return raw.filter { it.isDigit() }.take(18)
    }

    private val IFSC_REGEX = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")
    private val UPI_REGEX = Regex("^[A-Za-z0-9._-]{2,}@[A-Za-z0-9.-]{2,}$")

    /**
     * Validates optional payout fields when non-blank.
     * Returns a user-facing error message or null if valid.
     */
    fun validatePayoutDetails(
        upiId: String,
        ifscCode: String,
        bankAccountNumber: String
    ): String? {
        val cleanUpi = upiId.trim()
        if (cleanUpi.isNotEmpty() && !UPI_REGEX.matches(cleanUpi)) {
            return "Enter a valid UPI ID (e.g., name@upi)."
        }
        val cleanIfsc = normalizeIfsc(ifscCode)
        if (cleanIfsc.isNotEmpty() && !IFSC_REGEX.matches(cleanIfsc)) {
            return "Enter a valid 11-character IFSC code (e.g., SBIN0001234)."
        }
        val cleanAcc = filterBankAccountDigits(bankAccountNumber)
        if (cleanAcc.isNotEmpty() && cleanAcc.length < 9) {
            return "Bank Account Number must be at least 9 digits."
        }
        return null
    }
}
