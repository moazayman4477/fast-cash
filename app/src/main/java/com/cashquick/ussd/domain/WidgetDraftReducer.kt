package com.cashquick.ussd.domain

import org.json.JSONObject

object WidgetDraftReducer {

    private const val MAX_PHONE_DIGITS = 11

    fun appendDigit(state: WidgetDraftState, digit: Char): WidgetDraftState {
        val normalized = DigitNormalizer.digitsOnly(digit.toString())
        if (normalized.isEmpty()) return state
        val asciiDigit = normalized[0]

        return when (state.activeField) {
            WidgetField.PHONE -> {
                if (state.phoneDigits.length >= MAX_PHONE_DIGITS) return state
                val nextPhone = state.phoneDigits + asciiDigit
                val nextField = if (
                    nextPhone.length == MAX_PHONE_DIGITS &&
                    EgyptianPhoneParser.parse(nextPhone) is PhoneParseResult.Valid
                ) {
                    WidgetField.AMOUNT
                } else {
                    WidgetField.PHONE
                }
                state.copy(
                    phoneDigits = nextPhone,
                    phoneLabel = "",
                    activeField = nextField
                )
            }
            WidgetField.AMOUNT -> {
                if (state.amountDigits.isEmpty() && asciiDigit == '0') return state
                if (state.amountDigits.length >= UssdCodeBuilder.MAX_AMOUNT_DIGITS) return state
                state.copy(amountDigits = state.amountDigits + asciiDigit)
            }
        }
    }

    fun backspace(state: WidgetDraftState): WidgetDraftState = when (state.activeField) {
        WidgetField.PHONE -> {
            if (state.phoneDigits.isEmpty()) {
                state
            } else {
                state.copy(
                    phoneDigits = state.phoneDigits.dropLast(1),
                    phoneLabel = ""
                )
            }
        }
        WidgetField.AMOUNT -> {
            if (state.amountDigits.isEmpty()) {
                state
            } else {
                state.copy(amountDigits = state.amountDigits.dropLast(1))
            }
        }
    }

    fun selectField(state: WidgetDraftState, field: WidgetField): WidgetDraftState =
        state.copy(activeField = field)

    fun setQuickAmount(state: WidgetDraftState, rawAmount: String): WidgetDraftState {
        val validated = UssdCodeBuilder.validateAmount(rawAmount) as? AmountResult.Valid
            ?: return state
        return state.copy(amountDigits = validated.normalized)
    }

    fun applyContact(
        state: WidgetDraftState,
        rawPhoneOrText: String,
        label: String = ""
    ): WidgetDraftState {
        val candidate = EgyptianPhoneParser.extractFromText(rawPhoneOrText)
            ?: EgyptianPhoneParser.normalizeDirect(rawPhoneOrText)
        val parsed = EgyptianPhoneParser.parse(candidate) as? PhoneParseResult.Valid
            ?: return state
        return state.copy(
            phoneDigits = parsed.normalized,
            phoneLabel = label.trim(),
            activeField = WidgetField.AMOUNT
        )
    }

    fun clearAll(): WidgetDraftState = WidgetDraftState()

    fun clearPhone(state: WidgetDraftState): WidgetDraftState =
        state.copy(
            phoneDigits = "",
            phoneLabel = "",
            activeField = WidgetField.PHONE
        )

    fun clearAmount(state: WidgetDraftState): WidgetDraftState =
        state.copy(
            amountDigits = "",
            activeField = WidgetField.AMOUNT
        )

    fun applyRecent(
        state: WidgetDraftState,
        rawPhone: String,
        label: String = "",
        amount: String? = null
    ): WidgetDraftState {
        val candidate = EgyptianPhoneParser.extractFromText(rawPhone)
            ?: EgyptianPhoneParser.normalizeDirect(rawPhone)
        val parsed = EgyptianPhoneParser.parse(candidate) as? PhoneParseResult.Valid
            ?: return state
        val withPhone = state.copy(
            phoneDigits = parsed.normalized,
            phoneLabel = label.trim(),
            activeField = WidgetField.AMOUNT
        )
        if (amount.isNullOrBlank()) return withPhone
        val validAmount = UssdCodeBuilder.validateAmount(amount) as? AmountResult.Valid
            ?: return withPhone
        return withPhone.copy(amountDigits = validAmount.normalized)
    }

    fun applyEditedPhone(
        state: WidgetDraftState,
        rawInput: String,
        resolvedLabel: String = ""
    ): WidgetDraftState {
        if (rawInput.isBlank()) return clearPhone(state)
        val extracted = EgyptianPhoneParser.extractFromText(rawInput)
            ?: EgyptianPhoneParser.normalizeDirect(rawInput)
        val parsed = EgyptianPhoneParser.parse(extracted)
        if (parsed is PhoneParseResult.Valid) {
            return state.copy(
                phoneDigits = parsed.normalized,
                phoneLabel = resolvedLabel.trim(),
                activeField = WidgetField.AMOUNT
            )
        }
        val digits = DigitNormalizer.digitsOnly(rawInput).take(MAX_PHONE_DIGITS)
        if (digits.isEmpty()) return state
        return state.copy(
            phoneDigits = digits,
            phoneLabel = "",
            activeField = WidgetField.PHONE
        )
    }

    fun isReadyToDial(state: WidgetDraftState): Boolean =
        EgyptianPhoneParser.parse(state.phoneDigits) is PhoneParseResult.Valid &&
            UssdCodeBuilder.validateAmount(state.amountDigits) is AmountResult.Valid

    fun formatPhoneDraft(digits: String): String {
        val clean = DigitNormalizer.digitsOnly(digits).take(MAX_PHONE_DIGITS)
        return when {
            clean.length <= 3 -> clean
            clean.length <= 7 -> "${clean.substring(0, 3)} ${clean.substring(3)}"
            else -> "${clean.substring(0, 3)} ${clean.substring(3, 7)} ${clean.substring(7)}"
        }
    }

    fun toJson(state: WidgetDraftState): String {
        val root = JSONObject()
        root.put("phoneDigits", state.phoneDigits)
        if (state.phoneLabel.isNotEmpty()) {
            root.put("phoneLabel", state.phoneLabel)
        }
        root.put("amountDigits", state.amountDigits)
        root.put("activeField", state.activeField.name)
        return root.toString()
    }

    fun fromJson(json: String?): WidgetDraftState {
        if (json.isNullOrBlank()) return WidgetDraftState()
        return try {
            val root = JSONObject(json)
            val phoneDigits = if (root.isNull("phoneDigits")) {
                ""
            } else {
                DigitNormalizer.digitsOnly(root.optString("phoneDigits", "")).take(MAX_PHONE_DIGITS)
            }
            val phoneLabel = if (root.isNull("phoneLabel")) {
                ""
            } else {
                root.optString("phoneLabel", "").trim()
            }
            val rawAmount = if (root.isNull("amountDigits")) {
                ""
            } else {
                root.optString("amountDigits", "")
            }
            val amountDigits = (UssdCodeBuilder.validateAmount(rawAmount) as? AmountResult.Valid)
                ?.normalized
                .orEmpty()
            val activeField = when (root.optString("activeField", "")) {
                WidgetField.AMOUNT.name -> WidgetField.AMOUNT
                else -> WidgetField.PHONE
            }
            WidgetDraftState(
                phoneDigits = phoneDigits,
                phoneLabel = phoneLabel,
                amountDigits = amountDigits,
                activeField = activeField
            )
        } catch (_: Exception) {
            WidgetDraftState()
        }
    }
}
