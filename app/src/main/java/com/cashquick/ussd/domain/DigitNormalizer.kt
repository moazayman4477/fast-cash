package com.cashquick.ussd.domain

object DigitNormalizer {

    private val invisibleChars = setOf(
        '\u200B', '\u200C', '\u200D',
        '\u200E', '\u200F',
        '\u202A', '\u202B', '\u202C', '\u202D', '\u202E',
        '\u2066', '\u2067', '\u2068', '\u2069',
        '\uFEFF'
    )

    fun toAsciiDigits(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - '\u0660'.code)).toChar())
                ch in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - '\u06F0'.code)).toChar())
                ch == '\u00A0' -> sb.append(' ')
                ch in invisibleChars -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun digitsOnly(input: String): String {
        val ascii = toAsciiDigits(input)
        val sb = StringBuilder(ascii.length)
        for (ch in ascii) {
            if (ch in '0'..'9') sb.append(ch)
        }
        return sb.toString()
    }
}
