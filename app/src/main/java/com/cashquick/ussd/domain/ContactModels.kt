package com.cashquick.ussd.domain

data class SavedContact(
    val number: String,
    val label: String = "",
    val lastAmount: String? = null,
    val lastUsedAt: Long = 0L
)

data class ContactsState(
    val favorites: List<SavedContact> = emptyList(),
    val recents: List<SavedContact> = emptyList()
)

sealed class FavoriteActionResult {
    data class Updated(val state: ContactsState, val isNowFavorite: Boolean) : FavoriteActionResult()
    data object LimitReached : FavoriteActionResult()
}
