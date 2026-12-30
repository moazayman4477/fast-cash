package com.cashquick.ussd.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.domain.UpdateManifest
import com.cashquick.ussd.ui.MainActivity

object UpdateNotifier {

    const val CHANNEL_ID = "fast_cash_updates"
    private const val NOTIFICATION_ID_UPDATE = 4101
    private const val REQ_OPEN_UPDATE = 4102
    private const val NOTIFICATION_ID_INSTALLED = 4103
    private const val REQ_OPEN_INSTALLED = 4104

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_updates_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_updates_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun notifyUpdateAvailable(context: Context, manifest: UpdateManifest) {
        val title = context.getString(R.string.notif_update_available_title, manifest.versionName)
        val body = manifest.releaseNotesAr.ifBlank {
            context.getString(R.string.notif_update_available_body)
        }
        post(context, title, body)
    }

    fun notifyUpdateReady(context: Context, manifest: UpdateManifest) {
        val title = context.getString(R.string.notif_update_ready_title, manifest.versionName)
        val body = context.getString(R.string.notif_update_ready_body)
        post(context, title, body)
    }

    fun notifyUpdateInstalled(context: Context, versionName: String) {
        val title = context.getString(R.string.notif_update_installed_title, versionName)
        val body = context.getString(R.string.notif_update_installed_body)
        post(
            context = context,
            title = title,
            body = body,
            notificationId = NOTIFICATION_ID_INSTALLED,
            requestCode = REQ_OPEN_INSTALLED,
            openAboutUpdates = false
        )
    }

    fun cancel(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_UPDATE)
        } catch (_: SecurityException) {
            // Ignored if permission was revoked at runtime.
        }
    }

    private fun post(
        context: Context,
        title: String,
        body: String,
        notificationId: Int = NOTIFICATION_ID_UPDATE,
        requestCode: Int = REQ_OPEN_UPDATE,
        openAboutUpdates: Boolean = true
    ) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (openAboutUpdates) {
                putExtra(MainActivity.EXTRA_OPEN_ABOUT_UPDATES, true)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quick_tile)
            .setColor(ContextCompat.getColor(context, R.color.brand_red))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Notification permission revoked concurrently.
        }
    }
}
