package com.cashquick.ussd.ui

import android.text.InputFilter
import com.cashquick.ussd.domain.DigitNormalizer

object DigitInputFilters {

    private const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
    private const val UNICODE_MINUS = '\u2212'

    /**
     * Converts Arabic-Indic and Persian digits to ASCII 0-9 live while still allowing
     * pasted phone formatting characters (+, spaces, dashes, parens) so TextWatcher
     * can normalize pasted strings like "+20 10 60575945" or full WhatsApp messages.
     */
    fun phoneNormalizingFilter(): InputFilter = InputFilter { source, start, end, _, _, _ ->
        val raw = source.subSequence(start, end).toString()
        val converted = DigitNormalizer.toAsciiDigits(raw)
        if (converted == raw) null else converted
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
