package com.clientcaller.app

import android.content.Context
import android.net.Uri

/**
 * \uD83D\uDCE1 The network table read by the phone (source "phone"): a plain table (a header row, then a row per device) with a
 * MAC column, from an Excel sheet (.xlsx) or a CSV file - also from Google Drive (a persistable URI).
 * The records are the same shape the Windows agent and the server write: netRecs/{MAC key} =
 * { mac, owner, house, f: [{ h, v }], k (search text, no secret columns) } - only what changed is written.
 * Status: orgs/{org}.clients.netPhone = { at, count, file, sheet, err }.
 */
object NetTablePhone {
    private val MAC_RE = Regex("^(?:[0-9A-Fa-f]{2}[:\\-. ]?){5}[0-9A-Fa-f]{2}$")
    private val OWNER_RE = Regex("\u05E9\u05D9\u05D5\u05DA|\u05D1\u05E2\u05DC\u05D9\u05DD|\u05D3\u05D9\u05D9\u05E8|\u05E9\u05DD|owner|name", RegexOption.IGNORE_CASE)
    private val SECRET_RE = Regex("\u05E1\u05D9\u05E1\u05DE|password|pass\\b|pwd|\u05E7\u05D5\u05D3", RegexOption.IGNORE_CASE)
    private val HOUSE_RE = Regex("^\u05D1\u05D9\u05EA$|\u05DE\u05E1.? ?\u05D1\u05D9\u05EA|house", RegexOption.IGNORE_CASE)
    private val MACNAME_RE = Regex("\\bmac\\b|^\u05DE\u05E7$|\u05DE\u05E7 \u05D0\u05D3\u05E8\u05E1|\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05E7|mac address", RegexOption.IGNORE_CASE)

    class Table(val sheets: List<String>, val sheet: String, val headers: List<String>, val rows: List<List<String>>)

    private fun sp(c: Context) = c.getSharedPreferences("nett", Context.MODE_PRIVATE)
    fun file(c: Context): String = sp(c).getString("file", "") ?: ""
    fun sheet(c: Context): String = sp(c).getString("sheet", "") ?: ""
    fun owner(c: Context): String = sp(c).getString("owner", "") ?: ""
    fun set(c: Context, file: String, sheet: String, owner: String) {
        sp(c).edit().putString("file", file).putString("sheet", sheet).putString("owner", owner).remove("sig").apply()
    }

    private fun macK(m: String) = m.uppercase().filter { it in "0123456789ABCDEF" }
    private fun macF(k: String) = k.chunked(2).joinToString(":")
    private fun clean(v: String): String { val t = v.replace("\r", "").trim(); return if (Regex("^-?\\d+\\.0+$").matches(t)) t.substringBefore('.') else t }

    /** One sheet's cells as a table: the first non-empty row holds the headers. */
    private fun table(cells: Map<Long, String>): Pair<List<String>, List<List<String>>> {
        if (cells.isEmpty()) return emptyList<String>() to emptyList()
        val byRow = cells.entries.groupBy { it.key / 100000L }.toSortedMap()
        val first = byRow.firstKey()
        val maxC = (byRow[first] ?: emptyList()).maxOf { it.key % 100000L }
        val headers = (0..maxC).map { c -> clean(cells[first * 100000L + c] ?: "") }
        val rows = byRow.keys.filter { it > first }.map { r -> headers.indices.map { c -> clean(cells[r * 100000L + c] ?: "") } }.filter { r -> r.any { it.isNotEmpty() } }
        return headers to rows
    }

    /** A simple CSV reader (quotes, commas or semicolons). */
    private fun csv(text: String): List<List<String>> {
        val lines = text.removePrefix("\uFEFF").split(Regex("\r?\n")).filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val sep = if (lines[0].count { it == ';' } > lines[0].count { it == ',' }) ';' else ','
        return lines.map { ln ->
            val out = ArrayList<String>(); val sb = StringBuilder(); var q = false; var i = 0
            while (i < ln.length) {
                val ch = ln[i]
                if (q) { if (ch == '"') { if (i + 1 < ln.length && ln[i + 1] == '"') { sb.append('"'); i++ } else q = false } else sb.append(ch) }
                else if (ch == '"') q = true else if (ch == sep) { out += clean(sb.toString()); sb.setLength(0) } else sb.append(ch)
                i++
            }
            out += clean(sb.toString()); out
        }
    }

    fun macColumns(headers: List<String>, rows: List<List<String>>): List<Int> = headers.indices.filter { i ->
        if (MACNAME_RE.containsMatchIn(headers[i].trim())) return@filter true
        var filled = 0; var macs = 0
        for (r in rows.take(500)) { val v = r.getOrNull(i)?.trim() ?: ""; if (v.isEmpty()) continue; filled++; if (v.split(Regex("[\\s,;/]+")).any { MAC_RE.matches(it) }) macs++ }
        filled >= 3 && macs * 3 >= filled
    }

    /** Reads the file: the sheet asked for, or the first sheet that has a MAC column. */
    fun read(c: Context, uri: String, want: String): Table {
        val bytes = c.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() } ?: throw Exception("\u05D4\u05E7\u05D5\u05D1\u05E5 \u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7")
        val isZip = bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        if (!isZip) {
            val all = csv(String(bytes, Charsets.UTF_8))
            val start = all.indexOfFirst { r -> r.any { it.isNotEmpty() } }
            if (start < 0) return Table(listOf("CSV"), "CSV", emptyList(), emptyList())
            val h = all[start]
            return Table(listOf("CSV"), "CSV", h, all.drop(start + 1).map { r -> h.indices.map { r.getOrNull(it) ?: "" } }.filter { r -> r.any { it.isNotEmpty() } })
        }
        val sh = RouterMapPhone.sheets(bytes)
        val names = sh.map { it.first }
        val pick = sh.firstOrNull { it.first == want } ?: sh.firstOrNull { val (h, r) = table(it.second); macColumns(h, r).isNotEmpty() } ?: sh.firstOrNull()
            ?: return Table(names, "", emptyList(), emptyList())
        val (h, r) = table(pick.second)
        return Table(names, pick.first, h, r)
    }

    /** The owner column: the chosen one, or a name-like column that is not a secret. */
    fun ownerCol(headers: List<String>, want: String): Int {
        val i = headers.indexOf(want)
        return if (i >= 0) i else headers.indexOfFirst { OWNER_RE.containsMatchIn(it) && !SECRET_RE.containsMatchIn(it) }
    }

    /** The records { MAC key: doc }, or null when there is no MAC column. */
    fun docs(t: Table, owner: String): Map<String, HashMap<String, Any>>? {
        val mc = macColumns(t.headers, t.rows).firstOrNull() ?: return null
        val oc = ownerCol(t.headers, owner)
        val hc = t.headers.indexOfFirst { HOUSE_RE.containsMatchIn(it.trim()) }
        val out = LinkedHashMap<String, HashMap<String, Any>>()
        for (r in t.rows) for (one in (r.getOrNull(mc) ?: "").split(Regex("[\\s,;/]+"))) {
            val k = macK(one); if (k.length != 12) continue
            val f = t.headers.indices.mapNotNull { i -> val v = (r.getOrNull(i) ?: "").trim(); if (v.isEmpty() || t.headers[i].isEmpty()) null else hashMapOf("h" to t.headers[i], "v" to v) }
            val ow = if (oc >= 0) (r.getOrNull(oc) ?: "").trim() else ""
            val house = if (hc >= 0) (r.getOrNull(hc) ?: "").trim() else ""
            val key = (listOf(ow, house, macF(k), k) + f.filter { !SECRET_RE.containsMatchIn(it["h"] ?: "") }.map { it["v"] ?: "" }).joinToString(" ").lowercase()
            out[k] = hashMapOf("mac" to macF(k), "owner" to ow, "house" to house, "f" to f, "k" to key)
        }
        return out
    }

    @Volatile private var busy = false
    /** The phone is the source: read the file and rewrite netRecs (only what changed). [done]: a short report or an error (Hebrew). */
    fun sync(c: Context, force: Boolean, done: (String) -> Unit) {
        if (busy) { done("\u2026"); return }
        val uri = file(c); if (uri.isEmpty()) { done(""); return }
        val orgRef = Cloud.db().collection("orgs").document(Cloud.org())
        orgRef.get().addOnSuccessListener { o ->
            val cl = o.get("clients") as? Map<*, *>
            if ((cl?.get("netSrc") as? String) != "phone") { done(""); return@addOnSuccessListener }
            busy = true
            Thread {
                try {
                    val name = RouterMapPhone.name(c, uri)
                    val t = read(c, uri, sheet(c))
                    val d = docs(t, owner(c))
                    if (d == null) {
                        busy = false
                        orgRef.update("clients.netPhone", hashMapOf("at" to System.currentTimeMillis(), "count" to 0, "file" to name, "sheet" to t.sheet, "err" to "no_mac"))
                        done("\u274C " + T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05E2\u05DE\u05D5\u05D3\u05EA MAC \u05D1\u05D2\u05D9\u05DC\u05D9\u05D5\u05DF") + " " + t.sheet); return@Thread
                    }
                    val sig = uri + "#" + t.sheet + "#" + owner(c) + "#" + d.entries.joinToString("|") { it.key + it.value["k"] + it.value["owner"] }.hashCode()
                    if (!force && sig == sp(c).getString("sig", "")) { busy = false; done(""); return@Thread }
                    Cloud.col("netRecs").get().addOnSuccessListener { s ->
                        val ops = ArrayList<(com.google.firebase.firestore.WriteBatch) -> Unit>(); var put = 0; var gone = 0
                        val old = s.documents.associateBy { it.id }
                        for ((k, v) in d) {
                            val o2 = old[k]
                            val same = o2 != null && listOf("mac", "owner", "house", "k").all { f -> (o2.get(f) ?: "") == (v[f] ?: "") } && o2.get("f") == v["f"]
                            if (!same) { put++; ops += { b -> b.set(Cloud.col("netRecs").document(k), v + mapOf("src" to "phone", "upd" to System.currentTimeMillis())) } }
                        }
                        for (k in old.keys) if (!d.containsKey(k)) { gone++; ops += { b -> b.delete(Cloud.col("netRecs").document(k)) } }
                        val tasks = ops.chunked(400).map { ch -> Cloud.db().batch().also { b -> ch.forEach { it(b) } }.commit() }
                        com.google.android.gms.tasks.Tasks.whenAll(tasks).addOnCompleteListener { r ->
                            busy = false
                            if (!r.isSuccessful) { done(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (r.exception?.message ?: "")); return@addOnCompleteListener }
                            sp(c).edit().putString("sig", sig).apply()
                            orgRef.update("clients.netPhone", hashMapOf("at" to System.currentTimeMillis(), "count" to d.size, "file" to name, "sheet" to t.sheet, "err" to ""))
                            done("\uD83D\uDCE1 ${d.size} " + T.t("\u05DB\u05EA\u05D5\u05D1\u05D5\u05EA MAC") + " \u00B7 $put " + T.t("\u05E2\u05D5\u05D3\u05DB\u05E0\u05D5") + ", $gone " + T.t("\u05E0\u05DE\u05D7\u05E7\u05D5"))
                        }
                    }.addOnFailureListener { busy = false; done(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
                } catch (e: Exception) { busy = false; done(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (e.message ?: "")) }
            }.start()
        }.addOnFailureListener { done(T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + (it.message ?: "")) }
    }
}
