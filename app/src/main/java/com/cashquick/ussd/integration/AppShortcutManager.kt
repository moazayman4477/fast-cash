package com.cashquick.ussd.integration

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.cashquick.ussd.R
import com.cashquick.ussd.domain.EgyptianPhoneParser
import com.cashquick.ussd.domain.SavedContact
import com.cashquick.ussd.ui.MainActivity

object AppShortcutManager {

    private const val MAX_DYNAMIC_FAVORITES = 3

    fun syncFavorites(context: Context, favorites: List<SavedContact>) {
        val shortcuts = favorites.take(MAX_DYNAMIC_FAVORITES).mapIndexed { index, fav ->
            val shortLabel = fav.label.ifBlank { EgyptianPhoneParser.formatForDisplay(fav.number) }
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(MainActivity.EXTRA_PREFILL_NUMBER, fav.number)
                putExtra(MainActivity.EXTRA_PREFILL_LABEL, fav.label)
            }
            ShortcutInfoCompat.Builder(context, "fav_${fav.number}")
                .setShortLabel(shortLabel)
                .setLongLabel(shortLabel)
                .setRank(index)
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher_round))
                .setIntent(launchIntent)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }
}
