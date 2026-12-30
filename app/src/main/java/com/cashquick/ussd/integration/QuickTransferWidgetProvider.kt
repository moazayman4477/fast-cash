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
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.data.WidgetDraftStore
import com.cashquick.ussd.domain.EgyptianCarrier
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.PhoneParseResult
import com.cashquick.ussd.domain.WidgetDraftReducer
import com.cashquick.ussd.domain.WidgetDraftState
import com.cashquick.ussd.domain.WidgetField
import com.cashquick.ussd.ui.MainActivity
import com.cashquick.ussd.update.UpdateManager

class QuickTransferWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DIGIT -> {
                val digit = intent.getCharExtra(EXTRA_DIGIT, '\u0000')
                if (digit != '\u0000') {
                    WidgetDraftStore(context).update { WidgetDraftReducer.appendDigit(it, digit) }
                    refreshAll(context)
                }
                return
            }
            ACTION_BACKSPACE -> {
                WidgetDraftStore(context).update { WidgetDraftReducer.backspace(it) }
                refreshAll(context)
                return
            }
            ACTION_CLEAR_PHONE -> {
                WidgetDraftStore(context).update { WidgetDraftReducer.clearPhone(it) }
                refreshAll(context)
                return
            }
            ACTION_SELECT_PHONE -> {
                WidgetDraftStore(context).update { WidgetDraftReducer.selectField(it, WidgetField.PHONE) }
                refreshAll(context)
                return
            }
            ACTION_SELECT_AMOUNT -> {
                WidgetDraftStore(context).update { WidgetDraftReducer.selectField(it, WidgetField.AMOUNT) }
                refreshAll(context)
                return
            }
            ACTION_QUICK_AMOUNT -> {
                val amount = intent.getStringExtra(EXTRA_AMOUNT).orEmpty()
                if (amount.isNotEmpty()) {
                    WidgetDraftStore(context).update { WidgetDraftReducer.setQuickAmount(it, amount) }
                    refreshAll(context)
                }
                return
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                runCatching { UpdateManager.onPackageReplaced(context) }
                refreshAll(context)
                return
            }
        }
        super.onReceive(context, intent)
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray?, newWidgetIds: IntArray?) {
        super.onRestored(context, oldWidgetIds, newWidgetIds)
        refreshAll(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        runCatching {
            val draft = WidgetDraftStore(context).load()
            for (widgetId in appWidgetIds) {
                updateSingleWidget(context, appWidgetManager, widgetId, draft)
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        runCatching {
            val draft = WidgetDraftStore(context).load()
            updateSingleWidget(context, appWidgetManager, appWidgetId, draft)
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetDraftStore(context).clear()
    }

    companion object {
        private const val ACTION_DIGIT = "com.cashquick.ussd.widget.ACTION_DIGIT"
        private const val ACTION_BACKSPACE = "com.cashquick.ussd.widget.ACTION_BACKSPACE"
        private const val ACTION_CLEAR_PHONE = "com.cashquick.ussd.widget.ACTION_CLEAR_PHONE"
        private const val ACTION_SELECT_PHONE = "com.cashquick.ussd.widget.ACTION_SELECT_PHONE"
        private const val ACTION_SELECT_AMOUNT = "com.cashquick.ussd.widget.ACTION_SELECT_AMOUNT"
        private const val ACTION_QUICK_AMOUNT = "com.cashquick.ussd.widget.ACTION_QUICK_AMOUNT"
        private const val ACTION_OPEN_FROM_WIDGET = "com.cashquick.ussd.widget.ACTION_OPEN_FROM_WIDGET"

        private const val EXTRA_DIGIT = "extra_digit"
        private const val EXTRA_AMOUNT = "extra_amount"

        private const val REQ_SELECT_PHONE = 1001
        private const val REQ_SELECT_AMOUNT = 1002
        private const val REQ_CLEAR_PHONE = 1003
        private const val REQ_BACKSPACE = 1004
        private const val REQ_DIGIT_BASE = 1100
        private const val REQ_AMOUNT_BASE = 1300

        private const val REQ_PASTE = 2001
        private const val REQ_CONTACTS = 2002
        private const val REQ_BALANCE = 2003
        private const val REQ_DIAL = 2004
        private const val REQ_OPEN_APP = 2005
        private const val REQ_COPY = 2006
        private const val REQ_EDIT = 2007
        private const val REQ_FAVORITES = 2008

        private val QUICK_AMOUNTS = arrayOf("100", "200", "500", "1000")
        private val QUICK_SLOT_IDS = intArrayOf(
            R.id.widgetQuick1,
            R.id.widgetQuick2,
            R.id.widgetQuick3,
            R.id.widgetQuick4
        )
        private val KEY_DIGIT_PAIRS = arrayOf(
            R.id.widgetKey0 to '0',
            R.id.widgetKey1 to '1',
            R.id.widgetKey2 to '2',
            R.id.widgetKey3 to '3',
            R.id.widgetKey4 to '4',
            R.id.widgetKey5 to '5',
            R.id.widgetKey6 to '6',
            R.id.widgetKey7 to '7',
            R.id.widgetKey8 to '8',
            R.id.widgetKey9 to '9'
        )

        fun refreshAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, QuickTransferWidgetProvider::class.java)
                )
                if (ids.isEmpty()) return
                val draft = WidgetDraftStore(context).load()
                for (id in ids) {
                    updateSingleWidget(context, manager, id, draft)
                }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            draft: WidgetDraftState
        ) {
            val views = RemoteViews(context.packageName, R.layout.cash_widget_keypad)

            bindHeader(context, views, draft)
            bindDisplayBoxes(context, views, draft)
            bindContextStrip(context, views, draft)
            bindKeypad(context, views, draft)

            manager.updateAppWidget(widgetId, views)
        }

        private fun bindHeader(
            context: Context,
            views: RemoteViews,
            draft: WidgetDraftState
        ) {
            val phoneResult = EgyptianPhoneParser.parse(draft.phoneDigits)
            val ready = WidgetDraftReducer.isReadyToDial(draft)

            when {
                ready && phoneResult is PhoneParseResult.Valid -> {
                    val dotRes = if (phoneResult.carrier == EgyptianCarrier.VODAFONE) {
                        R.drawable.ic_widget_dot_ready
                    } else {
                        R.drawable.ic_widget_dot_other
                    }
                    views.setImageViewResource(R.id.widgetStatusDot, dotRes)
                    views.setTextViewText(
                        R.id.tvWidgetStatus,
                        context.getString(
                            R.string.widget_status_compact_format,
                            phoneResult.normalized.takeLast(4),
                            draft.amountDigits
                        )
                    )
                    setTextColorRes(context, views, R.id.tvWidgetStatus, R.color.text_primary)
                    views.setImageViewResource(R.id.widgetBtnCopy, R.drawable.ic_widget_copy_ready)
                }
                phoneResult is PhoneParseResult.InvalidPrefix || phoneResult is PhoneParseResult.InvalidLength -> {
                    views.setImageViewResource(R.id.widgetStatusDot, R.drawable.ic_widget_dot_ready)
                    views.setTextViewText(R.id.tvWidgetStatus, context.getString(R.string.widget_status_invalid))
                    setTextColorRes(context, views, R.id.tvWidgetStatus, R.color.error_text)
                    views.setImageViewResource(R.id.widgetBtnCopy, R.drawable.ic_widget_copy_idle)
                }
                draft.phoneDigits.isNotEmpty() -> {
                    val dotRes = if (phoneResult is PhoneParseResult.Valid && phoneResult.carrier != EgyptianCarrier.VODAFONE) {
                        R.drawable.ic_widget_dot_other
                    } else {
                        R.drawable.ic_widget_dot_idle
                    }
                    views.setImageViewResource(R.id.widgetStatusDot, dotRes)
                    views.setTextViewText(
                        R.id.tvWidgetStatus,
                        context.getString(R.string.phone_counter_format, draft.phoneDigits.length)
                    )
                    setTextColorRes(context, views, R.id.tvWidgetStatus, R.color.text_secondary)
                    views.setImageViewResource(R.id.widgetBtnCopy, R.drawable.ic_widget_copy_idle)
                }
                else -> {
                    views.setImageViewResource(R.id.widgetStatusDot, R.drawable.ic_widget_dot_idle)
                    views.setTextViewText(R.id.tvWidgetStatus, context.getString(R.string.widget_status_brand))
                    setTextColorRes(context, views, R.id.tvWidgetStatus, R.color.text_secondary)
                    views.setImageViewResource(R.id.widgetBtnCopy, R.drawable.ic_widget_copy_idle)
                }
            }

            views.setOnClickPendingIntent(
                R.id.widgetBtnCopy,
                widgetActionPendingIntent(context, REQ_COPY, WidgetActionActivity.ACTION_WIDGET_COPY)
            )
            views.setOnClickPendingIntent(
                R.id.widgetBtnBalance,
                widgetActionPendingIntent(context, REQ_BALANCE, WidgetActionActivity.ACTION_WIDGET_BALANCE)
            )

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_FROM_WIDGET
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (draft.phoneDigits.isNotEmpty()) {
                    putExtra(MainActivity.EXTRA_PREFILL_NUMBER, draft.phoneDigits)
                    if (draft.phoneLabel.isNotBlank()) {
                        putExtra(MainActivity.EXTRA_PREFILL_LABEL, draft.phoneLabel)
                    }
                }
                if (draft.amountDigits.isNotEmpty()) {
                    putExtra(MainActivity.EXTRA_PREFILL_AMOUNT, draft.amountDigits)
                }
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                REQ_OPEN_APP,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetBtnOpenApp, openAppPending)
        }

        private fun bindDisplayBoxes(
            context: Context,
            views: RemoteViews,
            draft: WidgetDraftState
        ) {
            val phoneActive = draft.activeField == WidgetField.PHONE
            views.setInt(
                R.id.widgetBoxPhone,
                "setBackgroundResource",
                if (phoneActive) R.drawable.bg_widget_field_active else R.drawable.bg_widget_field
            )
            views.setInt(
                R.id.widgetBoxAmount,
                "setBackgroundResource",
                if (!phoneActive) R.drawable.bg_widget_pill_active else R.drawable.bg_widget_pill
            )

            if (draft.phoneLabel.isNotBlank()) {
                views.setTextViewText(R.id.tvWidgetPhoneLabel, draft.phoneLabel)
                views.setViewVisibility(R.id.tvWidgetPhoneLabel, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.tvWidgetPhoneLabel, View.GONE)
            }

            if (draft.phoneDigits.isNotEmpty()) {
                views.setTextViewText(R.id.tvWidgetPhone, WidgetDraftReducer.formatPhoneDraft(draft.phoneDigits))
                setTextColorRes(context, views, R.id.tvWidgetPhone, R.color.text_primary)
                views.setViewVisibility(R.id.widgetBtnClearPhone, View.VISIBLE)
            } else {
                views.setTextViewText(R.id.tvWidgetPhone, context.getString(R.string.hint_phone))
                setTextColorRes(context, views, R.id.tvWidgetPhone, R.color.text_hint)
                views.setViewVisibility(R.id.widgetBtnClearPhone, View.GONE)
            }

            if (draft.amountDigits.isNotEmpty()) {
                views.setTextViewText(R.id.tvWidgetAmount, draft.amountDigits)
                setTextColorRes(context, views, R.id.tvWidgetAmount, R.color.text_primary)
            } else {
                views.setTextViewText(R.id.tvWidgetAmount, context.getString(R.string.hint_amount))
                setTextColorRes(context, views, R.id.tvWidgetAmount, R.color.text_hint)
            }

            views.setOnClickPendingIntent(
                R.id.widgetBoxPhone,
                broadcastPendingIntent(context, REQ_SELECT_PHONE, ACTION_SELECT_PHONE)
            )
            views.setOnClickPendingIntent(
                R.id.widgetBoxAmount,
                broadcastPendingIntent(context, REQ_SELECT_AMOUNT, ACTION_SELECT_AMOUNT)
            )
            views.setOnClickPendingIntent(
                R.id.widgetBtnEditPhone,
                widgetActionPendingIntent(context, REQ_EDIT, WidgetActionActivity.ACTION_WIDGET_EDIT)
            )
            views.setOnClickPendingIntent(
                R.id.widgetBtnClearPhone,
                broadcastPendingIntent(context, REQ_CLEAR_PHONE, ACTION_CLEAR_PHONE)
            )
        }

        private fun bindContextStrip(
            context: Context,
            views: RemoteViews,
            draft: WidgetDraftState
        ) {
            if (draft.activeField == WidgetField.PHONE) {
                views.setViewVisibility(R.id.widgetBtnPaste, View.VISIBLE)
                views.setViewVisibility(R.id.widgetBtnContacts, View.VISIBLE)
                views.setViewVisibility(R.id.widgetBtnFavorites, View.VISIBLE)
                for (slotId in QUICK_SLOT_IDS) {
                    views.setViewVisibility(slotId, View.GONE)
                }

                views.setOnClickPendingIntent(
                    R.id.widgetBtnPaste,
                    widgetActionPendingIntent(context, REQ_PASTE, WidgetActionActivity.ACTION_WIDGET_PASTE)
                )
                views.setOnClickPendingIntent(
                    R.id.widgetBtnContacts,
                    widgetActionPendingIntent(context, REQ_CONTACTS, WidgetActionActivity.ACTION_WIDGET_PICK_CONTACT)
                )
                views.setOnClickPendingIntent(
                    R.id.widgetBtnFavorites,
                    widgetActionPendingIntent(context, REQ_FAVORITES, WidgetActionActivity.ACTION_WIDGET_FAVORITES)
                )
            } else {
                views.setViewVisibility(R.id.widgetBtnPaste, View.GONE)
                views.setViewVisibility(R.id.widgetBtnContacts, View.GONE)
                views.setViewVisibility(R.id.widgetBtnFavorites, View.GONE)

                for (index in QUICK_SLOT_IDS.indices) {
                    val slotId = QUICK_SLOT_IDS[index]
                    val amount = QUICK_AMOUNTS[index]
                    val selected = draft.amountDigits == amount
                    views.setViewVisibility(slotId, View.VISIBLE)
                    views.setTextViewText(slotId, amount)
                    views.setInt(
                        slotId,
                        "setBackgroundResource",
                        if (selected) R.drawable.bg_widget_chip_selected else R.drawable.bg_widget_chip
                    )
                    setTextColorRes(
                        context,
                        views,
                        slotId,
                        if (selected) R.color.brand_red_accent else R.color.text_primary
                    )
                    val amountIntent = Intent(context, QuickTransferWidgetProvider::class.java).apply {
                        action = ACTION_QUICK_AMOUNT
                        putExtra(EXTRA_AMOUNT, amount)
                    }
                    val pending = PendingIntent.getBroadcast(
                        context,
                        REQ_AMOUNT_BASE + index,
                        amountIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(slotId, pending)
                }
            }
        }

        private fun bindKeypad(
            context: Context,
            views: RemoteViews,
            draft: WidgetDraftState
        ) {
            for ((viewId, digit) in KEY_DIGIT_PAIRS) {
                val digitIntent = Intent(context, QuickTransferWidgetProvider::class.java).apply {
                    action = ACTION_DIGIT
                    putExtra(EXTRA_DIGIT, digit)
                }
                val pending = PendingIntent.getBroadcast(
                    context,
                    REQ_DIGIT_BASE + (digit - '0'),
                    digitIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(viewId, pending)
            }

            views.setOnClickPendingIntent(
                R.id.widgetKeyBackspace,
                broadcastPendingIntent(context, REQ_BACKSPACE, ACTION_BACKSPACE)
            )

            val ready = WidgetDraftReducer.isReadyToDial(draft)
            views.setInt(
                R.id.widgetKeyDial,
                "setBackgroundResource",
                if (ready) R.drawable.bg_widget_dial_ready else R.drawable.bg_widget_dial_idle
            )
            views.setImageViewResource(
                R.id.widgetKeyDial,
                if (ready) R.drawable.ic_widget_dial else R.drawable.ic_widget_dial_idle
            )
            views.setOnClickPendingIntent(
                R.id.widgetKeyDial,
                widgetActionPendingIntent(context, REQ_DIAL, WidgetActionActivity.ACTION_WIDGET_DIAL)
            )
        }

        private fun broadcastPendingIntent(
            context: Context,
            requestCode: Int,
            actionName: String
        ): PendingIntent {
            val intent = Intent(context, QuickTransferWidgetProvider::class.java).apply {
                action = actionName
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun widgetActionPendingIntent(
            context: Context,
            requestCode: Int,
            actionName: String
        ): PendingIntent {
            val intent = Intent(context, WidgetActionActivity::class.java).apply {
                action = actionName
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun setTextColorRes(
            context: Context,
            views: RemoteViews,
            viewId: Int,
            @ColorRes colorRes: Int
        ) {
            views.setTextColor(viewId, ContextCompat.getColor(context, colorRes))
        }
    }
}
