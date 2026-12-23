package com.example

import com.example.data.repository.GstRegistrationValidator
import com.example.data.repository.GstUserCategory
import com.example.data.repository.GstValidationResult
import org.junit.Assert.*
import org.junit.Test

class GstRegistrationUnitTest {

    @Test
    fun businessman_requiresValid15CharGstin() {
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.BUSINESSMAN, "", "") is GstValidationResult.Invalid
        )
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.BUSINESSMAN, "19AABCM1234", "") is GstValidationResult.Invalid
        )
        val valid = GstRegistrationValidator.validate(GstUserCategory.BUSINESSMAN, "19aabcm1234f1z5", "IGNORED")
        assertTrue(valid is GstValidationResult.Valid)
        val v = valid as GstValidationResult.Valid
        assertEquals(GstUserCategory.BUSINESSMAN, v.category)
        assertEquals("19AABCM1234F1Z5", v.gstin)
        assertEquals("", v.enrolmentId)
    }

    @Test
    fun student_requiresValidEnrolmentId() {
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.STUDENT, "", "") is GstValidationResult.Invalid
        )
        assertTrue(
            GstRegistrationValidator.validate(GstUserCategory.STUDENT, "", "12") is GstValidationResult.Invalid
        )
        val valid = GstRegistrationValidator.validate(GstUserCategory.STUDENT, "19AABCM1234F1Z5", "enr-2026/01")
        assertTrue(valid is GstValidationResult.Valid)
        val v = valid as GstValidationResult.Valid
        assertEquals(GstUserCategory.STUDENT, v.category)
        assertEquals("", v.gstin)
        assertEquals("ENR-2026/01", v.enrolmentId)
    }

    @Test
    fun formatSummary_displaysCorrectRoleLabel() {
        assertEquals(
            "Businessman • GSTIN: 19AABCM1234F1Z5",
            GstRegistrationValidator.formatSummary(true, "19AABCM1234F1Z5", "")
        )
        assertEquals(
            "Student • Enrolment ID: ENR-2026/01",
            GstRegistrationValidator.formatSummary(false, "", "ENR-2026/01")
        )
        assertEquals("Not provided", GstRegistrationValidator.formatSummary(true, "", ""))
    }
}
