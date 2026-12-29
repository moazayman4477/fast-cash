package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DigitNormalizerTest {

    @Test
    fun convertsArabicIndicDigitsToAscii() {
        assertEquals("01060575945", DigitNormalizer.toAsciiDigits("٠١٠٦٠٥٧٥٩٤٥"))
    }

    @Test
    fun convertsPersianDigitsToAscii() {
        assertEquals("0123456789", DigitNormalizer.toAsciiDigits("۰۱۲۳۴۵۶۷۸۹"))
    }

    @Test
    fun preservesNonDigitCharactersWhileStrippingInvisibleBidiMarks() {
        val raw = "\u200E+٢٠\u00A0١٠ ٦٠٥٧-٥٩٤٥\u200F\u202A\u202C\uFEFF"
        assertEquals("+20 10 6057-5945", DigitNormalizer.toAsciiDigits(raw))
    }

    @Test
    fun digitsOnlyExtractsNormalizedAsciiDigits() {
        assertEquals("201060575945", DigitNormalizer.digitsOnly("+٢٠ 10-٦٠٥٧ 5945"))
    }
}
