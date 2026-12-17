package com.clientcaller.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot

/**
 * \uD83E\uDE7A Router diagnosis (orgs/{org}/routerDiag/{id}): a manager asks from a monitored device; the server adds the logins, the agent PC of
 * the device's site runs the network tests and reads the router's status pages READ ONLY, the server's AI writes findings + what to do.
 */
object RouterDiag {
    private val text1 = Color(Theme.TEXT_PRIMARY)
    private val text2 = Color(Theme.TEXT_SECONDARY)
    private val mint = Color(Theme.MINT)

    /** Asks for a diagnosis of a monitored device; done(id) with the request's id. */
    fun ask(a: Activity, d: DocumentSnapshot, ports: List<Int>, ipOver: String = "", done: (String) -> Unit) {
        val site = d.getString("site") ?: ""
        if (!site.startsWith("pc:")) { Toast.makeText(a, T.t("\u05DC\u05D0\u05D1\u05D7\u05D5\u05DF \u05E0\u05EA\u05D1 \u05E6\u05E8\u05D9\u05DA \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05D1\u05E8\u05E9\u05EA (On IT \u05DC-Windows 1.9.0)"), Toast.LENGTH_LONG).show(); return }
        val host = ipOver.ifEmpty { d.getString("host") ?: "" }
        val m = hashMapOf<String, Any>("by" to (Cloud.user()?.uid ?: ""), "at" to System.currentTimeMillis(), "pc" to site.removePrefix("pc:"), "dev" to d.id,
            "host" to host, "url" to AdminWebActivity.urlOf(host, ports), "mac" to (d.getString("mac") ?: ""), "name" to (d.getString("name") ?: ""),
            "client" to (d.getString("client") ?: ""), "clientPhone" to (d.getString("clientPhone") ?: ""), "ticket" to (d.getString("ticket") ?: ""),
            "model" to (d.getString("model") ?: ""), "state" to "ask")
        Cloud.db().collection("orgs").document(Cloud.org()).collection("routerDiag").add(m)
            .addOnSuccessListener { done(it.id) }
            .addOnFailureListener { Toast.makeText(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message, Toast.LENGTH_LONG).show() }
    }

    private fun st(s: String) = when (s) {
        "approve" -> "\u270B " + T.t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05D0\u05D9\u05E9\u05D5\u05E8 \u05E9\u05DC\u05DA (\u05E0\u05E4\u05EA\u05D7 \u05DE\u05D4\u05D1\u05D5\u05D8 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)")
        "declined" -> "\u274C " + T.t("\u05DC\u05D0 \u05D0\u05D5\u05E9\u05E8")
        "ask" -> "\u23F3 " + T.t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05E9\u05E8\u05EA\u2026")
        "ready" -> "\u23F3 " + T.t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05DC\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF\u2026")
        "collecting" -> "\uD83D\uDD0E " + T.t("\u05DE\u05D7\u05E9\u05D1 \u05D4\u05E1\u05D5\u05DB\u05DF \u05E0\u05DB\u05E0\u05E1 \u05DC\u05E0\u05EA\u05D1 \u05D5\u05E7\u05D5\u05E8\u05D0 \u05D0\u05EA \u05D3\u05E4\u05D9 \u05D4\u05E1\u05D8\u05D8\u05D5\u05E1 (\u05E2\u05D3 2 \u05D3\u05E7\u05D5\u05EA)\u2026")
        "analyzing" -> "\uD83E\uDD16 " + T.t("\u05D4-AI \u05DE\u05E0\u05EA\u05D7\u2026")
        "done" -> "\u2705 " + T.t("\u05D4\u05E1\u05EA\u05D9\u05D9\u05DD")
        "err" -> "\u274C " + T.t("\u05E0\u05DB\u05E9\u05DC")
        else -> s
    }
    private fun lvl(s: Any?) = when (s) { "ok" -> "\uD83D\uDFE2"; "warn" -> "\uD83D\uDFE0"; "bad" -> "\uD83D\uDD34"; else -> "\uD83D\uDD35" }
    private fun Map<*, *>.s(k: String) = (this[k] as? String) ?: ""
    private fun Map<*, *>.n(k: String) = (this[k] as? Number)?.toLong() ?: 0L

    /** The report as plain text (copy / share). */
    fun text(v: Map<*, *>): String {
        val r = v["result"] as? Map<*, *> ?: return ""
        val sb = StringBuilder("\uD83E\uDE7A " + v.s("name").ifEmpty { v.s("host") } + " (" + v.s("host") + ")\n" + r.s("summary"))
        if (r.s("cause").isNotEmpty()) sb.append("\n" + T.t("\u05E1\u05D9\u05D1\u05D4") + ": " + r.s("cause"))
        (r["findings"] as? List<*>)?.forEach { f -> (f as? Map<*, *>)?.let { sb.append("\n\u2022 " + it.s("title") + (if (it.s("detail").isNotEmpty()) " \u2013 " + it.s("detail") else "")) } }
        (r["actions"] as? List<*>)?.let { l -> sb.append("\n" + T.t("\u05DE\u05D4 \u05DC\u05E2\u05E9\u05D5\u05EA") + ":"); l.forEachIndexed { i, x -> (x as? Map<*, *>)?.let { sb.append("\n" + (i + 1) + ". " + it.s("title") + (if (it.s("how").isNotEmpty()) " \u2013 " + it.s("how") else "")) } } }
        return sb.toString()
    }

    /**
     * \uD83C\uDFAB Adds the report to a service ticket of the same client (open tickets of that client / with that MAC) or to a new one,
     * as a follow-up note; the diagnosis remembers the ticket.
     */
    fun attach(a: Activity, id: String, v: Map<*, *>) {
        val org = Cloud.db().collection("orgs").document(Cloud.org())
        org.collection("tickets").orderBy("updated", com.google.firebase.firestore.Query.Direction.DESCENDING).limit(300).get().addOnSuccessListener { qs ->
            val client = v.s("client").trim(); val mac = v.s("mac").lowercase().filter { it.isLetterOrDigit() }
            val open = qs.documents.filter { t ->
                val st = t.getString("status") ?: ""
                st != "Closed" && ((client.isNotEmpty() && (t.getString("clientName") ?: "").trim() == client) ||
                    (mac.length == 12 && (t.getString("mac") ?: "").lowercase().filter { it.isLetterOrDigit() } == mac) || t.id == v.s("ticket"))
            }.take(15)
            val names = (open.map { "\uD83C\uDFAB " + (it.getString("title") ?: "") + " \u00B7 " + (it.getString("status") ?: "") } + ("\u2795 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D7\u05D3\u05E9\u05D4"))).toTypedArray()
            android.app.AlertDialog.Builder(a).setTitle("\uD83C\uDFAB " + T.t("\u05E6\u05E8\u05E3 \u05D0\u05EA \u05D4\u05D0\u05D1\u05D7\u05D5\u05DF \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4") + (if (client.isNotEmpty()) " \u00B7 " + client else ""))
                .setItems(names) { _, i ->
                    val now = System.currentTimeMillis()
                    val r = v["result"] as? Map<*, *>
                    val body = text(v)
                    val note = hashMapOf<String, Any>("text" to body, "time" to now, "by" to (Cloud.user()?.uid ?: ""), "byName" to Sync.myName())
                    val tref = if (i < open.size) open[i].reference else org.collection("tickets").document()
                    val done = { title: String ->
                        org.collection("routerDiag").document(id).update(mapOf("ticket" to tref.id, "ticketNote" to title))
                        Toast.makeText(a, "\uD83C\uDFAB " + T.t("\u05D4\u05D0\u05D1\u05D7\u05D5\u05DF \u05E6\u05D5\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), Toast.LENGTH_SHORT).show()
                    }
                    // the note first, then the ticket (a phone that syncs the ticket already finds it)
                    tref.collection("notes").add(note).addOnSuccessListener {
                        if (i < open.size) tref.update(mapOf("updated" to now, "updatedBy" to (Cloud.user()?.uid ?: ""))).addOnSuccessListener { done(open[i].getString("title") ?: "") }
                        else {
                            val title = ("\uD83E\uDE7A " + (r?.s("summary") ?: T.t("\u05D0\u05D1\u05D7\u05D5\u05DF \u05E0\u05EA\u05D1"))).take(60)
                            val sev = r?.s("severity") ?: ""
                            tref.set(hashMapOf<String, Any>("title" to title, "description" to body, "status" to "Open", "priority" to (if (sev == "bad") "Urgent" else "Normal"),
                                "category" to "Network", "clientName" to client, "clientPhone" to v.s("clientPhone"), "clientAddress" to "", "equipment" to v.s("name"),
                                "mac" to v.s("mac"), "provider" to "", "outStatus" to "", "followupAt" to 0L, "created" to now, "updated" to now,
                                "updatedBy" to (Cloud.user()?.uid ?: ""), "assigneeName" to "", "assigneeUid" to "", "source" to "monitor"))
                                .addOnSuccessListener { done(title) }
                                .addOnFailureListener { Toast.makeText(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message, Toast.LENGTH_LONG).show() }
                        }
                    }.addOnFailureListener { Toast.makeText(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message, Toast.LENGTH_LONG).show() }
                }.setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
        }.addOnFailureListener { Toast.makeText(a, T.t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message, Toast.LENGTH_LONG).show() }
    }

    /** \uD83E\uDE7A Previous diagnoses of one monitored device (newest first); onOpen(id) shows the full report. */
    @Composable
    fun History(devId: String, title: String, onOpen: (String) -> Unit, onClose: () -> Unit) {
        var list by remember(devId) { mutableStateOf<List<com.google.firebase.firestore.DocumentSnapshot>?>(null) }
        DisposableEffect(devId) {
            val reg = Cloud.db().collection("orgs").document(Cloud.org()).collection("routerDiag").whereEqualTo("dev", devId).limit(60)
                .addSnapshotListener { s, _ -> if (s != null) list = s.documents.sortedByDescending { it.getLong("at") ?: 0L } }
            onDispose { reg.remove() }
        }
        AlertDialog(onDismissRequest = onClose, title = { Text("\uD83E\uDE7A " + T.t("\u05D0\u05D1\u05D7\u05D5\u05E0\u05D9\u05DD \u05E7\u05D5\u05D3\u05DE\u05D9\u05DD") + " \u00B7 " + title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val l = list
                    if (l == null) Text("\u23F3", color = text1)
                    else if (l.isEmpty()) Text(T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05E2\u05E9\u05D4 \u05D0\u05D1\u05D7\u05D5\u05DF \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4."), color = text2)
                    else l.forEach { d ->
                        val r = d.get("result") as? Map<*, *>
                        val at = d.getLong("at") ?: 0L
                        val st = d.getString("state") ?: ""
                        OutlinedButton(onClick = { onOpen(d.id) }, Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(android.text.format.DateFormat.format("dd/MM/yy HH:mm", at).toString() + "  " + (if (r != null) lvl(r["severity"]) else if (st == "approve") "\u270B" else if (st == "err" || st == "declined") "\u274C" else "\u23F3") +
                                    (if (!d.getString("ticketNote").isNullOrEmpty()) "  \uD83C\uDFAB" else ""), color = text2, fontSize = 13.sp)
                                Text(r?.s("summary") ?: (d.getString("err") ?: st), color = text1, fontSize = 15.sp, maxLines = 2)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } })
    }

    /** \uD83D\uDCCB The devices connected to the router / switch (read from its device-list pages), each with who it is; \u2753 = unidentified. */
    @Composable
    private fun Clients(a: Activity, x: Map<String, Any>, ad: Map<*, *>, who: (String) -> String) {
        val l = (ad["clients"] as? List<*>)?.mapNotNull { it as? Map<*, *> }?.filter { it["self"] != true }
        if (l == null) return
        if (l.isEmpty()) { Text("\uD83D\uDCCB " + T.t("\u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0\u05D4 \u05E8\u05E9\u05D9\u05DE\u05EA \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD \u05D1\u05D3\u05E4\u05D9 \u05D4\u05E0\u05EA\u05D1"), color = text2, fontSize = 13.sp); return }
        val rows = remember(l) { l.map { it to who(it.s("mac")) } }
        val unk = rows.count { it.second.isEmpty() }
        // \uD83D\uDCA1 whose router it is: the owner most of the identified devices behind it belong to
        val owners = rows.map { it.second.substringBefore(" \u00B7 ").trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
        owners.maxByOrNull { it.value }?.let { (w, n) -> if (n * 2 > owners.values.sum())
            Text("\uD83D\uDCA1 " + T.t("\u05DB\u05E0\u05E8\u05D0\u05D4 \u05D4\u05E0\u05EA\u05D1 \u05E9\u05DC") + ": " + w + " (" + n + "/" + owners.values.sum() + " " + T.t("\u05DE\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05D4\u05DE\u05D6\u05D5\u05D4\u05D9\u05DD") + ")", color = mint, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        Text("\uD83D\uDCCB " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05DE\u05D7\u05D5\u05D1\u05E8\u05D9\u05DD") + " (" + rows.size + ")" + (if (unk > 0) " \u00B7 \u2753 " + unk + " " + T.t("\u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D9\u05DD") else ""),
            color = mint, fontWeight = FontWeight.Bold)
        rows.forEach { (c, w) ->
            Text((if (w.isEmpty()) "\u2753 " + T.t("\u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D4") else "\uD83D\uDC64 " + w) + (if (c.s("name").isNotEmpty()) " \u00B7 " + c.s("name") else "") +
                "\n   \u200E" + c.s("mac") + (if (c.s("ip").isNotEmpty()) "  " + c.s("ip") else "") + (if (c.s("port").isNotEmpty()) "  port " + c.s("port") else "") + "\u200F",
                color = if (w.isEmpty()) Color(Theme.WARNING) else text1, fontSize = 13.sp)
        }
        OutlinedButton(onClick = {
            val q = { v: String -> "\"" + v.replace("\"", "\"\"") + "\"" }
            val sb = StringBuilder("\uFEFF").append(listOf("MAC", "IP", T.t("\u05E9\u05DD \u05D1\u05DE\u05DB\u05E9\u05D9\u05E8"), T.t("\u05E4\u05D5\u05E8\u05D8"), T.t("\u05E9\u05DC \u05DE\u05D9"), T.t("\u05E0\u05EA\u05D1")).joinToString(",") { q(it) }).append("\r\n")
            for ((c, w) in rows) sb.append(listOf(c.s("mac"), c.s("ip"), c.s("name"), c.s("port"), w.ifEmpty { T.t("\u05DC\u05D0 \u05DE\u05D6\u05D5\u05D4\u05D4") }, x.s("name") + " " + x.s("host")).joinToString(",") { q(it) }).append("\r\n")
            try {
                val f = java.io.File(a.cacheDir, "share").apply { mkdirs() }.let { java.io.File(it, "devices-" + x.s("host").replace(Regex("[^0-9.]"), "") + ".csv") }
                f.writeText(sb.toString(), Charsets.UTF_8)
                val uri = FilesProvider.uriFor(f)
                a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "\uD83D\uDCCA"))
            } catch (e: Exception) { Toast.makeText(a, e.message ?: "", Toast.LENGTH_LONG).show() }
        }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("\uD83D\uDCCA " + T.t("\u05D9\u05D9\u05E6\u05D5\u05D0 \u05DC\u05D0\u05E7\u05E1\u05DC"), color = text1, fontSize = 15.sp) }
    }

    @Composable
    fun Dialog(a: Activity, id: String, onClose: () -> Unit, who: (String) -> String = { "" }, clientsFirst: Boolean = false, onAgain: (String) -> Unit) {
        var v by remember(id) { mutableStateOf<Map<String, Any>?>(null) }
        DisposableEffect(id) {
            val reg = Cloud.db().collection("orgs").document(Cloud.org()).collection("routerDiag").document(id)
                .addSnapshotListener { s, _ -> if (s != null && s.exists()) v = s.data }
            onDispose { reg.remove() }
        }
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("\uD83E\uDE7A " + T.t("\u05D0\u05D1\u05D7\u05D5\u05DF \u05E0\u05EA\u05D1")) },
            text = {
                val x = v
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (x == null) { Text("\u23F3", color = text1); return@Column }
                    Text(x.s("name").ifEmpty { x.s("host") } + " \u00B7 \u200E" + x.s("host") + "\u200F" + (if (x.s("client").isNotEmpty()) " \u00B7 \uD83D\uDC64 " + x.s("client") else ""), color = text2, fontSize = 13.sp)
                    Text(st(x.s("state")) + (if (x.s("err").isNotEmpty()) " \u2013 " + x.s("err") else ""), color = text1, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (x.s("state") == "approve" && Sync.admin()) {
                        val ref = Cloud.db().collection("orgs").document(Cloud.org()).collection("routerDiag").document(id)
                        Text("\uD83C\uDFAB " + x.s("ticketNote") + " \u00B7 " + T.t("\u05D4\u05D1\u05D5\u05D8 \u05E8\u05D5\u05E6\u05D4 \u05DC\u05D4\u05E8\u05D9\u05E5 \u05D0\u05D1\u05D7\u05D5\u05DF \u05DC\u05E0\u05EA\u05D1 \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7"), color = text2, fontSize = 13.sp)
                        Button(onClick = { ref.update(mapOf("state" to "ask", "approvedBy" to (Cloud.user()?.uid ?: ""), "approvedAt" to System.currentTimeMillis())) },
                            Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("\u2705 " + T.t("\u05DC\u05D0\u05E9\u05E8 \u05D0\u05EA \u05D4\u05D0\u05D1\u05D7\u05D5\u05DF"), fontSize = 16.sp) }
                        OutlinedButton(onClick = { ref.update(mapOf("state" to "declined", "declineWhy" to T.t("\u05E0\u05D3\u05D7\u05D4 \u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"))) },
                            Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("\u274C " + T.t("\u05DC\u05D0 \u05DC\u05D0\u05E9\u05E8"), color = text1, fontSize = 16.sp) }
                    }
                    val data = x["data"] as? Map<*, *>
                    val md = data?.get("model") as? Map<*, *>
                    if (md != null && (md.s("model").isNotEmpty() || md.s("maker").isNotEmpty()))
                        Text("\uD83C\uDFF7\uFE0F " + listOf(md.s("maker"), md.s("model")).filter { it.isNotEmpty() }.joinToString(" ") + (if (md.s("fw").isNotEmpty()) " \u00B7 " + T.t("\u05E7\u05D5\u05E9\u05D7\u05D4") + " " + md.s("fw") else ""), color = text1, fontSize = 14.sp)
                    val p = (data?.get("net") as? Map<*, *>)?.get("ping") as? Map<*, *>
                    if (p != null && p.n("sent") > 0) Text("\uD83D\uDCF6 ping " + p.n("got") + "/" + p.n("sent") + " (" + p.n("loss") + "%) \u00B7 " + p.n("avg") + "ms \u00B7 " + T.t("\u05E8\u05D9\u05E6\u05D5\u05D3") + " " + p.n("jitter") + "ms", color = text2, fontSize = 13.sp)
                    val ad = data?.get("admin") as? Map<*, *>
                    if (ad != null) Text(when {
                        ad["loggedIn"] == true -> "\uD83D\uDD11 " + T.t("\u05E0\u05DB\u05E0\u05E1 \u05DC\u05E0\u05EA\u05D1 \u00B7 \u05E0\u05E7\u05E8\u05D0\u05D5") + " " + ((ad["pages"] as? List<*>)?.size ?: 0) + " " + T.t("\u05D3\u05E4\u05D9\u05DD")
                        ad.s("err") == "login" -> "\uD83D\uDD11 " + T.t("\u05D0\u05E3 \u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05D0 \u05D4\u05EA\u05D0\u05D9\u05DE\u05D4 \u2013 \u05E8\u05E7 \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E8\u05E9\u05EA")
                        ad.s("err") == "no-pass" -> "\uD83D\uDD11 " + T.t("\u05D0\u05D9\u05DF \u05E1\u05D9\u05E1\u05DE\u05D4 \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA / \u05D1\u05D1\u05E8\u05D9\u05E8\u05D5\u05EA \u05D4\u05DE\u05D7\u05D3\u05DC \u2013 \u05E8\u05E7 \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05E8\u05E9\u05EA")
                        else -> ""
                    }, color = text2, fontSize = 13.sp)
                    if (clientsFirst && ad != null && ad["loggedIn"] == true) Clients(a, x, ad, who)
                    val r = x["result"] as? Map<*, *>
                    if (r != null) {
                        Text(lvl(r["severity"]) + " " + r.s("summary"), color = text1, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        if (r.s("cause").isNotEmpty()) Text(T.t("\u05D4\u05E1\u05D9\u05D1\u05D4 \u05D4\u05E1\u05D1\u05D9\u05E8\u05D4") + ": " + r.s("cause"), color = text2, fontSize = 14.sp)
                        (r["findings"] as? List<*>)?.takeIf { it.isNotEmpty() }?.let { l ->
                            Text(T.t("\u05DE\u05DE\u05E6\u05D0\u05D9\u05DD"), color = mint, fontWeight = FontWeight.Bold)
                            l.forEach { f -> (f as? Map<*, *>)?.let { Text(lvl(it["level"]) + " " + it.s("title") + (if (it.s("detail").isNotEmpty()) "\n   " + it.s("detail") else ""), color = text1, fontSize = 14.sp) } }
                        }
                        (r["actions"] as? List<*>)?.takeIf { it.isNotEmpty() }?.let { l ->
                            Text(T.t("\u05DE\u05D4 \u05DC\u05E2\u05E9\u05D5\u05EA"), color = mint, fontWeight = FontWeight.Bold)
                            l.forEachIndexed { i, f -> (f as? Map<*, *>)?.let { Text((i + 1).toString() + ". " + it.s("title") + (if (it["change"] == true) " (" + T.t("\u05E9\u05D9\u05E0\u05D5\u05D9 \u05D1\u05E0\u05EA\u05D1 \u2013 \u05DC\u05D1\u05E6\u05E2 \u05D9\u05D3\u05E0\u05D9\u05EA") + ")" else "") +
                                (if (it.s("how").isNotEmpty()) "\n   " + it.s("how") else "") + (if (it.s("risk").isNotEmpty()) "\n   \u26A0\uFE0F " + it.s("risk") else ""), color = text1, fontSize = 14.sp) } }
                        }
                        val msg = r.s("clientMsg"); val ph = x.s("clientPhone").filter { it.isDigit() }
                        if (msg.isNotEmpty() && ph.isNotEmpty()) Button(onClick = {
                            val n = if (ph.startsWith("0")) "972" + ph.substring(1) else ph
                            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + n + "?text=" + Uri.encode(msg)))) } catch (e: Exception) { Err.log(e) }
                        }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("\uD83D\uDCF2 " + T.t("\u05E9\u05DC\u05D7 \u05DC\u05DC\u05E7\u05D5\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4"), fontSize = 16.sp) }
                        OutlinedButton(onClick = {
                            a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text(x)), "\uD83E\uDE7A"))
                        }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("\uD83D\uDCE4 " + T.t("\u05E9\u05EA\u05E3 / \u05D4\u05E2\u05EA\u05E7"), color = text1, fontSize = 16.sp) }
                        if (x.s("ticketNote").isNotEmpty()) Text("\uD83C\uDFAB " + T.t("\u05E6\u05D5\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4") + ": " + x.s("ticketNote"), color = mint, fontSize = 14.sp)
                        else OutlinedButton(onClick = { attach(a, id, x) }, Modifier.fillMaxWidth().heightIn(min = 50.dp)) { Text("\uD83C\uDFAB " + T.t("\u05E6\u05E8\u05E3 \u05DC\u05E7\u05E8\u05D9\u05D0\u05D4"), color = text1, fontSize = 16.sp) }
                    }
                    if (!clientsFirst && ad != null && ad["loggedIn"] == true) Clients(a, x, ad, who)
                    Text("\uD83D\uDD12 " + T.t("\u05E7\u05E8\u05D9\u05D0\u05D4 \u05D1\u05DC\u05D1\u05D3: \u05D4\u05E1\u05D5\u05DB\u05DF \u05DC\u05D0 \u05DE\u05E9\u05E0\u05D4 \u05E9\u05D5\u05DD \u05D4\u05D2\u05D3\u05E8\u05D4 \u05D1\u05E0\u05EA\u05D1. \u05DB\u05DC \u05E9\u05D9\u05E0\u05D5\u05D9 \u05DE\u05D5\u05DE\u05DC\u05E5 \u2013 \u05D0\u05EA\u05D4 \u05DE\u05D1\u05E6\u05E2 \u05D0\u05D7\u05E8\u05D9 \u05E9\u05D1\u05D3\u05E7\u05EA."), color = text2, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } },
            dismissButton = { val s = v?.get("state"); if (s == "done" || s == "err") TextButton(onClick = { onAgain(id) }) { Text("\uD83D\uDD04 " + T.t("\u05E9\u05D5\u05D1")) } }
        )
    }
}
