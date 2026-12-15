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
        fun intent(c: Context, url: String, user: String, pass: String, title: String): Intent =
            Intent(c, AdminWebActivity::class.java).putExtra("url", url).putExtra("user", user).putExtra("pass", pass).putExtra("title", title)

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
    private var submitted = false
    private var authTries = 0

    private fun privHost(h: String) = Regex("^(10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.|127\\.|169\\.254\\.)").containsMatchIn(h) || !h.contains('.')

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val url = intent.getStringExtra("url") ?: run { finish(); return }
        val user = intent.getStringExtra("user") ?: ""
        val pass = intent.getStringExtra("pass") ?: ""
        val fill = try { assets.open("admin-fill.js").bufferedReader().readText().lines().filter { !it.startsWith("//") }.joinToString("\n").trim() } catch (e: Exception) { "" }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.CANVAS) }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(Ui.dp(this@AdminWebActivity, 8f), Ui.dp(this@AdminWebActivity, 6f), Ui.dp(this@AdminWebActivity, 8f), Ui.dp(this@AdminWebActivity, 6f)) }
        val title = TextView(this).apply { text = "\uD83C\uDF10 " + (intent.getStringExtra("title") ?: url); setTextColor(Theme.TEXT_PRIMARY); textSize = 15f; maxLines = 1 }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } }.also { bar.addView(it) }
        if (pass.isNotEmpty()) btn("\uD83D\uDCCB " + T.t("\u05E1\u05D9\u05E1\u05DE\u05D4")) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("pw", pass))
            Toast.makeText(this, T.t("\u05D4\u05E1\u05D9\u05E1\u05DE\u05D4 \u05D4\u05D5\u05E2\u05EA\u05E7\u05D4") + " \u00B7 " + T.t("\u05DE\u05E9\u05EA\u05DE\u05E9") + ": $user", Toast.LENGTH_SHORT).show()
        }
        btn("\uD83D\uDD04") { submitted = false; authTries = 0; web.reload() }
        btn("\uD83C\uDF0D") { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web.url ?: url))) } catch (e: Exception) { } }
        root.addView(bar)
        web = WebView(this)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; useWideViewPort = true; loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false }
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, u: String?) {
                title.text = "\uD83C\uDF10 " + (v.title?.ifBlank { null } ?: u ?: url)
                if (pass.isEmpty() || fill.isEmpty()) return
                val js = fill + "(" + org.json.JSONObject.quote(user) + "," + org.json.JSONObject.quote(pass) + "," + (if (submitted) "false" else "true") + ")"
                v.postDelayed({ v.evaluateJavascript(js, null) }, 600)
                submitted = true   // a page after the login (a wrong password, a timeout) is filled again but not submitted again
            }
            override fun onReceivedHttpAuthRequest(v: WebView, h: HttpAuthHandler, host: String?, realm: String?) {
                if (pass.isNotEmpty() && authTries++ < 1) h.proceed(user, pass) else h.cancel()
            }
            override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) {
                // a router's own certificate on the local network: accepted; anything else: refused
                val host = try { Uri.parse(e.url).host ?: "" } catch (x: Exception) { "" }
                if (privHost(host)) h.proceed() else h.cancel()
            }
        }
        if (pass.isNotEmpty()) Toast.makeText(this, "\uD83C\uDF10 " + T.t("\u05E0\u05DB\u05E0\u05E1 \u05DB-") + user, Toast.LENGTH_SHORT).show()
        web.loadUrl(url)
    }

    @Deprecated("back")
    override fun onBackPressed() { if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed() }

    override fun onDestroy() { if (::web.isInitialized) { web.stopLoading(); web.destroy() }; super.onDestroy() }
}
