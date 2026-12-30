package com.cashquick.ussd.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsStateReducerTest {

    @Test
    fun recordsTransferDeduplicatingAcrossFormatsAndOrderingNewestFirst() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "+20 10 60575945", "أحمد", "100", 1000L)
        state = ContactsStateReducer.recordTransfer(state, "01112345678", "", "200", 2000L)
        state = ContactsStateReducer.recordTransfer(state, "01060575945", "", "500", 3000L)

        assertEquals(2, state.recents.size)
        assertEquals("01060575945", state.recents[0].number)
        assertEquals("أحمد", state.recents[0].label)
        assertEquals("500", state.recents[0].lastAmount)
        assertEquals("01112345678", state.recents[1].number)
    }

    @Test
    fun capsRecentsAtTenEntries() {
        var state = ContactsState()
        for (i in 1..15) {
            val number = "010000000" + i.toString().padStart(2, '0')
            state = ContactsStateReducer.recordTransfer(state, number, "شخص $i", "${i * 10}", i.toLong())
        }
        assertEquals(ContactsStateReducer.MAX_RECENTS, state.recents.size)
        assertEquals("01000000015", state.recents.first().number)
        assertEquals("01000000006", state.recents.last().number)
    }

    @Test
    fun preservesFavoritesInsertionOrderForStableWidgetSlotsAndEnforcesMaxTwenty() {
        var state = ContactsState()
        for (i in 1..20) {
            val number = "010100000" + i.toString().padStart(2, '0')
            val res = ContactsStateReducer.saveFavorite(state, number, "اسم $i")
            assertTrue(res is FavoriteActionResult.Updated)
            state = (res as FavoriteActionResult.Updated).state
        }

        assertEquals(20, state.favorites.size)
        assertEquals("01010000001", state.favorites.first().number)
        assertEquals("01010000020", state.favorites.last().number)

        val overflow = ContactsStateReducer.saveFavorite(state, "01099999999", "إضافي")
        assertEquals(FavoriteActionResult.LimitReached, overflow)

        val renamed = ContactsStateReducer.saveFavorite(state, "01010000001", "تعديل")
        assertTrue(renamed is FavoriteActionResult.Updated)
        assertEquals("تعديل", (renamed as FavoriteActionResult.Updated).state.favorites.first().label)
    }

    @Test
    fun removingFavoriteKeepsRecentIntact() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "01060575945", "أحمد", "150", 100L)
        state = (ContactsStateReducer.saveFavorite(state, "01060575945", "أحمد") as FavoriteActionResult.Updated).state
        assertTrue(ContactsStateReducer.isFavorite(state, "+20 10 60575945"))

        state = ContactsStateReducer.removeFavorite(state, "01060575945")
        assertFalse(ContactsStateReducer.isFavorite(state, "01060575945"))
        assertEquals(1, state.recents.size)
    }

    @Test
    fun jsonRoundTripAndMalformedJsonRecovery() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "01060575945", "الإيجار", "1000", 555L)
        state = (ContactsStateReducer.saveFavorite(state, "01060575945", "الإيجار") as FavoriteActionResult.Updated).state
        state = (ContactsStateReducer.saveFavorite(state, "01512345678", "") as FavoriteActionResult.Updated).state

        val json = ContactsStateReducer.toJson(state)
        val restored = ContactsStateReducer.fromJson(json)
        assertEquals(state, restored)

        assertEquals(ContactsState(), ContactsStateReducer.fromJson(null))
        assertEquals(ContactsState(), ContactsStateReducer.fromJson("{broken json"))
    }

    @Test
    fun clearRecentsAndFindLabelAndInvalidNumbers() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "0101234", "ناقص", "50", 10L)
        assertTrue(state.recents.isEmpty())

        val invalidFav = ContactsStateReducer.saveFavorite(state, "010123", "ناقص")
        assertEquals(FavoriteActionResult.Updated(state, isNowFavorite = false), invalidFav)

        state = ContactsStateReducer.recordTransfer(state, "01060575945", "من السجل", "100", 100L)
        assertEquals("من السجل", ContactsStateReducer.findLabel(state, "+20 10 60575945"))

        state = (ContactsStateReducer.saveFavorite(state, "01060575945", "من المفضلة") as FavoriteActionResult.Updated).state
        assertEquals("من المفضلة", ContactsStateReducer.findLabel(state, "01060575945"))

        state = ContactsStateReducer.clearRecents(state)
        assertTrue(state.recents.isEmpty())
        assertEquals(1, state.favorites.size)
        assertEquals("من المفضلة", ContactsStateReducer.findLabel(state, "01060575945"))
    }

    @Test
    fun recordTransferBackfillsUnlabeledFavoriteWithoutOverwritingExistingLabel() {
        var prev = ContactsState()
        prev = (ContactsStateReducer.saveFavorite(prev, "01060575945", "") as FavoriteActionResult.Updated).state
        prev = (ContactsStateReducer.saveFavorite(prev, "01112345678", "الاسم الأصلي") as FavoriteActionResult.Updated).state

        val afterBackfill = ContactsStateReducer.recordTransfer(prev, "+20 10 60575945", "أحمد", "250", 100L)
        assertTrue(afterBackfill.favorites != prev.favorites)
        assertEquals("أحمد", afterBackfill.favorites[0].label)

        val afterNoOverwrite = ContactsStateReducer.recordTransfer(afterBackfill, "01112345678", "اسم مختلف", "300", 200L)
        assertEquals(afterBackfill.favorites, afterNoOverwrite.favorites)
        assertEquals("الاسم الأصلي", afterNoOverwrite.favorites[1].label)
    }

    @Test
    fun removesSingleRecentAcrossFormatsWhilePreservingOthersAndFavorites() {
        var state = ContactsState()
        state = ContactsStateReducer.recordTransfer(state, "01060575945", "أحمد", "100", 1000L)
        state = ContactsStateReducer.recordTransfer(state, "01112345678", "منى", "200", 2000L)
        state = ContactsStateReducer.recordTransfer(state, "01223344556", "كريم", "300", 3000L)
        state = (ContactsStateReducer.saveFavorite(state, "01112345678", "منى") as FavoriteActionResult.Updated).state

        // Remove middle entry using +20 international format and spaces
        state = ContactsStateReducer.removeRecent(state, "+20 11 1234 5678")
        assertEquals(listOf("01223344556", "01060575945"), state.recents.map { it.number })
        // Favorites remain untouched
        assertTrue(ContactsStateReducer.isFavorite(state, "01112345678"))

        // Removing a non-existent number is a no-op
        val unchanged = ContactsStateReducer.removeRecent(state, "01599999999")
        assertEquals(state, unchanged)

        // Removing with Arabic-Indic digits works
        state = ContactsStateReducer.removeRecent(state, "٠١٢٢٣٣٤٤٥٥٦")
        assertEquals(listOf("01060575945"), state.recents.map { it.number })
    }
}
