package com.cashquick.ussd.integration

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.cashquick.ussd.R
import com.cashquick.ussd.analytics.PostHogClient
import com.cashquick.ussd.data.ContactsStore
import com.cashquick.ussd.data.WidgetDraftStore
import com.cashquick.ussd.domain.AmountResult
import com.cashquick.ussd.domain.ContactsStateReducer
import com.cashquick.ussd.domain.EgyptianCarrier
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.PhoneParseResult
import com.cashquick.ussd.domain.UssdCodeBuilder
import com.cashquick.ussd.domain.WidgetDraftReducer
import com.cashquick.ussd.domain.WidgetField

class WidgetActionActivity : AppCompatActivity() {

    private var pendingPaste = false
    private var actionHandled = false

    private val pasteFallbackRunnable = Runnable {
        if (pendingPaste && !actionHandled) {
            actionHandled = true
            pendingPaste = false
            performPasteFromClipboard()
            finishSilently()
        }
    }

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                readPickedContactIntoWidget(uri)
            }
        }
        finishSilently()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        suppressOpenTransition()

        when (intent?.action) {
            ACTION_WIDGET_PASTE -> {
                pendingPaste = true
                window.decorView.postDelayed(pasteFallbackRunnable, PASTE_FOCUS_TIMEOUT_MS)
            }
            ACTION_WIDGET_PICK_CONTACT -> {
                if (savedInstanceState == null) {
                    launchContactPicker()
                }
            }
            ACTION_WIDGET_DIAL -> {
                handleDialAction()
                finishSilently()
            }
            ACTION_WIDGET_BALANCE -> {
                PostHogClient.track(this, "balance_checked", mapOf("source" to "widget"))
                dialOrCopyFallback(UssdCodeBuilder.buildBalanceCode())
                finishSilently()
            }
            else -> finishSilently()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && pendingPaste && !actionHandled) {
            actionHandled = true
            pendingPaste = false
            window.decorView.removeCallbacks(pasteFallbackRunnable)
            performPasteFromClipboard()
            finishSilently()
        }
    }

    override fun onDestroy() {
        window?.decorView?.removeCallbacks(pasteFallbackRunnable)
        super.onDestroy()
    }

    private fun performPasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip
        if (clip == null || clip.itemCount == 0) {
            showToast(getString(R.string.toast_clipboard_empty))
            return
        }
        val text = clip.getItemAt(0).coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            showToast(getString(R.string.toast_clipboard_empty))
            return
        }
        val extracted = EgyptianPhoneParser.extractFromText(text)
        if (extracted == null) {
            showToast(getString(R.string.toast_no_number_in_clipboard))
            return
        }
        val knownLabel = ContactsStateReducer.findLabel(ContactsStore(this).load(), extracted)
        WidgetDraftStore(this).update { current ->
            WidgetDraftReducer.applyContact(current, extracted, knownLabel)
        }
        QuickTransferWidgetProvider.refreshAll(this)
        showToast(getString(R.string.toast_widget_pasted))
    }

    private fun launchContactPicker() {
        val pickIntent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
        try {
            contactPickerLauncher.launch(pickIntent)
        } catch (_: ActivityNotFoundException) {
            showToast(getString(R.string.toast_no_contacts_app))
            finishSilently()
        }
    }

    private fun readPickedContactIntoWidget(uri: Uri) {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
        )
        try {
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return
                val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val rawNumber = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else ""
                val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""

                val candidate = EgyptianPhoneParser.extractFromText(rawNumber)
                    ?: EgyptianPhoneParser.normalizeDirect(rawNumber)
                val parsed = EgyptianPhoneParser.parse(candidate)
                if (parsed is PhoneParseResult.Valid) {
                    val resolvedLabel = displayName.trim().ifEmpty {
                        ContactsStateReducer.findLabel(ContactsStore(this).load(), parsed.normalized)
                    }
                    WidgetDraftStore(this).update { current ->
                        WidgetDraftReducer.applyContact(current, parsed.normalized, resolvedLabel)
                    }
                    QuickTransferWidgetProvider.refreshAll(this)
                } else {
                    showToast(getString(R.string.toast_no_number_in_contact))
                }
            }
        } catch (_: SecurityException) {
            showToast(getString(R.string.toast_no_contacts_app))
        }
    }

    private fun handleDialAction() {
        val draftStore = WidgetDraftStore(this)
        val draft = draftStore.load()

        val phoneResult = EgyptianPhoneParser.parse(draft.phoneDigits)
        if (phoneResult !is PhoneParseResult.Valid) {
            draftStore.update { WidgetDraftReducer.selectField(it, WidgetField.PHONE) }
            QuickTransferWidgetProvider.refreshAll(this)
            val errRes = when (phoneResult) {
                PhoneParseResult.Empty -> R.string.err_phone_empty
                is PhoneParseResult.InvalidPrefix -> R.string.err_phone_prefix
                is PhoneParseResult.Incomplete, is PhoneParseResult.InvalidLength -> R.string.err_phone_length
                is PhoneParseResult.Valid -> R.string.err_phone_empty
            }
            showToast(getString(errRes))
            return
        }

        val amountResult = UssdCodeBuilder.validateAmount(draft.amountDigits)
        if (amountResult !is AmountResult.Valid) {
            draftStore.update { WidgetDraftReducer.selectField(it, WidgetField.AMOUNT) }
            QuickTransferWidgetProvider.refreshAll(this)
            val errRes = when (amountResult) {
                AmountResult.Empty -> R.string.err_amount_empty
                AmountResult.InvalidZero -> R.string.err_amount_zero
                is AmountResult.Valid -> R.string.err_amount_empty
            }
            showToast(getString(errRes))
            return
        }

        val code = UssdCodeBuilder.buildTransferCode(phoneResult.normalized, amountResult.normalized)
        val contactsStore = ContactsStore(this)
        val previousFavorites = contactsStore.load().favorites
        val nextContacts = contactsStore.recordTransfer(
            number = phoneResult.normalized,
            label = draft.phoneLabel,
            amount = amountResult.normalized
        )
        if (nextContacts.favorites != previousFavorites) {
            AppShortcutManager.syncFavorites(this, nextContacts.favorites)
        }

        draftStore.clear()
        QuickTransferWidgetProvider.refreshAll(this)
        PostHogClient.track(
            this,
            "transfer_initiated",
            mapOf(
                "source" to "widget",
                "carrier" to if (phoneResult.carrier == EgyptianCarrier.VODAFONE) "vodafone" else "other"
            )
        )
        dialOrCopyFallback(code)
    }

    private fun dialOrCopyFallback(ussdCode: String) {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse(UssdCodeBuilder.toDialUriString(ussdCode))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(dialIntent)
        } catch (_: ActivityNotFoundException) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("USSD", ussdCode))
            showToast(getString(R.string.toast_no_dialer_copied))
        }
    }

    private fun suppressOpenTransition() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun finishSilently() {
        if (isFinishing) return
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_WIDGET_PASTE = "com.cashquick.ussd.ACTION_WIDGET_PASTE"
        const val ACTION_WIDGET_PICK_CONTACT = "com.cashquick.ussd.ACTION_WIDGET_PICK_CONTACT"
        const val ACTION_WIDGET_DIAL = "com.cashquick.ussd.ACTION_WIDGET_DIAL"
        const val ACTION_WIDGET_BALANCE = "com.cashquick.ussd.ACTION_WIDGET_BALANCE"
        private const val PASTE_FOCUS_TIMEOUT_MS = 600L
    }
}
