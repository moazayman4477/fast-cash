package com.cashquick.ussd.domain

enum class EgyptianCarrier(val prefix: String) {
    VODAFONE("010"),
    E_AND("011"),
    ORANGE("012"),
    WE("015")
}

sealed class PhoneParseResult {
    data object Empty : PhoneParseResult()
    data class Valid(
        val normalized: String,
        val formatted: String,
        val carrier: EgyptianCarrier
    ) : PhoneParseResult()

    data class Incomplete(
        val digits: String,
        val carrierHint: EgyptianCarrier?
    ) : PhoneParseResult()

    data class InvalidPrefix(val digits: String) : PhoneParseResult()
    data class InvalidLength(val digits: String) : PhoneParseResult()
}

object EgyptianPhoneParser {

    private val separatorRegex = Regex("""[\s.\-()/]+""")

    private val extractRegex = Regex(
        """(?<!\d)(?:(?:\+|00)[ \t.\-()]*20[ \t.\-()]*0?|20[ \t.\-()]*0?|0)?[ \t.\-()]*1[ \t.\-()]*[0125](?:[ \t.\-()]*\d){8}(?!\d)"""
    )

    fun normalizeDirect(raw: String): String {
        val ascii = DigitNormalizer.toAsciiDigits(raw)
        val stripped = separatorRegex.replace(ascii, "")
        if (stripped.isEmpty()) return ""

        val afterCountry = when {
            stripped.startsWith("+200") -> "0" + stripped.substring(4)
            stripped.startsWith("+20") -> "0" + stripped.substring(3)
            stripped.startsWith("00200") -> "0" + stripped.substring(5)
            stripped.startsWith("0020") -> "0" + stripped.substring(4)
            else -> stripped
        }

        val digits = DigitNormalizer.digitsOnly(afterCountry)
        return when {
            digits.length == 13 && digits.startsWith("2001") && isValidThirdDigit(digits[4]) ->
                digits.substring(2)
            digits.length == 12 && digits.startsWith("201") && isValidThirdDigit(digits[3]) ->
                "0" + digits.substring(2)
            digits.length == 10 && digits.startsWith("1") && isValidThirdDigit(digits[1]) ->
                "0$digits"
            else -> digits
        }
    }

    fun extractFromText(text: String): String? {
        val ascii = DigitNormalizer.toAsciiDigits(text)
        val match = extractRegex.find(ascii) ?: return null
        val normalized = normalizeDirect(match.value)
        return if (parse(normalized) is PhoneParseResult.Valid) normalized else null
    }

    fun parse(raw: String): PhoneParseResult {
        val digits = normalizeDirect(raw)
        if (digits.isEmpty()) return PhoneParseResult.Empty

        if (!isValidPartialPrefix(digits)) {
            return PhoneParseResult.InvalidPrefix(digits)
        }

        val carrier = carrierForPrefix(digits)
        return when {
            digits.length < 11 -> PhoneParseResult.Incomplete(digits, carrier)
            digits.length > 11 -> PhoneParseResult.InvalidLength(digits)
            carrier != null -> PhoneParseResult.Valid(
                normalized = digits,
                formatted = formatForDisplay(digits),
                carrier = carrier
            )
            else -> PhoneParseResult.InvalidPrefix(digits)
        }
    }

    fun formatForDisplay(normalized11: String): String {
        if (normalized11.length != 11) return normalized11
        return "${normalized11.substring(0, 3)} ${normalized11.substring(3, 7)} ${normalized11.substring(7, 11)}"
    }

    fun carrierForPrefix(digits: String): EgyptianCarrier? {
        if (digits.length < 3) return null
        val prefix = digits.substring(0, 3)
        return EgyptianCarrier.entries.firstOrNull { it.prefix == prefix }
    }

    private fun isValidPartialPrefix(digits: String): Boolean = when (digits.length) {
        1 -> digits == "0"
        2 -> digits == "01"
        else -> carrierForPrefix(digits) != null
    }

    private fun isValidThirdDigit(ch: Char): Boolean = ch == '0' || ch == '1' || ch == '2' || ch == '5'
}
