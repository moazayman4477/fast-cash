package com.cashquick.ussd.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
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
import androidx.appcompat.widget.TooltipCompat
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.analytics.PostHogClient
import com.cashquick.ussd.data.ContactsStore
import com.cashquick.ussd.domain.AmountResult
import com.cashquick.ussd.domain.ContactsState
import com.cashquick.ussd.domain.ContactsStateReducer
import com.cashquick.ussd.domain.EgyptianCarrier
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.FavoriteActionResult
import com.cashquick.ussd.domain.PhoneParseResult
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.domain.UpdateManifest
import com.cashquick.ussd.domain.UpdateState
import com.cashquick.ussd.domain.UssdCodeBuilder
import com.cashquick.ussd.integration.AppShortcutManager
import com.cashquick.ussd.integration.QuickTransferWidgetProvider
import com.cashquick.ussd.update.InstallLaunchResult
import com.cashquick.ussd.update.UpdateManager
import com.cashquick.ussd.update.UpdateNotifier

class MainActivity : AppCompatActivity() {

    private lateinit var store: ContactsStore
    private var contactsState = ContactsState()
    private var attachedContactNumber = ""
    private var attachedContactLabel = ""

    private var updatingPhoneText = false
    private var updatingAmountText = false
    private var mediumTypeface: Typeface? = null
    private var boldTypeface: Typeface? = null

    private lateinit var btnAbout: ImageButton
    private lateinit var viewUpdateBadge: View
    private lateinit var btnBalance: ImageButton
    private lateinit var etPhone: EditText
    private lateinit var etAmount: EditText
    private lateinit var btnClearPhone: ImageButton
    private lateinit var btnStar: ImageButton
    private lateinit var btnPaste: ImageButton
    private lateinit var btnContacts: ImageButton
    private lateinit var rowPhonePrimaryFeedback: View
    private lateinit var tvCarrierBadge: TextView
    private lateinit var tvFormattedPhone: TextView
    private lateinit var tvPhoneStatus: TextView
    private lateinit var tvContactLabel: TextView
    private lateinit var tvAmountError: TextView
    private lateinit var rowCodePreview: View
    private lateinit var tvCodePreview: TextView
    private lateinit var btnCopy: ImageButton
    private lateinit var btnTransfer: ImageButton

    private lateinit var quickAmountChips: List<Pair<String, TextView>>
    private lateinit var sectionFavorites: View
    private lateinit var containerFavorites: LinearLayout
    private lateinit var cardRecents: View
    private lateinit var containerRecents: LinearLayout
    private lateinit var btnClearRecents: ImageButton

    private lateinit var aboutUpdatesDialog: AboutUpdatesDialog
    private var pendingInstallManifest: UpdateManifest? = null

    private val updateBadgeListener: (UpdateState) -> Unit = {
        updateBadgeVisibility()
    }

    private val contactPickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult
        readPickedContact(uri)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        aboutUpdatesDialog.refreshNotificationButton()
        if (!isGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            showOpenNotificationSettingsDialog()
        }
    }

    private val unknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val manifest = pendingInstallManifest
        pendingInstallManifest = null
        aboutUpdatesDialog.refreshInstallPermissionUi()
        if (manifest != null && UpdateManager.canRequestPackageInstalls(this)) {
            handleInstallRequest(manifest)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        setContentView(R.layout.activity_main)
        store = ContactsStore(this)
        aboutUpdatesDialog = AboutUpdatesDialog(
            activity = this,
            onRequestInstall = ::handleInstallRequest,
            onRequestInstallPermission = { requestUnknownSourcesPermission(manifest = null) },
            onRequestNotifications = ::requestUpdateNotificationsPermission
        )
        bindViews()
        setupInputHandlers()
        setupButtons()
        reloadContactsAndRender()
        QuickTransferWidgetProvider.refreshAll(this)
        AppShortcutManager.syncFavorites(this, contactsState.favorites)
        UpdateManager.addListener(updateBadgeListener)
        UpdateManager.schedulePeriodicCheck(this)
        updateBadgeVisibility()
        val launchSource = resolveLaunchSource(intent)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        PostHogClient.trackSessionLifecycle(
            context = this,
            source = launchSource,
            favoritesCount = contactsState.favorites.size
        )
    }

    override fun onStart() {
        super.onStart()
        UpdateManager.onActivityStarted()
    }

    override fun onResume() {
        super.onResume()
        reloadContactsAndRender()
        UpdateManager.reconcileInstallingState(this)
        updateBadgeVisibility()
        aboutUpdatesDialog.refreshInstallPermissionUi()
        aboutUpdatesDialog.refreshNotificationButton()
        UpdateManager.checkAsync(this, force = false)
        PostHogClient.flushAsync(this)
    }

    override fun onStop() {
        UpdateManager.onActivityStopped()
        super.onStop()
    }

    override fun onDestroy() {
        UpdateManager.removeListener(updateBadgeListener)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun bindViews() {
        btnAbout = findViewById(R.id.btnAbout)
        viewUpdateBadge = findViewById(R.id.viewUpdateBadge)
        btnBalance = findViewById(R.id.btnBalance)
        etPhone = findViewById(R.id.etPhone)
        etAmount = findViewById(R.id.etAmount)
        btnClearPhone = findViewById(R.id.btnClearPhone)
        btnStar = findViewById(R.id.btnStar)
        btnPaste = findViewById(R.id.btnPaste)
        btnContacts = findViewById(R.id.btnContacts)
        rowPhonePrimaryFeedback = findViewById(R.id.rowPhonePrimaryFeedback)
        tvCarrierBadge = findViewById(R.id.tvCarrierBadge)
        tvFormattedPhone = findViewById(R.id.tvFormattedPhone)
        tvPhoneStatus = findViewById(R.id.tvPhoneStatus)
        tvContactLabel = findViewById(R.id.tvContactLabel)
        tvAmountError = findViewById(R.id.tvAmountError)
        rowCodePreview = findViewById(R.id.rowCodePreview)
        tvCodePreview = findViewById(R.id.tvCodePreview)
        btnCopy = findViewById(R.id.btnCopy)
        btnTransfer = findViewById(R.id.btnTransfer)

        quickAmountChips = listOf(
            "100" to findViewById(R.id.chip100),
            "200" to findViewById(R.id.chip200),
            "500" to findViewById(R.id.chip500),
            "1000" to findViewById(R.id.chip1000)
        )

        sectionFavorites = findViewById(R.id.sectionFavorites)
        containerFavorites = findViewById(R.id.containerFavorites)
        cardRecents = findViewById(R.id.cardRecents)
        containerRecents = findViewById(R.id.containerRecents)
        btnClearRecents = findViewById(R.id.btnClearRecents)

        TooltipCompat.setTooltipText(btnAbout, getString(R.string.cd_about_updates))
        TooltipCompat.setTooltipText(btnBalance, getString(R.string.tooltip_balance))
        TooltipCompat.setTooltipText(btnClearPhone, getString(R.string.cd_clear))
        TooltipCompat.setTooltipText(btnStar, getString(R.string.cd_favorite))
        TooltipCompat.setTooltipText(btnPaste, getString(R.string.cd_paste))
        TooltipCompat.setTooltipText(btnContacts, getString(R.string.cd_contacts))
        TooltipCompat.setTooltipText(btnCopy, getString(R.string.btn_copy))
        TooltipCompat.setTooltipText(btnTransfer, getString(R.string.btn_transfer))
        TooltipCompat.setTooltipText(btnClearRecents, getString(R.string.cd_clear_recents))

        mediumTypeface = ResourcesCompat.getFont(this, R.font.ibm_plex_sans_arabic_medium)
        boldTypeface = ResourcesCompat.getFont(this, R.font.ibm_plex_sans_arabic_bold)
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
        btnAbout.setOnClickListener {
            aboutUpdatesDialog.show()
        }

        btnBalance.setOnClickListener {
            PostHogClient.track(this, "balance_checked", mapOf("source" to "app"))
            dialOrCopyFallback(UssdCodeBuilder.buildBalanceCode())
        }

        btnClearPhone.setOnClickListener {
            attachLabel("", "")
            setPhoneTextProgrammatically("")
            etPhone.requestFocus()
        }

        btnStar.setOnClickListener { onStarTapped() }
        btnPaste.setOnClickListener { pasteFromClipboard() }
        btnContacts.setOnClickListener { launchContactPicker() }
        rowCodePreview.setOnClickListener { copyCurrentCode() }
        btnCopy.setOnClickListener { copyCurrentCode() }
        btnTransfer.setOnClickListener { performTransfer() }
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
        if (incoming.getBooleanExtra(EXTRA_OPEN_ABOUT_UPDATES, false)) {
            incoming.removeExtra(EXTRA_OPEN_ABOUT_UPDATES)
            aboutUpdatesDialog.show()
            return
        }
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
                val prefillAmount = incoming.getStringExtra(EXTRA_PREFILL_AMOUNT)
                val validPrefillAmount = prefillAmount
                    ?.let { UssdCodeBuilder.validateAmount(it) as? AmountResult.Valid }
                    ?.normalized

                if (!prefillNumber.isNullOrBlank()) {
                    val normalized = EgyptianPhoneParser.normalizeDirect(prefillNumber)
                    val prefillLabel = incoming.getStringExtra(EXTRA_PREFILL_LABEL).orEmpty()
                    attachLabel(
                        normalized,
                        prefillLabel.ifBlank { ContactsStateReducer.findLabel(contactsState, normalized) }
                    )
                    setPhoneTextProgrammatically(normalized)
                    if (validPrefillAmount != null) {
                        setAmountTextProgrammatically(validPrefillAmount)
                        tvAmountError.visibility = View.GONE
                        updateQuickAmountChips()
                        updatePreview()
                    } else {
                        clearAmountField()
                        if (EgyptianPhoneParser.parse(normalized) is PhoneParseResult.Valid) {
                            focusAmountWithKeyboard()
                        } else {
                            etPhone.requestFocus()
                            showKeyboard(etPhone)
                        }
                    }
                } else if (validPrefillAmount != null) {
                    attachLabel("", "")
                    setPhoneTextProgrammatically("")
                    setAmountTextProgrammatically(validPrefillAmount)
                    tvAmountError.visibility = View.GONE
                    updateQuickAmountChips()
                    updatePreview()
                    etPhone.requestFocus()
                    showKeyboard(etPhone)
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
            PostHogClient.track(this, "favorite_removed", mapOf("favorites_count" to contactsState.favorites.size))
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

        val builder = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(view)
            .setPositiveButton(R.string.dialog_save) { _, _ ->
                val label = input.text.toString().trim()
                val alreadyFav = ContactsStateReducer.isFavorite(contactsState, number)
                when (val result = store.saveFavorite(number, label)) {
                    is FavoriteActionResult.Updated -> {
                        contactsState = result.state
                        if (EgyptianPhoneParser.normalizeDirect(etPhone.text.toString()) == number) {
                            attachLabel(number, label)
                            syncAttachedLabelWithPhone(etPhone.text.toString())
                        }
                        onContactsStateMutated(favoritesChanged = true)
                        if (!alreadyFav) {
                            PostHogClient.track(
                                this,
                                "favorite_saved",
                                mapOf("favorites_count" to contactsState.favorites.size)
                            )
                        }
                        showToast(getString(R.string.toast_favorite_saved))
                    }
                    FavoriteActionResult.LimitReached -> {
                        showToast(getString(R.string.toast_favorite_limit))
                    }
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
        showRtlDialog(builder)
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
        PostHogClient.track(
            this,
            "transfer_initiated",
            mapOf(
                "source" to "app",
                "carrier" to if (validPhone.carrier == EgyptianCarrier.VODAFONE) "vodafone" else "other"
            )
        )
        dialOrCopyFallback(code)
    }

    private fun copyCurrentCode() {
        val codePair = validateAndBuildCode() ?: return
        val (validPhone, validAmount) = codePair
        val code = UssdCodeBuilder.buildTransferCode(validPhone.normalized, validAmount.normalized)
        copyToClipboard(code)
        PostHogClient.track(this, "ussd_copied", mapOf("source" to "app"))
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
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.dialog_clear_recents_title)
            .setMessage(R.string.dialog_clear_recents_message)
            .setPositiveButton(R.string.btn_clear_all) { _, _ ->
                contactsState = store.clearRecents()
                onContactsStateMutated(favoritesChanged = false)
                showToast(getString(R.string.toast_recents_cleared))
            }
            .setNegativeButton(R.string.dialog_cancel, null)
        showRtlDialog(builder)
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
        } else if (attachedContactLabel.isEmpty() && normalized.length == 11) {
            attachedContactLabel = ContactsStateReducer.findLabel(contactsState, normalized)
        }
        tvContactLabel.text = attachedContactLabel
        tvContactLabel.visibility = if (attachedContactLabel.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun updatePhoneUi() {
        val raw = etPhone.text.toString()
        btnClearPhone.visibility = if (raw.isNotEmpty()) View.VISIBLE else View.GONE

        when (val result = EgyptianPhoneParser.parse(raw)) {
            PhoneParseResult.Empty -> {
                rowPhonePrimaryFeedback.visibility = View.GONE
                tvCarrierBadge.visibility = View.GONE
                tvFormattedPhone.visibility = View.GONE
                tvPhoneStatus.visibility = View.GONE
                updateStarIcon(isFav = false, enabled = false)
            }
            is PhoneParseResult.Valid -> {
                rowPhonePrimaryFeedback.visibility = View.VISIBLE
                applyCarrierBadge(tvCarrierBadge, result.carrier)
                tvCarrierBadge.visibility = View.VISIBLE
                tvFormattedPhone.text = result.formatted
                tvFormattedPhone.visibility = View.VISIBLE
                if (result.carrier == EgyptianCarrier.VODAFONE) {
                    tvPhoneStatus.visibility = View.GONE
                } else {
                    tvPhoneStatus.text = getString(R.string.note_other_wallet)
                    tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                    tvPhoneStatus.visibility = View.VISIBLE
                }
                updateStarIcon(
                    isFav = ContactsStateReducer.isFavorite(contactsState, result.normalized),
                    enabled = true
                )
            }
            is PhoneParseResult.Incomplete -> {
                if (result.carrierHint != null) {
                    rowPhonePrimaryFeedback.visibility = View.VISIBLE
                    applyCarrierBadge(tvCarrierBadge, result.carrierHint)
                    tvCarrierBadge.visibility = View.VISIBLE
                } else {
                    rowPhonePrimaryFeedback.visibility = View.GONE
                    tvCarrierBadge.visibility = View.GONE
                }
                tvFormattedPhone.visibility = View.GONE
                tvPhoneStatus.text = getString(R.string.phone_counter_format, result.digits.length)
                tvPhoneStatus.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
                tvPhoneStatus.visibility = View.VISIBLE
                updateStarIcon(isFav = false, enabled = false)
            }
            is PhoneParseResult.InvalidPrefix, is PhoneParseResult.InvalidLength -> {
                showPhoneValidationError(result)
                updateStarIcon(isFav = false, enabled = false)
            }
        }
    }

    private fun showPhoneValidationError(result: PhoneParseResult) {
        rowPhonePrimaryFeedback.visibility = View.GONE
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
        tvPhoneStatus.visibility = if (tvPhoneStatus.text.isNotEmpty()) View.VISIBLE else View.GONE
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
                    if (selected) R.color.brand_red_accent else R.color.text_primary
                )
            )
            chip.typeface = if (selected) boldTypeface else mediumTypeface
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
        syncAttachedLabelWithPhone(etPhone.text.toString())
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
        sectionFavorites.visibility = if (contactsState.favorites.isEmpty()) View.GONE else View.VISIBLE
        for (fav in contactsState.favorites) {
            val chip = inflater.inflate(R.layout.item_favorite, containerFavorites, false)
            val dot = chip.findViewById<View>(R.id.viewFavDot)
            val title = chip.findViewById<TextView>(R.id.tvFavTitle)

            val carrier = EgyptianPhoneParser.carrierForPrefix(fav.number)
            dot.setBackgroundResource(
                if (carrier == EgyptianCarrier.VODAFONE) R.drawable.bg_dot_vodafone else R.drawable.bg_dot_other
            )

            val formatted = EgyptianPhoneParser.formatForDisplay(fav.number)
            if (fav.label.isNotEmpty()) {
                title.text = fav.label
                title.textDirection = View.TEXT_DIRECTION_ANY_RTL
            } else {
                title.text = formatted
                title.textDirection = View.TEXT_DIRECTION_LTR
            }

            chip.setOnClickListener {
                attachLabel(fav.number, fav.label)
                setPhoneTextProgrammatically(fav.number)
                tvAmountError.visibility = View.GONE
                focusAmountWithKeyboard()
            }
            chip.setOnLongClickListener {
                showFavoriteOptionsDialog(fav)
                true
            }
            containerFavorites.addView(chip)
        }

        containerRecents.removeAllViews()
        val hasRecents = contactsState.recents.isNotEmpty()
        cardRecents.visibility = if (hasRecents) View.VISIBLE else View.GONE
        for (rec in contactsState.recents) {
            val row = inflater.inflate(R.layout.item_recent, containerRecents, false)
            val title = row.findViewById<TextView>(R.id.tvRecTitle)
            val sub = row.findViewById<TextView>(R.id.tvRecSub)
            val pill = row.findViewById<TextView>(R.id.btnLastAmountPill)
            val star = row.findViewById<ImageButton>(R.id.btnRecStar)
            val removeBtn = row.findViewById<ImageButton>(R.id.btnRecRemove)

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
            row.setOnLongClickListener {
                showRecentOptionsDialog(rec)
                true
            }

            if (!rec.lastAmount.isNullOrBlank()) {
                pill.text = rec.lastAmount
                val cdAmount = getString(R.string.cd_last_amount_format, rec.lastAmount)
                pill.contentDescription = cdAmount
                TooltipCompat.setTooltipText(pill, cdAmount)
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
            TooltipCompat.setTooltipText(star, getString(R.string.cd_favorite))
            star.setOnClickListener {
                if (ContactsStateReducer.isFavorite(contactsState, rec.number)) {
                    contactsState = store.removeFavorite(rec.number)
                    onContactsStateMutated(favoritesChanged = true)
                    PostHogClient.track(this, "favorite_removed", mapOf("favorites_count" to contactsState.favorites.size))
                    showToast(getString(R.string.toast_favorite_removed))
                } else {
                    showFavoriteLabelDialog(
                        title = getString(R.string.dialog_favorite_title),
                        initialLabel = rec.label,
                        number = rec.number
                    )
                }
            }

            TooltipCompat.setTooltipText(removeBtn, getString(R.string.cd_remove_recent))
            removeBtn.setOnClickListener {
                removeSingleRecent(rec.number)
            }
            containerRecents.addView(row)
        }
    }

    private fun removeSingleRecent(number: String) {
        contactsState = store.removeRecent(number)
        onContactsStateMutated(favoritesChanged = false)
        showToast(getString(R.string.toast_recent_removed))
    }

    private fun showRecentOptionsDialog(rec: SavedContact) {
        val isFav = ContactsStateReducer.isFavorite(contactsState, rec.number)
        val favLabel = getString(if (isFav) R.string.dialog_remove_favorite else R.string.dialog_add_favorite)
        val options = arrayOf(getString(R.string.cd_remove_recent), favLabel)
        val builder = AlertDialog.Builder(this)
            .setTitle(rec.label.ifEmpty { EgyptianPhoneParser.formatForDisplay(rec.number) })
            .setItems(options) { _, which ->
                when (which) {
                    0 -> removeSingleRecent(rec.number)
                    1 -> {
                        if (isFav) {
                            contactsState = store.removeFavorite(rec.number)
                            onContactsStateMutated(favoritesChanged = true)
                            PostHogClient.track(
                                this,
                                "favorite_removed",
                                mapOf("favorites_count" to contactsState.favorites.size)
                            )
                            showToast(getString(R.string.toast_favorite_removed))
                        } else {
                            showFavoriteLabelDialog(
                                title = getString(R.string.dialog_favorite_title),
                                initialLabel = rec.label,
                                number = rec.number
                            )
                        }
                    }
                }
            }
        showRtlDialog(builder)
    }

    private fun showFavoriteOptionsDialog(fav: SavedContact) {
        val options = arrayOf(getString(R.string.dialog_rename), getString(R.string.dialog_remove))
        val builder = AlertDialog.Builder(this)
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
                        PostHogClient.track(this, "favorite_removed", mapOf("favorites_count" to contactsState.favorites.size))
                        showToast(getString(R.string.toast_favorite_removed))
                    }
                }
            }
        showRtlDialog(builder)
    }

    private fun showRtlDialog(builder: AlertDialog.Builder) {
        val dialog = builder.create()
        dialog.show()
        dialog.window?.decorView?.layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    private fun applyCarrierBadge(badge: TextView, carrier: EgyptianCarrier) {
        badge.text = carrierName(carrier)
        if (carrier == EgyptianCarrier.VODAFONE) {
            badge.setBackgroundResource(R.drawable.bg_badge_vodafone)
            badge.setTextColor(ContextCompat.getColor(this, R.color.brand_red_accent))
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

    private fun updateBadgeVisibility() {
        if (!::viewUpdateBadge.isInitialized) return
        viewUpdateBadge.visibility = if (UpdateManager.hasActionableUpdate(this)) View.VISIBLE else View.GONE
    }

    private fun resolveLaunchSource(incoming: Intent?): String {
        if (incoming == null) return "launcher"
        if (incoming.getBooleanExtra(EXTRA_OPEN_ABOUT_UPDATES, false)) return "notification"
        if (incoming.action == Intent.ACTION_SEND) return "share"
        if (incoming.action == "com.cashquick.ussd.widget.ACTION_OPEN_FROM_WIDGET") return "widget"
        if (incoming.hasExtra(EXTRA_PREFILL_NUMBER) || incoming.getBooleanExtra(EXTRA_FOCUS_PHONE, false)) {
            return "shortcut"
        }
        return "launcher"
    }

    private fun handleInstallRequest(manifest: UpdateManifest) {
        UpdateManager.launchInstall(this, manifest) { result ->
            if (isFinishing || isDestroyed) return@launchInstall
            when (result) {
                InstallLaunchResult.Launched -> Unit
                InstallLaunchResult.NeedsUnknownSourcesPermission -> {
                    requestUnknownSourcesPermission(manifest)
                }
                InstallLaunchResult.MissingFile -> {
                    UpdateManager.startDownloadAsync(this, manifest, auto = false)
                }
                InstallLaunchResult.NoInstaller -> {
                    showToast(getString(R.string.update_err_no_installer))
                }
            }
        }
    }

    private fun requestUnknownSourcesPermission(manifest: UpdateManifest?) {
        pendingInstallManifest = manifest
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.dialog_unknown_sources_title)
            .setMessage(R.string.dialog_unknown_sources_msg)
            .setPositiveButton(R.string.dialog_open_settings) { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                    try {
                        unknownSourcesLauncher.launch(settingsIntent)
                    } catch (_: ActivityNotFoundException) {
                        showToast(getString(R.string.update_err_no_installer))
                    }
                }
            }
            .setNegativeButton(R.string.dialog_cancel) { _, _ ->
                pendingInstallManifest = null
            }
        showRtlDialog(builder)
    }

    private fun requestUpdateNotificationsPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        when {
            checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED -> {
                UpdateNotifier.ensureChannel(this)
                aboutUpdatesDialog.refreshNotificationButton()
            }
            shouldShowRequestPermissionRationale(permission) -> {
                val builder = AlertDialog.Builder(this)
                    .setTitle(R.string.dialog_notif_rationale_title)
                    .setMessage(R.string.dialog_notif_rationale_msg)
                    .setPositiveButton(R.string.dialog_allow) { _, _ ->
                        notificationPermissionLauncher.launch(permission)
                    }
                    .setNegativeButton(R.string.dialog_cancel, null)
                showRtlDialog(builder)
            }
            else -> {
                notificationPermissionLauncher.launch(permission)
            }
        }
    }

    private fun showOpenNotificationSettingsDialog() {
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.dialog_notif_rationale_title)
            .setMessage(R.string.dialog_notif_settings_msg)
            .setPositiveButton(R.string.dialog_open_settings) { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                }
                try {
                    startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    Unit
                }
            }
            .setNegativeButton(R.string.dialog_cancel, null)
        showRtlDialog(builder)
    }

    companion object {
        const val EXTRA_PREFILL_NUMBER = "extra_prefill_number"
        const val EXTRA_PREFILL_LABEL = "extra_prefill_label"
        const val EXTRA_PREFILL_AMOUNT = "extra_prefill_amount"
        const val EXTRA_FOCUS_PHONE = "extra_focus_phone"
        const val EXTRA_OPEN_ABOUT_UPDATES = "extra_open_about_updates"
    }
}
