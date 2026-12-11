package com.clientcaller.app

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

    private val devs = mutableStateListOf<DocumentSnapshot>()
    private val agents = mutableStateListOf<DocumentSnapshot>()
    private val regs = mutableListOf<ListenerRegistration>()
    private var menuFor by mutableStateOf<DocumentSnapshot?>(null)
    private var editing by mutableStateOf<Edit?>(null)
    private var scanning by mutableStateOf(false)

    /** The device being added (doc == null) or edited. */
    private class Edit(val doc: DocumentSnapshot?)

    private fun DocumentSnapshot.s(f: String): String = getString(f) ?: ""
    private fun DocumentSnapshot.n(f: String): Long = (get(f) as? Number)?.toLong() ?: 0L
    private fun DocumentSnapshot.off(): Boolean = getBoolean("on") == false
    private fun DocumentSnapshot.title(): String = s("name").ifEmpty { s("host") }
    private fun DocumentSnapshot.ports(): List<Int> = MonLogic.portsOf(get("ports") as? List<*>, n("port"))
    private fun DocumentSnapshot.ping(): Boolean = MonLogic.pingOf(getBoolean("ping"), ports())

    private fun hm(t: Long): String = if (t <= 0) "" else
        SimpleDateFormat(if (System.currentTimeMillis() - t < 20 * 3600000L) "HH:mm" else "d/M HH:mm", Locale.ROOT).format(Date(t))

    private val cloudOk get() = Sync.on() && Cloud.user() != null && Cloud.org().isNotEmpty()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.applyWindow(this)
        if (cloudOk) {
            regs += Cloud.col("monDevices").addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                devs.clear()
                devs.addAll(s.documents.sortedWith(compareBy<DocumentSnapshot>({ if (it.s("st") == "down") 0 else 1 }, { it.title() })))
            }
            regs += Cloud.col("monAgents").addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                agents.clear()
                agents.addAll(s.documents)
            }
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

    override fun onDestroy() {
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
            item {
                val live = devs.filter { !it.off() }
                val down = live.count { it.s("st") == "down" }
                val up = live.count { it.s("st") == "up" }
                val slow = live.count { it.s("st") == "slow" }
                Text(
                    if (devs.isEmpty()) T.t("\u05E2\u05D5\u05D3 \u05D0\u05D9\u05DF \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8.")
                    else "\uD83D\uDFE2 " + T.t("\u05EA\u05E7\u05D9\u05DF") + ": $up" + (if (slow > 0) "   \u00B7   \uD83D\uDFE0 " + T.t("\u05D0\u05D9\u05D8\u05D9") + ": $slow" else "") + if (down > 0) "   \u00B7   \uD83D\uDD34 " + T.t("\u05DC\u05D0 \u05DE\u05D2\u05D9\u05D1") + ": $down" else "   \u00B7   \u2705 " + T.t("\u05D4\u05DB\u05D5\u05DC \u05EA\u05E7\u05D9\u05DF"),
                    color = if (down > 0) danger else mint, fontSize = 18.sp, fontWeight = FontWeight.Bold
                )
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
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { ask("all") }, Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\uD83D\uDD04 " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05D4\u05DB\u05D5\u05DC \u05E2\u05DB\u05E9\u05D9\u05D5"), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    if (Sync.admin()) OutlinedButton(onClick = { editing = Edit(null) }, Modifier.weight(0.6f).height(52.dp), shape = RoundedCornerShape(16.dp)) {
                        Text("\u2795 " + T.t("\u05E6\u05D9\u05D5\u05D3"), color = text1, fontSize = 16.sp)
                    }
                }
            }
            if (Sync.admin()) item {
                OutlinedButton(onClick = { scanning = true }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("\uD83D\uDD0D \u05E1\u05E8\u05D9\u05E7\u05EA \u05E8\u05E9\u05EA \u2013 \u05D1\u05D7\u05D9\u05E8\u05EA \u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05D5\u05E4\u05D5\u05E8\u05D8\u05D9\u05DD", color = text1, fontSize = 16.sp)
                }
            }
            items(devs, key = { it.id }) { DeviceCard(it, now) }
        }
        menuFor?.let { DeviceMenu(it) }
        editing?.let { EditDialog(it.doc) }
        if (scanning) ScanDialog()
    }

    @Composable
    private fun DeviceCard(d: DocumentSnapshot, now: Long) {
        val st = d.s("st")
        val dot = when { d.off() -> "\u23F8\uFE0F"; st == "up" -> "\uD83D\uDFE2"; st == "slow" -> "\uD83D\uDFE0"; st == "down" -> "\uD83D\uDD34"; else -> "\u26AA" }
        val where = if (d.s("site") == "cloud") "\u2601\uFE0F " + T.t("\u05E2\u05E0\u05DF") else "\uD83D\uDDA5\uFE0F " + d.s("site").removePrefix("pc:")
        Card(
            Modifier.fillMaxWidth().clickable { menuFor = d }, shape = RoundedCornerShape(Theme.R_CARD.dp),
            colors = CardDefaults.cardColors(containerColor = surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("$dot " + d.title(), color = text1, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(kindLabel(d.s("kind")) + (if (d.s("model").isEmpty()) "" else " \u00B7 " + d.s("model")) + (if (d.s("client").isEmpty()) "" else " \u00B7 " + d.s("client")), color = text2, fontSize = 13.sp)
                Text("\u200E" + d.s("host") + "  (" + MonLogic.checks(d.ping(), d.ports()) + ")\u200F \u00B7 " + where, color = text2, fontSize = 13.sp)
                Text(
                    when {
                        d.off() -> T.t("\u05DE\u05D5\u05E9\u05D4\u05D4")
                        st == "down" -> "\uD83D\uDD34 " + T.t("\u05DC\u05D0 \u05DE\u05D2\u05D9\u05D1 \u05DB\u05D1\u05E8") + " " + MonLogic.dur(now - d.n("since")) + (if (d.s("err").isEmpty()) "" else " (" + d.s("err") + ")")
                        st == "slow" -> "\uD83D\uDFE0 " + T.t("\u05D0\u05D9\u05D8\u05D9") + " \u00B7 " + d.n("ms") + "ms" + (if (d.n("base") > 0) " (" + T.t("\u05E8\u05D2\u05D9\u05DC") + " " + d.n("base") + "ms)" else "")
                        st == "up" -> T.t("\u05EA\u05E7\u05D9\u05DF") + (if (d.n("ms") > 0) " \u00B7 " + d.n("ms") + "ms" else "") + " \u00B7 " + T.t("\u05E0\u05D1\u05D3\u05E7") + " " + hm(d.n("at"))
                        else -> T.t("\u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7")
                    },
                    color = if (st == "down") danger else if (st == "slow") warning else text2, fontSize = 14.sp, fontWeight = if (st == "down") FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }

    @Composable
    private fun DeviceMenu(d: DocumentSnapshot) {
        val close = { menuFor = null }
        AlertDialog(
            onDismissRequest = close, title = { Text(d.title()) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { close(); ask(d.id) }, Modifier.fillMaxWidth().height(52.dp)) { Text("\uD83D\uDD04 " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), fontSize = 16.sp) }
                    val tk = d.s("ticket")
                    if (tk.isNotEmpty()) OutlinedButton(onClick = { close(); startActivity(Sync.openIntent(this@MonitorActivity, "ticket", tk)) },
                        Modifier.fillMaxWidth().height(52.dp)) { Text("\uD83C\uDFAB " + T.t("\u05D4\u05E7\u05E8\u05D9\u05D0\u05D4 \u05E9\u05DC \u05D4\u05EA\u05E7\u05DC\u05D4"), color = text1, fontSize = 16.sp) }
                    if (Sync.admin()) OutlinedButton(onClick = { close(); editing = Edit(d) }, Modifier.fillMaxWidth().height(52.dp)) {
                        Text("\u270F\uFE0F " + T.t("\u05E2\u05E8\u05D9\u05DB\u05D4"), color = text1, fontSize = 16.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
        )
    }

    /** Add (d == null) or edit a device - managers only (the cloud rules check it too). */
    @Composable
    private fun EditDialog(d: DocumentSnapshot?) {
        val now = System.currentTimeMillis()
        var name by remember { mutableStateOf(d?.s("name") ?: "") }
        var kind by remember { mutableStateOf(d?.s("kind")?.ifEmpty { "router" } ?: "router") }
        var host by remember { mutableStateOf(d?.s("host") ?: "") }
        var port by remember { mutableStateOf(d?.ports()?.joinToString(", ") ?: "") }
        var ping by remember { mutableStateOf(d?.ping() ?: true) }
        var client by remember { mutableStateOf(d?.s("client") ?: "") }
        var slowMs by remember { mutableStateOf(if (d == null || d.n("slowMs") == 0L) "" else d.n("slowMs").toString()) }
        val sites = remember {
            val l = agents.map { "pc:" + it.id to "\uD83D\uDDA5\uFE0F " + it.id + if (now - it.n("at") < FRESH) "" else " " + T.t("(\u05DC\u05D0 \u05DE\u05D3\u05D5\u05D5\u05D7)") }.toMutableList()
            val cur = d?.s("site") ?: ""
            if (cur.startsWith("pc:") && l.none { it.first == cur }) l += cur to "\uD83D\uDDA5\uFE0F " + cur.removePrefix("pc:")
            l += "cloud" to "\u2601\uFE0F " + T.t("\u05D4\u05E2\u05E0\u05DF \u2013 \u05DB\u05EA\u05D5\u05D1\u05EA \u05E6\u05D9\u05D1\u05D5\u05E8\u05D9\u05EA")
            l
        }
        var site by remember { mutableStateOf(d?.s("site")?.ifEmpty { null } ?: sites.first().first) }
        var on by remember { mutableStateOf(d == null || !d.off()) }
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
                    OutlinedTextField(client, { client = it }, label = { Text(T.t("\u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E7\u05D5\u05DD")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(slowMs, { slowMs = it.filter(Char::isDigit).take(5) }, label = { Text(T.t("\u05D4\u05EA\u05E8\u05D0\u05EA \u05D0\u05D9\u05D8\u05D9\u05D5\u05EA \u05DE\u05E2\u05DC (ms; \u05E8\u05D9\u05E7 = \u05D0\u05D5\u05D8\u05D5\u05DE\u05D8\u05D9)")) },
                        singleLine = true, textStyle = ltr, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    Picker(T.t("\u05E0\u05D1\u05D3\u05E7 \u05DE"), sites, site) { site = it }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { on = !on }) {
                        Checkbox(on, { on = it }); Text(T.t("\u05E4\u05E2\u05D9\u05DC \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8"), color = text1)
                    }
                    if (agents.isEmpty()) Text(T.t("\u2139\uFE0F \u05E6\u05D9\u05D5\u05D3 \u05D1\u05E8\u05E9\u05EA \u05D4\u05E4\u05E0\u05D9\u05DE\u05D9\u05EA \u05E0\u05D1\u05D3\u05E7 \u05E8\u05E7 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05E2\u05DD On IT \u05DC-Windows \u05D1\u05D0\u05D5\u05EA\u05D4 \u05E8\u05E9\u05EA. \u05D1\u05DC\u05D9 \u05DE\u05D7\u05E9\u05D1 \u05DB\u05D6\u05D4 \u2013 \u05E8\u05E7 \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA \u05E6\u05D9\u05D1\u05D5\u05E8\u05D9\u05D5\u05EA (\u2601\uFE0F \u05E2\u05E0\u05DF)."), color = warning, fontSize = 12.sp)
                    if (d != null) TextButton(onClick = { askDelete = true }) { Text("\uD83D\uDDD1\uFE0F " + T.t("\u05DE\u05D7\u05E7 \u05DE\u05D4\u05E0\u05D9\u05D8\u05D5\u05E8"), color = danger) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!MonLogic.hostOk(host)) { bad = true; return@Button }
                    val m = hashMapOf<String, Any>("name" to name.trim().ifEmpty { host }, "kind" to kind, "host" to host, "port" to (MonLogic.parsePorts(port).firstOrNull() ?: 0), "ports" to MonLogic.parsePorts(port),
                        "ping" to (ping || MonLogic.parsePorts(port).isEmpty()),
                        "client" to client.trim(), "site" to site, "on" to on, "slowMs" to (slowMs.toLongOrNull() ?: 0L))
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
    @Composable
    private fun ScanDialog() {
        val close = { scanning = false }
        val now = System.currentTimeMillis()
        val live = agents.filter { now - it.n("at") < FRESH }.ifEmpty { agents.toList() }
        var pc by remember { mutableStateOf(live.firstOrNull()?.id ?: "") }
        var res by remember { mutableStateOf<DocumentSnapshot?>(null) }
        var asked by remember { mutableStateOf(0L) }
        val picks = remember { mutableStateMapOf<String, Pick>() }
        var client by remember { mutableStateOf("") }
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
                    if (agents.isEmpty()) {
                        Text(T.t("\u05D4\u05E1\u05E8\u05D9\u05E7\u05D4 \u05E8\u05E6\u05D4 \u05DE\u05DE\u05D7\u05E9\u05D1 \u05E2\u05DD On IT \u05DC-Windows (\u05D2\u05E8\u05E1\u05D4 1.5 \u05D5\u05DE\u05E2\u05DC\u05D4) \u05E9\u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC\u05E8\u05E9\u05EA. \u05D0\u05D9\u05DF \u05E2\u05D3\u05D9\u05D9\u05DF \u05DE\u05D7\u05E9\u05D1 \u05DB\u05D6\u05D4."), color = warning)
                        return@Column
                    }
                    Picker(T.t("\u05E1\u05D5\u05E8\u05E7 \u05DE\u05D4\u05DE\u05D7\u05E9\u05D1"), agents.map { it.id to "\uD83D\uDDA5\uFE0F " + it.id }, pc) { pc = it; res = null }
                    Button(onClick = {
                        val u = Cloud.user() ?: return@Button
                        asked = System.currentTimeMillis()
                        Cloud.col("monReq").add(mapOf("by" to u.uid, "at" to asked, "dev" to "scan", "kind" to "scan", "pc" to pc))
                    }, Modifier.fillMaxWidth().height(52.dp), enabled = pc.isNotEmpty() && !busy) {
                        Text(if (busy) T.t("\u23F3 \u05E1\u05D5\u05E8\u05E7\u2026 (\u05DB\u05D3\u05E7\u05D4\u2013\u05E9\u05EA\u05D9\u05D9\u05DD)") else if (at > 0) T.t("\uD83D\uDD04 \u05E1\u05E8\u05D5\u05E7 \u05E9\u05D5\u05D1") else T.t("\uD83D\uDD0D \u05E1\u05E8\u05D5\u05E7 \u05E2\u05DB\u05E9\u05D9\u05D5"), fontSize = 16.sp)
                    }
                    if (at > 0) Text(T.t("\u05E0\u05DE\u05E6\u05D0\u05D5") + " ${hosts.size} " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u00B7 \u05E0\u05E1\u05E8\u05E7 \u05D1-") + hm(at) + " \u00B7 " +
                        ((res?.get("nets") as? List<*>)?.joinToString(", ") ?: ""), color = text2, fontSize = 13.sp)
                    if (hosts.isNotEmpty() && res?.get("identAt") == null) Text(T.t("\u23F3 \u05D4\u05D6\u05D9\u05D4\u05D5\u05D9 \u05E9\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD (\u05D9\u05E6\u05E8\u05DF + AI) \u05DE\u05D2\u05D9\u05E2 \u05EA\u05D5\u05DA \u05DB\u05DE\u05D4 \u05E9\u05E0\u05D9\u05D5\u05EA\u2026"), color = warning, fontSize = 12.sp)
                    if (hosts.isNotEmpty()) OutlinedTextField(client, { client = it }, label = { Text(T.t("\u05DC\u05E7\u05D5\u05D7 / \u05DE\u05E7\u05D5\u05DD \u05DC\u05DB\u05DC \u05D4\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    hosts.forEach { h ->
                        val ip = h["ip"] as? String ?: return@forEach
                        val known = devs.any { it.s("host") == ip }
                        val open = (h["ports"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
                        val pk = picks[ip]
                        val ai = h["ai"] as? Map<*, *>
                        val aiLabel = ai?.get("label") as? String ?: ""
                        val vendor = h["vendor"] as? String ?: ""
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (pk != null) Color(Theme.MINT_CONTAINER) else surface)) {
                            Column(Modifier.padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = !known) {
                                    if (pk == null) picks[ip] = Pick((h["name"] as? String ?: "").substringBefore('.').ifEmpty { aiLabel }, ai?.get("kind") as? String ?: h["kind"] as? String ?: "other",
                                        h["ping"] != false, emptySet(), h["mac"] as? String ?: "", vendor, listOfNotNull(ai?.get("brand") as? String, ai?.get("model") as? String).filter { it.isNotEmpty() }.joinToString(" "))
                                    else picks.remove(ip)
                                }) {
                                    if (!known) Checkbox(pk != null, null)
                                    Column {
                                        Text("\u200E$ip\u200F" + ((h["name"] as? String)?.let { if (it.isEmpty()) "" else " \u00B7 $it" } ?: ""), color = text1, fontWeight = FontWeight.Bold)
                                        if (aiLabel.isNotEmpty()) Text("\uD83E\uDD16 " + aiLabel + ((ai?.get("model") as? String)?.let { if (it.isEmpty()) "" else " \u00B7 $it" } ?: ""), color = mint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        if (vendor.isNotEmpty()) Text("\uD83C\uDFF7\uFE0F " + vendor, color = text2, fontSize = 12.sp)
                                        Text(kindLabel(ai?.get("kind") as? String ?: h["kind"] as? String) + (if (open.isEmpty()) "" else " \u00B7 " + open.joinToString(", ")) +
                                            (if (known) " \u00B7 " + T.t("\u2705 \u05DB\u05D1\u05E8 \u05D1\u05E0\u05D9\u05D8\u05D5\u05E8") else ""), color = text2, fontSize = 12.sp)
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
                    picks.forEach { (ip, pk) ->
                        val ports = pk.ports.sorted()
                        Cloud.col("monDevices").add(hashMapOf<String, Any>("name" to pk.name.ifEmpty { ip }, "kind" to pk.kind, "host" to ip, "port" to (ports.firstOrNull() ?: 0),
                            "ports" to ports, "ping" to (pk.ping || ports.isEmpty()), "mac" to pk.mac, "vendor" to pk.vendor, "model" to pk.model, "client" to client.trim(), "site" to "pc:$pc", "on" to true,
                            "st" to "unknown", "since" to t, "at" to 0, "ms" to 0, "ticket" to "", "by" to (Cloud.user()?.uid ?: ""), "created" to t))
                    }
                    if (picks.isNotEmpty()) { toast("\u2705 " + picks.size + " " + T.t("\u05DE\u05DB\u05E9\u05D9\u05E8\u05D9\u05DD \u05E0\u05D5\u05E1\u05E4\u05D5 \u05DC\u05E0\u05D9\u05D8\u05D5\u05E8")); ask("all") }
                    close()
                }, enabled = picks.isNotEmpty()) { Text("\u2795 " + T.t("\u05D4\u05D5\u05E1\u05E3") + " (${picks.size})") }
            },
            dismissButton = { TextButton(onClick = close) { Text(T.t("\u05E1\u05D2\u05D5\u05E8")) } }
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
