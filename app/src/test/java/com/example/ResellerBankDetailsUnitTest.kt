package com.example

import com.example.data.repository.ResellerBankFormInput
import com.example.data.repository.ResellerBankValidationResult
import com.example.data.repository.ResellerBankValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResellerBankDetailsUnitTest {

    @Test
    fun validBankDetailsPassAndExtractLast4() {
        val result = ResellerBankValidator.validateAll(
            ResellerBankFormInput(
                accountHolderName = "Mahadeb Biswas",
                ifscCode = "sbin0001234",
                accountNumber = "123456789012",
                confirmAccountNumber = "123456789012",
                upiId = "mahadeb.biswas@okaxis"
            )
        )
        assertTrue(result is ResellerBankValidationResult.Valid)
        val details = (result as ResellerBankValidationResult.Valid).details
        assertEquals("Mahadeb Biswas", details.accountHolderName)
        assertEquals("SBIN0001234", details.ifscCode)
        assertEquals("123456789012", details.accountNumber)
        assertEquals("9012", details.accountNumberLast4)
        assertEquals("mahadeb.biswas@okaxis", details.upiId)
    }

    @Test
    fun emptyRequiredFieldsReturnErrorsForEveryField() {
        val result = ResellerBankValidator.validateAll(
            ResellerBankFormInput("", "", "", "", "")
        )
        assertTrue(result is ResellerBankValidationResult.Invalid)
        val errors = (result as ResellerBankValidationResult.Invalid).errors
        assertNotNull(errors.accountHolderNameError)
        assertNotNull(errors.ifscCodeError)
        assertNotNull(errors.accountNumberError)
        assertNotNull(errors.confirmAccountNumberError)
        assertNotNull(errors.upiIdError)
    }

    @Test
    fun mismatchingConfirmAccountNumberIsRejected() {
        val result = ResellerBankValidator.validateAll(
            ResellerBankFormInput(
                accountHolderName = "Rajlakshi Biswas",
                ifscCode = "HDFC0000456",
                accountNumber = "987654321098",
                confirmAccountNumber = "987654321099",
                upiId = "rajlakshi@ybl"
            )
        )
        assertTrue(result is ResellerBankValidationResult.Invalid)
        val errors = (result as ResellerBankValidationResult.Invalid).errors
        assertNull(errors.accountHolderNameError)
        assertNull(errors.ifscCodeError)
        assertNull(errors.accountNumberError)
        assertEquals("Account numbers do not match.", errors.confirmAccountNumberError)
        assertNull(errors.upiIdError)
    }

    @Test
    fun invalidIfscAccountLengthHolderAndUpiAreRejected() {
        val result = ResellerBankValidator.validateAll(
            ResellerBankFormInput(
                accountHolderName = "A1",
                ifscCode = "SBIN1001234", // 5th char must be '0'
                accountNumber = "12345",      // too short
                confirmAccountNumber = "12345",
                upiId = "invalid-upi"         // missing @handle
            )
        )
        assertTrue(result is ResellerBankValidationResult.Invalid)
        val errors = (result as ResellerBankValidationResult.Invalid).errors
        assertNotNull(errors.accountHolderNameError)
        assertNotNull(errors.ifscCodeError)
        assertNotNull(errors.accountNumberError)
        assertNull(errors.confirmAccountNumberError)
        assertNotNull(errors.upiIdError)
    }

    @Test
    fun maskAccountNumberShowsOnlyLastFourDigits() {
        val maskedFull = ResellerBankValidator.maskAccountNumber("123456789012")
        assertEquals("•••• •••• 9012", maskedFull)
        assertFalse(maskedFull.contains("1234"))
        assertFalse(maskedFull.contains("5678"))

        val maskedLast4 = ResellerBankValidator.maskAccountNumber("4321")
        assertEquals("•••• •••• 4321", maskedLast4)

        val maskedEmpty = ResellerBankValidator.maskAccountNumber("")
        assertEquals("Not provided", maskedEmpty)
    }
}
