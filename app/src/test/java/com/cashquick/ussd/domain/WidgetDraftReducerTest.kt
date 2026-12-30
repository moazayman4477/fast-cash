package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDraftReducerTest {

    @Test
    fun appendDigit_inPhone_accumulatesDigitsAndAutoAdvancesOnValid11Digits() {
        var state = WidgetDraftState()
        for (ch in "0106057594") {
            state = WidgetDraftReducer.appendDigit(state, ch)
            assertEquals(WidgetField.PHONE, state.activeField)
        }
        assertEquals("0106057594", state.phoneDigits)

        state = WidgetDraftReducer.appendDigit(state, '5')
        assertEquals("01060575945", state.phoneDigits)
        assertEquals(WidgetField.AMOUNT, state.activeField)
    }

    @Test
    fun appendDigit_inPhone_doesNotAutoAdvanceOnInvalid11DigitPrefix() {
        var state = WidgetDraftState()
        for (ch in "01960575945") {
            state = WidgetDraftReducer.appendDigit(state, ch)
        }
        assertEquals("01960575945", state.phoneDigits)
        assertEquals(WidgetField.PHONE, state.activeField)
    }

    @Test
    fun appendDigit_inPhone_capsAt11DigitsAndClearsStaleLabel() {
        val initial = WidgetDraftState(
            phoneDigits = "0106057594",
            phoneLabel = "أحمد",
            activeField = WidgetField.PHONE
        )
        val after11 = WidgetDraftReducer.appendDigit(initial, '5')
        assertEquals("01060575945", after11.phoneDigits)
        assertEquals("", after11.phoneLabel)

        val manuallyBackToPhone = after11.copy(activeField = WidgetField.PHONE)
        val after12 = WidgetDraftReducer.appendDigit(manuallyBackToPhone, '9')
        assertEquals("01060575945", after12.phoneDigits)
    }

    @Test
    fun appendDigit_normalizesArabicIndicAndIgnoresNonDigits() {
        val s1 = WidgetDraftReducer.appendDigit(WidgetDraftState(), '\u0660')
        val s2 = WidgetDraftReducer.appendDigit(s1, 'x')
        assertEquals("0", s2.phoneDigits)
    }

    @Test
    fun appendDigit_inAmount_preventsLeadingZeroAndCapsAt7Digits() {
        val emptyAmount = WidgetDraftState(phoneDigits = "01060575945", activeField = WidgetField.AMOUNT)
        val afterZero = WidgetDraftReducer.appendDigit(emptyAmount, '0')
        assertEquals("", afterZero.amountDigits)

        var state = WidgetDraftReducer.appendDigit(emptyAmount, '2')
        state = WidgetDraftReducer.appendDigit(state, '0')
        state = WidgetDraftReducer.appendDigit(state, '0')
        assertEquals("200", state.amountDigits)

        for (ch in "456789") {
            state = WidgetDraftReducer.appendDigit(state, ch)
        }
        assertEquals("2004567", state.amountDigits)
        assertEquals(UssdCodeBuilder.MAX_AMOUNT_DIGITS, state.amountDigits.length)
    }

    @Test
    fun backspace_inPhone_dropsLastDigitAndClearsLabel() {
        val state = WidgetDraftState(
            phoneDigits = "0106",
            phoneLabel = "محمد",
            activeField = WidgetField.PHONE
        )
        val next = WidgetDraftReducer.backspace(state)
        assertEquals("010", next.phoneDigits)
        assertEquals("", next.phoneLabel)

        val empty = WidgetDraftReducer.backspace(WidgetDraftState())
        assertEquals("", empty.phoneDigits)
        assertEquals(WidgetField.PHONE, empty.activeField)
    }

    @Test
    fun backspace_inAmount_neverBleedsIntoPhoneWhenEmpty() {
        val state = WidgetDraftState(
            phoneDigits = "01060575945",
            phoneLabel = "أحمد",
            amountDigits = "5",
            activeField = WidgetField.AMOUNT
        )
        val clearedAmount = WidgetDraftReducer.backspace(state)
        assertEquals("", clearedAmount.amountDigits)
        assertEquals("01060575945", clearedAmount.phoneDigits)
        assertEquals("أحمد", clearedAmount.phoneLabel)
        assertEquals(WidgetField.AMOUNT, clearedAmount.activeField)

        val secondBackspace = WidgetDraftReducer.backspace(clearedAmount)
        assertEquals("", secondBackspace.amountDigits)
        assertEquals("01060575945", secondBackspace.phoneDigits)
        assertEquals("أحمد", secondBackspace.phoneLabel)
        assertEquals(WidgetField.AMOUNT, secondBackspace.activeField)
    }

    @Test
    fun selectField_switchesFocusWithoutAlteringValues() {
        val state = WidgetDraftState(phoneDigits = "0106", amountDigits = "200", activeField = WidgetField.PHONE)
        val onAmount = WidgetDraftReducer.selectField(state, WidgetField.AMOUNT)
        assertEquals(WidgetField.AMOUNT, onAmount.activeField)
        assertEquals("0106", onAmount.phoneDigits)
        assertEquals("200", onAmount.amountDigits)

        val backToPhone = WidgetDraftReducer.selectField(onAmount, WidgetField.PHONE)
        assertEquals(WidgetField.PHONE, backToPhone.activeField)
    }

    @Test
    fun setQuickAmount_replacesNeverAccumulatesAndRejectsInvalid() {
        val initial = WidgetDraftState(
            phoneDigits = "01060575945",
            amountDigits = "100",
            activeField = WidgetField.AMOUNT
        )
        val replaced = WidgetDraftReducer.setQuickAmount(initial, "500")
        assertEquals("500", replaced.amountDigits)

        val rejectedZero = WidgetDraftReducer.setQuickAmount(replaced, "0")
        assertEquals("500", rejectedZero.amountDigits)

        val rejectedNegative = WidgetDraftReducer.setQuickAmount(replaced, "-200")
        assertEquals("500", rejectedNegative.amountDigits)

        val decimalTruncated = WidgetDraftReducer.setQuickAmount(replaced, "250.75")
        assertEquals("250", decimalTruncated.amountDigits)
    }

    @Test
    fun applyContact_parsesWhatsAppAndInternationalFormatsAndAutoAdvances() {
        val initial = WidgetDraftState(amountDigits = "100", activeField = WidgetField.PHONE)

        val fromIntl = WidgetDraftReducer.applyContact(initial, "+20 106 057 5945", "  أحمد  ")
        assertEquals("01060575945", fromIntl.phoneDigits)
        assertEquals("أحمد", fromIntl.phoneLabel)
        assertEquals("100", fromIntl.amountDigits)
        assertEquals(WidgetField.AMOUNT, fromIntl.activeField)

        val fromWhatsApp = WidgetDraftReducer.applyContact(
            WidgetDraftState(),
            "حوللي على 0020 112-345-6789 لو سمحت",
            "سارة"
        )
        assertEquals("01123456789", fromWhatsApp.phoneDigits)
        assertEquals("سارة", fromWhatsApp.phoneLabel)
        assertEquals(WidgetField.AMOUNT, fromWhatsApp.activeField)
    }

    @Test
    fun applyContact_rejectsInvalidNumbersLeavingStateUnchanged() {
        val existing = WidgetDraftState(
            phoneDigits = "01060575945",
            phoneLabel = "أحمد",
            amountDigits = "200",
            activeField = WidgetField.AMOUNT
        )
        assertEquals(existing, WidgetDraftReducer.applyContact(existing, "مرحبا بدون رقم", "خطأ"))
        assertEquals(existing, WidgetDraftReducer.applyContact(existing, "01912345678", "خطأ"))
        assertEquals(existing, WidgetDraftReducer.applyContact(existing, "010123", "قصير"))
    }

    @Test
    fun isReadyToDial_requiresValidEgyptianPhoneAndMinimumFivePoundAmount() {
        assertFalse(WidgetDraftReducer.isReadyToDial(WidgetDraftState()))
        assertFalse(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "01060575945")))
        assertFalse(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "0106057594", amountDigits = "100")))
        assertFalse(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "01960575945", amountDigits = "100")))
        assertFalse(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "01060575945", amountDigits = "0")))
        assertFalse(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "01060575945", amountDigits = "1")))
        assertFalse(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "01060575945", amountDigits = "4")))
        assertTrue(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "01060575945", amountDigits = "5")))
        assertTrue(WidgetDraftReducer.isReadyToDial(WidgetDraftState(phoneDigits = "01512345678", amountDigits = "1000")))
    }

    @Test
    fun clearAll_resetsDraftToInitialState() {
        val cleared = WidgetDraftReducer.clearAll()
        assertEquals(WidgetDraftState(), cleared)
        assertEquals("", cleared.phoneDigits)
        assertEquals("", cleared.phoneLabel)
        assertEquals("", cleared.amountDigits)
        assertEquals(WidgetField.PHONE, cleared.activeField)
    }

    @Test
    fun clearPhone_clearsOnlyPhoneAndFocusesPhone() {
        val state = WidgetDraftState(
            phoneDigits = "01060575945",
            phoneLabel = "أحمد",
            amountDigits = "250",
            activeField = WidgetField.AMOUNT
        )
        val next = WidgetDraftReducer.clearPhone(state)
        assertEquals("", next.phoneDigits)
        assertEquals("", next.phoneLabel)
        assertEquals("250", next.amountDigits)
        assertEquals(WidgetField.PHONE, next.activeField)
    }

    @Test
    fun clearAmount_clearsOnlyAmountAndFocusesAmount() {
        val state = WidgetDraftState(
            phoneDigits = "01060575945",
            phoneLabel = "أحمد",
            amountDigits = "250",
            activeField = WidgetField.PHONE
        )
        val next = WidgetDraftReducer.clearAmount(state)
        assertEquals("01060575945", next.phoneDigits)
        assertEquals("أحمد", next.phoneLabel)
        assertEquals("", next.amountDigits)
        assertEquals(WidgetField.AMOUNT, next.activeField)
    }

    @Test
    fun applyRecent_keepsAmountSafeUnlessExplicitlyProvided() {
        val state = WidgetDraftState(amountDigits = "150", activeField = WidgetField.PHONE)
        val phoneOnly = WidgetDraftReducer.applyRecent(state, "01060575945", "أحمد", amount = null)
        assertEquals("01060575945", phoneOnly.phoneDigits)
        assertEquals("أحمد", phoneOnly.phoneLabel)
        assertEquals("150", phoneOnly.amountDigits)
        assertEquals(WidgetField.AMOUNT, phoneOnly.activeField)

        val withAmount = WidgetDraftReducer.applyRecent(state, "01198765432", "سارة", amount = "500")
        assertEquals("01198765432", withAmount.phoneDigits)
        assertEquals("سارة", withAmount.phoneLabel)
        assertEquals("500", withAmount.amountDigits)
        assertEquals(WidgetField.AMOUNT, withAmount.activeField)

        val existingValid = WidgetDraftState(phoneDigits = "01060575945", amountDigits = "150", activeField = WidgetField.PHONE)
        val invalid = WidgetDraftReducer.applyRecent(existingValid, "019123", "خطأ", amount = "900")
        assertEquals(existingValid, invalid)
    }

    @Test
    fun applyEditedPhone_handlesValidPartialBlankAndInvalidInputs() {
        val state = WidgetDraftState(
            phoneDigits = "01060575945",
            phoneLabel = "أحمد",
            amountDigits = "200",
            activeField = WidgetField.PHONE
        )
        val valid = WidgetDraftReducer.applyEditedPhone(state, "+20 112 345 6789", "محمد")
        assertEquals("01123456789", valid.phoneDigits)
        assertEquals("محمد", valid.phoneLabel)
        assertEquals("200", valid.amountDigits)
        assertEquals(WidgetField.AMOUNT, valid.activeField)

        val partial = WidgetDraftReducer.applyEditedPhone(state, "٠١٠٦٠", "محمد")
        assertEquals("01060", partial.phoneDigits)
        assertEquals("", partial.phoneLabel)
        assertEquals(WidgetField.PHONE, partial.activeField)

        val cleared = WidgetDraftReducer.applyEditedPhone(state, "   ", "أحمد")
        assertEquals("", cleared.phoneDigits)
        assertEquals("", cleared.phoneLabel)
        assertEquals("200", cleared.amountDigits)
        assertEquals(WidgetField.PHONE, cleared.activeField)

        val unchanged = WidgetDraftReducer.applyEditedPhone(state, "لا يوجد رقم")
        assertEquals(state, unchanged)
    }

    @Test
    fun formatPhoneDraft_formatsProgressivelyInThreeGroups() {
        assertEquals("", WidgetDraftReducer.formatPhoneDraft(""))
        assertEquals("010", WidgetDraftReducer.formatPhoneDraft("010"))
        assertEquals("010 6057", WidgetDraftReducer.formatPhoneDraft("0106057"))
        assertEquals("010 6057 5945", WidgetDraftReducer.formatPhoneDraft("01060575945"))
    }

    @Test
    fun jsonRoundTrip_preservesStateAndRecoversFromMalformedJson() {
        val original = WidgetDraftState(
            phoneDigits = "01060575945",
            phoneLabel = "فاطمة",
            amountDigits = "350",
            activeField = WidgetField.AMOUNT
        )
        val decoded = WidgetDraftReducer.fromJson(WidgetDraftReducer.toJson(original))
        assertEquals(original, decoded)

        assertEquals(WidgetDraftState(), WidgetDraftReducer.fromJson(null))
        assertEquals(WidgetDraftState(), WidgetDraftReducer.fromJson(""))
        assertEquals(WidgetDraftState(), WidgetDraftReducer.fromJson("{not-json"))
        val sanitized = WidgetDraftReducer.fromJson(
            """{"phoneDigits":"01060575945999","phoneLabel":null,"amountDigits":"000","activeField":"UNKNOWN"}"""
        )
        assertEquals("01060575945", sanitized.phoneDigits)
        assertEquals("", sanitized.phoneLabel)
        assertEquals("", sanitized.amountDigits)
        assertEquals(WidgetField.PHONE, sanitized.activeField)
    }
}
