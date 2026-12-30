package com.cashquick.ussd.domain

sealed class AmountResult {
    data object Empty : AmountResult()
    data object InvalidZero : AmountResult()
    data class Valid(val normalized: String) : AmountResult()
}

object UssdCodeBuilder {

    const val MIN_AMOUNT = 5
    const val MAX_AMOUNT_DIGITS = 7
    private const val TRANSFER_PREFIX = "*9*7*"
    private const val BALANCE_CODE = "*9*13#"
    private const val ARABIC_DECIMAL_SEPARATOR = '\u066B'
    private const val UNICODE_MINUS = '\u2212'

    fun normalizeAmount(raw: String): String {
        val ascii = DigitNormalizer.toAsciiDigits(raw).trim()
        if (ascii.isEmpty()) return ""
        if (ascii.startsWith('-') || ascii.startsWith(UNICODE_MINUS)) return ""
        val integerPart = ascii.substringBefore('.').substringBefore(ARABIC_DECIMAL_SEPARATOR)
        val digits = DigitNormalizer.digitsOnly(integerPart)
        if (digits.isEmpty()) return ""
        val trimmed = digits.trimStart('0')
        if (trimmed.isEmpty()) return "0"
        return trimmed.take(MAX_AMOUNT_DIGITS)
    }

    fun validateAmount(raw: String): AmountResult {
        val normalized = normalizeAmount(raw)
        if (normalized.isEmpty()) return AmountResult.Empty
        val numeric = normalized.toLongOrNull() ?: return AmountResult.Empty
        return if (numeric < MIN_AMOUNT) {
            AmountResult.InvalidZero
        } else {
            AmountResult.Valid(normalized)
        }
    }

    fun buildTransferCode(normalizedPhone: String, normalizedAmount: String): String =
        "$TRANSFER_PREFIX$normalizedPhone*$normalizedAmount#"

    fun buildPreviewCode(phoneDigits: String, amountDigits: String): String {
        val phonePart = phoneDigits.ifEmpty { "-----------" }
        val amountPart = amountDigits.ifEmpty { "---" }
        return "$TRANSFER_PREFIX$phonePart*$amountPart#"
    }

    fun buildBalanceCode(): String = BALANCE_CODE

    fun toDialUriString(ussdCode: String): String =
        "tel:" + ussdCode.replace("#", "%23")
}
