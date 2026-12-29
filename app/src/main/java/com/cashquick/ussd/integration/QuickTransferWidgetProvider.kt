package com.cashquick.ussd.integration

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.cashquick.ussd.R
import com.cashquick.ussd.data.ContactsStore
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.ui.MainActivity

class QuickTransferWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val favorites = ContactsStore(context).load().favorites
        for (widgetId in appWidgetIds) {
            val options = appWidgetManager.getAppWidgetOptions(widgetId)
            updateSingleWidget(context, appWidgetManager, widgetId, options, favorites)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val favorites = ContactsStore(context).load().favorites
        updateSingleWidget(context, appWidgetManager, appWidgetId, newOptions, favorites)
    }

    companion object {
        private const val EXPANDED_HEIGHT_DP = 110
        private const val REQ_NEW_TRANSFER = 1000
        private const val REQ_FAV_BASE = 2000

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, QuickTransferWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            val favorites = ContactsStore(context).load().favorites
            for (id in ids) {
                updateSingleWidget(context, manager, id, manager.getAppWidgetOptions(id), favorites)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            options: Bundle,
            favorites: List<SavedContact>
        ) {
            val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56)
            val isExpanded = minHeightDp >= EXPANDED_HEIGHT_DP
            val layoutId = if (isExpanded) {
                R.layout.widget_quick_transfer_expanded
            } else {
                R.layout.widget_quick_transfer_compact
            }
            val views = RemoteViews(context.packageName, layoutId)

            val newIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_FOCUS_PHONE, true)
            }
            val newPending = PendingIntent.getActivity(
                context,
                REQ_NEW_TRANSFER,
                newIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetBtnNew, newPending)
            views.setOnClickPendingIntent(R.id.widgetEmptyHint, newPending)

            val slotIds = if (isExpanded) {
                intArrayOf(
                    R.id.widgetFav1, R.id.widgetFav2, R.id.widgetFav3,
                    R.id.widgetFav4, R.id.widgetFav5, R.id.widgetFav6
                )
            } else {
                intArrayOf(R.id.widgetFav1, R.id.widgetFav2, R.id.widgetFav3)
            }

            if (favorites.isEmpty()) {
                views.setViewVisibility(R.id.widgetEmptyHint, View.VISIBLE)
                if (isExpanded) {
                    views.setViewVisibility(R.id.widgetRow1, View.GONE)
                    views.setViewVisibility(R.id.widgetRow2, View.GONE)
                }
                for (slotId in slotIds) {
                    views.setViewVisibility(slotId, View.GONE)
                }
            } else {
                views.setViewVisibility(R.id.widgetEmptyHint, View.GONE)
                if (isExpanded) {
                    views.setViewVisibility(R.id.widgetRow1, View.VISIBLE)
                    views.setViewVisibility(R.id.widgetRow2, if (favorites.size > 3) View.VISIBLE else View.GONE)
                }
                for (index in slotIds.indices) {
                    val slotId = slotIds[index]
                    if (index < favorites.size) {
                        val fav = favorites[index]
                        views.setViewVisibility(slotId, View.VISIBLE)
                        views.setTextViewText(slotId, displayChipTitle(fav))
                        val favIntent = Intent(context, MainActivity::class.java).apply {
                            action = "com.cashquick.ussd.ACTION_WIDGET_FAV_$index"
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            putExtra(MainActivity.EXTRA_PREFILL_NUMBER, fav.number)
                            putExtra(MainActivity.EXTRA_PREFILL_LABEL, fav.label)
                        }
                        val favPending = PendingIntent.getActivity(
                            context,
                            REQ_FAV_BASE + index,
                            favIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        views.setOnClickPendingIntent(slotId, favPending)
                    } else {
                        views.setViewVisibility(slotId, View.GONE)
                    }
                }
            }

            manager.updateAppWidget(widgetId, views)
        }

        private fun displayChipTitle(fav: SavedContact): String {
            if (fav.label.isNotBlank()) return fav.label
            return "\u200E.." + fav.number.takeLast(4)
        }
    }
}
