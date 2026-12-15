package com.clientcaller.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.json.JSONArray
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Router maps read by the phone (source "phone"): drawn Excel files where every cell holding a MAC address opens a frame -
 * the cell under it holds the area, and the rows under that hold name | apartment number, until an empty row.
 * A sheet that is a plain table (a header row, then a row per device with a MAC column - e.g. horizen) is read as a table:
 * one record per row with all its columns (owner, house, switch / port...).
 * Every sheet of every chosen file is read; the records go to orgs/{org}/routerMap (the same shape the Windows agent and
 * the server write), only what changed. The files are kept as persistable URIs (Google Drive too).
 */
object RouterMapPhone {
    private val MAC_RE = Regex("^\\s*([0-9a-fA-F]{2}[:\\-.]){5}[0-9a-fA-F]{2}\\s*$")
    class Block(val mac: String, val key: String, val area: String, val cell: String, val units: List<Pair<String, String>>, val file: String,
                val table: Boolean = false, val owner: String = "", val house: String = "", val f: List<Pair<String, String>> = emptyList())
    class Read(val blocks: List<Block>, val perFile: List<Triple<String, Int, String?>>, val errors: List<String>)

    private fun sp(c: Context) = c.getSharedPreferences("rmap", Context.MODE_PRIVATE)
    fun files(c: Context): List<String> = try { JSONArray(sp(c).getString("files", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } } } catch (e: Exception) { emptyList() }
    fun setFiles(c: Context, l: List<String>) { sp(c).edit().putString("files", JSONArray(l.distinct()).toString()).remove("sig").apply() }
    fun name(c: Context, u: String): String = try {
        c.contentResolver.query(Uri.parse(u), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: u.substringAfterLast('/')
    } catch (e: Exception) { Uri.decode(u.substringAfterLast('/')) }

    private fun key(m: String) = m.uppercase().filter { it in "0123456789ABCDEF" }
    private fun fmt(k: String) = k.chunked(2).joinToString(":")
    private fun clean(v: String): String { val t = v.trim(); return if (Regex("^-?\\d+\\.0+$").matches(t)) t.substringBefore('.') else t }

    /** Every sheet: (row, col) -> text, rows / columns from 0, by the cells' own references (empty rows stay empty). */
    internal fun sheets(bytes: ByteArray): List<Pair<String, Map<Long, String>>> {
        val files = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) { val e = z.nextEntry ?: break; val n = e.name.replace('\\', '/').removePrefix("/"); if (n.startsWith("xl/")) files[n] = z.readBytes() }
        }
        val shared = ArrayList<String>()
        files["xl/sharedStrings.xml"]?.let { b ->
            val p = parser(b); var sb: StringBuilder? = null; var inT = false
            while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) { "si" -> sb = StringBuilder(); "t" -> inT = true; "rPh" -> inT = false }
                XmlPullParser.TEXT -> if (inT) sb?.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) { "t" -> inT = false; "si" -> { shared.add(sb?.toString() ?: ""); sb = null } }
            }
        }
        // sheet names in order, and their files
        val rels = HashMap<String, String>()
        files["xl/_rels/workbook.xml.rels"]?.let { b -> val p = parser(b); while (p.next() != XmlPullParser.END_DOCUMENT) if (p.eventType == XmlPullParser.START_TAG && p.name == "Relationship") {
            val t = p.getAttributeValue(null, "Target") ?: ""; rels[p.getAttributeValue(null, "Id") ?: ""] = if (t.startsWith("/")) t.substring(1) else "xl/" + t } }
        val order = ArrayList<Pair<String, String>>()
        files["xl/workbook.xml"]?.let { b -> val p = parser(b); while (p.next() != XmlPullParser.END_DOCUMENT) if (p.eventType == XmlPullParser.START_TAG && p.name == "sheet") {
            var rid = ""; for (i in 0 until p.attributeCount) if (p.getAttributeName(i) == "id" || p.getAttributeName(i).endsWith(":id")) rid = p.getAttributeValue(i)
            rels[rid]?.let { order += (p.getAttributeValue(null, "name") ?: "") to it } } }
        if (order.isEmpty()) files.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }.sorted().forEach { order += it.substringAfterLast('/') to it }
        return order.mapNotNull { (nm, path) ->
            val b = files[path] ?: return@mapNotNull null
            val cells = HashMap<Long, String>()
            val p = parser(b); var ref = ""; var t = ""; var v: StringBuilder? = null; var inV = false
            while (p.next() != XmlPullParser.END_DOCUMENT) when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) { "c" -> { ref = p.getAttributeValue(null, "r") ?: ""; t = p.getAttributeValue(null, "t") ?: ""; v = StringBuilder() }; "v", "t" -> inV = true }
                XmlPullParser.TEXT -> if (inV) v?.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inV = false
                    "c" -> { val raw = v?.toString() ?: ""; val txt = if (t == "s") shared.getOrNull(raw.trim().toIntOrNull() ?: -1) ?: "" else raw
                        val rc = cellRc(ref); if (rc != null && txt.isNotEmpty()) cells[rc.first * 100000L + rc.second] = txt; v = null }
                }
            }
            nm to cells
        }
    }
    private fun parser(b: ByteArray): XmlPullParser = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(ByteArrayInputStream(b), "UTF-8") }
    private fun cellRc(ref: String): Pair<Long, Long>? {
        val m = Regex("^([A-Z]+)(\\d+)$").find(ref.uppercase()) ?: return null
        var c = 0L; for (ch in m.groupValues[1]) c = c * 26 + (ch - 'A' + 1)
        return (m.groupValues[2].toLong() - 1) to (c - 1)
    }
    private fun colName(c: Long): String { var n = c + 1; val sb = StringBuilder(); while (n > 0) { val r = ((n - 1) % 26).toInt(); sb.insert(0, ('A' + r)); n = (n - 1) / 26 }; return sb.toString() }

    private val MAC_ANY = Regex("^(?:[0-9A-Fa-f]{2}[:\\-. ]?){5}[0-9A-Fa-f]{2}$")
    private val MACNAME_RE = Regex("\\bmac\\b|^\u05DE\u05E7$|\u05DE\u05E7 \u05D0\u05D3\u05E8\u05E1|\u05DB\u05EA\u05D5\u05D1\u05EA \u05DE\u05E7|mac address", RegexOption.IGNORE_CASE)
    private val OWNER_RE = Regex("\u05E9\u05D9\u05D5\u05DA|\u05D1\u05E2\u05DC\u05D9\u05DD|\u05D3\u05D9\u05D9\u05E8|\u05E9\u05DD|owner|name", RegexOption.IGNORE_CASE)
    private val SECRET_RE = Regex("\u05E1\u05D9\u05E1\u05DE|password|pass\\b|pwd|\u05E7\u05D5\u05D3", RegexOption.IGNORE_CASE)
    private val HOUSE_RE = Regex("^\u05D1\u05D9\u05EA$|\u05DE\u05E1.? ?\u05D1\u05D9\u05EA|house", RegexOption.IGNORE_CASE)
    private fun macsIn(v: String) = v.trim().split(Regex("[\\s,;/]+")).filter { MAC_ANY.matches(it) }

    /** A plain table in the sheet: (header row, headers, MAC column), or null - a drawn map gives null. */
    private fun tableOf(cells: Map<Long, String>): Triple<Long, List<String>, Int>? {
        val rows = cells.keys.map { it / 100000L }.distinct().sorted()
        for (hr in rows.take(10)) {
            val maxC = cells.keys.filter { it / 100000L == hr }.maxOf { it % 100000L }
            val headers = (0..maxC).map { c -> clean(cells[hr * 100000L + c] ?: "") }
            if (headers.count { it.isNotEmpty() } < 2 || headers.any { macsIn(it).isNotEmpty() }) continue
            val below = rows.filter { it > hr }.take(500)
            for (c in headers.indices) {
                var filled = 0; var macs = 0
                for (r in below) { val v = (cells[r * 100000L + c] ?: "").trim(); if (v.isEmpty()) continue; filled++; if (macsIn(v).isNotEmpty()) macs++ }
                if (macs > 0 && (MACNAME_RE.containsMatchIn(headers[c]) || (filled >= 3 && macs * 3 >= filled * 2))) return Triple(hr, headers, c)
            }
        }
        return null
    }

    /** The blocks of one file. */
    fun parse(bytes: ByteArray, file: String): List<Block> {
        val out = ArrayList<Block>()
        for ((sn, cells) in sheets(bytes)) {
            fun at(r: Long, c: Long) = clean(cells[r * 100000L + c] ?: "")
            val maxR = (cells.keys.maxOrNull() ?: 0L) / 100000L
            val t = tableOf(cells)
            if (t != null) {   // a table sheet: a record per row, with all its columns
                val (hr, headers, mc) = t
                val oc = headers.indexOfFirst { OWNER_RE.containsMatchIn(it) && !SECRET_RE.containsMatchIn(it) }
                val hc = headers.indexOfFirst { HOUSE_RE.containsMatchIn(it.trim()) }
                val seen = HashSet<String>()
                for (r in cells.keys.map { it / 100000L }.distinct().sorted().filter { it > hr }) {
                    for (one in macsIn(at(r, mc.toLong()))) {
                        val kk = key(one); if (kk.length != 12 || !seen.add(kk)) continue
                        val f = headers.indices.mapNotNull { c -> val v = at(r, c.toLong()); if (v.isEmpty() || headers[c].isEmpty()) null else headers[c] to v }
                        out += Block(fmt(kk), kk, "", "$sn!${colName(mc.toLong())}${r + 1}", emptyList(), file, true,
                            if (oc >= 0) at(r, oc.toLong()) else "", if (hc >= 0) at(r, hc.toLong()) else "", f)
                    }
                }
                continue
            }
            for ((k, v) in cells.entries.sortedBy { it.key }) {
                if (!MAC_RE.matches(v)) continue
                val r = k / 100000L; val c = k % 100000L
                val units = ArrayList<Pair<String, String>>()
                var rr = r + 2
                while (rr <= maxR + 1) {
                    val nm = at(rr, c); val apt = at(rr, c + 1)
                    if (nm.isEmpty() && apt.isEmpty()) break
                    if (MAC_RE.matches(nm)) break
                    units += apt to nm; rr++
                }
                val kk = key(v)
                out += Block(fmt(kk), kk, at(r + 1, c), "$sn!${colName(c)}${r + 1}", units, file)
            }
        }
        return out
    }

    /** Reads every chosen file; a MAC twice: the first file wins (a warning). */
    fun readAll(c: Context): Read {
        val blocks = ArrayList<Block>(); val per = ArrayList<Triple<String, Int, String?>>(); val errs = ArrayList<String>(); val seen = HashMap<String, String>()
        for (u in files(c)) {
            val nm = name(c, u)
            try {
                val bytes = c.contentResolver.openInputStream(Uri.parse(u))?.use { it.readBytes() } ?: throw Exception("\u05DC\u05D0 \u05E0\u05E4\u05EA\u05D7")
                var n = 0
                for (b in parse(bytes, nm)) { val f = seen[b.key]; if (f != null) { errs += "${b.mac} \u05DB\u05D1\u05E8 \u05D1-$f"; continue }; seen[b.key] = nm; blocks += b; n++ }
                per += Triple(u, n, null)
            } catch (e: Exception) { per += Triple(u, 0, e.message ?: "error"); errs += nm + ": " + (e.message ?: "error") }
        }
        return Read(blocks, per, errs)
    }

    private fun range(nums: List<String>): String {
        val n = nums.mapNotNull { it.toLongOrNull() }.filter { it > 0 }.distinct().sorted(); val out = ArrayList<String>(); var i = 0
        while (i < n.size) { var j = i; while (j + 1 < n.size && n[j + 1] == n[j] + 1) j++; out += if (i == j) "${n[i]}" else "${n[i]}\u2013${n[j]}"; i = j + 1 }
        return out.joinToString(", ")
    }
    /** One router's record (the same shape as the Windows agent / the server). */
    fun doc(b: Block): HashMap<String, Any> {
        if (b.table) return hashMapOf("mac" to b.mac, "owner" to b.owner, "names" to (if (b.owner.isNotEmpty()) listOf(b.owner) else emptyList()), "share" to "", "area" to "",
            "house" to b.house, "units" to emptyList<Any>(), "f" to b.f.map { hashMapOf("h" to it.first, "v" to it.second) }, "file" to b.file, "cell" to b.cell)
        val names = b.units.map { it.second.trim() }.filter { it.isNotEmpty() }.distinct()
        val share = listOf(b.area, range(b.units.map { it.first })).filter { it.isNotEmpty() }.joinToString(" ")
        return hashMapOf("mac" to b.mac, "owner" to (if (names.isNotEmpty()) names.joinToString(", ") else "\u05D3\u05D9\u05E8\u05D5\u05EA $share"), "names" to names, "share" to share, "area" to b.area,
            "units" to b.units.map { hashMapOf("apt" to it.first, "name" to it.second.trim()) }, "file" to b.file, "cell" to b.cell)
    }

    @Volatile private var busy = false
    /** The phone is the source: read the files and rewrite routerMap (only what changed). [done]: a short report (Hebrew) or an error. Off the main thread. */
    fun sync(c: Context, force: Boolean, done: (String) -> Unit) {
        if (busy) { done("\u2026"); return }
        Cloud.db().collection("orgs").document(Cloud.org()).get().addOnSuccessListener { o ->
            val src = ((o.get("clients") as? Map<*, *>)?.get("mapSrc") as? String) ?: "pc"
            if (src != "phone") { done(""); return@addOnSuccessListener }
            busy = true
            Thread {
                try {
                    val rd = readAll(c)
                    val sig = files(c).joinToString("|") + "#" + rd.blocks.joinToString("|") { it.key + it.area + it.owner + it.units.joinToString { u -> u.first + u.second } + it.f.joinToString { x -> x.first + x.second } }
                    if (!force && sig == sp(c).getString("sig", "")) { busy = false; done(""); return@Thread }
                    val docs = rd.blocks.associate { it.key to doc(it) }
                    Cloud.col("routerMap").get().addOnSuccessListener { s ->
                        val ops = ArrayList<(com.google.firebase.firestore.WriteBatch) -> Unit>(); var put = 0; var gone = 0
                        val old = s.documents.associateBy { it.id }
                        for ((k, v) in docs) {
                            val o2 = old[k]
                            val same = o2 != null && listOf("owner", "share", "area", "house", "file", "cell").all { f -> (o2.get(f) ?: "") == (v[f] ?: "") } && o2.get("units") == v["units"] && (o2.get("f") ?: emptyList<Any>()) == (v["f"] ?: emptyList<Any>())
                            if (!same) { put++; ops += { b -> b.set(Cloud.col("routerMap").document(k), v + mapOf("src" to "phone", "upd" to System.currentTimeMillis())) } }
                        }
                        for (k in old.keys) if (!docs.containsKey(k)) { gone++; ops += { b -> b.delete(Cloud.col("routerMap").document(k)) } }
                        val tasks = ops.chunked(400).map { ch -> Cloud.db().batch().also { b -> ch.forEach { it(b) } }.commit() }
                        com.google.android.gms.tasks.Tasks.whenAll(tasks).addOnCompleteListener { t ->
                            busy = false
                            if (!t.isSuccessful) { done("\u05E0\u05DB\u05E9\u05DC: " + (t.exception?.message ?: "")); return@addOnCompleteListener }
                            sp(c).edit().putString("sig", sig).apply()
                            Cloud.db().collection("orgs").document(Cloud.org()).update("clients.mapPhone", hashMapOf("at" to System.currentTimeMillis(), "count" to docs.size,
                                "files" to rd.perFile.map { name(c, it.first) }, "err" to rd.errors.take(5).joinToString(" \u00B7 ")))
                            done("\uD83D\uDDFA\uFE0F ${docs.size} \u05E0\u05EA\u05D1\u05D9\u05DD \u00B7 $put \u05E2\u05D5\u05D3\u05DB\u05E0\u05D5, $gone \u05E0\u05DE\u05D7\u05E7\u05D5" + (if (rd.errors.isNotEmpty()) " \u00B7 \u26A0\uFE0F " + rd.errors.first() else ""))
                        }
                    }.addOnFailureListener { busy = false; done("\u05E0\u05DB\u05E9\u05DC: " + (it.message ?: "")) }
                } catch (e: Exception) { busy = false; done("\u05E0\u05DB\u05E9\u05DC: " + (e.message ?: "")) }
            }.start()
        }.addOnFailureListener { done("\u05E0\u05DB\u05E9\u05DC: " + (it.message ?: "")) }
    }
}
