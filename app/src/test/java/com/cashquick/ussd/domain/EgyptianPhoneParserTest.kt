package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EgyptianPhoneParserTest {

    @Test
    fun normalizesPlus20WithSpaces() {
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("+20 10 60575945"))
    }

    @Test
    fun normalizesInternationalVariantsAndTypos() {
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("0020 10 6057 5945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("+2001060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("002001060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("201060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("2001060575945"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("1060575945"))
        assertEquals("01112345678", EgyptianPhoneParser.normalizeDirect("+٢٠ ١١ ١٢٣٤ ٥٦٧٨"))
        assertEquals("01060575945", EgyptianPhoneParser.normalizeDirect("\u200E+20 (0)10-6057-5945\u200F"))
    }

    @Test
    fun extractsNumberFromWhatsAppMessageWithoutMergingAmount() {
        val msg = "حول لي 500 جنيه على +20 10 60575945 شكراً"
        assertEquals("01060575945", EgyptianPhoneParser.extractFromText(msg))
    }

    @Test
    fun extractsArabicNumeralPhoneFromMultiLineMessage() {
        val msg = "المبلغ 200\nرقم المحفظة: ٠١٢ ٣٤٥٦ ٧٨٩٠"
        assertEquals("01234567890", EgyptianPhoneParser.extractFromText(msg))
    }

    @Test
    fun extractsTenDigitPhoneWithoutLeadingZeroFromMessage() {
        val msg = "ابعت على 15 1234 5678"
        assertEquals("01512345678", EgyptianPhoneParser.extractFromText(msg))
    }

    @Test
    fun returnsNullWhenMessageHasNoEgyptianMobileNumber() {
        assertNull(EgyptianPhoneParser.extractFromText("حول لي 500 جنيه دلوقتي"))
        assertNull(EgyptianPhoneParser.extractFromText("رقم الطلب 123456789012345"))
        assertNull(EgyptianPhoneParser.extractFromText("رقم خاطئ 01312345678"))
    }

    @Test
    fun doesNotMergePrecedingOrFollowingAmountsWithFormattedPhoneNumbers() {
        assertEquals("01060575945", EgyptianPhoneParser.extractFromText("100 010 6057 5945"))
        assertEquals("01112345678", EgyptianPhoneParser.extractFromText("150 - 011 1234 5678"))
        assertEquals("01060575945", EgyptianPhoneParser.extractFromText("1000 10 6057 5945"))
        assertEquals("01060575945", EgyptianPhoneParser.extractFromText("10 010 6057 5945"))
        assertEquals("01060575945", EgyptianPhoneParser.extractFromText("20 010 6057 5945"))
        assertEquals("01060575945", EgyptianPhoneParser.extractFromText("010 6057 5945 500"))
        assertNull(EgyptianPhoneParser.extractFromText("100 013 1234 5678"))
        assertNull(EgyptianPhoneParser.extractFromText("100 010 6057"))
        assertNull(EgyptianPhoneParser.extractFromText("20 1234 5678"))
        assertNull(EgyptianPhoneParser.extractFromText("20 100 200 3000"))
        assertNull(EgyptianPhoneParser.extractFromText("20 010 6057"))
        assertNull(EgyptianPhoneParser.extractFromText("10 010 60575"))
    }

    @Test
    fun extractsInternationalNumbersWhoseSubscriberStartsWithCarrierPrefixPattern() {
        assertEquals("01001234567", EgyptianPhoneParser.extractFromText("+20 10 0123 4567"))
        assertEquals("01001234567", EgyptianPhoneParser.extractFromText("0020 10 0123 4567"))
        assertEquals("01001234567", EgyptianPhoneParser.extractFromText("+20 (0)10 0123 4567"))
        assertEquals("01001234567", EgyptianPhoneParser.extractFromText("+20 10 01234567"))
        assertEquals("01001234567", EgyptianPhoneParser.extractFromText("20 10 0123 4567"))
        assertEquals("01001234567", EgyptianPhoneParser.extractFromText("20 (0)10 0123 4567"))
    }

    @Test
    fun parsesAllFourEgyptianCarriersAndFormats344() {
        assertEquals(
            PhoneParseResult.Valid("01060575945", "010 6057 5945", EgyptianCarrier.VODAFONE),
            EgyptianPhoneParser.parse("+20 10 60575945")
        )
        assertEquals(
            PhoneParseResult.Valid("01112345678", "011 1234 5678", EgyptianCarrier.E_AND),
            EgyptianPhoneParser.parse("01112345678")
        )
        assertEquals(
            PhoneParseResult.Valid("01212345678", "012 1234 5678", EgyptianCarrier.ORANGE),
            EgyptianPhoneParser.parse("01212345678")
        )
        assertEquals(
            PhoneParseResult.Valid("01512345678", "015 1234 5678", EgyptianCarrier.WE),
            EgyptianPhoneParser.parse("01512345678")
        )
    }

    @Test
    fun reportsEmptyIncompleteInvalidPrefixAndInvalidLength() {
        assertEquals(PhoneParseResult.Empty, EgyptianPhoneParser.parse("   "))
        assertEquals(
            PhoneParseResult.Incomplete("01", null),
            EgyptianPhoneParser.parse("01")
        )
        assertEquals(
            PhoneParseResult.Incomplete("010605", EgyptianCarrier.VODAFONE),
            EgyptianPhoneParser.parse("010605")
        )
        assertEquals(
            PhoneParseResult.InvalidPrefix("01360575945"),
            EgyptianPhoneParser.parse("01360575945")
        )
        assertEquals(
            PhoneParseResult.InvalidPrefix("0223456789"),
            EgyptianPhoneParser.parse("0223456789")
        )
        assertEquals(
            PhoneParseResult.InvalidLength("010605759459"),
            EgyptianPhoneParser.parse("010605759459")
        )
    }
}
