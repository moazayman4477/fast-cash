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
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.analytics.PostHogClient
import com.cashquick.ussd.data.ContactsStore
import com.cashquick.ussd.data.WidgetDraftStore
import com.cashquick.ussd.domain.AmountResult
import com.cashquick.ussd.domain.ContactsStateReducer
import com.cashquick.ussd.domain.EgyptianCarrier
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.PhoneParseResult
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.domain.UssdCodeBuilder
import com.cashquick.ussd.domain.WidgetDraftReducer
import com.cashquick.ussd.domain.WidgetField
import com.cashquick.ussd.update.UpdateManager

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
            ACTION_WIDGET_COPY -> {
                handleCopyAction()
                finishSilently()
            }
            ACTION_WIDGET_BALANCE -> {
                PostHogClient.track(this, "balance_checked", mapOf("source" to "widget"))
                dialOrCopyFallback(UssdCodeBuilder.buildBalanceCode())
                finishSilently()
            }
            ACTION_WIDGET_FAVORITES -> showFavoritesPickerOverlay()
            ACTION_WIDGET_EDIT -> showPhoneEditOverlay()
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

    override fun onStart() {
        super.onStart()
        UpdateManager.onActivityStarted()
    }

    override fun onStop() {
        UpdateManager.onActivityStopped()
        super.onStop()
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

    private fun showFavoritesPickerOverlay() {
        setContentView(R.layout.dialog_widget_favorites)
        findViewById<View>(R.id.overlayBackdrop).setOnClickListener { finishSilently() }
        findViewById<View>(R.id.btnClosePicker).setOnClickListener { finishSilently() }

        val container = findViewById<LinearLayout>(R.id.pickerListContainer)
        val emptyView = findViewById<TextView>(R.id.tvPickerEmpty)
        val contacts = ContactsStore(this).load()

        if (contacts.favorites.isEmpty() && contacts.recents.isEmpty()) {
            emptyView.visibility = View.VISIBLE
            return
        }

        if (contacts.favorites.isNotEmpty()) {
            container.addView(buildSectionLabel(R.string.widget_picker_favorites))
            for (fav in contacts.favorites) {
                container.addView(buildPickerRow(container, fav, showAmountPill = false))
            }
        }

        if (contacts.recents.isNotEmpty()) {
            val header = buildSectionLabel(R.string.widget_picker_recents)
            if (contacts.favorites.isNotEmpty()) {
                (header.layoutParams as LinearLayout.LayoutParams).topMargin = dp(8)
            }
            container.addView(header)
            for (rec in contacts.recents) {
                container.addView(buildPickerRow(container, rec, showAmountPill = true))
            }
        }
    }

    private fun buildSectionLabel(titleRes: Int): TextView {
        val label = TextView(this).apply {
            text = getString(titleRes)
            setTextColor(ContextCompat.getColor(this@WidgetActionActivity, R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = ResourcesCompat.getFont(this@WidgetActionActivity, R.font.ibm_plex_sans_arabic_bold)
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }
        return label
    }

    private fun buildPickerRow(container: LinearLayout, contact: SavedContact, showAmountPill: Boolean): View {
        val row = layoutInflater.inflate(R.layout.item_widget_picker_row, container, false)
        val dot = row.findViewById<ImageView>(R.id.ivCarrierDot)
        val nameView = row.findViewById<TextView>(R.id.tvPickerName)
        val numberView = row.findViewById<TextView>(R.id.tvPickerNumber)
        val amountPill = row.findViewById<TextView>(R.id.btnPickerAmountPill)

        val parsed = EgyptianPhoneParser.parse(contact.number)
        dot.setImageResource(
            if (parsed is PhoneParseResult.Valid && parsed.carrier != EgyptianCarrier.VODAFONE) {
                R.drawable.ic_widget_dot_other
            } else {
                R.drawable.ic_widget_dot_ready
            }
        )

        val formatted = WidgetDraftReducer.formatPhoneDraft(contact.number)
        if (contact.label.isNotBlank()) {
            nameView.text = contact.label
            numberView.text = formatted
            numberView.visibility = View.VISIBLE
        } else {
            nameView.text = formatted
            nameView.textDirection = View.TEXT_DIRECTION_LTR
            numberView.visibility = View.GONE
        }

        row.setOnClickListener {
            WidgetDraftStore(this).update { current ->
                WidgetDraftReducer.applyRecent(current, contact.number, contact.label, amount = null)
            }
            QuickTransferWidgetProvider.refreshAll(this)
            finishSilently()
        }

        val lastAmount = contact.lastAmount
        if (showAmountPill && !lastAmount.isNullOrBlank()) {
            amountPill.visibility = View.VISIBLE
            amountPill.text = lastAmount
            amountPill.contentDescription = getString(R.string.cd_last_amount_format, lastAmount)
            amountPill.setOnClickListener {
                WidgetDraftStore(this).update { current ->
                    WidgetDraftReducer.applyRecent(current, contact.number, contact.label, amount = lastAmount)
                }
                QuickTransferWidgetProvider.refreshAll(this)
                finishSilently()
            }
        } else {
            amountPill.visibility = View.GONE
        }

        return row
    }

    private fun showPhoneEditOverlay() {
        setContentView(R.layout.dialog_widget_edit)
        val editText = findViewById<EditText>(R.id.etWidgetPhoneEdit)
        val draft = WidgetDraftStore(this).load()
        editText.setText(draft.phoneDigits)
        editText.setSelection(editText.text.length)

        val commitEdit = {
            hideKeyboard(editText)
            val raw = editText.text?.toString().orEmpty()
            val candidate = EgyptianPhoneParser.extractFromText(raw)
                ?: EgyptianPhoneParser.normalizeDirect(raw)
            val parsed = EgyptianPhoneParser.parse(candidate)
            val resolvedLabel = if (parsed is PhoneParseResult.Valid) {
                if (parsed.normalized == draft.phoneDigits && draft.phoneLabel.isNotBlank()) {
                    draft.phoneLabel
                } else {
                    ContactsStateReducer.findLabel(ContactsStore(this).load(), parsed.normalized)
                }
            } else {
                ""
            }
            WidgetDraftStore(this).update { current ->
                WidgetDraftReducer.applyEditedPhone(current, raw, resolvedLabel)
            }
            QuickTransferWidgetProvider.refreshAll(this)
            finishSilently()
        }

        findViewById<View>(R.id.overlayBackdrop).setOnClickListener {
            hideKeyboard(editText)
            finishSilently()
        }
        findViewById<View>(R.id.btnCancelEdit).setOnClickListener {
            hideKeyboard(editText)
            finishSilently()
        }
        findViewById<View>(R.id.btnSaveEdit).setOnClickListener { commitEdit() }
        editText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commitEdit()
                true
            } else {
                false
            }
        }

        editText.post {
            editText.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun handleCopyAction() {
        val validated = validateDraftForUssd() ?: return
        val code = UssdCodeBuilder.buildTransferCode(validated.first.normalized, validated.second.normalized)
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("USSD", code))
        showToast(getString(R.string.toast_copied, code))
    }

    private fun handleDialAction() {
        val validated = validateDraftForUssd() ?: return
        val phoneResult = validated.first
        val amountResult = validated.second

        val draftStore = WidgetDraftStore(this)
        val draft = draftStore.load()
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

    private fun validateDraftForUssd(): Pair<PhoneParseResult.Valid, AmountResult.Valid>? {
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
            return null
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
            return null
        }

        return phoneResult to amountResult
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

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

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
        const val ACTION_WIDGET_COPY = "com.cashquick.ussd.ACTION_WIDGET_COPY"
        const val ACTION_WIDGET_BALANCE = "com.cashquick.ussd.ACTION_WIDGET_BALANCE"
        const val ACTION_WIDGET_FAVORITES = "com.cashquick.ussd.ACTION_WIDGET_FAVORITES"
        const val ACTION_WIDGET_EDIT = "com.cashquick.ussd.ACTION_WIDGET_EDIT"
        private const val PASTE_FOCUS_TIMEOUT_MS = 600L
    }
}
