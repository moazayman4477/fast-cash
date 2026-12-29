package com.cashquick.ussd.ui

import android.text.InputFilter
import com.cashquick.ussd.domain.DigitNormalizer
import com.cashquick.ussd.domain.EgyptianPhoneParser

object DigitInputFilters {

    private const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
    private const val UNICODE_MINUS = '\u2212'

    /**
     * Converts Arabic-Indic and Persian digits to ASCII 0-9 live, extracts an Egyptian
     * mobile number directly from pasted multi-line or unspaced messages before
     * DialerKeyListener can strip letters/newlines and fuse digits, and replaces any
     * remaining line breaks with spaces.
     */
    fun phoneNormalizingFilter(): InputFilter = InputFilter { source, start, end, _, _, _ ->
        val raw = source.subSequence(start, end).toString()
        normalizePhoneFilterInput(raw)
    }

    internal fun normalizePhoneFilterInput(raw: String): String? {
        val converted = DigitNormalizer.toAsciiDigits(raw)
        val normalized = if (converted.length > 1) {
            EgyptianPhoneParser.extractFromText(converted)
                ?: if ('\r' in converted || '\n' in converted) {
                    converted.replace('\r', ' ').replace('\n', ' ')
                } else {
                    converted
                }
        } else {
            converted
        }
        return if (normalized == raw) null else normalized
    }

    /**
     * Converts Arabic-Indic and Persian digits to ASCII 0-9 and keeps integer digits only.
     * Negative amounts (leading '-' or '\u2212') are rejected, and decimal fractions
     * after '.' or Arabic decimal separator '\u066B' are ignored.
     */
    fun amountDigitsOnlyFilter(): InputFilter = InputFilter { source, start, end, _, _, _ ->
        val raw = source.subSequence(start, end).toString()
        val ascii = DigitNormalizer.toAsciiDigits(raw).trim()
        if (ascii.startsWith('-') || ascii.startsWith(UNICODE_MINUS)) return@InputFilter ""
        val integerPart = ascii.substringBefore('.').substringBefore(ARABIC_DECIMAL_SEPARATOR)
        val digits = DigitNormalizer.digitsOnly(integerPart)
        if (digits == raw) null else digits
    }
}
