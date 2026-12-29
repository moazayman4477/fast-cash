package com.cashquick.ussd.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DigitInputFiltersTest {

    @Test
    fun extractsPhoneFromMultiLineAndUnspacedMessages() {
        assertEquals(
            "01060575945",
            DigitInputFilters.normalizePhoneFilterInput("500\n01060575945")
        )
        assertEquals(
            "01234567890",
            DigitInputFilters.normalizePhoneFilterInput("المبلغ 200\n01234567890")
        )
        assertEquals(
            "01060575945",
            DigitInputFilters.normalizePhoneFilterInput("حول100لـ01060575945")
        )
    }

    @Test
    fun normalizesSingleCharArabicAndLeavesAsciiUntouched() {
        assertEquals("0", DigitInputFilters.normalizePhoneFilterInput("٠"))
        assertNull(DigitInputFilters.normalizePhoneFilterInput("5"))
        assertNull(DigitInputFilters.normalizePhoneFilterInput("+"))
        assertNull(DigitInputFilters.normalizePhoneFilterInput("01060575945"))
    }

    @Test
    fun replacesLineBreaksWithSpacesWhenNoValidPhoneFound() {
        assertEquals(
            "500 0106",
            DigitInputFilters.normalizePhoneFilterInput("500\n0106")
        )
        assertEquals(
            "500  0106",
            DigitInputFilters.normalizePhoneFilterInput("500\r\n0106")
        )
    }
}
