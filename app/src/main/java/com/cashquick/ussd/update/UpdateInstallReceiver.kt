package com.cashquick.ussd.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat

class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_INSTALL_RESULT) return
        val appContext = context.applicationContext
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val versionCode = intent.getIntExtra(EXTRA_VERSION_CODE, 0)
        val userInitiated = intent.getBooleanExtra(EXTRA_USER_INITIATED, false)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_INTENT,
                    Intent::class.java
                )
                UpdateManager.onInstallNeedsUserAction(
                    context = appContext,
                    versionCode = versionCode,
                    confirmIntent = confirmIntent,
                    userInitiated = userInitiated
                )
            }
            PackageInstaller.STATUS_SUCCESS -> {
                UpdateManager.onInstallSucceeded(appContext, versionCode)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                UpdateManager.onInstallAborted(appContext, versionCode, userInitiated)
            }
            else -> {
                UpdateManager.onInstallFailed(appContext, versionCode, userInitiated)
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.cashquick.ussd.update.ACTION_INSTALL_RESULT"
        const val EXTRA_VERSION_CODE = "extra_version_code"
        const val EXTRA_USER_INITIATED = "extra_user_initiated"
    }
}
