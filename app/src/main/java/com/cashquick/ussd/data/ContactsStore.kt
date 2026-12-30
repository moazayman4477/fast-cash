package com.cashquick.ussd.data

import android.content.Context
import com.cashquick.ussd.domain.ContactsState
import com.cashquick.ussd.domain.ContactsStateReducer
import com.cashquick.ussd.domain.FavoriteActionResult

class ContactsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): ContactsState = ContactsStateReducer.fromJson(prefs.getString(KEY_STATE, null))

    fun recordTransfer(
        number: String,
        label: String,
        amount: String,
        nowMs: Long = System.currentTimeMillis()
    ): ContactsState {
        val next = ContactsStateReducer.recordTransfer(load(), number, label, amount, nowMs)
        persist(next)
        return next
    }

    fun saveFavorite(number: String, label: String): FavoriteActionResult {
        val result = ContactsStateReducer.saveFavorite(load(), number, label)
        if (result is FavoriteActionResult.Updated) {
            persist(result.state)
        }
        return result
    }

    fun removeFavorite(number: String): ContactsState {
        val next = ContactsStateReducer.removeFavorite(load(), number)
        persist(next)
        return next
    }

    fun removeRecent(number: String): ContactsState {
        val next = ContactsStateReducer.removeRecent(load(), number)
        persist(next)
        return next
    }

    fun clearRecents(): ContactsState {
        val next = ContactsStateReducer.clearRecents(load())
        persist(next)
        return next
    }

    private fun persist(state: ContactsState) {
        prefs.edit().putString(KEY_STATE, ContactsStateReducer.toJson(state)).apply()
    }

    companion object {
        private const val PREFS_NAME = "cash_quick_store"
        private const val KEY_STATE = "contacts_state_v1"
    }
}
