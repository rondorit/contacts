package com.clientcaller.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.util.Calendar

/**
 * "My day" - the simple first screen for everyday work (Kotlin + Jetpack Compose).
 * One greeting, one search line, what is next on today's route, and today's list (tickets, tasks, reminders) with a tick
 * to close each. What is shown follows the role: a technician sees his own work; a manager also sees the team's ticket
 * counts; the owner also gets the system screens. Everything else is one tap away in "all the system" (AllActivity).
 * The "simple mode" shows three big buttons only. The older home screen (HomeActivity) is still there.
 */
class MyDayActivity : ComponentActivity() {

    companion object {
        const val KEY_SIMPLE = "today_simple"
    }

    private val canvas = Color(Theme.CANVAS)
    private val raised = Color(Theme.SURFACE_RAISED)
    private val card = Color(Theme.SURFACE)
    private val hair = Color(Theme.HAIRLINE)
    private val mint = Color(Theme.MINT)
    private val mintBox = Color(Theme.MINT_CONTAINER)
    private val onMint = Color(Theme.ON_MINT)
    private val text1 = Color(Theme.TEXT_PRIMARY)
    private val text2 = Color(Theme.TEXT_SECONDARY)
    private val danger = Color(Theme.DANGER)
    private val warn = Color(Theme.WARNING)

    /** Bumped on resume / after a change: the list and the counts are read again. */
    private var refresh by mutableIntStateOf(0)

    private val prefs get() = CallLogger.prefs(this)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.applyWindow(this)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides if (T.rtl()) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Surface(Modifier.fillMaxSize(), color = canvas) { Screen() }
            }
        }
        // first run after the setup link (not in a team yet): the code the setup page copied
        if (Cloud.org().isEmpty()) { val c = PkgSetupActivity.clip(this); if (c.isNotEmpty()) startActivity(Intent(this, PkgSetupActivity::class.java).putExtra("code", c)) }
    }

    // The owner / my role arrive from the cloud after the screen is drawn (a new device): redraw then.
    private val rolesListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "org_owner" || k == "cloud_role" || k == KEY_SIMPLE) runOnUiThread { refresh++ }
    }

    override fun onStart() {
        super.onStart()
        CallLogger.prefs(this).registerOnSharedPreferenceChangeListener(rolesListener)
    }

    override fun onStop() {
        CallLogger.prefs(this).unregisterOnSharedPreferenceChangeListener(rolesListener)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refresh++
        // today's meetings with a place join today's route by themselves, so the next one shows here without opening the route
        Thread { if (RouteDay.syncToday(this)) runOnUiThread { refresh++ } }.start()
        Attend.refresh(this) { refresh++ }
        Attend.schedule(this)
        Updater.auto(this)
        NotifCheck.auto(this)   // the phone's notifications: permission, channels, battery - fix when wrong
        Shortcuts.apply(this)   // the actions on the app icon (long press)
    }

    // ------------------------------------------------------------------ data

    /** "tech" - a technician in a team; "mgr" - a manager; "owner" - the owner, or anyone working alone (no team). */
    private fun role(): String {
        val team = Sync.on() && Cloud.user() != null
        return if (!team || Cloud.isOwner()) "owner" else if (Sync.admin()) "mgr" else "tech"
    }

    private class Stats(val open: Int, val late: Int, val none: Int, val waiting: Int)

    private fun stats(): Stats {
        var open = 0; var late = 0; var none = 0; var waiting = 0
        runCatching {
            for (t in TicketDb.get(this).all()) {
                if (!t.isOpen()) continue
                open++
                if (t.isOverdue()) late++
                if ("Waiting for client" == t.status) waiting++
                if (t.assignee == null || t.assignee.isEmpty()) none++
            }
        }
        return Stats(open, late, none, waiting)
    }

    /**
     * The first stop of today's route that still stands: not done, not skipped here today, and - when it came from a
     * ticket / task / reminder - that item is still open (the saved route keeps a stop whose item was closed or deleted since).
     */
    private fun nextStop(): JSONObject? = runCatching {
        val st = RouteDay.stops(RouteDay.load(this, RouteDay.dayStart(System.currentTimeMillis())))
        val open = MyList.open(this)
        val skip = skipped()
        (0 until st.length()).mapNotNull { st.optJSONObject(it) }.firstOrNull { !it.optBoolean("done") && !skip.contains(skipKey(it)) && live(it, open) }
    }.getOrNull()

    private fun live(x: JSONObject, open: Map<String, HubData.Item>): Boolean {
        val ref = x.optString("ref")
        return when (x.optString("kind")) {
            "ticket" -> open.containsKey(MyList.key(HubData.TICKET, ref))
            "task" -> open.containsKey(MyList.key(HubData.TASK, ref))
            "rem" -> open.containsKey(MyList.key(HubData.REM, ref)) || open.containsKey(MyList.key(HubData.LIST, ref))
            else -> true   // a meeting, a calendar event, a place added by hand
        }
    }

    // "Skip" on the next-stop card: kept for today only ("<day>\n<key>\n<key>...").
    private fun skipKey(x: JSONObject): String = x.optString("kind") + "|" + x.optString("ref") + "|" + x.optString("title")

    private fun skipped(): Set<String> {
        val p = (prefs.getString("myday_skip", "") ?: "").split("\n")
        return if (p.isNotEmpty() && p[0] == RouteDay.dayStart(System.currentTimeMillis()).toString()) p.drop(1).toSet() else emptySet()
    }

    private fun skipStop(x: JSONObject) {
        val all = skipped() + skipKey(x)
        prefs.edit().putString("myday_skip", RouteDay.dayStart(System.currentTimeMillis()).toString() + "\n" + all.joinToString("\n")).apply()
        refresh++
    }

    private fun go(c: Class<*>) = startActivity(Intent(this, c))
    private fun go(i: Intent) = startActivity(i)

    private fun openItem(it: HubData.Item) { runCatching { go(HubData.open(this, it.kind, it.id)) } }

    /** The tick: closes the item (a ticket is closed in its own screen: open sub-tasks, the summary to the client). */
    private fun doneItem(it: HubData.Item) {
        go(Intent(this, MyListGo::class.java).putExtra(MyListGo.EXTRA_ACT, MyListGo.DONE).putExtra(MyListGo.EXTRA_KIND, it.kind).putExtra(MyListGo.EXTRA_ID, it.id))
    }

    private fun setSimple(on: Boolean) { prefs.edit().putBoolean(KEY_SIMPLE, on).apply(); refresh++ }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val g = T.t(if (h < 5) "\u05DC\u05D9\u05DC\u05D4 \u05D8\u05D5\u05D1" else if (h < 12) "\u05D1\u05D5\u05E7\u05E8 \u05D8\u05D5\u05D1" else if (h < 17) "\u05E6\u05D4\u05E8\u05D9\u05D9\u05DD \u05D8\u05D5\u05D1\u05D9\u05DD" else if (h < 21) "\u05E2\u05E8\u05D1 \u05D8\u05D5\u05D1" else "\u05DC\u05D9\u05DC\u05D4 \u05D8\u05D5\u05D1")
        val n = (Cloud.user()?.displayName ?: "").trim().split(" ").firstOrNull() ?: ""
        return if (n.isEmpty()) g else "$g, $n"
    }

    private fun dateLine(): String {
        val k = Calendar.getInstance()
        val days = arrayOf("\u05E8\u05D0\u05E9\u05D5\u05DF", "\u05E9\u05E0\u05D9", "\u05E9\u05DC\u05D9\u05E9\u05D9", "\u05E8\u05D1\u05D9\u05E2\u05D9", "\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05E9\u05D9\u05E9\u05D9", "\u05E9\u05D1\u05EA")
        return T.t("\u05D9\u05D5\u05DD ") + T.t(days[k.get(Calendar.DAY_OF_WEEK) - 1]) + "  " + k.get(Calendar.DAY_OF_MONTH) + "/" + (k.get(Calendar.MONTH) + 1) + "/" + k.get(Calendar.YEAR)
    }

    // ------------------------------------------------------------------ the screen

    @Composable
    private fun Screen() {
        val r = refresh   // read: a change recomposes
        val simple = remember(r) { prefs.getBoolean(KEY_SIMPLE, false) }
        val items = remember(r) { runCatching { MyList.items(this).toList() }.getOrDefault(emptyList()) }
        if (simple) Simple(items) else Full(items, r)
    }

    @Composable
    private fun Full(items: List<HubData.Item>, r: Int) {
        val who = remember(r) { role() }
        val times = remember(r) { runCatching { MyList.routeTimes(this) }.getOrNull() }
        val next = remember(r) { nextStop() }
        val late = items.count { it.late }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                Spacer(Modifier.height(14.dp))
                Text(dateLine(), color = text2, fontSize = 14.sp)
                Text(greeting(), color = text1, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (items.isEmpty()) T.t("\u05D0\u05D9\u05DF \u05DB\u05E8\u05D2\u05E2 \u05D3\u05D1\u05E8\u05D9\u05DD \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD")
                    else items.size.toString() + " " + T.t("\u05D3\u05D1\u05E8\u05D9\u05DD \u05DC\u05D4\u05D9\u05D5\u05DD") + if (late > 0) " \u00B7 $late " + T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8") else "",
                    color = if (late > 0) danger else text2, fontSize = 15.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 50.dp).background(card, RoundedCornerShape(14.dp)).border(1.dp, hair, RoundedCornerShape(14.dp))
                        .clickable { go(SearchActivity::class.java) }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) { Text("\uD83D\uDD0E  " + T.t("\u05DE\u05D4 \u05D0\u05EA\u05D4 \u05E8\u05D5\u05E6\u05D4 \u05DC\u05E2\u05E9\u05D5\u05EA? \u05DC\u05E7\u05D5\u05D7, \u05E7\u05E8\u05D9\u05D0\u05D4, \u05DE\u05E1\u05DA\u2026"), color = text2, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }

                if (who != "tech") { Spacer(Modifier.height(10.dp)); StatsRow(who) }
                if (next != null) { Spacer(Modifier.height(10.dp)); NextUp(next) }

                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(T.t("\u05D4\u05D9\u05D5\u05DD"), color = text1, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(T.t("\u05E1\u05D3\u05E8 \u05D5\u05E2\u05E8\u05D9\u05DB\u05D4") + " \u203A", color = mint, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { go(MyListActivity::class.java) }.padding(vertical = 10.dp, horizontal = 4.dp))
                }
                if (items.isEmpty()) {
                    Text(T.t("\u05DE\u05D4 \u05E9\u05E0\u05E7\u05D1\u05E2 \u05DC\u05D4\u05D9\u05D5\u05DD, \u05D3\u05D7\u05D5\u05E3 \u05D0\u05D5 \u05D1\u05D0\u05D9\u05D7\u05D5\u05E8 \u05DE\u05D5\u05E4\u05D9\u05E2 \u05DB\u05D0\u05DF \u05DC\u05D1\u05D3. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D1\u05D3\u05D9\u05D1\u05D5\u05E8 \u05D1\u05DB\u05E4\u05EA\u05D5\u05E8 \u05D4\u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF."), color = text2, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().background(card, RoundedCornerShape(14.dp)).padding(16.dp))
                }
                for (it in items) {
                    ItemRow(it, times?.get(MyList.key(it.kind, it.id)) ?: "")
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(10.dp))
            }
            BottomBar()
        }
    }

    /** Managers: the team's open tickets at a glance. The owner also gets the system screens. */
    @Composable
    private fun StatsRow(who: String) {
        val s = remember(refresh) { stats() }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(s.open.toString(), T.t("\u05E4\u05EA\u05D5\u05D7\u05D5\u05EA"), text1) { go(TicketsActivity::class.java) }
            Stat(s.late.toString(), T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8"), if (s.late > 0) danger else text2) { go(TicketsActivity::class.java) }
            Stat(s.none.toString(), T.t("\u05D1\u05DC\u05D9 \u05D8\u05DB\u05E0\u05D0\u05D9"), if (s.none > 0) warn else text2) { go(TicketsActivity::class.java) }
            Stat(s.waiting.toString(), T.t("\u05DE\u05DE\u05EA\u05D9\u05E0\u05D5\u05EA \u05DC\u05DC\u05E7\u05D5\u05D7"), text2) { go(TicketsActivity::class.java) }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("\uD83C\uDFE2 " + T.t("\u05DE\u05E1\u05DA \u05DE\u05E0\u05D4\u05DC\u05D4")) { Screens.open(this@MyDayActivity, "m_office") }
            if (who == "owner") Chip("\u2699\uFE0F " + T.t("\u05E0\u05D9\u05D4\u05D5\u05DC \u05DE\u05E2\u05E8\u05DB\u05EA")) { Screens.open(this@MyDayActivity, "m_system") }
            if (who == "owner" && Screens.allowed(this@MyDayActivity, "monitor")) Chip("\uD83D\uDEF0\uFE0F " + T.t("\u05E0\u05D9\u05D8\u05D5\u05E8")) { Screens.open(this@MyDayActivity, "monitor") }
        }
    }

    @Composable
    private fun RowScope.Stat(n: String, label: String, color: Color, tap: () -> Unit) {
        Column(
            Modifier.weight(1f).heightIn(min = 72.dp).background(raised, RoundedCornerShape(16.dp)).border(1.dp, hair, RoundedCornerShape(16.dp))
                .clickable(onClick = tap).padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Text(n, color = color, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(label, color = text2, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2)
        }
    }

    @Composable
    private fun RowScope.Chip(label: String, tap: () -> Unit) {
        Box(
            Modifier.weight(1f).heightIn(min = 48.dp).background(card, RoundedCornerShape(14.dp)).border(1.dp, hair, RoundedCornerShape(14.dp)).clickable(onClick = tap).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) { Text(label, color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }

    /** The next stop of today's route: navigate, call, open. */
    @Composable
    private fun NextUp(x: JSONObject) {
        val title = x.optString("client").ifEmpty { x.optString("title") }
        val sub = if (x.optString("client").isEmpty()) x.optString("addr") else x.optString("title")
        val arr = x.optLong("arr")
        val addr = x.optString("addr")
        val phone = x.optString("phone")
        Column(Modifier.fillMaxWidth().background(mintBox, RoundedCornerShape(18.dp)).border(1.dp, mint.copy(alpha = 0.45f), RoundedCornerShape(18.dp)).padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(T.t("\u05D4\u05D1\u05D0 \u05D1\u05EA\u05D5\u05E8"), color = mint, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (arr > 0) Text(RouteDay.hm(arr), color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(T.t("\u05D3\u05DC\u05D2") + " \u2715", color = text2, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 10.dp).clickable { skipStop(x) }.padding(horizontal = 8.dp, vertical = 10.dp))
            }
            Text(title.ifEmpty { T.t("\u05EA\u05D7\u05E0\u05D4 \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC") }, color = text1, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = text2, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (addr.isNotEmpty()) Act(T.t("\u05E0\u05D5\u05D5\u05D8"), true) { Nav.choose(this@MyDayActivity, addr) }
                if (phone.isNotEmpty()) Act(T.t("\u05D4\u05EA\u05E7\u05E9\u05E8"), addr.isEmpty()) { runCatching { go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone))) } }
                Act(T.t("\u05E4\u05EA\u05D7"), addr.isEmpty() && phone.isEmpty()) {
                    val kind = when (x.optString("kind")) { "ticket" -> HubData.TICKET; "task" -> HubData.TASK; "rem" -> HubData.REM; "meet" -> HubData.MEET; else -> "" }
                    val ok = kind.isNotEmpty() && x.optString("ref").isNotEmpty() && runCatching { go(HubData.open(this@MyDayActivity, kind, x.optString("ref"))) }.isSuccess
                    if (!ok) go(RouteActivity::class.java)
                }
            }
        }
    }

    @Composable
    private fun RowScope.Act(label: String, main: Boolean, tap: () -> Unit) {
        Box(
            Modifier.weight(1f).heightIn(min = 50.dp).background(if (main) mint else Color.Transparent, RoundedCornerShape(12.dp))
                .border(1.dp, mint.copy(alpha = 0.45f), RoundedCornerShape(12.dp)).clickable(onClick = tap),
            contentAlignment = Alignment.Center
        ) { Text(label, color = if (main) onMint else text1, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
    }

    @Composable
    private fun ItemRow(it: HubData.Item, time: String) {
        val tag = if (it.late) T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8") else if (it.urgent) T.t("\u05D3\u05D7\u05D5\u05E3") else if (time.isNotEmpty()) time else T.t(when (it.kind) {
            HubData.TICKET -> "\u05E7\u05E8\u05D9\u05D0\u05D4"; HubData.TASK -> "\u05DE\u05E9\u05D9\u05DE\u05D4"; HubData.LIST -> "\u05E8\u05E9\u05D9\u05DE\u05D4"; else -> "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA" })
        val tagColor = if (it.late) danger else if (it.urgent) warn else text2
        Row(
            Modifier.fillMaxWidth().heightIn(min = 62.dp).background(raised, RoundedCornerShape(14.dp)).border(1.dp, hair, RoundedCornerShape(14.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(56.dp).clickable { doneItem(it) }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(28.dp).border(2.dp, text2, CircleShape))
            }
            Column(Modifier.weight(1f).clickable { openItem(it) }.padding(vertical = 8.dp)) {
                Text(it.title ?: "", color = text1, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sub = it.sub ?: ""
                if (sub.isNotEmpty()) Text(sub, color = text2, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(tag, color = tagColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp))
        }
    }

    /** Today / tickets / the microphone (say an item - it joins today's list) / search / all the system. */
    @Composable
    private fun BottomBar() {
        Row(Modifier.fillMaxWidth().background(card).padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            NavItem(T.t("\u05D4\u05D9\u05D5\u05DD"), true) { refresh++ }
            NavItem(T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), false) { Screens.open(this@MyDayActivity, "tickets") }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(Modifier.size(60.dp).background(mint, CircleShape).clickable { go(Intent(this@MyDayActivity, MyListActivity::class.java).putExtra(MyListActivity.EXTRA_VOICE, true)) },
                    contentAlignment = Alignment.Center) { Text("\uD83C\uDFA4", fontSize = 26.sp) }
            }
            NavItem(T.t("\u05D7\u05D9\u05E4\u05D5\u05E9"), false) { go(SearchActivity::class.java) }
            NavItem(T.t("\u05E2\u05D5\u05D3"), false) { go(AllActivity::class.java) }
        }
    }

    @Composable
    private fun RowScope.NavItem(label: String, on: Boolean, tap: () -> Unit) {
        Box(Modifier.weight(1f).heightIn(min = 52.dp).clickable(onClick = tap), contentAlignment = Alignment.Center) {
            Text(label, color = if (on) mint else text1, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        }
    }

    // ------------------------------------------------------------------ the simple mode: three big buttons

    @Composable
    private fun Simple(items: List<HubData.Item>) {
        val late = items.count { it.late }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(18.dp))
            Text(dateLine(), color = text2, fontSize = 14.sp)
            Text(T.t("\u05DE\u05D4 \u05E2\u05D5\u05E9\u05D9\u05DD \u05E2\u05DB\u05E9\u05D9\u05D5?"), color = text1, fontSize = 29.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Big("\u2795  " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"), T.t("\u05DC\u05E7\u05D5\u05D7, \u05EA\u05E7\u05DC\u05D4, \u05D5\u05D6\u05D4\u05D5"), 124.dp, true) { go(QuickTicketActivity::class.java) }
            Spacer(Modifier.height(12.dp))
            Big("\uD83D\uDDD2\uFE0F  " + T.t("\u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9"),
                (if (items.isEmpty()) T.t("\u05D0\u05D9\u05DF \u05D3\u05D1\u05E8\u05D9\u05DD \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4") else items.size.toString() + " " + T.t("\u05D3\u05D1\u05E8\u05D9\u05DD \u05DC\u05D4\u05D9\u05D5\u05DD")) + if (late > 0) " \u00B7 $late " + T.t("\u05D1\u05D0\u05D9\u05D7\u05D5\u05E8") else "",
                124.dp, false) { go(MyListActivity::class.java) }
            Spacer(Modifier.height(12.dp))
            Big("\uD83D\uDD0E  " + T.t("\u05DC\u05E7\u05D5\u05D7 / \u05D7\u05D9\u05E4\u05D5\u05E9"), T.t("\u05DC\u05E7\u05D5\u05D7, \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D0\u05D5 \u05DE\u05E1\u05DA \u2013 \u05D1\u05D4\u05E7\u05DC\u05D3\u05D4"), 124.dp, false) { go(SearchActivity::class.java) }
            Spacer(Modifier.height(12.dp))
            Big("\uD83C\uDFA4  " + T.t("\u05D0\u05DE\u05D5\u05E8 \u05DE\u05D4 \u05E6\u05E8\u05D9\u05DA"), T.t("\u05E0\u05D5\u05E1\u05E3 \u05DC\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05DC \u05D4\u05D9\u05D5\u05DD"), 76.dp, false) { go(Intent(this@MyDayActivity, MyListActivity::class.java).putExtra(MyListActivity.EXTRA_VOICE, true)) }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                Text(T.t("\u05DB\u05DC \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA"), color = mint, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).clickable { go(AllActivity::class.java) }.padding(vertical = 14.dp))
                Text(T.t("\u05DE\u05E1\u05DA \u05DE\u05DC\u05D0 \u05D9\u05D5\u05EA\u05E8"), color = text2, fontSize = 16.sp, modifier = Modifier.clickable { setSimple(false) }.padding(vertical = 14.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    @Composable
    private fun Big(title: String, sub: String, h: Dp, main: Boolean, tap: () -> Unit) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = h).background(if (main) mint else raised, RoundedCornerShape(22.dp))
                .border(1.dp, if (main) mint else hair, RoundedCornerShape(22.dp)).clickable(onClick = tap).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(title, color = if (main) onMint else text1, fontSize = 25.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = if (main) onMint else text2, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
