package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UssdCodeBuilderTest {

    @Test
    fun rejectsAmountsBelowFivePoundsAndAcceptsFiveOrMore() {
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("1"))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("٣"))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("4"))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("٠٠٤"))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("4.99"))
        assertEquals(AmountResult.Valid("5"), UssdCodeBuilder.validateAmount("5"))
        assertEquals(AmountResult.Valid("5"), UssdCodeBuilder.validateAmount("٥"))
        assertEquals(AmountResult.Valid("5"), UssdCodeBuilder.validateAmount("5.00"))
    }

    @Test
    fun convertsArabicAndPersianDigitsAndStripsLeadingZeros() {
        assertEquals(AmountResult.Valid("50"), UssdCodeBuilder.validateAmount("٠٠٥٠"))
        assertEquals(AmountResult.Valid("1000"), UssdCodeBuilder.validateAmount("۱۰۰۰"))
    }

    @Test
    fun rejectsEmptyAndZeroAmounts() {
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount(""))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount("   "))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("0"))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("٠٠٠"))
    }

    @Test
    fun capsAmountAtMaxDigits() {
        assertEquals("1234567", UssdCodeBuilder.normalizeAmount("123456789"))
        assertEquals("1234567", UssdCodeBuilder.normalizeAmount("000123456789"))
    }

    @Test
    fun normalizesEmptyZeroAndNonDigitInputs() {
        assertEquals("", UssdCodeBuilder.normalizeAmount(""))
        assertEquals("", UssdCodeBuilder.normalizeAmount("abc"))
        assertEquals("0", UssdCodeBuilder.normalizeAmount("0000"))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount("EGP"))
        assertEquals(AmountResult.Valid("9999999"), UssdCodeBuilder.validateAmount("9,999,999"))
    }

    @Test
    fun ignoresFractionalPartAfterDecimalSeparator() {
        assertEquals(AmountResult.Valid("50"), UssdCodeBuilder.validateAmount("50.00"))
        assertEquals(AmountResult.Valid("1000"), UssdCodeBuilder.validateAmount("1,000.50"))
        assertEquals(AmountResult.Valid("50"), UssdCodeBuilder.validateAmount("٥٠٫٧٥"))
        assertEquals(AmountResult.Valid("1000"), UssdCodeBuilder.validateAmount("١٬٠٠٠٫٥٠"))
        assertEquals(AmountResult.InvalidZero, UssdCodeBuilder.validateAmount("0.50"))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount(".50"))
    }

    @Test
    fun rejectsNegativeAmounts() {
        assertEquals("", UssdCodeBuilder.normalizeAmount("-50"))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount("-50"))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount(" -50.00"))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount("-٠٥٠"))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount(" - 100.25"))
        assertEquals(AmountResult.Empty, UssdCodeBuilder.validateAmount("\u221250"))
    }

    @Test
    fun buildsExactTransferAndBalanceCodes() {
        assertEquals(
            "*9*7*01060575945*250#",
            UssdCodeBuilder.buildTransferCode("01060575945", "250")
        )
        assertEquals("*9*13#", UssdCodeBuilder.buildBalanceCode())
    }

    @Test
    fun buildsReadableLivePreviewCode() {
        assertEquals(
            "*9*7*-----------*---#",
            UssdCodeBuilder.buildPreviewCode("", "")
        )
        assertEquals(
            "*9*7*01060575945*---#",
            UssdCodeBuilder.buildPreviewCode("01060575945", "")
        )
        assertEquals(
            "*9*7*01060575945*500#",
            UssdCodeBuilder.buildPreviewCode("01060575945", "500")
        )
    }

    @Test
    fun encodesOnlyHashInDialUriAndKeepsAsteriskLiteral() {
        val transferUri = UssdCodeBuilder.toDialUriString("*9*7*01060575945*100#")
        assertEquals("tel:*9*7*01060575945*100%23", transferUri)
        assertFalse(transferUri.contains("%2A"))

        val balanceUri = UssdCodeBuilder.toDialUriString("*9*13#")
        assertEquals("tel:*9*13%23", balanceUri)
    }
}
