package com.example

import com.example.data.repository.DirectPayoutAccessPolicy
import com.example.data.repository.DirectPayoutApiClient
import com.example.data.repository.DirectPayoutRequestInput
import com.example.data.repository.DirectPayoutValidationResult
import com.example.data.repository.FinancialLedgerCalculator
import com.example.data.repository.PayoutMethod
import com.example.data.repository.PayoutStatus
import com.example.data.repository.WalletMutationAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectFundTransferUnitTest {

    @Test
    fun accessPolicyAllowsOnlyPublicUsersAndResellers() {
        assertTrue(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "customer"))
        assertTrue(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "public_user"))
        assertTrue(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "reseller"))
        assertTrue(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "RESELLER"))

        // Logged out -> denied
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = false, userRole = "customer"))
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = false, userRole = "reseller"))

        // Admin / Owner / Staff / Other roles -> explicitly denied
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "owner"))
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "admin"))
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "SUPER_ADMIN"))
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "CONTENT_EDITOR"))
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "ORDER_MANAGER"))
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "VIEWER"))
        assertFalse(DirectPayoutAccessPolicy.canUseDirectPayout(isLoggedIn = true, userRole = "delivery_partner"))
    }

    @Test
    fun transferValidationChecksRoleBalanceAndLinkedDestination() {
        val adminAttempt = DirectPayoutAccessPolicy.validateTransferRequest(
            DirectPayoutRequestInput(
                isLoggedIn = true,
                userRole = "owner",
                amountInr = 250.0,
                availableWalletBalanceInr = 1000.0,
                method = PayoutMethod.UPI,
                hasSavedBankAccount = true,
                hasSavedUpiId = true
            )
        )
        assertTrue(adminAttempt is DirectPayoutValidationResult.Invalid)

        val overBalance = DirectPayoutAccessPolicy.validateTransferRequest(
            DirectPayoutRequestInput(
                isLoggedIn = true,
                userRole = "reseller",
                amountInr = 1500.0,
                availableWalletBalanceInr = 1000.0,
                method = PayoutMethod.BANK_TRANSFER,
                hasSavedBankAccount = true,
                hasSavedUpiId = true
            )
        )
        assertTrue(overBalance is DirectPayoutValidationResult.Invalid)

        val missingBank = DirectPayoutAccessPolicy.validateTransferRequest(
            DirectPayoutRequestInput(
                isLoggedIn = true,
                userRole = "public_user",
                amountInr = 200.0,
                availableWalletBalanceInr = 500.0,
                method = PayoutMethod.BANK_TRANSFER,
                hasSavedBankAccount = false,
                hasSavedUpiId = true
            )
        )
        assertTrue(missingBank is DirectPayoutValidationResult.Invalid)

        val validResellerBank = DirectPayoutAccessPolicy.validateTransferRequest(
            DirectPayoutRequestInput(
                isLoggedIn = true,
                userRole = "reseller",
                amountInr = 350.5,
                availableWalletBalanceInr = 500.0,
                method = PayoutMethod.BANK_TRANSFER,
                hasSavedBankAccount = true,
                hasSavedUpiId = false
            )
        )
        assertTrue(validResellerBank is DirectPayoutValidationResult.Valid)
        val ok = validResellerBank as DirectPayoutValidationResult.Valid
        assertEquals("reseller", ok.normalizedRole)
        assertEquals(350.5, ok.roundedAmountInr, 0.001)
    }

    @Test
    fun walletMutationDecisionsPreventDoubleDeductionAndRefundFailedPending() {
        assertEquals(
            WalletMutationAction.DEDUCT,
            DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(null, PayoutStatus.SUCCESS)
        )
        assertEquals(
            WalletMutationAction.DEDUCT,
            DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(null, PayoutStatus.PENDING)
        )
        assertEquals(
            WalletMutationAction.NONE,
            DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(null, PayoutStatus.FAILED)
        )
        assertEquals(
            WalletMutationAction.REFUND_REVERSAL,
            DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(PayoutStatus.PENDING, PayoutStatus.FAILED)
        )
        assertEquals(
            WalletMutationAction.NONE,
            DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(PayoutStatus.PENDING, PayoutStatus.SUCCESS)
        )
        assertEquals(
            WalletMutationAction.NONE,
            DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(PayoutStatus.SUCCESS, PayoutStatus.FAILED)
        )
        assertEquals(
            WalletMutationAction.NONE,
            DirectPayoutAccessPolicy.decideWalletMutationOnStatusChange(PayoutStatus.FAILED, PayoutStatus.FAILED)
        )
    }

    @Test
    fun gatewayResponseParserHandlesSuccessPendingForbiddenAndError() {
        val successRes = DirectPayoutApiClient.parseGatewayResponse(
            200,
            """{"status":"SUCCESS","providerReferenceId":"pout_123","message":"Sent"}"""
        )
        assertEquals(PayoutStatus.SUCCESS, successRes.status)
        assertEquals("pout_123", successRes.providerReferenceId)

        val pendingRes = DirectPayoutApiClient.parseGatewayResponse(
            202,
            """{"status":"PENDING","utr":"UTR9988"}"""
        )
        assertEquals(PayoutStatus.PENDING, pendingRes.status)
        assertEquals("UTR9988", pendingRes.providerReferenceId)

        val forbiddenRes = DirectPayoutApiClient.parseGatewayResponse(
            403,
            """{"error":"Admin role cannot initiate user payout"}"""
        )
        assertEquals(PayoutStatus.FAILED, forbiddenRes.status)
        assertEquals(403, forbiddenRes.httpStatusCode)

        val serverErr = DirectPayoutApiClient.parseGatewayResponse(500, """{"error":"Gateway error"}""")
        assertEquals(PayoutStatus.FAILED, serverErr.status)
    }

    @Test
    fun directPayoutAndReversalLedgerEntriesBalanceExactly() {
        val payout = FinancialLedgerCalculator.buildDirectPayoutEntries(
            amountInr = 750.25,
            paymentMethod = PayoutMethod.BANK_TRANSFER.code,
            destinationMasked = "•••• •••• 9012 (SBIN0001234)",
            transactionId = "DFT-20261221-TEST01",
            userRole = DirectPayoutAccessPolicy.ROLE_RESELLER
        )
        assertTrue(FinancialLedgerCalculator.isBalanced(payout))
        assertEquals(2, payout.size)

        val reversal = FinancialLedgerCalculator.buildDirectPayoutReversalEntries(
            amountInr = 750.25,
            paymentMethod = PayoutMethod.BANK_TRANSFER.code,
            destinationMasked = "•••• •••• 9012 (SBIN0001234)",
            transactionId = "DFT-20261221-TEST01",
            userRole = DirectPayoutAccessPolicy.ROLE_RESELLER
        )
        assertTrue(FinancialLedgerCalculator.isBalanced(payout + reversal))
    }
}
