package com.clientcaller.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * \uD83C\uDF10 A device's web admin (router / switch / camera) inside the app, logged in from the network table:
 * the login form is filled and its login button pressed once (assets/admin-fill.js, the same script as On IT for
 * Windows); HTTP basic auth is answered once; a self-signed certificate of a device on the local network is accepted.
 */
class AdminWebActivity : Activity() {
    companion object {
        /** [logins]: the logins to try in order (the network table's, then the organisation's default passwords). */
        fun intent(c: Context, url: String, user: String, pass: String, title: String, logins: List<Pair<String, String>> = emptyList()): Intent =
            Intent(c, AdminWebActivity::class.java).putExtra("url", url).putExtra("user", user).putExtra("pass", pass).putExtra("title", title)
                .putExtra("logins", org.json.JSONArray(logins.map { org.json.JSONObject().put("u", it.first).put("p", it.second) }).toString())

        /** A login form still visible on the page. */
        // a visible password field (or a text field named "pass..." that the page turns into one) - also inside same-origin frames
        // \uD83E\uDDEA what the page holds (for support): address, title, frames, and every input in each reachable document - no values
        const val DEBUG = "(function(){var o={url:location.href,title:document.title,docs:[]};function w(d,k,src){if(k>4)return;var x={src:src,frames:[],inputs:[]};try{Array.prototype.forEach.call(d.querySelectorAll('input,button,select'),function(e){x.inputs.push([e.tagName,e.type||'',e.name||'',e.id||'',e.readOnly?'ro':'',(e.offsetWidth||e.offsetHeight)?'vis':'hid',(e.value&&e.type!=='password'&&e.type!=='text')?String(e.value).slice(0,20):''].join(':'))});var f=d.querySelectorAll('iframe,frame');for(var i=0;i<f.length;i++){var s=f[i].src||f[i].getAttribute('src')||'';x.frames.push(s);try{w(f[i].contentDocument,k+1,s)}catch(e){x.frames.push('cross-origin:'+s)}}}catch(e){x.err=String(e)}o.docs.push(x)}w(document,0,'top');return JSON.stringify(o)})()"
        // the first frame whose document cannot be reached (another origin / port): opened by itself when the login form is not found
        const val XFRAME = "(function(){var f=document.querySelectorAll('iframe,frame');for(var i=0;i<f.length;i++){try{if(f[i].contentDocument)continue}catch(e){}if(f[i].src)return f[i].src}return ''})()"
        const val HAS_PW = "(function(){function v(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length)}function has(d,k){if(!d||k>4)return false;if(Array.prototype.some.call(d.querySelectorAll('input'),function(e){return v(e)&&(e.type==='password'||(/^(text|)\$/i.test(e.type||'')&&/pass|pwd|psw/i.test((e.name||'')+' '+(e.id||'')+' '+(e.placeholder||''))))}))return true;var f=d.querySelectorAll('iframe,frame');for(var i=0;i<f.length;i++){try{if(has(f[i].contentDocument,k+1))return true}catch(x){}}return false}return has(document,0)})()"

        /** The login in a network-table record [f: [{h, v}]]: a user column; the admin / router password, not the Wi-Fi one. */
        fun loginOf(f: List<Map<*, *>>): Triple<String, String, String> {
            val secret = Regex("\u05E1\u05D9\u05E1\u05DE|password|pass\\b|pwd|\u05E7\u05D5\u05D3", RegexOption.IGNORE_CASE)
            val wifi = Regex("wi-?fi|\u05D0\u05DC\u05D7\u05D5\u05D8|wpa|ssid|psk", RegexOption.IGNORE_CASE)
            val admin = Regex("\u05E0\u05D9\u05D4\u05D5\u05DC|admin|\u05E0\u05EA\u05D1|\u05E8\u05D0\u05D5\u05D8\u05E8|router|\u05DE\u05DE\u05E9\u05E7|web|\u05DB\u05E0\u05D9\u05E1\u05D4|\u05D2\u05D9\u05E9\u05D4", RegexOption.IGNORE_CASE)
            val userRe = Regex("\u05DE\u05E9\u05EA\u05DE\u05E9|\u05D9\u05D5\u05D6\u05E8|user|login|\u05E9\u05DD \u05DB\u05E0\u05D9\u05E1\u05D4", RegexOption.IGNORE_CASE)
            fun h(x: Map<*, *>) = x["h"]?.toString() ?: ""
            fun v(x: Map<*, *>) = x["v"]?.toString()?.trim() ?: ""
            val pw = f.filter { secret.containsMatchIn(h(it)) && v(it).isNotEmpty() }
            val pass = pw.firstOrNull { admin.containsMatchIn(h(it)) && !wifi.containsMatchIn(h(it)) } ?: pw.firstOrNull { !wifi.containsMatchIn(h(it)) }
            val user = f.firstOrNull { userRe.containsMatchIn(h(it)) && !secret.containsMatchIn(h(it)) && !wifi.containsMatchIn(h(it)) && v(it).isNotEmpty() }
            return Triple(if (user != null) v(user) else if (pass != null) "admin" else "", if (pass != null) v(pass) else "", if (pass != null) h(pass) else "")
        }

        /** The address to open: https when the device answers only on 443, else http (an admin port like 8080 when that is what it has). */
        fun urlOf(host: String, ports: List<Int>): String {
            val h = host.trim()
            if (h.startsWith("http://", true) || h.startsWith("https://", true)) return h
            val alt = ports.firstOrNull { it in listOf(8080, 8000, 8008, 8888, 81) }
            return if (443 in ports && 80 !in ports) "https://$h" else if (alt != null && 80 !in ports) "http://$h:$alt" else "http://$h"
        }
    }

    private lateinit var web: WebView
    private var authTries = 0
    /** The logins to try in order; [idx] = the one tried last (-1 = none yet). A form still there 5 s after a try = the next one. */
    private val logins = mutableListOf<Pair<String, String>>()
    private var idx = -1
    private var started = false
    private var fill = ""
    private val h = android.os.Handler(android.os.Looper.getMainLooper())
    private var check: Runnable? = null
    private var pageGen = 0

    private fun q(x: String) = org.json.JSONObject.quote(x)
    private fun submit(u: String, p: String) { if (fill.isNotEmpty()) web.evaluateJavascript(fill + "(" + q(u) + "," + q(p) + ",true)", null) }
    private fun attempt(i: Int) {
        if (isFinishing || i >= logins.size) return
        idx = i
        submit(logins[i].first, logins[i].second)
        check?.let { h.removeCallbacks(it) }
        check = Runnable {
            if (isFinishing) return@Runnable
            web.evaluateJavascript(HAS_PW) { r ->
                if (r != "true") return@evaluateJavascript   // logged in
                if (idx + 1 < logins.size) attempt(idx + 1) else picker()
            }
        }.also { h.postDelayed(it, 5000) }
    }
    /** None of the saved passwords fit: pick one again or type another. */
    private fun picker() {
        if (isFinishing) return
        val items = logins.mapIndexed { i, l -> l.first.ifBlank { "admin" } + " \u00B7 " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D4") + " ${i + 1}" } + T.t("\u05D0\u05D7\u05E8\u05EA\u2026")
        android.app.AlertDialog.Builder(this)
            .setTitle("\uD83D\uDD11 " + (if (logins.isEmpty()) T.t("\u05E1\u05D9\u05E1\u05DE\u05D4 \u05DC\u05DB\u05E0\u05D9\u05E1\u05D4") else "${logins.size} " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05DC\u05D0 \u05D4\u05EA\u05D0\u05D9\u05DE\u05D5 \u2013 \u05D1\u05D7\u05E8 \u05D0\u05D5 \u05D4\u05E7\u05DC\u05D3")))
            .setItems(items.toTypedArray()) { _, w ->
                if (w < logins.size) submit(logins[w].first.ifBlank { "admin" }, logins[w].second)
                else {
                    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dp(this@AdminWebActivity, 16f), 0, Ui.dp(this@AdminWebActivity, 16f), 0) }
                    val u = android.widget.EditText(this).apply { hint = "admin"; setText(logins.firstOrNull()?.first ?: "admin") }
                    val p = android.widget.EditText(this).apply { hint = T.t("\u05E1\u05D9\u05E1\u05DE\u05D4"); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
                    box.addView(u); box.addView(p)
                    android.app.AlertDialog.Builder(this).setTitle("\uD83D\uDD11 " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D4 \u05D0\u05D7\u05E8\u05EA")).setView(box)
                        .setPositiveButton(T.t("\u05DB\u05E0\u05D9\u05E1\u05D4")) { _, _ -> if (p.text.isNotEmpty()) submit(u.text.toString().ifBlank { "admin" }, p.text.toString()) }
                        .setNegativeButton(T.t("\u05D1\u05D9\u05D8\u05D5\u05DC"), null).show()
                }
            }.setNegativeButton(T.t("\u05E1\u05D2\u05D5\u05E8"), null).show()
    }

    private fun privHost(h: String) = Regex("^(10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.|127\\.|169\\.254\\.)").containsMatchIn(h) || !h.contains('.')

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val url = intent.getStringExtra("url") ?: run { finish(); return }
        val user = intent.getStringExtra("user") ?: ""
        val pass = intent.getStringExtra("pass") ?: ""
        fill = try { assets.open("admin-fill.js").bufferedReader().readText().lines().filter { !it.startsWith("//") }.joinToString("\n").trim() } catch (e: Exception) { "" }
        try { val a = org.json.JSONArray(intent.getStringExtra("logins") ?: "[]"); for (i in 0 until a.length()) { val o = a.getJSONObject(i); if (o.optString("p").isNotEmpty()) logins.add(o.optString("u") to o.optString("p")) } } catch (e: Exception) { Err.log(e) }
        if (logins.isEmpty() && pass.isNotEmpty()) logins.add(user to pass)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.CANVAS) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(Ui.dp(this@AdminWebActivity, 8f), Ui.dp(this@AdminWebActivity, 6f), Ui.dp(this@AdminWebActivity, 8f), Ui.dp(this@AdminWebActivity, 6f)) }
        val title = TextView(this).apply { text = "\uD83C\uDF10 " + (intent.getStringExtra("title") ?: url); setTextColor(Theme.TEXT_PRIMARY); textSize = 15f; maxLines = 1 }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }.also { bar.addView(it) }
        if (logins.isNotEmpty()) btn("\uD83D\uDCCB " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D4")) {
            val l = logins[idx.coerceIn(0, logins.size - 1)]
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("pw", l.second))
            Toast.makeText(this, T.t("\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05D4\u05D5\u05E2\u05EA\u05E7\u05D4") + " \u00B7 " + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9") + ": ${l.first}", Toast.LENGTH_SHORT).show()
        }
        btn("\uD83D\uDD11") { picker() }.setOnLongClickListener {
            // \uD83E\uDDEA long press on \uD83D\uDD11: the page's structure to the clipboard (to send to support when the login is not filled)
            web.evaluateJavascript(DEBUG) { r ->
                val t = try { org.json.JSONArray("[" + r + "]").getString(0) } catch (e: Exception) { r }
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("debug", "OnIT admin-debug " + (try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }) + " logins=" + logins.size + " started=" + started + " idx=" + idx + "\n" + t))
                Toast.makeText(this, "\uD83E\uDDEA " + T.t("\u05E4\u05E8\u05D8\u05D9 \u05D4\u05D3\u05E3 \u05D4\u05D5\u05E2\u05EA\u05E7\u05D5 \u2013 \u05D4\u05D3\u05D1\u05E7 \u05D0\u05D5\u05EA\u05DD \u05D1\u05E9\u05D9\u05D7\u05D4 \u05E2\u05DD \u05D4\u05EA\u05DE\u05D9\u05DB\u05D4"), Toast.LENGTH_LONG).show()
            }
            true
        }
        btn("\uD83D\uDD04") { started = false; idx = -1; authTries = 0; check?.let { h.removeCallbacks(it) }; web.reload() }
        btn("\uD83C\uDF0D") { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web.url ?: url))) } catch (e: Exception) { Err.log(e) } }
        root.addView(bar)
        web = WebView(this)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; useWideViewPort = true; loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false }
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, u: String?) {
                title.text = "\uD83C\uDF10 " + (v.title?.ifBlank { null } ?: u ?: url)
                if (fill.isEmpty()) return
                // the login form may be drawn by the page's script after loading: look for it for ~10 s
                val gen = ++pageGen
                fun look(n: Int) {
                    if (isFinishing || gen != pageGen) return
                    v.evaluateJavascript(HAS_PW) { r ->
                        if (gen != pageGen) return@evaluateJavascript
                        if (r != "true") {   // no login form (yet)
                            if (n < 14) v.postDelayed({ look(n + 1) }, 700)
                            else v.evaluateJavascript(XFRAME) { f -> val src = f.trim('"'); if (src.startsWith("http") && src != v.url) v.loadUrl(src) }   // the form is in a frame of another origin: open it alone
                            return@evaluateJavascript
                        }
                        if (!started) { started = true; if (logins.isNotEmpty()) attempt(0) else picker() }
                        else if (idx >= logins.size - 1 && check == null) picker()
                    }
                }
                v.postDelayed({ look(0) }, 600)
            }
            override fun onReceivedHttpAuthRequest(v: WebView, hh: HttpAuthHandler, host: String?, realm: String?) {
                val l = logins.getOrNull(authTries++)   // HTTP basic auth: each login once, in order
                if (l != null) hh.proceed(l.first.ifBlank { "admin" }, l.second) else hh.cancel()
            }
            override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) {
                // a router's own certificate on the local network: accepted; anything else: refused
                val host = try { Uri.parse(e.url).host ?: "" } catch (x: Exception) { "" }
                if (privHost(host)) h.proceed() else h.cancel()
            }
        }
        if (logins.isNotEmpty()) Toast.makeText(this, "\uD83C\uDF10 " + T.t("\u05E0\u05DB\u05E0\u05E1 \u05DB-") + logins[0].first + (if (logins.size > 1) " \u00B7 ${logins.size} " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D0\u05D5\u05EA \u05DC\u05E0\u05D9\u05E1\u05D9\u05D5\u05DF") else ""), Toast.LENGTH_SHORT).show()
        web.loadUrl(url)
    }

    @Deprecated("back")
    override fun onBackPressed() { if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed() }

    override fun onDestroy() { check?.let { h.removeCallbacks(it) }; if (::web.isInitialized) { web.stopLoading(); web.destroy() }; super.onDestroy() }
}
