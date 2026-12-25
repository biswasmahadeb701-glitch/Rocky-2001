package com.example.data.repository

enum class GstUserCategory(val code: String, val label: String) {
    BUSINESSMAN("BUSINESSMAN", "Businessman"),
    STUDENT("STUDENT", "Student");

    companion object {
        fun fromSupplier(hasGst: Boolean, gstin: String, enrolmentId: String): GstUserCategory =
            when {
                !hasGst && enrolmentId.isNotBlank() -> STUDENT
                hasGst && gstin.isNotBlank() -> BUSINESSMAN
                !hasGst -> STUDENT
                else -> BUSINESSMAN
            }
    }
}

sealed interface GstValidationResult {
    data class Valid(
        val category: GstUserCategory,
        val holderName: String,
        val gstin: String,
        val enrolmentId: String
    ) : GstValidationResult

    data class Invalid(
        val fieldError: String,
        val field: String = "id" // "name" or "id"
    ) : GstValidationResult
}

object GstRegistrationValidator {
    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")
    private val ENROLMENT_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9/_-]{3,31}$")

    fun normalizeGstin(raw: String): String =
        raw.uppercase().filter { it.isLetterOrDigit() }.take(15)

    fun sanitizeEnrolmentId(raw: String): String =
        raw.uppercase().filter { it.isLetterOrDigit() || it == '/' || it == '-' || it == '_' }.take(32)

    fun sanitizeHolderName(raw: String): String =
        raw.replace(Regex("[<>\"';]"), "").take(80)

    fun validate(
        category: GstUserCategory,
        gstinInput: String,
        enrolmentIdInput: String,
        holderNameInput: String = ""
    ): GstValidationResult {
        val cleanName = sanitizeHolderName(holderNameInput).trim()
        return when (category) {
            GstUserCategory.BUSINESSMAN -> {
                val gstin = normalizeGstin(gstinInput)
                when {
                    cleanName.isNotEmpty() && cleanName.length < 2 ->
                        GstValidationResult.Invalid("Enter a valid GST Holder Name (min 2 characters).", field = "name")
                    gstin.isEmpty() ->
                        GstValidationResult.Invalid("GST Number is required for Businessman accounts.", field = "id")
                    gstin.length != 15 ->
                        GstValidationResult.Invalid("GST Number must be exactly 15 characters (e.g., 19AABCM1234F1Z5).", field = "id")
                    !GSTIN_REGEX.matches(gstin) ->
                        GstValidationResult.Invalid("Enter a valid 15-digit GSTIN format (e.g., 19AABCM1234F1Z5).", field = "id")
                    else -> GstValidationResult.Valid(
                        category = GstUserCategory.BUSINESSMAN,
                        holderName = cleanName,
                        gstin = gstin,
                        enrolmentId = ""
                    )
                }
            }
            GstUserCategory.STUDENT -> {
                val eid = sanitizeEnrolmentId(enrolmentIdInput)
                when {
                    cleanName.isNotEmpty() && cleanName.length < 2 ->
                        GstValidationResult.Invalid("Enter a valid Student Name (min 2 characters).", field = "name")
                    eid.isEmpty() ->
                        GstValidationResult.Invalid("Enrolment ID is required for Student accounts.", field = "id")
                    eid.length < 4 ->
                        GstValidationResult.Invalid("Enrolment ID must be at least 4 characters.", field = "id")
                    !ENROLMENT_REGEX.matches(eid) ->
                        GstValidationResult.Invalid("Use only letters, numbers, '/', '-', or '_' in Enrolment ID.", field = "id")
                    else -> GstValidationResult.Valid(
                        category = GstUserCategory.STUDENT,
                        holderName = cleanName,
                        gstin = "",
                        enrolmentId = eid
                    )
                }
            }
        }
    }

    fun validateWithRequiredName(
        category: GstUserCategory,
        holderNameInput: String,
        gstinInput: String,
        enrolmentIdInput: String
    ): GstValidationResult {
        val cleanName = sanitizeHolderName(holderNameInput).trim()
        if (cleanName.length < 2) {
            val label = if (category == GstUserCategory.BUSINESSMAN) "GST Holder Name" else "Student Name"
            return GstValidationResult.Invalid("$label is required (min 2 characters).", field = "name")
        }
        return validate(category, gstinInput, enrolmentIdInput, cleanName)
    }

    fun formatSummary(
        hasGst: Boolean,
        gstin: String,
        enrolmentId: String,
        holderName: String = ""
    ): String {
        val cleanGstin = gstin.trim()
        val cleanEid = enrolmentId.trim()
        val cleanName = holderName.trim()
        val namePart = if (cleanName.isNotEmpty()) "$cleanName • " else ""
        return when {
            hasGst && cleanGstin.isNotEmpty() -> "Businessman • ${namePart}GSTIN: $cleanGstin"
            !hasGst && cleanEid.isNotEmpty() -> "Student • ${namePart}Enrolment ID: $cleanEid"
            cleanGstin.isNotEmpty() -> "${namePart}GSTIN: $cleanGstin"
            cleanEid.isNotEmpty() -> "${namePart}Enrolment ID: $cleanEid"
            else -> "Not provided"
        }
    }
}
