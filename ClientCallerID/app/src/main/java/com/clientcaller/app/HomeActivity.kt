package com.clientcaller.app

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.AlarmClock
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * The field technician's home screen (from Ron's sketches) - Kotlin + Jetpack Compose (step 3 of the move from Java).
 * Top: the time, the day, the Hebrew date and holiday; the four modes. Then tickets / tasks / today's meetings / reminders,
 * one tile each with its count (tickets / meetings: tap - the open tickets / today's meetings, long press - new by
 * dictation; tasks / reminders: tap - new by typing, long press - new by dictation); 8 tiles that open a screen of your
 * choice (long press - change); at the bottom - management and a page of your choice. Everything one-handed, fits one screen.
 */
class HomeActivity : ComponentActivity() {

    companion object {
        /** The screens a tile can open: key, label. */
        val PAGES = listOf(
            "tickets" to "\uD83C\uDFAB \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA", "tasks" to "\u2705 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA", "meet" to "\uD83D\uDCC5 \u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA", "route" to "\uD83D\uDDFA\uFE0F \u05DE\u05E1\u05DC\u05D5\u05DC \u05D4\u05D9\u05D5\u05DD", "routemap" to "\uD83D\uDDFA\uFE0F \u05DE\u05E4\u05EA \u05D4\u05DE\u05E1\u05DC\u05D5\u05DC",
            "monitor" to "\uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8", "dash" to "\uD83E\uDDE9 \u05D4\u05DC\u05D5\u05D7 \u05E9\u05DC\u05D9", "dash2" to "\uD83E\uDDE9 \u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9 2", "dash3" to "\uD83E\uDDE9 \u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9 3", "hub" to "\uD83C\uDFE0 \u05DE\u05E8\u05DB\u05D6", "search" to "\uD83D\uDD0E \u05D7\u05D9\u05E4\u05D5\u05E9",
            "quotes" to "\uD83D\uDCB0 \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8", "rem" to "\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA", "day" to "\uD83D\uDCCB \u05E1\u05D9\u05DB\u05D5\u05DD \u05D9\u05D5\u05DE\u05D9", "attend" to "\u23F1\uFE0F \u05E0\u05D5\u05DB\u05D7\u05D5\u05EA", "timer" to "\u23F3 \u05D8\u05D9\u05D9\u05DE\u05E8",
            "plan" to "\uD83D\uDCD0 \u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05DE\u05E1\u05E7\u05D9\u05E6\u05D4", "speak" to "\uD83D\uDD0A \u05D4\u05E7\u05E8\u05D0 \u05EA\u05D2\u05D5\u05D1\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4", "bots" to "\uD83C\uDF9B\uFE0F \u05DC\u05D5\u05D7 \u05D1\u05E7\u05E8\u05D4 \u2013 \u05D1\u05D5\u05D8\u05D9\u05DD", "m_field" to "\uD83D\uDEE0\uFE0F \u05DE\u05E1\u05DA \u05E9\u05D8\u05D7",
            "m_drive" to "\uD83D\uDE97 \u05DE\u05E1\u05DA \u05E0\u05D4\u05D9\u05D2\u05D4", "m_office" to "\uD83C\uDFE2 \u05DE\u05E1\u05DA \u05DE\u05E0\u05D4\u05DC\u05D4", "m_system" to "\u2699\uFE0F \u05E0\u05D9\u05D4\u05D5\u05DC \u05DE\u05E2\u05E8\u05DB\u05EA", "alu" to "\uD83D\uDCCF \u05E1\u05E7\u05D9\u05E6\u05D5\u05EA \u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD",
            "team" to "\u2601\uFE0F \u05E6\u05D5\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF", "qa" to "\uD83E\uDDEA \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05E4\u05D9\u05D9\u05DC\u05D5\u05D8", "lists" to "\uD83D\uDCDD \u05E8\u05E9\u05D9\u05DE\u05D5\u05EA"
        )
        private const val DAY = 86_400_000L
        private const val TIMER_END = "home_timer_end"
        private const val TIMER_NAME = "home_timer_name"
    }

    private val canvas = Color(Theme.CANVAS)
    private val raised = Color(Theme.SURFACE_RAISED)
    private val card = Color(Theme.SURFACE)
    private val hair = Color(Theme.HAIRLINE)
    private val mint = Color(Theme.MINT)
    private val onMint = Color(Theme.ON_MINT)
    private val text1 = Color(Theme.TEXT_PRIMARY)
    private val text2 = Color(Theme.TEXT_SECONDARY)

    /** Bumped on resume / after a change: the counts and the chosen screens are read again. */
    private var refresh by mutableIntStateOf(0)
    private var now by mutableLongStateOf(System.currentTimeMillis())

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

    // The owner / my role arrive from the cloud after the screen is drawn (a new device): redraw the modes row then.
    private val rolesListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "org_owner" || k == "cloud_role") runOnUiThread { refresh++ }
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
        workShortcut()
        Attend.refresh(this) { refresh++ }
        Attend.schedule(this)
        Updater.auto(this)
        NotifCheck.auto(this)   // the phone's notifications: permission, channels, battery - fix when wrong
    }

    // ------------------------------------------------------------------ the screen

    /** Tile height that fits the whole screen without scrolling: 2 rows of counts + 4 rows of chosen screens + the bottom
     *  bar (7 tile rows) under the clock and the modes; between 56 and 80 dp. */
    private fun tile(): Int {
        val m = resources.displayMetrics
        return ((m.heightPixels / m.density).toInt() - 290).div(7).coerceIn(56, 80)
    }

    @Composable
    private fun Screen() {
        LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(30_000) } }
        val r = refresh   // read: a change recomposes
        val c = remember(r) { counts() }
        val th = tile().dp
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Header()
                Spacer(Modifier.height(8.dp))
                ModesRow()
                Spacer(Modifier.height(8.dp))
                Grid2(th,
                    { Tile("\uD83C\uDFAB " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA"), c.tickets, th, list = true, typed = { go(TicketsActivity::class.java) }, voice = { go(Intent(this@HomeActivity, QuickTicketActivity::class.java).putExtra("voice", true)) }) },
                    { Tile("\u2705 " + T.t("\u05DE\u05E9\u05D9\u05DE\u05D5\u05EA"), c.tasks, th, typed = { go(Intent(this@HomeActivity, TasksActivity::class.java).putExtra("new", true)) },
                        voice = { go(Intent(this@HomeActivity, TasksActivity::class.java).putExtra("new", true).putExtra("voice", true)) }) })
                Spacer(Modifier.height(8.dp))
                Grid2(th,
                    { Tile("\uD83D\uDCC5 " + T.t("\u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD"), c.meetings, th, list = true, typed = { go(Intent(this@HomeActivity, MeetingsActivity::class.java).putExtra("today", true)) },
                        voice = { go(Intent(this@HomeActivity, MeetingsActivity::class.java).putExtra("voice", true)) }) },
                    { Tile("\uD83D\uDD14 " + T.t("\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA"), c.reminders, th, typed = { go(Intent(this@HomeActivity, RemindersActivity::class.java).putExtra("new_rem", true)) },
                        voice = { go(Intent(this@HomeActivity, RemindersActivity::class.java).putExtra("voice", true)) }) })
                Text(T.t("\u05E0\u05D2\u05D9\u05E2\u05D4: \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05E4\u05EA\u05D5\u05D7\u05D5\u05EA \u00B7 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05D4\u05D9\u05D5\u05DD \u00B7 \u05DE\u05E9\u05D9\u05DE\u05D4 / \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D7\u05D3\u05E9\u05D4  |  \u05D0\u05E8\u05D5\u05DB\u05D4: \u05D7\u05D3\u05E9 \u05D1\u05D4\u05DB\u05EA\u05D1\u05D4 \uD83C\uDFA4"), Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = Color(Ui.MUTED), fontSize = 12.sp, textAlign = TextAlign.Center)
                // 8 tiles, each opens a screen of your choice (long press - change)
                for (i in 0 until 8 step 2) {
                    Spacer(Modifier.height(if (i == 0) 10.dp else 8.dp))
                    Grid2(th, { Slot("home_slot_$i", th) }, { Slot("home_slot_${i + 1}", th) })
                }
            }
            // the bottom bar: management + a page of your choice
            Spacer(Modifier.height(6.dp))
            Grid2(th, { Tile("\u2699\uFE0F " + T.t("\u05E0\u05D9\u05D4\u05D5\u05DC"), -1, th, typed = {
                go(Intent(this@HomeActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            }) }, { Slot("home_page", th, "\u2B50 " + T.t("\u05D1\u05D7\u05E8 \u05D3\u05E3\u2026")) })
            Spacer(Modifier.height(10.dp))
        }
    }

    @Composable
    private fun Header() {
        val k = Calendar.getInstance().apply { timeInMillis = now }
        val days = arrayOf("\u05E8\u05D0\u05E9\u05D5\u05DF", "\u05E9\u05E0\u05D9", "\u05E9\u05DC\u05D9\u05E9\u05D9", "\u05E8\u05D1\u05D9\u05E2\u05D9", "\u05D7\u05DE\u05D9\u05E9\u05D9", "\u05E9\u05D9\u05E9\u05D9", "\u05E9\u05D1\u05EA")
        val heb = remember(refresh) { JewishDates.hebrewToday() }
        val hol = remember(refresh) { JewishDates.holidayToday() }
        Row(
            Modifier.fillMaxWidth().background(card, RoundedCornerShape(Theme.R_CARD.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(SimpleDateFormat("HH:mm", Locale.ROOT).format(Date(now)), color = text1, fontSize = 38.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp), horizontalAlignment = Alignment.End) {
                Text(T.t("\u05D9\u05D5\u05DD ") + T.t(days[k.get(Calendar.DAY_OF_WEEK) - 1]) + "  " + k.get(Calendar.DAY_OF_MONTH) + "/" + (k.get(Calendar.MONTH) + 1) + "/" + k.get(Calendar.YEAR),
                    color = text1, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(heb + if (hol.isEmpty()) "" else "  \u00B7  \uD83D\uDD4E $hol", color = if (hol.isEmpty()) text2 else mint, fontSize = 14.sp,
                    fontWeight = if (hol.isEmpty()) FontWeight.Normal else FontWeight.Bold)
            }
        }
    }

    /** The four modes: field \u00B7 driving \u00B7 office \u00B7 system (long press - their settings), equal widths under the clock. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun ModesRow() {
        val cur = remember(refresh) { Modes.current(this) }
        val shownModes = remember(refresh) { Modes.ALL.filter { Modes.shown(this, it) } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in shownModes) {
                // Shown modes: a locked one (role / owner not loaded yet, or not allowed) is dimmed with a lock and
                // a tap re-checks the cloud and explains - it used to disappear (e.g. on a tablet signed in moments ago).
                val ok = remember(refresh) { Modes.allowed(this@HomeActivity, m) }
                val on = m == cur
                Box(
                    Modifier.weight(1f).background(if (on) mint else raised, RoundedCornerShape(14.dp))
                        .combinedClickable(onClick = { Modes.openOrExplain(this@HomeActivity, m) { refresh++ } }, onLongClick = { Modes.settings(this@HomeActivity) { refresh++ } })
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) { Text((if (ok) "" else "\uD83D\uDD12") + Modes.name(m), color = if (on) onMint else if (ok) text1 else text1.copy(alpha = 0.45f), fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
    }

    @Composable
    private fun Grid2(h: androidx.compose.ui.unit.Dp, a: @Composable () -> Unit, b: @Composable () -> Unit) {
        Row(Modifier.fillMaxWidth().height(h), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { a() }
            Box(Modifier.weight(1f)) { b() }
        }
    }

    /** A big tile; n >= 0 shows a count. The text shrinks for long labels instead of being cut. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Tile(label: String, n: Int, h: androidx.compose.ui.unit.Dp, list: Boolean = false, typed: () -> Unit, voice: (() -> Unit)? = null) {
        val t = label + if (n >= 0) "  $n" else ""
        val size = when { t.length > 22 -> 14.sp; t.length > 15 -> 17.sp; else -> 21.sp }
        Box(
            Modifier.fillMaxSize().height(h).background(raised, RoundedCornerShape(16.dp)).border(1.dp, hair, RoundedCornerShape(16.dp))
                .combinedClickable(onClick = typed, onLongClick = voice)
                .semantics { if (voice != null) contentDescription = label + " \u2013 " + T.t(if (list) "\u05E0\u05D2\u05D9\u05E2\u05D4: \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4; \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4: \u05D7\u05D3\u05E9 \u05D1\u05D4\u05DB\u05EA\u05D1\u05D4" else "\u05E0\u05D2\u05D9\u05E2\u05D4: \u05D7\u05D3\u05E9 \u05D1\u05D4\u05E7\u05DC\u05D3\u05D4; \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4: \u05D1\u05D4\u05DB\u05EA\u05D1\u05D4") }
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) { Text(t, color = text1, fontSize = size, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }

    /** A tile that opens the screen chosen for it; empty - choose; long press - change. */
    @Composable
    private fun Slot(key: String, h: androidx.compose.ui.unit.Dp, empty: String = "\u2B50 " + T.t("\u05D1\u05D7\u05E8 \u05DE\u05E1\u05DA\u2026")) {
        val k = remember(refresh) { prefs.getString(key, "") ?: "" }
        val label = PAGES.firstOrNull { it.first == k }?.let { T.t(it.second) } ?: empty
        Tile(label, -1, h, typed = { if (k.isEmpty()) choosePage(key) else openPage(k) }, voice = { choosePage(key) })
    }

    // ------------------------------------------------------------------ data

    private class Counts(val tickets: Int, val tasks: Int, val meetings: Int, val reminders: Int)

    private fun counts(): Counts {
        val t = System.currentTimeMillis()
        val tickets = runCatching { TicketDb.get(this).all().count { it.isOpen() } }.getOrDefault(0)
        val tasks = runCatching { Tasks.all(this).count { it.doneAt == 0L } }.getOrDefault(0)
        val end = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59) }.timeInMillis
        val meetings = runCatching {
            val ms = MeetingsActivity.Store.all(this)
            (0 until ms.length()).mapNotNull { ms.optJSONObject(it) }.count { !it.optBoolean("deleted") && it.optLong("start") <= end && it.optLong("start") > end - DAY }
        }.getOrDefault(0)
        val reminders = runCatching {
            val rs = Reminders.all(this)
            (0 until rs.length()).mapNotNull { rs.optJSONObject(it) }.count { r ->
                !r.optBoolean("done") && !r.optBoolean("deleted") && Reminders.mine(r) &&
                    !(r.optJSONArray("items") != null && r.optLong("when") == 0L && r.optJSONObject("place") == null)   // a plain list
            }
        }.getOrDefault(0)
        return Counts(tickets, tasks, meetings, reminders)
    }

    private fun go(c: Class<*>) = startActivity(Intent(this, c))
    private fun go(i: Intent) = startActivity(i)

    private fun choosePage(key: String) {
        AlertDialog.Builder(this).setTitle("\u2B50 " + T.t("\u05D0\u05D9\u05D6\u05D4 \u05D3\u05E3 \u05D9\u05E4\u05EA\u05D7 \u05D4\u05DB\u05E4\u05EA\u05D5\u05E8? (\u05DC\u05D7\u05D9\u05E6\u05D4 \u05D0\u05E8\u05D5\u05DB\u05D4 \u2013 \u05D4\u05D7\u05DC\u05E4\u05D4)"))
            .setItems(PAGES.map { T.t(it.second) }.toTypedArray()) { _, w -> prefs.edit().putString(key, PAGES[w].first).apply(); refresh++ }
            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
    }

    private fun openPage(k: String) {
        val web = { page: String -> go(Intent(Intent.ACTION_VIEW, Uri.parse("https://rondorit.github.io/contacts/$page"))) }
        when (k) {
            "tickets" -> go(TicketsActivity::class.java)
            "tasks" -> go(TasksActivity::class.java)
            "meet" -> go(MeetingsActivity::class.java)
            "route" -> go(RouteActivity::class.java)
            "routemap" -> go(Intent(this, RouteActivity::class.java).putExtra("map", true))
            "monitor" -> go(MonitorActivity::class.java)
            "dash" -> go(DashActivity::class.java)
            "dash2", "dash3" -> go(Intent(this, DashActivity::class.java).putExtra("board", k[4] - '0'))
            "hub" -> go(HubActivity::class.java)
            "search" -> go(SearchActivity::class.java)
            "quotes" -> go(QuotesActivity::class.java)
            "day" -> go(DayActivity::class.java)
            "timer" -> timerMenu()
            "bots" -> go(BotHealthActivity::class.java)
            "m_field" -> Modes.open(this, Modes.FIELD)
            "m_drive" -> Modes.open(this, Modes.DRIVE)
            "m_office" -> Modes.open(this, Modes.OFFICE)
            "m_system" -> Modes.open(this, Modes.SYSTEM)
            "speak" -> go(VoiceReplyActivity.intent(this))
            "plan" -> web("plan.html")
            "alu" -> web("alu.html")
            "attend" -> go(AttendActivity::class.java)
            "team" -> go(CloudActivity::class.java)
            "qa" -> go(QaActivity::class.java)
            "lists" -> go(Intent(this, RemindersActivity::class.java).putExtra("new_list", false))
            else -> go(RemindersActivity::class.java)
        }
    }

    // ------------------------------------------------------------------ \u23F3 timer (one of the screens for the tiles)

    /** A timer of my own (also set in the phone's clock, so it rings), and the day screen. */
    private fun timerMenu() {
        val running = prefs.getLong(TIMER_END, 0)
        val mins = intArrayOf(5, 10, 15, 20, 30, 45, 60, 90)
        val items = mins.map { "\u23F1\uFE0F $it " + T.t("\u05D3\u05E7'") }.toMutableList()
        items += "\u270F\uFE0F " + T.t("\u05D6\u05DE\u05DF \u05D0\u05D7\u05E8\u2026")
        if (running > System.currentTimeMillis()) items += "\u26D4 " + T.t("\u05D1\u05D8\u05DC \u05D0\u05EA \u05D4\u05D8\u05D9\u05D9\u05DE\u05E8")
        items += "\uD83D\uDCCB " + T.t("\u05E1\u05D9\u05DB\u05D5\u05DD \u05D9\u05D5\u05DE\u05D9 \u2013 \u05DC\u05D5\"\u05D6 \u05D5\u05E1\u05D3\u05E8 \u05D9\u05D5\u05DD")
        AlertDialog.Builder(this).setTitle("\u23F3 " + T.t("\u05D8\u05D9\u05D9\u05DE\u05E8 \u05D5\u05E1\u05E4\u05D9\u05E8\u05D4 \u05DC\u05D0\u05D7\u05D5\u05E8"))
            .setItems(items.toTypedArray()) { _, w ->
                val it = items[w]
                when {
                    w < mins.size -> startTimer(mins[w])
                    it.startsWith("\u270F\uFE0F") -> {
                        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = T.t("\u05D3\u05E7\u05D5\u05EA") }
                        AlertDialog.Builder(this).setTitle(T.t("\u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA?")).setView(e)
                            .setPositiveButton(T.t("\u05D4\u05EA\u05D7\u05DC")) { _, _ -> e.text.toString().trim().toIntOrNull()?.let { m -> startTimer(m) } }
                            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
                    }
                    it.startsWith("\u26D4") -> {
                        prefs.edit().remove(TIMER_END).apply()
                        runCatching { startActivity(Intent(AlarmClock.ACTION_DISMISS_TIMER).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) }
                    }
                    else -> go(DayActivity::class.java)
                }
            }
            .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show()
    }

    private fun startTimer(minutes: Int) {
        if (minutes <= 0 || minutes > 24 * 60) return
        prefs.edit().putLong(TIMER_END, System.currentTimeMillis() + minutes * 60_000L).putString(TIMER_NAME, "$minutes " + T.t("\u05D3\u05E7'")).apply()
        // the phone's clock rings at the end (even when On IT is closed)
        try {
            startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "On IT").putExtra(AlarmClock.EXTRA_SKIP_UI, true))
        } catch (e: Exception) {
            Toast.makeText(this, T.t("\u05D4\u05D8\u05D9\u05D9\u05DE\u05E8 \u05E8\u05E5 \u05D1\u05DE\u05E1\u05DA; \u05E9\u05E2\u05D5\u05DF \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05D6\u05DE\u05D9\u05DF \u05DC\u05E6\u05DC\u05E6\u05D5\u05DC"), Toast.LENGTH_LONG).show()
        }
    }

    /** "\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4" also on the app icon (long press on On IT's icon in the phone's home screen). */
    private fun workShortcut() {
        runCatching {
            val sm = getSystemService(android.content.pm.ShortcutManager::class.java) ?: return
            if (sm.dynamicShortcuts.isNotEmpty()) return
            val go = Intent(this, WorkModeActivity::class.java).setAction(Intent.ACTION_VIEW)
            sm.setDynamicShortcuts(listOf(
                android.content.pm.ShortcutInfo.Builder(this, "work").setShortLabel(T.t("\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4")).setLongLabel("\uD83D\uDEE0\uFE0F " + T.t("\u05DE\u05E6\u05D1 \u05E2\u05D1\u05D5\u05D3\u05D4 \u2013 \u05D9\u05D3 \u05D0\u05D7\u05EA"))
                    .setIcon(android.graphics.drawable.Icon.createWithResource(this, R.mipmap.ic_launcher)).setIntent(go).build()
            ))
        }
    }
}
