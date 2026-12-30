package com.clientcaller.app

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon

/**
 * The actions on the app icon: a long press on On IT's icon in the phone's home screen opens them
 * (new ticket, a ticket by voice, search, today's route, work mode). The launcher shows the first four or five.
 * Set again when the list here or the app's language changes (the labels are stored by the system).
 */
object Shortcuts {
    private const val VERSION = 2

    @JvmStatic
    fun apply(c: Context) {
        runCatching {
            val sm = c.getSystemService(ShortcutManager::class.java) ?: return
            val stamp = VERSION.toString() + "|" + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4")
            val p = CallLogger.prefs(c)
            if (p.getString("shortcuts_set", "") == stamp && sm.dynamicShortcuts.isNotEmpty()) return
            fun one(id: String, rank: Int, short: String, long: String, icon: Int, i: Intent): ShortcutInfo =
                ShortcutInfo.Builder(c, id).setShortLabel(T.t(short)).setLongLabel(T.t(long)).setRank(rank)
                    .setIcon(Icon.createWithResource(c, icon).setTint(Theme.MINT)).setIntent(i.setAction(Intent.ACTION_VIEW)).build()
            val all = listOf(
                one("new", 0, "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4", R.drawable.ic_t_add, Intent(c, QuickTicketActivity::class.java)),
                one("voice", 1, "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05D3\u05D9\u05D1\u05D5\u05E8", "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D1\u05D3\u05D9\u05D1\u05D5\u05E8", R.drawable.ic_t_mic, Intent(c, QuickTicketActivity::class.java).putExtra("voice", true)),
                one("search", 2, "\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E7\u05D5\u05D7", "\u05D7\u05D9\u05E4\u05D5\u05E9 \u05DC\u05E7\u05D5\u05D7, \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D0\u05D5 \u05DE\u05E1\u05DA", R.drawable.ic_t_search, Intent(c, SearchActivity::class.java)),
                one("route", 3, "\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD", "\u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD \u05D5\u05E0\u05D9\u05D5\u05D5\u05D8", R.drawable.ic_t_nav, Intent(c, RouteActivity::class.java)),
                one("work", 4, "\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4", "\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4 \u2013 \u05D9\u05D3 \u05D0\u05D7\u05EA", R.drawable.ic_t_today, Intent(c, WorkModeActivity::class.java))
            )
            sm.setDynamicShortcuts(all.take(sm.maxShortcutCountPerActivity.coerceAtLeast(1)))
            p.edit().putString("shortcuts_set", stamp).apply()
        }.onFailure { Err.log(it) }
    }
}
