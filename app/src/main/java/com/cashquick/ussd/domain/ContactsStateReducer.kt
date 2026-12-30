package com.cashquick.ussd.domain

import org.json.JSONArray
import org.json.JSONObject

object ContactsStateReducer {

    const val MAX_FAVORITES = 20
    const val MAX_RECENTS = 10

    fun recordTransfer(
        state: ContactsState,
        rawNumber: String,
        label: String,
        amount: String,
        nowMs: Long
    ): ContactsState {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        if (number.length != 11) return state

        val resolvedLabel = label.trim().ifEmpty { findLabel(state, number) }
        val entry = SavedContact(
            number = number,
            label = resolvedLabel,
            lastAmount = amount.trim().ifEmpty { null },
            lastUsedAt = nowMs
        )
        val updatedRecents = (listOf(entry) + state.recents.filterNot { it.number == number })
            .take(MAX_RECENTS)

        val updatedFavorites = if (resolvedLabel.isNotEmpty()) {
            state.favorites.map { fav ->
                if (fav.number == number && fav.label.isEmpty()) fav.copy(label = resolvedLabel) else fav
            }
        } else {
            state.favorites
        }

        return state.copy(favorites = updatedFavorites, recents = updatedRecents)
    }

    fun saveFavorite(
        state: ContactsState,
        rawNumber: String,
        label: String
    ): FavoriteActionResult {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        if (number.length != 11) return FavoriteActionResult.Updated(state, isNowFavorite = false)

        val cleanLabel = label.trim()
        val existingIndex = state.favorites.indexOfFirst { it.number == number }
        val updatedFavorites = if (existingIndex >= 0) {
            state.favorites.toMutableList().apply {
                this[existingIndex] = this[existingIndex].copy(label = cleanLabel)
            }
        } else {
            if (state.favorites.size >= MAX_FAVORITES) {
                return FavoriteActionResult.LimitReached
            }
            state.favorites + SavedContact(number = number, label = cleanLabel)
        }

        val updatedRecents = if (cleanLabel.isNotEmpty()) {
            state.recents.map { rec ->
                if (rec.number == number) rec.copy(label = cleanLabel) else rec
            }
        } else {
            state.recents
        }

        return FavoriteActionResult.Updated(
            state = state.copy(favorites = updatedFavorites, recents = updatedRecents),
            isNowFavorite = true
        )
    }

    fun removeFavorite(state: ContactsState, rawNumber: String): ContactsState {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        return state.copy(favorites = state.favorites.filterNot { it.number == number })
    }

    fun removeRecent(state: ContactsState, rawNumber: String): ContactsState {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        return state.copy(recents = state.recents.filterNot { it.number == number })
    }

    fun clearRecents(state: ContactsState): ContactsState = state.copy(recents = emptyList())

    fun isFavorite(state: ContactsState, rawNumber: String): Boolean {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        return state.favorites.any { it.number == number }
    }

    fun findLabel(state: ContactsState, rawNumber: String): String {
        val number = EgyptianPhoneParser.normalizeDirect(rawNumber)
        val favLabel = state.favorites.firstOrNull { it.number == number }?.label.orEmpty()
        if (favLabel.isNotEmpty()) return favLabel
        return state.recents.firstOrNull { it.number == number }?.label.orEmpty()
    }

    fun toJson(state: ContactsState): String {
        val root = JSONObject()
        root.put("favorites", encodeList(state.favorites))
        root.put("recents", encodeList(state.recents))
        return root.toString()
    }

    fun fromJson(json: String?): ContactsState {
        if (json.isNullOrBlank()) return ContactsState()
        return try {
            val root = JSONObject(json)
            ContactsState(
                favorites = decodeList(root.optJSONArray("favorites")).take(MAX_FAVORITES),
                recents = decodeList(root.optJSONArray("recents")).take(MAX_RECENTS)
            )
        } catch (_: Exception) {
            ContactsState()
        }
    }

    private fun encodeList(items: List<SavedContact>): JSONArray {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject()
            obj.put("number", item.number)
            if (item.label.isNotEmpty()) obj.put("label", item.label)
            if (item.lastAmount != null) obj.put("lastAmount", item.lastAmount)
            if (item.lastUsedAt != 0L) obj.put("lastUsedAt", item.lastUsedAt)
            arr.put(obj)
        }
        return arr
    }

    private fun decodeList(arr: JSONArray?): List<SavedContact> {
        if (arr == null) return emptyList()
        val list = ArrayList<SavedContact>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val number = obj.optString("number", "").trim()
            if (number.length != 11) continue
            val label = if (obj.isNull("label")) "" else obj.optString("label", "")
            val lastAmount = if (obj.isNull("lastAmount")) null else obj.optString("lastAmount", "").ifBlank { null }
            val lastUsedAt = obj.optLong("lastUsedAt", 0L)
            list.add(SavedContact(number, label, lastAmount, lastUsedAt))
        }
        return list
    }
}
