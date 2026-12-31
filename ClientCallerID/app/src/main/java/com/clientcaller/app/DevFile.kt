package com.clientcaller.app

import android.app.Activity
import android.app.AlertDialog
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.firestore.DocumentSnapshot
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * \uD83D\uDD2C The file of a monitored device (orgs/{org}/devProfiles/{MAC}): what the agent PC's deep investigation found - maker, model,
 * firmware, serial, ports, the login that worked, and the devices behind it. Managers only. The investigation itself runs on the
 * agent PC (On IT for Windows 1.9.16+): once when the device is added, again when it is back after a fault, or when asked here.
 * text() and askOf() are pure (DevFileTest).
 */
object DevFile {
    fun macKey(m: String?): String = (m ?: "").uppercase().filter { it in "0123456789ABCDEF" }
    private fun fmt(t: Long): String = if (t <= 0) "" else SimpleDateFormat("d.M.yy HH:mm", Locale.US).format(Date(t))
    private fun Map<*, *>.s(k: String): String = (this[k] as? String)?.trim() ?: ""
    private fun Map<*, *>.n(k: String): Long = (this[k] as? Number)?.toLong() ?: 0L
    private fun Map<*, *>.m(k: String): Map<*, *> = this[k] as? Map<*, *> ?: emptyMap<String, Any>()
    private fun Map<*, *>.l(k: String): List<Map<*, *>> = (this[k] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()

    private val SRC = mapOf("manual" to "\u05D4\u05D5\u05D6\u05E0\u05D4 \u05D9\u05D3\u05E0\u05D9\u05EA", "ssh" to "\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05E0\u05E9\u05DE\u05E8\u05D4 \u05DC-SSH", "saved" to "\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05E0\u05E9\u05DE\u05E8\u05D4 \u05D1\u05EA\u05D7\u05E7\u05D5\u05E8 \u05D4\u05E7\u05D5\u05D3\u05DD", "net" to "\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA",
        "org" to "\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05D1\u05E8\u05D9\u05E8\u05EA \u05D4\u05DE\u05D7\u05D3\u05DC \u05E9\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF", "factory" to "\u05E1\u05D9\u05E1\u05DE\u05EA \u05D4\u05D9\u05E6\u05E8\u05DF (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC!)")

    /** The profile as text. who: MAC -> whose device it is (the network table / the monitoring); t: translation; kind: the kind's label. */
    fun text(p: Map<String, Any?>, who: (String) -> String = { "" }, t: (String) -> String = { it }, kind: (String) -> String = { it }): String {
        val b = StringBuilder()
        fun line(label: String, v: String) { if (v.isNotBlank()) b.append(t(label)).append(": ").append(v).append('\n') }
        line("\u05D9\u05E6\u05E8\u05DF \u05D5\u05D3\u05D2\u05DD", listOf(p.s("maker"), p.s("model")).filter { it.isNotEmpty() }.joinToString(" "))
        line("\u05E1\u05D5\u05D2", if (p.s("kind").isEmpty()) "" else kind(p.s("kind")))
        line("\u05E7\u05D5\u05E9\u05D7\u05D4", p.s("fw")); line("\u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9", p.s("serial")); line("\u05D7\u05D5\u05DE\u05E8\u05D4", p.s("hw"))
        line("MAC", p.s("mac")); line("\u05DB\u05EA\u05D5\u05D1\u05EA IP", p.s("ip")); line("\u05D4\u05E9\u05DD \u05D1\u05DE\u05DB\u05E9\u05D9\u05E8", p.s("sysName")); line("\u05DE\u05D9\u05E7\u05D5\u05DD", p.s("sysLocation"))
        val up = p.n("uptimeSec")
        if (up > 0) line("\u05E4\u05D5\u05E2\u05DC \u05D1\u05E8\u05E6\u05E3", (if (up >= 86400) "${up / 86400} " + t("\u05D9\u05DE\u05D9\u05DD") + " " else "") + "${up % 86400 / 3600} " + t("\u05E9\u05E2\u05D5\u05EA"))
        line("\u05E4\u05D5\u05E8\u05D8\u05D9\u05DD \u05E4\u05EA\u05D5\u05D7\u05D9\u05DD", (p["ports"] as? List<*>)?.joinToString(", ") { (it as? Number)?.toLong()?.toString() ?: it.toString() } ?: "")
        line("\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC", listOf(p.s("web"), p.s("webServer")).filter { it.isNotEmpty() }.joinToString(" \u00B7 "))
        line("SNMP", when (p.s("snmpComm")) { "" -> t("\u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4"); "public" -> t("\u05E2\u05D5\u05E0\u05D4 \u05DC-community \u05D4\u05E8\u05D2\u05D9\u05DC \"public\""); else -> t("\u05E2\u05D5\u05E0\u05D4") })
        val lg = p.m("login")
        line("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05DE\u05DE\u05E9\u05E7 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC", when {
            lg["ok"] == true -> "\u2705 " + lg.s("user") + " \u00B7 " + t(SRC[lg.s("src")] ?: lg.s("src")) + if (lg.s("src") == "factory") " \u26A0\uFE0F" else ""
            lg.s("err") == "no-web" -> t("\u05D0\u05D9\u05DF \u05D3\u05E3 \u05E0\u05D9\u05D4\u05D5\u05DC \u05E9\u05E2\u05D5\u05E0\u05D4")
            lg.s("err") == "no-pass" -> t("\u05D0\u05D9\u05DF \u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05E0\u05E1\u05D5\u05EA")
            else -> "\u274C " + t("\u05D0\u05E3 \u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05D0 \u05D4\u05EA\u05D0\u05D9\u05DE\u05D4") + if (lg.n("tried") > 0) " (${lg.n("tried")})" else ""
        })
        val sh = p.m("sshLogin")
        if (sh.isNotEmpty()) line("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05D1-SSH", if (sh["ok"] == true) "\u2705 " + sh.s("user") + (if (sh.s("dialect").isNotEmpty()) " \u00B7 " + sh.s("dialect") else "") else "\u274C " + sh.s("err"))
        val net = p.m("net")
        if (net.isNotEmpty()) line("\u05D8\u05D9\u05D1 \u05D4\u05E7\u05D5 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF", "${net.n("ms")}ms \u00B7 " + t("\u05D0\u05D5\u05D1\u05D3\u05DF") + " ${net.n("loss")}%")
        val facts = p.l("facts")
        if (facts.isNotEmpty()) { b.append('\n').append("\uD83D\uDCC4 ").append(t("\u05E4\u05E8\u05D8\u05D9\u05DD \u05DE\u05D3\u05E4\u05D9 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC")).append('\n'); facts.forEach { b.append(it.s("k")).append(": ").append(it.s("v")).append('\n') } }
        val ifs = p.l("ifaces")
        if (ifs.isNotEmpty()) b.append('\n').append("\uD83D\uDD0C ").append(t("\u05E4\u05D5\u05E8\u05D8\u05D9\u05DD")).append(": ").append(ifs.count { it["up"] == true }).append(' ').append(t("\u05E4\u05E2\u05D9\u05DC\u05D9\u05DD \u05DE\u05EA\u05D5\u05DA")).append(' ').append(ifs.size).append('\n')
        val lldp = p.l("lldp")
        if (lldp.isNotEmpty()) { b.append('\n').append("\uD83D\uDD17 ").append(t("\u05E9\u05DB\u05E0\u05D9\u05DD \u2013 \u05DE\u05D4 \u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05D0\u05D9\u05D6\u05D4 \u05E4\u05D5\u05E8\u05D8")).append('\n')
            lldp.forEach { b.append(it.s("port")).append(" \u2190 ").append(it.s("name")).append(if (it.s("rport").isNotEmpty()) " (" + it.s("rport") + ")" else "").append('\n') } }
        val behind = p.l("behind"); val bn = maxOf(p.n("behindN"), behind.size.toLong())
        b.append('\n').append("\uD83E\uDDE9 ").append(t("\u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5")).append(" (").append(bn).append(")\n")
        if (behind.isEmpty()) b.append(t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0 \u05E6\u05D9\u05D5\u05D3 \u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5 (\u05E6\u05E8\u05D9\u05DA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC, SSH \u05D0\u05D5 SNMP)")).append('\n')
        behind.take(300).forEach { x ->
            val w = who(x.s("mac"))
            b.append(listOf(x.s("mac"), x.s("ip"), x.s("name"), x.s("port"), if (x.n("vlan") > 0) "VLAN ${x.n("vlan")}" else "", w).filter { it.isNotEmpty() }.joinToString(" \u00B7 ")).append('\n')
        }
        if (behind.size > 300) b.append("\u2026 +").append(behind.size - 300).append('\n')
        val ch = p.l("changes")
        if (ch.isNotEmpty()) { b.append('\n').append("\uD83D\uDD58 ").append(t("\u05DE\u05D4 \u05D4\u05E9\u05EA\u05E0\u05D4 \u05D1\u05D9\u05DF \u05EA\u05D7\u05E7\u05D5\u05E8 \u05DC\u05EA\u05D7\u05E7\u05D5\u05E8")).append('\n'); ch.take(30).forEach { b.append(fmt(it.n("at"))).append(" \u00B7 ").append(it.s("t")).append('\n') } }
        b.append('\n').append(t("\u05EA\u05D5\u05D7\u05E7\u05E8")).append(' ').append(maxOf(1L, p.n("n"))).append(' ').append(t("\u05E4\u05E2\u05DE\u05D9\u05DD")).append(" \u00B7 ").append(t("\u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4")).append(' ').append(fmt(p.n("at")))
        if (p.s("pc").isNotEmpty()) b.append(" \u00B7 ").append(t("\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF")).append(' ').append(p.s("pc"))
        return b.toString().trim()
    }

    /** The request for an investigation of a monitored device (as the screens of the Windows app write it); null = it cannot be investigated. */
    fun askOf(id: String, site: String, mac: String, host: String, check: String, idBy: String, ports: List<Int>, name: String, client: String, kind: String, vendor: String,
              uid: String, now: Long): Map<String, Any>? {
        if (!site.startsWith("pc:") || macKey(mac).length != 12 || uid.isEmpty()) return null
        val fdb = check == "fdb"
        val h = if (fdb) "" else host.trim().replace(Regex("(?i)^https?://"), "").replace(Regex("[/:].*$"), "")
        val url = when {
            h.isEmpty() -> ""
            Regex("(?i)^https?://").containsMatchIn(host.trim()) -> host.trim()
            Regex(":\\d+$").containsMatchIn(host.trim()) -> "http://" + host.trim()
            443 in ports && 80 !in ports -> "https://$h"
            else -> ports.firstOrNull { it in listOf(8080, 8000, 8008, 8888, 81) }?.let { "http://$h:$it" } ?: "http://$h"
        }
        return mapOf("by" to uid, "reason" to "manual", "state" to "ask", "at" to now, "pc" to site.removePrefix("pc:"), "dev" to id, "host" to h, "url" to url,
            "byMac" to (fdb || idBy == "mac"), "mac" to mac.uppercase(), "name" to name.take(100), "client" to client.take(100), "kind" to kind, "maker" to vendor.take(60))
    }

    /** An address typed by hand: not 0.x, 127.x, multicast or broadcast. "" = not an address. */
    fun goodIp(v: String): String {
        val x = v.trim(); if (!Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(x)) return ""
        val n = x.split('.').map { it.toInt() }
        return if (n.any { it > 255 } || n[0] == 0 || n[0] == 127 || n[0] > 223) "" else x
    }

    /** What is added to a request: the router's other confirmed MACs, where it was last seen, and - when a manager gave an address - that address (Windows 1.9.34). */
    fun askExtra(alts: List<String>, hint: String, ip: String = "", okMac: String = ""): Map<String, Any> {
        val m = HashMap<String, Any>()
        m["alts"] = alts.map { macKey(it) }.filter { it.length == 12 }.distinct().take(6); m["hint"] = hint.take(40)
        if (ip.isNotEmpty()) { m["host"] = ip; m["url"] = "http://$ip"; m["byMac"] = false; m["manual"] = true; m["okMac"] = macKey(okMac) }
        return m
    }

    /** Why the last request failed: its reason, and for a device without an address what the agent PC asked and what each source said. */
    fun failText(req: Map<String, Any?>, t: (String) -> String = { it }): String {
        val b = StringBuilder("\u274C ").append(t("\u05D4\u05EA\u05D7\u05E7\u05D5\u05E8 \u05D4\u05D0\u05D7\u05E8\u05D5\u05DF \u05E0\u05DB\u05E9\u05DC")).append(" (").append(fmt(req.n("at"))).append("): ").append(req.s("err"))
        val f = req.m("data").m("find"); if (f.isEmpty()) return b.toString()
        val fl = f.l("forti")
        if (fl.isEmpty()) b.append("\n\u26A0\uFE0F ").append(t("\u05D4-Forti \u05DC\u05D0 \u05E0\u05E9\u05D0\u05DC: \u05D1\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF \u05DC\u05D0 \u05E9\u05DE\u05D5\u05E8\u05D9\u05DD \u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05DC\u05D5"))
        fl.forEach { x ->
            val e = x.s("err")
            b.append('\n').append(when {
                e.isNotEmpty() -> "\u26A0\uFE0F Forti " + x.s("host") + ": " + t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + " \u2013 " + when {
                    e.contains("no-pass") -> t("\u05D0\u05D9\u05DF \u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05DE\u05D5\u05E8\u05D4")
                    Regex("(?i)auth|permission|denied|401|403").containsMatchIn(e) -> t("\u05D4\u05DE\u05E9\u05EA\u05DE\u05E9 \u05D0\u05D5 \u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05D0 \u05D4\u05EA\u05E7\u05D1\u05DC\u05D5")
                    Regex("(?i)timed? ?out|unreach|refused|notfound").containsMatchIn(e) -> t("\u05D4\u05D5\u05D0 \u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF")
                    e == "?" -> t("\u05E1\u05D9\u05D1\u05D4 \u05DC\u05D0 \u05D9\u05D3\u05D5\u05E2\u05D4")
                    else -> e
                }
                x.s("port").isNotEmpty() -> "\uD83D\uDD0C Forti " + x.s("host") + ": " + t("\u05E8\u05D5\u05D0\u05D4 \u05D0\u05EA \u05D4-MAC, \u05D0\u05D1\u05DC \u05D0\u05D9\u05DF \u05DC\u05D5 \u05DB\u05EA\u05D5\u05D1\u05EA IP \u2013 \u05DE\u05EA\u05D0\u05D9\u05DD \u05DC\u05E1\u05D5\u05D5\u05D9\u05E5' \u05D1\u05DC\u05D9 \u05E0\u05D9\u05D4\u05D5\u05DC") + " (" + x.s("port") + ")"
                x.n("n") == 0L -> "\u26A0\uFE0F Forti " + x.s("host") + ": " + t("\u05E0\u05E7\u05E8\u05D0 \u05D0\u05D1\u05DC \u05DC\u05D0 \u05D4\u05D7\u05D6\u05D9\u05E8 \u05D0\u05E3 \u05DE\u05DB\u05E9\u05D9\u05E8 \u2013 \u05DB\u05D3\u05D0\u05D9 \u05DC\u05D1\u05D3\u05D5\u05E7 \u05D0\u05EA \u05D4\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05E9\u05DC \u05D4\u05DE\u05E9\u05EA\u05DE\u05E9")
                else -> "\u2714\uFE0F Forti " + x.s("host") + ": " + t("\u05E0\u05E7\u05E8\u05D0, \u05D5\u05D4-MAC \u05D4\u05D6\u05D4 \u05DC\u05D0 \u05D1\u05D9\u05E0\u05D9\u05D4\u05DD") + " (" + x.n("n") + ")"
            })
        }
        b.append('\n').append(if (f.n("swept") > 0) "\u2714\uFE0F " + t("\u05E0\u05E1\u05E8\u05E7\u05D4 \u05D4\u05E8\u05E9\u05EA \u05E9\u05DC \u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF, \u05D5\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05DC\u05D0 \u05E2\u05E0\u05D4. \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA") + ": " + f.n("swept") else "\u26A0\uFE0F " + t("\u05DC\u05D0 \u05E0\u05E1\u05E8\u05E7\u05D4 \u05E8\u05E9\u05EA"))
        val nets = (f["nets"] as? List<*>)?.map { it.toString() }?.filter { it.isNotBlank() } ?: emptyList()
        if (nets.isNotEmpty()) b.append(" (").append(nets.joinToString(", ")).append(')')
        if (f.s("hint").isNotEmpty()) b.append("\n\u2714\uFE0F ").append(t("\u05E0\u05D1\u05D3\u05E7\u05D4 \u05D2\u05DD \u05D4\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4 \u05D4\u05D9\u05D3\u05D5\u05E2\u05D4, \u05D5\u05DC\u05D0 \u05D0\u05D5\u05DE\u05EA \u05E9\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05E9\u05DD")).append(": ").append(f.s("hint"))
        return b.toString()
    }

    /** Neighbouring MACs of a failed request that may be the same router: (MAC, address). One that is known as another device is not offered. */
    fun nearOf(req: Map<String, Any?>, mac: String, who: (String) -> String): List<Pair<String, String>> =
        req.m("data").m("find").l("near").filter { macKey(it.s("mac")).length == 12 && macKey(it.s("mac")) != macKey(mac) && goodIp(it.s("ip")).isNotEmpty() && who(it.s("mac")).isEmpty() }
            .map { it.s("mac") to it.s("ip") }

    private fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_LONG).show()

    /** Opens the device's file. who: MAC -> whose device it is. */
    fun show(a: Activity, d: DocumentSnapshot, ports: List<Int>, who: (String) -> String) = show(a, d, d.getString("mac") ?: "", ports, who)

    /** d = the monitored device, or null for a file whose device is no longer monitored (it can only be read). */
    fun show(a: Activity, d: DocumentSnapshot?, mac: String, ports: List<Int>, who: (String) -> String) {
        val k = macKey(mac)
        if (k.length != 12) { toast(a, T.t("\u05DC\u05DE\u05DB\u05E9\u05D9\u05E8 \u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA MAC \u2013 \u05D4\u05EA\u05D9\u05E7 \u05E0\u05E9\u05DE\u05E8 \u05DC\u05E4\u05D9 MAC")); return }
        val pretty = k.chunked(2).joinToString(":")
        // the last request and the router's other MACs are extras: without them the file is still shown
        val reqs = Cloud.col("devInv").whereEqualTo("mac", pretty).get(); val als = Cloud.col("macAlias").whereEqualTo("to", k).get()
        com.google.android.gms.tasks.Tasks.whenAllComplete(reqs, als).continueWithTask { Cloud.col("devProfiles").document(k).get() }.addOnSuccessListener { p ->
            if (a.isFinishing || a.isDestroyed) return@addOnSuccessListener
            val req = if (reqs.isSuccessful) reqs.result.documents.mapNotNull { it.data }.maxByOrNull { it.n("at") } else null
            val alts = if (als.isSuccessful) als.result.documents.map { it.id } else emptyList()
            val data = p.data
            val body = if (data == null) T.t("\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05EA\u05D5\u05D7\u05E7\u05E8.\n\n\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E2\u05D5\u05DE\u05E7 \u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05DB\u05DC \u05DE\u05D4 \u05E9\u05D0\u05E4\u05E9\u05E8 \u05E2\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u2013 \u05D3\u05D2\u05DD, \u05E7\u05D5\u05E9\u05D7\u05D4, \u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9, \u05E4\u05D5\u05E8\u05D8\u05D9\u05DD, \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC \u05D5-SSH, \u05D5\u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5. \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05DC\u05D1\u05D3: \u05E9\u05D5\u05DD \u05D4\u05D2\u05D3\u05E8\u05D4 \u05DC\u05D0 \u05DE\u05E9\u05EA\u05E0\u05D4 \u05D1\u05DE\u05DB\u05E9\u05D9\u05E8. \u05D4\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E0\u05E2\u05E9\u05D4 \u05D1\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF (On IT \u05DC-Windows 1.9.16 \u05D5\u05DE\u05E2\u05DC\u05D4) \u05D5\u05DC\u05D5\u05E7\u05D7 \u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA.")
                else text(data, who, { T.t(it) }, { MonitorActivity.kindLabel(it) })
            val tv = TextView(a).apply { text = body; textSize = 15f; setTextIsSelectable(true); val q = (16 * resources.displayMetrics.density).toInt(); setPadding(q, q / 2, q, 0) }
            val pad = (16 * a.resources.displayMetrics.density).toInt()
            val box = android.widget.LinearLayout(a).apply { orientation = android.widget.LinearLayout.VERTICAL }
            var open: AlertDialog? = null
            val hint = (d?.getString("ipNow") ?: "").ifEmpty { (d?.getString("ip") ?: "").ifEmpty { (data?.get("ip") as? String) ?: "" } }
            fun btn(label: String, run: () -> Unit) = box.addView(android.widget.Button(a).apply { text = label; isAllCaps = false; setOnClickListener { run() } },
                android.widget.LinearLayout.LayoutParams(-1, -2).apply { setMargins(pad, pad / 4, pad, 0) })
            if (req != null && req.s("state") == "err" && req.n("at") > ((data?.get("at") as? Number)?.toLong() ?: 0L)) {
                box.addView(TextView(a).apply { text = failText(req) { T.t(it) }; textSize = 15f; setTextIsSelectable(true); setPadding(pad, pad / 2, pad, 0) })
                val near = if (d != null) nearOf(req, k, who) else emptyList()
                if (near.isNotEmpty()) box.addView(TextView(a).apply { text = T.t("\u05D0\u05D5\u05DC\u05D9 \u05D6\u05D4 \u05D0\u05D5\u05EA\u05D5 \u05E0\u05EA\u05D1, \u05DE\u05D4\u05E6\u05D3 \u05D4\u05E9\u05E0\u05D9 \u05E9\u05DC\u05D5? \u05DC\u05E0\u05EA\u05D1 \u05D9\u05E9 \u05D1\u05D3\u05E8\u05DA \u05DB\u05DC\u05DC \u05DB\u05DE\u05D4 \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA MAC \u05E2\u05D5\u05E7\u05D1\u05D5\u05EA. \u05DE\u05D0\u05E9\u05E8\u05D9\u05DD \u05E8\u05E7 \u05D0\u05DD \u05D6\u05D4 \u05D1\u05D0\u05DE\u05EA \u05D0\u05D5\u05EA\u05D5 \u05DE\u05DB\u05E9\u05D9\u05E8."); textSize = 14f; setPadding(pad, pad / 2, pad, 0) })
                near.forEach { (nm, ip) -> btn("\u2714 " + T.t("\u05D6\u05D4 \u05D0\u05D5\u05EA\u05D5 \u05E0\u05EA\u05D1 \u2013 \u05EA\u05D7\u05E7\u05E8") + "\n" + nm + " \u00B7 " + ip) {
                    AlertDialog.Builder(a).setTitle(nm).setMessage(T.t("\u05DC\u05D0\u05E9\u05E8 \u05E9\u05D6\u05D4 \u05D0\u05D5\u05EA\u05D5 \u05DE\u05DB\u05E9\u05D9\u05E8? \u05D4\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05E9\u05DC\u05D5 \u05D9\u05E0\u05D5\u05E1\u05D5 \u05D1\u05DB\u05EA\u05D5\u05D1\u05EA \u05D4\u05D6\u05D5, \u05D5\u05D4\u05E9\u05D9\u05D5\u05DA \u05D9\u05D9\u05E9\u05DE\u05E8 \u05D2\u05DD \u05DC\u05E0\u05D9\u05D8\u05D5\u05E8 \u05D5\u05DC\u05D3\u05D5\u05D7\u05D5\u05EA.") + "\n" + ip)
                        .setPositiveButton(T.t("\u05D0\u05D9\u05E9\u05D5\u05E8")) { _, _ ->
                            if (who(k).isNotEmpty()) Cloud.col("macAlias").document(macKey(nm)).set(mapOf("to" to k, "who" to who(k).take(200), "by" to (Cloud.user()?.uid ?: ""), "at" to System.currentTimeMillis()))
                                .addOnFailureListener { toast(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
                            ask(a, d!!, ports, askExtra(alts + nm, hint, ip, nm)); open?.dismiss()
                        }.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
                } }
            }
            if (d != null) btn("\uD83D\uDCCD " + T.t("\u05EA\u05D7\u05E7\u05E8 \u05DC\u05E4\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA IP")) { typeIp(a) { ip -> ask(a, d, ports, askExtra(alts, hint, ip)); open?.dismiss() } }
            box.addView(tv)
            val dlg = AlertDialog.Builder(a).setTitle("\uD83D\uDD2C " + (d?.getString("name")?.ifEmpty { null } ?: d?.getString("host") ?: (data?.get("name") as? String)?.ifEmpty { null } ?: k))
                .setView(ScrollView(a).apply { addView(box) })
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
            if (d != null) dlg.setPositiveButton("\uD83D\uDD2C " + T.t(if (data == null) "\u05EA\u05D7\u05E7\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5" else "\u05EA\u05D7\u05E7\u05E8 \u05E9\u05D5\u05D1")) { _, _ -> ask(a, d, ports, askExtra(alts, hint)) }
            // \uD83D\uDD11 show the saved login / type one (10.454): a device that was not investigated yet can get its login first
            dlg.setNeutralButton("\uD83D\uDD11 " + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")) { _, _ ->
                AlertDialog.Builder(a).setTitle("\uD83D\uDD11 " + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4"))
                    .setItems(arrayOf("\uD83D\uDC41\uFE0F " + T.t("\u05D4\u05E6\u05D2 \u05D0\u05EA \u05D4\u05E9\u05DE\u05D5\u05E8\u05D9\u05DD"), "\u270F\uFE0F " + T.t("\u05D4\u05D6\u05DF \u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4"))) { _, w -> if (w == 0) reveal(a, k) else setLogin(a, k) }
                    .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
            }
            open = dlg.show()
        }.addOnFailureListener { toast(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
    }

    /** \uD83D\uDCCD the manager knows the address: the agent PC checks first that another device is not there, before any password is tried. */
    private fun typeIp(a: Activity, done: (String) -> Unit) {
        val q = (16 * a.resources.displayMetrics.density).toInt()
        val e = android.widget.EditText(a).apply { hint = "192.168.1.1"; inputType = android.text.InputType.TYPE_CLASS_PHONE; textDirection = android.view.View.TEXT_DIRECTION_LTR }
        val note = TextView(a).apply { textSize = 13f; text = T.t("\u05D4\u05DB\u05EA\u05D5\u05D1\u05EA \u05DB\u05E4\u05D9 \u05E9\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF \u05DE\u05D2\u05D9\u05E2 \u05D0\u05DC\u05D9\u05D4. \u05D4\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05E9\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D9\u05E0\u05D5\u05E1\u05D5 \u05D1\u05D4.") }
        val box = android.widget.LinearLayout(a).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(q, q / 2, q, 0); addView(e); addView(note) }
        AlertDialog.Builder(a).setTitle("\uD83D\uDCCD " + T.t("\u05EA\u05D7\u05E7\u05E8 \u05DC\u05E4\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA IP")).setView(box)
            .setPositiveButton(T.t("\u05EA\u05D7\u05E7\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5")) { _, _ -> val ip = goodIp(e.text.toString()); if (ip.isEmpty()) toast(a, T.t("\u05DB\u05EA\u05D5\u05D1\u05EA IP \u05DC\u05D0 \u05EA\u05E7\u05D9\u05E0\u05D4")) else done(ip) }
            .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
    }

    private fun ask(a: Activity, d: DocumentSnapshot, ports: List<Int>, extra: Map<String, Any>) {
        fun s(f: String) = d.getString(f) ?: ""
        val m = askOf(d.id, s("site"), s("mac"), s("host"), s("check"), s("idBy"), ports, s("name"), s("client"), s("kind"), s("dvendor"), Cloud.user()?.uid ?: "", System.currentTimeMillis())
        if (m == null) { toast(a, T.t("\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E0\u05E2\u05E9\u05D4 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05D1\u05E8\u05E9\u05EA \u05E9\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u2013 \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4 \u05E0\u05D1\u05D3\u05E7 \u05DE\u05D4\u05E2\u05E0\u05DF")); return }
        Cloud.col("devInv").add(m + extra).addOnSuccessListener { toast(a, "\uD83D\uDD2C " + T.t("\u05D4\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E0\u05E9\u05DC\u05D7 \u05DC\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF") + " " + s("site").removePrefix("pc:") + " \u2013 " + T.t("\u05D4\u05EA\u05D9\u05E7 \u05D9\u05EA\u05E2\u05D3\u05DB\u05DF \u05D1\u05E2\u05D5\u05D3 \u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA")) }
            .addOnFailureListener { toast(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
    }

    /** A manager types the device's user and password (web admin / SSH): sealed on the server, tried first in the next investigation. */
    private fun setLogin(a: Activity, k: String) {
        val q = (16 * a.resources.displayMetrics.density).toInt()
        val eu = android.widget.EditText(a).apply { hint = T.t("\u05DE\u05E9\u05EA\u05DE\u05E9"); setText("admin"); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; textDirection = android.view.View.TEXT_DIRECTION_LTR }
        val ep = android.widget.EditText(a).apply { hint = T.t("\u05E1\u05D9\u05E1\u05DE\u05D4"); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD; textDirection = android.view.View.TEXT_DIRECTION_LTR }
        val note = TextView(a).apply { textSize = 13f; text = T.t("\u05E0\u05E9\u05DE\u05E8\u05D9\u05DD \u05DE\u05D5\u05E6\u05E4\u05E0\u05D9\u05DD \u05D1\u05E9\u05E8\u05EA. \u05D1\u05EA\u05D7\u05E7\u05D5\u05E8 \u05D4\u05D1\u05D0 \u05D4\u05DD \u05DE\u05E0\u05D5\u05E1\u05D9\u05DD \u05E8\u05D0\u05E9\u05D5\u05E0\u05D9\u05DD \u2013 \u05D1\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC \u05D5\u05D1-SSH.") }
        val box = android.widget.LinearLayout(a).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(q, q / 2, q, 0); addView(eu); addView(ep); addView(note) }
        AlertDialog.Builder(a).setTitle("\u270F\uFE0F " + T.t("\u05D4\u05D6\u05DF \u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")).setView(box)
            .setPositiveButton(T.t("\u05E9\u05DE\u05D5\u05E8")) { _, _ ->
                val u = eu.text.toString().trim(); val pw = ep.text.toString()
                if (u.isEmpty() || pw.isEmpty()) { toast(a, T.t("\u05E6\u05E8\u05D9\u05DA \u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")); return@setPositiveButton }
                call(a, "devSecretSet", JSONObject().put("org", Cloud.org()).put("mac", k).put("u", u).put("p", pw)) { r, err ->
                    toast(a, when {
                        err != null -> T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + err
                        r != null && r.optBoolean("ok") -> "\u2705 " + T.t("\u05E0\u05E9\u05DE\u05E8. \"\u05EA\u05D7\u05E7\u05E8 \u05E9\u05D5\u05D1\" \u05D9\u05E0\u05E1\u05D4 \u05D0\u05D5\u05EA\u05DD \u05E8\u05D0\u05E9\u05D5\u05E0\u05D9\u05DD.")
                        r?.optString("why") == "nokey" -> T.t("\u05DE\u05E4\u05EA\u05D7 \u05D4\u05D4\u05E6\u05E4\u05E0\u05D4 \u05E9\u05DC \u05D4\u05E9\u05E8\u05EA \u05DC\u05D0 \u05DE\u05D5\u05D2\u05D3\u05E8 \u2013 \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05E9\u05DE\u05D5\u05E8 \u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA.")
                        else -> T.t("\u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8.")
                    })
                }
            }.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
    }

    /** A callable of the server, as the signed-in user: cb(result, error) on the main thread. */
    private fun call(a: Activity, fn: String, data: JSONObject, cb: (JSONObject?, String?) -> Unit) {
        val u = Cloud.user() ?: run { cb(null, T.t("\u05E6\u05E8\u05D9\u05DA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05E2\u05E0\u05DF")); return }
        u.getIdToken(false).addOnSuccessListener { tok ->
            Thread {
                var res: JSONObject? = null; var err: String? = null
                try {
                    val c = java.net.URL("https://europe-west1-bekis-e82cd.cloudfunctions.net/$fn").openConnection() as java.net.HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 30000
                    c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer " + tok.token)
                    c.outputStream.use { it.write(JSONObject().put("data", data).toString().toByteArray()) }
                    val ok = c.responseCode in 200..299
                    val j = JSONObject(((if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "").ifEmpty { "{}" })
                    if (j.has("error")) err = j.getJSONObject("error").optString("message") else res = j.optJSONObject("result")
                } catch (e: Exception) { Err.log(e); err = e.message ?: "?" }
                a.runOnUiThread { if (!a.isFinishing) cb(res, err) }
            }.start()
        }.addOnFailureListener { cb(null, it.message ?: "?") }
    }

    /** The saved login, from the server (managers only; each time is written down). */
    private fun reveal(a: Activity, k: String) {
        val u = Cloud.user() ?: run { toast(a, T.t("\u05E6\u05E8\u05D9\u05DA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05E2\u05E0\u05DF")); return }
        u.getIdToken(false).addOnSuccessListener { tok ->
            Thread {
                var msg: String
                try {
                    val c = java.net.URL("https://europe-west1-bekis-e82cd.cloudfunctions.net/devSecretReveal").openConnection() as java.net.HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 30000
                    c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer " + tok.token)
                    c.outputStream.use { it.write(JSONObject().put("data", JSONObject().put("org", Cloud.org()).put("mac", k)).toString().toByteArray()) }
                    val ok = c.responseCode in 200..299
                    val j = JSONObject(((if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "").ifEmpty { "{}" })
                    val r = j.optJSONObject("result")
                    msg = when {
                        j.has("error") -> T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + j.getJSONObject("error").optString("message")
                        r == null || !r.optBoolean("ok") -> T.t(if (r?.optString("why") == "nokey") "\u05DE\u05E4\u05EA\u05D7 \u05D4\u05D4\u05E6\u05E4\u05E0\u05D4 \u05E9\u05DC \u05D4\u05E9\u05E8\u05EA \u05DC\u05D0 \u05DE\u05D5\u05D2\u05D3\u05E8 \u2013 \u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05DC\u05D0 \u05E0\u05E9\u05DE\u05E8\u05D5\u05EA." else "\u05D0\u05D9\u05DF \u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05DE\u05D5\u05E8\u05D4 \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4.")
                        else -> (if (r.optString("p").isNotEmpty()) "\uD83D\uDD11 " + T.t("\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC") + "\n" + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9") + ": " + r.optString("u") + "\n" + T.t("\u05E1\u05D9\u05E1\u05DE\u05D4") + ": " + r.optString("p") + "\n\n" else "") +
                            (if (r.optString("sshP").isNotEmpty()) "\uD83D\uDD10 SSH\n" + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9") + ": " + r.optString("sshU") + "\n" + T.t("\u05E1\u05D9\u05E1\u05DE\u05D4") + ": " + r.optString("sshP") + "\n\n" else "") +
                            T.t("\u05D4\u05D4\u05E6\u05D2\u05D4 \u05E0\u05E8\u05E9\u05DE\u05EA. \u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05E9\u05DE\u05D5\u05E8\u05D4 \u05DE\u05D5\u05E6\u05E4\u05E0\u05EA \u05D1\u05E9\u05E8\u05EA.")
                    }
                } catch (e: Exception) { Err.log(e); msg = T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (e.message ?: "") }
                a.runOnUiThread {
                    if (a.isFinishing) return@runOnUiThread
                    val tv = TextView(a).apply { text = msg; textSize = 16f; setTextIsSelectable(true); val q = (16 * resources.displayMetrics.density).toInt(); setPadding(q, q / 2, q, 0) }
                    AlertDialog.Builder(a).setTitle("\uD83D\uDD11 " + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")).setView(tv).setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show()
                }
            }.start()
        }.addOnFailureListener { toast(a, it.message ?: "") }
    }

    // ---------------------------------------------------------------- \uD83D\uDCE1 what the investigation is doing now (10.453)
    /** One agent PC as the phone knows it: its version and when it last reported. */
    class Agent(val ver: String, val at: Long)
    private val LIVE = setOf("take", "ready", "collecting")
    private fun noIp(r: Map<*, *>) = r.s("err").startsWith("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05DB\u05EA\u05D5\u05D1\u05EA IP")
    private fun verOld(v: String): Boolean {
        val a = (v.split('.', '-') + listOf("0", "0", "0")).take(3).map { it.trim().toIntOrNull() ?: 0 }; val w = listOf(1, 9, 16)
        for (i in 0..2) if (a[i] != w[i]) return a[i] < w[i]
        return false
    }

    /**
     * The requests of the last two days (orgs/{org}/devInv) as a status, per agent PC: what is investigated now, how many wait,
     * how many ended and failed (and why), and a warning when the queue cannot move. Pure (DevFileTest).
     */
    fun statusText(reqs: List<Map<String, Any?>>, agents: Map<String, Agent>, now: Long, haveFiles: Set<String> = emptySet(), t: (String) -> String = { it }): String {
        if (reqs.isEmpty()) return t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05D4\u05EA\u05D1\u05E7\u05E9 \u05D0\u05E3 \u05EA\u05D7\u05E7\u05D5\u05E8 \u05D1\u05D9\u05D5\u05DE\u05D9\u05D9\u05DD \u05D4\u05D0\u05D7\u05E8\u05D5\u05E0\u05D9\u05DD.")
        val b = StringBuilder()
        for (pc in reqs.map { it.s("pc") }.distinct().sorted()) {
            val mine = reqs.filter { it.s("pc") == pc }
            // a failure counts only while it is the device's last word and it still has no file (one asked again that ended well is history)
            val cur = mine.groupBy { macKey(it.s("mac")).ifEmpty { it.s("name") } }.values.map { g -> g.maxByOrNull { it.n("at") }!! }
                .filter { it.s("state") == "err" && macKey(it.s("mac")) !in haveFiles }
            // "running" = taken in the last 4 minutes (an older one is stuck: the server puts it back in the queue)
            val run = mine.filter { it.s("state") in LIVE && now - maxOf(it.n("agentAt"), it.n("takeAt"), it.n("at")) < 4 * 60000 }
            val q = mine.filter { it.s("state") == "queued" || it.s("state") == "ask" }
            val done = mine.filter { it.s("state") == "done" }
            // no address now (followed by its MAC and not connected, or a phone with a random MAC): nothing to investigate - not a failure
            val noIp = cur.filter { noIp(it) }; val bad = cur.filter { !noIp(it) }
            val ag = agents[pc]
            b.append("\uD83D\uDDA5\uFE0F ").append(pc.ifEmpty { "?" }).append(if (ag != null && ag.ver.isNotEmpty()) " \u00B7 " + t("\u05D2\u05E8\u05E1\u05D4") + " " + ag.ver else "").append('\n')
            b.append(when {
                run.isNotEmpty() -> "\u23F3 " + t("\u05DE\u05EA\u05D7\u05E7\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5") + ": " + run.joinToString(", ") { it.s("name").ifEmpty { it.s("mac") } }
                q.isNotEmpty() -> "\u23F8\uFE0F " + t("\u05DC\u05D0 \u05DE\u05EA\u05D7\u05E7\u05E8 \u05DB\u05E8\u05D2\u05E2")
                else -> "\u2714\uFE0F " + t("\u05D0\u05D9\u05DF \u05EA\u05D7\u05E7\u05D5\u05E8\u05D9\u05DD \u05D1\u05EA\u05D5\u05E8")
            }).append('\n')
            b.append(t("\u05D1\u05EA\u05D5\u05E8")).append(": ").append(q.size).append(if (q.isNotEmpty()) " (" + t("\u05DB-") + maxOf(1, q.size * 2) + " " + t("\u05D3\u05E7\u05D5\u05EA") + ")" else "")
                .append(" \u00B7 ").append(t("\u05D4\u05D5\u05E9\u05DC\u05DE\u05D5")).append(": ").append(done.size).append(" \u00B7 ").append(t("\u05E0\u05DB\u05E9\u05DC\u05D5")).append(": ").append(bad.size)
                .append(if (noIp.isNotEmpty()) " \u00B7 " + t("\u05D1\u05DC\u05D9 \u05DB\u05EA\u05D5\u05D1\u05EA IP (\u05DC\u05D0 \u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD)") + ": " + noIp.size else "").append('\n')
            val quiet: Long = if (ag != null && ag.at > 0) (now - ag.at) / 60000 else -1L
            // the queue stands still when something waits and nothing happened for 5 minutes (a long queue that moves is fine)
            val oldest = maxOf(q.minOfOrNull { it.n("at") } ?: now, mine.maxOfOrNull { maxOf(it.n("doneAt"), it.n("agentAt"), it.n("takeAt")) } ?: 0L)
            val warn = when {
                ag == null -> t("\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF \u05D4\u05D6\u05D4 \u05DC\u05D0 \u05DE\u05D5\u05DB\u05E8 (\u05DC\u05D0 \u05D3\u05D9\u05D5\u05D5\u05D7 \u05DE\u05E2\u05D5\u05DC\u05DD) \u2013 \u05D4\u05EA\u05D7\u05E7\u05D5\u05E8\u05D9\u05DD \u05E9\u05DC\u05D5 \u05DE\u05DE\u05EA\u05D9\u05E0\u05D9\u05DD \u05E2\u05D3 \u05E9\u05D9\u05E2\u05DC\u05D4")
                ag.ver.let { verOld(it) } -> t("\u05D2\u05E8\u05E1\u05D4 \u05D9\u05E9\u05E0\u05D4 \u2013 \u05EA\u05D7\u05E7\u05D5\u05E8 \u05E2\u05D5\u05D1\u05D3 \u05DE-1.9.16; \u05E6\u05E8\u05D9\u05DA \u05DC\u05E2\u05D3\u05DB\u05DF \u05D0\u05EA \u05D4\u05E1\u05D5\u05DB\u05DF, \u05E2\u05D3 \u05D0\u05D6 \u05D4\u05EA\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05D6")
                quiet > 10 -> t("\u05D4\u05DE\u05D7\u05E9\u05D1 \u05DC\u05D0 \u05D3\u05D9\u05D5\u05D5\u05D7") + " $quiet " + t("\u05D3\u05E7\u05D5\u05EA (\u05DB\u05D1\u05D5\u05D9 / On IT \u05E1\u05D2\u05D5\u05E8) \u2013 \u05D4\u05EA\u05D5\u05E8 \u05DC\u05D0 \u05D6\u05D6 \u05E2\u05D3 \u05E9\u05D9\u05E2\u05DC\u05D4")
                q.isNotEmpty() && run.isEmpty() && now - oldest > 5 * 60000 -> t("\u05D9\u05E9 \u05EA\u05D7\u05E7\u05D5\u05E8\u05D9\u05DD \u05E9\u05DE\u05DE\u05EA\u05D9\u05E0\u05D9\u05DD \u05D9\u05D5\u05EA\u05E8 \u05DE-5 \u05D3\u05E7\u05D5\u05EA \u05D5\u05D0\u05E3 \u05D0\u05D7\u05D3 \u05DC\u05D0 \u05D4\u05EA\u05D7\u05D9\u05DC \u2013 \u05DB\u05D3\u05D0\u05D9 \u05DC\u05D1\u05D3\u05D5\u05E7 \u05E9-On IT \u05E4\u05EA\u05D5\u05D7 \u05D1\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF")
                else -> ""
            }
            if (warn.isNotEmpty()) b.append("\u26A0\uFE0F ").append(warn).append('\n')
            bad.sortedByDescending { it.n("at") }.take(8).forEach { b.append("\u274C ").append(it.s("name").ifEmpty { it.s("mac") }).append(" \u2013 ").append(it.s("err")).append('\n') }
            if (bad.size > 8) b.append("\u2026 +").append(bad.size - 8).append('\n')
            b.append('\n')
        }
        return b.toString().trim()
    }

    /** The monitored devices (of agent PCs, with a MAC) that have no file and no request on the way. Pure. */
    fun todo(devs: List<Map<String, Any?>>, haveFiles: Set<String>, reqs: List<Map<String, Any?>>, now: Long = System.currentTimeMillis()): List<Map<String, Any?>> {
        // a device that had no address a day ago or less is not offered again and again
        val gone = reqs.filter { it.s("state") == "err" && noIp(it) && now - it.n("at") < 86400000L }.map { macKey(it.s("mac")) }.toSet()
        val onWay = reqs.filter { it.s("state") in LIVE || it.s("state") == "queued" || it.s("state") == "ask" || it.s("state") == "analyzing" }.map { macKey(it.s("mac")) }.toSet()
        return devs.filter { it["on"] != false && it.s("site").startsWith("pc:") && macKey(it.s("mac")).length == 12 && macKey(it.s("mac")) !in haveFiles && macKey(it.s("mac")) !in onWay && macKey(it.s("mac")) !in gone }
    }

    /**
     * \uD83D\uDD2C "Device files and the investigation": the live status, "investigate what was not yet", and every file (tap = open it).
     * devs: the monitored devices; agents: the agent PCs (id -> version, last report).
     */
    fun showAll(a: Activity, devs: List<DocumentSnapshot>, agents: Map<String, Agent>, ports: (DocumentSnapshot) -> List<Int>, who: (String) -> String) {
        val q = (16 * a.resources.displayMetrics.density).toInt()
        val status = TextView(a).apply { textSize = 15f; setTextIsSelectable(true); text = "\u23F3 " + T.t("\u05D8\u05D5\u05E2\u05DF\u2026") }
        val btn = android.widget.Button(a).apply { visibility = android.view.View.GONE }
        val head = TextView(a).apply { textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, q, 0, q / 4) }
        val list = android.widget.LinearLayout(a).apply { orientation = android.widget.LinearLayout.VERTICAL }
        val box = android.widget.LinearLayout(a).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(q, q / 2, q, 0); addView(status); addView(btn); addView(head); addView(list) }
        var reqs: List<Map<String, Any?>> = emptyList(); var files: List<Map<String, Any?>> = emptyList(); var doneN = -1; var loaded = false
        val byMac = devs.associateBy { macKey(it.getString("mac")) }
        fun paint() {
            status.text = "\uD83D\uDCE1 " + T.t("\u05DE\u05D4 \u05E7\u05D5\u05E8\u05D4 \u05E2\u05DB\u05E9\u05D9\u05D5") + "\n" + statusText(reqs, agents, System.currentTimeMillis(), files.map { macKey(it.s("mac")) }.toSet()) { T.t(it) }
            val td = todo(devs.map { it.data ?: emptyMap() }, files.map { macKey(it.s("mac")) }.toSet(), reqs)
            val tdDocs = devs.filter { d -> td.any { macKey(it.s("mac")) == macKey(d.getString("mac")) } }
            btn.visibility = if (loaded && tdDocs.isNotEmpty()) android.view.View.VISIBLE else android.view.View.GONE
            btn.text = "\uD83D\uDD2C " + T.t("\u05EA\u05D7\u05E7\u05E8 \u05D0\u05EA \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E9\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05EA\u05D5\u05D7\u05E7\u05E8\u05D5") + " (${tdDocs.size})"
            btn.setOnClickListener {
                AlertDialog.Builder(a).setMessage(T.t("\u05DE\u05D7\u05E9\u05D1\u05D9 \u05D4\u05E1\u05D5\u05DB\u05DF \u05D9\u05EA\u05D7\u05E7\u05E8\u05D5 \u05D0\u05D5\u05EA\u05DD \u05D0\u05D7\u05D3-\u05D0\u05D7\u05D3 (\u05DB-2 \u05D3\u05E7\u05D5\u05EA \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8), \u05DB\u05D5\u05DC\u05DC \u05E0\u05D9\u05E1\u05D9\u05D5\u05DF \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC \u05E9\u05DC \u05DB\u05DC \u05D0\u05D7\u05D3 \u2013 \u05E2\u05DD \u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05DE\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA, \u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05D1\u05E8\u05D9\u05E8\u05EA \u05D4\u05DE\u05D7\u05D3\u05DC \u05E9\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05D5\u05E1\u05D9\u05E1\u05DE\u05EA \u05D4\u05D9\u05E6\u05E8\u05DF (\u05E2\u05D3 6 \u05E0\u05D9\u05E1\u05D9\u05D5\u05E0\u05D5\u05EA \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8, \u05D5\u05E2\u05D5\u05D3 \u05E2\u05D3 3 \u05D1-SSH)."))
                    .setPositiveButton("\uD83D\uDD2C " + T.t("\u05EA\u05D7\u05E7\u05E8") + " ${tdDocs.size}") { _, _ ->
                        btn.isEnabled = false
                        val uid = Cloud.user()?.uid ?: ""; var n = 0
                        for (d in tdDocs) {
                            fun s(f: String) = d.getString(f) ?: ""
                            val m = askOf(d.id, s("site"), s("mac"), s("host"), s("check"), s("idBy"), ports(d), s("name"), s("client"), s("kind"), s("dvendor"), uid, System.currentTimeMillis()) ?: continue
                            Cloud.col("devInv").add(m); n++
                        }
                        toast(a, "\uD83D\uDD2C $n " + T.t("\u05EA\u05D7\u05E7\u05D5\u05E8\u05D9\u05DD \u05E0\u05DB\u05E0\u05E1\u05D5 \u05DC\u05EA\u05D5\u05E8 \u05E9\u05DC \u05DE\u05D7\u05E9\u05D1\u05D9 \u05D4\u05E1\u05D5\u05DB\u05DF"))
                    }.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
            }
            head.text = "\uD83D\uDDC2\uFE0F " + T.t("\u05EA\u05D9\u05E7\u05D9\u05DD") + " (${files.size})"
            list.removeAllViews()
            files.sortedWith(compareBy({ it.s("client") }, { it.s("name") })).forEach { p ->
                val k = macKey(p.s("mac")); val d = byMac[k]
                val lg = p["login"] as? Map<*, *>
                list.addView(TextView(a).apply {
                    textSize = 15f; setPadding(0, q / 2, 0, q / 2)
                    text = (d?.getString("name")?.ifEmpty { null } ?: p.s("name").ifEmpty { p.s("mac") }) + (if (p.s("client").isNotEmpty()) " \u00B7 " + p.s("client") else "") + "\n" +
                        listOf(listOf(p.s("maker"), p.s("model")).filter { it.isNotEmpty() }.joinToString(" "), p.s("ip"), T.t("\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5") + " " + p.n("behindN"), if (lg?.get("ok") == true) "\u2705" else "").filter { it.isNotEmpty() }.joinToString(" \u00B7 ")
                    setOnClickListener { show(a, d, p.s("mac"), if (d != null) ports(d) else emptyList(), who) }
                })
            }
        }
        fun loadFiles() { Cloud.col("devProfiles").get().addOnSuccessListener { s -> files = s.documents.mapNotNull { it.data }; loaded = true; if (!a.isFinishing) paint() }.addOnFailureListener { Err.log(it) } }
        val reg = Cloud.col("devInv").whereGreaterThan("at", System.currentTimeMillis() - 2L * 86400000L).addSnapshotListener { s, e ->
            if (e != null) { Err.log(e); return@addSnapshotListener }
            reqs = s?.documents?.mapNotNull { it.data } ?: emptyList()
            val dn = reqs.count { it.s("state") == "done" }
            if (dn != doneN) { doneN = dn; loadFiles() }   // an investigation ended: the files are read again
            if (!a.isFinishing) paint()
        }
        AlertDialog.Builder(a).setTitle("\uD83D\uDD2C " + T.t("\u05EA\u05D9\u05E7\u05D9 \u05E6\u05D9\u05D5\u05D3 \u05D5\u05DE\u05E6\u05D1 \u05D4\u05EA\u05D7\u05E7\u05D5\u05E8")).setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).setOnDismissListener { reg.remove() }.show()
    }
}
