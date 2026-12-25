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

    private fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_LONG).show()

    /** Opens the device's file. who: MAC -> whose device it is. */
    fun show(a: Activity, d: DocumentSnapshot, ports: List<Int>, who: (String) -> String) {
        val k = macKey(d.getString("mac"))
        if (k.length != 12) { toast(a, T.t("\u05DC\u05DE\u05DB\u05E9\u05D9\u05E8 \u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05DB\u05EA\u05D5\u05D1\u05EA MAC \u2013 \u05D4\u05EA\u05D9\u05E7 \u05E0\u05E9\u05DE\u05E8 \u05DC\u05E4\u05D9 MAC")); return }
        Cloud.col("devProfiles").document(k).get().addOnSuccessListener { p ->
            if (a.isFinishing) return@addOnSuccessListener
            val data = p.data
            val body = if (data == null) T.t("\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4 \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05EA\u05D5\u05D7\u05E7\u05E8.\n\n\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E2\u05D5\u05DE\u05E7 \u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05DB\u05DC \u05DE\u05D4 \u05E9\u05D0\u05E4\u05E9\u05E8 \u05E2\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u2013 \u05D3\u05D2\u05DD, \u05E7\u05D5\u05E9\u05D7\u05D4, \u05DE\u05E1\u05E4\u05E8 \u05E1\u05D9\u05D3\u05D5\u05E8\u05D9, \u05E4\u05D5\u05E8\u05D8\u05D9\u05DD, \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05D3\u05E3 \u05D4\u05E0\u05D9\u05D4\u05D5\u05DC \u05D5-SSH, \u05D5\u05D4\u05E6\u05D9\u05D5\u05D3 \u05E9\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9\u05D5. \u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05DC\u05D1\u05D3: \u05E9\u05D5\u05DD \u05D4\u05D2\u05D3\u05E8\u05D4 \u05DC\u05D0 \u05DE\u05E9\u05EA\u05E0\u05D4 \u05D1\u05DE\u05DB\u05E9\u05D9\u05E8. \u05D4\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E0\u05E2\u05E9\u05D4 \u05D1\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF (On IT \u05DC-Windows 1.9.16 \u05D5\u05DE\u05E2\u05DC\u05D4) \u05D5\u05DC\u05D5\u05E7\u05D7 \u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA.")
                else text(data, who, { T.t(it) }, { MonitorActivity.kindLabel(it) })
            val tv = TextView(a).apply { text = body; textSize = 15f; setTextIsSelectable(true); val q = (16 * resources.displayMetrics.density).toInt(); setPadding(q, q / 2, q, 0) }
            val dlg = AlertDialog.Builder(a).setTitle("\uD83D\uDD2C " + (d.getString("name")?.ifEmpty { null } ?: d.getString("host") ?: k))
                .setView(ScrollView(a).apply { addView(tv) })
                .setPositiveButton("\uD83D\uDD2C " + T.t(if (data == null) "\u05EA\u05D7\u05E7\u05E8 \u05E2\u05DB\u05E9\u05D9\u05D5" else "\u05EA\u05D7\u05E7\u05E8 \u05E9\u05D5\u05D1")) { _, _ -> ask(a, d, ports) }
                .setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null)
            if (data != null) dlg.setNeutralButton("\uD83D\uDD11 " + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9 \u05D5\u05E1\u05D9\u05E1\u05DE\u05D4")) { _, _ -> reveal(a, k) }
            dlg.show()
        }.addOnFailureListener { toast(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
    }

    private fun ask(a: Activity, d: DocumentSnapshot, ports: List<Int>) {
        fun s(f: String) = d.getString(f) ?: ""
        val m = askOf(d.id, s("site"), s("mac"), s("host"), s("check"), s("idBy"), ports, s("name"), s("client"), s("kind"), s("dvendor"), Cloud.user()?.uid ?: "", System.currentTimeMillis())
        if (m == null) { toast(a, T.t("\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E0\u05E2\u05E9\u05D4 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05D1\u05E8\u05E9\u05EA \u05E9\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u2013 \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4 \u05E0\u05D1\u05D3\u05E7 \u05DE\u05D4\u05E2\u05E0\u05DF")); return }
        Cloud.col("devInv").add(m).addOnSuccessListener { toast(a, "\uD83D\uDD2C " + T.t("\u05D4\u05EA\u05D7\u05E7\u05D5\u05E8 \u05E0\u05E9\u05DC\u05D7 \u05DC\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF") + " " + s("site").removePrefix("pc:") + " \u2013 " + T.t("\u05D4\u05EA\u05D9\u05E7 \u05D9\u05EA\u05E2\u05D3\u05DB\u05DF \u05D1\u05E2\u05D5\u05D3 \u05DB\u05DE\u05D4 \u05D3\u05E7\u05D5\u05EA")) }
            .addOnFailureListener { toast(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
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
}
