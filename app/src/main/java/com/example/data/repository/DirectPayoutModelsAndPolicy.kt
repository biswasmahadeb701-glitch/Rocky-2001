package com.example.data.repository

import kotlin.math.roundToLong

enum class PayoutMethod(val code: String, val displayLabel: String) {
    BANK_TRANSFER("BANK_TRANSFER", "Bank Transfer"),
    UPI("UPI", "UPI");

    companion object {
        fun fromCode(raw: String): PayoutMethod =
            entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) } ?: UPI
    }
}

enum class PayoutStatus(val code: String, val displayLabel: String) {
    SUCCESS("SUCCESS", "Success"),
    PENDING("PENDING", "Pending"),
    FAILED("FAILED", "Failed");

    companion object {
        fun fromCode(raw: String): PayoutStatus = when (raw.trim().uppercase()) {
            "SUCCESS", "SUCCEEDED", "COMPLETED", "PROCESSED", "PAID" -> SUCCESS
            "PENDING", "PROCESSING", "QUEUED", "ACCEPTED", "INITIATED" -> PENDING
            else -> FAILED
        }
    }
}

enum class WalletMutationAction {
    NONE,
    DEDUCT,
    REFUND_REVERSAL
}

data class DirectPayoutRequestInput(
    val isLoggedIn: Boolean,
    val userRole: String,
    val amountInr: Double,
    val availableWalletBalanceInr: Double,
    val method: PayoutMethod,
    val hasSavedBankAccount: Boolean,
    val hasSavedUpiId: Boolean
)

sealed interface DirectPayoutValidationResult {
    data class Valid(
        val normalizedRole: String,
        val roundedAmountInr: Double,
        val method: PayoutMethod
    ) : DirectPayoutValidationResult

    data class Invalid(val reason: String) : DirectPayoutValidationResult
}

/**
 * Strict role-based access control and financial validation rules for Direct Fund Transfers.
 * Allowed ONLY for Public Users ("customer" / "public_user") and Resellers ("reseller").
 * Explicitly blocked for Admin, Owner, Super Admin, Staff, and all other roles.
 */
object DirectPayoutAccessPolicy {
    const val ROLE_PUBLIC_USER = "public_user"
    const val ROLE_CUSTOMER = "customer"
    const val ROLE_RESELLER = "reseller"
    const val MIN_TRANSFER_INR = 1.0

    private val ALLOWED_ROLES = setOf(ROLE_PUBLIC_USER, ROLE_CUSTOMER, ROLE_RESELLER)

    fun normalizedPayoutRole(rawRole: String?): String {
        val clean = rawRole?.trim()?.lowercase().orEmpty()
        return when (clean) {
            ROLE_PUBLIC_USER, ROLE_CUSTOMER -> ROLE_PUBLIC_USER
            ROLE_RESELLER -> ROLE_RESELLER
            else -> "restricted"
        }
    }

    fun roleDisplayLabel(rawRole: String?): String = when (normalizedPayoutRole(rawRole)) {
        ROLE_RESELLER -> "Reseller"
        ROLE_PUBLIC_USER -> "Public User"
        else -> "Restricted"
    }

    /**
     * Enables direct wallet-to-bank/UPI transfers strictly for signed-in Public Users and Resellers.
     * Admin, Owner, and all other roles always return false.
     */
    fun canUseDirectPayout(isLoggedIn: Boolean, userRole: String?): Boolean {
        if (!isLoggedIn) return false
        val clean = userRole?.trim()?.lowercase().orEmpty()
        return clean in ALLOWED_ROLES
    }

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun validateTransferRequest(input: DirectPayoutRequestInput): DirectPayoutValidationResult {
        if (!input.isLoggedIn) {
            return DirectPayoutValidationResult.Invalid("Please sign in to transfer wallet funds.")
        }
        if (!canUseDirectPayout(input.isLoggedIn, input.userRole)) {
            return DirectPayoutValidationResult.Invalid(
                "Direct fund transfers are available only for Public Users and Resellers."
            )
        }
        if (!input.amountInr.isFinite() || input.amountInr <= 0.0) {
            return DirectPayoutValidationResult.Invalid("Enter a valid transfer amount.")
        }
        val roundedAmount = round2(input.amountInr)
        if (roundedAmount < MIN_TRANSFER_INR) {
            return DirectPayoutValidationResult.Invalid("Minimum transfer amount is ₹1.")
        }
        val available = round2(input.availableWalletBalanceInr.coerceAtLeast(0.0))
        if (available <= 0.0) {
            return DirectPayoutValidationResult.Invalid("Your available wallet balance is ₹0.")
        }
        if (roundedAmount > available + 0.001) {
            return DirectPayoutValidationResult.Invalid(
                "Transfer amount exceeds your available wallet balance of ₹${"%.2f".format(available)}."
            )
        }
        when (input.method) {
            PayoutMethod.BANK_TRANSFER -> if (!input.hasSavedBankAccount) {
                return DirectPayoutValidationResult.Invalid(
                    "Save your Bank Account details above before transferring to a bank account."
                )
            }
            PayoutMethod.UPI -> if (!input.hasSavedUpiId) {
                return DirectPayoutValidationResult.Invalid(
                    "Save your UPI ID above before transferring via UPI."
                )
            }
        }
        return DirectPayoutValidationResult.Valid(
            normalizedRole = normalizedPayoutRole(input.userRole),
            roundedAmountInr = roundedAmount,
            method = input.method
        )
    }

    /**
     * Prevents double deductions and double refunds across payout state transitions.
     * - Deduct ONLY when a new payout is accepted (PENDING) or completed (SUCCESS).
     * - NEVER deduct on FAILED.
     * - Refund/reverse if a previously accepted PENDING payout later fails.
     */
    fun decideWalletMutationOnStatusChange(
        previousStatus: PayoutStatus?,
        newStatus: PayoutStatus
    ): WalletMutationAction = when {
        previousStatus == null && (newStatus == PayoutStatus.SUCCESS || newStatus == PayoutStatus.PENDING) ->
            WalletMutationAction.DEDUCT
        previousStatus == PayoutStatus.PENDING && newStatus == PayoutStatus.FAILED ->
            WalletMutationAction.REFUND_REVERSAL
        else -> WalletMutationAction.NONE
    }
}
