package com.cashquick.ussd.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.cashquick.ussd.BuildConfig
import com.cashquick.ussd.R
import com.cashquick.ussd.analytics.PostHogClient
import com.cashquick.ussd.domain.UpdateManifest
import com.cashquick.ussd.domain.UpdateMode
import com.cashquick.ussd.domain.UpdatePhase
import com.cashquick.ussd.domain.UpdateState
import com.cashquick.ussd.update.UpdateManager
import com.cashquick.ussd.update.UpdateNotifier

class AboutUpdatesDialog(
    private val activity: AppCompatActivity,
    private val onRequestInstall: (UpdateManifest) -> Unit,
    private val onRequestInstallPermission: () -> Unit,
    private val onRequestNotifications: () -> Unit
) {

    private var dialog: AlertDialog? = null
    private var autoInstallOnReady = false
    private var tvStatus: TextView? = null
    private var tvReleaseNotes: TextView? = null
    private var tvInstallHint: TextView? = null
    private var rowProgress: View? = null
    private var progressBar: ProgressBar? = null
    private var tvProgress: TextView? = null
    private var btnModeAuto: TextView? = null
    private var btnModeNotify: TextView? = null
    private var btnAction: TextView? = null
    private var btnEnableAutoInstall: TextView? = null
    private var btnEnableNotifs: TextView? = null

    private val mediumTypeface = ResourcesCompat.getFont(activity, R.font.ibm_plex_sans_arabic_medium)
    private val boldTypeface = ResourcesCompat.getFont(activity, R.font.ibm_plex_sans_arabic_bold)

    private val stateListener: (UpdateState) -> Unit = { state ->
        renderState(state)
    }

    fun isShowing(): Boolean = dialog?.isShowing == true

    fun dismiss() {
        autoInstallOnReady = false
        dialog?.dismiss()
    }

    fun show() {
        if (isShowing()) {
            renderState(UpdateManager.currentState(activity))
            refreshNotificationButton()
            return
        }

        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_about_updates, null)
        val tvVersion = view.findViewById<TextView>(R.id.tvAboutVersion)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAbout)
        tvStatus = view.findViewById(R.id.tvUpdateStatus)
        tvReleaseNotes = view.findViewById(R.id.tvReleaseNotes)
        tvInstallHint = view.findViewById(R.id.tvUpdateInstallHint)
        rowProgress = view.findViewById(R.id.rowUpdateProgress)
        progressBar = view.findViewById(R.id.progressUpdate)
        tvProgress = view.findViewById(R.id.tvUpdateProgress)
        btnModeAuto = view.findViewById(R.id.btnModeAuto)
        btnModeNotify = view.findViewById(R.id.btnModeNotify)
        btnAction = view.findViewById(R.id.btnUpdateAction)
        btnEnableAutoInstall = view.findViewById(R.id.btnEnableAutoInstall)
        btnEnableNotifs = view.findViewById(R.id.btnEnableNotifs)

        val rowLinkedin = view.findViewById<View>(R.id.rowLinkedin)
        val rowWhatsapp = view.findViewById<View>(R.id.rowWhatsapp)
        val rowEmail = view.findViewById<View>(R.id.rowEmail)

        tvVersion.text = activity.getString(R.string.about_version_format, BuildConfig.VERSION_NAME)

        btnClose.setOnClickListener { dialog?.dismiss() }

        btnModeAuto?.setOnClickListener {
            UpdateManager.setMode(activity, UpdateMode.AUTO_DOWNLOAD)
        }
        btnModeNotify?.setOnClickListener {
            UpdateManager.setMode(activity, UpdateMode.NOTIFY_ONLY)
        }
        btnAction?.setOnClickListener { onActionButtonTapped() }
        btnEnableAutoInstall?.setOnClickListener { onRequestInstallPermission() }
        btnEnableNotifs?.setOnClickListener { onRequestNotifications() }

        rowLinkedin.setOnClickListener {
            PostHogClient.track(activity, "developer_link_clicked", mapOf("channel" to "linkedin"))
            openUrlWithFallback(activity.getString(R.string.about_linkedin_url))
        }
        rowWhatsapp.setOnClickListener {
            PostHogClient.track(activity, "developer_link_clicked", mapOf("channel" to "whatsapp"))
            openUrlWithFallback(activity.getString(R.string.about_whatsapp_url))
        }
        rowEmail.setOnClickListener {
            PostHogClient.track(activity, "developer_link_clicked", mapOf("channel" to "email"))
            openEmailWithFallback(activity.getString(R.string.about_email_raw))
        }

        val created = AlertDialog.Builder(activity)
            .setView(view)
            .create()
        created.setOnDismissListener {
            UpdateManager.removeListener(stateListener)
            autoInstallOnReady = false
            dialog = null
            tvStatus = null
            tvReleaseNotes = null
            tvInstallHint = null
            rowProgress = null
            progressBar = null
            tvProgress = null
            btnModeAuto = null
            btnModeNotify = null
            btnAction = null
            btnEnableAutoInstall = null
            btnEnableNotifs = null
        }

        dialog = created
        created.show()
        created.window?.decorView?.layoutDirection = View.LAYOUT_DIRECTION_RTL

        UpdateManager.addListener(stateListener)
        renderState(UpdateManager.currentState(activity))
        refreshInstallPermissionUi()
        refreshNotificationButton()
    }

    fun refreshInstallPermissionUi() {
        val state = UpdateManager.currentState(activity)
        val canInstall = UpdateManager.canRequestPackageInstalls(activity)
        val isAuto = state.mode == UpdateMode.AUTO_DOWNLOAD
        val supportsSilent = UpdateManager.supportsSilentSelfUpdate()

        btnEnableAutoInstall?.visibility = if (isAuto && !canInstall &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && supportsSilent
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }

        tvInstallHint?.setText(
            when {
                !isAuto -> R.string.update_install_hint_notify_only
                supportsSilent && canInstall -> R.string.update_install_hint_silent_ready
                supportsSilent -> R.string.update_install_hint_silent_needs_perm
                else -> R.string.update_install_hint
            }
        )
    }

    fun refreshNotificationButton() {
        val button = btnEnableNotifs ?: return
        val needsPrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !UpdateNotifier.canPostNotifications(activity)
        button.visibility = if (needsPrompt) View.VISIBLE else View.GONE
    }

    private fun onActionButtonTapped() {
        val state = UpdateManager.currentState(activity)
        val manifest = state.remoteManifest
        when (state.phase) {
            UpdatePhase.READY_TO_INSTALL -> {
                if (manifest != null) onRequestInstall(manifest)
            }
            UpdatePhase.AVAILABLE -> {
                if (manifest != null) {
                    autoInstallOnReady = true
                    UpdateManager.startDownloadAsync(activity, manifest, auto = false)
                } else {
                    UpdateManager.checkAsync(activity, force = true)
                }
            }
            UpdatePhase.CHECKING, UpdatePhase.DOWNLOADING, UpdatePhase.INSTALLING -> Unit
            UpdatePhase.IDLE, UpdatePhase.UP_TO_DATE, UpdatePhase.ERROR -> {
                if (state.phase == UpdatePhase.ERROR && state.downloadedVersionCode > 0 && manifest != null) {
                    onRequestInstall(manifest)
                } else {
                    autoInstallOnReady = state.phase == UpdatePhase.ERROR && state.mode == UpdateMode.AUTO_DOWNLOAD
                    UpdateManager.checkAsync(activity, force = true)
                }
            }
        }
    }

    private fun renderState(state: UpdateState) {
        val statusView = tvStatus ?: return
        val notesView = tvReleaseNotes ?: return
        val progressRow = rowProgress ?: return
        val bar = progressBar ?: return
        val pctView = tvProgress ?: return
        val autoBtn = btnModeAuto ?: return
        val notifyBtn = btnModeNotify ?: return
        val actionBtn = btnAction ?: return

        val isAuto = state.mode == UpdateMode.AUTO_DOWNLOAD
        styleSegment(autoBtn, selected = isAuto)
        styleSegment(notifyBtn, selected = !isAuto)
        refreshInstallPermissionUi()

        val manifest = state.remoteManifest
        when (state.phase) {
            UpdatePhase.IDLE -> {
                statusView.text = activity.getString(R.string.update_status_idle)
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                notesView.visibility = View.GONE
                progressRow.visibility = View.GONE
                styleAction(actionBtn, R.string.update_btn_check, primary = false, enabled = true)
            }
            UpdatePhase.CHECKING -> {
                statusView.text = activity.getString(R.string.update_status_checking)
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                notesView.visibility = View.GONE
                progressRow.visibility = View.GONE
                styleAction(actionBtn, R.string.update_btn_checking, primary = false, enabled = false)
            }
            UpdatePhase.UP_TO_DATE -> {
                statusView.text = activity.getString(R.string.update_status_up_to_date)
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.text_secondary))
                notesView.visibility = View.GONE
                progressRow.visibility = View.GONE
                styleAction(actionBtn, R.string.update_btn_check, primary = false, enabled = true)
            }
            UpdatePhase.AVAILABLE -> {
                statusView.text = activity.getString(
                    R.string.update_status_available,
                    manifest?.versionName.orEmpty()
                )
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.brand_red_accent))
                bindReleaseNotes(notesView, manifest)
                progressRow.visibility = View.GONE
                styleAction(actionBtn, R.string.update_btn_download, primary = true, enabled = true)
            }
            UpdatePhase.DOWNLOADING -> {
                statusView.text = activity.getString(
                    R.string.update_status_downloading,
                    manifest?.versionName.orEmpty()
                )
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                bindReleaseNotes(notesView, manifest)
                progressRow.visibility = View.VISIBLE
                bar.isIndeterminate = false
                bar.progress = state.downloadProgressPct
                pctView.visibility = View.VISIBLE
                pctView.text = activity.getString(R.string.update_progress_format, state.downloadProgressPct)
                styleAction(actionBtn, R.string.update_btn_downloading, primary = false, enabled = false)
            }
            UpdatePhase.READY_TO_INSTALL -> {
                statusView.text = activity.getString(
                    R.string.update_status_ready,
                    manifest?.versionName.orEmpty()
                )
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.brand_red_accent))
                bindReleaseNotes(notesView, manifest)
                progressRow.visibility = View.GONE
                styleAction(actionBtn, R.string.update_btn_install, primary = true, enabled = true)
                if (autoInstallOnReady && manifest != null && isShowing()) {
                    autoInstallOnReady = false
                    onRequestInstall(manifest)
                }
            }
            UpdatePhase.INSTALLING -> {
                statusView.text = activity.getString(
                    R.string.update_status_installing,
                    manifest?.versionName.orEmpty()
                )
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
                bindReleaseNotes(notesView, manifest)
                progressRow.visibility = View.VISIBLE
                bar.isIndeterminate = true
                pctView.visibility = View.GONE
                styleAction(actionBtn, R.string.update_btn_installing, primary = false, enabled = false)
            }
            UpdatePhase.ERROR -> {
                autoInstallOnReady = false
                statusView.text = state.errorMessage ?: activity.getString(R.string.update_err_generic)
                statusView.setTextColor(ContextCompat.getColor(activity, R.color.error_text))
                bindReleaseNotes(notesView, manifest)
                progressRow.visibility = View.GONE
                val actionLabel = when {
                    state.downloadedVersionCode > 0 && manifest != null -> R.string.update_btn_install
                    manifest != null -> R.string.update_btn_download
                    else -> R.string.update_btn_check
                }
                styleAction(
                    actionBtn,
                    actionLabel,
                    primary = state.downloadedVersionCode > 0 && manifest != null,
                    enabled = true
                )
            }
        }
    }

    private fun bindReleaseNotes(view: TextView, manifest: UpdateManifest?) {
        val notes = manifest?.releaseNotesAr.orEmpty().trim()
        if (notes.isNotEmpty()) {
            view.text = notes
            view.visibility = View.VISIBLE
        } else {
            view.visibility = View.GONE
        }
    }

    private fun styleSegment(view: TextView, selected: Boolean) {
        view.setBackgroundResource(if (selected) R.drawable.bg_pill_selected else R.drawable.bg_pill)
        view.setTextColor(
            ContextCompat.getColor(
                activity,
                if (selected) R.color.brand_red_accent else R.color.text_primary
            )
        )
        view.typeface = if (selected) boldTypeface else mediumTypeface
    }

    private fun styleAction(view: TextView, labelRes: Int, primary: Boolean, enabled: Boolean) {
        view.setText(labelRes)
        view.isEnabled = enabled
        view.alpha = if (enabled) 1.0f else 0.6f
        view.setBackgroundResource(if (primary) R.drawable.bg_btn_primary else R.drawable.bg_btn_secondary)
        view.setTextColor(
            ContextCompat.getColor(
                activity,
                if (primary) R.color.text_on_primary else R.color.text_primary
            )
        )
    }

    private fun openUrlWithFallback(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            copyToClipboardAndToast(url)
        }
    }

    private fun openEmailWithFallback(email: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email"))
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            copyToClipboardAndToast(email)
        }
    }

    private fun copyToClipboardAndToast(value: String) {
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Contact", value))
        Toast.makeText(
            activity,
            activity.getString(R.string.toast_link_copied, value),
            Toast.LENGTH_SHORT
        ).show()
    }
}
