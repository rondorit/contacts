package com.clientcaller.app

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * \uD83D\uDD0E The app's screens and main actions for the general search: "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA" finds the reminders screen first,
 * "\u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA" / "\u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA" / "\u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA" find the action itself. Every entry: key, label, extra words (synonyms).
 * Opening goes through [open] (the home screen's tiles use it too).
 */
object Screens {
    /** key, label, words that also find it. */
    val ALL: List<Triple<String, String, String>> by lazy {
        val words = mapOf(
            "today" to "\u05D4\u05D9\u05D5\u05DD \u05E9\u05DC\u05D9 \u05D1\u05D9\u05EA \u05DE\u05E1\u05DA \u05E4\u05E9\u05D5\u05D8 \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D4\u05D1\u05D0 \u05D1\u05EA\u05D5\u05E8",
            "all" to "\u05DB\u05DC \u05D4\u05DE\u05E2\u05E8\u05DB\u05EA \u05DB\u05DC \u05D4\u05DE\u05E1\u05DB\u05D9\u05DD \u05EA\u05E4\u05E8\u05D9\u05D8 \u05E2\u05D5\u05D3 \u05E0\u05D9\u05D4\u05D5\u05DC \u05DE\u05D5\u05E2\u05D3\u05E4\u05D9\u05DD",
            "tickets" to "\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05EA\u05E7\u05DC\u05D4 \u05EA\u05E7\u05DC\u05D5\u05EA \u05E9\u05D9\u05E8\u05D5\u05EA \u05D8\u05D9\u05E7\u05D8 \u05DB\u05E8\u05D8\u05D9\u05E1",
            "tasks" to "\u05DE\u05E9\u05D9\u05DE\u05D4 \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05DC\u05E2\u05E9\u05D5\u05EA \u05DE\u05D8\u05DC\u05D4 \u05DE\u05D8\u05DC\u05D5\u05EA",
            "projects" to "\u05E4\u05E8\u05D5\u05D9\u05E7\u05D8 \u05E4\u05E8\u05D5\u05D9\u05E7\u05D8\u05D9\u05DD \u05E2\u05D1\u05D5\u05D3\u05D4 \u05E9\u05DC\u05D1\u05D9\u05DD \u05D4\u05EA\u05E7\u05E0\u05D4",
            "meet" to "\u05D9\u05D5\u05DE\u05DF \u05E4\u05D2\u05D9\u05E9\u05D4 \u05E4\u05D2\u05D9\u05E9\u05D5\u05EA \u05DC\u05D5\u05D7 \u05D6\u05DE\u05E0\u05D9\u05DD",
            "route" to "\u05DE\u05E1\u05DC\u05D5\u05DC \u05E0\u05E1\u05D9\u05E2\u05D4 \u05D8\u05DB\u05E0\u05D0\u05D9 \u05D9\u05D5\u05DD \u05EA\u05D7\u05E0\u05D5\u05EA",
            "routemap" to "\u05DE\u05E4\u05D4 \u05DE\u05E1\u05DC\u05D5\u05DC",
            "monitor" to "\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E6\u05D9\u05D5\u05D3 \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E0\u05D9\u05EA\u05D5\u05E7 \u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD \u05E8\u05E9\u05EA",
            "dash" to "\u05DC\u05D5\u05D7 \u05D0\u05D9\u05E9\u05D9",
            "hub" to "\u05DE\u05E8\u05DB\u05D6",
            "quotes" to "\u05D4\u05E6\u05E2\u05D4 \u05D4\u05E6\u05E2\u05D5\u05EA \u05DE\u05D7\u05D9\u05E8 \u05D4\u05E6\u05E2\u05EA",
            "rem" to "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05D4\u05D6\u05DB\u05E8 \u05DC\u05D4\u05D6\u05DB\u05D9\u05E8",
            "day" to "\u05E1\u05D9\u05DB\u05D5\u05DD \u05D9\u05D5\u05DE\u05D9 \u05DC\u05D5\u05D6",
            "attend" to "\u05E0\u05D5\u05DB\u05D7\u05D5\u05EA \u05E9\u05E2\u05D5\u05EA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05D9\u05E6\u05D9\u05D0\u05D4",
            "timer" to "\u05D8\u05D9\u05D9\u05DE\u05E8 \u05E9\u05E2\u05D5\u05DF \u05E2\u05E6\u05E8",
            "plan" to "\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA \u05EA\u05E7\u05E9\u05D5\u05E8\u05EA \u05E1\u05E7\u05D9\u05E6\u05D4 \u05E9\u05E8\u05D8\u05D5\u05D8",
            "bots" to "\u05D1\u05D5\u05D8 \u05D1\u05D5\u05D8\u05D9\u05DD \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D1\u05E7\u05E8\u05D4",
            "ar" to "\u05DE\u05D3\u05D9\u05D3\u05D4 \u05DE\u05D3\u05D5\u05D3 \u05DE\u05E6\u05DC\u05DE\u05D4 \u05E7\u05D9\u05E8 \u05DE\u05D8\u05E8 \u05D0\u05D5\u05E8\u05DA \u05D2\u05D5\u05D1\u05D4 AR",
            "alu" to "\u05D0\u05DC\u05D5\u05DE\u05D9\u05E0\u05D9\u05D5\u05DD \u05D7\u05DC\u05D5\u05DF \u05D7\u05DC\u05D5\u05E0\u05D5\u05EA \u05D3\u05DC\u05EA \u05E1\u05E7\u05D9\u05E6\u05D4",
            "flow" to "\u05EA\u05E8\u05E9\u05D9\u05DD \u05EA\u05E8\u05E9\u05D9\u05DE\u05D9\u05DD \u05D6\u05E8\u05D9\u05DE\u05D4 \u05EA\u05D4\u05DC\u05D9\u05DA \u05D8\u05D5\u05E4\u05D5\u05DC\u05D5\u05D2\u05D9\u05D4 \u05E8\u05E9\u05EA \u05E9\u05E8\u05D8\u05D5\u05D8 \u05E1\u05E8\u05D9\u05E7\u05D4 \u05DB\u05EA\u05D1 \u05D9\u05D3",
            "team" to "\u05E6\u05D5\u05D5\u05EA \u05E2\u05E0\u05DF \u05DE\u05E9\u05EA\u05DE\u05E9\u05D9\u05DD \u05D4\u05E8\u05E9\u05D0\u05D5\u05EA",
            "qa" to "\u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E4\u05D9\u05D9\u05DC\u05D5\u05D8",
            "play" to "\u05D2\u05D5\u05D2\u05DC \u05E4\u05DC\u05D9\u05D9 \u05D7\u05E0\u05D5\u05EA \u05D0\u05D9\u05E9\u05D5\u05E8 \u05E4\u05E8\u05E1\u05D5\u05DD \u05E6'\u05E7\u05DC\u05D9\u05E1\u05D8 \u05E9\u05DC\u05D1\u05D9\u05DD google play store",
            "mylist" to "\u05E8\u05E9\u05D9\u05DE\u05D4 \u05D9\u05D5\u05DE\u05D9\u05EA \u05D4\u05D9\u05D5\u05DD \u05E1\u05D3\u05E8 \u05D9\u05D5\u05DD \u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05DE\u05E9\u05D9\u05DE\u05D5\u05EA \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA \u05DC\u05D2\u05E8\u05D5\u05E8",
            "vault" to "\u05E7\u05D9\u05E9\u05D5\u05E8 \u05E7\u05D9\u05E9\u05D5\u05E8\u05D9\u05DD \u05D8\u05E4\u05E1\u05D9\u05DD \u05D8\u05D5\u05E4\u05E1 \u05DE\u05E1\u05DE\u05DA \u05DE\u05E1\u05DE\u05DB\u05D9\u05DD \u05DB\u05E1\u05E4\u05EA \u05E0\u05D9\u05D4\u05D5\u05DC \u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05DD \u05D7\u05E9\u05D5\u05D1\u05D9\u05DD \u05EA\u05DE\u05D5\u05E0\u05D5\u05EA",
            "lists" to "\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E8\u05E9\u05D9\u05DE\u05D5\u05EA \u05E7\u05E0\u05D9\u05D5\u05EA"
        )
        val skip = setOf("search", "dash2", "dash3", "speak")
        HomeActivity.PAGES.filter { it.first !in skip }.map { (k, l) -> Triple(k, l, words[k] ?: "") } + listOf(
            Triple("mon_net", "\uD83D\uDCE1 \u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA (MAC)", "\u05D8\u05D1\u05DC\u05D4 \u05E8\u05E9\u05EA \u05DE\u05E7 mac \u05D1\u05E2\u05DC\u05D9\u05DD horizen \u05D0\u05E7\u05E1\u05DC excel"),
            Triple("mon_map", "\uD83D\uDDFA\uFE0F \u05DE\u05E4\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD", "\u05DE\u05E4\u05D4 \u05DE\u05E4\u05D5\u05EA \u05E0\u05EA\u05D1 \u05E0\u05EA\u05D1\u05D9\u05DD \u05D3\u05D9\u05D9\u05E8\u05D9\u05DD"),
            Triple("mon_scan", "\uD83D\uDD0D \u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA", "\u05E1\u05E8\u05D9\u05E7\u05D4 \u05E1\u05E8\u05D5\u05E7 \u05E8\u05E9\u05EA \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD"),
            Triple("mon_code", "\uD83D\uDEF0\uFE0F \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8 \u05D1\u05E7\u05D5\u05D3", "\u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8 \u05DE\u05D7\u05E9\u05D1 \u05E7\u05D5\u05D3 \u05D7\u05D9\u05D1\u05D5\u05E8"),
            Triple("mon_delta", "\u2753 \u05D3\u05D5\u05D7 MAC \u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD", "\u05DE\u05E7 mac \u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD \u05D3\u05D5\u05D7"),
            Triple("agent_pc", "\uD83D\uDDC2\uFE0F \u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA (\u05D1\u05DE\u05D7\u05E9\u05D1)", "\u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D0\u05E7\u05E1\u05E1 access \u05D0\u05E7\u05E1\u05DC excel \u05DE\u05D7\u05E9\u05D1 \u05D5\u05D5\u05D9\u05E0\u05D3\u05D5\u05E1 windows \u05E1\u05E0\u05DB\u05E8\u05D5\u05DF"),
            Triple("pkg", "\uD83D\uDCE6 \u05D7\u05D1\u05D9\u05DC\u05EA \u05D4\u05EA\u05E7\u05E0\u05D4", "\u05D7\u05D1\u05D9\u05DC\u05D4 \u05D4\u05EA\u05E7\u05E0\u05D4 \u05E7\u05D5\u05D3 \u05D4\u05EA\u05E7\u05E0\u05D4 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05D4\u05E7\u05DE\u05D4 \u05D8\u05DB\u05E0\u05D0\u05D9 \u05D7\u05D3\u05E9 \u05DC\u05E7\u05D5\u05D7 \u05D7\u05D3\u05E9 \u05E1\u05D5\u05DB\u05DF"),
            Triple("setup", "\uD83D\uDCE6 \u05D9\u05E9 \u05DC\u05D9 \u05E7\u05D5\u05D3 \u05D4\u05EA\u05E7\u05E0\u05D4", "\u05E7\u05D5\u05D3 \u05D4\u05EA\u05E7\u05E0\u05D4 \u05D4\u05E6\u05D8\u05E8\u05E4\u05D5\u05EA"),
            Triple("new_rem", "\uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D7\u05D3\u05E9\u05D4", "\u05EA\u05D6\u05DB\u05D5\u05E8\u05EA \u05D7\u05D3\u05E9\u05D4 \u05D4\u05D5\u05E1\u05E3"),
            Triple("new_list", "\uD83D\uDCDD \u05E8\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4", "\u05E8\u05E9\u05D9\u05DE\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D4\u05D5\u05E1\u05E3")
        )
    }

    /** The entries that fit the query, best first: [key, label]. An exact name scores highest. */
    fun find(q: String, max: Int): List<Array<String>> {
        val terms = SmartFind.terms(q)
        if (terms.isEmpty()) return emptyList()
        val norm = { s: String -> s.replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().replace(Regex("\\s+"), " ").lowercase() }
        val nq = norm(q)
        val ctx = Sync.app
        return ALL.mapNotNull { (k, l, w) ->
            if (ctx != null && !allowed(ctx, k)) return@mapNotNull null   // \uD83E\uDDFE not in the plan / not this user's
            val label = T.t(l)
            var sc = SmartFind.score(terms, label, w + " " + T.t(w), "")
            if (sc <= 0) return@mapNotNull null
            val nl = norm(label)
            if (nl == nq || norm(l) == nq) sc += 100000          // "\u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA" -> \uD83D\uDD14 \u05EA\u05D6\u05DB\u05D5\u05E8\u05D5\u05EA
            else if (nl.startsWith(nq) || nl.contains(nq)) sc += 50000
            Triple(k, label, sc)
        }.sortedByDescending { it.third }.take(max).map { arrayOf(it.first, it.second) }
    }

    /** The module a screen belongs to ("" - none), or "platform" for the tools of On IT's own manager. */
    private fun moduleOf(k: String): String = when (k) {
        "tickets" -> Modules.TICKETS
        "tasks" -> Modules.TASKS
        "projects" -> Modules.PROJECTS
        "meet" -> Modules.CALENDAR
        "quotes" -> Modules.QUOTES
        "plan", "ar" -> Modules.PLANS
        "alu" -> Modules.ALU
        "flow" -> Modules.FLOW
        "rem", "new_rem" -> Modules.REMINDERS
        "lists", "new_list" -> Modules.LISTS
        "route", "routemap" -> Modules.ROUTE
        "vault" -> Modules.VAULT
        "bots" -> Modules.BOT
        "attend" -> Modules.ATTEND
        "agent_pc" -> Modules.CLIENTS
        "monitor", "mon_net", "mon_map", "mon_scan", "mon_code", "mon_delta" -> Modules.MONITOR
        "qa", "play" -> "platform"
        else -> ""
    }

    /** \uD83E\uDDFE May this user see the screen: its module is in the organisation's plan and open for him; the managers' screens
     *  for managers; the platform's tools for the platform's manager only. The search, the home tiles and [open] all ask here. */
    @JvmStatic
    fun allowed(c: Context, k: String): Boolean {
        val m = moduleOf(k)
        if (m == "platform") return Modules.platformTeam()
        if (m.isNotEmpty() && !Modules.on(c, m)) return false
        val manager = !Sync.on() || Sync.admin() || Cloud.isOwner()
        return when (k) {
            "bots", "pkg", "mon_net", "mon_map", "mon_scan", "mon_code", "mon_delta", "agent_pc" -> manager
            else -> true
        }
    }

    /** Opens a screen / action by its key. */
    fun open(c: Context, k: String) {
        if (!allowed(c, k)) {   // a tile chosen before the plan changed, an old shortcut
            android.widget.Toast.makeText(c, T.t("\u05D4\u05DE\u05E1\u05DA \u05D4\u05D6\u05D4 \u05DC\u05D0 \u05DB\u05DC\u05D5\u05DC \u05D1\u05DE\u05E1\u05DC\u05D5\u05DC \u05D0\u05D5 \u05D1\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05E9\u05DC\u05DA"), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        fun go(i: Intent) = c.startActivity(if (c is android.app.Activity) i else i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        fun go(cl: Class<*>) = go(Intent(c, cl))
        val web = { page: String -> go(Intent(Intent.ACTION_VIEW, Uri.parse("https://rondorit.github.io/contacts/$page"))) }
        when (k) {
            "today" -> go(MyDayActivity::class.java)
            "all" -> go(AllActivity::class.java)
            "tickets" -> go(TicketsActivity::class.java)
            "tasks" -> go(TasksActivity::class.java)
            "projects" -> go(ProjectsActivity::class.java)
            "meet" -> go(MeetingsActivity::class.java)
            "route" -> go(RouteActivity::class.java)
            "routemap" -> go(Intent(c, RouteActivity::class.java).putExtra("map", true))
            "monitor" -> go(MonitorActivity::class.java)
            "dash" -> go(DashActivity::class.java)
            "dash2", "dash3" -> go(Intent(c, DashActivity::class.java).putExtra("board", k[4] - '0'))
            "hub" -> go(HubActivity::class.java)
            "search" -> go(SearchActivity::class.java)
            "quotes" -> go(QuotesActivity::class.java)
            "day" -> go(DayActivity::class.java)
            "timer" -> go(Intent(c, HomeActivity::class.java).putExtra("timer", true))
            "bots" -> go(BotHealthActivity::class.java)
            "m_field" -> Modes.open(c, Modes.FIELD)
            "m_drive" -> Modes.open(c, Modes.DRIVE)
            "m_office" -> Modes.open(c, Modes.OFFICE)
            "m_system" -> Modes.open(c, Modes.SYSTEM)
            "speak" -> go(VoiceReplyActivity.intent(c))
            "plan" -> web("plan.html")
            "alu" -> web("alu.html")
            "flow" -> web("flow.html")
            "ar" -> go(ArMeasureActivity::class.java)
            "attend" -> go(AttendActivity::class.java)
            "team" -> go(CloudActivity::class.java)
            "qa" -> go(QaActivity::class.java)
            "play" -> go(Intent(c, QaActivity::class.java).putExtra("list", "play"))
            "vault" -> go(VaultActivity::class.java)
            "mylist" -> go(MyListActivity::class.java)
            "lists" -> go(Intent(c, RemindersActivity::class.java).putExtra("new_list", false))
            "pkg" -> go(PkgMakeActivity::class.java)
            "setup" -> go(PkgSetupActivity::class.java)
            "new_rem" -> go(Intent(c, RemindersActivity::class.java).putExtra("new_rem", true))
            "new_list" -> go(Intent(c, RemindersActivity::class.java).putExtra("new_list", true))
            "mon_net", "mon_map", "mon_scan", "mon_code", "mon_delta" -> go(Intent(c, MonitorActivity::class.java).putExtra("open", k.removePrefix("mon_")))
            "agent_pc" -> if (c is android.app.Activity) android.app.AlertDialog.Builder(c)
                .setTitle("\uD83D\uDDC2\uFE0F " + T.t("\u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"))
                .setMessage(T.t("\u05E1\u05D5\u05DB\u05DF \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05E2\u05D5\u05D1\u05D3 \u05D1\u05DE\u05D7\u05E9\u05D1, \u05D1-On IT \u05DC-Windows: \u05E7\u05D5\u05D1\u05E5 \u2190 \uD83D\uDDC2\uFE0F \u05E1\u05D5\u05DB\u05DF \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA (\u05D0\u05D5 \u05DC\u05D7\u05D9\u05E6\u05D4 \u05D9\u05DE\u05E0\u05D9\u05EA \u05E2\u05DC \u05D4\u05D0\u05D9\u05D9\u05E7\u05D5\u05DF \u05DC\u05D9\u05D3 \u05D4\u05E9\u05E2\u05D5\u05DF \u2190 \u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05E1\u05D5\u05DB\u05DF). \u05D4\u05D5\u05D0 \u05DE\u05E2\u05DC\u05D4 \u05DC\u05E2\u05E0\u05DF \u05D0\u05EA \u05E7\u05D5\u05D1\u05E5 \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA (Excel / Access) \u05D1\u05DB\u05DC \u05E9\u05DE\u05D9\u05E8\u05D4. \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF: \uD83D\uDC65 \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF."))
                .setPositiveButton(T.t("\uD83D\uDC65 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05E2\u05E0\u05DF")) { _, _ -> ClientCloud.manage(c) }
                .setNeutralButton(T.t("\u2B07\uFE0F \u05D4\u05EA\u05E7\u05E0\u05D4 \u05DC-Windows")) { _, _ -> go(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/rondorit/contacts/releases/download/desktop/OnIT-Setup.exe"))) }
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show()
            else -> go(RemindersActivity::class.java)
        }
    }
}
