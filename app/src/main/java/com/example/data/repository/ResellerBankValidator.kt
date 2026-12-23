package com.example.data.repository

data class ResellerBankFormInput(
    val accountHolderName: String,
    val ifscCode: String,
    val accountNumber: String,
    val confirmAccountNumber: String,
    val upiId: String
)

data class ResellerBankFieldErrors(
    val accountHolderNameError: String? = null,
    val ifscCodeError: String? = null,
    val accountNumberError: String? = null,
    val confirmAccountNumberError: String? = null,
    val upiIdError: String? = null
) {
    val hasErrors: Boolean
        get() = accountHolderNameError != null ||
            ifscCodeError != null ||
            accountNumberError != null ||
            confirmAccountNumberError != null ||
            upiIdError != null

    fun firstErrorMessage(): String? =
        accountHolderNameError
            ?: ifscCodeError
            ?: accountNumberError
            ?: confirmAccountNumberError
            ?: upiIdError
}

data class ValidatedResellerBankDetails(
    val accountHolderName: String,
    val ifscCode: String,
    val accountNumber: String,
    val accountNumberLast4: String,
    val upiId: String
)

sealed interface ResellerBankValidationResult {
    data class Valid(val details: ValidatedResellerBankDetails) : ResellerBankValidationResult
    data class Invalid(val errors: ResellerBankFieldErrors) : ResellerBankValidationResult
}

object ResellerBankValidator {
    private val HOLDER_NAME_REGEX = Regex("^[A-Za-z][A-Za-z .'-]{2,99}$")
    private val IFSC_REGEX = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")
    private val ACCOUNT_NUMBER_REGEX = Regex("^[0-9]{9,18}$")
    private val UPI_ID_REGEX = Regex("^[A-Za-z0-9._-]{2,256}@[A-Za-z][A-Za-z0-9.-]{1,63}$")

    fun sanitizeHolderName(raw: String): String =
        raw.filter { it.isLetter() || it == ' ' || it == '.' || it == '\'' || it == '-' }.take(100)

    fun normalizeIfsc(raw: String): String =
        raw.uppercase().filter { it.isLetterOrDigit() }.take(11)

    fun filterAccountDigits(raw: String): String =
        raw.filter { it.isDigit() }.take(18)

    fun sanitizeUpiId(raw: String): String =
        raw.trim().replace(" ", "").take(120)

    fun extractLast4(accountNumber: String): String {
        val digits = accountNumber.filter { it.isDigit() }
        return if (digits.length >= 4) digits.takeLast(4) else digits
    }

    /**
     * Masks an account number so only the last 4 digits are ever displayed publicly or in profile UI.
     */
    fun maskAccountNumber(accountOrLast4: String): String {
        val digits = accountOrLast4.filter { it.isDigit() }
        if (digits.isEmpty()) return "Not provided"
        val last4 = if (digits.length >= 4) digits.takeLast(4) else digits
        return "•••• •••• $last4"
    }

    fun validateAll(input: ResellerBankFormInput): ResellerBankValidationResult {
        val cleanHolder = input.accountHolderName.trim().replace(Regex("\\s+"), " ")
        val cleanIfsc = normalizeIfsc(input.ifscCode)
        val cleanAcc = filterAccountDigits(input.accountNumber)
        val cleanConfirmAcc = filterAccountDigits(input.confirmAccountNumber)
        val cleanUpi = sanitizeUpiId(input.upiId)

        val holderError = when {
            cleanHolder.isEmpty() -> "Bank Account Holder Name is required."
            !HOLDER_NAME_REGEX.matches(cleanHolder) -> "Enter a valid full name (at least 3 letters, no digits or symbols)."
            else -> null
        }

        val ifscError = when {
            cleanIfsc.isEmpty() -> "IFSC Code is required."
            !IFSC_REGEX.matches(cleanIfsc) -> "Enter a valid 11-character IFSC code (e.g., SBIN0001234)."
            else -> null
        }

        val accountError = when {
            cleanAcc.isEmpty() -> "Bank Account Number is required."
            !ACCOUNT_NUMBER_REGEX.matches(cleanAcc) -> "Bank Account Number must be 9 to 18 digits."
            else -> null
        }

        val confirmError = when {
            cleanConfirmAcc.isEmpty() -> "Please confirm your Bank Account Number."
            cleanConfirmAcc != cleanAcc -> "Account numbers do not match."
            else -> null
        }

        val upiError = when {
            cleanUpi.isEmpty() -> "UPI ID is required."
            !UPI_ID_REGEX.matches(cleanUpi) -> "Enter a valid UPI ID (e.g., yourname@okaxis)."
            else -> null
        }

        val errors = ResellerBankFieldErrors(
            accountHolderNameError = holderError,
            ifscCodeError = ifscError,
            accountNumberError = accountError,
            confirmAccountNumberError = confirmError,
            upiIdError = upiError
        )

        return if (errors.hasErrors) {
            ResellerBankValidationResult.Invalid(errors)
        } else {
            ResellerBankValidationResult.Valid(
                ValidatedResellerBankDetails(
                    accountHolderName = cleanHolder,
                    ifscCode = cleanIfsc,
                    accountNumber = cleanAcc,
                    accountNumberLast4 = extractLast4(cleanAcc),
                    upiId = cleanUpi
                )
            )
        }
    }
}
