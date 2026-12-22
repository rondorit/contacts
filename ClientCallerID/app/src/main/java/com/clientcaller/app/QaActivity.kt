package com.clientcaller.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.ListenerRegistration
import org.json.JSONObject

/**
 * \uD83E\uDDEA Tests before the pilot (Kotlin + Compose). The list comes from the project (docs/qa/checklist.json - updated with the
 * app, read from GitHub, the copy in the app when offline). A manager marks each test: passed / failed / partly, with what
 * happened. A failed test becomes a GitHub issue in the private repo rondorit/onit-qa by itself (server: qaIssue) for Claude's daily fixing round; passing it
 * again closes the issue. Results: orgs/{org}/qa/{test}.
 */
class QaActivity : ComponentActivity() {

    private class Test(val id: String, val module: String, val what: String, val priority: String, val how: String, val expect: String)

    private val canvas = Color(Theme.CANVAS)
    private val surface = Color(Theme.SURFACE)
    private val raised = Color(Theme.SURFACE_RAISED)
    private val mint = Color(Theme.MINT)
    private val text1 = Color(Theme.TEXT_PRIMARY)
    private val text2 = Color(Theme.TEXT_SECONDARY)
    private val danger = Color(Theme.DANGER)
    private val warning = Color(Theme.WARNING)

    private val tests = mutableStateListOf<Test>()
    private val results = mutableStateMapOf<String, DocumentSnapshot>()
    private var reg: ListenerRegistration? = null
    private var filter by mutableStateOf("all")
    private var asking by mutableStateOf<Pair<Test, String>?>(null)
    private var listInfo by mutableStateOf("")

    private val cloudOk get() = Sync.on() && Cloud.user() != null && Cloud.org().isNotEmpty() && Sync.admin()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!Modules.gatePlatform(this)) return   // the pre-pilot tests are the platform manager's tool, not a customer's
        Theme.applyWindow(this)
        load(false)
        if (cloudOk) reg = Cloud.col("qa").addSnapshotListener { s, _ ->
            if (s == null) return@addSnapshotListener
            results.clear()
            s.documents.forEach { results[it.id] = it }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = canvas, surface = surface, onSurface = text1)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(Modifier.fillMaxSize(), color = canvas) { Screen() }
                }
            }
        }
    }

    override fun onDestroy() { reg?.remove(); super.onDestroy() }

    /** The list: the copy kept from the last download, else the one in the app; then the newest from GitHub. */
    private fun load(force: Boolean) {
        val cached = CallLogger.prefs(this).getString("qa_list", "") ?: ""
        val local = cached.ifEmpty { runCatching { assets.open("checklist.json").bufferedReader().readText() }.getOrDefault("") }
        if (!force && local.isNotEmpty()) parse(local, T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E9\u05D1\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4"))
        Thread {
            val net = runCatching {
                val c = java.net.URL("https://raw.githubusercontent.com/rondorit/contacts/cloud/docs/qa/checklist.json?t=" + System.currentTimeMillis())
                    .openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 8000; c.readTimeout = 15000
                c.inputStream.bufferedReader().readText()
            }.getOrNull()
            runOnUiThread {
                if (net != null && net.contains("\"tests\"")) {
                    CallLogger.prefs(this).edit().putString("qa_list", net).apply()
                    parse(net, T.t("\u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05D4\u05E2\u05D3\u05DB\u05E0\u05D9\u05EA"))
                    if (force) toast(T.t("\u2705 \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05E2\u05D5\u05D3\u05DB\u05E0\u05D4"))
                } else if (force) toast(T.t("\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8 \u2013 \u05E0\u05E9\u05D0\u05E8\u05EA \u05D4\u05E8\u05E9\u05D9\u05DE\u05D4 \u05D4\u05E7\u05D5\u05D3\u05DE\u05EA"))
            }
        }.start()
    }

    private fun parse(json: String, src: String) {
        runCatching {
            val o = JSONObject(json)
            val a = o.getJSONArray("tests")
            tests.clear()
            for (i in 0 until a.length()) {
                val t = a.getJSONObject(i)
                tests += Test(t.optString("id"), t.optString("module"), t.optString("what"), t.optString("priority"), t.optString("how"), t.optString("expect"))
            }
            listInfo = src + " \u00B7 " + o.optString("updated")
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun result(id: String): String = results[id]?.getString("result") ?: "none"

    private fun ver(): String = runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: "" }.getOrDefault("")

    private fun save(t: Test, res: String, note: String) {
        val u = Cloud.user() ?: return
        val m = hashMapOf<String, Any>("result" to res, "note" to note.trim().take(1900), "by" to u.uid, "byName" to Sync.myName(), "at" to System.currentTimeMillis(),
            "ver" to ver(), "device" to (Build.MANUFACTURER + " " + Build.MODEL + " \u00B7 Android " + Build.VERSION.RELEASE
                + Err.brief(4).let { if (it.isEmpty()) "" else " \u00B7 \u05E9\u05D2\u05D9\u05D0\u05D5\u05EA \u05E9\u05E7\u05D8\u05D5\u05EA: $it" }),   // quiet errors of this run: places and counts only
            "module" to t.module, "what" to t.what, "how" to t.how, "expect" to t.expect, "priority" to t.priority)
        Cloud.col("qa").document(t.id).set(m, com.google.firebase.firestore.SetOptions.merge())
            .addOnSuccessListener { if (res == "fail" || res == "partial") toast(T.t("\uD83D\uDCE8 \u05E0\u05E9\u05DC\u05D7 \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF")) }
            .addOnFailureListener { toast(T.t("\u05D4\u05E9\u05DE\u05D9\u05E8\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + ": " + it.message) }
    }

    private fun prioLabel(p: String) = when (p) { "critical" -> "\uD83D\uDD34 \u05E7\u05E8\u05D9\u05D8\u05D9"; "important" -> "\uD83D\uDFE0 \u05D7\u05E9\u05D5\u05D1"; else -> "\u26AA \u05E8\u05D2\u05D9\u05DC" }

    @Composable
    private fun Screen() {
        val done = tests.count { result(it.id) == "pass" }
        val failed = tests.count { result(it.id) == "fail" }
        val partial = tests.count { result(it.id) == "partial" }
        val open = tests.size - done - failed - partial
        val shown = tests.filter {
            when (filter) {
                "open" -> result(it.id) == "none"
                "bad" -> result(it.id) == "fail" || result(it.id) == "partial"
                "critical" -> it.priority == "critical" && result(it.id) != "pass"
                else -> true
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp, 10.dp, 12.dp, 60.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("\uD83E\uDDEA \u05D1\u05D3\u05D9\u05E7\u05D5\u05EA \u05DC\u05E4\u05E0\u05D9 \u05E4\u05D9\u05D9\u05DC\u05D5\u05D8", color = text1, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            if (!cloudOk) {
                item { Text(T.t("\u05D4\u05DE\u05E1\u05DA \u05D4\u05D6\u05D4 \u05DC\u05DE\u05E0\u05D4\u05DC, \u05E2\u05DD \u05D4\u05E2\u05E0\u05DF \u05DE\u05D7\u05D5\u05D1\u05E8 (\u05E0\u05D9\u05D4\u05D5\u05DC \u2190 \u2601\uFE0F \u05E2\u05E0\u05DF)."), color = text2) }
                return@LazyColumn
            }
            item {
                Text("\u2705 \u05E2\u05D1\u05E8 $done   \u00B7   \u274C \u05E0\u05DB\u05E9\u05DC $failed   \u00B7   \uD83D\uDFE1 \u05D7\u05DC\u05E7\u05D9\u05EA $partial   \u00B7   \u2B1C \u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7 $open", color = text1, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(T.t("\u05D1\u05D3\u05D9\u05E7\u05D4 \u05E9\u05E0\u05DB\u05E9\u05DC\u05D4 \u05E0\u05E9\u05DC\u05D7\u05EA \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9\u05EA \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF (\u05D3\u05D9\u05D5\u05D5\u05D7 \u05E4\u05E8\u05D8\u05D9 \u05D1-GitHub).") + "\n" + listInfo, color = text2, fontSize = 12.sp)
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("all" to "\u05D4\u05DB\u05D5\u05DC", "critical" to "\u05E7\u05E8\u05D9\u05D8\u05D9 \u05E4\u05EA\u05D5\u05D7", "open" to "\u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7", "bad" to "\u05E0\u05DB\u05E9\u05DC / \u05D7\u05DC\u05E7\u05D9\u05EA").forEach { (k, v) ->
                        Box(Modifier.weight(1f).background(if (filter == k) mint else raised, RoundedCornerShape(12.dp)).clickable { filter = k }.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center) { Text(v, color = if (filter == k) Color(Theme.ON_MINT) else text1, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                }
            }
            item { TextButton(onClick = { load(true) }) { Text("\uD83D\uDD04 \u05D8\u05E2\u05DF \u05E8\u05E9\u05D9\u05DE\u05D4 \u05DE\u05E2\u05D5\u05D3\u05DB\u05E0\u05EA") } }
            var lastModule = ""
            shown.forEach { t ->
                if (t.module != lastModule) {
                    lastModule = t.module
                    item(key = "m_" + t.id) { Text(t.module, color = mint, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp)) }
                }
                item(key = t.id) { TestCard(t) }
            }
        }
        asking?.let { (t, res) -> NoteDialog(t, res) }
    }

    @Composable
    private fun TestCard(t: Test) {
        val r = results[t.id]
        val res = r?.getString("result") ?: "none"
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.what, color = text1, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(prioLabel(t.priority), color = text2, fontSize = 12.sp)
                }
                Text("\u05D0\u05D9\u05DA: " + t.how, color = text2, fontSize = 13.sp)
                Text("\u05E6\u05E4\u05D5\u05D9: " + t.expect, color = text2, fontSize = 13.sp)
                val note = r?.getString("note") ?: ""
                if (note.isNotEmpty() && res != "pass") Text("\uD83D\uDCDD $note", color = warning, fontSize = 13.sp)
                val issue = (r?.get("issue") as? Number)?.toInt() ?: 0
                if (issue > 0) {
                    val closed = r?.getString("issueState") == "closed"
                    Text((if (closed) "\u2705 \u05EA\u05D5\u05E7\u05DF \u05D5\u05E0\u05E1\u05D2\u05E8" else "\uD83D\uDCE8 \u05E0\u05E9\u05DC\u05D7 \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF") + " \u00B7 Issue #$issue", color = if (closed) mint else text2, fontSize = 12.sp,
                        modifier = Modifier.clickable { r?.getString("issueUrl")?.let { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) } })
                } else if ((r?.getString("issueErr") ?: "").isNotEmpty()) Text("\u26A0\uFE0F \u05D4\u05E9\u05DC\u05D9\u05D7\u05D4 \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF \u05E0\u05DB\u05E9\u05DC\u05D4 \u2013 \u05D7\u05E1\u05E8 \u05D8\u05D5\u05E7\u05DF GitHub \u05D1\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA \u05D4\u05E9\u05E8\u05EA", color = danger, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ResBtn("\u2705 \u05E2\u05D1\u05E8", res == "pass", mint) { save(t, "pass", "") }
                    ResBtn("\u274C \u05E0\u05DB\u05E9\u05DC", res == "fail", danger) { asking = t to "fail" }
                    ResBtn("\uD83D\uDFE1 \u05D7\u05DC\u05E7\u05D9\u05EA", res == "partial", warning) { asking = t to "partial" }
                    ResBtn("\u21BA", res == "none", text2, 0.5f) { save(t, "none", "") }
                }
            }
        }
    }

    @Composable
    private fun androidx.compose.foundation.layout.RowScope.ResBtn(label: String, on: Boolean, c: Color, w: Float = 1f, click: () -> Unit) {
        Box(Modifier.weight(w).height(44.dp).background(if (on) c else raised, RoundedCornerShape(12.dp)).clickable(onClick = click),
            contentAlignment = Alignment.Center) {
            Text(label, color = if (on) Color(Theme.ON_MINT) else text1, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
        }
    }

    /** Failed / partly: what happened (goes to the fix). */
    @Composable
    private fun NoteDialog(t: Test, res: String) {
        var note by remember { mutableStateOf(results[t.id]?.getString("note") ?: "") }
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(if (res == "fail") "\u274C \u05E0\u05DB\u05E9\u05DC" else "\uD83D\uDFE1 \u05E2\u05D1\u05E8 \u05D7\u05DC\u05E7\u05D9\u05EA") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(t.what, color = text1, fontWeight = FontWeight.Bold)
                    OutlinedTextField(note, { note = it }, label = { Text(T.t("\u05DE\u05D4 \u05E7\u05E8\u05D4? \u05DE\u05D4 \u05E6\u05D9\u05E4\u05D9\u05EA \u05D5\u05DE\u05D4 \u05E8\u05D0\u05D9\u05EA")) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Text(T.t("\u05E0\u05E9\u05DC\u05D7 \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9 (\u05D3\u05D9\u05D5\u05D5\u05D7 \u05E4\u05E8\u05D8\u05D9)."), color = text2, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = {
                if (note.isBlank()) { toast(T.t("\u05DB\u05EA\u05D5\u05D1 \u05D1\u05E7\u05E6\u05E8\u05D4 \u05DE\u05D4 \u05E7\u05E8\u05D4")); return@TextButton }
                save(t, res, note); asking = null
            }) { Text("\uD83D\uDCE8 \u05E9\u05DE\u05D5\u05E8 \u05D5\u05E9\u05DC\u05D7 \u05DC\u05EA\u05D9\u05E7\u05D5\u05DF") } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("\u05D1\u05D9\u05D8\u05D5\u05DC") } }
        )
    }
}
