package com.cashquick.ussd.domain

sealed class AmountResult {
    data object Empty : AmountResult()
    data object InvalidZero : AmountResult()
    data class Valid(val normalized: String) : AmountResult()
}

object UssdCodeBuilder {

    const val MAX_AMOUNT_DIGITS = 7
    private const val TRANSFER_PREFIX = "*9*7*"
    private const val BALANCE_CODE = "*9*13#"

    fun normalizeAmount(raw: String): String {
        val digits = DigitNormalizer.digitsOnly(raw)
        if (digits.isEmpty()) return ""
        val trimmed = digits.trimStart('0')
        if (trimmed.isEmpty()) return "0"
        return trimmed.take(MAX_AMOUNT_DIGITS)
    }

    fun validateAmount(raw: String): AmountResult {
        val normalized = normalizeAmount(raw)
        return when {
            normalized.isEmpty() -> AmountResult.Empty
            normalized == "0" -> AmountResult.InvalidZero
            else -> AmountResult.Valid(normalized)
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
