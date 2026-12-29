package com.cashquick.ussd.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.data.ContactsStore
import com.cashquick.ussd.domain.AmountResult
import com.cashquick.ussd.domain.ContactsState
import com.cashquick.ussd.domain.ContactsStateReducer
import com.cashquick.ussd.domain.EgyptianCarrier
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.FavoriteActionResult
import com.cashquick.ussd.domain.PhoneParseResult
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.domain.UssdCodeBuilder
import com.cashquick.ussd.integration.AppShortcutManager
import com.cashquick.ussd.integration.QuickTransferWidgetProvider

class MainActivity : AppCompatActivity() {

    private lateinit var store: ContactsStore
    private var contactsState = ContactsState()
    private var attachedContactNumber = ""
    private var attachedContactLabel = ""

    private var updatingPhoneText = false
    private var updatingAmountText = false

    private lateinit var etPhone: EditText
    private lateinit var etAmount: EditText
    private lateinit var btnClearPhone: ImageButton
    private lateinit var btnStar: ImageButton
    private lateinit var rowPhoneFeedback: View
    private lateinit var tvCarrierBadge: TextView
    private lateinit var tvFormattedPhone: TextView
    private lateinit var tvPhoneStatus: TextView
    private lateinit var tvContactLabel: TextView
    private lateinit var tvAmountError: TextView
    private lateinit var tvCodePreview: TextView

    private lateinit var quickAmountChips: List<Pair<String, TextView>>
    private lateinit var containerFavorites: LinearLayout
    private lateinit var tvEmptyFavorites: TextView
    private lateinit var containerRecents: LinearLayout
    private lateinit var tvEmptyRecents: TextView
    private lateinit var btnClearRecents: TextView

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        readPickedContact(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = ContactsStore(this)
        bindViews()
        setupInputHandlers()
        setupButtons()
        reloadContactsAndRender()
        AppShortcutManager.syncFavorites(this, contactsState.favorites)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun bindViews() {
        etPhone = findViewById(R.id.etPhone)
        etAmount = findViewById(R.id.etAmount)
        btnClearPhone = findViewById(R.id.btnClearPhone)
        btnStar = findViewById(R.id.btnStar)
        rowPhoneFeedback = findViewById(R.id.rowPhoneFeedback)
        tvCarrierBadge = findViewById(R.id.tvCarrierBadge)
        tvFormattedPhone = findViewById(R.id.tvFormattedPhone)
        tvPhoneStatus = findViewById(R.id.tvPhoneStatus)
        tvContactLabel = findViewById(R.id.tvContactLabel)
        tvAmountError = findViewById(R.id.tvAmountError)
        tvCodePreview = findViewById(R.id.tvCodePreview)

        quickAmountChips = listOf(
            "100" to findViewById(R.id.chip100),
            "200" to findViewById(R.id.chip200),
            "500" to findViewById(R.id.chip500),
            "1000" to findViewById(R.id.chip1000)
        )

        containerFavorites = findViewById(R.id.containerFavorites)
        tvEmptyFavorites = findViewById(R.id.tvEmptyFavorites)
        containerRecents = findViewById(R.id.containerRecents)
        tvEmptyRecents = findViewById(R.id.tvEmptyRecents)
        btnClearRecents = findViewById(R.id.btnClearRecents)

        findViewById<TextView>(R.id.btnPaste).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_paste, 0, 0, 0)
        findViewById<TextView>(R.id.btnContacts).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_contacts, 0, 0, 0)
        findViewById<TextView>(R.id.btnTransfer).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_dial, 0, 0, 0)
        findViewById<TextView>(R.id.btnCopy).setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_copy, 0, 0, 0)
    }

    private fun setupInputHandlers() {
        etPhone.filters = arrayOf(DigitInputFilters.phoneNormalizingFilter())
        etPhone.addTextChangedListener(object : TextWatcher {
            private var isInsertion = false

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                isInsertion = after > 0
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                if (updatingPhoneText) return
                val raw = s?.toString().orEmpty()
                if (isInsertion) {
                    val extracted = EgyptianPhoneParser.extractFromText(raw)
                        ?: if (EgyptianPhoneParser.parse(raw) is PhoneParseResult.Valid) {
                            EgyptianPhoneParser.normalizeDirect(raw)
                        } else {
                            null
                        }
                    if (extracted != null && extracted != raw) {
                        setPhoneTextProgrammatically(extracted)
                        return
                    }
                }

                syncAttachedLabelWithPhone(raw)
                updatePhoneUi()
                updatePreview()
            }
        })

        etAmount.filters = arrayOf(
            DigitInputFilters.amountDigitsOnlyFilter(),
            InputFilter.LengthFilter(UssdCodeBuilder.MAX_AMOUNT_DIGITS)
        )
        etAmount.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updatingAmountText) return
                val raw = s?.toString().orEmpty()
                if (raw.length > 1 && raw.startsWith("0")) {
                    val normalized = UssdCodeBuilder.normalizeAmount(raw)
                    val target = if (normalized == "0") "" else normalized
                    setAmountTextProgrammatically(target)
                }
                tvAmountError.visibility = View.GONE
                updateQuickAmountChips()
                updatePreview()
            }
        })
        etAmount.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                performTransfer()
                true
            } else {
                false
            }
        }
    }

    private fun setupButtons() {
        findViewById<View>(R.id.btnBalance).setOnClickListener {
            dialOrCopyFallback(UssdCodeBuilder.buildBalanceCode())
        }

        btnClearPhone.setOnClickListener {
            attachLabel("", "")
            setPhoneTextProgrammatically("")
            etPhone.requestFocus()
        }

        btnStar.setOnClickListener { onStarTapped() }
        findViewById<View>(R.id.btnPaste).setOnClickListener { pasteFromClipboard() }
        findViewById<View>(R.id.btnContacts).setOnClickListener { launchContactPicker() }
        findViewById<View>(R.id.btnTransfer).setOnClickListener { performTransfer() }
        findViewById<View>(R.id.btnCopy).setOnClickListener { copyCurrentCode() }
        btnClearRecents.setOnClickListener { confirmClearRecents() }

        for ((value, chip) in quickAmountChips) {
            chip.setOnClickListener {
                setAmountTextProgrammatically(value)
                tvAmountError.visibility = View.GONE
                updateQuickAmountChips()
                updatePreview()
            }
        }
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) return
        when (incoming.action) {
            Intent.ACTION_SEND -> {
                val isPlainText = incoming.type?.substringBefore(';')?.trim()
                    .equals("text/plain", ignoreCase = true)
                if (isPlainText) {
                    val sharedText = incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
                    val extracted = EgyptianPhoneParser.extractFromText(sharedText)
                    if (extracted != null) {
                        attachLabel(extracted, ContactsStateReducer.findLabel(contactsState, extracted))
                        setPhoneTextProgrammatically(extracted)
                        clearAmountField()
                        focusAmountWithKeyboard()
                    } else {
                        showToast(getString(R.string.toast_no_number_in_share))
                    }
                }
            }
            else -> {
                val prefillNumber = incoming.getStringExtra(EXTRA_PREFILL_NUMBER)
                if (!prefillNumber.isNullOrBlank()) {
                    val normalized = EgyptianPhoneParser.normalizeDirect(prefillNumber)
                    val prefillLabel = incoming.getStringExtra(EXTRA_PREFILL_LABEL).orEmpty()
                    attachLabel(
                        normalized,
                        prefillLabel.ifBlank { ContactsStateReducer.findLabel(contactsState, normalized) }
                    )
                    setPhoneTextProgrammatically(normalized)
                    clearAmountField()
                    focusAmountWithKeyboard()
                } else if (incoming.getBooleanExtra(EXTRA_FOCUS_PHONE, false)) {
                    attachLabel("", "")
                    setPhoneTextProgrammatically("")
                    clearAmountField()
                    etPhone.requestFocus()
                    showKeyboard(etPhone)
                }
            }
        }
    }

    private fun pasteFromClipboard() {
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
        if (extracted != null) {
            attachLabel(extracted, ContactsStateReducer.findLabel(contactsState, extracted))
            setPhoneTextProgrammatically(extracted)
            focusAmountWithKeyboard()
        } else {
            showToast(getString(R.string.toast_no_number_in_clipboard))
        }
    }

    private fun launchContactPicker() {
        val pickIntent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
        try {
            contactPickerLauncher.launch(pickIntent)
        } catch (_: ActivityNotFoundException) {
            showToast(getString(R.string.toast_no_contacts_app))
        }
    }

    private fun readPickedContact(uri: Uri) {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
        )
        try {
            contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val rawNumber = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else ""
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val normalized = EgyptianPhoneParser.extractFromText(rawNumber)
                        ?: EgyptianPhoneParser.normalizeDirect(rawNumber)
                    attachLabel(normalized, displayName.trim())
                    setPhoneTextProgrammatically(normalized)
                    if (EgyptianPhoneParser.parse(normalized) is PhoneParseResult.Valid) {
                        focusAmountWithKeyboard()
                    }
                }
            }
        } catch (_: SecurityException) {
            showToast(getString(R.string.toast_no_contacts_app))
        }
    }

    private fun onStarTapped() {
        val parseResult = EgyptianPhoneParser.parse(etPhone.text.toString())
        if (parseResult !is PhoneParseResult.Valid) {
            showPhoneValidationError(parseResult)
            return
        }
        val number = parseResult.normalized
        if (ContactsStateReducer.isFavorite(contactsState, number)) {
            contactsState = store.removeFavorite(number)
            onContactsStateMutated(favoritesChanged = true)
            showToast(getString(R.string.toast_favorite_removed))
        } else {
            val suggested = attachedContactLabel.ifBlank {
                ContactsStateReducer.findLabel(contactsState, number)
            }
            showFavoriteLabelDialog(
                title = getString(R.string.dialog_favorite_title),
                initialLabel = suggested,
                number = number
            )
        }
    }

    private fun showFavoriteLabelDialog(title: String, initialLabel: String, number: String) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_favorite_label, null)
        val input = view.findViewById<EditText>(R.id.etFavoriteLabel)
        input.setText(initialLabel)
        input.setSelection(input.text.length)

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(view)
            .setPositiveButton(R.string.dialog_save) { _, _ ->
                val label = input.text.toString().trim()
                when (val result = store.saveFavorite(number, label)) {
                    is FavoriteActionResult.Updated -> {
                        contactsState = result.state
                        if (EgyptianPhoneParser.normalizeDirect(etPhone.text.toString()) == number) {
                            attachLabel(number, label)
                            syncAttachedLabelWithPhone(etPhone.text.toString())
                        }
                        onContactsStateMutated(favoritesChanged = true)
                        showToast(getString(R.string.toast_favorite_saved))
                    }
                    FavoriteActionResult.LimitReached -> {
                        showToast(getString(R.string.toast_favorite_limit))
                    }
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun performTransfer() {
        val codePair = validateAndBuildCode() ?: return
        val (validPhone, validAmount) = codePair
        val code = UssdCodeBuilder.buildTransferCode(validPhone.normalized, validAmount.normalized)

        val previousFavorites = contactsState.favorites
        contactsState = store.recordTransfer(
            number = validPhone.normalized,
            label = attachedContactLabel,
            amount = validAmount.normalized
        )
        onContactsStateMutated(favoritesChanged = contactsState.favorites != previousFavorites)
        dialOrCopyFallback(code)
    }

    private fun copyCurrentCode() {
        val codePair = validateAndBuildCode() ?: return
        val (validPhone, validAmount) = codePair
        val code = UssdCodeBuilder.buildTransferCode(validPhone.normalized, validAmount.normalized)
        copyToClipboard(code)
        showToast(getString(R.string.toast_copied, code))
    }

    private fun validateAndBuildCode(): Pair<PhoneParseResult.Valid, AmountResult.Valid>? {
        val phoneResult = EgyptianPhoneParser.parse(etPhone.text.toString())
        if (phoneResult !is PhoneParseResult.Valid) {
            showPhoneValidationError(phoneResult)
            etPhone.requestFocus()
            return null
        }

        val amountResult = UssdCodeBuilder.validateAmount(etAmount.text.toString())
        if (amountResult !is AmountResult.Valid) {
            tvAmountError.text = when (amountResult) {
                AmountResult.Empty -> getString(R.string.err_amount_empty)
                AmountResult.InvalidZero -> getString(R.string.err_amount_zero)
                is AmountResult.Valid -> ""
            }
            tvAmountError.visibility = View.VISIBLE
            etAmount.requestFocus()
            return null
        }

        tvAmountError.visibility = View.GONE
        return phoneResult to amountResult
    }

    private fun dialOrCopyFallback(ussdCode: String) {
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse(UssdCodeBuilder.toDialUriString(ussdCode)))
        try {
            startActivity(dialIntent)
        } catch (_: ActivityNotFoundException) {
            copyToClipboard(ussdCode)
            showToast(getString(R.string.toast_no_dialer_copied))
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("USSD", text))
    }

    private fun confirmClearRecents() {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_clear_recents_title)
            .setMessage(R.string.dialog_clear_recents_message)
            .setPositiveButton(R.string.btn_clear_all) { _, _ ->
                contactsState = store.clearRecents()
                onContactsStateMutated(favoritesChanged = false)
                showToast(getString(R.string.toast_recents_cleared))
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun setPhoneTextProgrammatically(value: String) {
        updatingPhoneText = true
        etPhone.setText(value)
        etPhone.setSelection(etPhone.text.length)
        updatingPhoneText = false
        syncAttachedLabelWithPhone(value)
        updatePhoneUi()
        updatePreview()
    }

    private fun setAmountTextProgrammatically(value: String) {
        updatingAmountText = true
        etAmount.setText(value)
        etAmount.setSelection(etAmount.text.length)
        updatingAmountText = false
    }

    private fun clearAmountField() {
        setAmountTextProgrammatically("")
        tvAmountError.visibility = View.GONE
        updateQuickAmountChips()
        updatePreview()
    }

    private fun attachLabel(number: String, label: String) {
        attachedContactNumber = number
        attachedContactLabel = label.trim()
    }

    private fun syncAttachedLabelWithPhone(rawPhone: String) {
        val normalized = EgyptianPhoneParser.normalizeDirect(rawPhone)
        if (normalized != attachedContactNumber) {
            attachedContactNumber = normalized
            attachedContactLabel = if (normalized.length == 11) {
                ContactsStateReducer.findLabel(contactsState, normalized)
            } else {
                ""
            }
        }
        tvContactLabel.text = attachedContactLabel
        tvContactLabel.visibility = if (attachedContactLabel.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun updatePhoneUi() {
        val raw = etPhone.text.toString()
        btnClearPhone.visibility = if (raw.isNotEmpty()) View.VISIBLE else View.GONE

        when (val result = EgyptianPhoneParser.parse(raw)) {
            PhoneParseResult.Empty -> {
                rowPhoneFeedback.visibility = View.GONE
                updateStarIcon(isFav = false, enabled = false)
            }
            is PhoneParseResult.Valid -> {
                rowPhoneFeedback.visibility = View.VISIBLE
                applyCarrierBadge(tvCarrierBadge, result.carrier)
                tvCarrierBadge.visibility = View.VISIBLE
                tvFormattedPhone.text = result.formatted
                tvFormattedPhone.visibility = View.VISIBLE
                if (result.carrier == EgyptianCarrier.VODAFONE) {
                    tvPhoneStatus.text = ""
                } else {
                    tvPhoneStatus.text = getString(R.string.note_other_wallet)
                    tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                }
                updateStarIcon(
                    isFav = ContactsStateReducer.isFavorite(contactsState, result.normalized),
                    enabled = true
                )
            }
            is PhoneParseResult.Incomplete -> {
                rowPhoneFeedback.visibility = View.VISIBLE
                if (result.carrierHint != null) {
                    applyCarrierBadge(tvCarrierBadge, result.carrierHint)
                    tvCarrierBadge.visibility = View.VISIBLE
                } else {
                    tvCarrierBadge.visibility = View.GONE
                }
                tvFormattedPhone.visibility = View.GONE
                tvPhoneStatus.text = getString(R.string.phone_counter_format, result.digits.length)
                tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                updateStarIcon(isFav = false, enabled = false)
            }
            is PhoneParseResult.InvalidPrefix, is PhoneParseResult.InvalidLength -> {
                showPhoneValidationError(result)
                updateStarIcon(isFav = false, enabled = false)
            }
        }
    }

    private fun showPhoneValidationError(result: PhoneParseResult) {
        rowPhoneFeedback.visibility = View.VISIBLE
        tvCarrierBadge.visibility = View.GONE
        tvFormattedPhone.visibility = View.GONE
        tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.error_text))
        tvPhoneStatus.text = when (result) {
            PhoneParseResult.Empty -> getString(R.string.err_phone_empty)
            is PhoneParseResult.InvalidPrefix -> getString(R.string.err_phone_prefix)
            is PhoneParseResult.InvalidLength, is PhoneParseResult.Incomplete ->
                getString(R.string.err_phone_length)
            is PhoneParseResult.Valid -> ""
        }
    }

    private fun updateStarIcon(isFav: Boolean, enabled: Boolean) {
        btnStar.setImageResource(if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
        btnStar.alpha = if (enabled) 1.0f else 0.45f
    }

    private fun updateQuickAmountChips() {
        val current = UssdCodeBuilder.normalizeAmount(etAmount.text.toString())
        for ((value, chip) in quickAmountChips) {
            val selected = current == value
            chip.setBackgroundResource(if (selected) R.drawable.bg_pill_selected else R.drawable.bg_pill)
            chip.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (selected) R.color.brand_red else R.color.text_primary
                )
            )
        }
    }

    private fun updatePreview() {
        val phoneResult = EgyptianPhoneParser.parse(etPhone.text.toString())
        val phonePart = when (phoneResult) {
            is PhoneParseResult.Valid -> phoneResult.normalized
            is PhoneParseResult.Incomplete -> phoneResult.digits
            else -> ""
        }
        val amountResult = UssdCodeBuilder.validateAmount(etAmount.text.toString())
        val amountPart = (amountResult as? AmountResult.Valid)?.normalized.orEmpty()
        tvCodePreview.text = UssdCodeBuilder.buildPreviewCode(phonePart, amountPart)
    }

    private fun reloadContactsAndRender() {
        contactsState = store.load()
        renderLists()
        updatePhoneUi()
        updateQuickAmountChips()
        updatePreview()
    }

    private fun onContactsStateMutated(favoritesChanged: Boolean) {
        renderLists()
        updatePhoneUi()
        if (favoritesChanged) {
            QuickTransferWidgetProvider.refreshAll(this)
            AppShortcutManager.syncFavorites(this, contactsState.favorites)
        }
    }

    private fun renderLists() {
        val inflater = LayoutInflater.from(this)

        containerFavorites.removeAllViews()
        tvEmptyFavorites.visibility = if (contactsState.favorites.isEmpty()) View.VISIBLE else View.GONE
        for (fav in contactsState.favorites) {
            val row = inflater.inflate(R.layout.item_favorite, containerFavorites, false)
            val title = row.findViewById<TextView>(R.id.tvFavTitle)
            val number = row.findViewById<TextView>(R.id.tvFavNumber)
            val carrierBadge = row.findViewById<TextView>(R.id.tvFavCarrier)

            val formatted = EgyptianPhoneParser.formatForDisplay(fav.number)
            if (fav.label.isNotEmpty()) {
                title.text = fav.label
                title.textDirection = View.TEXT_DIRECTION_ANY_RTL
                number.text = formatted
                number.visibility = View.VISIBLE
            } else {
                title.text = formatted
                title.textDirection = View.TEXT_DIRECTION_LTR
                number.visibility = View.GONE
            }

            val carrier = EgyptianPhoneParser.carrierForPrefix(fav.number)
            if (carrier != null) {
                applyCarrierBadge(carrierBadge, carrier)
                carrierBadge.visibility = View.VISIBLE
            } else {
                carrierBadge.visibility = View.GONE
            }

            row.setOnClickListener {
                attachLabel(fav.number, fav.label)
                setPhoneTextProgrammatically(fav.number)
                tvAmountError.visibility = View.GONE
                focusAmountWithKeyboard()
            }
            row.setOnLongClickListener {
                showFavoriteOptionsDialog(fav)
                true
            }
            containerFavorites.addView(row)
        }

        containerRecents.removeAllViews()
        val hasRecents = contactsState.recents.isNotEmpty()
        tvEmptyRecents.visibility = if (hasRecents) View.GONE else View.VISIBLE
        btnClearRecents.visibility = if (hasRecents) View.VISIBLE else View.GONE
        for (rec in contactsState.recents) {
            val row = inflater.inflate(R.layout.item_recent, containerRecents, false)
            val title = row.findViewById<TextView>(R.id.tvRecTitle)
            val sub = row.findViewById<TextView>(R.id.tvRecSub)
            val pill = row.findViewById<TextView>(R.id.btnLastAmountPill)
            val star = row.findViewById<ImageButton>(R.id.btnRecStar)

            val formatted = EgyptianPhoneParser.formatForDisplay(rec.number)
            if (rec.label.isNotEmpty()) {
                title.text = rec.label
                title.textDirection = View.TEXT_DIRECTION_ANY_RTL
                sub.text = formatted
                sub.textDirection = View.TEXT_DIRECTION_LTR
            } else {
                title.text = formatted
                title.textDirection = View.TEXT_DIRECTION_LTR
                val carrier = EgyptianPhoneParser.carrierForPrefix(rec.number)
                sub.text = carrier?.let { carrierName(it) }.orEmpty()
                sub.textDirection = View.TEXT_DIRECTION_ANY_RTL
            }

            // Safety rule: tapping Recent fills phone number ONLY.
            row.setOnClickListener {
                attachLabel(rec.number, rec.label)
                setPhoneTextProgrammatically(rec.number)
                tvAmountError.visibility = View.GONE
                focusAmountWithKeyboard()
            }

            if (!rec.lastAmount.isNullOrBlank()) {
                pill.text = getString(R.string.amount_pill_format, rec.lastAmount)
                pill.visibility = View.VISIBLE
                pill.setOnClickListener {
                    attachLabel(rec.number, rec.label)
                    setPhoneTextProgrammatically(rec.number)
                    setAmountTextProgrammatically(rec.lastAmount)
                    tvAmountError.visibility = View.GONE
                    updateQuickAmountChips()
                    updatePreview()
                }
            } else {
                pill.visibility = View.GONE
            }

            val isFav = ContactsStateReducer.isFavorite(contactsState, rec.number)
            star.setImageResource(if (isFav) R.drawable.ic_star_filled else R.drawable.ic_star_outline)
            star.setOnClickListener {
                if (ContactsStateReducer.isFavorite(contactsState, rec.number)) {
                    contactsState = store.removeFavorite(rec.number)
                    onContactsStateMutated(favoritesChanged = true)
                    showToast(getString(R.string.toast_favorite_removed))
                } else {
                    showFavoriteLabelDialog(
                        title = getString(R.string.dialog_favorite_title),
                        initialLabel = rec.label,
                        number = rec.number
                    )
                }
            }
            containerRecents.addView(row)
        }
    }

    private fun showFavoriteOptionsDialog(fav: SavedContact) {
        val options = arrayOf(getString(R.string.dialog_rename), getString(R.string.dialog_remove))
        AlertDialog.Builder(this)
            .setTitle(fav.label.ifEmpty { EgyptianPhoneParser.formatForDisplay(fav.number) })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> showFavoriteLabelDialog(
                        title = getString(R.string.dialog_rename_title),
                        initialLabel = fav.label,
                        number = fav.number
                    )
                    1 -> {
                        contactsState = store.removeFavorite(fav.number)
                        onContactsStateMutated(favoritesChanged = true)
                        showToast(getString(R.string.toast_favorite_removed))
                    }
                }
            }
            .show()
    }

    private fun applyCarrierBadge(badge: TextView, carrier: EgyptianCarrier) {
        badge.text = carrierName(carrier)
        if (carrier == EgyptianCarrier.VODAFONE) {
            badge.setBackgroundResource(R.drawable.bg_badge_vodafone)
            badge.setTextColor(ContextCompat.getColor(this, R.color.brand_red))
        } else {
            badge.setBackgroundResource(R.drawable.bg_badge_other)
            badge.setTextColor(ContextCompat.getColor(this, R.color.badge_other_text))
        }
    }

    private fun carrierName(carrier: EgyptianCarrier): String = when (carrier) {
        EgyptianCarrier.VODAFONE -> getString(R.string.carrier_vodafone)
        EgyptianCarrier.E_AND -> getString(R.string.carrier_e_and)
        EgyptianCarrier.ORANGE -> getString(R.string.carrier_orange)
        EgyptianCarrier.WE -> getString(R.string.carrier_we)
    }

    private fun focusAmountWithKeyboard() {
        etAmount.requestFocus()
        etAmount.setSelection(etAmount.text.length)
        showKeyboard(etAmount)
    }

    private fun showKeyboard(target: View) {
        target.post {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_PREFILL_NUMBER = "extra_prefill_number"
        const val EXTRA_PREFILL_LABEL = "extra_prefill_label"
        const val EXTRA_FOCUS_PHONE = "extra_focus_phone"
    }
}
