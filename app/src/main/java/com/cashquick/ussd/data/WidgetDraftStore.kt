package com.cashquick.ussd.data

import android.content.Context
import com.cashquick.ussd.domain.WidgetDraftReducer
import com.cashquick.ussd.domain.WidgetDraftState

class WidgetDraftStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): WidgetDraftState = WidgetDraftReducer.fromJson(prefs.getString(KEY_DRAFT, null))

    fun save(state: WidgetDraftState): WidgetDraftState {
        prefs.edit().putString(KEY_DRAFT, WidgetDraftReducer.toJson(state)).apply()
        return state
    }

    fun update(transform: (WidgetDraftState) -> WidgetDraftState): WidgetDraftState {
        val next = transform(load())
        return save(next)
    }

    fun clear(): WidgetDraftState = save(WidgetDraftReducer.clearAll())

    companion object {
        private const val PREFS_NAME = "cash_quick_widget_draft"
        private const val KEY_DRAFT = "widget_draft_v1"
    }
}
