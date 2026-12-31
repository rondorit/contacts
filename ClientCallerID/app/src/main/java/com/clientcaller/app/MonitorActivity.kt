package com.clientcaller.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * \uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8 - the first On IT screen in Kotlin + Jetpack Compose.
 * The network equipment checked every minute by the On IT agent on a PC in that network (ping / a TCP port), or by the cloud
 * for public addresses. Down 3 checks in a row -> the server opens an urgent ticket and the managers get a push; back up -> a
 * note and a push. Here: the status, "check now", and (managers) add / edit / delete.
 * Data: orgs/{org}/monDevices, monAgents (the PCs), monReq (check-now requests). The rules are in [MonLogic] (tested).
 */
class MonitorActivity : ComponentActivity() {

    companion object {
        val KINDS = listOf(
            "router" to "\uD83D\uDCF6 \u05E0\u05EA\u05D1", "switch" to "\uD83D\uDD00 \u05DE\u05EA\u05D2", "ap" to "\uD83D\uDCE1 \u05E0\u05E7\u05D5\u05D3\u05EA \u05D2\u05D9\u05E9\u05D4", "ups" to "\uD83D\uDD0B UPS", "camera" to "\uD83D\uDCF7 \u05DE\u05E6\u05DC\u05DE\u05D4",
            "nvr" to "\uD83D\uDCFC \u05DE\u05E7\u05DC\u05D9\u05D8", "server" to "\uD83D\uDDC4\uFE0F \u05E9\u05E8\u05EA", "pc" to "\uD83D\uDDA5\uFE0F \u05DE\u05D7\u05E9\u05D1", "printer" to "\uD83D\uDDA8\uFE0F \u05DE\u05D3\u05E4\u05E1\u05EA", "other" to "\uD83D\uDD0C \u05D0\u05D7\u05E8"
        )

        fun kindLabel(k: String?): String = KINDS.firstOrNull { it.first == k }?.second ?: KINDS.last().second

        // opening the screen for a client (client card / equipment card): the filter, and what to do at once
        const val EXTRA_CLIENT = "mon_client"
        const val EXTRA_PHONE = "mon_phone"
        const val EXTRA_ACTION = "mon_action"   // add / scan / assign
        const val EXTRA_NAME = "mon_name"
        const val EXTRA_KIND = "mon_kind"
        const val EXTRA_MAC = "mon_mac"
        const val EXTRA_FIND = "mon_find"   // 10.459: the list opens searched for this (a MAC / an address / a name) - from a ticket

        /** The monitoring of one client (empty name = everything), optionally doing [action] at once. */
        @JvmStatic
        fun intent(c: Context, client: String?, phone: String?, action: String?): Intent =
            Intent(c, MonitorActivity::class.java).putExtra(EXTRA_CLIENT, client ?: "").putExtra(EXTRA_PHONE, phone ?: "").putExtra(EXTRA_ACTION, action ?: "")

        /** 10.459: the monitoring searched for a text - a MAC, an address, or a client's name (also the names of the network table / router maps). */
        @JvmStatic
        fun search(c: Context, text: String?): Intent = Intent(c, MonitorActivity::class.java).putExtra(EXTRA_FIND, text ?: "")

        /** An item of the client's equipment list: its monitored device (by MAC), or - for a manager - a new one with its details. */
        @JvmStatic
        fun forEquipment(c: Context, client: String?, phone: String?, name: String?, type: String?, mac: String?): Intent =
            intent(c, client, phone, "add").putExtra(EXTRA_NAME, name ?: "").putExtra(EXTRA_KIND, MonLogic.kindOfEquip(type)).putExtra(EXTRA_MAC, mac ?: "")

        /** The client card's row of this client (by phone, else by name), or -1. */
        @JvmStatic
        fun clientRow(c: Context, name: String?, phone: String?): Int = try {
            val st = Data.get(c)
            var r = if ((phone ?: "").isBlank()) -1 else st.find(phone)
            if (r < 0 && !name.isNullOrBlank()) r = (0 until st.rows.size).firstOrNull { st.name(it).trim().equals(name.trim(), true) } ?: -1
            r
        } catch (e: Exception) { -1 }

        /** Opens the client card; false when the client is not in the list. */
        @JvmStatic
        fun openClient(a: Activity, name: String?, phone: String?): Boolean {
            val r = clientRow(a, name, phone)
            if (r < 0) return false
            a.startActivity(Intent(a, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ROW, r))
            return true
        }

        /** A typed client name that is exactly a client in the list gets that client's phone (= linked to the client card). */
        @JvmStatic
        fun phoneOfName(c: Context, name: String?): String = try {
            val st = Data.get(c)
            val r = if (name.isNullOrBlank()) -1 else (0 until st.rows.size).firstOrNull { st.name(it).trim().equals(name.trim(), true) } ?: -1
            if (r < 0) "" else st.firstPhone(r) ?: ""
        } catch (e: Exception) { "" }

        /**
         * \uD83D\uDCE1 The client card of an owner's name from the network table ("\u05E9\u05D9\u05D5\u05DA"): the same name, or the name + the family-name
         * column (any order of the words). Only one card may fit; -1 otherwise.
         */
        @JvmStatic
        fun rowOfOwner(c: Context, owner: String?): Int = try {
            val st = Data.get(c)
            fun words(x: String) = x.trim().lowercase().split(Regex("[\\s\\-\u2013,.()\"']+")).filter { it.isNotEmpty() }.toSortedSet()
            val want = words(owner ?: "")
            val fam = st.headers.indexOfFirst { Regex("\u05DE\u05E9\u05E4\u05D7\u05D4|family|surname|last ?name", RegexOption.IGNORE_CASE).containsMatchIn(it ?: "") }
            if (want.isEmpty()) -1 else {
                val hits = (0 until st.rows.size).filter { r ->
                    val n = st.name(r) ?: ""
                    val f = if (fam >= 0 && fam < st.rows[r].size) st.rows[r][fam] ?: "" else ""
                    words(n) == want || (f.isNotBlank() && !n.contains(f) && words("$n $f") == want)
                }
                if (hits.size == 1) hits[0] else -1
            }
        } catch (e: Exception) { -1 }

        private const val FRESH = 15 * 60000L   // a PC that reported within 15 minutes is checking
    }

    // the app's colours (Theme.java) for Compose
    private val canvas = Color(Theme.CANVAS)
    private val surface = Color(Theme.SURFACE)
    private val mint = Color(Theme.MINT)
    private val onMint = Color(Theme.ON_MINT)
    private val text1 = Color(Theme.TEXT_PRIMARY)
    private val text2 = Color(Theme.TEXT_SECONDARY)
    private val danger = Color(Theme.DANGER)
    private val warning = Color(Theme.WARNING)

    /** Every MAC the monitoring saw (the agent PCs' network scans + the switches' MAC tables), from the cloud. */
    private fun loadDelta(pc: String, done: (List<MacDelta.Row>?, List<Pair<String, String>>) -> Unit) {
        val seen = mutableListOf<MacDelta.Seen>()
        val info = HashMap<String, AgInfo>()
        val scanNets = mutableListOf<String>()   // the networks the agents' scans covered (labels: "175.16.0.0/22", ranges)
        fun inf(id: String) = info.getOrPut(id) { AgInfo() }
        if (pc.isNotEmpty()) inf(pc)
        fun finish() {
            // \uD83D\uDEAB ignored MACs (orgs/{org}/macIgnore, set from the switch read on Windows / the web): not in the report at all
            seen.removeAll { MacDelta.key(it.mac) in macIgn }
            // the devices in the monitoring of this agent are seen too (their last check)
            devs.forEach { d -> if (d.s("mac").isNotEmpty() && d.s("site").startsWith("pc:") && (pc.isEmpty() || d.s("site") == "pc:" + pc)) inf(d.s("site").removePrefix("pc:")).monN++ }
            devs.forEach { d -> if (d.s("mac").isNotEmpty() && (pc.isEmpty() || d.s("site") == "pc:" + pc) && macK(d.s("mac")) !in macIgn)
                seen += MacDelta.Seen(d.s("mac"), if (d.s("check") == "fdb") "" else d.s("host"), d.title(), where = "\uD83D\uDEF0\uFE0F " + d.s("site").removePrefix("pc:"), at = d.n("at")) }
            // what identifies a MAC: the network table (owner, house), a client's card, a monitored device
            val net = HashMap<String, String>()
            netRecs.forEach { (k, d) -> net[k] = whoOf(d) }
            mapRecs.forEach { (k, d) -> net[k] = whoOf(d) }
            val alias = HashMap(macAlias)
            alias.forEach { (a, t) -> net[t]?.let { w -> net.putIfAbsent(a, w) } }
            val cards = HashMap<String, String>()
            try {
                val cs = Data.get(this)
                for (r in cs.rows.indices) { val n = cs.name(r); if (n.isBlank()) continue
                    for (k in MacDelta.macsIn(cs.rows[r].joinToString(" "))) cards.putIfAbsent(k, n) }
            } catch (e: Exception) { Err.log(e) }
            val mon = HashMap<String, String>()
            devs.forEach { d -> val k = macK(d.s("mac")); if (k.length == 12) mon.putIfAbsent(k, listOf(d.title(), d.s("client")).filter { it.isNotBlank() }.distinct().joinToString(" \u00B7 ")) }
            val rows = MacDelta.build(seen, net, cards, mon)
            deltaInfo = info.toSortedMap()
            // a confirmed other MAC of a router: seen = the router is seen; never listed itself as "not seen"
            val seenAliasTo = rows.mapNotNull { alias[it.key] }.toHashSet()
            val unseen = MacDelta.notSeen(net, rows).filter { (m, _) -> val k = MacDelta.key(m); k !in seenAliasTo && k !in alias && k !in macIgn }
            // why each one was not seen: another MAC of its router seen / its ping check / the switch read / inside or outside the scanned networks
            val seenKeys = rows.map { it.key }
            val fdbRead = info.values.any { it.fdbAt > 0 && it.fdbErr.isEmpty() && it.fdbN > 0 }
            val nets = scanNets.mapNotNull { MacDelta.netRange(it) }
            deltaWhy = unseen.associate { (m, _) ->
                val k = MacDelta.key(m); val r = nrOf(k); val ip = r?.let { recIp(it) } ?: ""
                val dev = devs.firstOrNull { d -> d.s("check") != "fdb" && (macK(d.s("mac")) == k || (ip.isNotEmpty() && d.s("host").trim() == ip)) && (pc.isEmpty() || d.s("site") == "pc:" + pc) }
                k to MacDelta.why(k, ip, MacDelta.nearSeen(k, seenKeys), dev?.s("st"), fdbRead, nets)
            }
            deltaNear = unseen.associate { (m, _) -> val k = MacDelta.key(m); k to (MacDelta.nearSeenKey(k, seenKeys) ?: "") }.filterValues { it.isNotEmpty() }
            done(rows, unseen)
        }
        // \uD83E\uDE7A\uD83D\uDCCB the devices behind a router / switch, from its last diagnosis (its device-list pages), up to 30 days old
        fun diags() {
            Cloud.col("routerDiag").whereGreaterThan("at", System.currentTimeMillis() - 30L * 86400000L).get().addOnSuccessListener { q ->
                val last = HashMap<String, DocumentSnapshot>()
                for (d in q.documents) {
                    if (pc.isNotEmpty() && d.s("pc") != pc) continue
                    val cl = ((d.get("data") as? Map<*, *>)?.get("admin") as? Map<*, *>)?.get("clients") as? List<*>
                    if (cl.isNullOrEmpty()) continue
                    val k = d.s("dev").ifEmpty { d.s("host") }
                    if ((last[k]?.n("at") ?: -1L) < d.n("at")) last[k] = d
                }
                for (d in last.values) {
                    val rk = macK(d.s("mac"))
                    val rw = nrOf(rk)?.let { whoOf(it) } ?: d.s("client")
                    val cl = ((d.get("data") as? Map<*, *>)?.get("admin") as? Map<*, *>)?.get("clients") as? List<*>
                    cl?.mapNotNull { it as? Map<*, *> }?.forEach { c -> if (c["self"] != true)
                        seen += MacDelta.Seen(c["mac"] as? String ?: "", c["ip"] as? String ?: "", c["name"] as? String ?: "",
                            where = "\uD83E\uDE7A \u05DE\u05D0\u05D7\u05D5\u05E8\u05D9 " + d.s("name").ifEmpty { d.s("host") } + " (" + d.s("host") + ")" +
                                ((c["port"] as? String)?.takeIf { it.isNotEmpty() }?.let { " \u00B7 \u05E4\u05D5\u05E8\u05D8 $it" } ?: ""), at = d.n("at"), behind = rw) }
                }
                finish()
            }.addOnFailureListener { finish() }
        }
        if (macIgnReg == null) macIgnReg = Cloud.col("macIgnore").addSnapshotListener { q, _ -> if (q != null) { val n = q.documents.map { it.id }.toHashSet(); if (n != macIgn) { macIgn = n; deltaReload++ } } }
        Cloud.col("monScans").get().addOnSuccessListener { sc ->
            for (d in sc.documents) {
                if (pc.isNotEmpty() && d.id != pc) continue   // one agent: its own scan only
                (d.get("nets") as? List<*>)?.forEach { n -> (n as? String)?.let { scanNets += it } }
                val at = d.n("at")
                val hs = (d.get("hosts") as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
                inf(d.id).apply { scanAt = at; scanN = hs.size; scanMac = hs.count { (it["mac"] as? String).orEmpty().isNotBlank() } }
                (d.get("hosts") as? List<*>)?.mapNotNull { it as? Map<*, *> }?.forEach { h ->
                    val mac = h["mac"] as? String ?: return@forEach
                    val ai = h["ai"] as? Map<*, *>
                    val ow = h["owner"] as? Map<*, *>
                    val owner = (ow?.get("dev") as? String)?.ifEmpty { null } ?: (ow?.get("name") as? String)?.ifEmpty { null } ?: ((h["switcher"] as? Map<*, *>)?.get("name") as? String) ?: ""
                    seen += MacDelta.Seen(mac, h["ip"] as? String ?: "", h["name"] as? String ?: "", h["vendor"] as? String ?: "",
                        listOfNotNull(ai?.get("label") as? String, ai?.get("model") as? String).filter { it.isNotEmpty() }.joinToString(" \u00B7 "), "\uD83D\uDD0D " + d.id, at, owner)
                }
            }
            Cloud.col("monFdb").get().addOnSuccessListener { fd ->
                for (d in fd.documents) {
                    if (pc.isNotEmpty() && d.id != pc) continue
                    val at = d.n("at"); val sw = d.s("swHost")
                    inf(d.id).apply { fdbAt = at; swHost = sw; fdbErr = d.s("err"); fdbN = (d.get("rows") as? List<*>)?.size ?: 0 }
                    (d.get("rows") as? List<*>)?.mapNotNull { it as? Map<*, *> }?.forEach { r ->
                        val vlan = r["vlan"]?.toString() ?: ""
                        seen += MacDelta.Seen(r["mac"] as? String ?: "", r["ip"] as? String ?: "", where = "\uD83D\uDD0C $sw \u00B7 " + T.t("\u05E4\u05D5\u05E8\u05D8") + " " + (r["port"] ?: "") +
                            (if (vlan.isNotEmpty() && vlan != "0") " \u00B7 VLAN $vlan" else ""), at = at,
                            port = (r["port"]?.toString() ?: "").let { if (it.isBlank()) "" else "$sw|$it" })
                    }
                }
                diags()
            }.addOnFailureListener { diags() }
        }.addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")); done(null, emptyList()) }
    }

    /** What the MAC delta of each agent PC is built from: its last scan, its last read of the switch, its monitored devices. */
    /** \u2754 why each network-table MAC was not seen (MacDelta.W_*), by MAC key */
    private var deltaWhy by mutableStateOf<Map<String, String>>(emptyMap())
    /** \uD83D\uDD0E the seen MAC closest to each unseen one (another interface of the same router?) */
    private var deltaNear by mutableStateOf<Map<String, String>>(emptyMap())
    /** \u2714 "it is the same router": the seen MAC becomes an alias of the table's MAC (not overwritten by the table's sync) */
    private fun aliasSave(seen: String, to: String, who: String) {
        val u = Cloud.user() ?: return
        Cloud.col("macAlias").document(seen).set(mapOf("to" to to, "who" to who, "by" to u.uid, "at" to System.currentTimeMillis()))
            .addOnSuccessListener { macAlias[seen] = to; toast("\u2714 " + MacDelta.pretty(seen) + " \u2192 " + who); deltaReload++ }
            .addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
    }
    /** An IP address written in a network-table record (e.g. horizen's "\u05D7\u05D5\u05E7\u05D9\u05EA" column) */
    private fun recIp(d: DocumentSnapshot): String {
        val re = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
        re.find(d.s("ip"))?.let { return it.value }
        (d.get("f") as? List<*>)?.forEach { x -> re.find(((x as? Map<*, *>)?.get("v") ?: "").toString())?.let { return it.value } }
        return ""
    }
    class AgInfo { var scanAt = 0L; var scanN = 0; var scanMac = 0; var fdbAt = 0L; var fdbN = 0; var swHost = ""; var fdbErr = ""; var monN = 0 }
    private var deltaInfo by mutableStateOf<Map<String, AgInfo>>(emptyMap())
    private var deltaReload by mutableStateOf(0)
    /** \uD83D\uDEAB Ignores / un-ignores MACs (orgs/{org}/macIgnore/{KEY}); the live listener reloads the report. */
    private fun macIgnoreSet(macs: List<String>, on: Boolean, note: String = "") {
        val uid = Cloud.user()?.uid ?: ""
        macs.map { MacDelta.key(it) }.filter { it.length == 12 }.forEach { k ->
            val ref = Cloud.col("macIgnore").document(k)
            val t = if (on) ref.set(mapOf("mac" to MacDelta.pretty(k), "note" to note.trim(), "by" to uid, "at" to System.currentTimeMillis())) else ref.delete()
            t.addOnSuccessListener { toast(if (on) "\uD83D\uDEAB " + T.t("\u05D4\u05D5\u05D7\u05E8\u05D2\u05D4") + " " + MacDelta.pretty(k) else "\u21A9 " + T.t("\u05D7\u05D6\u05E8\u05D4") + " " + MacDelta.pretty(k)) }
                .addOnFailureListener { e -> toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (e.message ?: "")) }
        }
    }
    /** \uD83D\uDEAB The ignored list: tick and undo. */
    private fun ignoredDialog() {
        Cloud.col("macIgnore").get().addOnSuccessListener { q ->
            val docs = q.documents.sortedByDescending { it.getLong("at") ?: 0L }
            if (docs.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA \u05DE\u05D5\u05D7\u05E8\u05D2\u05D5\u05EA")); return@addOnSuccessListener }
            val labels = docs.map { d -> (d.getString("mac") ?: MacDelta.pretty(d.id)) + (d.getString("note")?.takeIf { it.isNotBlank() }?.let { "  \u00B7  $it" } ?: "") }.toTypedArray()
            val chk = BooleanArray(docs.size)
            android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDEAB " + T.t("\u05DE\u05D5\u05D7\u05E8\u05D2\u05D5\u05EA \u2013 \u05E1\u05DE\u05DF \u05DC\u05D4\u05D7\u05D6\u05E8\u05D4") + " (${docs.size})")
                .setMultiChoiceItems(labels, chk) { _, i, v -> chk[i] = v }
                .setPositiveButton("\u21A9 " + T.t("\u05D1\u05D8\u05DC \u05D4\u05D7\u05E8\u05D2\u05D4")) { _, _ -> macIgnoreSet(docs.filterIndexed { i, _ -> chk[i] }.map { it.id }, false) }
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show()
        }.addOnFailureListener { e -> toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (e.message ?: "")) }
    }
    /** \uD83D\uDEAB The ignored MAC keys (orgs/{org}/macIgnore), kept live. */
    private var macIgn: Set<String> = emptySet()
    private var macIgnReg: com.google.firebase.firestore.ListenerRegistration? = null

    /** Asks an agent PC to scan now / read its switch now (it may be far away); the report reloads when the answer arrives (20 minutes at most). */
    private fun deltaAsk(id: String, fdb: Boolean) {
        val u = Cloud.user() ?: return
        val t = System.currentTimeMillis()
        val what = if (fdb) T.t("\u05E7\u05E8\u05D9\u05D0\u05EA \u05D4\u05E1\u05D5\u05D5\u05D9\u05E5'") else T.t("\u05D4\u05E1\u05E8\u05D9\u05E7\u05D4")
        val ref = Cloud.col(if (fdb) "monFdb" else "monScans").document(id)
        var reg: com.google.firebase.firestore.ListenerRegistration? = null
        val timeout = Runnable { reg?.remove(); toast("\u26A0\uFE0F $id " + T.t("\u05DC\u05D0 \u05E2\u05E0\u05D4 \u05EA\u05D5\u05DA 20 \u05D3\u05E7\u05D5\u05EA \u2013 On IT \u05DC-Windows \u05E6\u05E8\u05D9\u05DA \u05DC\u05E8\u05D5\u05E5 \u05E9\u05DD")) }
        val h = android.os.Handler(mainLooper)
        val listen = {
            reg = ref.addSnapshotListener { sn, _ ->
                if (sn != null && sn.n("at") >= t) { reg?.remove(); h.removeCallbacks(timeout); toast("\u2705 $what " + T.t("\u05D4\u05E1\u05EA\u05D9\u05D9\u05DE\u05D4 \u05D1-") + id); deltaReload++ }
            }
            h.postDelayed(timeout, 1_200_000L)
            toast("\u23F3 $what " + T.t("\u05D1-") + id + T.t("\u2026 (\u05E2\u05D3 \u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA; \u05D4\u05DE\u05D7\u05E9\u05D1 \u05E9\u05DD \u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05D9\u05D5\u05EA \u05D3\u05DC\u05D5\u05E7 \u05E2\u05DD On IT)"))
        }
        val fail = { e: Exception -> toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (e.message ?: "")) }
        if (fdb) ref.set(mapOf("ask" to t, "by" to u.uid), com.google.firebase.firestore.SetOptions.merge()).addOnSuccessListener { listen() }.addOnFailureListener { fail(it) }
        else Cloud.col("monReq").add(mapOf("by" to u.uid, "at" to t, "dev" to "scan", "kind" to "scan", "pc" to id)).addOnSuccessListener { listen() }.addOnFailureListener { fail(it) }
    }

    /** \u2753 The MAC delta: unidentified (default) / identified / in the network table but never seen; filter, copy, CSV. */
    @Composable
    private fun MacDeltaDialog() {
        val close = { delta = false }
        var rows by remember { mutableStateOf<List<MacDelta.Row>?>(null) }
        var unseen by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
        var whyF by remember { mutableStateOf("") }
        var tab by remember { mutableStateOf(0) }
        var q by remember { mutableStateOf("") }
        // randomized MACs (phones / laptops on Wi-Fi) never match a table: hidden by default, counted apart
        var noRandom by remember { mutableStateOf(true) }
        // \u2611\uFE0F multi-select: tick rows, then ignore them all (key -> note)
        var multi by remember { mutableStateOf(false) }
        val pick = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
        // which agent: the monitoring's chosen group ("pc:<name>"), changeable here; "" = all the agents
        var pc by remember { mutableStateOf(if (siteF.startsWith("pc:")) siteF.removePrefix("pc:") else "") }
        androidx.compose.runtime.LaunchedEffect(tab, pc) { pick.clear() }
        DisposableEffect(pc, deltaReload) { rows = null; loadDelta(pc) { r, u -> rows = r ?: emptyList(); unseen = u }; onDispose { } }
        val all = rows
        val un = all?.filter { !it.identified } ?: emptyList()
        val unRnd = un.count { it.random }; val byNear = all?.count { it.how == MacDelta.NEAR } ?: 0; val byPort = all?.count { it.how == MacDelta.PORT } ?: 0
        val idd = all?.filter { it.identified } ?: emptyList()
        val ql = q.trim().lowercase(); val qk = MonLogic.macQuery(q)?.uppercase() ?: macK(q)
        fun ok(r: MacDelta.Row) = (!noRandom || !r.random) && (ql.isEmpty() || (qk.length >= 4 && r.key.contains(qk)) ||
            (listOf(r.vendor, r.ai, r.who) + r.ips + r.names + r.wheres).any { it.lowercase().contains(ql) })
        val list = (if (tab == 0) un else idd).filter { ok(it) }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\u2753 " + T.t("MAC \u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD \u05DE\u05D5\u05DC \u05D4\u05E1\u05E8\u05D9\u05E7\u05D4")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Picker("\uD83D\uDDA5\uFE0F " + T.t("\u05E1\u05D5\u05DB\u05DF"), listOf("" to T.t("\u05DB\u05DC \u05D4\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD")) + agents.map { it.id to "\uD83D\uDDA5\uFE0F " + it.id }, pc) { pc = it }
                    // what the report is built from, per agent, with scan now / read the switch now (also on a far-away agent)
                    deltaInfo.forEach { (id, i) ->
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = surface)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("\uD83D\uDDA5\uFE0F $id", color = text1, fontWeight = FontWeight.Bold)
                                Text("\uD83D\uDD0D " + T.t("\u05E1\u05E8\u05D9\u05E7\u05D4:") + " " + (if (i.scanAt > 0) hm(i.scanAt) + " \u00B7 ${i.scanN} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD,") + " ${i.scanMac} " + T.t("\u05E2\u05DD MAC") else T.t("\u05D0\u05D9\u05DF \u05E1\u05E8\u05D9\u05E7\u05D4")),
                                    color = if (i.scanAt > 0) text2 else warning, fontSize = 13.sp)
                                Text("\uD83D\uDD0C " + T.t("\u05E1\u05D5\u05D5\u05D9\u05E5':") + " " + (if (i.fdbAt > 0) i.swHost + " \u00B7 " + hm(i.fdbAt) + " \u00B7 ${i.fdbN} " + T.t("\u05DB\u05EA\u05D5\u05D1\u05D5\u05EA") + (if (i.fdbErr.isNotEmpty()) " \u00B7 \u26A0\uFE0F " + i.fdbErr else "")
                                    else if (i.swHost.isNotEmpty()) i.swHost + " \u00B7 " + T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E7\u05E8\u05D0") else T.t("\u05DC\u05D0 \u05D4\u05D5\u05D2\u05D3\u05E8")),
                                    color = if (i.fdbAt > 0 && i.fdbErr.isEmpty() && i.fdbN > 0) text2 else warning, fontSize = 13.sp)
                                Text("\uD83D\uDEF0\uFE0F " + T.t("\u05D1\u05E0\u05D9\u05D8\u05D5\u05E8:") + " ${i.monN} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E2\u05DD MAC"), color = text2, fontSize = 13.sp)
                                if (i.scanAt == 0L && i.fdbN == 0 && i.monN > 0) Text("\u26A0\uFE0F " + T.t("\u05D4\u05D3\u05D5\u05D7 \u05E9\u05DC \u05D4\u05E1\u05D5\u05DB\u05DF \u05D4\u05D6\u05D4 \u05D1\u05E0\u05D5\u05D9 \u05E8\u05E7 \u05DE\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05D1\u05E0\u05D9\u05D8\u05D5\u05E8 \u2013 \u05D0\u05D9\u05DF \u05E1\u05E8\u05D9\u05E7\u05D4 \u05D5\u05D0\u05D9\u05DF \u05D8\u05D1\u05DC\u05EA MAC \u05DE\u05D4\u05E1\u05D5\u05D5\u05D9\u05E5', \u05D5\u05DC\u05DB\u05DF \"\u05D1\u05D8\u05D1\u05DC\u05D4 \u05D5\u05DC\u05D0 \u05E0\u05E8\u05D0\u05D5\" = \u05DE\u05D4 \u05E9\u05DC\u05D0 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8. \u05DC\u05D5\u05D7\u05E6\u05D9\u05DD \uD83D\uDD0D \u05D5-\uD83D\uDD0C."), color = warning, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { deltaAsk(id, false) }, Modifier.weight(1f)) { Text("\uD83D\uDD0D " + T.t("\u05E1\u05E8\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), color = text1, fontSize = 13.sp) }
                                    OutlinedButton(onClick = {
                                        if (i.swHost.isEmpty()) toast(T.t("\u05DC\u05E1\u05D5\u05DB\u05DF \u05D4\u05D6\u05D4 \u05DC\u05D0 \u05DE\u05D5\u05D2\u05D3\u05E8 \u05E1\u05D5\u05D5\u05D9\u05E5' \u2013 \u05DE\u05D2\u05D3\u05D9\u05E8\u05D9\u05DD \u05D1-On IT \u05DC-Windows: \u05E0\u05D9\u05D8\u05D5\u05E8 \u2190 \uD83D\uDD0C MAC \u05D1\u05E1\u05D5\u05D5\u05D9\u05E5' (\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4-Forti \u05D5-community \u05E9\u05DC SNMP)"))
                                        else deltaAsk(id, true)
                                    }, Modifier.weight(1f)) { Text("\uD83D\uDD0C " + T.t("\u05E7\u05E8\u05D0 \u05D0\u05EA \u05D4\u05E1\u05D5\u05D5\u05D9\u05E5'"), color = text1, fontSize = 13.sp) }
                                }
                            }
                        }
                    }
                    if (all == null) { Text("\u23F3 " + T.t("\u05D0\u05D5\u05E1\u05E3 \u05D0\u05EA \u05D4\u05E1\u05E8\u05D9\u05E7\u05D5\u05EA \u05D5\u05D0\u05EA \u05D8\u05D1\u05DC\u05D0\u05D5\u05EA \u05D4-MAC \u05DE\u05D4\u05E1\u05D5\u05D5\u05D9\u05E6'\u05D9\u05DD\u2026"), color = text2); return@Column }
                    Text(T.t("\u05E0\u05E8\u05D0\u05D5") + " ${all.size} " + T.t("\u05DB\u05EA\u05D5\u05D1\u05D5\u05EA") + " \u00B7 \u2705 ${idd.size} " + T.t("\u05DE\u05D6\u05D5\u05D4\u05D5\u05EA") + " \u00B7 \u2753 ${un.size - unRnd} " + T.t("\u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D5\u05EA") +
                        (if (unRnd > 0) " \u00B7 \uD83C\uDFB2 $unRnd " + T.t("\u05D0\u05E7\u05E8\u05D0\u05D9\u05D5\u05EA") else "") +
                        (if (unseen.isNotEmpty()) " \u00B7 \uD83D\uDCE1 ${unseen.size} " + T.t("\u05D1\u05D8\u05D1\u05DC\u05D4 \u05D5\u05DC\u05D0 \u05E0\u05E8\u05D0\u05D5") else ""), color = text1, fontWeight = FontWeight.Bold)
                    if (all.isEmpty()) Text(T.t("\u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05E1\u05E8\u05D9\u05E7\u05D4 \u05E2\u05DD \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA MAC. \u05DE\u05E8\u05D9\u05E6\u05D9\u05DD \uD83D\uDD0D \u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA \u05DE\u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF, \u05D0\u05D5 \uD83D\uDD0C \u05E7\u05E8\u05D9\u05D0\u05EA \u05D8\u05D1\u05DC\u05EA MAC \u05DE\u05D4\u05E1\u05D5\u05D5\u05D9\u05E5' (On IT \u05DC-Windows) \u2013 \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05E8\u05D5\u05D0\u05D4 MAC."), color = warning, fontSize = 13.sp)
                    if (byNear + byPort > 0) Text("\uD83E\uDDE9 " + T.t("\u05E9\u05D5\u05D9\u05DB\u05D5 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA:") +
                        (if (byNear > 0) " \uD83D\uDD0E $byNear " + T.t("\u05DC\u05E4\u05D9 MAC \u05E9\u05DB\u05DF") else "") + (if (byPort > 0) " \u00B7 \uD83D\uDD0C $byPort " + T.t("\u05DC\u05E4\u05D9 \u05E4\u05D5\u05E8\u05D8 \u05D1\u05E1\u05D5\u05D5\u05D9\u05E5'") else ""),
                        color = text2, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("\u2753 ${if (noRandom) un.size - unRnd else un.size}", "\u2705 ${idd.size}", "\uD83D\uDCE1 ${unseen.size}").forEachIndexed { i, l ->
                            if (tab == i) Button(onClick = { }, Modifier.weight(1f)) { Text(l, fontSize = 14.sp) }
                            else OutlinedButton(onClick = { tab = i }, Modifier.weight(1f)) { Text(l, color = text1, fontSize = 14.sp) }
                        }
                    }
                    Text(when (tab) { 0 -> T.t("\u05E0\u05E8\u05D0\u05D5 \u05D1\u05E1\u05E8\u05D9\u05E7\u05D4 / \u05D1\u05E1\u05D5\u05D5\u05D9\u05E5' \u05D5\u05D0\u05D9\u05DF \u05DC\u05D4\u05DD \u05D6\u05D9\u05D4\u05D5\u05D9: \u05DC\u05D0 \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA, \u05DC\u05D0 \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u05DC\u05E7\u05D5\u05D7 \u05D5\u05DC\u05D0 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8")
                        1 -> T.t("\u05DE\u05D6\u05D5\u05D4\u05D5\u05EA \u2013 \u05D5\u05DE\u05D0\u05D9\u05E4\u05D4 \u05D4\u05D6\u05D9\u05D4\u05D5\u05D9"); else -> (if (pc.isNotEmpty()) "\u26A0\uFE0F \u05E8\u05E7 \u05D4\u05E1\u05E8\u05D9\u05E7\u05D5\u05EA \u05E9\u05DC $pc \u2013 \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4 \u05DE\u05D5\u05DC \u05DB\u05DC \u05D4\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD \u05D1\u05D5\u05D7\u05E8\u05D9\u05DD \"\u05DB\u05DC \u05D4\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD\". " else "") + T.t("\u05E8\u05E9\u05D5\u05DE\u05D5\u05EA \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA \u05D5\u05DC\u05D0 \u05E0\u05E8\u05D0\u05D5 \u05D1\u05D0\u05E3 \u05E1\u05E8\u05D9\u05E7\u05D4 (\u05DB\u05D1\u05D5\u05D9\u05D5\u05EA / \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8\u05D5\u05EA / \u05DC\u05D0 \u05E0\u05E1\u05E8\u05E7\u05D5)") }, color = text2, fontSize = 12.sp)
                    // \u2611\uFE0F multi-select bar: select the shown rows / ignore the ticked ones
                    val vis: List<Pair<String, String>> = if (tab < 2) list.take(300).map { it.key to ((it.ips.firstOrNull() ?: "") + " " + it.wheres.firstOrNull().orEmpty()) }
                        else unseen.filter { whyF.isEmpty() || deltaWhy[MacDelta.key(it.first)] == whyF }.take(400).map { MacDelta.key(it.first) to it.second.substringBefore(" \u00B7 \uD83D\uDD0E").trim() }
                    if (!multi) TextButton(onClick = { multi = true }) { Text("\u2611\uFE0F " + T.t("\u05D1\u05D7\u05D9\u05E8\u05D4 \u05DE\u05E8\u05D5\u05D1\u05D4"), color = text1, fontSize = 14.sp) }
                    else Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { if (vis.all { pick.containsKey(it.first) }) vis.forEach { pick.remove(it.first) } else vis.forEach { pick[it.first] = it.second } }, Modifier.weight(1f)) {
                            Text(if (vis.isNotEmpty() && vis.all { pick.containsKey(it.first) }) T.t("\u05E0\u05E7\u05D4") else T.t("\u05E1\u05DE\u05DF \u05D4\u05DB\u05DC") + " (${vis.size})", color = text1, fontSize = 13.sp, maxLines = 1) }
                        Button(onClick = { val ks = pick.toMap(); if (ks.isEmpty()) toast(T.t("\u05DC\u05D0 \u05E1\u05D5\u05DE\u05E0\u05D4 \u05D0\u05E3 \u05DB\u05EA\u05D5\u05D1\u05EA")) else { ks.forEach { (k, n) -> macIgnoreSet(listOf(k), true, n) }; pick.clear(); multi = false } },
                            Modifier.weight(1f)) { Text("\uD83D\uDEAB " + T.t("\u05D4\u05D7\u05E8\u05D2") + " (${pick.size})", fontSize = 13.sp, maxLines = 1) }
                        TextButton(onClick = { pick.clear(); multi = false }) { Text("\u2716", color = text2) }
                    }
                    if (tab < 2) {
                        OutlinedTextField(q, { q = it }, label = { Text("\uD83D\uDD0E " + T.t("MAC / IP / \u05D9\u05E6\u05E8\u05DF / \u05E4\u05D5\u05E8\u05D8")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { noRandom = !noRandom }) {
                            Checkbox(noRandom, null); Text(T.t("\u05D1\u05DC\u05D9 MAC \u05D0\u05E7\u05E8\u05D0\u05D9 (\u05D8\u05DC\u05E4\u05D5\u05E0\u05D9\u05DD) \u2013") + " ${(if (tab == 0) un else idd).count { it.random }}", color = text1, fontSize = 13.sp)
                        }
                        list.take(300).forEach { r ->
                            Card(Modifier.fillMaxWidth().clickable {
                                if (multi) { if (pick.containsKey(r.key)) pick.remove(r.key) else pick[r.key] = (r.ips.firstOrNull() ?: "") + " " + r.wheres.firstOrNull().orEmpty(); return@clickable }
                                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("MAC", r.mac)); toast("\uD83D\uDCCB " + r.mac)
                            }, colors = CardDefaults.cardColors(containerColor = surface)) {
                                Column(Modifier.padding(10.dp)) {
                                    if (multi) Checkbox(pick.containsKey(r.key), { v -> if (v) pick[r.key] = (r.ips.firstOrNull() ?: "") + " " + r.wheres.firstOrNull().orEmpty() else pick.remove(r.key) })
                                    Text("\u200E" + r.mac + "\u200F" + (if (r.ips.isNotEmpty()) "  \u00B7  \u200E" + r.ips.take(3).joinToString(", ") + (if (r.ips.size > 3) " \u2026 +" + (r.ips.size - 3) else "") + "\u200F" else ""), color = text1, fontWeight = FontWeight.Bold)
                                    if (r.identified) Text("\uD83D\uDC64 " + r.who + "  \u00B7  " + MacDelta.howHe(r.how), color = mint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    if (r.ips.size in 1 until MacDelta.PROXY_IPS && MacDelta.ipN(r.ips[0]) != null) OutlinedButton(onClick = { diagMac(pc, r.mac, r.ips[0], r.who.ifEmpty { r.names.firstOrNull() ?: "" }) },
                                        Modifier.fillMaxWidth().heightIn(min = 46.dp)) { Text("\uD83E\uDE7A " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E0\u05EA\u05D1 \u2013 \u05DE\u05D9 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5"), color = text1, fontSize = 14.sp, maxLines = 1) }
                                    if (macAlias.containsKey(r.key)) TextButton(onClick = {
                                        Cloud.col("macAlias").document(r.key).delete().addOnSuccessListener { macAlias.remove(r.key); toast("\u2716 \u05D4\u05E9\u05D9\u05D5\u05DA \u05D1\u05D5\u05D8\u05DC"); deltaReload++ }
                                    }) { Text("\u2714 \u05DB\u05EA\u05D5\u05D1\u05EA \u05E0\u05D5\u05E1\u05E4\u05EA \u05E9\u05DC \u05D4\u05E0\u05EA\u05D1 (\u05D0\u05D5\u05E9\u05E8\u05D4) \u00B7 \u2716 \u05D1\u05D8\u05DC", color = text2, fontSize = 12.sp) }
                                    val info = listOf(r.names.joinToString(", "), r.vendor.let { if (it.isEmpty()) "" else "\uD83C\uDFF7\uFE0F $it" }, r.ai.let { if (it.isEmpty()) "" else "\uD83E\uDD16 $it" }).filter { it.isNotEmpty() }
                                    if (info.isNotEmpty()) Text(info.joinToString("  \u00B7  "), color = text2, fontSize = 12.sp)
                                    Text(r.wheres.joinToString("  |  ") + (if (r.at > 0) "  \u00B7  " + hm(r.at) else ""), color = text2, fontSize = 12.sp)
                                    if (r.random) Text("\uD83C\uDFB2 " + T.t("MAC \u05D0\u05E7\u05E8\u05D0\u05D9 \u2013 \u05DB\u05E0\u05E8\u05D0\u05D4 \u05D8\u05DC\u05E4\u05D5\u05DF / \u05DE\u05D7\u05E9\u05D1 \u05E0\u05D9\u05D9\u05D3 \u05D1-Wi-Fi; \u05DE\u05E9\u05EA\u05E0\u05D4 \u05D5\u05DC\u05D0 \u05D9\u05D5\u05E4\u05D9\u05E2 \u05D1\u05D8\u05D1\u05DC\u05D4"), color = warning, fontSize = 12.sp)
                                    TextButton(onClick = { macIgnoreSet(listOf(r.mac), true, (r.ips.firstOrNull() ?: "") + " " + r.wheres.firstOrNull().orEmpty()) }) {
                                        Text("\uD83D\uDEAB " + T.t("\u05D4\u05D7\u05E8\u05D2 \u2013 \u05DC\u05D0 \u05DC\u05D4\u05E6\u05D9\u05D2 \u05D9\u05D5\u05EA\u05E8"), color = text2, fontSize = 13.sp) }
                                }
                            }
                        }
                        if (list.size > 300) Text("\u2026 " + T.t("\u05D5\u05E2\u05D5\u05D3") + " ${list.size - 300} " + T.t("\u2013 \u05D4\u05DB\u05D5\u05DC \u05D1\u05E7\u05D5\u05D1\u05E5 \u05D4-CSV"), color = text2)
                    } else {
                        // \u2754 why not seen: a count per reason (tap = only those), then each with its reason
                        val counts = MacDelta.WHY_ORDER.map { w -> w to unseen.count { deltaWhy[MacDelta.key(it.first)] == w } }.filter { it.second > 0 }
                        Text("\u2754 " + T.t("\u05DC\u05DE\u05D4 \u05DC\u05D0 \u05E0\u05E8\u05D0\u05D5") + (if (whyF.isNotEmpty()) " \u00B7 " + T.t("\u05E0\u05D2\u05D9\u05E2\u05D4 \u05E9\u05D5\u05D1 \u05DE\u05D1\u05D8\u05DC\u05EA \u05D0\u05EA \u05D4\u05E1\u05D9\u05E0\u05D5\u05DF") else ""), color = mint, fontWeight = FontWeight.Bold)
                        counts.forEach { (w, n) ->
                            Text((if (whyF == w) "\u25B6 " else "") + MacDelta.whyHe(w) + " \u2013 " + n, color = text1, fontSize = 13.sp,
                                fontWeight = if (whyF == w) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.fillMaxWidth().clickable { whyF = if (whyF == w) "" else w }.padding(vertical = 4.dp))
                        }
                        // \uD83D\uDCE1 one card per table MAC: the owner, the table's MAC (+ its IP), why not seen, and the seen MAC to compare with
                        unseen.filter { whyF.isEmpty() || deltaWhy[MacDelta.key(it.first)] == whyF }.take(400).forEach { (m, o) ->
                            val k = MacDelta.key(m); val w = deltaWhy[k]
                            val who = o.substringBefore(" \u00B7 \uD83D\uDD0E").trim()
                            val ip = nrOf(k)?.let { recIp(it) } ?: ""
                            Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = surface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (w == MacDelta.W_NEAR) mint else text2.copy(alpha = 0.35f))) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (multi) Checkbox(pick.containsKey(k), { v -> if (v) pick[k] = who else pick.remove(k) })
                                    Text("\uD83D\uDC64 " + who.ifEmpty { "?" }, color = text1, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Text(T.t("\u05D1\u05D8\u05D1\u05DC\u05D4") + ":  \u200E" + m + (if (ip.isNotEmpty()) "  \u00B7  $ip" else "") + "\u200F",
                                        color = text1, fontSize = 15.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                                    if (w != null) Text(MacDelta.whyHe(w), color = when (w) { MacDelta.W_DOWN, MacDelta.W_SWITCH -> danger; MacDelta.W_INSCAN, MacDelta.W_OUT -> warning; MacDelta.W_UP, MacDelta.W_NEAR -> mint; else -> text2 }, fontSize = 13.sp)
                                    val nk = deltaNear[k]
                                    if (nk != null && w == MacDelta.W_NEAR) {
                                        // the seen MAC to compare with: its address, IP, name, maker and where it was seen
                                        val sr = rows?.firstOrNull { it.key == nk }
                                        androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp), color = text2.copy(alpha = 0.35f))
                                        Text(T.t("\u05E0\u05E8\u05D0\u05EA\u05D4") + ":  \u200E" + MacDelta.pretty(nk) + (sr?.ips?.firstOrNull()?.let { "  \u00B7  $it" } ?: "") + "\u200F",
                                            color = mint, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                                        if (sr != null) {
                                            val det = listOf(sr.names.joinToString(", "), sr.vendor.let { if (it.isEmpty()) "" else "\uD83C\uDFF7\uFE0F $it" },
                                                if (sr.identified) "\uD83D\uDC64 " + sr.who else "").filter { it.isNotEmpty() }
                                            if (det.isNotEmpty()) Text(det.joinToString("  \u00B7  "), color = text2, fontSize = 12.sp)
                                            if (sr.wheres.isNotEmpty()) Text(sr.wheres.joinToString("  |  ") + (if (sr.at > 0) "  \u00B7  " + hm(sr.at) else ""), color = text2, fontSize = 12.sp)
                                        }
                                        OutlinedButton(onClick = { aliasSave(nk, k, who) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                            Text("\u2714 " + T.t("\u05D6\u05D4 \u05D0\u05D5\u05EA\u05D5 \u05E0\u05EA\u05D1"), color = mint, fontSize = 15.sp, maxLines = 1) }
                                    }
                                    TextButton(onClick = { macIgnoreSet(listOf(m), true, who) }) {
                                        Text("\uD83D\uDEAB " + T.t("\u05D4\u05D7\u05E8\u05D2 \u2013 \u05DC\u05D0 \u05DC\u05D4\u05E6\u05D9\u05D2 \u05D9\u05D5\u05EA\u05E8"), color = text2, fontSize = 13.sp) }
                                    val dip = ip.ifEmpty { if (nk != null) rows?.firstOrNull { it.key == nk }?.ips?.firstOrNull() ?: "" else "" }
                                    if (MacDelta.ipN(dip) != null) OutlinedButton(onClick = { diagMac(pc, m, dip, who) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                        Text("\uD83E\uDE7A " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E0\u05EA\u05D1 \u2013 \u05DE\u05D9 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5"), color = text1, fontSize = 14.sp, maxLines = 1) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val rs = rows ?: return@Button
                    try {
                        val dir = java.io.File(cacheDir, "share"); dir.mkdirs()
                        val f = java.io.File(dir, "mac-delta.csv")
                        val shown = if (tab == 2) emptyList() else list
                        f.writeText(MacDelta.csv(shown, if (tab == 2 || shown.isEmpty()) unseen else emptyList(), { deltaWhy[it] ?: "" }) { hm(it) }, Charsets.UTF_8)
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, FilesProvider.uriFor(f))
                            .putExtra(Intent.EXTRA_SUBJECT, T.t("\u05D3\u05D5\u05D7 MAC \u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), T.t("\u05E9\u05EA\u05E3 \u05D0\u05EA \u05D4\u05D3\u05D5\u05D7")))
                    } catch (e: Exception) { toast(e.message ?: "") }
                    if (rs.isEmpty()) toast(T.t("\u05D0\u05D9\u05DF \u05E0\u05EA\u05D5\u05E0\u05D9\u05DD"))
                }) { Text("\uD83D\uDCE4 CSV") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val l = if (tab < 2) list else unseen.map { (m, o) -> MacDelta.Row(MacDelta.key(m), m, emptyList(), emptyList(), "", "", emptyList(), 0L, MacDelta.NET, o, MacDelta.random(MacDelta.key(m))) }
                        if (l.isEmpty()) toast(T.t("\u05D0\u05D9\u05DF \u05E9\u05D5\u05E8\u05D5\u05EA")) else toAccess(l, tab)
                    }) { Text("\uD83D\uDCBE Access") }
                    TextButton(onClick = { ignoredDialog() }) { Text("\uD83D\uDEAB ${macIgn.size}") }
                    TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) }
                }
            }
        )
    }

    // ------------------------------------------------------------------ \uD83D\uDCBE the report into a table in an Access file (built the first time)
    private val ACC_COLS = listOf(AccessTable.Col("MAC", "TEXT", 17), AccessTable.Col("IP", "TEXT", 100), AccessTable.Col("\u05E9\u05DD_\u05D1\u05E8\u05E9\u05EA", "TEXT", 255),
        AccessTable.Col("\u05D9\u05E6\u05E8\u05DF", "TEXT", 255), AccessTable.Col("\u05D6\u05D9\u05D4\u05D5\u05D9_AI", "TEXT", 255), AccessTable.Col("\u05D0\u05D9\u05E4\u05D4_\u05E0\u05E8\u05D0\u05D4", "MEMO", 0), AccessTable.Col("\u05E0\u05E8\u05D0\u05D4_\u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4", "DATE", 0),
        AccessTable.Col("MAC_\u05D0\u05E7\u05E8\u05D0\u05D9", "BOOL", 0), AccessTable.Col("\u05DE\u05D6\u05D5\u05D4\u05D4", "BOOL", 0), AccessTable.Col("\u05E9\u05DC_\u05DE\u05D9", "TEXT", 255), AccessTable.Col("\u05DE\u05E7\u05D5\u05E8_\u05D6\u05D9\u05D4\u05D5\u05D9", "TEXT", 50),
        AccessTable.Col("\u05D1\u05D3\u05D5\u05D7_\u05D4\u05D0\u05D7\u05E8\u05D5\u05DF", "BOOL", 0), AccessTable.Col("\u05E2\u05D5\u05D3\u05DB\u05DF", "DATE", 0))
    private class AccJob(val rows: List<Array<Any?>>, val table: String, val replace: Boolean)
    private var accJob: AccJob? = null
    private val REQ_ACC = 7301

    private fun toAccess(list: List<MacDelta.Row>, tab: Int) {
        val sp = getSharedPreferences("mon", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val rows = list.map { r -> arrayOf<Any?>(r.mac, r.ips.joinToString(", "), r.names.joinToString(", "), r.vendor, r.ai,
            if (tab == 2) T.t("\u05DC\u05D0 \u05E0\u05E8\u05D0\u05D4 \u05D1\u05E1\u05E8\u05D9\u05E7\u05D4 / \u05D1\u05E1\u05D5\u05D5\u05D9\u05E5'") else r.wheres.joinToString(" | "), r.at, r.random, r.identified, r.who, MacDelta.howHe(r.how), tab != 2, now) }
        val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(Ui.dp(this@MonitorActivity, 20f), Ui.dp(this@MonitorActivity, 8f), Ui.dp(this@MonitorActivity, 20f), 0) }
        val name = android.widget.EditText(this).apply { setText(sp.getString("acc_table_$tab", arrayOf("MAC_\u05DC\u05D0_\u05DE\u05D6\u05D5\u05D4\u05D9\u05DD", "MAC_\u05DE\u05D6\u05D5\u05D4\u05D9\u05DD", "MAC_\u05D1\u05D8\u05D1\u05DC\u05D4_\u05D5\u05DC\u05D0_\u05E0\u05E8\u05D0\u05D5")[tab.coerceIn(0, 2)])); setSingleLine(true) }
        box.addView(android.widget.TextView(this).apply { text = T.t("\u05E9\u05DD \u05D4\u05D8\u05D1\u05DC\u05D4") })
        box.addView(name)
        val replace = android.widget.CheckBox(this).apply { text = T.t("\u05D4\u05D7\u05DC\u05E4\u05D4 \u2013 \u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA \u05DB\u05DC \u05D4\u05E9\u05D5\u05E8\u05D5\u05EA \u05D1\u05D8\u05D1\u05DC\u05D4 \u05D5\u05DC\u05DB\u05EA\u05D5\u05D1 \u05DE\u05D7\u05D3\u05E9 (\u05D1\u05DC\u05D9 \u05E1\u05D9\u05DE\u05D5\u05DF: \u05E2\u05D3\u05DB\u05D5\u05DF \u05DC\u05E4\u05D9 MAC, \u05E9\u05D5\u05DE\u05E8 \u05E2\u05DE\u05D5\u05D3\u05D5\u05EA \u05D5\u05E9\u05D5\u05E8\u05D5\u05EA \u05E9\u05D4\u05D5\u05E1\u05E4\u05EA)") }
        box.addView(replace)
        box.addView(android.widget.TextView(this).apply { text = T.t("\u05D1\u05E4\u05E2\u05DD \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4 \u05D4\u05D8\u05D1\u05DC\u05D4 \u05E0\u05D1\u05E0\u05D9\u05EA \u05DC\u05D1\u05D3 (MAC \u05DE\u05E4\u05EA\u05D7 \u05E8\u05D0\u05E9\u05D9). \u05D4\u05E7\u05D5\u05D1\u05E5: .accdb / .mdb \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF \u05D0\u05D5 \u05D1\u05E2\u05E0\u05DF (Drive / OneDrive). \u05D0\u05DD Access \u05E4\u05EA\u05D5\u05D7 \u05E2\u05DC\u05D9\u05D5 \u05D1\u05DE\u05D7\u05E9\u05D1 \u2013 \u05DC\u05E1\u05D2\u05D5\u05E8 \u05E7\u05D5\u05D3\u05DD."); textSize = 12f })
        val last = sp.getString("acc_uri", "") ?: ""
        val b = android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDCBE ${rows.size} " + T.t("\u05E9\u05D5\u05E8\u05D5\u05EA \u05DC\u05D8\u05D1\u05DC\u05D4 \u05D1-Access")).setView(box)
        fun go(pickNew: Boolean) {
            val t = name.text.toString().trim().replace(Regex("[\\[\\]!.`]"), "_")
            if (t.isEmpty()) { toast(T.t("\u05E9\u05DD \u05D8\u05D1\u05DC\u05D4")); return }
            sp.edit().putString("acc_table_$tab", t).apply()
            accJob = AccJob(rows, t, replace.isChecked)
            if (!pickNew && last.isNotEmpty()) { accWrite(android.net.Uri.parse(last)); return }
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/msaccess", "application/x-msaccess", "application/vnd.ms-access", "application/octet-stream", "*/*"))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_ACC)
            } catch (e: Exception) { toast(e.message ?: "") }
        }
        if (last.isNotEmpty()) b.setPositiveButton(T.t("\uD83D\uDCBE \u05DC\u05D0\u05D5\u05EA\u05D5 \u05E7\u05D5\u05D1\u05E5")) { _, _ -> go(false) }.setNeutralButton(T.t("\uD83D\uDCC2 \u05E7\u05D5\u05D1\u05E5 \u05D0\u05D7\u05E8")) { _, _ -> go(true) }
        else b.setPositiveButton(T.t("\uD83D\uDCC2 \u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5 Access")) { _, _ -> go(true) }
        b.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
    }

    @Deprecated("startActivityForResult")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == REQ_NETT && res == RESULT_OK && data?.data != null) {   // \uD83D\uDCE1 the network table's file
            val u = data.data!!
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { Err.log(e) }
            netFileChosen?.invoke(u.toString()) ?: NetTablePhone.set(this, u.toString(), "", "")
            return
        }
        if (req == REQ_RMAP && res == RESULT_OK && data != null) {
            val us = ArrayList<android.net.Uri>()
            data.clipData?.let { cd -> for (i in 0 until cd.itemCount) us += cd.getItemAt(i).uri } ?: data.data?.let { us += it }
            us.forEach { try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { Err.log(e) } }
            RouterMapPhone.setFiles(this, RouterMapPhone.files(this) + us.map { it.toString() })
            rmapFilesChanged?.invoke() ?: RouterMapPhone.sync(this, true) { m -> runOnUiThread { if (m.isNotEmpty()) toast(m) } }
            return
        }
        if (req != REQ_ACC || res != RESULT_OK) return
        val u = data?.data ?: return
        try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (e: Exception) { Err.log(e) }
        getSharedPreferences("mon", MODE_PRIVATE).edit().putString("acc_uri", u.toString()).apply()
        accWrite(u)
    }

    /** Copies the file here, writes the table (Jackcess), and copies it back over the original. */
    private fun accWrite(u: android.net.Uri) {
        val job = accJob ?: return
        accJob = null
        val pd = android.app.ProgressDialog.show(this, null, T.t("\u05DB\u05D5\u05EA\u05D1 \u05DC-Access\u2026"), true, false)
        Thread {
            var msg: String
            try {
                val tmp = java.io.File(cacheDir, "acc-" + System.currentTimeMillis() + ".accdb")
                contentResolver.openInputStream(u).use { i -> tmp.outputStream().use { o -> i!!.copyTo(o) } }
                val r = AccessTable.write(tmp, job.table, ACC_COLS, "MAC", "\u05D1\u05D3\u05D5\u05D7_\u05D4\u05D0\u05D7\u05E8\u05D5\u05DF", job.rows, job.replace)
                contentResolver.openOutputStream(u, "wt").use { o -> tmp.inputStream().use { i -> i.copyTo(o!!) } }
                tmp.delete()
                msg = "\u2705 " + (if (r.created) T.t("\u05D4\u05D8\u05D1\u05DC\u05D4 \u05E0\u05D1\u05E0\u05EA\u05D4 \u05D5") else "") + T.t("\u05E0\u05DB\u05EA\u05D1\u05D5") + " ${r.inserted} " + T.t("\u05E9\u05D5\u05E8\u05D5\u05EA \u05D7\u05D3\u05E9\u05D5\u05EA") +
                    (if (r.updated > 0) " " + T.t("\u05D5\u05E2\u05D5\u05D3\u05DB\u05E0\u05D5") + " ${r.updated}" else "") + "\n" + job.table
            } catch (e: SecurityException) {
                getSharedPreferences("mon", MODE_PRIVATE).edit().remove("acc_uri").apply()
                msg = T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05E7\u05D5\u05D1\u05E5 \u2013 \u05D1\u05D7\u05E8 \u05D0\u05D5\u05EA\u05D5 \u05E9\u05D5\u05D1 (\uD83D\uDCC2 \u05E7\u05D5\u05D1\u05E5 \u05D0\u05D7\u05E8)")
            } catch (e: Exception) {
                msg = T.t("\u05D4\u05DB\u05EA\u05D9\u05D1\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + (e.message ?: e.javaClass.simpleName)
            }
            runOnUiThread {
                pd.dismiss()
                android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDCBE Access").setMessage(msg).setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show()
            }
        }.start()
    }

    /** \uD83D\uDCF2 Who is told when a device disconnects / comes back: the managers (push), the client (WhatsApp, by the bot), or both. */
    private val NOTIFY get() = listOf("me" to "\uD83D\uDD14 " + T.t("\u05E8\u05E7 \u05D0\u05DC\u05D9\u05D9 (\u05D4\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD)"), "client" to "\uD83D\uDCF2 " + T.t("\u05E8\u05E7 \u05DC\u05DC\u05E7\u05D5\u05D7 (\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"), "both" to "\uD83D\uDD14\uD83D\uDCF2 " + T.t("\u05DC\u05E9\u05E0\u05D9\u05E0\u05D5"))
    private fun DocumentSnapshot.notify(): String = getString("notify")?.ifEmpty { null } ?: if (getBoolean("tellClient") == true) "both" else "me"
    private var notifying by mutableStateOf(false)
    private var restoring by mutableStateOf(false)
    private var byNet by mutableStateOf(false)

    private val devs = mutableStateListOf<DocumentSnapshot>()
    private val agents = mutableStateListOf<DocumentSnapshot>()
    private val regs = mutableListOf<ListenerRegistration>()
    private var menuFor by mutableStateOf<DocumentSnapshot?>(null)
    // \uD83D\uDD10 Tailscale: on now / connected by this screen (so it is turned off on leaving) / was on before the screen opened
    private var tsOn by mutableStateOf(false)
    private var tsOurs = false
    private var tsManual = false   // connected by the button: not turned off when moving between agents (only on leaving)
    private var tsUnwatch: () -> Unit = {}
    private var diagHist by mutableStateOf<DocumentSnapshot?>(null)   // \uD83E\uDE7A previous diagnoses of this device
    /**
     * \uD83E\uDE7A\uD83D\uDCCB "check the router": a router diagnosis by MAC + IP straight from the MAC report (no monitored device needed) - the agent PC
     * logs in (the record's password, then the defaults) and reads its device lists: who is behind it tells whose router it is.
     */
    private fun diagMac(pc: String, mac: String, ip: String, name: String) {
        val site = pc.ifEmpty { deltaInfo.maxByOrNull { it.value.scanAt }?.key ?: "" }
        if (site.isEmpty()) { toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u2013 \u05DC\u05D1\u05D7\u05D5\u05E8 \u05E1\u05D5\u05DB\u05DF \u05D1\u05E8\u05D0\u05E9 \u05D4\u05D3\u05D5\u05D7")); return }
        if (MacDelta.ipN(ip) == null) { toast(T.t("\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA IP \u05DC\u05E0\u05EA\u05D1 \u05D4\u05D6\u05D4")); return }
        val m = hashMapOf<String, Any>("by" to (Cloud.user()?.uid ?: ""), "at" to System.currentTimeMillis(), "pc" to site, "dev" to "", "host" to ip,
            "url" to AdminWebActivity.urlOf(ip, listOf(80)), "mac" to MacDelta.pretty(MacDelta.key(mac)), "name" to name, "client" to name, "clientPhone" to "", "ticket" to "",
            "model" to "", "src" to "macDelta", "state" to "ask")
        Cloud.col("routerDiag").add(m).addOnSuccessListener { diagClientsFirst = true; diagId = it.id }.addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
    }
    /** \uD83D\uDCCB the diagnosis was asked as "who is connected behind it": its device list on top */
    private var diagClientsFirst by mutableStateOf(false)
    private var diagId by mutableStateOf<String?>(null)   // \uD83E\uDE7A the router diagnosis shown
    private val netRecs = mutableStateMapOf<String, DocumentSnapshot>()
    /** \uD83D\uDDFA\uFE0F the router maps (orgs/{org}/routerMap): the residents sharing a router - before the network table's owner. */
    private val mapRecs = mutableStateMapOf<String, DocumentSnapshot>()
    private fun nrOf(k: String): DocumentSnapshot? = mapRecs[k] ?: netRecs[k] ?: macAlias[k]?.let { t -> mapRecs[t] ?: netRecs[t] }
    /** \u2714 another MAC of a router in the network table, confirmed by a manager (orgs/{org}/macAlias/{seen MAC} = {to: the table's MAC}) */
    private val macAlias = mutableStateMapOf<String, String>()
    /** "owner \u00B7 \u05D1\u05D9\u05EA 12 \u00B7 \uD83D\uDDFA\uFE0F \u05E0\u05E2\u05D5\u05E8\u05D9\u05DD 5\u20138" */
    private fun whoOf(d: DocumentSnapshot) = d.s("owner").ifEmpty { "?" } + (if (d.s("house").isNotEmpty()) " \u00B7 " + T.t("\u05D1\u05D9\u05EA") + " " + d.s("house") else "") +
        (if (d.s("share").isNotEmpty()) " \u00B7 \uD83D\uDDFA\uFE0F " + d.s("share") else "")
    private var mapping by mutableStateOf(false)
    private val REQ_RMAP = 7302
    private var netSetup by mutableStateOf(false)
    private val REQ_NETT = 7303
    private var netFileChosen: ((String) -> Unit)? = null
    private var netOpen by mutableStateOf<DocumentSnapshot?>(null)
    /** \uD83D\uDCCB who a MAC behind a router is (the router diagnosis' device list): network table / router map, a monitored device, a client's card. */
    private fun whoMac(mac: String): String {
        val k = macK(mac); if (k.length != 12) return ""
        nrOf(k)?.let { return whoOf(it) }
        devs.firstOrNull { macK(it.s("mac")) == k }?.let { d -> return listOf(d.title(), d.s("client")).filter { it.isNotBlank() }.distinct().joinToString(" \u00B7 ") }
        try { val cs = Data.get(this); for (r in cs.rows.indices) if (k in MacDelta.macsIn(cs.rows[r].joinToString(" "))) return cs.name(r) } catch (e: Exception) { Err.log(e) }
        return ""
    }
    private fun macK(m: String) = m.uppercase().filter { it in "0123456789ABCDEF" }
    private var editing by mutableStateOf<Edit?>(null)
    private var scanning by mutableStateOf(false)
    // 10.440: the actions at the top are grouped by topic (one open at a time) instead of one long list; the agents' update has its own button
    private var topic by mutableStateOf("")
    private var agentsUpd by mutableStateOf(false)
    private fun verN(v: String): Long = (v.split('.', '-') + listOf("0", "0", "0")).take(3).fold(0L) { a, x -> a * 1000 + (x.trim().toIntOrNull() ?: 0) }
    /** The newest On IT for Windows any agent PC runs or has seen published. */
    private fun newestAgentVer(): Long = agents.maxOfOrNull { maxOf(verN(it.s("ver")), verN(it.s("latest"))) } ?: 0L
    private fun agentUpdate(pc: String) {
        val u = Cloud.user() ?: return
        Cloud.col("monReq").add(mapOf("by" to u.uid, "at" to System.currentTimeMillis(), "dev" to "update", "kind" to "update", "pc" to pc))
    }
    private var assigning by mutableStateOf(false)
    private var coding by mutableStateOf(false)
    /** The disconnections report open (with a search / one device to start from). */
    private var reporting by mutableStateOf<Rep?>(null)
    /** \u2753 The MAC delta report open (seen by the scans / the switch vs. identified). */
    private var delta by mutableStateOf(false)
    private class Rep(val q: String = "", val dev: String = "")
    /** Devices ticked in the list (managers): "remove from the monitoring" takes them all off. */
    private val sel = mutableStateMapOf<String, Boolean>()
    /** The client shown (null = all; an empty name = devices with no client). */
    private var filter by mutableStateOf<MonLogic.Who?>(null)
    private var filterOpen by mutableStateOf(false)
    /** The checking group shown: "" = all, "pc:<name>" = one agent PC, "cloud"; kept between openings. And a search: MAC / IP / name / client. */
    private var siteF by mutableStateOf("")
    private var siteOpen by mutableStateOf(false)
    private var find by mutableStateOf("")
    private var picked by mutableStateOf(false)
    /** What the list's search looks in: name, client, MAC, IP, model, and the network table's owner / house. */
    private fun searchTexts(d: DocumentSnapshot): List<String> =
        listOf(d.s("name"), d.s("client"), d.s("mac"), d.s("host"), d.s("model")) + recsOf(macK(d.s("mac"))).flatMap { recNames(it) }
    /** 10.441: every table record of a MAC - the router map AND the network table (the map's owner used to hide the table's from the search). */
    private fun mapErr(e: String): String = when {
        e.contains("drive_api_enabling") -> T.t("\u05D4\u05E9\u05E8\u05EA \u05DE\u05E4\u05E2\u05D9\u05DC \u05E2\u05DB\u05E9\u05D9\u05D5 \u05D0\u05EA \u05D4\u05D2\u05D9\u05E9\u05D4 \u05DC-Drive \u2013 \u05DC\u05E0\u05E1\u05D5\u05EA \u05E9\u05D5\u05D1 \u05D1\u05E2\u05D5\u05D3 2\u20133 \u05D3\u05E7\u05D5\u05EA")
        e.contains("not_shared") -> T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E9\u05D5\u05EA\u05E3 \u05E2\u05DD \u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05E9\u05E8\u05EA (\u05D0\u05D5 \u05E9\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05E9\u05D2\u05D5\u05D9) \u2013 \u05DC\u05E9\u05EA\u05E3 \u05D1\u05D4\u05E8\u05E9\u05D0\u05EA \u05E6\u05E4\u05D9\u05D9\u05D4")
        else -> e
    }
    private fun recsOf(k: String): List<DocumentSnapshot> {
        val t = macAlias[k]
        return listOfNotNull(mapRecs[k], netRecs[k], t?.let { mapRecs[it] }, t?.let { netRecs[it] })
    }
    /** Every name a table record answers to: the owner, each resident sharing the router, the house, the area and apartments. */
    private fun recNames(r: DocumentSnapshot): List<String> =
        listOf(r.s("owner"), r.s("house"), r.s("share")) + ((r.get("names") as? List<*>)?.map { it.toString() } ?: emptyList())
    /** Opened from an equipment item: its MAC, looked up when the devices first arrive. */
    private var pendingMac: String? = null
    private var pre: Pre? = null

    /** The device being added (doc == null) or edited. */
    private class Edit(val doc: DocumentSnapshot?, val pre: Pre? = null)

    /** A new device's details given in advance (from the client's equipment list). */
    private class Pre(val name: String, val kind: String, val mac: String)

    private fun DocumentSnapshot.s(f: String): String = getString(f) ?: ""
    private fun DocumentSnapshot.n(f: String): Long = (get(f) as? Number)?.toLong() ?: 0L
    private fun DocumentSnapshot.off(): Boolean = getBoolean("on") == false
    private fun DocumentSnapshot.title(): String = s("name").ifEmpty { s("host") }
    private fun DocumentSnapshot.ports(): List<Int> = MonLogic.portsOf(get("ports") as? List<*>, n("port"))
    private fun DocumentSnapshot.ping(): Boolean = MonLogic.pingOf(getBoolean("ping"), ports())
    private fun DocumentSnapshot.of(w: MonLogic.Who?): Boolean = when {
        w == null -> true
        w.name.isEmpty() && w.phone.isEmpty() -> s("client").isBlank() && s("clientPhone").isBlank()
        else -> MonLogic.ofClient(s("client"), s("clientPhone"), w.name, w.phone)
    }

    private fun hm(t: Long): String = if (t <= 0) "" else
        SimpleDateFormat(if (System.currentTimeMillis() - t < 20 * 3600000L) "HH:mm" else "d/M HH:mm", Locale.ROOT).format(Date(t))

    private val cloudOk get() = Sync.on() && Cloud.user() != null && Cloud.org().isNotEmpty()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!Modules.gate(this, Modules.MONITOR)) return   // \uD83E\uDDFE not in the plan / closed for this user - from every way in
        Theme.applyWindow(this)
        siteF = getSharedPreferences("mon", MODE_PRIVATE).getString("site", "") ?: ""
        intent.getStringExtra(EXTRA_CLIENT)?.takeIf { it.isNotBlank() }?.let { filter = MonLogic.Who(it, intent.getStringExtra(EXTRA_PHONE) ?: "", 0) }
        // from a ticket: the whole list searched for the ticket's MAC / client - no client filter and no site filter in the way
        intent.getStringExtra(EXTRA_FIND)?.trim()?.takeIf { it.isNotEmpty() }?.let { find = it; filter = null; siteF = "" }
        val action = intent.getStringExtra(EXTRA_ACTION) ?: ""
        if (b == null && cloudOk) when (action) {
            "scan" -> if (Sync.admin()) scanning = true
            "assign" -> if (Sync.admin()) assigning = true
            "add" -> {
                pre = Pre(intent.getStringExtra(EXTRA_NAME) ?: "", intent.getStringExtra(EXTRA_KIND) ?: "", intent.getStringExtra(EXTRA_MAC) ?: "")
                pendingMac = MonLogic.macKey(pre!!.mac)
            }
        }
        if (cloudOk) {
            regs += Cloud.col("monDevices").addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                devs.clear()
                devs.addAll(s.documents.sortedWith(compareBy<DocumentSnapshot>({ if (it.s("st") == "down") 0 else 1 }, { it.title() })))
                val p = pre
                if (p != null) {   // from an equipment item: its device if it is monitored, else add it (managers)
                    pre = null
                    val mac = pendingMac ?: ""
                    val found = if (mac.isEmpty()) null else devs.firstOrNull { MonLogic.macKey(it.s("mac")) == mac }
                    when {
                        found != null -> menuFor = found
                        Sync.admin() -> editing = Edit(null, p)
                        else -> toast(T.t("\u05D4\u05E4\u05E8\u05D9\u05D8 \u05DC\u05D0 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8. \u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC \u05DE\u05D5\u05E1\u05D9\u05E3 \u05E6\u05D9\u05D5\u05D3 \u05DC\u05E0\u05D9\u05D8\u05D5\u05E8."))
                    }
                }
            }
            regs += Cloud.col("monAgents").addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                agents.clear()
                agents.addAll(s.documents)
            }
            // \uD83D\uDCE1 the network table (managers only): the owner by the MAC, and the record from the device
            if (Sync.admin()) regs += Cloud.col("netRecs").addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                netRecs.clear(); s.documents.forEach { if (it.get("mapCell") == null) netRecs[it.id] = it }
            }
            if (Sync.admin()) regs += Cloud.col("macAlias").addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                macAlias.clear(); s.documents.forEach { val t = macK(it.s("to")); if (t.length == 12) macAlias[it.id] = t }
            }
            if (Sync.admin()) regs += Cloud.col("routerMap").addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                mapRecs.clear(); s.documents.forEach { mapRecs[it.id] = it }
            }
            // \uD83D\uDDFA\uFE0F the phone is the maps' source: read the files again (only what changed is written)
            if (Sync.admin() && RouterMapPhone.files(this).isNotEmpty()) RouterMapPhone.sync(this, false) { m -> if (m.isNotEmpty() && m != "\u2026") runOnUiThread { toast(m) } }
            // \uD83D\uDCE1 the phone is the network table's source: read the file again (only what changed is written)
            if (Sync.admin() && NetTablePhone.file(this).isNotEmpty()) NetTablePhone.sync(this, false) { m -> if (m.isNotEmpty() && m != "\u2026") runOnUiThread { toast(m) } }
        }
        // \uD83D\uDD0E opened from the general search: straight to the action
        if (Sync.admin()) when (intent?.getStringExtra("open")) { "net" -> netSetup = true; "map" -> mapping = true; "scan" -> scanning = true; "delta" -> delta = true; "code" -> coding = true; "pass" -> devPassDialog(); "diag" -> diagApproveDialog() }
        // \uD83D\uDD10 Tailscale: connect on opening (when it is not on already)
        if (Tailscale.installed(this)) {
            tsOn = Tailscale.vpnOn(this)
            tsUnwatch = Tailscale.watch(this) { on -> runOnUiThread { tsOn = on } }
            if (b == null) tsApply()
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, onPrimary = onMint, background = canvas, surface = surface,
                onSurface = text1, onBackground = text1, error = danger)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(Modifier.fillMaxSize(), color = canvas) { Screen() }
                }
            }
        }
    }

    /** \uD83D\uDD10 Tailscale follows the agent shown: on for an agent that needs it (e.g. \u05D2\u05E0\u05D9\u05DD), off when moving to another (only if we connected it). */
    private fun tsApply() {
        if (!Tailscale.installed(this) || !Tailscale.auto(this)) return
        // an agent whose devices are in the network this phone is on now (e.g. at home, beside it): reached directly, no Tailscale
        val here = siteF.isNotEmpty() && devs.any { it.s("site") == siteF && Tailscale.sameNet(it.s("host")) }
        val want = Tailscale.wanted(this, siteF) && !here
        if (want && !tsOn && !tsOurs && Tailscale.connect(this)) { tsOurs = true; toast("\uD83D\uDD10 " + T.t("\u05DE\u05EA\u05D7\u05D1\u05E8 \u05DC-Tailscale\u2026") + " (" + siteF.removePrefix("pc:") + ")") }
        else if (!want && tsOurs && !tsManual && Tailscale.autoOff(this) && Tailscale.disconnect(this)) { tsOurs = false; toast("\uD83D\uDD10 " + T.t("Tailscale \u05E0\u05D5\u05EA\u05E7")) }
    }

    override fun onDestroy() {
        tsUnwatch()
        // \uD83D\uDD10 leaving the monitoring: Tailscale off - only when this screen turned it on (not on a screen rotation)
        if (isFinishing && !isChangingConfigurations && tsOurs && Tailscale.autoOff(this) && Tailscale.disconnect(this)) toast("\uD83D\uDD10 " + T.t("Tailscale \u05E0\u05D5\u05EA\u05E7"))
        regs.forEach { it.remove() }
        super.onDestroy()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /** "check now": the PC agent and the cloud answer this request at once. */
    private fun ask(dev: String) {
        val u = Cloud.user() ?: return
        Cloud.col("monReq").add(mapOf("by" to u.uid, "at" to System.currentTimeMillis(), "dev" to dev))
            .addOnSuccessListener { toast(T.t("\uD83D\uDD04 \u05D1\u05D5\u05D3\u05E7\u2026 \u05D4\u05EA\u05D5\u05E6\u05D0\u05D4 \u05EA\u05D5\u05E4\u05D9\u05E2 \u05DB\u05D0\u05DF \u05D1\u05E2\u05D5\u05D3 \u05DB\u05DE\u05D4 \u05E9\u05E0\u05D9\u05D5\u05EA")) }
            .addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message) }
    }

    @Composable
    private fun Screen() {
        val now = System.currentTimeMillis()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 10.dp, 12.dp, 60.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("\uD83D\uDEF0\uFE0F " + T.t("\u05E0\u05D9\u05D8\u05D5\u05E8"), color = text1, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
            if (!cloudOk) {
                item { Text(T.t("\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E2\u05D5\u05D1\u05D3 \u05D3\u05E8\u05DA \u05D4\u05E2\u05E0\u05DF \u05E9\u05DC \u05D4\u05E6\u05D5\u05D5\u05EA. \u05DE\u05EA\u05D7\u05D1\u05E8\u05D9\u05DD \u05D1: \u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF."), color = text2, fontSize = 15.sp) }
                return@LazyColumn
            }
            val shown = devs.filter { it.of(filter) && (siteF.isEmpty() || it.s("site") == siteF) && MonLogic.find(searchTexts(it), it.s("host"), find) }
            item {
                val live = shown.filter { !it.off() }
                val down = live.count { it.s("st") == "down" }
                val up = live.count { it.s("st") == "up" }
                val slow = live.count { it.s("st") == "slow" }
                val unk = live.count { it.s("st") !in listOf("up", "down", "slow", "away") }
                Text(
                    if (shown.isEmpty()) T.t(if (filter == null) "\u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8." else "\u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D6\u05D4.")
                    else "\uD83D\uDFE2 " + T.t("\u05EA\u05E7\u05D9\u05DF") + ": $up" + (if (slow > 0) "   \u00B7   \uD83D\uDFE0 " + T.t("\u05D0\u05D9\u05D8\u05D9") + ": $slow" else "") + (if (unk > 0) "   \u00B7   \u26AA " + T.t("\u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2") + ": $unk" else "") + if (down > 0) "   \u00B7   \uD83D\uDD34 " + T.t("\u05DC\u05D0 \u05DE\u05D2\u05D9\u05D1") + ": $down" else if (unk > 0) "" else "   \u00B7   \u2705 " + T.t("\u05D4\u05DB\u05D5\u05DC \u05EA\u05E7\u05D9\u05DF"),
                    color = if (down > 0) danger else mint, fontSize = 18.sp, fontWeight = FontWeight.Bold
                )
            }
            // \uD83D\uDD10 Tailscale: state + connect / disconnect + open the app
            item { TailscaleRow() }
            // \u26A1 quick actions, right at the top: check, scan, assign to a client, add
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { ask("all") }, Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp)) {
                            Text("\uD83D\uDD04 " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05D4\u05DB\u05D5\u05DC"), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        if (Sync.admin()) Button(onClick = { scanning = true }, Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp)) {
                            Text("\uD83D\uDD0D " + T.t("\u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA"), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (Sync.admin()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("rep" to "\uD83D\uDCCA " + T.t("\u05D3\u05D5\u05D7\u05D5\u05EA"), "net" to "\uD83D\uDCE1 " + T.t("\u05E8\u05E9\u05EA"), "dev" to "\uD83E\uDDF0 " + T.t("\u05E6\u05D9\u05D5\u05D3")).forEach { (k, lbl) ->
                            if (topic == k) Button(onClick = { topic = "" }, Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(4.dp)) {
                                Text(lbl + " \u25B4", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                            else OutlinedButton(onClick = { topic = k }, Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp), contentPadding = PaddingValues(4.dp)) {
                                Text(lbl + " \u25BE", color = text1, fontSize = 15.sp)
                            }
                        }
                    }
                    if (Sync.admin() && agents.isNotEmpty()) {
                        val newest = newestAgentVer()
                        val behind = agents.count { verN(it.s("ver")) < newest }
                        OutlinedButton(onClick = { agentsUpd = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                            Text("\u2B06\uFE0F " + T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05D2\u05E8\u05E1\u05D4 \u05DC\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD") + (if (behind > 0) " \u00B7 $behind " + T.t("\u05DC\u05D0 \u05DE\u05E2\u05D5\u05D3\u05DB\u05E0\u05D9\u05DD") else ""), color = if (behind > 0) warning else text1, fontSize = 16.sp)
                        }
                    }
                    // \uD83D\uDD2C 10.453: the device files and what the investigation is doing now (per agent PC: running, waiting, ended, failed and why)
                    if (Sync.admin()) OutlinedButton(onClick = {
                        DevFile.showAll(this@MonitorActivity, devs.toList(), agents.associate { it.id to DevFile.Agent(it.s("ver"), it.n("at")) }, { it.ports() }) { whoMac(it) }
                    }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\uD83D\uDD2C " + T.t("\u05EA\u05D9\u05E7\u05D9 \u05E6\u05D9\u05D5\u05D3 \u05D5\u05DE\u05E6\u05D1 \u05D4\u05EA\u05D7\u05E7\u05D5\u05E8"), color = text1, fontSize = 16.sp)
                    }
                    if (topic == "rep" || !Sync.admin()) OutlinedButton(onClick = { reporting = Rep(filter?.name ?: "") }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\uD83D\uDCCA " + T.t("\u05D3\u05D5\u05D7 \u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD (\u05DC\u05E7\u05D5\u05D7 / MAC)"), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin() && topic == "net") OutlinedButton(onClick = { mapping = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\uD83D\uDDFA\uFE0F " + T.t("\u05DE\u05E4\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD (\u05DE\u05D9 \u05D7\u05D5\u05DC\u05E7 \u05D0\u05D9\u05D6\u05D4 \u05E0\u05EA\u05D1)") + (if (mapRecs.isNotEmpty()) " \u00B7 ${mapRecs.size}" else ""), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin() && topic == "net") OutlinedButton(onClick = { netSetup = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\uD83D\uDCE1 " + T.t("\u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA (MAC) \u2013 \u05DE\u05E7\u05D5\u05E8 \u05D5\u05D4\u05D2\u05D3\u05E8\u05D4") + (if (netRecs.isNotEmpty()) " \u00B7 ${netRecs.size}" else ""), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin() && topic == "net") OutlinedButton(onClick = { devPassDialog() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\uD83D\uDD11 " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC \u05DC\u05DB\u05E0\u05D9\u05E1\u05D4)"), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin() && topic == "dev") OutlinedButton(onClick = { diagApproveDialog() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\uD83E\uDD16\uD83E\uDE7A " + T.t("\u05D0\u05D1\u05D7\u05D5\u05DF \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u05DE\u05D4\u05D1\u05D5\u05D8 \u2013 \u05D0\u05D9\u05E9\u05D5\u05E8"), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin() && topic == "rep") OutlinedButton(onClick = { delta = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\u2753 " + T.t("\u05D3\u05D5\u05D7 MAC \u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD (\u05DE\u05D5\u05DC \u05D4\u05E1\u05E8\u05D9\u05E7\u05D4)"), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin() && topic == "dev") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { assigning = true }, Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp)) {
                            Text("\uD83D\uDC64 " + T.t("\u05E9\u05D9\u05D5\u05DA \u05DC\u05DC\u05E7\u05D5\u05D7"), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = { editing = Edit(null) }, Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp)) {
                            Text("\u2795 " + T.t("\u05E6\u05D9\u05D5\u05D3"), color = text1, fontSize = 16.sp)
                        }
                    }
                }
            }
            if (sel.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val gone = devs.filter { sel[it.id] == true }
                        val doIt = {
                            gone.forEach { it.reference.delete() }
                            sel.clear()
                            if (gone.isNotEmpty()) toast("\uD83D\uDDD1\uFE0F " + gone.size + " " + T.t("\u05D4\u05D5\u05E1\u05E8\u05D5 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8"))
                        }
                        if (gone.size <= 5) doIt()
                        else android.app.AlertDialog.Builder(this@MonitorActivity).setMessage(T.t("\u05DC\u05D4\u05E1\u05D9\u05E8") + " ${gone.size} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8? (\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05D0\u05D5\u05EA\u05DD \u05DE\u05D7\u05D3\u05E9 \u05D1\u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA)"))
                            .setPositiveButton(T.t("\u05D4\u05E1\u05E8")) { _, _ -> doIt() }.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
                    }, Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = danger)) {
                        Text("\uD83D\uDDD1\uFE0F " + T.t("\u05D4\u05E1\u05E8 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8") + " (${sel.size})", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = { sel.clear() }, Modifier.height(56.dp), shape = RoundedCornerShape(16.dp)) { Text(T.t("\u05D1\u05D8\u05DC \u05E1\u05D9\u05DE\u05D5\u05DF"), color = text1, fontSize = 15.sp) }
                }
            }
            // \uD83D\uDD0C the ticked devices are checked on port 80 instead of ping (many devices don't answer ping); name, client and history are kept
            if (sel.isNotEmpty()) item {
                OutlinedButton(onClick = {
                    val ds = devs.filter { sel[it.id] == true && it.s("check") != "fdb" }
                    ds.forEach { it.reference.update(mapOf<String, Any>("ports" to listOf(80), "port" to 80, "ping" to false)) }
                    sel.clear()
                    if (ds.isNotEmpty()) { toast("\uD83D\uDD0C ${ds.size} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E0\u05D1\u05D3\u05E7\u05D9\u05DD \u05E2\u05DB\u05E9\u05D9\u05D5 \u05D1\u05E4\u05D5\u05E8\u05D8 80")); ask("all") }
                    else toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DE\u05EA\u05D0\u05D9\u05DE\u05D9\u05DD (\u05DE\u05DB\u05E9\u05D9\u05E8 'MAC \u05D1\u05E1\u05D5\u05D5\u05D9\u05E5'' \u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7 \u05D1\u05E4\u05D5\u05E8\u05D8)"))
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("\uD83D\uDD0C " + T.t("\u05E4\u05D5\u05E8\u05D8 80 \u05D1\u05DE\u05E7\u05D5\u05DD ping") + " (${sel.size})", color = text1, fontSize = 15.sp)
                }
            }
            // 10.440: the ticked devices are identified by their MAC (the address may change) - or back by their address when all of them already are
            if (sel.isNotEmpty()) item {
                val ds = devs.filter { sel[it.id] == true && it.s("check") != "fdb" }
                val toIp = ds.isNotEmpty() && ds.all { it.s("idBy") == "mac" }
                OutlinedButton(onClick = {
                    ds.forEach { it.reference.update(mapOf<String, Any>("idBy" to (if (toIp) "ip" else "mac"))) }
                    sel.clear()
                    if (ds.isNotEmpty()) toast("\uD83C\uDFF7\uFE0F ${ds.size} " + (if (toIp) T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD \u05DE\u05E2\u05DB\u05E9\u05D9\u05D5 \u05DC\u05E4\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA IP") else T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD \u05DE\u05E2\u05DB\u05E9\u05D9\u05D5 \u05DC\u05E4\u05D9 MAC")))
                    else toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DE\u05EA\u05D0\u05D9\u05DE\u05D9\u05DD \u05D1\u05D9\u05DF \u05D4\u05DE\u05E1\u05D5\u05DE\u05E0\u05D9\u05DD"))
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("\uD83C\uDFF7\uFE0F " + (if (toIp) T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DC\u05E4\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA IP") else T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DC\u05E4\u05D9 MAC (\u05D4-IP \u05D9\u05DB\u05D5\u05DC \u05DC\u05D4\u05E9\u05EA\u05E0\u05D5\u05EA)")) + " (${sel.size})", color = text1, fontSize = 15.sp)
                }
            }
            if (sel.isNotEmpty()) item {
                OutlinedButton(onClick = { notifying = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("\uD83D\uDCF2 " + T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D1\u05E0\u05D9\u05EA\u05D5\u05E7 / \u05D1\u05D7\u05D6\u05E8\u05D4 \u05DC\u05DE\u05E1\u05D5\u05DE\u05E0\u05D9\u05DD") + " (${sel.size})", color = text1, fontSize = 15.sp)
                }
            }
            item { FilterRow() }
            item { SiteSearchRow() }
            // \u2611\uFE0F select all the devices shown (the client filter applies): then remove them, or set who is told, in one go
            if (Sync.admin() && shown.isNotEmpty()) item {
                val all = shown.all { sel[it.id] == true }
                OutlinedButton(onClick = { if (all) shown.forEach { sel.remove(it.id) } else shown.forEach { sel[it.id] = true } }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                    Text(if (all) "\u2B1C " + T.t("\u05D1\u05D8\u05DC \u05D1\u05D7\u05D9\u05E8\u05EA \u05D4\u05DB\u05DC") else "\u2611\uFE0F " + T.t("\u05D1\u05D7\u05E8 \u05D4\u05DB\u05DC") + " (${shown.size})", color = text1, fontSize = 15.sp)
                }
            }
            item {
                Text(
                    if (agents.isEmpty()) T.t("\uD83D\uDDA5\uFE0F \u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05DE\u05D7\u05E9\u05D1 \u05E9\u05D1\u05D5\u05D3\u05E7. \u05DE\u05EA\u05E7\u05D9\u05E0\u05D9\u05DD \u05D0\u05EA On IT \u05DC-Windows \u05D1\u05DE\u05D7\u05E9\u05D1 \u05E9\u05D1\u05E8\u05E9\u05EA, \u05D5\u05D1\u05D5: \uD83D\uDEF0\uFE0F \u05E0\u05D9\u05D8\u05D5\u05E8 \u2190 \u2795 \u05D4\u05D5\u05E1\u05E3 \u05E6\u05D9\u05D5\u05D3.")
                    else T.t("\uD83D\uDDA5\uFE0F \u05D1\u05D5\u05D3\u05E7\u05D9\u05DD \u05DE\u05D4\u05DE\u05D7\u05E9\u05D1\u05D9\u05DD:") + "\n" + agents.joinToString("\n") { a ->
                        val ok = now - a.n("at") < FRESH
                        (if (ok) "\uD83D\uDFE2 " else "\uD83D\uDD34 ") + a.id + " \u00B7 " + a.n("n") + " " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD") + if (ok) "" else " \u00B7 " + T.t("\u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7 \u05DE\u05D0\u05D6") + " " + hm(a.n("at"))
                    },
                    color = text2, fontSize = 13.sp
                )
            }
            if (Sync.admin()) item {
                OutlinedButton(onClick = { coding = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("\uD83D\uDEF0\uFE0F " + T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05D1\u05E7\u05D5\u05D3"), color = text1, fontSize = 15.sp)
                }
            }
            items(shown, key = { it.id }) { DeviceCard(it, now) }
            // 10.441: a name that is in the tables (network table / router maps) but whose MAC is not monitored was "missing" from the
            // search - it is listed under the devices, marked "not monitored"; a tap opens its record
            if (find.isNotBlank() && Sync.admin()) {
                val have = HashSet<String>()
                devs.forEach { d -> val k = macK(d.s("mac")); if (k.isNotEmpty()) { have.add(k); macAlias[k]?.let { have.add(it) } } }
                val extra = (mapRecs.values + netRecs.values).filter { it.id !in have && MonLogic.find(recNames(it) + it.id, "", find) }.distinctBy { it.id }.take(40)
                if (extra.isNotEmpty()) {
                    item { Text("\uD83D\uDCE1 " + T.t("\u05D1\u05D8\u05D1\u05DC\u05D0\u05D5\u05EA, \u05DC\u05D0 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8") + " (${extra.size})", color = text1, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    items(extra, key = { "tbl" + it.id }) { r ->
                        Column(Modifier.fillMaxWidth().clickable { netOpen = r }.padding(vertical = 8.dp, horizontal = 4.dp)) {
                            Text("\uD83D\uDCE1 " + whoOf(r), color = mint, fontSize = 16.sp)
                            Text("\u200E" + MacDelta.pretty(r.id) + "\u200F \u00B7 " + T.t("\u05D4-MAC \u05DC\u05D0 \u05D1\u05E8\u05E9\u05D9\u05DE\u05EA \u05D4\u05E0\u05D9\u05D8\u05D5\u05E8"), color = text2, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        menuFor?.let { DeviceMenu(it) }
        behindFor?.let { BehindDialog(it) }
        if (agentsUpd) AgentsUpdDialog()
        diagHist?.let { d -> RouterDiag.History(d.id, d.title(), { diagClientsFirst = false; diagId = it }) { diagHist = null } }
        diagId?.let { id -> RouterDiag.Dialog(this, id, { diagId = null; diagClientsFirst = false }, { whoMac(it) }, diagClientsFirst) { old ->
            Cloud.db().collection("orgs").document(Cloud.org()).collection("routerDiag").document(old).get().addOnSuccessListener { o ->
                val m = HashMap<String, Any>()
                for (k in listOf("pc", "dev", "host", "url", "mac", "name", "client", "clientPhone", "ticket", "model")) m[k] = o.getString(k) ?: ""
                m["by"] = Cloud.user()?.uid ?: ""; m["at"] = System.currentTimeMillis(); m["state"] = "ask"
                o.reference.parent.add(m).addOnSuccessListener { diagId = it.id }.addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message) }
            }
        } }
        editing?.let { EditDialog(it.doc, it.pre) }
        if (scanning) ScanDialog()
        if (assigning) AssignDialog()
        if (coding) AgentCodeDialog()
        reporting?.let { ReportDialog(it) }
        if (notifying) NotifyDialog()
        if (restoring) RestoreDialog()
        if (byNet) NetAssignDialog()
        netOpen?.let { NetDialog(it) }
        if (delta) MacDeltaDialog()
        if (mapping) MapDialog()
        if (netSetup) NetSetupDialog()
    }

    /** \uD83D\uDCE1 Where the network table comes from (the Windows agent / this phone / the server from Google Drive), and this phone's file. */
    @Composable
    private fun NetSetupDialog() {
        val close = { netSetup = false }
        var org by remember { mutableStateOf<Map<*, *>?>(null) }
        var file by remember { mutableStateOf(NetTablePhone.file(this@MonitorActivity)) }
        var sheet by remember { mutableStateOf(NetTablePhone.sheet(this@MonitorActivity)) }
        var owner by remember { mutableStateOf(NetTablePhone.owner(this@MonitorActivity)) }
        var tbl by remember { mutableStateOf<NetTablePhone.Table?>(null) }
        var msg by remember { mutableStateOf("") }
        var link by remember { mutableStateOf("") }
        val ctx = this@MonitorActivity
        fun load() {   // the phone's file: its sheets and headers, off the main thread
            if (file.isEmpty()) { tbl = null; return }
            Thread { val t = try { NetTablePhone.read(ctx, file, sheet) } catch (e: Exception) { runOnUiThread { msg = "\u274C " + (e.message ?: "") }; null }
                runOnUiThread { tbl = t; if (t != null && sheet != t.sheet) sheet = t.sheet; if (t != null && owner.isEmpty()) { val oc = NetTablePhone.ownerCol(t.headers, ""); if (oc >= 0) owner = t.headers[oc] } } }.start()
        }
        fun save() {
            NetTablePhone.set(ctx, file, sheet, owner); msg = "\u23F3"
            NetTablePhone.sync(ctx, true) { m -> runOnUiThread { msg = m } }
        }
        DisposableEffect(Unit) {
            val r = Cloud.db().collection("orgs").document(Cloud.org()).addSnapshotListener { s, _ -> org = s?.get("clients") as? Map<*, *> ?: emptyMap<String, Any>() }
            netFileChosen = { u -> file = u; sheet = ""; owner = ""; msg = ""; load() }
            load()
            onDispose { r.remove(); netFileChosen = null }
        }
        val src = (org?.get("netSrc") as? String) ?: "pc"
        val isOwner = Cloud.isOwner()
        val orgDoc = { Cloud.db().collection("orgs").document(Cloud.org()) }
        fun setSrc(v: String) { orgDoc().update("clients.netSrc", v).addOnSuccessListener { if (v == "phone" && file.isNotEmpty()) save() }
            .addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) } }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDCE1 " + T.t("\u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA (MAC)")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(T.t("\u05D8\u05D1\u05DC\u05D4 \u05E8\u05D2\u05D9\u05DC\u05D4 \u2013 \u05E9\u05D5\u05E8\u05EA \u05DB\u05D5\u05EA\u05E8\u05D5\u05EA \u05D5\u05E9\u05D5\u05E8\u05D4 \u05DC\u05DB\u05DC \u05DB\u05EA\u05D5\u05D1\u05EA MAC: \u05D1\u05E2\u05DC\u05D9\u05DD, \u05D1\u05D9\u05EA, \u05E9\u05DC\u05D5\u05D7\u05D4, \u05D0\u05DC\u05D7\u05D5\u05D8\u05D9, \u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA. \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8 \u05DE\u05D5\u05E6\u05D2 \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD \u05DC\u05E4\u05D9 \u05D4-MAC. \u05DC\u05DE\u05E0\u05D4\u05DC\u05D9\u05DD \u05D1\u05DC\u05D1\u05D3."), color = text2, fontSize = 12.sp)
                    Text(T.t("\u05DE\u05D0\u05D9\u05E4\u05D4 \u05E0\u05D8\u05E2\u05E0\u05EA \u05D4\u05D8\u05D1\u05DC\u05D4 (\u05DE\u05E7\u05D5\u05E8 \u05D0\u05D7\u05D3 \u05D1\u05DB\u05DC \u05E4\u05E2\u05DD):"), color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    listOf("pc" to "\uD83D\uDDA5\uFE0F " + T.t("\u05D4\u05DE\u05D7\u05E9\u05D1 (On IT \u05DC-Windows)"), "phone" to "\uD83D\uDCF1 " + T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4"), "cloud" to "\u2601\uFE0F " + T.t("\u05E2\u05E0\u05DF (Google Drive)")).forEach { (k, t) ->
                        if (src == k) Button(onClick = {}, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("\u2713 $t") }
                        else OutlinedButton(onClick = { if (isOwner) setSrc(k) else toast(T.t("\u05E8\u05E7 \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD \u05DE\u05E9\u05E0\u05D4 \u05D0\u05EA \u05D4\u05DE\u05E7\u05D5\u05E8")) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(t, color = text1) }
                    }
                    when (src) {
                        "pc" -> Text(T.t("\u05D1\u05D5\u05D7\u05E8\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5 \u05D1-On IT \u05DC-Windows: \uD83D\uDDC2\uFE0F \u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u2190 \uD83D\uDCE1 \u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA (Access, \u05D0\u05D5 \u05D2\u05D9\u05DC\u05D9\u05D5\u05DF Excel \u05D1\u05E7\u05D5\u05D1\u05E5 \u05E0\u05E4\u05E8\u05D3)."), color = text2, fontSize = 13.sp)
                        "phone" -> {
                            Text(if (file.isEmpty()) T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5") else "\uD83D\uDCC4 " + RouterMapPhone.name(ctx, file), color = text1, fontSize = 14.sp)
                            Button(onClick = {
                                try {
                                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                                        .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "text/csv", "text/comma-separated-values", "application/octet-stream"))
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_NETT)
                                } catch (e: Exception) { toast(e.message ?: "") }
                            }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("\uD83D\uDCC2 " + T.t(if (file.isEmpty()) "\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5 (Excel / CSV)" else "\u05E7\u05D5\u05D1\u05E5 \u05D0\u05D7\u05E8")) }
                            tbl?.let { t ->
                                if (t.sheets.size > 1) {
                                    Text(T.t("\u05D2\u05D9\u05DC\u05D9\u05D5\u05DF:"), color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    t.sheets.forEach { s -> Text((if (s == sheet) "\u25C9 " else "\u25CB ") + s, color = if (s == sheet) mint else text1, fontSize = 14.sp,
                                        modifier = Modifier.fillMaxWidth().clickable { sheet = s; owner = ""; load() }.padding(vertical = 6.dp)) }
                                }
                                if (NetTablePhone.macColumns(t.headers, t.rows).isEmpty()) Text("\u26A0\uFE0F " + T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05E2\u05DE\u05D5\u05D3\u05EA MAC \u05D1\u05D2\u05D9\u05DC\u05D9\u05D5\u05DF \u05D4\u05D6\u05D4"), color = warning, fontSize = 13.sp)
                                else {
                                    Text(T.t("\u05E2\u05DE\u05D5\u05D3\u05EA \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD (\u05D4\u05E9\u05DD \u05E9\u05D9\u05D5\u05E4\u05D9\u05E2 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8):"), color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    t.headers.filter { it.isNotEmpty() }.forEach { h -> Text((if (h == owner) "\u25C9 " else "\u25CB ") + h, color = if (h == owner) mint else text1, fontSize = 14.sp,
                                        modifier = Modifier.fillMaxWidth().clickable { owner = h }.padding(vertical = 6.dp)) }
                                    Text("${t.rows.size} " + T.t("\u05E9\u05D5\u05E8\u05D5\u05EA"), color = text2, fontSize = 12.sp)
                                }
                            }
                            if (file.isNotEmpty()) Button(onClick = { if (isOwner || Sync.admin()) save() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8 \u05D5\u05E2\u05DC\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5")) }
                            val np = org?.get("netPhone") as? Map<*, *>
                            val at = (np?.get("at") as? Number)?.toLong() ?: 0L
                            if (at > 0) Text(T.t("\u05E2\u05D5\u05D3\u05DB\u05DF \u05DE\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF:") + " " + hm(at) + " \u00B7 ${np?.get("count") ?: 0} MAC \u00B7 ${np?.get("file") ?: ""}", color = text2, fontSize = 12.sp)
                            Text(T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5 \u05D1\u05DB\u05DC \u05E4\u05EA\u05D9\u05D7\u05D4 \u05E9\u05DC \u05DE\u05E1\u05DA \u05D4\u05E0\u05D9\u05D8\u05D5\u05E8, \u05D5\u05DE\u05E2\u05DC\u05D4 \u05E8\u05E7 \u05DE\u05D4 \u05E9\u05D4\u05E9\u05EA\u05E0\u05D4. \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D1\u05D7\u05D5\u05E8 \u05E7\u05D5\u05D1\u05E5 \u05DE-Google Drive."), color = text2, fontSize = 12.sp)
                        }
                        "cloud" -> {
                            val nc = org?.get("netCloud") as? Map<*, *> ?: emptyMap<String, Any>()
                            val nd = org?.get("netDrive") as? Map<*, *> ?: emptyMap<String, Any>()
                            val net = org?.get("net") as? Map<*, *> ?: emptyMap<String, Any>()
                            val sa = (nc["sa"] as? String)?.ifEmpty { null } ?: ((org?.get("mapCloud") as? Map<*, *>)?.get("sa") as? String) ?: ""
                            Text(T.t("1. \u05DC\u05E9\u05EA\u05E3 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D1\u05E5 \u05D1-Google Drive \u05D1\u05D4\u05E8\u05E9\u05D0\u05EA \u05E6\u05E4\u05D9\u05D9\u05D4 \u05E2\u05DD:"), color = text2, fontSize = 13.sp)
                            if (sa.isNotEmpty()) Text("\u200E$sa\u200F", color = mint, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("sa", sa)); toast("\uD83D\uDCCB " + T.t("\u05D4\u05D5\u05E2\u05EA\u05E7")) })
                            else Text(T.t("\u05D4\u05DB\u05EA\u05D5\u05D1\u05EA \u05EA\u05D5\u05E4\u05D9\u05E2 \u05D0\u05D7\u05E8\u05D9 \u05D4\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4 (\u05E2\u05D3 5 \u05D3\u05E7\u05D5\u05EA)"), color = text2, fontSize = 13.sp)
                            Text(T.t("2. \u05DC\u05D4\u05D3\u05D1\u05D9\u05E7 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05E7\u05D5\u05D1\u05E5 (Excel, Google Sheets \u05D0\u05D5 CSV):"), color = text2, fontSize = 13.sp)
                            if (nd["id"] != null) Text("\uD83D\uDCC4 " + ((nd["name"] as? String)?.ifEmpty { null } ?: nd["id"]), color = text1, fontSize = 14.sp)
                            if (isOwner) Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(link, { link = it }, singleLine = true, modifier = Modifier.weight(1f), label = { Text(T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Drive")) })
                                TextButton(onClick = {
                                    val m = Regex("/d/([\\w-]{20,})").find(link) ?: Regex("[?&]id=([\\w-]{20,})").find(link) ?: Regex("^([\\w-]{20,})$").find(link.trim())
                                    if (m == null) { toast(T.t("\u05D6\u05D4 \u05DC\u05D0 \u05E0\u05E8\u05D0\u05D4 \u05DB\u05DE\u05D5 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05E7\u05D5\u05D1\u05E5 \u05D1-Google Drive")); return@TextButton }
                                    orgDoc().update(mapOf("clients.netDrive" to mapOf("id" to m.groupValues[1], "name" to ""), "clients.net.table" to "", "clients.net.on" to true, "clients.netCloudReq" to System.currentTimeMillis()))
                                    link = ""; toast("\uD83D\uDD04 " + T.t("\u05D4\u05E9\u05E8\u05EA \u05D9\u05D1\u05D3\u05D5\u05E7 \u05EA\u05D5\u05DA 5 \u05D3\u05E7\u05D5\u05EA"))
                                }) { Text("\u2795") }
                            }
                            val sheets = (nc["sheets"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                            val heads = (nc["headers"] as? List<*>)?.mapNotNull { it as? String }?.filter { it.isNotEmpty() } ?: emptyList()
                            val curSheet = (net["table"] as? String)?.ifEmpty { null } ?: (nc["sheet"] as? String) ?: ""
                            val curOwner = (net["owner"] as? String)?.ifEmpty { null } ?: (nc["owner"] as? String) ?: ""
                            if (sheets.size > 1) {
                                Text(T.t("\u05D2\u05D9\u05DC\u05D9\u05D5\u05DF:"), color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                sheets.forEach { s -> Text((if (s == curSheet) "\u25C9 " else "\u25CB ") + s, color = if (s == curSheet) mint else text1, fontSize = 14.sp,
                                    modifier = Modifier.fillMaxWidth().clickable { if (isOwner) orgDoc().update(mapOf("clients.net.table" to s, "clients.net.owner" to "", "clients.netCloudReq" to System.currentTimeMillis())) }.padding(vertical = 6.dp)) }
                            }
                            if (heads.isNotEmpty()) {
                                Text(T.t("\u05E2\u05DE\u05D5\u05D3\u05EA \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD (\u05D4\u05E9\u05DD \u05E9\u05D9\u05D5\u05E4\u05D9\u05E2 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8):"), color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                heads.forEach { h -> Text((if (h == curOwner) "\u25C9 " else "\u25CB ") + h, color = if (h == curOwner) mint else text1, fontSize = 14.sp,
                                    modifier = Modifier.fillMaxWidth().clickable { if (isOwner) orgDoc().update(mapOf("clients.net.owner" to h, "clients.netCloudReq" to System.currentTimeMillis())) }.padding(vertical = 6.dp)) }
                            }
                            OutlinedButton(onClick = { orgDoc().update("clients.netCloudReq", System.currentTimeMillis()); toast(T.t("\uD83D\uDD04 \u05D4\u05E9\u05E8\u05EA \u05D9\u05D1\u05D3\u05D5\u05E7 \u05EA\u05D5\u05DA 5 \u05D3\u05E7\u05D5\u05EA")) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("\uD83D\uDD04 " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), color = text1) }
                            val at = (nc["at"] as? Number)?.toLong() ?: 0L
                            if (at > 0) Text(T.t("\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4:") + " " + hm(at) + " \u00B7 " + (nc["name"] ?: "") + " \u00B7 " +
                                (if (nc["ok"] == true) "${nc["count"] ?: 0} MAC" else "\u274C " + when (nc["err"]) { "no_mac" -> T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05E2\u05DE\u05D5\u05D3\u05EA MAC \u05D1\u05D2\u05D9\u05DC\u05D9\u05D5\u05DF"); "not_shared" -> T.t("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E9\u05D5\u05EA\u05E3 \u05E2\u05DD \u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05E9\u05E8\u05EA"); else -> "${nc["err"] ?: ""}" }),
                                color = if (nc["ok"] == true) text2 else warning, fontSize = 12.sp)
                        }
                    }
                    if (msg.isNotEmpty()) Text(msg, color = mint, fontSize = 14.sp)
                    if (netRecs.isNotEmpty()) Text(T.t("\u05D1\u05E2\u05E0\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5:") + " ${netRecs.size} MAC", color = text2, fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /** \uD83D\uDDFA\uFE0F Where the router maps come from (the Windows agent / this phone / the server from Google Drive), and this phone's files. */
    @Composable
    private fun MapDialog() {
        val close = { mapping = false }
        var org by remember { mutableStateOf<Map<*, *>?>(null) }
        var files by remember { mutableStateOf(RouterMapPhone.files(this@MonitorActivity)) }
        var msg by remember { mutableStateOf("") }
        var link by remember { mutableStateOf("") }
        DisposableEffect(Unit) {
            val r = Cloud.db().collection("orgs").document(Cloud.org()).addSnapshotListener { s, _ -> org = s?.get("clients") as? Map<*, *> ?: emptyMap<String, Any>() }
            rmapFilesChanged = { files = RouterMapPhone.files(this@MonitorActivity); msg = "\u23F3"; RouterMapPhone.sync(this@MonitorActivity, true) { m -> runOnUiThread { msg = m } } }
            onDispose { r.remove(); rmapFilesChanged = null }
        }
        val src = (org?.get("mapSrc") as? String) ?: "pc"
        val owner = Cloud.isOwner()
        fun setSrc(v: String) { Cloud.db().collection("orgs").document(Cloud.org()).update("clients.mapSrc", v).addOnSuccessListener {
            if (v == "phone") { msg = "\u23F3"; RouterMapPhone.sync(this@MonitorActivity, true) { m -> runOnUiThread { msg = m } } } }.addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) } }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDDFA\uFE0F " + T.t("\u05DE\u05E4\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(T.t("\u05E7\u05D5\u05D1\u05E6\u05D9 Excel \u05DE\u05E6\u05D5\u05D9\u05E8\u05D9\u05DD: \u05EA\u05D0 \u05E2\u05DD \u05DB\u05EA\u05D5\u05D1\u05EA MAC \u05E4\u05D5\u05EA\u05D7 \u05DE\u05E1\u05D2\u05E8\u05EA \u2013 \u05DE\u05EA\u05D7\u05EA\u05D9\u05D5 \u05D4\u05D0\u05D6\u05D5\u05E8, \u05D5\u05D0\u05D7\u05E8\u05D9\u05D5 \u05E9\u05D5\u05E8\u05D5\u05EA \u05E9\u05DC \u05E9\u05DD | \u05DE\u05E1\u05E4\u05E8 \u05D3\u05D9\u05E8\u05D4 \u05E2\u05D3 \u05E9\u05D5\u05E8\u05D4 \u05E8\u05D9\u05E7\u05D4. \u05D4\u05D3\u05D9\u05D9\u05E8\u05D9\u05DD \u05DE\u05D5\u05E6\u05D2\u05D9\u05DD \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8 \u05DE\u05EA\u05D7\u05EA \u05DC\u05E0\u05EA\u05D1 \u05E9\u05DC\u05D4\u05DD."), color = text2, fontSize = 12.sp)
                    Text(T.t("\u05DE\u05D0\u05D9\u05E4\u05D4 \u05E0\u05D8\u05E2\u05E0\u05D9\u05DD \u05D4\u05E7\u05D1\u05E6\u05D9\u05DD (\u05DE\u05E7\u05D5\u05E8 \u05D0\u05D7\u05D3 \u05D1\u05DB\u05DC \u05E4\u05E2\u05DD):"), color = text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    listOf("pc" to "\uD83D\uDDA5\uFE0F " + T.t("\u05D4\u05DE\u05D7\u05E9\u05D1 (On IT \u05DC-Windows)"), "phone" to "\uD83D\uDCF1 " + T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4"), "cloud" to "\u2601\uFE0F " + T.t("\u05E2\u05E0\u05DF (Google Drive)")).forEach { (k, t) ->
                        if (src == k) Button(onClick = {}, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("\u2713 $t") }
                        else OutlinedButton(onClick = { if (owner) setSrc(k) else toast(T.t("\u05E8\u05E7 \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD \u05DE\u05E9\u05E0\u05D4 \u05D0\u05EA \u05D4\u05DE\u05E7\u05D5\u05E8")) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(t, color = text1) }
                    }
                    when (src) {
                        "pc" -> Text(T.t("\u05D1\u05D5\u05D7\u05E8\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D1\u05E6\u05D9\u05DD \u05D1-On IT \u05DC-Windows: \uD83D\uDDC2\uFE0F \u05E1\u05D5\u05DB\u05DF \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u2190 \uD83D\uDDFA\uFE0F \u05DE\u05E4\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD."), color = text2, fontSize = 13.sp)
                        "phone" -> {
                            files.forEachIndexed { i, u ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("\uD83D\uDCC4 " + RouterMapPhone.name(this@MonitorActivity, u), color = text1, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { RouterMapPhone.setFiles(this@MonitorActivity, files.filterIndexed { j, _ -> j != i }); rmapFilesChanged?.invoke() }) { Text("\u2715", color = danger) }
                                }
                            }
                            if (files.isEmpty()) Text(T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D1\u05D7\u05E8 \u05E7\u05D5\u05D1\u05E5"), color = text2, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    try {
                                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                                            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "application/octet-stream"))
                                            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_RMAP)
                                    } catch (e: Exception) { toast(e.message ?: "") }
                                }, Modifier.weight(1f).height(48.dp)) { Text("\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3 \u05E7\u05D1\u05E6\u05D9\u05DD")) }
                                if (files.isNotEmpty()) OutlinedButton(onClick = { msg = "\u23F3"; RouterMapPhone.sync(this@MonitorActivity, true) { m -> runOnUiThread { msg = m } } }, Modifier.weight(1f).height(48.dp)) { Text("\uD83D\uDD04 " + T.t("\u05E8\u05E2\u05E0\u05DF"), color = text1) }
                            }
                            Text(T.t("\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D1\u05D7\u05D5\u05E8 \u05DB\u05DE\u05D4 \u05E7\u05D1\u05E6\u05D9\u05DD, \u05D2\u05DD \u05DE-Google Drive. \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E7\u05D5\u05E8\u05D0 \u05D0\u05D5\u05EA\u05DD \u05D1\u05DB\u05DC \u05E4\u05EA\u05D9\u05D7\u05D4 \u05E9\u05DC \u05DE\u05E1\u05DA \u05D4\u05E0\u05D9\u05D8\u05D5\u05E8 \u05D5\u05D1\"\u05E8\u05E2\u05E0\u05DF\"."), color = text2, fontSize = 12.sp)
                        }
                        "cloud" -> {
                            val mc = org?.get("mapCloud") as? Map<*, *> ?: emptyMap<String, Any>()
                            val drive = (org?.get("mapDrive") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
                            val sa = mc["sa"] as? String ?: ""
                            Text(T.t("1. \u05DC\u05E9\u05EA\u05E3 \u05D0\u05EA \u05D4\u05E7\u05D1\u05E6\u05D9\u05DD (\u05D0\u05D5 \u05D0\u05EA \u05D4\u05EA\u05D9\u05E7\u05D9\u05D9\u05D4) \u05D1-Google Drive \u05D1\u05D4\u05E8\u05E9\u05D0\u05EA \u05E6\u05E4\u05D9\u05D9\u05D4 \u05E2\u05DD:"), color = text2, fontSize = 13.sp)
                            if (sa.isNotEmpty()) Text("\u200E$sa\u200F", color = mint, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("sa", sa)); toast("\uD83D\uDCCB " + T.t("\u05D4\u05D5\u05E2\u05EA\u05E7")) })
                            else Text(T.t("\u05D4\u05DB\u05EA\u05D5\u05D1\u05EA \u05EA\u05D5\u05E4\u05D9\u05E2 \u05D0\u05D7\u05E8\u05D9 \u05D4\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D4\u05E8\u05D0\u05E9\u05D5\u05E0\u05D4 (\u05E2\u05D3 5 \u05D3\u05E7\u05D5\u05EA)"), color = text2, fontSize = 13.sp)
                            Text(T.t("2. \u05DC\u05D4\u05D3\u05D1\u05D9\u05E7 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DC\u05DB\u05DC \u05E7\u05D5\u05D1\u05E5 \u05D0\u05D5 \u05DC\u05EA\u05D9\u05E7\u05D9\u05D9\u05D4:"), color = text2, fontSize = 13.sp)
                            drive.forEachIndexed { i, e ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text((if (e["kind"] == "folder") "\uD83D\uDCC1 " else "\uD83D\uDCC4 ") + ((e["name"] as? String)?.ifEmpty { null } ?: e["id"]), color = text1, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    if (owner) TextButton(onClick = { Cloud.db().collection("orgs").document(Cloud.org()).update("clients.mapDrive", drive.filterIndexed { j, _ -> j != i }) }) { Text("\u2715", color = danger) }
                                }
                            }
                            if (owner) Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(link, { link = it }, singleLine = true, modifier = Modifier.weight(1f), label = { Text(T.t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Drive")) })
                                TextButton(onClick = {
                                    val m = Regex("/(?:d|folders)/([\\w-]{20,})").find(link) ?: Regex("[?&]id=([\\w-]{20,})").find(link) ?: Regex("^([\\w-]{20,})$").find(link.trim())
                                    if (m == null) { toast(T.t("\u05D6\u05D4 \u05DC\u05D0 \u05E0\u05E8\u05D0\u05D4 \u05DB\u05DE\u05D5 \u05E7\u05D9\u05E9\u05D5\u05E8 \u05DE-Google Drive")); return@TextButton }
                                    val id = m.groupValues[1]
                                    if (drive.any { it["id"] == id }) { toast(T.t("\u05DB\u05D1\u05E8 \u05D1\u05E8\u05E9\u05D9\u05DE\u05D4")); return@TextButton }
                                    Cloud.db().collection("orgs").document(Cloud.org()).update(mapOf("clients.mapDrive" to drive + mapOf("id" to id, "kind" to (if (link.contains("/folders/")) "folder" else "file"), "name" to ""),
                                        "clients.mapCloudReq" to System.currentTimeMillis()))
                                    link = ""
                                }) { Text("\u2795") }
                            }
                            OutlinedButton(onClick = { Cloud.db().collection("orgs").document(Cloud.org()).update("clients.mapCloudReq", System.currentTimeMillis()); toast(T.t("\uD83D\uDD04 \u05D4\u05E9\u05E8\u05EA \u05D9\u05D1\u05D3\u05D5\u05E7 \u05EA\u05D5\u05DA 5 \u05D3\u05E7\u05D5\u05EA")) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("\uD83D\uDD04 " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), color = text1) }
                            val at = (mc["at"] as? Number)?.toLong() ?: 0L
                            if (at > 0) Text(T.t("\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D0\u05D7\u05E8\u05D5\u05E0\u05D4:") + " " + hm(at) + " \u00B7 " + ((mc["files"] as? List<*>)?.mapNotNull { it as? Map<*, *> }?.joinToString(" \u00B7 ") { f -> "${f["name"]}: " + (if (f["err"] != null) "\u274C ${f["err"]}" else "${f["count"]}") } ?: "") +
                                (if ((mc["err"] as? String).isNullOrEmpty()) "" else "\n\u26A0\uFE0F " + mapErr(mc["err"] as String)), color = if (mc["ok"] == true) text2 else warning, fontSize = 12.sp)
                        }
                    }
                    if (msg.isNotEmpty()) Text(msg, color = mint, fontSize = 14.sp)
                    if (mapRecs.isNotEmpty()) Text(T.t("\u05D1\u05E2\u05E0\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5:") + " ${mapRecs.size} " + T.t("\u05E0\u05EA\u05D1\u05D9\u05DD"), color = text2, fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }
    private var rmapFilesChanged: (() -> Unit)? = null

    /** \uD83D\uDDA5\uFE0F Which agent's devices (one group: mine / a client's site), and \uD83D\uDD0E a search by MAC / IP / name / client. */
    @Composable
    private fun SiteSearchRow() {
        val sites = devs.groupingBy { it.s("site") }.eachCount().toList().sortedBy { it.first }
        fun lbl(x: String) = when { x == "cloud" -> "\u2601\uFE0F " + T.t("\u05E2\u05E0\u05DF"); x.startsWith("pc:") -> "\uD83D\uDDA5\uFE0F " + x.removePrefix("pc:"); x.isEmpty() -> "\u2754"; else -> x }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sites.size > 1 || siteF.isNotEmpty()) Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { siteOpen = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = text1)) {
                    Text((if (siteF.isEmpty()) "\uD83D\uDDA5\uFE0F " + T.t("\u05DB\u05DC \u05D4\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD") + " (${devs.size})" else lbl(siteF) + " (${devs.count { it.s("site") == siteF }})") + "  \u25BE", fontSize = 16.sp, maxLines = 1)
                }
                DropdownMenu(siteOpen, { siteOpen = false }) {
                    fun set(v: String) { siteF = v; siteOpen = false; sel.clear(); filter = null; getSharedPreferences("mon", MODE_PRIVATE).edit().putString("site", v).apply(); tsApply() }
                    DropdownMenuItem(text = { Text("\uD83D\uDDA5\uFE0F " + T.t("\u05DB\u05DC \u05D4\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD") + " (${devs.size})") }, onClick = { set("") })
                    sites.forEach { (x, n) -> DropdownMenuItem(text = { Text(lbl(x) + " ($n)") }, onClick = { set(x) }) }
                }
            }
            OutlinedTextField(find, { find = it; picked = false }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("\uD83D\uDD0E " + T.t("\u05D7\u05D9\u05E4\u05D5\u05E9: MAC (\u05D2\u05DD 4 \u05EA\u05D5\u05D5\u05D9\u05DD \u05D0\u05D7\u05E8\u05D5\u05E0\u05D9\u05DD) / IP / \u05E9\u05DD / \u05DC\u05E7\u05D5\u05D7"), color = text2) },
                trailingIcon = { if (find.isNotEmpty()) TextButton(onClick = { find = ""; picked = false }) { Text("\u2715", color = text1) }
                    // \uD83D\uDCCB paste a MAC copied anywhere (a report, WhatsApp, a sticker photo's text): the MAC out of the copied text
                    else TextButton(onClick = {
                        val c = (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(this@MonitorActivity)?.toString() ?: ""
                        val m = MacDelta.macsIn(c).firstOrNull()
                        if (m != null) { find = MacDelta.pretty(m); picked = true } else if (c.isNotBlank()) { find = c.trim().take(40); picked = false } else toast(T.t("\u05D0\u05D9\u05DF \u05DE\u05D4 \u05DC\u05D4\u05D3\u05D1\u05D9\u05E7"))
                    }) { Text("\uD83D\uDCCB", fontSize = 18.sp) } })
            // as in the app's other searches: while typing, the matching names of this agent's devices (device / owner / client) - a tap picks one
            val q = find.trim()
            if (q.isNotEmpty() && !picked) {
                val pool = devs.filter { siteF.isEmpty() || it.s("site") == siteF }
                val names = pool.flatMap { d -> listOf(d.title(), d.s("client")) + recsOf(macK(d.s("mac"))).flatMap { r -> listOf(r.s("owner")) + ((r.get("names") as? List<*>)?.map { it.toString() } ?: emptyList()) } }
                    .map { it.trim() }.filter { it.isNotEmpty() && MonLogic.find(listOf(it), "", q) }.distinct().sortedBy { !it.startsWith(q, true) }.take(8)
                names.forEach { n ->
                    Text("\u25B8 " + n + " (" + pool.count { d -> MonLogic.find(searchTexts(d), d.s("host"), n) } + ")", color = mint, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().clickable { find = n; picked = true }.padding(vertical = 8.dp, horizontal = 4.dp))
                }
                // a MAC (or its last characters, typed on any keyboard): the devices whose MAC holds it, with their name - a tap picks one
                val mq = MonLogic.macQuery(q)
                if (mq != null && mq.length >= 3) pool.filter { macK(it.s("mac")).lowercase().contains(mq) }.take(8).forEach { d ->
                    Text("\u25B8 \u200E" + MacDelta.pretty(macK(d.s("mac"))) + "\u200F  \u00B7  " + d.title(), color = mint, fontSize = 16.sp,
                        modifier = Modifier.fillMaxWidth().clickable { find = MacDelta.pretty(macK(d.s("mac"))); picked = true }.padding(vertical = 8.dp, horizontal = 4.dp))
                }
            }
        }
    }

    /** The client shown: all / one client / with no client; from the monitoring's clients or from the client list. */
    @Composable
    private fun FilterRow() {
        val f = filter
        // the clients of the chosen agent only (one agent's list must not show the clients of the other sites)
        val pool = devs.filter { siteF.isEmpty() || it.s("site") == siteF }
        val who = MonLogic.clients(pool.map { it.s("client") to it.s("clientPhone") })
        val none = pool.count { it.s("client").isBlank() && it.s("clientPhone").isBlank() }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { filterOpen = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = text1)) {
                    Text("\uD83D\uDC64 " + when {
                        f == null -> T.t("\u05DB\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA") + " (${pool.size})"
                        f.name.isEmpty() && f.phone.isEmpty() -> T.t("\u05E6\u05D9\u05D5\u05D3 \u05D1\u05DC\u05D9 \u05DC\u05E7\u05D5\u05D7") + " ($none)"
                        else -> f.name
                    } + "  \u25BE", fontSize = 16.sp, maxLines = 1)
                }
                DropdownMenu(filterOpen, { filterOpen = false }) {
                    DropdownMenuItem(text = { Text(T.t("\u05DB\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA") + " (${pool.size})") }, onClick = { filter = null; filterOpen = false })
                    who.forEach { w ->
                        DropdownMenuItem(text = { Text("\uD83D\uDC64 " + w.name + " (${w.n})" + if (w.phone.isEmpty()) "" else "  \uD83D\uDD17") }, onClick = { filter = w; filterOpen = false })
                    }
                    if (none > 0) DropdownMenuItem(text = { Text(T.t("\u05E6\u05D9\u05D5\u05D3 \u05D1\u05DC\u05D9 \u05DC\u05E7\u05D5\u05D7") + " ($none)") }, onClick = { filter = MonLogic.Who("", "", none); filterOpen = false })
                    DropdownMenuItem(text = { Text("\uD83D\uDCCB " + T.t("\u05DC\u05E7\u05D5\u05D7 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4\u2026")) }, onClick = {
                        filterOpen = false
                        ClientPick.show(this@MonitorActivity, "") { n, ph -> if (!n.isNullOrBlank()) filter = MonLogic.Who(n.trim(), ph ?: "", 0) }
                    })
                }
            }
            if (f != null && f.name.isNotEmpty() && clientRow(this@MonitorActivity, f.name, f.phone) >= 0)
                OutlinedButton(onClick = { openClient(this@MonitorActivity, f.name, f.phone) }, Modifier.height(52.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("\uD83D\uDCC7 " + T.t("\u05DB\u05E8\u05D8\u05D9\u05E1"), color = text1, fontSize = 15.sp)
                }
        }
    }

    /** The client a new device / a scan starts with: the one shown, if any. */
    private fun startClient(): Pair<String, String> = filter?.let { if (it.name.isEmpty()) null else it.name to it.phone } ?: ("" to "")

    /** The client of a device as typed or picked: "client" + "clientPhone" (the phone links it to the client card). */
    @Composable
    private fun ClientField(client: String, phone: String, label: String, onChange: (String, String) -> Unit) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(client, { onChange(it, "") }, label = { Text(label) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = {
                    ClientPick.show(this@MonitorActivity, client) { n, ph -> if (!n.isNullOrBlank()) onChange(n.trim(), ph ?: "") }
                }, Modifier.height(56.dp)) { Text("\uD83D\uDCCB", fontSize = 18.sp) }
            }
            Text(
                when {
                    phone.isNotEmpty() -> "\uD83D\uDD17 " + T.t("\u05DE\u05E7\u05D5\u05E9\u05E8 \u05DC\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7") + " \u00B7 \u200E" + phone + "\u200F"
                    client.isBlank() -> T.t("\uD83D\uDCCB \u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u2013 \u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E9\u05DC \u05EA\u05E7\u05DC\u05D4 \u05EA\u05D9\u05E4\u05EA\u05D7 \u05E2\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7")
                    phoneOfName(this@MonitorActivity, client).isNotEmpty() -> "\uD83D\uDD17 " + T.t("\u05D9\u05E7\u05D5\u05E9\u05E8 \u05DC\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7 \u05D1\u05E9\u05DE\u05D9\u05E8\u05D4")
                    else -> T.t("\u26A0\uFE0F \u05DC\u05D0 \u05DE\u05E7\u05D5\u05E9\u05E8 \u05DC\u05DB\u05E8\u05D8\u05D9\u05E1 \u05DC\u05E7\u05D5\u05D7 (\u05E9\u05DD \u05D7\u05D5\u05E4\u05E9\u05D9 / \u05DE\u05E7\u05D5\u05DD). \uD83D\uDCCB \u05DC\u05D1\u05D7\u05D9\u05E8\u05D4 \u05DE\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4")
                },
                color = if (phone.isNotEmpty() || client.isBlank() || phoneOfName(this@MonitorActivity, client).isNotEmpty()) text2 else warning, fontSize = 12.sp
            )
        }
    }

    /** Saves a device's client: the phone of a picked client, or of a typed name that is exactly a client in the list. */
    private fun clientData(client: String, phone: String): Map<String, Any> {
        val n = client.trim()
        val p = phone.ifEmpty { phoneOfName(this, n) }
        return mapOf("client" to n, "clientPhone" to if (n.isEmpty()) "" else p)
    }

    /**
     * \uD83D\uDC64 Assigning devices to a client, from the monitoring panel: pick the client, tick its devices (the ones it already has
     * are ticked; unticking one takes it off the client). The client's devices open their trouble tickets on the client.
     */
    @Composable
    private fun AssignDialog() {
        val close = { assigning = false }
        var who by remember { mutableStateOf(startClient()) }
        // only the devices of the agent chosen above (\uD83D\uDDA5\uFE0F), so one group isn't merged into another's card by "select all"
        val devs = this@MonitorActivity.devs.filter { siteF.isEmpty() || it.s("site") == siteF }
        val picks = remember(who) {
            mutableStateMapOf<String, Boolean>().apply { if (who.first.isNotEmpty()) devs.forEach { put(it.id, MonLogic.ofClient(it.s("client"), it.s("clientPhone"), who.first, who.second)) } }
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDC64 " + T.t("\u05E9\u05D9\u05D5\u05DA \u05E6\u05D9\u05D5\u05D3 \u05DC\u05DC\u05E7\u05D5\u05D7")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = {
                        ClientPick.show(this@MonitorActivity, who.first) { n, ph -> if (!n.isNullOrBlank()) who = n.trim() to (ph ?: "").ifEmpty { phoneOfName(this@MonitorActivity, n) } }
                    }, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) {
                        Text(if (who.first.isEmpty()) "\uD83D\uDCCB " + T.t("\u05D1\u05D7\u05E8 \u05DC\u05E7\u05D5\u05D7") else "\uD83D\uDC64 " + who.first + "  \u25BE", fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    if (who.first.isNotEmpty() && who.second.isEmpty()) Text(T.t("\u26A0\uFE0F \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D4\u05D6\u05D4 \u05D0\u05D9\u05DF \u05D8\u05DC\u05E4\u05D5\u05DF \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u2013 \u05D4\u05E9\u05D9\u05D5\u05DA \u05DC\u05E4\u05D9 \u05D4\u05E9\u05DD \u05D1\u05DC\u05D1\u05D3."), color = warning, fontSize = 12.sp)
                    OutlinedButton(onClick = { close(); restoring = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("\u21A9\uFE0F " + T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05E9\u05D9\u05D5\u05DA \u05E7\u05D5\u05D3\u05DD"), color = text1, fontSize = 15.sp)
                    }
                    if (netRecs.isNotEmpty()) OutlinedButton(onClick = { close(); byNet = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("\uD83D\uDCE1 " + T.t("\u05E9\u05D9\u05D5\u05DA \u05DC\u05E4\u05D9 \u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA (\u05E9\u05D9\u05D5\u05DA)"), color = text1, fontSize = 15.sp)
                    }
                    if (who.first.isEmpty()) { Text(T.t("\u05D1\u05D5\u05D7\u05E8\u05D9\u05DD \u05DC\u05E7\u05D5\u05D7, \u05D5\u05D0\u05D6 \u05DE\u05E1\u05DE\u05E0\u05D9\u05DD \u05D0\u05EA \u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05DC\u05D5."), color = text2); return@Column }
                    if (devs.isEmpty()) Text(T.t("\u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8. \uD83D\uDD0D \u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA \u05DE\u05D5\u05E1\u05D9\u05E4\u05D4 \u05E6\u05D9\u05D5\u05D3 \u05D9\u05E9\u05E8 \u05DC\u05DC\u05E7\u05D5\u05D7."), color = text2)
                    // \u2611\uFE0F all the devices to this card (e.g. the kibbutz's), also those assigned to someone else; a second press clears them
                    if (devs.size > 1) {
                        val all = devs.all { picks[it.id] == true }
                        OutlinedButton(onClick = { devs.forEach { picks[it.id] = !all } }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(if (all) "\u2B1C " + T.t("\u05D1\u05D8\u05DC \u05D4\u05DB\u05DC") else "\u2611\uFE0F " + T.t("\u05E1\u05DE\u05DF \u05D4\u05DB\u05DC") + " (${devs.size})", color = text1, fontSize = 15.sp)
                        }
                    }
                    devs.forEach { d ->
                        val on = picks[d.id] == true
                        val other = d.s("client").takeIf { it.isNotBlank() && !MonLogic.ofClient(d.s("client"), d.s("clientPhone"), who.first, who.second) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { picks[d.id] = !on }) {
                            Checkbox(on, null)
                            Column {
                                Text(d.title(), color = text1, fontWeight = FontWeight.Bold)
                                Text(kindLabel(d.s("kind")) + " \u00B7 \u200E" + d.s("host") + "\u200F" + (other?.let { " \u00B7 \uD83D\uDC64 $it" } ?: ""), color = if (other != null && on) warning else text2, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    var n = 0
                    devs.forEach { d ->
                        val was = MonLogic.ofClient(d.s("client"), d.s("clientPhone"), who.first, who.second)
                        val want = picks[d.id] == true
                        // the previous client is kept (prevClient) so "\u21A9\uFE0F \u05E9\u05D7\u05D6\u05D5\u05E8 \u05E9\u05D9\u05D5\u05DA \u05E7\u05D5\u05D3\u05DD" can bring it back
                        val prev = mapOf<String, Any>("prevClient" to d.s("client"), "prevClientPhone" to d.s("clientPhone"))
                        if (want && (!was || d.s("clientPhone") != who.second)) { d.reference.update(clientData(who.first, who.second) + prev); n++ }
                        else if (!want && was) { d.reference.update(mapOf<String, Any>("client" to "", "clientPhone" to "") + prev); n++ }
                    }
                    if (n > 0) toast("\u2705 " + T.t("\u05E2\u05D5\u05D3\u05DB\u05E0\u05D5") + " $n " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD"))
                    filter = MonLogic.Who(who.first, who.second, 0)
                    close()
                }, enabled = who.first.isNotEmpty()) { Text("\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8")) }
            },
            dismissButton = { TextButton(onClick = close) { Text(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC")) } }
        )
    }

    /**
     * \u21A9\uFE0F Bring back the client each device had before a reassignment: the one kept on the device (prevClient), else the last
     * different client in its history (monEvents). Shown as a list to tick; nothing changes until "\u05E9\u05D7\u05D6\u05E8".
     */
    @Composable
    private fun RestoreDialog() {
        val close = { restoring = false }
        class Back(val d: DocumentSnapshot, val client: String, val phone: String)
        var list by remember { mutableStateOf<List<Back>?>(null) }
        val on = remember { mutableStateMapOf<String, Boolean>() }
        DisposableEffect(Unit) {
            Cloud.col("monEvents").whereGreaterThanOrEqualTo("at", System.currentTimeMillis() - 14 * 86400000L).orderBy("at", com.google.firebase.firestore.Query.Direction.DESCENDING).limit(1000).get()
                .addOnSuccessListener { s ->
                    val last = HashMap<String, Pair<String, String>>()   // device -> the newest client in its history that differs from now
                    for (e in s.documents) {
                        val id = e.s("dev"); if (id.isEmpty() || last.containsKey(id)) continue
                        val d = devs.firstOrNull { it.id == id } ?: continue
                        val c = e.s("client").trim()
                        if (c.isNotEmpty() && c != d.s("client").trim()) last[id] = c to e.s("clientPhone")
                    }
                    list = devs.mapNotNull { d ->
                        val pc = d.s("prevClient").trim()
                        when {
                            pc.isNotEmpty() && pc != d.s("client").trim() -> Back(d, pc, d.s("prevClientPhone"))
                            last[d.id] != null -> Back(d, last[d.id]!!.first, last[d.id]!!.second)
                            else -> null
                        }
                    }.also { l -> l.forEach { on[it.d.id] = true } }
                }
                .addOnFailureListener { list = emptyList(); toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
            onDispose { }
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\u21A9\uFE0F " + T.t("\u05E9\u05D7\u05D6\u05D5\u05E8 \u05E9\u05D9\u05D5\u05DA \u05E7\u05D5\u05D3\u05DD")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val l = list
                    when {
                        l == null -> Text("\u23F3 " + T.t("\u05D8\u05D5\u05E2\u05DF\u2026"), color = text2)
                        l.isEmpty() -> Text(T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05E9\u05D9\u05D5\u05DA \u05E7\u05D5\u05D3\u05DD \u05DC\u05E9\u05D7\u05D6\u05E8 (\u05E0\u05D1\u05D3\u05E7\u05D5 14 \u05D4\u05D9\u05DE\u05D9\u05DD \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D9\u05DD)."), color = text2)
                        else -> {
                            Text(T.t("\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05D9\u05D7\u05D6\u05E8\u05D5 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05E9\u05D4\u05D9\u05D4 \u05DC\u05D4\u05DD \u05DC\u05E4\u05E0\u05D9 \u05D4\u05E9\u05D9\u05D5\u05DA. \u05DE\u05D1\u05D8\u05DC\u05D9\u05DD \u05E1\u05D9\u05DE\u05D5\u05DF \u05DC\u05DE\u05D4 \u05E9\u05DC\u05D0 \u05E6\u05E8\u05D9\u05DA \u05DC\u05D7\u05D6\u05D5\u05E8:"), color = text2, fontSize = 13.sp)
                            l.groupBy { it.client }.forEach { (c, g) ->
                                Text("\uD83D\uDC64 $c (${g.size})", color = mint, fontWeight = FontWeight.Bold)
                                g.forEach { b ->
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { on[b.d.id] = on[b.d.id] != true }) {
                                        Checkbox(on[b.d.id] == true, null)
                                        Text(b.d.title() + " \u00B7 \u200E" + b.d.s("host") + "\u200F \u00B7 " + T.t("\u05E2\u05DB\u05E9\u05D9\u05D5") + ": " + b.d.s("client").ifEmpty { "\u2014" }, color = text1, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val l = list ?: emptyList(); var n = 0
                    l.filter { on[it.d.id] == true }.forEach { b ->
                        b.d.reference.update(mapOf<String, Any>("client" to b.client, "clientPhone" to b.phone.ifEmpty { phoneOfName(this@MonitorActivity, b.client) },
                            "prevClient" to b.d.s("client"), "prevClientPhone" to b.d.s("clientPhone"))); n++
                    }
                    if (n > 0) toast("\u21A9\uFE0F " + n + " " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05D7\u05D6\u05E8\u05D5 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D4\u05E7\u05D5\u05D3\u05DD"))
                    filter = null; close()
                }, enabled = list?.any { on[it.d.id] == true } == true) { Text("\u21A9\uFE0F " + T.t("\u05E9\u05D7\u05D6\u05E8")) }
            },
            dismissButton = { TextButton(onClick = close) { Text(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC")) } }
        )
    }

    /** \uD83D\uDCE1 A record of the network table: all its fields; passwords hidden until tapped; long press copies. */
    @Composable
    private fun NetDialog(r: DocumentSnapshot) {
        val close = { netOpen = null }
        val shown = remember { mutableStateMapOf<Int, Boolean>() }
        val f = (r.get("f") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        fun secret(h: String) = Regex("(?i)\u05E1\u05D9\u05E1\u05DE|password|pass\\b|pwd|\u05E7\u05D5\u05D3").containsMatchIn(h)
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDCE1 " + r.s("owner").ifEmpty { r.s("mac") } + if (r.s("house").isNotEmpty()) " \u00B7 " + T.t("\u05D1\u05D9\u05EA") + " " + r.s("house") else "") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("\u200E" + r.s("mac") + "\u200F", color = text2, fontSize = 13.sp)
                    if (r.s("share").isNotEmpty()) {
                        Text("\uD83D\uDDFA\uFE0F " + r.s("share") + "  (" + listOf(r.s("file"), r.s("cell")).filter { it.isNotEmpty() }.joinToString(" \u00B7 ") + ")", color = mint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        (r.get("units") as? List<*>)?.mapNotNull { it as? Map<*, *> }?.forEach { u ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text(T.t("\u05D3\u05D9\u05E8\u05D4") + " " + (u["apt"] ?: ""), color = text2, fontSize = 13.sp, modifier = Modifier.weight(0.38f))
                                Text((u["name"] as? String)?.ifEmpty { null } ?: T.t("\u2014 \u05E4\u05E0\u05D5\u05D9\u05D4 / \u05DC\u05D0 \u05DE\u05E9\u05D5\u05D9\u05DB\u05EA \u2014"), color = text1, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.6f))
                            }
                        }
                        netRecs[r.id]?.let { t -> TextButton(onClick = { netOpen = t }) { Text("\uD83D\uDCE1 " + T.t("\u05D4\u05E8\u05E9\u05D5\u05DE\u05D4 \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA") + ": " + t.s("owner"), color = mint) } }
                    } else if (r.s("cell").isNotEmpty()) {   // a table sheet of a router-map file (e.g. horizen): where the row came from
                        Text("\uD83D\uDDFA\uFE0F " + listOf(r.s("file"), r.s("cell")).filter { it.isNotEmpty() }.joinToString(" \u00B7 "), color = text2, fontSize = 12.sp)
                    }
                    f.forEachIndexed { i, x ->
                        val h = x["h"]?.toString() ?: ""; val v = x["v"]?.toString() ?: ""
                        val hide = secret(h) && shown[i] != true
                        Row(Modifier.fillMaxWidth().clickable { if (secret(h)) shown[i] = shown[i] != true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(h, color = text2, fontSize = 13.sp, modifier = Modifier.weight(0.38f))
                            Text(if (hide) "\u2022\u2022\u2022\u2022\u2022\u2022 \uD83D\uDC41\uFE0F" else "\u200E" + v + "\u200F", color = text1, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.5f))
                            TextButton(onClick = {
                                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(h, v)); toast("\uD83D\uDCCB " + T.t("\u05D4\u05D5\u05E2\u05EA\u05E7"))
                            }) { Text("\uD83D\uDCCB") }
                        }
                    }
                    Text(T.t("\u05E0\u05D2\u05D9\u05E2\u05D4 \u05D1\u05E1\u05D9\u05E1\u05DE\u05D4 \u05DE\u05E6\u05D9\u05D2\u05D4 \u05D0\u05D5\u05EA\u05D4 \u00B7 \uD83D\uDCCB \u05DE\u05E2\u05EA\u05D9\u05E7"), color = text2, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /**
     * \uD83D\uDCE1 Each device to its owner's client card by the network table: the MAC's "\u05E9\u05D9\u05D5\u05DA" -> the card with that name. Shown as a list
     * (ticked; the device's client now beside it); owners with no card (or more than one) are listed apart. Only the agent chosen in \uD83D\uDDA5\uFE0F.
     */
    @Composable
    private fun NetAssignDialog() {
        val close = { byNet = false }
        class Go(val d: DocumentSnapshot, val owner: String, val client: String, val phone: String)
        val pool = devs.filter { siteF.isEmpty() || it.s("site") == siteF }
        val plan = remember {
            val ok = mutableListOf<Go>(); val miss = sortedSetOf<String>()
            val st = try { Data.get(this@MonitorActivity) } catch (e: Exception) { null }
            pool.forEach { d ->
                val owner = nrOf(macK(d.s("mac")))?.s("owner")?.trim() ?: return@forEach
                if (owner.isEmpty()) return@forEach
                val r = rowOfOwner(this@MonitorActivity, owner)
                if (r < 0 || st == null) { miss += owner; return@forEach }
                val name = (st.name(r) ?: owner).trim(); val ph = st.firstPhone(r) ?: ""
                if (!MonLogic.ofClient(d.s("client"), d.s("clientPhone"), name, ph)) ok += Go(d, owner, name, ph)
            }
            ok to miss
        }
        val on = remember { mutableStateMapOf<String, Boolean>().apply { plan.first.forEach { put(it.d.id, true) } } }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDCE1 " + T.t("\u05E9\u05D9\u05D5\u05DA \u05DC\u05E4\u05D9 \u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (plan.first.isEmpty()) Text(T.t("\u05D0\u05D9\u05DF \u05DE\u05D4 \u05DC\u05E9\u05D9\u05D9\u05DA: \u05DB\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05D9\u05E9 \u05DC\u05D4\u05DD \u05D1\u05E2\u05DC\u05D9\u05DD \u05D1\u05D8\u05D1\u05DC\u05D4 \u05DB\u05D1\u05E8 \u05DE\u05E9\u05D5\u05D9\u05DB\u05D9\u05DD \u05DC\u05DB\u05E8\u05D8\u05D9\u05E1 \u05E9\u05DC\u05D5, \u05D0\u05D5 \u05E9\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05D1\u05E9\u05DD \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD."), color = text2)
                    else Text(T.t("\u05DB\u05DC \u05DE\u05DB\u05E9\u05D9\u05E8 \u05D9\u05E2\u05D1\u05D5\u05E8 \u05DC\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7 \u05E9\u05DC \u05D4\u05D1\u05E2\u05DC\u05D9\u05DD \u05E9\u05DC\u05D5 (\u05DC\u05E4\u05D9 \u05E2\u05DE\u05D5\u05D3\u05EA \u05E9\u05D9\u05D5\u05DA \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA):"), color = text2, fontSize = 13.sp)
                    plan.first.forEach { g ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { on[g.d.id] = on[g.d.id] != true }) {
                            Checkbox(on[g.d.id] == true, null)
                            Column {
                                Text("\uD83D\uDC64 " + g.client + if (g.phone.isNotEmpty()) "  \uD83D\uDD17" else "", color = mint, fontWeight = FontWeight.Bold)
                                Text(g.d.title() + " \u00B7 \u200E" + g.d.s("host") + "\u200F \u00B7 " + T.t("\u05E2\u05DB\u05E9\u05D9\u05D5") + ": " + g.d.s("client").ifEmpty { "\u2014" }, color = text2, fontSize = 12.sp)
                            }
                        }
                    }
                    if (plan.second.isNotEmpty()) {
                        Text("\u26A0\uFE0F " + T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05DB\u05E8\u05D8\u05D9\u05E1 \u05DC\u05E7\u05D5\u05D7 (\u05D0\u05D5 \u05E0\u05DE\u05E6\u05D0 \u05D9\u05D5\u05EA\u05E8 \u05DE\u05D0\u05D7\u05D3) \u05D1\u05E9\u05DD:"), color = warning, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(plan.second.joinToString(" \u00B7 "), color = text2, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    var n = 0
                    plan.first.filter { on[it.d.id] == true }.forEach { g ->
                        g.d.reference.update(mapOf<String, Any>("client" to g.client, "clientPhone" to g.phone, "prevClient" to g.d.s("client"), "prevClientPhone" to g.d.s("clientPhone"))); n++
                    }
                    if (n > 0) toast("\uD83D\uDCE1 " + n + " " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05D5\u05D9\u05DB\u05D5 \u05DC\u05D1\u05E2\u05DC\u05D9\u05DD \u05E9\u05DC\u05D4\u05DD"))
                    close()
                }, enabled = plan.first.any { on[it.d.id] == true }) { Text("\uD83D\uDCBE " + T.t("\u05E9\u05D9\u05D9\u05DA")) }
            },
            dismissButton = { TextButton(onClick = close) { Text(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC")) } }
        )
    }

    @Composable
    private fun DeviceCard(d: DocumentSnapshot, now: Long) {
        val st = d.s("st")
        val dot = when { d.off() -> "\u23F8\uFE0F"; st == "up" -> "\uD83D\uDFE2"; st == "slow" -> "\uD83D\uDFE0"; st == "down" -> "\uD83D\uDD34"; st == "away" -> "\uD83D\uDCA4"; else -> "\u26AA" }
        val where = if (d.s("site") == "cloud") "\u2601\uFE0F " + T.t("\u05E2\u05E0\u05DF") else "\uD83D\uDDA5\uFE0F " + d.s("site").removePrefix("pc:")
        Card(
            Modifier.fillMaxWidth().clickable { menuFor = d }, shape = RoundedCornerShape(Theme.R_CARD.dp),
            colors = CardDefaults.cardColors(containerColor = surface)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(16.dp)) {
                Text("$dot " + d.title(), color = text1, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(kindLabel(d.s("kind")) + (if (d.s("model").isEmpty()) "" else " \u00B7 " + d.s("model")), color = text2, fontSize = 13.sp)
                if (d.s("client").isNotBlank()) Text("\uD83D\uDC64 " + d.s("client") + if (d.s("clientPhone").isNotEmpty()) "  \uD83D\uDD17" else "", color = mint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                // \uD83C\uDF10 a tap on the IP / the MAC: the device's web admin, logged in from the network table
                if (d.s("check") == "behind") Text("\uD83E\uDDE9 " + T.t("\u05E1\u05D5\u05D5\u05D9\u05E5' \u05D1\u05DC\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA: \u05E0\u05D1\u05D3\u05E7 \u05DC\u05E4\u05D9 \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5") + " (${(d.get("behind") as? List<*>)?.size ?: 0})", color = text2, fontSize = 13.sp)
                else Text("\uD83C\uDF10 \u200E" + d.s("host") + "\u200F", color = mint, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = if (d.s("check") != "fdb" && d.s("host").isNotEmpty()) Modifier.clickable { adminOpen(d) } else Modifier)
                Text((if (d.s("check") == "behind") "" else "\u200E(" + MonLogic.checks(d.ping(), d.ports()) + ")\u200F \u00B7 ") + where, color = text2, fontSize = 13.sp)
                // \uD83C\uDFF7\uFE0F the MAC (from the agent PC's ARP table, the scan, or the client's card); a MAC that changed lately is flagged
                Text("\uD83C\uDFF7\uFE0F " + (if (d.s("mac").isNotEmpty()) "\u200E" + d.s("mac") + "\u200F" else T.t("MAC: \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2")), color = if (d.s("mac").isNotEmpty()) text1 else text2, fontSize = 13.sp,
                    modifier = if (d.s("mac").isNotEmpty() && d.s("check") != "fdb" && d.s("host").isNotEmpty()) Modifier.clickable { adminOpen(d) } else Modifier)
                val nr = nrOf(macK(d.s("mac")))
                if (nr != null) Text("\uD83D\uDCE1 " + whoOf(nr), color = mint, fontSize = 13.sp,
                    modifier = Modifier.clickable { netOpen = nr })
                else if (d.s("macNote").isNotEmpty() && (d.s("name").isEmpty() || d.s("name") == d.s("host")))
                    Text("\uD83C\uDFF7\uFE0F " + d.s("macNote"), color = text2, fontSize = 12.sp)
                if (d.s("idBy") == "mac" && d.s("check") != "fdb") Text("\uD83C\uDFF7\uFE0F " + T.t("\u05DE\u05D6\u05D5\u05D4\u05D4 \u05DC\u05E4\u05D9 MAC"), color = text2, fontSize = 12.sp)
                if (d.s("idBy") != "mac" && d.s("macPrev").isNotEmpty() && d.n("macAt") > 0 && now - d.n("macAt") < 7 * 86400000L)
                    Text("\u26A0\uFE0F " + T.t("MAC \u05D4\u05EA\u05D7\u05DC\u05E3") + " " + hm(d.n("macAt")) + " (" + T.t("\u05D4\u05D9\u05D4") + " \u200E" + d.s("macPrev") + "\u200F)", color = warning, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        d.off() -> T.t("\u05DE\u05D5\u05E9\u05D4\u05D4")
                        st == "down" -> "\uD83D\uDD34 " + T.t("\u05DC\u05D0 \u05DE\u05D2\u05D9\u05D1 \u05DB\u05D1\u05E8") + " " + MonLogic.dur(now - d.n("since")) + (if (d.s("err").isEmpty()) "" else " (" + d.s("err") + ")")
                        st == "slow" -> "\uD83D\uDFE0 " + T.t("\u05D0\u05D9\u05D8\u05D9") + " \u00B7 " + d.n("ms") + "ms" + (if (d.n("base") > 0) " (" + T.t("\u05E8\u05D2\u05D9\u05DC") + " " + d.n("base") + "ms)" else "")
                        st == "up" && d.s("check") == "behind" -> T.t("\u05EA\u05E7\u05D9\u05DF") + " \u00B7 " + d.s("part") + " " + T.t("\u05DE\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5 \u05E2\u05D5\u05E0\u05D9\u05DD") + " \u00B7 " + T.t("\u05E0\u05D1\u05D3\u05E7") + " " + hm(d.n("at"))
                        st == "up" -> T.t("\u05EA\u05E7\u05D9\u05DF") + (if (d.n("ms") > 0) " \u00B7 " + d.n("ms") + "ms" else "") + " \u00B7 " + T.t("\u05E0\u05D1\u05D3\u05E7") + " " + hm(d.n("at")) +
                            // Windows 1.9.7: up by the Forti's word (its MAC is connected) / its own checks that did not answer while it is up
                            (if (d.s("via") == "mac") "\n" + "\uD83D\uDD0C " + T.t("\u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05E4\u05D9 \u05D4-Forti (MAC)") else "") +
                            (if (d.s("part").isEmpty()) "" else "\n" + "\u26A0\uFE0F " + T.t("\u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4 \u05DC:") + " " + d.s("part")) +
                            (if (d.s("ipNow").isEmpty() || d.s("ipNow") == d.s("host")) "" else "\n" + "\uD83D\uDD00 " + T.t("\u05E2\u05D5\u05E0\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5 \u05D1\u05DB\u05EA\u05D5\u05D1\u05EA") + " \u200E" + d.s("ipNow") + "\u200F")
                        // \uD83D\uDCA4 a computer / a phone that does not answer is off or away - not a fault (no ticket, no alert)
                        st == "away" -> "\uD83D\uDCA4 " + T.t("\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 (\u05DE\u05D7\u05E9\u05D1 \u05DB\u05D1\u05D5\u05D9 / \u05DC\u05D0 \u05D1\u05E8\u05E9\u05EA)") + " " + MonLogic.dur(now - d.n("since"))
                        // 10.505: not known is not a fault - and why
                        MonLogic.unknownWhy(d.s("err"), d.s("check")) == "forti" -> "\u26AA " + T.t("\u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2: \u05D4-Forti / \u05D4\u05DE\u05EA\u05D2 \u05E9\u05D3\u05E8\u05DB\u05D5 \u05D4\u05D5\u05D0 \u05E0\u05D1\u05D3\u05E7 \u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4. \u05D6\u05D4 \u05DC\u05D0 \u05D0\u05D5\u05DE\u05E8 \u05E9\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05DE\u05E0\u05D5\u05EA\u05E7") + (if (d.s("swHost").isEmpty()) "" else " \u00B7 \u200E" + d.s("swHost") + "\u200F")
                        MonLogic.unknownWhy(d.s("err"), d.s("check")) == "behind" -> "\u26AA " + T.t("\u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2: \u05D0\u05D9\u05DF \u05DE\u05E1\u05E4\u05D9\u05E7 \u05DE\u05D9\u05D3\u05E2 \u05DE\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5")
                        else -> T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7")
                    },
                    color = if (st == "down") danger else if (st == "slow") warning else text2, fontSize = 14.sp, fontWeight = if (st == "down") FontWeight.Bold else FontWeight.Normal
                )
            }
            // \u2714 tick to remove from the monitoring (managers)
            if (Sync.admin()) Checkbox(sel[d.id] == true, { if (it) sel[d.id] = true else sel.remove(d.id) }, Modifier.padding(end = 8.dp))
            }
        }
    }

    /** \uD83D\uDD11 The organisation's default passwords for clients' routers (orgs/{org}/devPass/default, managers only), up to 3, tried in order. */
    /** \uD83E\uDD16\uD83E\uDE7A the WhatsApp bot's automatic router diagnosis: on / off, and the phone that approves each one (orgs/{org}.diagApprove) */
    private fun diagApproveDialog() {
        val org = Cloud.db().collection("orgs").document(Cloud.org())
        org.get().addOnSuccessListener { o ->
            val cur = o.get("diagApprove") as? Map<*, *> ?: emptyMap<String, Any>()
            val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
            val on = android.widget.CheckBox(this).apply { text = T.t("\u05DC\u05D4\u05E4\u05E2\u05D9\u05DC: \u05DC\u05E7\u05D5\u05D7 \u05E9\u05DE\u05EA\u05DC\u05D5\u05E0\u05DF \u05D1\u05D1\u05D5\u05D8 \u05E2\u05DC \u05D4\u05D0\u05D9\u05E0\u05D8\u05E8\u05E0\u05D8 \u2013 \u05D0\u05D1\u05D7\u05D5\u05DF \u05DC\u05E0\u05EA\u05D1 \u05E9\u05DC\u05D5 (\u05D0\u05D7\u05E8\u05D9 \u05D0\u05D9\u05E9\u05D5\u05E8)"); isChecked = cur["on"] != false; textSize = 16f }
            val ph = android.widget.EditText(this).apply { setText(cur["phone"] as? String ?: ""); hint = "05X-XXXXXXX"; inputType = android.text.InputType.TYPE_CLASS_PHONE; textDirection = android.view.View.TEXT_DIRECTION_LTR }
            val tv = android.widget.TextView(this).apply { text = T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E9\u05DE\u05E7\u05D1\u05DC \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05D0\u05EA \u05D1\u05E7\u05E9\u05EA \u05D4\u05D0\u05D9\u05E9\u05D5\u05E8 (\u2705 \u05DC\u05D0\u05E9\u05E8 / \u274C \u05DC\u05D0). \u05E8\u05D9\u05E7 \u2013 \u05E8\u05E7 \u05D4\u05EA\u05E8\u05E2\u05D4 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4, \u05D5\u05D0\u05D9\u05E9\u05D5\u05E8 \u05D1\u05D7\u05DC\u05D5\u05DF \u05D4\u05D0\u05D1\u05D7\u05D5\u05DF. \u05D1\u05E7\u05E9\u05D4 \u05E9\u05DC\u05D0 \u05D0\u05D5\u05E9\u05E8\u05D4 \u05EA\u05D5\u05DA \u05E9\u05E2\u05EA\u05D9\u05D9\u05DD \u2013 \u05DC\u05D0 \u05EA\u05D5\u05E8\u05E5."); textSize = 13f; setPadding(0, 16, 0, 4) }
            box.addView(on); box.addView(tv); box.addView(ph)
            android.app.AlertDialog.Builder(this).setTitle("\uD83E\uDD16\uD83E\uDE7A " + T.t("\u05D0\u05D1\u05D7\u05D5\u05DF \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 \u05DE\u05D4\u05D1\u05D5\u05D8")).setView(box)
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8")) { _, _ ->
                    val p = ph.text.toString().filter { it.isDigit() || it == '+' }
                    org.update("diagApprove", mapOf("on" to on.isChecked, "phone" to p))
                        .addOnSuccessListener { toast("\u2713 " + T.t("\u05E0\u05E9\u05DE\u05E8")) }.addOnFailureListener { toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message) }
                }.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
        }
    }

    private fun devPassDialog() {
        val ref = Cloud.col("devPass").document("default")
        ref.get().addOnSuccessListener { sn ->
            val cur = (sn.get("list") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
            val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(Ui.dp(this@MonitorActivity, 18f), 0, Ui.dp(this@MonitorActivity, 18f), 0) }
            box.addView(android.widget.TextView(this).apply { text = T.t("\u05DC\u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05DE\u05DE\u05E9\u05E7 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC \u05E9\u05DC \u05E0\u05EA\u05D1\u05D9\u05DD (\uD83C\uDF10): \u05E7\u05D5\u05D3\u05DD \u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05DE\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA, \u05D0\u05D7\u05E8 \u05DB\u05DA \u05D0\u05DC\u05D4 \u05DC\u05E4\u05D9 \u05D4\u05E1\u05D3\u05E8. \u05DE\u05E9\u05EA\u05DE\u05E9 \u05E8\u05D9\u05E7 = admin."); textSize = 13f })
            val fields = (0 until 3).map { i ->
                val row = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.HORIZONTAL }
                val u = android.widget.EditText(this).apply { hint = "admin"; setText(cur.getOrNull(i)?.get("u")?.toString() ?: ""); textDirection = android.view.View.TEXT_DIRECTION_LTR }
                val pw = android.widget.EditText(this).apply { hint = T.t("\u05E1\u05D9\u05E1\u05DE\u05D4") + " ${i + 1}"; setText(cur.getOrNull(i)?.get("p")?.toString() ?: "")
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD; textDirection = android.view.View.TEXT_DIRECTION_LTR }
                val eye = android.widget.Button(this).apply { text = "\uD83D\uDC41"; setOnClickListener {
                    pw.inputType = if (pw.inputType and android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD != 0) android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD } }
                row.addView(u, android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(pw, android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f))
                row.addView(eye)
                box.addView(row); u to pw
            }
            android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDD11 " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05E0\u05EA\u05D1\u05D9\u05DD")).setView(android.widget.ScrollView(this).apply { addView(box) })
                .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8")) { _, _ ->
                    val list = fields.map { (u, pw) -> mapOf("u" to u.text.toString().trim(), "p" to pw.text.toString()) }.filter { (it["p"] ?: "").isNotEmpty() }
                    ref.set(mapOf("list" to list, "upd" to System.currentTimeMillis(), "by" to (Cloud.user()?.uid ?: "")))
                        .addOnSuccessListener { toast("\uD83D\uDD11 " + T.t("\u05E0\u05E9\u05DE\u05E8\u05D5") + " ${list.size}") }
                        .addOnFailureListener { e -> toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (e.message ?: "")) }
                }.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
        }.addOnFailureListener { e -> toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (e.message ?: "")) }
    }

    /** \uD83C\uDF10 The device's web admin in the app's own browser, the login filled from its network-table record. */
    private fun adminOpen(d: DocumentSnapshot) {
        val r = nrOf(macK(d.s("mac")))
        val f = (r?.get("f") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val (user, pass, col) = AdminWebActivity.loginOf(f)
        if (!Sync.admin()) { startActivity(AdminWebActivity.intent(this, AdminWebActivity.urlOf(d.s("host"), d.ports()), "", "", d.title())); return }
        toast(if (pass.isNotEmpty()) "\uD83C\uDF10 " + T.t("\u05E0\u05DB\u05E0\u05E1 \u05DB-") + user + " \u00B7 " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D4 \u05DE-") + "\"" + col + "\"" else if (r != null) "\uD83C\uDF10 " + T.t("\u05D0\u05D9\u05DF \u05E1\u05D9\u05E1\u05DE\u05EA \u05E0\u05D9\u05D4\u05D5\u05DC \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA \u05DC\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05D6\u05D5") else "\uD83C\uDF10 " + T.t("\u05D4-MAC \u05DC\u05D0 \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA \u2013 \u05D0\u05D9\u05DF \u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05DE\u05D9\u05DC\u05D5\u05D9"))
        // the network table's login first, then the organisation's default passwords (orgs/{org}/devPass/default), no duplicates
        val go = { defs: List<Map<*, *>> ->
            val l = mutableListOf<Pair<String, String>>()
            fun add(u: String, p: String) { if (p.isNotEmpty() && l.none { it.first == u && it.second == p }) l.add(u to p) }
            if (pass.isNotEmpty()) add(user, pass)
            defs.forEach { x -> add((x["u"]?.toString() ?: "").ifBlank { user.ifBlank { "admin" } }, x["p"]?.toString() ?: "") }
            startActivity(AdminWebActivity.intent(this, AdminWebActivity.urlOf(d.s("host"), d.ports()), user, pass, d.title(), l))
        }
        Cloud.col("devPass").document("default").get()
            .addOnSuccessListener { sn -> go((sn.get("list") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()) }
            .addOnFailureListener { go(emptyList()) }
    }

    private val IPV4 = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
    /** \uD83E\uDE7A the device's IP: its address, else an IP written in its network-table record (e.g. "\u05D7\u05D5\u05E7\u05D9\u05EA"), else typed by the manager. */
    private fun diagStart(d: DocumentSnapshot) {
        val host = d.s("host").trim()
        var ip = if (IPV4.matches(host) || (host.contains('.') && !host.contains(':'))) host else ""
        if (ip.isEmpty()) {
            val f = nrOf(macK(d.s("mac")))?.get("f") as? List<*>
            ip = f?.mapNotNull { (it as? Map<*, *>)?.get("v")?.toString() }?.firstNotNullOfOrNull { IPV4.find(it)?.value } ?: ""
        }
        val go = { x: String -> RouterDiag.ask(this, d, d.ports(), x) { diagId = it } }
        val e = android.widget.EditText(this).apply { setText(ip); hint = "10.0.0.1"; inputType = android.text.InputType.TYPE_CLASS_TEXT; textDirection = android.view.View.TEXT_DIRECTION_LTR }
        android.app.AlertDialog.Builder(this).setTitle("\uD83E\uDE7A " + T.t("\u05D0\u05D1\u05D7\u05D5\u05DF \u05E0\u05EA\u05D1") + " \u00B7 " + d.title())
            .setMessage(T.t(if (ip.isEmpty()) "\u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA IP \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4. \u05D4\u05E7\u05DC\u05D3 \u05D0\u05EA \u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05E0\u05EA\u05D1 (\u05DB\u05E4\u05D9 \u05E9\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF \u05DE\u05D2\u05D9\u05E2 \u05D0\u05DC\u05D9\u05D4):" else "\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05E0\u05EA\u05D1 \u05DC\u05D0\u05D1\u05D7\u05D5\u05DF:"))
            .setView(e)
            .setPositiveButton(T.t("\u05D0\u05D1\u05D7\u05DF")) { _, _ -> val x = e.text.toString().trim(); if (IPV4.matches(x) || x.contains('.')) go(x) else toast(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4")) }
            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
    }

    @Composable
    private fun TailscaleRow() {
        var auto by remember { mutableStateOf(Tailscale.auto(this)) }
        var off by remember { mutableStateOf(Tailscale.autoOff(this)) }
        var more by remember { mutableStateOf(false) }
        var tsSites by remember { mutableStateOf(Tailscale.sites(this)) }
        val inst = remember { Tailscale.installed(this) }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("\uD83D\uDD10 Tailscale: " + if (!inst) T.t("\u05DC\u05D0 \u05DE\u05D5\u05EA\u05E7\u05DF") else if (tsOn) "\uD83D\uDFE2 " + T.t("\u05DE\u05D7\u05D5\u05D1\u05E8") else "\u26AA " + T.t("\u05DB\u05D1\u05D5\u05D9"),
                        color = if (tsOn) mint else text1, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).clickable { more = !more })
                    if (!inst) Button(onClick = { Tailscale.install(this@MonitorActivity) }, Modifier.height(44.dp)) { Text(T.t("\u05D4\u05EA\u05E7\u05DF"), fontSize = 15.sp) }
                    else if (tsOn) OutlinedButton(onClick = { Tailscale.disconnect(this@MonitorActivity); tsOurs = false; tsManual = false }, Modifier.height(44.dp)) { Text("\u23F9\uFE0F " + T.t("\u05E0\u05EA\u05E7"), color = text1, fontSize = 15.sp) }
                    else Button(onClick = { if (Tailscale.connect(this@MonitorActivity)) { tsOurs = true; tsManual = true; toast("\uD83D\uDD10 " + T.t("\u05DE\u05EA\u05D7\u05D1\u05E8 \u05DC-Tailscale\u2026")) } }, Modifier.height(44.dp)) { Text("\u25B6\uFE0F " + T.t("\u05D7\u05D1\u05E8"), fontSize = 15.sp) }
                    if (inst) TextButton(onClick = { Tailscale.open(this@MonitorActivity) }) { Text(T.t("\u05E4\u05EA\u05D7"), color = mint) }
                }
                if (more && inst) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { auto = !auto; Tailscale.setAuto(this@MonitorActivity, auto) }) {
                        Checkbox(auto, { auto = it; Tailscale.setAuto(this@MonitorActivity, it) }); Text(T.t("\u05DC\u05D4\u05EA\u05D7\u05D1\u05E8 \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E9\u05DC \u05D4\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD \u05D4\u05DE\u05E1\u05D5\u05DE\u05E0\u05D9\u05DD:"), color = text1, fontSize = 14.sp)
                    }
                    // the agents: ticked = opening the monitoring of that agent connects Tailscale
                    val all = (agents.map { "pc:" + it.id } + devs.map { it.s("site") }.filter { it.startsWith("pc:") }).distinct().sorted()
                    all.forEach { site ->
                        val on = tsSites.let { it?.contains(site) ?: site.contains("\u05D2\u05E0\u05D9\u05DD") }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 24.dp).clickable {
                            val cur = (tsSites ?: all.filter { it.contains("\u05D2\u05E0\u05D9\u05DD") }.toSet()).toMutableSet()
                            if (on) cur.remove(site) else cur.add(site)
                            tsSites = cur; Tailscale.setSites(this@MonitorActivity, cur); tsApply()
                        }) { Checkbox(on, null); Text("\uD83D\uDDA5\uFE0F " + site.removePrefix("pc:"), color = text1, fontSize = 14.sp) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { off = !off; Tailscale.setAutoOff(this@MonitorActivity, off) }) {
                        Checkbox(off, { off = it; Tailscale.setAutoOff(this@MonitorActivity, it) }); Text(T.t("\u05DC\u05E0\u05EA\u05E7 \u05DB\u05E9\u05D9\u05D5\u05E6\u05D0\u05D9\u05DD \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8 (\u05E8\u05E7 \u05D0\u05DD \u05D4\u05E0\u05D9\u05D8\u05D5\u05E8 \u05D7\u05D9\u05D1\u05E8)"), color = text1, fontSize = 14.sp)
                    }
                    Text(T.t("\u05D0\u05DD \u05D4\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05D0 \u05E2\u05D5\u05DC\u05D4: \u05DC\u05E4\u05EA\u05D5\u05D7 \u05D0\u05EA Tailscale \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D5\u05DC\u05D0\u05E9\u05E8 \u05D0\u05EA \u05D1\u05E7\u05E9\u05EA \u05D4-VPN \u05E9\u05DC \u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3."), color = text2, fontSize = 12.sp)
                }
            }
        }
    }

    private var behindFor by mutableStateOf<DocumentSnapshot?>(null)

    /** 10.505: which devices are connected behind a switch that has no address; the likely ones are ticked, the manager confirms. */
    @Composable
    private fun BehindDialog(sw: DocumentSnapshot) {
        val close = { behindFor = null }
        val had = sw.s("check") == "behind"
        fun near(d: DocumentSnapshot): MonLogic.Near {
            val nr = nrOf(macK(d.s("mac")))
            return MonLogic.Near(d.id, d.s("name"), d.s("client"), nr?.s("owner") ?: "", nr?.s("share") ?: "")
        }
        val all = remember { devs.filter { it.id != sw.id && it.s("check") != "behind" && it.s("kind") != "pc" && it.s("site") == sw.s("site") } }
        val on = remember {
            mutableStateMapOf<String, Boolean>().apply {
                val ids = all.map { it.id }.toSet()
                (if (had) (sw.get("behind") as? List<*>)?.filterIsInstance<String>() ?: emptyList() else MonLogic.behindGuess(near(sw), all.map { near(it) })).filter { it in ids }.forEach { put(it, true) }
            }
        }
        val first = remember { on.keys.toSet() }
        var q by remember { mutableStateOf("") }
        fun save(m: Map<String, Any>, msg: String) {
            sw.reference.update(m).addOnSuccessListener { toast(msg) }.addOnFailureListener { toast(T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + ": " + it.message) }
            close()
        }
        AlertDialog(
            onDismissRequest = close, title = { Text("\uD83E\uDDE9 " + sw.title()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(T.t("\u05DC\u05E1\u05D5\u05D5\u05D9\u05E5' \u05DC\u05D0 \u05DE\u05E0\u05D5\u05D4\u05DC \u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA IP. \u05D4\u05DE\u05E6\u05D1 \u05E9\u05DC\u05D5 \u05D9\u05D9\u05E7\u05D1\u05E2 \u05DC\u05E4\u05D9 \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD \u05D0\u05DC\u05D9\u05D5: \u05D0\u05D7\u05D3 \u05DE\u05D4\u05DD \u05E2\u05D5\u05E0\u05D4 \u2013 \u05D4\u05E1\u05D5\u05D5\u05D9\u05E5' \u05E2\u05D5\u05D1\u05D3; \u05DB\u05D5\u05DC\u05DD \u05E0\u05E4\u05DC\u05D5 \u2013 \u05EA\u05E7\u05DC\u05D4 \u05D0\u05D7\u05EA \u05D1\u05E1\u05D5\u05D5\u05D9\u05E5'. \u05D0\u05DD \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D4\u05D9\u05DB\u05E0\u05E1 \u05DC\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC \u05E9\u05DC\u05D5, \u05D9\u05E9 \u05DC\u05D5 \u05DB\u05EA\u05D5\u05D1\u05EA \u2013 \u05E2\u05D3\u05D9\u05E3 \u05DC\u05D1\u05D3\u05D5\u05E7 \u05D0\u05D5\u05EA\u05D5 \u05DC\u05E4\u05D9\u05D4."), color = text2, fontSize = 13.sp)
                    OutlinedTextField(q, { q = it }, label = { Text("\uD83D\uDD0E " + T.t("\u05E9\u05DD / \u05DC\u05E7\u05D5\u05D7 / MAC")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("\u2714 ${on.size} " + T.t("\u05DE\u05E1\u05D5\u05DE\u05E0\u05D9\u05DD"), color = mint, fontSize = 14.sp)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(all.filter { MonLogic.find(searchTexts(it), it.s("host"), q) }.sortedBy { if (it.id in first) 0 else 1 }, key = { it.id }) { d ->
                            Row(Modifier.fillMaxWidth().clickable { if (on[d.id] == true) on.remove(d.id) else on[d.id] = true }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(on[d.id] == true, { if (it) on[d.id] = true else on.remove(d.id) })
                                Column {
                                    Text((when (d.s("st")) { "up", "slow" -> "\uD83D\uDFE2 "; "down" -> "\uD83D\uDD34 "; else -> "\u26AA " }) + d.title(), color = text1, fontSize = 14.sp)
                                    val nr = nrOf(macK(d.s("mac")))
                                    Text((if (nr != null) whoOf(nr) + " \u00B7 " else "") + "\u200E" + d.s("mac") + "\u200F", color = text2, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    if (had) TextButton(onClick = {
                        val del = com.google.firebase.firestore.FieldValue.delete()
                        save(mapOf("check" to (if (sw.s("checkWas").isEmpty()) del else sw.s("checkWas")), "behind" to del, "checkWas" to del, "st" to "unknown", "since" to System.currentTimeMillis(), "at" to 0, "err" to "", "part" to ""),
                            "\u21A9\uFE0F " + T.t("\u05D4\u05E1\u05D5\u05D5\u05D9\u05E5' \u05D7\u05D6\u05E8 \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4 \u05E8\u05D2\u05D9\u05DC\u05D4"))
                    }) { Text("\u21A9\uFE0F " + T.t("\u05D4\u05D7\u05D6\u05E8 \u05DC\u05D1\u05D3\u05D9\u05E7\u05D4 \u05E8\u05D2\u05D9\u05DC\u05D4"), color = text1) }
                }
            },
            confirmButton = {
                Button(enabled = on.size in 2..48, onClick = {
                    val m = hashMapOf<String, Any>("check" to "behind", "behind" to on.keys.toList(), "kind" to "switch", "kindBy" to "", "on" to true)
                    if (!had) m += mapOf("checkWas" to sw.s("check"), "st" to "unknown", "since" to System.currentTimeMillis(), "at" to 0, "err" to "", "part" to "", "via" to "", "ms" to 0)
                    save(m, "\u2705 " + T.t("\u05D4\u05E1\u05D5\u05D5\u05D9\u05E5' \u05E0\u05D1\u05D3\u05E7 \u05DE\u05E2\u05DB\u05E9\u05D9\u05D5 \u05DC\u05E4\u05D9 \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5"))
                }) { Text("\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8")) }
            },
            dismissButton = { TextButton(onClick = close) { Text(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC")) } }
        )
    }

    @Composable
    private fun DeviceMenu(d: DocumentSnapshot) {
        val close = { menuFor = null }
        AlertDialog(
            onDismissRequest = close, title = { Text(d.title()) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { close(); ask(d.id) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("\uD83D\uDD04 " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), fontSize = 16.sp) }
                    val tk = d.s("ticket")
                    if (tk.isNotEmpty()) OutlinedButton(onClick = { close(); startActivity(Sync.openIntent(this@MonitorActivity, "ticket", tk)) },
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("\uD83C\uDFAB " + T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E9\u05DC \u05D4\u05EA\u05E7\u05DC\u05D4"), color = text1, fontSize = 16.sp) }
                    val cl = d.s("client")
                    if (cl.isNotBlank() && clientRow(this@MonitorActivity, cl, d.s("clientPhone")) >= 0)
                        OutlinedButton(onClick = { close(); openClient(this@MonitorActivity, cl, d.s("clientPhone")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text("\uD83D\uDCC7 " + T.t("\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7") + " \u00B7 " + cl, color = text1, fontSize = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    if (Sync.admin()) OutlinedButton(onClick = {
                        close()
                        ClientPick.show(this@MonitorActivity, cl) { n, ph ->
                            if (!n.isNullOrBlank()) d.reference.update(clientData(n, ph ?: "")).addOnSuccessListener { toast("\u2705 " + d.title() + " \u2190 " + n.trim()) }
                                .addOnFailureListener { toast(T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + ": " + it.message) }
                        }
                    }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("\uD83D\uDC64 " + T.t(if (cl.isBlank()) "\u05E9\u05D9\u05D9\u05DA \u05DC\u05DC\u05E7\u05D5\u05D7" else "\u05D4\u05D7\u05DC\u05E3 \u05DC\u05E7\u05D5\u05D7"), color = text1, fontSize = 16.sp) }
                    if (Sync.admin() && cl.isNotBlank()) OutlinedButton(onClick = { close(); d.reference.update(mapOf<String, Any>("client" to "", "clientPhone" to "")) },
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("\u2702\uFE0F " + T.t("\u05D1\u05D8\u05DC \u05E9\u05D9\u05D5\u05DA \u05DC\u05DC\u05E7\u05D5\u05D7"), color = text1, fontSize = 16.sp) }
                    // 10.505: a switch with no address of its own is judged by the devices behind it
                    if (Sync.admin() && d.s("site") != "cloud") OutlinedButton(onClick = { close(); behindFor = d }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83E\uDDE9 " + T.t(if (d.s("check") == "behind") "\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9 \u05D4\u05E1\u05D5\u05D5\u05D9\u05E5'" else "\u05E1\u05D5\u05D5\u05D9\u05E5' \u05D1\u05DC\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA \u2013 \u05DC\u05E4\u05D9 \u05DE\u05D4 \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5"), color = text1, fontSize = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    if (d.s("check") != "fdb" && d.s("check") != "behind" && d.s("host").isNotEmpty()) OutlinedButton(onClick = { close(); adminOpen(d) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83C\uDF10 " + T.t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05DE\u05DE\u05E9\u05E7 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC"), color = text1, fontSize = 16.sp)
                    }
                    // \uD83E\uDE7A router diagnosis: the agent PC tests it and reads its status pages (read only), the AI says what to do.
                    // Also for a device followed by its MAC on the switch: its IP from the device / the network table, or typed.
                    if (Sync.admin()) OutlinedButton(onClick = { close(); diagClientsFirst = false; diagStart(d) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83E\uDE7A " + T.t("\u05D0\u05D1\u05D7\u05D5\u05DF \u05E0\u05EA\u05D1 (AI)"), color = text1, fontSize = 16.sp)
                    }
                    // \uD83D\uDCCB who is connected behind it: the same diagnosis, its device list shown first
                    if (Sync.admin()) OutlinedButton(onClick = { close(); diagClientsFirst = true; diagStart(d) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83D\uDCCB " + T.t("\u05DE\u05D9 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5"), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin()) OutlinedButton(onClick = { close(); diagHist = d }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83D\uDDC2\uFE0F " + T.t("\u05D0\u05D1\u05D7\u05D5\u05E0\u05D9\u05DD \u05E7\u05D5\u05D3\u05DE\u05D9\u05DD"), color = text1, fontSize = 16.sp)
                    }
                    // \uD83D\uDD2C the device's file: what the agent PC's deep investigation found (model, firmware, serial, login, the devices behind it)
                    if (Sync.admin() && d.s("mac").isNotEmpty()) OutlinedButton(onClick = { close(); DevFile.show(this@MonitorActivity, d, d.ports()) { whoMac(it) } }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83D\uDD2C " + T.t("\u05EA\u05D9\u05E7 \u05E6\u05D9\u05D5\u05D3 (\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E2\u05D5\u05DE\u05E7)"), color = text1, fontSize = 16.sp)
                    }
                    nrOf(macK(d.s("mac")))?.let { nr -> OutlinedButton(onClick = { close(); netOpen = nr }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83D\uDCE1 " + T.t("\u05E4\u05E8\u05D8\u05D9 \u05E8\u05E9\u05EA") + " \u2013 " + nr.s("owner"), color = text1, fontSize = 16.sp)
                    } }
                    if (Sync.admin() && d.s("mac").isNotEmpty()) OutlinedButton(onClick = { close(); d.reference.update("macNamed", ""); toast("\uD83C\uDFF7\uFE0F " + T.t("\u05DE\u05D7\u05E4\u05E9 \u05E9\u05DD \u05DC\u05E4\u05D9 MAC\u2026")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83C\uDFF7\uFE0F " + T.t("\u05E9\u05DD \u05DC\u05E4\u05D9 MAC (\u05DE\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7)"), color = text1, fontSize = 16.sp)
                    }
                    OutlinedButton(onClick = { close(); reporting = Rep(d.title(), d.id) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\uD83D\uDCCA " + T.t("\u05D3\u05D5\u05D7 \u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD"), color = text1, fontSize = 16.sp)
                    }
                    if (Sync.admin()) OutlinedButton(onClick = { close(); editing = Edit(d) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"), color = text1, fontSize = 16.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /**
     * \uD83D\uDCCA Disconnections report: a device found by client name / MAC / name / IP, between two dates - how many times it went down,
     * for how long in all, the longest, the last; tap a device for its events. The history is orgs/{org}/monEvents (the server writes it).
     */
    @Composable
    private fun ReportDialog(start: Rep) {
        val close = { reporting = null }
        val day = 86400000L
        val today = remember { java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis }
        var q by remember { mutableStateOf(start.q) }
        var dev by remember { mutableStateOf(start.dev) }
        var from by remember { mutableStateOf(today - 29 * day) }
        var to by remember { mutableStateOf(today) }   // the last day, included
        var rows by remember { mutableStateOf<List<MonLogic.Row>?>(null) }
        var loading by remember { mutableStateOf(false) }
        var open by remember { mutableStateOf("") }
        val dfmt = remember { SimpleDateFormat("d/M/yy", Locale.ROOT) }
        val tfmt = remember { SimpleDateFormat("d/M/yy HH:mm", Locale.ROOT) }
        fun run() {
            val f = from; val t = to + day
            if (f >= t) { toast(T.t("\u05D8\u05D5\u05D5\u05D7 \u05EA\u05D0\u05E8\u05D9\u05DB\u05D9\u05DD \u05DC\u05D0 \u05EA\u05E7\u05D9\u05DF")); return }
            loading = true
            // from a month earlier: a disconnection that began before the range and ended inside it counts by its time inside the range
            // in pages of 1000 (Firestore refuses one very large limit: "invalid argument")
            val evs = mutableListOf<MonLogic.Ev>()
            fun page(after: DocumentSnapshot?, n: Int) {
                var qy = Cloud.col("monEvents").whereGreaterThanOrEqualTo("at", f - 31 * day).whereLessThan("at", t).orderBy("at")
                if (after != null) qy = qy.startAfter(after)
                qy.limit(1000).get()
                    .addOnSuccessListener { s ->
                        s.documents.mapTo(evs) { MonLogic.Ev(it.s("dev"), it.s("name"), it.s("client"), it.s("mac"), it.s("host"), it.s("from"), it.s("to"), it.n("at"), it.n("prevSince"), it.s("err"), it.n("ms"), it.n("base")) }
                        if (s.size() >= 1000 && n < 30) { page(s.documents.last(), n + 1); return@addOnSuccessListener }
                        rows = MonLogic.report(evs, devs.filter { it.s("st") == "down" }.map { it.id }.toSet(), f, t, q, dev.ifEmpty { null }, System.currentTimeMillis())
                        loading = false
                    }
                    .addOnFailureListener { loading = false; toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
            }
            page(null, 0)
        }
        DisposableEffect(Unit) { if (start.q.isNotEmpty() || start.dev.isNotEmpty()) run(); onDispose { } }
        fun pick(v: Long, onSet: (Long) -> Unit) {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = v }
            android.app.DatePickerDialog(this, { _, y, m, d -> onSet(java.util.Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis) },
                c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show()
        }
        val st = mapOf("up" to "\uD83D\uDFE2 " + T.t("\u05EA\u05E7\u05D9\u05DF"), "down" to "\uD83D\uDD34 " + T.t("\u05DC\u05D0 \u05DE\u05D2\u05D9\u05D1"), "slow" to "\uD83D\uDFE0 " + T.t("\u05D0\u05D9\u05D8\u05D9"), "unknown" to "\u26AA", "" to "\u26AA")
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDCCA " + T.t("\u05D3\u05D5\u05D7 \u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(q, { q = it; dev = "" }, label = { Text(T.t("\u05DC\u05E7\u05D5\u05D7 / MAC / \u05DE\u05DB\u05E9\u05D9\u05E8 / IP")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    // suggestions from the monitored devices: tap one = that device only
                    val qk = q.lowercase().filter { it.isLetterOrDigit() }
                    if (qk.length >= 2 && dev.isEmpty()) devs.filter { d -> listOf(d.s("name"), d.s("client"), d.s("mac"), d.s("host")).any { it.lowercase().filter { c -> c.isLetterOrDigit() }.contains(qk) } }.take(6).forEach { d ->
                        Text("\u25B8 " + listOf(d.title(), d.s("client"), d.s("mac")).filter { it.isNotBlank() }.joinToString(" \u00B7 "), color = mint, fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth().clickable { q = d.title(); dev = d.id; run() }.padding(vertical = 6.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { pick(from) { from = it } }, Modifier.weight(1f)) { Text(T.t("\u05DE-") + " " + dfmt.format(Date(from)), color = text1) }
                        OutlinedButton(onClick = { pick(to) { to = it } }, Modifier.weight(1f)) { Text(T.t("\u05E2\u05D3") + " " + dfmt.format(Date(to)), color = text1) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(1 to T.t("\u05D4\u05D9\u05D5\u05DD"), 7 to T.t("7 \u05D9\u05DE\u05D9\u05DD"), 30 to T.t("30 \u05D9\u05D5\u05DD"), 90 to T.t("90 \u05D9\u05D5\u05DD")).forEach { (n, l) ->
                            TextButton(onClick = { from = today - (n - 1) * day; to = today; run() }, Modifier.weight(1f)) { Text(l, fontSize = 13.sp, maxLines = 1) }
                        }
                    }
                    Button(onClick = { run() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !loading) {
                        Text(if (loading) "\u23F3 " + T.t("\u05D8\u05D5\u05E2\u05DF\u2026") else "\uD83D\uDCCA " + T.t("\u05D4\u05E6\u05D2 \u05D3\u05D5\u05D7"), fontSize = 16.sp)
                    }
                    Text(T.t("\u05D4\u05D4\u05D9\u05E1\u05D8\u05D5\u05E8\u05D9\u05D4 \u05E0\u05E9\u05DE\u05E8\u05EA \u05DE\u05D2\u05E8\u05E1\u05D4 10.354 (13/12/2026); \u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD \u05E7\u05D5\u05D3\u05DE\u05D9\u05DD \u2013 \u05D1\u05E7\u05E8\u05D9\u05D0\u05D5\u05EA \u05D4\u05E9\u05D9\u05E8\u05D5\u05EA \u05E9\u05DC \u05D4\u05E0\u05D9\u05D8\u05D5\u05E8."), color = text2, fontSize = 12.sp)
                    val rs = rows
                    if (rs != null && rs.isEmpty()) Text("\u2705 " + T.t("\u05D0\u05D9\u05DF \u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD \u05D1\u05EA\u05E7\u05D5\u05E4\u05D4 \u05D4\u05D6\u05D5"), color = mint, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (rs != null && rs.isNotEmpty()) Text("${rs.sumOf { it.downs }} " + T.t("\u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD \u05D1-") + "${rs.size} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD"), color = text1, fontWeight = FontWeight.Bold)
                    rs?.forEach { r ->
                        Card(Modifier.fillMaxWidth().clickable { open = if (open == r.dev) "" else r.dev }, colors = CardDefaults.cardColors(containerColor = surface)) {
                            Column(Modifier.padding(10.dp)) {
                                Text(r.name.ifEmpty { r.host } + if (r.client.isNotEmpty()) " \u00B7 \uD83D\uDC64 " + r.client else "", color = text1, fontWeight = FontWeight.Bold)
                                if (r.mac.isNotEmpty() || r.host.isNotEmpty()) Text("\u200E" + listOf(r.mac, r.host).filter { it.isNotEmpty() }.joinToString(" \u00B7 ") + "\u200F", color = text2, fontSize = 12.sp)
                                Text("\uD83D\uDD34 ${r.downs} " + T.t("\u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD") + " \u00B7 \u23F1\uFE0F " + (if (r.downMs > 0) MonLogic.dur(r.downMs) else "\u2013") + (if (r.open) " (" + T.t("\u05E2\u05D3\u05D9\u05D9\u05DF") + ")" else "") +
                                    " \u00B7 " + T.t("\u05D4\u05D0\u05E8\u05D5\u05DA") + " " + (if (r.longest > 0) MonLogic.dur(r.longest) else "\u2013") + (if (r.slows > 0) " \u00B7 \uD83D\uDFE0 ${r.slows}" else ""),
                                    color = if (r.downs >= 5) danger else if (r.downs > 0) warning else text1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                if (r.last > 0) Text(T.t("\u05D0\u05D7\u05E8\u05D5\u05DF") + ": " + tfmt.format(Date(r.last)), color = text2, fontSize = 12.sp)
                                if (open == r.dev) {
                                    val f = from; val t = to + day
                                    r.evs.filter { it.at in f until t || (it.from == "down" && it.at >= f && it.prevSince < f) }.reversed().forEach { e ->
                                        Text(tfmt.format(Date(e.at)) + " \u00B7 " + (st[e.from] ?: e.from) + " \u2190 " + (st[e.to] ?: e.to) +
                                            (if (e.from == "down" && e.prevSince > 0) " \u00B7 " + T.t("\u05D4\u05D9\u05D4 \u05DE\u05E0\u05D5\u05EA\u05E7") + " " + MonLogic.dur(e.at - e.prevSince) else "") +
                                            (if (e.to == "down" && e.err.isNotEmpty()) " (" + e.err + ")" else ""), color = text1, fontSize = 13.sp)
                                    }
                                    if (r.downs >= 3) Text("\uD83D\uDCA1 " + T.t("\u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD \u05D7\u05D5\u05D6\u05E8\u05D9\u05DD \u2013 \u05DB\u05D3\u05D0\u05D9 \u05DC\u05D1\u05D3\u05D5\u05E7 \u05DB\u05D1\u05DC / \u05E1\u05E4\u05E7 \u05DB\u05D5\u05D7 / \u05E4\u05D5\u05E8\u05D8 \u05D1\u05E1\u05D5\u05D5\u05D9\u05E5'"), color = warning, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /** \uD83D\uDCF2 Who is told for the ticked devices: me (the managers), the client (WhatsApp), or both. */
    @Composable
    private fun NotifyDialog() {
        val close = { notifying = false }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDCF2 " + T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D1\u05E0\u05D9\u05EA\u05D5\u05E7 / \u05D1\u05D7\u05D6\u05E8\u05D4") + " (${sel.size})") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(T.t("\u05DC\u05DE\u05D9 \u05DC\u05E9\u05DC\u05D5\u05D7 \u05DB\u05E9\u05DE\u05DB\u05E9\u05D9\u05E8 \u05DE\u05EA\u05E0\u05EA\u05E7 (\u05E0\u05E4\u05EA\u05D7\u05EA \u05E7\u05E8\u05D9\u05D0\u05D4) \u05D5\u05DB\u05E9\u05D4\u05D5\u05D0 \u05D7\u05D5\u05D6\u05E8 \u05DC\u05E4\u05E2\u05D5\u05DC:"), color = text2, fontSize = 13.sp)
                    NOTIFY.forEach { (k, l) ->
                        Button(onClick = {
                            val ds = devs.filter { sel[it.id] == true }
                            ds.forEach { it.reference.update(mapOf<String, Any>("notify" to k, "tellClient" to (k != "me"))) }
                            toast("\u2705 ${ds.size} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD") + ": " + l)
                            sel.clear(); close()
                        }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(l, fontSize = 16.sp) }
                    }
                    Text(T.t("\u05DC\u05DC\u05E7\u05D5\u05D7 \u2013 \u05D4\u05D5\u05D3\u05E2\u05EA \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05D4\u05D1\u05D5\u05D8, \u05E8\u05E7 \u05DB\u05E9\u05D9\u05E9 \u05DC\u05D5 \u05D8\u05DC\u05E4\u05D5\u05DF \u05E0\u05D9\u05D9\u05D3 \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1."), color = text2, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC")) } }
        )
    }

    /** 10.440: every agent PC with its version, and "update now" for one or for all of them (the PC installs the new version by itself). */
    @Composable
    private fun AgentsUpdDialog() {
        val now = System.currentTimeMillis()
        val newest = newestAgentVer()
        val can = agents.filter { it.getBoolean("autoUpd") == true }
        AlertDialog(
            onDismissRequest = { agentsUpd = false },
            title = { Text("\u2B06\uFE0F " + T.t("\u05E2\u05D3\u05DB\u05D5\u05DF \u05D2\u05E8\u05E1\u05D4 \u05DC\u05E1\u05D5\u05DB\u05E0\u05D9\u05DD")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(T.t("\u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05DE\u05EA\u05E2\u05D3\u05DB\u05DF \u05E8\u05E7 \u05DB\u05E9-On IT \u05E8\u05E5 \u05D1\u05D5 (\u05D2\u05DD \u05D1\u05E8\u05E7\u05E2). \u05D4\u05D4\u05EA\u05E7\u05E0\u05D4 \u05DC\u05D5\u05E7\u05D7\u05EA \u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA, \u05D5\u05DC\u05D0 \u05DE\u05EA\u05D7\u05D9\u05DC\u05D4 \u05D1\u05D6\u05DE\u05DF \u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA."), color = text2, fontSize = 12.sp)
                    if (can.size > 1) Button(onClick = { can.forEach { agentUpdate(it.id) }; toast("\u2B06\uFE0F ${can.size} " + T.t("\u05DE\u05D7\u05E9\u05D1\u05D9\u05DD \u05E7\u05D9\u05D1\u05DC\u05D5 \u05D1\u05E7\u05E9\u05EA \u05E2\u05D3\u05DB\u05D5\u05DF")) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("\u2B06\uFE0F " + T.t("\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05DB\u05D5\u05DC\u05DD") + " (${can.size})", fontWeight = FontWeight.Bold)
                    }
                    agents.sortedBy { it.id }.forEach { ag ->
                        val ver = ag.s("ver")
                        val old = verN(ver) < newest
                        val live = now - ag.n("at") < FRESH
                        Text("\uD83D\uDDA5\uFE0F " + ag.id + " \u00B7 " + T.t("\u05D2\u05E8\u05E1\u05D4") + " " + ver.ifEmpty { "?" } + (if (live) "" else " \u00B7 " + T.t("\u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7 \u05DB\u05E8\u05D2\u05E2")), color = text1, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(
                            (if (old) "\u2B06\uFE0F " + T.t("\u05D9\u05E9 \u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D9\u05D5\u05EA\u05E8") else "\u2705 " + T.t("\u05DE\u05E2\u05D5\u05D3\u05DB\u05DF")) +
                                (if (ag.s("updErr").isEmpty()) "" else " \u00B7 \u26A0\uFE0F " + ag.s("updErr")),
                            color = if (old) warning else text2, fontSize = 13.sp)
                        if (ag.getBoolean("autoUpd") == true) OutlinedButton(onClick = { agentUpdate(ag.id); toast(T.t("\u05D4\u05DE\u05D7\u05E9\u05D1 \u05D1\u05D5\u05D3\u05E7 \u05D0\u05DD \u05D9\u05E9 \u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D5\u05DE\u05EA\u05E7\u05D9\u05DF \u05D0\u05D5\u05EA\u05D4 (\u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA)")) }, Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
                            Text("\u2B06\uFE0F " + T.t("\u05E2\u05D3\u05DB\u05DF \u05E2\u05DB\u05E9\u05D9\u05D5"), color = text1)
                        }
                        else Text(T.t("\u05D2\u05E8\u05E1\u05D4 \u05D9\u05E9\u05E0\u05D4 \u05DE\u05D3\u05D9 \u05DC\u05E2\u05D3\u05DB\u05D5\u05DF \u05DE\u05E8\u05D7\u05D5\u05E7: \u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05EA\u05E7\u05D9\u05DF \u05D1\u05D5 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D0\u05EA On IT \u05DC-Windows"), color = warning, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { agentsUpd = false }) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /** Add (d == null) or edit a device - managers only (the cloud rules check it too). */
    @Composable
    private fun EditDialog(d: DocumentSnapshot?, pr: Pre?) {
        val now = System.currentTimeMillis()
        var name by remember { mutableStateOf(d?.s("name") ?: pr?.name ?: "") }
        var kind by remember { mutableStateOf(d?.s("kind")?.ifEmpty { "router" } ?: pr?.kind?.ifEmpty { null } ?: "router") }
        var host by remember { mutableStateOf(d?.s("host") ?: "") }
        var port by remember { mutableStateOf(d?.ports()?.joinToString(", ") ?: "") }
        var ping by remember { mutableStateOf(d?.ping() ?: true) }
        var client by remember { mutableStateOf(d?.s("client") ?: startClient().first) }
        var cphone by remember { mutableStateOf(d?.s("clientPhone") ?: startClient().second) }
        var slowMs by remember { mutableStateOf(if (d == null || d.n("slowMs") == 0L) "" else d.n("slowMs").toString()) }
        // 10.439: what the device IS - its address (whoever answers there) or its MAC (the address may change)
        var idBy by remember { mutableStateOf(if (d?.s("idBy") == "mac") "mac" else "ip") }
        val sites = remember {
            val l = agents.map { "pc:" + it.id to "\uD83D\uDDA5\uFE0F " + it.id + if (now - it.n("at") < FRESH) "" else " " + T.t("(\u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7)") }.toMutableList()
            val cur = d?.s("site") ?: ""
            if (cur.startsWith("pc:") && l.none { it.first == cur }) l += cur to "\uD83D\uDDA5\uFE0F " + cur.removePrefix("pc:")
            l += "cloud" to "\u2601\uFE0F " + T.t("\u05D4\u05E2\u05E0\u05DF \u2013 \u05DB\u05EA\u05D5\u05D1\u05EA \u05E6\u05D9\u05D1\u05D5\u05E8\u05D9\u05EA")
            l
        }
        var site by remember { mutableStateOf(d?.s("site")?.ifEmpty { null } ?: sites.first().first) }
        var on by remember { mutableStateOf(d == null || !d.off()) }
        var nt by remember { mutableStateOf(d?.notify() ?: "me") }
        var bad by remember { mutableStateOf(false) }
        var askDelete by remember { mutableStateOf(false) }
        val close = { editing = null }
        val ltr = TextStyle(textDirection = TextDirection.Ltr)

        AlertDialog(
            onDismissRequest = close,
            title = { Text(if (d == null) "\u2795 " + T.t("\u05E6\u05D9\u05D5\u05D3 \u05D7\u05D3\u05E9 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8") else "\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05EA \u05E6\u05D9\u05D5\u05D3")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(T.t("\u05E9\u05DD")) }, placeholder = { Text(T.t("\u05E0\u05EA\u05D1 \u05E8\u05D0\u05E9\u05D9 \u2013 \u05DE\u05E9\u05E8\u05D3")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Picker(T.t("\u05E1\u05D5\u05D2"), KINDS, kind) { kind = it }
                    OutlinedTextField(host, { host = it.trim(); bad = false }, label = { Text(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA IP / \u05E9\u05DD \u05DE\u05D7\u05E9\u05D1")) }, placeholder = { Text("192.168.1.1") },
                        singleLine = true, isError = bad, textStyle = ltr, modifier = Modifier.fillMaxWidth(),
                        supportingText = { if (bad) Text(T.t("\u05DB\u05EA\u05D5\u05D1\u05EA \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4")) })
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { ping = !ping }) { Checkbox(ping, { ping = it }); Text("ping", color = text1) }
                    OutlinedTextField(port, { port = it.filter { c -> c.isDigit() || c == ',' || c == ' ' }.take(80) }, label = { Text(T.t("\u05E4\u05D5\u05E8\u05D8\u05D9\u05DD \u05DC\u05DE\u05E2\u05E7\u05D1 (\u05E4\u05E1\u05D9\u05E7 \u05D1\u05D9\u05DF \u05E4\u05D5\u05E8\u05D8\u05D9\u05DD; \u05E8\u05D9\u05E7 = \u05E8\u05E7 ping)")) },
                        placeholder = { Text("80, 443, 554") }, singleLine = true, textStyle = ltr, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    ClientField(client, cphone, T.t("\u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E7\u05D5\u05DD")) { n, p -> client = n; cphone = p }
                    if (d == null && pr != null && pr.mac.isNotEmpty()) Text("MAC: \u200E" + pr.mac + "\u200F", color = text2, fontSize = 12.sp)
                    OutlinedTextField(slowMs, { slowMs = it.filter(Char::isDigit).take(5) }, label = { Text(T.t("\u05D4\u05EA\u05E8\u05D0\u05EA \u05D0\u05D9\u05D8\u05D9\u05D5\u05EA \u05DE\u05E2\u05DC (ms; \u05E8\u05D9\u05E7 = \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9)")) },
                        singleLine = true, textStyle = ltr, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    if (d?.s("check") != "fdb") Picker("\uD83C\uDFF7\uFE0F " + T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8"), listOf("ip" to T.t("\u05DC\u05E4\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA \u05D4-IP"), "mac" to T.t("\u05DC\u05E4\u05D9 \u05D4-MAC (\u05D4-IP \u05D9\u05DB\u05D5\u05DC \u05DC\u05D4\u05E9\u05EA\u05E0\u05D5\u05EA)")), idBy) { idBy = it }
                    Picker(T.t("\u05E0\u05D1\u05D3\u05E7 \u05DE"), sites, site) { site = it }
                    Picker("\uD83D\uDCF2 " + T.t("\u05D4\u05D5\u05D3\u05E2\u05D4 \u05D1\u05E0\u05D9\u05EA\u05D5\u05E7 / \u05D1\u05D7\u05D6\u05E8\u05D4"), NOTIFY, nt) { nt = it }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { on = !on }) {
                        Checkbox(on, { on = it }); Text(T.t("\u05E4\u05E2\u05D9\u05DC \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8"), color = text1)
                    }
                    if (agents.isEmpty()) Text(T.t("\u2139\uFE0F \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E8\u05E9\u05EA \u05D4\u05E4\u05E0\u05D9\u05DE\u05D9\u05EA \u05E0\u05D1\u05D3\u05E7 \u05E8\u05E7 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05E2\u05DD On IT \u05DC-Windows \u05D1\u05D0\u05D5\u05EA\u05D4 \u05E8\u05E9\u05EA. \u05D1\u05DC\u05D9 \u05DE\u05D7\u05E9\u05D1 \u05DB\u05D6\u05D4 \u2013 \u05E8\u05E7 \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA \u05E6\u05D9\u05D1\u05D5\u05E8\u05D9\u05D5\u05EA (\u2601\uFE0F \u05E2\u05E0\u05DF)."), color = warning, fontSize = 12.sp)
                    if (d != null) TextButton(onClick = { askDelete = true }) { Text("\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8"), color = danger) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!MonLogic.hostOk(host) && !(host.isEmpty() && d?.s("check") == "behind")) { bad = true; return@Button }
                    val m = hashMapOf<String, Any>("name" to name.trim().ifEmpty { host }, "kind" to kind, "host" to host, "port" to (MonLogic.parsePorts(port).firstOrNull() ?: 0), "ports" to MonLogic.parsePorts(port),
                        "ping" to (ping || MonLogic.parsePorts(port).isEmpty()),
                        "site" to site, "on" to on, "slowMs" to (slowMs.toLongOrNull() ?: 0L), "notify" to nt, "tellClient" to (nt != "me"))
                    if (d?.s("check") != "fdb") m["idBy"] = idBy
                    m += clientData(client, cphone)
                    if (d == null && pr != null && pr.mac.isNotEmpty()) m["mac"] = pr.mac
                    if (d == null) {
                        val t = System.currentTimeMillis()
                        m += mapOf("st" to "unknown", "since" to t, "at" to 0, "ms" to 0, "ticket" to "", "by" to (Cloud.user()?.uid ?: ""), "created" to t)
                        Cloud.col("monDevices").add(m).addOnSuccessListener { ask(it.id) }.addOnFailureListener { toast(T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + ": " + it.message) }
                    } else d.reference.update(m).addOnFailureListener { toast(T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + ": " + it.message) }
                    close()
                }) { Text("\uD83D\uDCBE " + T.t("\u05E9\u05DE\u05D5\u05E8")) }
            },
            dismissButton = { TextButton(onClick = close) { Text(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC")) } }
        )
        if (askDelete && d != null) AlertDialog(
            onDismissRequest = { askDelete = false }, text = { Text(T.t("\u05DC\u05DE\u05D7\u05D5\u05E7 \u05D0\u05EA") + " " + d.title() + " " + T.t("\u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8?")) },
            confirmButton = { TextButton(onClick = { d.reference.delete(); askDelete = false; close() }) { Text(T.t("\u05DE\u05D7\u05E7"), color = danger) } },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC")) } }
        )
    }

    /**
     * \uD83D\uDD0D A network scan by a PC with On IT for Windows (1.5+): every address of its network, who answers, the open common ports.
     * Here: ask a PC to scan (or see its last scan), tick devices, name them, choose ping / ports -> added to the monitoring.
     */
    /** A scanned device ticked for adding: its suggested name (client card / DNS / AI), kind, ping, MAC and model. */
    private fun newPick(h: Map<*, *>): Pick {
        val ai = h["ai"] as? Map<*, *>
        val aiLabel = ai?.get("label") as? String ?: ""
        val owner = (h["owner"] as? Map<*, *>)?.get("name") as? String ?: ""
        val ownerDev = (h["owner"] as? Map<*, *>)?.get("dev") as? String ?: owner
        // checked on port 80 by default (another open port if 80 is closed), not ping; ping only when no port is open, or ticked as an extra
        val dp = MonLogic.defaultPort((h["ports"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList())
        val sw = (h["switcher"] as? Map<*, *>)?.get("name") as? String ?: ""   // \u26A1 a Switcher: its name in the Switcher app
        return Pick((if (ownerDev.isNotEmpty()) ownerDev else sw.trim().ifEmpty { (h["name"] as? String ?: "").substringBefore('.') }).ifEmpty { aiLabel }, ai?.get("kind") as? String ?: h["kind"] as? String ?: "other",
            dp == null, if (dp == null) emptySet() else setOf(dp), h["mac"] as? String ?: "", h["vendor"] as? String ?: "", fpModel(h).ifEmpty { listOfNotNull(ai?.get("brand") as? String, ai?.get("model") as? String).filter { it.isNotEmpty() }.joinToString(" ") })
    }
    /** \uD83D\uDCDF the exact model read from the device itself during the scan (D-Link HNAP / UPnP / its login page), "" if none */
    private fun fpModel(h: Map<*, *>): String {
        val m = (h["fp"] as? Map<*, *>)?.get("model") as? Map<*, *> ?: return ""
        val model = m["model"] as? String ?: ""
        return if (model.isEmpty()) "" else listOf(m["maker"] as? String ?: "", model).filter { it.isNotEmpty() }.joinToString(" ")
    }

    @Composable
    private fun ScanDialog() {
        val close = { scanning = false }
        val now = System.currentTimeMillis()
        val live = agents.filter { now - it.n("at") < FRESH }.ifEmpty { agents.toList() }
        // \uD83D\uDCF1 the phone itself can scan the Wi-Fi it is on (at a client's site, with no agent PC there)
        val phoneId = remember { "phone-" + android.os.Build.MODEL.replace(Regex("[^A-Za-z0-9_-]"), "-") }
        var pc by remember { mutableStateOf(live.firstOrNull()?.id ?: phoneId) }
        val onPhone = pc == phoneId
        var prog by remember { mutableStateOf("") }
        // devices found by the phone are checked by an agent PC: which one
        var target by remember { mutableStateOf(live.firstOrNull()?.id ?: "") }
        val site = "pc:" + if (onPhone) target else pc
        var res by remember { mutableStateOf<DocumentSnapshot?>(null) }
        var asked by remember { mutableStateOf(0L) }
        // what to scan: empty = the whole network by its real mask; else ranges (10.0.0.0/16, 10.0.1.1-10.0.3.254), kept per scanner
        val scanSp = getSharedPreferences("mon", MODE_PRIVATE)
        var targets by remember(pc) { mutableStateOf(scanSp.getString("scanT_$pc", "") ?: "") }
        val ownNet = remember { PhoneScan.ownNet()?.second ?: "" }
        val picks = remember { mutableStateMapOf<String, Pick>() }
        val drops = remember { mutableStateMapOf<String, Boolean>() }   // monitored devices whose tick was removed -> out of the monitoring
        var client by remember { mutableStateOf(startClient().first) }
        var cphone by remember { mutableStateOf(startClient().second) }
        DisposableEffect(pc) {
            val r = if (pc.isEmpty()) null else Cloud.col("monScans").document(pc).addSnapshotListener { s, _ -> if (s != null && s.exists()) res = s }
            onDispose { r?.remove() }
        }
        val hosts = (res?.get("hosts") as? List<*>)?.mapNotNull { it as? Map<*, *> }?.filter { it["me"] != true } ?: emptyList()
        val at = res?.n("at") ?: 0L
        val busy = asked > 0 && at < asked
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDD0D \u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Picker(T.t("\u05E1\u05D5\u05E8\u05E7 \u05DE\u05D4\u05DE\u05D7\u05E9\u05D1"), listOf(phoneId to "\uD83D\uDCF1 " + T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05D4\u05D6\u05D4 (\u05D4-Wi-Fi \u05E9\u05D4\u05D5\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05D0\u05DC\u05D9\u05D5)")) + agents.map { it.id to "\uD83D\uDDA5\uFE0F " + it.id }, pc) { pc = it; res = null; drops.clear(); picks.clear(); asked = 0L }
                    if (onPhone) Text(T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05E1\u05D5\u05E8\u05E7 \u05D1\u05E2\u05E6\u05DE\u05D5 \u05D0\u05EA \u05E8\u05E9\u05EA \u05D4-Wi-Fi \u05E9\u05D4\u05D5\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05D0\u05DC\u05D9\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5 \u2013 \u05D1\u05DC\u05D9 \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05D1\u05D0\u05EA\u05E8. \u05D1\u05DC\u05D9 \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA MAC (\u05D0\u05E0\u05D3\u05E8\u05D5\u05D0\u05D9\u05D3 \u05DC\u05D0 \u05E0\u05D5\u05EA\u05DF \u05D0\u05D5\u05EA\u05DF)."), color = text2, fontSize = 12.sp)
                    OutlinedTextField(targets, { targets = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        label = { Text(T.t("\u05D8\u05D5\u05D5\u05D7 \u05DC\u05E1\u05E8\u05D9\u05E7\u05D4 (\u05E8\u05D9\u05E7 = \u05DB\u05DC \u05D4\u05E8\u05E9\u05EA)")) },
                        placeholder = { Text(if (onPhone && ownNet.isNotEmpty()) ownNet else "10.0.0.0/16", color = text2) })
                    Text(T.t("\u05E8\u05D9\u05E7 \u2013 \u05DB\u05DC \u05D4\u05E8\u05E9\u05EA \u05DC\u05E4\u05D9 \u05DE\u05E1\u05DB\u05EA \u05D4\u05E8\u05E9\u05EA \u05D4\u05D0\u05DE\u05D9\u05EA\u05D9\u05EA (\u05DC\u05D0 \u05E8\u05E7 /24). \u05D0\u05E4\u05E9\u05E8 \u05DB\u05DE\u05D4 \u05D8\u05D5\u05D5\u05D7\u05D9\u05DD \u05D1\u05E4\u05E1\u05D9\u05E7: 10.0.0.0/16 \u00B7 10.0.0.0/22 \u00B7 192.168.1.1-192.168.3.254. \u05E2\u05D3 65,536 \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA.") +
                        (if (onPhone && ownNet.isNotEmpty()) " " + T.t("\u05D4\u05E8\u05E9\u05EA \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF:") + " " + ownNet else ""), color = text2, fontSize = 12.sp)
                    // \u2B06\uFE0F the chosen agent PC: its version; an old one ignores the ranges - update it from here
                    if (!onPhone) agents.firstOrNull { it.id == pc }?.let { ag ->
                        val ver = ag.s("ver")
                        val old = ag.getBoolean("scanRanges") != true
                        Text("\uD83D\uDDA5\uFE0F " + pc + " \u00B7 " + T.t("\u05D2\u05E8\u05E1\u05D4") + " " + ver.ifEmpty { T.t("\u05D9\u05E9\u05E0\u05D4 (\u05DC\u05E4\u05E0\u05D9 1.8)") } +
                            (if (ag.getBoolean("autoUpd") == true) " \u00B7 \u2B06\uFE0F " + T.t("\u05DE\u05EA\u05E2\u05D3\u05DB\u05DF \u05DC\u05D1\u05D3") else "") +
                            (if (ag.s("updErr").isNotEmpty()) " \u00B7 \u26A0\uFE0F " + ag.s("updErr") else ""), color = if (old) warning else text2, fontSize = 12.sp)
                        if (old) Text(T.t("\u26A0\uFE0F \u05D4\u05DE\u05D7\u05E9\u05D1 \u05D4\u05D6\u05D4 \u05D1\u05D2\u05E8\u05E1\u05D4 \u05D9\u05E9\u05E0\u05D4: \u05D4\u05D5\u05D0 \u05E1\u05D5\u05E8\u05E7 \u05E8\u05E7 /24 \u05D5\u05DE\u05EA\u05E2\u05DC\u05DD \u05DE\u05D4\u05D8\u05D5\u05D5\u05D7. \u05E6\u05E8\u05D9\u05DA \u05DC\u05D4\u05EA\u05E7\u05D9\u05DF \u05D1\u05D5 \u05E4\u05E2\u05DD \u05D0\u05D7\u05EA \u05D0\u05EA On IT \u05DC-Windows 1.8 \u2013 \u05DE\u05DB\u05D0\u05DF \u05D5\u05D4\u05DC\u05D0\u05D4 \u05D4\u05D5\u05D0 \u05DE\u05EA\u05E2\u05D3\u05DB\u05DF \u05DC\u05D1\u05D3."), color = warning, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        if (ag.getBoolean("autoUpd") == true) OutlinedButton(onClick = {
                            val u = Cloud.user() ?: return@OutlinedButton
                            Cloud.col("monReq").add(mapOf("by" to u.uid, "at" to System.currentTimeMillis(), "dev" to "update", "kind" to "update", "pc" to pc))
                            toast(T.t("\u2B06\uFE0F \u05D4\u05DE\u05D7\u05E9\u05D1 \u05D1\u05D5\u05D3\u05E7 \u05D0\u05DD \u05D9\u05E9 \u05D2\u05E8\u05E1\u05D4 \u05D7\u05D3\u05E9\u05D4 \u05D5\u05DE\u05EA\u05E7\u05D9\u05DF \u05D0\u05D5\u05EA\u05D4 (\u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA)"))
                        }, Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("\u2B06\uFE0F " + T.t("\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05D4\u05DE\u05D7\u05E9\u05D1 \u05E2\u05DB\u05E9\u05D9\u05D5"), color = text1) }
                    }
                    Button(onClick = {
                        val u = Cloud.user() ?: return@Button
                        val tg = targets.trim()
                        if (tg.isNotEmpty()) { val e = PhoneScan.Ranges.parse(tg).second; if (e != null) { toast(e); return@Button } }
                        scanSp.edit().putString("scanT_$pc", tg).apply()
                        if (onPhone) {
                            // the phone scans by itself; the result is kept like a PC's scan, so the server identifies the devices
                            if (PhoneScan.wifi() == null) { toast(T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC-Wi-Fi")); return@Button }
                            asked = System.currentTimeMillis()
                            prog = ""
                            Thread {
                                val r = PhoneScan.run(this@MonitorActivity, phoneId, tg) { stage, d, t, f ->
                                    runOnUiThread { prog = if (stage == "ping") "\uD83D\uDD0D $d/$t \u00B7 " + T.t("\u05E0\u05DE\u05E6\u05D0\u05D5") + " $f" else "\uD83D\uDD0C $d/$t" }
                                }
                                runOnUiThread {
                                    val data = r.data
                                    if (data == null) { asked = 0L; toast("\uD83D\uDD0D " + T.t("\u05D4\u05E1\u05E8\u05D9\u05E7\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + (if (r.error == "wifi") " \u2013 " + T.t("\u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC-Wi-Fi") else if (r.error != null && r.error != "busy") " \u2013 " + r.error else "")) }
                                    else Cloud.col("monScans").document(phoneId).set(data + mapOf("by" to u.uid)).addOnFailureListener { asked = 0L; toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
                                }
                            }.start()
                            return@Button
                        }
                        asked = System.currentTimeMillis()
                        Cloud.col("monReq").add(mapOf("by" to u.uid, "at" to asked, "dev" to "scan", "kind" to "scan", "pc" to pc, "targets" to tg))
                    }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = pc.isNotEmpty() && !busy) {
                        Text(if (busy && onPhone) "\u23F3 " + T.t("\u05E1\u05D5\u05E8\u05E7\u2026") + " " + prog else if (busy) T.t("\u23F3 \u05E1\u05D5\u05E8\u05E7\u2026 (\u05DB\u05D3\u05E7\u05D4\u2013\u05E9\u05EA\u05D9\u05D9\u05DD)") else if (at > 0) T.t("\uD83D\uDD04 \u05E1\u05E8\u05D5\u05E7 \u05E9\u05D5\u05D1") else T.t("\uD83D\uDD0D \u05E1\u05E8\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), fontSize = 16.sp)
                    }
                    if (at > 0) Text(T.t("\u05E0\u05DE\u05E6\u05D0\u05D5") + " ${hosts.size} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u00B7 \u05E0\u05E1\u05E8\u05E7 \u05D1-") + hm(at) + " \u00B7 " +
                        ((res?.get("nets") as? List<*>)?.joinToString(", ") ?: ""), color = text2, fontSize = 13.sp)
                    if (hosts.isNotEmpty() && res?.get("identAt") == null) Text(T.t("\u23F3 \u05D4\u05D6\u05D9\u05D4\u05D5\u05D9 \u05E9\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD (\u05D9\u05E6\u05E8\u05DF + AI) \u05DE\u05D2\u05D9\u05E2 \u05EA\u05D5\u05DA \u05DB\u05DE\u05D4 \u05E9\u05E0\u05D9\u05D5\u05EA\u2026"), color = warning, fontSize = 12.sp)
                    ClientField(client, cphone, T.t("\u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E7\u05D5\u05DD \u05DC\u05DB\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD")) { n, p -> client = n; cphone = p }
                    if (onPhone && hosts.isNotEmpty()) {
                        if (agents.isEmpty()) Text(T.t("\u05DB\u05D3\u05D9 \u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DC\u05E0\u05D9\u05D8\u05D5\u05E8 \u05E6\u05E8\u05D9\u05DA \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05E9\u05D9\u05D1\u05D3\u05D5\u05E7 \u05D0\u05D5\u05EA\u05DD (\u05D0\u05E4\u05E9\u05E8 \u05DC\u05D7\u05D1\u05E8 \u05DE\u05D7\u05E9\u05D1 \u05D1\u05D0\u05EA\u05E8 \u05D1\u05E7\u05D5\u05D3). \u05D1\u05D9\u05E0\u05EA\u05D9\u05D9\u05DD \u05D4\u05E1\u05E8\u05D9\u05E7\u05D4 \u05DE\u05E8\u05D0\u05D4 \u05DE\u05D4 \u05D9\u05E9 \u05D1\u05E8\u05E9\u05EA."), color = warning, fontSize = 13.sp)
                        else Picker(T.t("\u05DE\u05D9 \u05D9\u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05D9\u05EA\u05D5\u05D5\u05E1\u05E4\u05D5"), agents.map { it.id to "\uD83D\uDDA5\uFE0F " + it.id }, target) { target = it; drops.clear() }
                    }
                    // \u2611 select all: tick every device that is not monitored yet in one go (a second press clears them)
                    val fresh = hosts.filter { val ip = it["ip"] as? String; ip != null && !(site != "pc:" && devs.any { d -> d.s("host") == ip && d.s("site") == site }) }
                    if (fresh.size > 1) {
                        val all = fresh.all { picks.containsKey(it["ip"] as String) }
                        OutlinedButton(onClick = {
                            if (all) fresh.forEach { picks.remove(it["ip"] as String) }
                            else fresh.forEach { h -> val ip = h["ip"] as String; if (!picks.containsKey(ip)) picks[ip] = newPick(h) }
                        }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(if (all) "\u2B1C " + T.t("\u05D1\u05D8\u05DC \u05D1\u05D7\u05D9\u05E8\u05EA \u05D4\u05DB\u05DC") else "\u2611\uFE0F " + T.t("\u05D1\u05D7\u05E8 \u05D4\u05DB\u05DC") + " (${fresh.size})", fontSize = 15.sp)
                        }
                    }
                    hosts.forEach { h ->
                        val ip = h["ip"] as? String ?: return@forEach
                        // "already monitored" is per checking PC: two sites may use the same addresses (192.168.1.x)
                        val known = site != "pc:" && devs.any { it.s("host") == ip && it.s("site") == site }
                        val mine = known   // monitored from this PC: unticking removes it
                        val drop = drops[ip] == true
                        val open = (h["ports"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
                        val pk = picks[ip]
                        val ai = h["ai"] as? Map<*, *>
                        val aiLabel = ai?.get("label") as? String ?: ""
                        val vendor = h["vendor"] as? String ?: ""
                        // its MAC is written in a client's card (found by the server): the device is that client's
                        val owner = (h["owner"] as? Map<*, *>)?.get("name") as? String ?: ""
                        val ownerDev = (h["owner"] as? Map<*, *>)?.get("dev") as? String ?: owner   // "<client> - <its role>"
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (pk != null) Color(Theme.MINT_CONTAINER) else surface)) {
                            Column(Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = !known || mine) {
                                    if (known) { if (drop) drops.remove(ip) else drops[ip] = true }
                                    else if (pk == null) picks[ip] = newPick(h)
                                    else picks.remove(ip)
                                }) {
                                    if (!known) Checkbox(pk != null, null) else if (mine) Checkbox(!drop, null)
                                    Column {
                                        Text("\u200E$ip\u200F" + ((h["name"] as? String)?.let { if (it.isEmpty()) "" else " \u00B7 $it" } ?: ""), color = text1, fontWeight = FontWeight.Bold)
                                        if (aiLabel.isNotEmpty()) Text("\uD83E\uDD16 " + aiLabel + ((ai?.get("model") as? String)?.let { if (it.isEmpty()) "" else " \u00B7 $it" } ?: ""), color = mint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        fpModel(h).let { if (it.isNotEmpty()) Text("\uD83D\uDCDF " + it, color = text1, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                                        if (vendor.isNotEmpty()) Text("\uD83C\uDFF7\uFE0F " + vendor, color = text2, fontSize = 12.sp)
                                        if (owner.isNotEmpty()) Text("\uD83D\uDC64 $owner \uD83D\uDD17 " + T.t("\u05D4-MAC \u05E8\u05E9\u05D5\u05DD \u05D1\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7"), color = mint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text(kindLabel(ai?.get("kind") as? String ?: h["kind"] as? String) + (if (open.isEmpty()) "" else " \u00B7 " + open.joinToString(", ")) +
                                            (if (known && !drop) " \u00B7 " + T.t("\u2705 \u05DB\u05D1\u05E8 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8") else "") +
                                            (if (h["ping"] == false) " \u00B7 " + T.t("\u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4 \u05DC-ping") else ""), color = text2, fontSize = 12.sp)
                                        if (drop) Text("\uD83D\uDDD1\uFE0F " + T.t("\u05D9\u05D5\u05E1\u05E8 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8"), color = danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                if (pk != null) {
                                    OutlinedTextField(pk.name, { picks[ip] = pk.copy(name = it) }, label = { Text(T.t("\u05E9\u05DD")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    Picker(T.t("\u05E1\u05D5\u05D2"), KINDS, pk.kind) { picks[ip] = pk.copy(kind = it) }
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { picks[ip] = pk.copy(ping = !pk.ping) }) {
                                        Checkbox(pk.ping, null); Text("ping", color = text1)
                                    }
                                    open.forEach { p ->
                                        val on = p in pk.ports
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { picks[ip] = pk.copy(ports = if (on) pk.ports - p else pk.ports + p) }) {
                                            Checkbox(on, null); Text("$p" + (MonLogic.PORT_NAMES[p]?.let { " $it" } ?: ""), color = text1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val t = System.currentTimeMillis()
                    val cd = clientData(client, cphone)
                    picks.forEach { (ip, pk) ->
                        val ports = pk.ports.sorted()
                        val ow = hosts.firstOrNull { it["ip"] == ip }?.get("owner") as? Map<*, *>   // the client whose card has this MAC, not the one chosen for all
                        Cloud.col("monDevices").add(hashMapOf<String, Any>("name" to pk.name.ifEmpty { ip }, "kind" to pk.kind, "host" to ip, "port" to (ports.firstOrNull() ?: 0),
                            "ports" to ports, "ping" to (pk.ping || ports.isEmpty()), "mac" to pk.mac, "vendor" to pk.vendor, "model" to pk.model, "client" to (ow?.get("name") as? String ?: cd["client"] ?: ""), "clientPhone" to (if (ow != null) (ow["phone"] as? String ?: "") else (cd["clientPhone"] ?: "")), "site" to site, "on" to true,
                            "st" to "unknown", "since" to t, "at" to 0, "ms" to 0, "ticket" to "", "by" to (Cloud.user()?.uid ?: ""), "created" to t))
                    }
                    if (picks.isNotEmpty()) { toast("\u2705 " + picks.size + " " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E0\u05D5\u05E1\u05E4\u05D5 \u05DC\u05E0\u05D9\u05D8\u05D5\u05E8")); ask("all") }
                    // the tick was removed from a monitored device: out of the monitoring
                    val gone = devs.filter { drops[it.s("host")] == true && it.s("site") == site }
                    gone.forEach { it.reference.delete() }
                    if (gone.isNotEmpty()) toast("\uD83D\uDDD1\uFE0F " + gone.size + " " + T.t("\u05D4\u05D5\u05E1\u05E8\u05D5 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8"))
                    close()
                }, enabled = (picks.isNotEmpty() && site != "pc:") || drops.isNotEmpty()) {
                    Text(listOfNotNull(if (picks.isNotEmpty() || drops.isEmpty()) "\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3") + " (${picks.size})" else null,
                        if (drops.isNotEmpty()) "\uD83D\uDDD1\uFE0F " + T.t("\u05D4\u05E1\u05E8") + " (${drops.size})" else null).joinToString(" \u00B7 "))
                }
            },
            dismissButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /**
     * \uD83D\uDEF0\uFE0F Connect an agent PC with a one-time code (no Google account): the manager adds orgs/{org}/agentCodes/{id},
     * the server fills in the code; on the PC it is typed in On IT for Windows' sign-in screen. Such an agent sees its own PC's devices only.
     */
    @Composable
    private fun AgentCodeDialog() {
        val close = { coding = false }
        var client by remember { mutableStateOf(startClient().first) }
        var cphone by remember { mutableStateOf(startClient().second) }
        var ref by remember { mutableStateOf<com.google.firebase.firestore.DocumentReference?>(null) }
        var doc by remember { mutableStateOf<DocumentSnapshot?>(null) }
        var busy by remember { mutableStateOf(false) }
        DisposableEffect(ref) {
            val r = ref?.addSnapshotListener { s, _ -> if (s != null) doc = s }
            onDispose { r?.remove() }
        }
        val code = doc?.s("code") ?: ""
        val shown = if (code.length == 8) code.substring(0, 4) + "-" + code.substring(4) else code
        AlertDialog(
            onDismissRequest = close,
            title = { Text("\uD83D\uDEF0\uFE0F " + T.t("\u05D7\u05D9\u05D1\u05D5\u05E8 \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05D1\u05E7\u05D5\u05D3")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(T.t("\u05DC\u05DE\u05D7\u05E9\u05D1 \u05D1\u05D0\u05EA\u05E8 \u05E9\u05DC \u05DC\u05E7\u05D5\u05D7, \u05D1\u05DC\u05D9 \u05D7\u05E9\u05D1\u05D5\u05DF Google: \u05DE\u05E4\u05D9\u05E7\u05D9\u05DD \u05E7\u05D5\u05D3 \u05D7\u05D3-\u05E4\u05E2\u05DE\u05D9 (24 \u05E9\u05E2\u05D5\u05EA) \u05D5\u05DE\u05E7\u05DC\u05D9\u05D3\u05D9\u05DD \u05D0\u05D5\u05EA\u05D5 \u05D1-On IT \u05DC-Windows, \u05D1\u05DE\u05E1\u05DA \u05D4\u05DB\u05E0\u05D9\u05E1\u05D4 \u2190 \"\u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8\". \u05D4\u05E1\u05D5\u05DB\u05DF \u05E8\u05D5\u05D0\u05D4 \u05D5\u05D1\u05D5\u05D3\u05E7 \u05E8\u05E7 \u05D0\u05EA \u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05DC \u05D4\u05DE\u05D7\u05E9\u05D1 \u05E9\u05DC\u05D5."), color = text2, fontSize = 13.sp)
                    if (code.isEmpty()) {
                        ClientField(client, cphone, T.t("\u05DC\u05E7\u05D5\u05D7 / \u05D0\u05EA\u05E8 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)")) { n, p -> client = n; cphone = p }
                        Button(onClick = {
                            val u = Cloud.user() ?: return@Button
                            busy = true
                            Cloud.col("agentCodes").add(hashMapOf<String, Any>("by" to u.uid, "client" to client.trim().take(100), "clientPhone" to cphone.take(30), "at" to System.currentTimeMillis()))
                                .addOnSuccessListener { ref = it }
                                .addOnFailureListener { busy = false; toast(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
                        }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy) {
                            Text(if (busy) "\u23F3 " + T.t("\u05DE\u05E4\u05D9\u05E7 \u05E7\u05D5\u05D3\u2026") else "\u2795 " + T.t("\u05D4\u05E4\u05E7 \u05E7\u05D5\u05D3"), fontSize = 16.sp)
                        }
                    } else {
                        Text("\u200E$shown\u200F", color = mint, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(),
                            style = TextStyle(textDirection = TextDirection.Ltr, letterSpacing = 3.sp))
                        Text(T.t("\u05D1\u05EA\u05D5\u05E7\u05E3 \u05E2\u05D3") + " " + hm(doc?.n("exp") ?: 0L) + " \u00B7 " + T.t("\u05DC\u05E9\u05D9\u05DE\u05D5\u05E9 \u05D0\u05D7\u05D3"), color = text2, fontSize = 13.sp)
                        OutlinedButton(onClick = {
                            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                                T.t("\u05E7\u05D5\u05D3 \u05D7\u05D9\u05D1\u05D5\u05E8 \u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8 \u05DC-On IT") + ": $shown\n" + T.t("On IT \u05DC-Windows") + ": https://github.com/rondorit/contacts/releases/tag/desktop"), null))
                        }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("\uD83D\uDCE4 " + T.t("\u05E9\u05DC\u05D7 \u05D0\u05EA \u05D4\u05E7\u05D5\u05D3"), color = text1, fontSize = 16.sp) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /** A device ticked in the scan: its name, kind and what to check. */
    private data class Pick(val name: String, val kind: String, val ping: Boolean, val ports: Set<Int>, val mac: String, val vendor: String = "", val model: String = "")

    /** A choice from a short list (kind / which PC checks). */
    @Composable
    private fun Picker(label: String, options: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
        var open by remember { mutableStateOf(false) }
        Column {
            Text(label, color = text2, fontSize = 13.sp)
            Box {
                OutlinedButton(onClick = { open = true }, Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = text1)) {
                    Text((options.firstOrNull { it.first == value }?.second ?: value) + "  \u25BE", Modifier.fillMaxWidth())
                }
                DropdownMenu(open, { open = false }) {
                    options.forEach { (k, v) -> DropdownMenuItem(text = { Text(v) }, onClick = { onPick(k); open = false }) }
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
