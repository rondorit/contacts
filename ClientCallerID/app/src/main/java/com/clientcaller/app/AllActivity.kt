package com.clientcaller.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * "All the system" - every screen the user may open, in five groups that fold, instead of one long list
 * (Kotlin + Jetpack Compose). On top: a search line (the same index as the general search) and "my favourites"
 * (a long press on a screen adds / removes it). Only what the plan and the permissions allow is shown.
 */
/** A group of screens: id, title, what is inside, color, the screens' keys. */
private class ScreenGroup(val id: String, val title: String, val sub: String, val color: Long, val keys: List<String>)

class AllActivity : ComponentActivity() {

    companion object {
        const val KEY_FAVS = "all_favs"
        private const val MAIN = "x_main"
        private const val HOME_OLD = "x_home"
        private const val GUIDE = "x_guide"

        private val GROUPS = listOf(
            ScreenGroup("work", "\u05D4\u05E2\u05D1\u05D5\u05D3\u05D4 \u05E9\u05DC\u05D9", "\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA, \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA, \u05D9\u05D5\u05DE\u05DF, \u05DE\u05E1\u05DC\u05D5\u05DC", 0xFF3FDCA8, listOf("tickets", "tasks", "rem", "meet", "route", "routemap", "mylist", "day", "lists", "timer")),
            ScreenGroup("cust", "\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D5\u05DB\u05E1\u05E3", "\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA, \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8, \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD", 0xFF58A6FF, listOf(MAIN, "quotes", "projects")),
            ScreenGroup("plan", "\u05EA\u05DB\u05E0\u05D5\u05DF \u05D5\u05E9\u05E8\u05D8\u05D5\u05D8", "\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA, \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD, \u05EA\u05E8\u05E9\u05D9\u05DE\u05D9\u05DD", 0xFFFFC46B, listOf("plan", "ar", "alu", "flow")),
            ScreenGroup("team", "\u05E6\u05D5\u05D5\u05EA", "\u05D8\u05DB\u05E0\u05D0\u05D9\u05DD, \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA, \u05D4\u05D1\u05D5\u05D8", 0xFFB392F0, listOf("team", "attend", "m_office", "bots", "pkg")),
            ScreenGroup("sys", "\u05E0\u05D9\u05D8\u05D5\u05E8 \u05D5\u05DE\u05E2\u05E8\u05DB\u05EA", "\u05E0\u05D9\u05D8\u05D5\u05E8, \u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD, \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA", 0xFF9AAAA8, listOf("monitor", "mon_scan", "mon_net", "mon_map", "vault", "m_system", "dash", "hub", HOME_OLD, GUIDE, "qa", "play"))
        )
        private val OWN = mapOf(MAIN to "\uD83D\uDC65 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D5\u05E0\u05D9\u05D4\u05D5\u05DC \u05DE\u05DC\u05D0", HOME_OLD to "\uD83C\uDFE0 \u05DE\u05E1\u05DA \u05D4\u05D1\u05D9\u05EA \u05D4\u05E7\u05D5\u05D3\u05DD", GUIDE to "\uD83D\uDCD6 \u05DE\u05D3\u05E8\u05D9\u05DA \u05DC\u05DE\u05E9\u05EA\u05DE\u05E9")
    }

    private val canvas = Color(Theme.CANVAS)
    private val raised = Color(Theme.SURFACE_RAISED)
    private val card = Color(Theme.SURFACE)
    private val hair = Color(Theme.HAIRLINE)
    private val mint = Color(Theme.MINT)
    private val mintBox = Color(Theme.MINT_CONTAINER)
    private val text1 = Color(Theme.TEXT_PRIMARY)
    private val text2 = Color(Theme.TEXT_SECONDARY)

    private var refresh by mutableIntStateOf(0)
    private var query by mutableStateOf("")
    private var openGroup by mutableStateOf("work")

    private val prefs get() = CallLogger.prefs(this)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.applyWindow(this)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (T.rtl()) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Surface(Modifier.fillMaxSize(), color = canvas) { Screen() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh++
    }

    // ------------------------------------------------------------------ data

    private fun label(k: String): String = T.t(OWN[k] ?: Screens.ALL.firstOrNull { it.first == k }?.second ?: k)

    private fun allowed(k: String): Boolean = OWN.containsKey(k) || Screens.allowed(this, k)

    private fun open(k: String) {
        when (k) {
            MAIN -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            HOME_OLD -> startActivity(Intent(this, HomeActivity::class.java))
            GUIDE -> startActivity(Intent(this, GuideActivity::class.java))
            else -> Screens.open(this, k)
        }
    }

    private fun favs(): List<String> {
        val s = prefs.getString(KEY_FAVS, null) ?: "tickets,route,quotes,plan"
        return s.split(",").filter { it.isNotEmpty() && allowed(it) }
    }

    private fun toggleFav(k: String) {
        val cur = favs().toMutableList()
        val added = !cur.remove(k)
        if (added) { if (cur.size >= 8) { Toast.makeText(this, T.t("\u05E2\u05D3 8 \u05DE\u05D5\u05E2\u05D3\u05E4\u05D9\u05DD \u2013 \u05D4\u05E1\u05E8 \u05D0\u05D7\u05D3 \u05D1\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4"), Toast.LENGTH_LONG).show(); return }; cur.add(k) }
        prefs.edit().putString(KEY_FAVS, cur.joinToString(",")).apply()
        Toast.makeText(this, (if (added) "\u2B50 " + T.t("\u05E0\u05D5\u05E1\u05E3 \u05DC\u05DE\u05D5\u05E2\u05D3\u05E4\u05D9\u05DD: ") else T.t("\u05D4\u05D5\u05E1\u05E8 \u05DE\u05D4\u05DE\u05D5\u05E2\u05D3\u05E4\u05D9\u05DD: ")) + label(k), Toast.LENGTH_SHORT).show()
        refresh++
    }

    // ------------------------------------------------------------------ the screen

    @Composable
    private fun Screen() {
        val r = refresh
        val fav = remember(r) { favs() }
        val simple = remember(r) { prefs.getBoolean(MyDayActivity.KEY_SIMPLE, false) }
        val q = query.trim()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(T.t("\u05DB\u05DC \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA"), color = text1, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(T.t("\u05D7\u05D6\u05E8\u05D4"), color = mint, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { finish() }.padding(12.dp))
            }
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                textStyle = TextStyle(color = text1, fontSize = 17.sp), cursorBrush = SolidColor(mint),
                modifier = Modifier.fillMaxWidth().background(card, RoundedCornerShape(14.dp)).border(1.dp, hair, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 14.dp),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) Text("\uD83D\uDD0E  " + T.t("\u05D7\u05E4\u05E9 \u05DE\u05E1\u05DA \u05D0\u05D5 \u05E4\u05E2\u05D5\u05DC\u05D4: \u05D4\u05E6\u05E2\u05EA \u05DE\u05D7\u05D9\u05E8, \u05E0\u05D9\u05D8\u05D5\u05E8\u2026"), color = text2, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                }
            )
            Spacer(Modifier.height(12.dp))

            if (q.isNotEmpty()) {
                val found = remember(q, r) { runCatching { Screens.find(q, 14) }.getOrDefault(emptyList()) }
                if (found.isEmpty()) Text(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DE\u05E1\u05DA \u05D1\u05E9\u05DD \u05D4\u05D6\u05D4"), color = text2, fontSize = 15.sp, modifier = Modifier.padding(8.dp))
                for (f in found) {
                    Entry(f[1], Modifier.fillMaxWidth(), { Screens.open(this@AllActivity, f[0]) }, { toggleFav(f[0]) })
                    Spacer(Modifier.height(8.dp))
                }
            } else {
                Text(T.t("\u05D4\u05DE\u05D5\u05E2\u05D3\u05E4\u05D9\u05DD \u05E9\u05DC\u05D9"), color = text2, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                if (fav.isEmpty()) Text(T.t("\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u05E2\u05DC \u05DE\u05E1\u05DA \u05DE\u05D5\u05E1\u05D9\u05E4\u05D4 \u05D0\u05D5\u05EA\u05D5 \u05DC\u05DB\u05D0\u05DF"), color = text2, fontSize = 14.sp)
                Pairs(fav, true)
                Spacer(Modifier.height(8.dp))
                for (g in GROUPS) {
                    val keys = g.keys.filter { allowed(it) }
                    if (keys.isNotEmpty()) {
                        GroupCard(g, keys)
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).background(card, RoundedCornerShape(14.dp)).border(1.dp, hair, RoundedCornerShape(14.dp))
                        .clickable { prefs.edit().putBoolean(MyDayActivity.KEY_SIMPLE, !simple).apply(); refresh++ }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(T.t("\u05DE\u05E6\u05D1 \u05E4\u05E9\u05D5\u05D8 \u2013 \u05E9\u05DC\u05D5\u05E9\u05D4 \u05DB\u05E4\u05EA\u05D5\u05E8\u05D9\u05DD"), color = text1, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(T.t("\u05DE\u05E1\u05DA '\u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9' \u05DE\u05E6\u05D9\u05D2 \u05E8\u05E7: \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4, \u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9, \u05D7\u05D9\u05E4\u05D5\u05E9"), color = text2, fontSize = 13.sp)
                    }
                    Text(if (simple) T.t("\u05E4\u05D5\u05E2\u05DC") else T.t("\u05DB\u05D1\u05D5\u05D9"), color = if (simple) mint else text2, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Entry("\uD83C\uDFE0 " + T.t("\u05DE\u05E1\u05DA \u05D4\u05E4\u05EA\u05D9\u05D7\u05D4 \u05E9\u05DC \u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4") + ": " + DashActivity.startName(this@AllActivity), Modifier.fillMaxWidth(),
                    { DashActivity.chooseStart(this@AllActivity) { refresh++ } }, null)
                Spacer(Modifier.height(10.dp))
                Text(T.t("\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u05E2\u05DC \u05DE\u05E1\u05DA \u05DE\u05D5\u05E1\u05D9\u05E4\u05D4 \u05D0\u05D5\u05EA\u05D5 \u05DC\u05DE\u05D5\u05E2\u05D3\u05E4\u05D9\u05DD \u05D0\u05D5 \u05DE\u05E1\u05D9\u05E8\u05D4 \u05D0\u05D5\u05EA\u05D5"), color = text2, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(18.dp))
        }
    }

    @Composable
    private fun GroupCard(g: ScreenGroup, keys: List<String>) {
        val on = openGroup == g.id
        Column(Modifier.fillMaxWidth().background(card, RoundedCornerShape(16.dp)).border(1.dp, hair, RoundedCornerShape(16.dp))) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { openGroup = if (on) "" else g.id }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(8.dp).height(36.dp).background(Color(g.color), RoundedCornerShape(4.dp)))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(T.t(g.title), color = text1, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(T.t(g.sub), color = text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(keys.size.toString() + "  " + if (on) "\u2212" else "+", color = text2, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            if (on) Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)) { Pairs(keys, false) }
        }
    }

    /** The entries two in a row. */
    @Composable
    private fun Pairs(keys: List<String>, fav: Boolean) {
        for (i in keys.indices step 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Cell(keys[i], fav)
                if (i + 1 < keys.size) Cell(keys[i + 1], fav) else Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    @Composable
    private fun RowScope.Cell(k: String, fav: Boolean) {
        Entry(label(k), Modifier.weight(1f), { open(k) }, { toggleFav(k) }, fav)
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Entry(label: String, m: Modifier, tap: () -> Unit, hold: (() -> Unit)?, fav: Boolean = false) {
        Box(
            m.heightIn(min = 54.dp).background(if (fav) mintBox else raised, RoundedCornerShape(12.dp)).border(1.dp, if (fav) mint.copy(alpha = 0.4f) else hair, RoundedCornerShape(12.dp))
                .combinedClickable(onClick = tap, onLongClick = hold).padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) { Text(label, color = text1, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}
