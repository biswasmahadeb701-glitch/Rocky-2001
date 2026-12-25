package com.example

import com.example.data.repository.GstRegistrationValidator
import com.example.data.repository.GstUserCategory
import com.example.data.repository.GstValidationResult
import org.junit.Assert.*
import org.junit.Test

class GstRegistrationUnitTest {

    @Test
    fun businessman_requiresValidHolderNameAnd15CharGstin() {
        assertTrue(
            GstRegistrationValidator.validateWithRequiredName(
                GstUserCategory.BUSINESSMAN, "", "19AABCM1234F1Z5", ""
            ) is GstValidationResult.Invalid
        )
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.BUSINESSMAN, "", "") is GstValidationResult.Invalid
        )
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.BUSINESSMAN, "19AABCM1234", "") is GstValidationResult.Invalid
        )
        val valid = GstRegistrationValidator.validateWithRequiredName(
            GstUserCategory.BUSINESSMAN, "Mahadeb Biswas", "19aabcm1234f1z5", "IGNORED"
        )
        assertTrue(valid is GstValidationResult.Valid)
        val v = valid as GstValidationResult.Valid
        assertEquals(GstUserCategory.BUSINESSMAN, v.category)
        assertEquals("Mahadeb Biswas", v.holderName)
        assertEquals("19AABCM1234F1Z5", v.gstin)
        assertEquals("", v.enrolmentId)
    }

    @Test
    fun student_requiresValidStudentNameAndEnrolmentId() {
        assertTrue(
            GstRegistrationValidator.validateWithRequiredName(
                GstUserCategory.STUDENT, "A", "", "ENR-2026/01"
            ) is GstValidationResult.Invalid
        )
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.STUDENT, "", "") is GstValidationResult.Invalid
        )
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.STUDENT, "", "12") is GstValidationResult.Invalid
        )
        val valid = GstRegistrationValidator.validateWithRequiredName(
            GstUserCategory.STUDENT, "Subhom Biswas", "19AABCM1234F1Z5", "enr-2026/01"
        )
        assertTrue(valid is GstValidationResult.Valid)
        val v = valid as GstValidationResult.Valid
        assertEquals(GstUserCategory.STUDENT, v.category)
        assertEquals("Subhom Biswas", v.holderName)
        assertEquals("", v.gstin)
        assertEquals("ENR-2026/01", v.enrolmentId)
    }

    @Test
    fun formatSummary_displaysNamesAndDefaultsToNotProvided() {
        assertEquals(
            "Businessman • Mahadeb Biswas • GSTIN: 19AABCM1234F1Z5",
            GstRegistrationValidator.formatSummary(true, "19AABCM1234F1Z5", "", "Mahadeb Biswas")
        )
        assertEquals(
            "Student • Subhom Biswas • Enrolment ID: ENR-2026/01",
            GstRegistrationValidator.formatSummary(false, "", "ENR-2026/01", "Subhom Biswas")
        )
        val emptySummary = GstRegistrationValidator.formatSummary(true, "", "")
        assertEquals("Not provided", emptySummary)
    }
}
