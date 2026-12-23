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
        val gstin: String,
        val enrolmentId: String
    ) : GstValidationResult

    data class Invalid(
        val fieldError: String
    ) : GstValidationResult
}

object GstRegistrationValidator {
    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")
    private val ENROLMENT_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9/_-]{3,31}$")

    fun normalizeGstin(raw: String): String =
        raw.uppercase().filter { it.isLetterOrDigit() }.take(15)

    fun sanitizeEnrolmentId(raw: String): String =
        raw.uppercase().filter { it.isLetterOrDigit() || it == '/' || it == '-' || it == '_' }.take(32)

    fun validate(
        category: GstUserCategory,
        gstinInput: String,
        enrolmentIdInput: String
    ): GstValidationResult {
        return when (category) {
            GstUserCategory.BUSINESSMAN -> {
                val gstin = normalizeGstin(gstinInput)
                when {
                    gstin.isEmpty() ->
                        GstValidationResult.Invalid("GST Number is required for Businessman accounts.")
                    gstin.length != 15 ->
                        GstValidationResult.Invalid("GST Number must be exactly 15 characters (e.g., 19AABCM1234F1Z5).")
                    !GSTIN_REGEX.matches(gstin) ->
                        GstValidationResult.Invalid("Enter a valid 15-digit GSTIN format (e.g., 19AABCM1234F1Z5).")
                    else -> GstValidationResult.Valid(
                        category = GstUserCategory.BUSINESSMAN,
                        gstin = gstin,
                        enrolmentId = ""
                    )
                }
            }
            GstUserCategory.STUDENT -> {
                val eid = sanitizeEnrolmentId(enrolmentIdInput)
                when {
                    eid.isEmpty() ->
                        GstValidationResult.Invalid("Enrolment ID is required for Student accounts.")
                    eid.length < 4 ->
                        GstValidationResult.Invalid("Enrolment ID must be at least 4 characters.")
                    !ENROLMENT_REGEX.matches(eid) ->
                        GstValidationResult.Invalid("Use only letters, numbers, '/', '-', or '_' in Enrolment ID.")
                    else -> GstValidationResult.Valid(
                        category = GstUserCategory.STUDENT,
                        gstin = "",
                        enrolmentId = eid
                    )
                }
            }
        }
    }

    fun formatSummary(hasGst: Boolean, gstin: String, enrolmentId: String): String {
        val cleanGstin = gstin.trim()
        val cleanEid = enrolmentId.trim()
        return when {
            hasGst && cleanGstin.isNotEmpty() -> "Businessman • GSTIN: $cleanGstin"
            !hasGst && cleanEid.isNotEmpty() -> "Student • Enrolment ID: $cleanEid"
            cleanGstin.isNotEmpty() -> "GSTIN: $cleanGstin"
            cleanEid.isNotEmpty() -> "Enrolment ID: $cleanEid"
            else -> "Not provided"
        }
    }
}
