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

    private const val SEP = """[ \t.\-()]+"""
    private const val SUBSCRIBER_8 =
        """(?:\d{8}|\d{4}$SEP\d{4}|\d{3}$SEP\d{5}|\d{3}$SEP\d{2}$SEP\d{3})"""
    private const val BODY_10 =
        """(?:1[0125]\d{8}|1[0125]$SEP$SUBSCRIBER_8)"""
    private const val BARE_BODY_10 =
        """(?:1[0125]\d{8}|1[0125]$SEP(?!01[0125])$SUBSCRIBER_8)"""
    private const val BODY_10_OR_334 =
        """(?:$BODY_10|1[0125]\d$SEP\d{3}$SEP\d{4})"""
    private const val LOCAL_11 =
        """(?:01[0125]\d{8}|01[0125]$SEP$SUBSCRIBER_8|01[0125]\d$SEP\d{3}$SEP\d{4})"""

    private val prioritizedExtractRegexes = listOf(
        // 1. Explicit international prefix (+20 / 0020)
        Regex("""(?:\+|(?<!\d)00)[ \t.\-]*20(?:[ \t.\-]*\(0\)[ \t.\-]*$BODY_10_OR_334|[ \t.\-()]*$LOCAL_11|[ \t.\-()]*$BODY_10_OR_334)(?!\d)"""),
        // 2. Country code 20 without +/00
        Regex("""(?<!\d)20(?:[ \t.\-]*\(0\)[ \t.\-]*$BODY_10|[ \t.\-()]*$LOCAL_11|[ \t.\-()]*$BODY_10)(?!\d)"""),
        // 3. Standard 11-digit local prefix (010 / 011 / 012 / 015)
        Regex("""(?<!\d)$LOCAL_11(?!\d)"""),
        // 4. Bare 10-digit fallback without leading zero (10 / 11 / 12 / 15)
        Regex("""(?<!\d)$BARE_BODY_10(?!\d)""")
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
        for (regex in prioritizedExtractRegexes) {
            for (match in regex.findAll(ascii)) {
                val normalized = normalizeDirect(match.value)
                if (parse(normalized) is PhoneParseResult.Valid) {
                    return normalized
                }
            }
        }
        return null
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
