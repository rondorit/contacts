package com.clientcaller.app

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * \uD83D\uDCE6 Setup from a package: one link (setup.html?c=CODE -> onit://setup?c=CODE), the code from the clipboard, or typed.
 * Google sign-in -> the server does the setup (a new organisation / joins the team, role and modules) -> the phone's settings
 * from the package -> every permission from one screen (one button walks through them) -> home.
 */
class PkgSetupActivity : Activity(), Cloud.SignedIn {
    private var code = ""
    private var info: JSONObject? = null
    private var stage = 0          // 0 the package, 1 installing, 2 permissions
    private var permStep = -1      // the walk through the special permissions
    private lateinit var box: LinearLayout
    private val REQ_PERMS = 7401
    private val REQ_ROLE = 7402

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val sv = ScrollView(this); sv.setBackgroundColor(Ui.BG)
        box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        val p = Ui.dp(this, 20f); box.setPadding(p, p, p, p)
        sv.addView(box); setContentView(sv)
        code = codeOf(intent)
        if (code.isEmpty()) code = clip(this)
        draw()
        if (code.isNotEmpty()) load()
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); val c = codeOf(i); if (c.isNotEmpty()) { code = c; stage = 0; info = null; draw(); load() } }

    private var waitScreen = false   // a settings screen was opened: back here = its turn is over
    override fun onResume() { super.onResume(); if (waitScreen) { waitScreen = false; nextPerm() } else if (stage == 2 && permStep < 0) draw() }
    private fun screen(i: Intent): Boolean = try { waitScreen = true; startActivity(i); true } catch (e: Exception) { waitScreen = false; false }

    private fun t(s: String) = T.t(s)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun title(s: String) = box.addView(Ui.text(this, s, 24f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
    private fun line(s: String, size: Float = 15f, color: Int = Ui.MUTED) = box.addView(Ui.text(this, s, size, color, false).apply { setPadding(0, Ui.dp(this@PkgSetupActivity, 6f), 0, 0) })
    private fun button(s: String, primary: Boolean = true, l: () -> Unit) = box.addView(
        (if (primary) Theme.primaryButton(this, s) else Theme.secondaryButton(this, s)).apply { setOnClickListener { l() } },
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(this@PkgSetupActivity, 12f) })

    private fun draw() {
        box.removeAllViews()
        box.addView(Ui.text(this, "\uD83D\uDCE6", 56f, Ui.TEXT, false).apply { gravity = Gravity.CENTER })
        title(t("\u05D4\u05EA\u05E7\u05E0\u05EA On IT"))
        if (stage == 2) { drawPerms(); return }
        if (code.isEmpty()) {
            line(t("\u05DE\u05E7\u05DC\u05D9\u05D3\u05D9\u05DD \u05D0\u05EA \u05E7\u05D5\u05D3 \u05D4\u05D4\u05EA\u05E7\u05E0\u05D4 (8 \u05EA\u05D5\u05D5\u05D9\u05DD) \u05DE\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05E9\u05E7\u05D9\u05D1\u05DC\u05EA:"))
            val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS; hint = "XXXX-XXXX"; gravity = Gravity.CENTER; textSize = 22f; setTextColor(Ui.TEXT) }
            box.addView(e)
            button(t("\u05D4\u05DE\u05E9\u05DA")) { val c = e.text.toString().uppercase().replace(Regex("[^A-Z0-9]"), ""); if (c.length == 8) { code = c; load() } else toast(t("\u05E7\u05D5\u05D3 \u05E9\u05DC 8 \u05EA\u05D5\u05D5\u05D9\u05DD")) }
            return
        }
        box.addView(Ui.text(this, code.take(4) + "-" + code.drop(4), 26f, Theme.MINT, true).apply { gravity = Gravity.CENTER; textDirection = android.view.View.TEXT_DIRECTION_LTR })
        val i = info
        if (i == null) { line(if (stage == 1) t("\u23F3 \u05DE\u05EA\u05E7\u05D9\u05DF\u2026") else t("\u23F3 \u05D1\u05D5\u05D3\u05E7 \u05D0\u05EA \u05D4\u05D7\u05D1\u05D9\u05DC\u05D4\u2026")); return }
        val kind = i.optString("kind").let { if (it == "re") "tech" else it }   // \uD83D\uDD01 a reinstall looks like joining the team
        val again = i.optString("kind") == "re"
        val what = when (kind) {
            "site" -> "\uD83D\uDEF0\uFE0F " + t("\u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8") + i.optString("client").let { if (it.isNotEmpty()) " \u2013 $it" else "" }
            "tech" -> if (again) "\uD83D\uDD01 " + t("\u05D4\u05EA\u05E7\u05E0\u05D4 \u05DE\u05D7\u05D3\u05E9 \u2013") + " " + i.optString("orgName") else "\uD83D\uDC77 " + t("\u05D4\u05E6\u05D8\u05E8\u05E4\u05D5\u05EA \u05DC") + i.optString("orgName", t("\u05E6\u05D5\u05D5\u05EA")) + (if (i.optString("role") == "admin") " " + t("\u05DB\u05DE\u05E0\u05D4\u05DC") else "")
            "biz" -> "\uD83C\uDFE2 " + i.optString("name")
            else -> "\uD83D\uDC64 " + i.optString("name")
        }
        box.addView(Ui.text(this, what, 19f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        if (i.optBoolean("used") || i.optBoolean("expired")) { line("\u274C " + t(if (i.optBoolean("used")) "\u05DB\u05D1\u05E8 \u05D4\u05E9\u05EA\u05DE\u05E9\u05D5 \u05D1\u05E7\u05D5\u05D3 \u05D4\u05D6\u05D4" else "\u05D4\u05E7\u05D5\u05D3 \u05E4\u05D2 \u05EA\u05D5\u05E7\u05E3") + " \u2013 " + t("\u05DE\u05D1\u05E7\u05E9\u05D9\u05DD \u05D7\u05D1\u05D9\u05DC\u05D4 \u05D7\u05D3\u05E9\u05D4"), 16f, Theme.MINT); return }
        if (kind == "site") { line(t("\u05D6\u05D5 \u05D7\u05D1\u05D9\u05DC\u05D4 \u05E9\u05DC \u05DE\u05D7\u05E9\u05D1 \u05E1\u05D5\u05DB\u05DF \u05E0\u05D9\u05D8\u05D5\u05E8 \u2013 \u05E4\u05D5\u05EA\u05D7\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D1\u05DE\u05D7\u05E9\u05D1 Windows \u05E9\u05D1\u05E8\u05E9\u05EA \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7."), 16f); button(t("\u05E1\u05D2\u05D5\u05E8"), false) { finish() }; return }
        line(if (kind == "tech") t("\u05E0\u05DB\u05E0\u05E1\u05D9\u05DD \u05E2\u05DD Google \u2013 \u05D4\u05D4\u05E6\u05D8\u05E8\u05E4\u05D5\u05EA \u05DC\u05E6\u05D5\u05D5\u05EA, \u05D4\u05EA\u05E4\u05E7\u05D9\u05D3 \u05D5\u05D4\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05DE\u05D5\u05D2\u05D3\u05E8\u05D9\u05DD \u05DC\u05D1\u05D3. \u05D0\u05D7\u05E8 \u05DB\u05DA \u05DE\u05E1\u05DA \u05D0\u05D7\u05D3 \u05DE\u05D0\u05E9\u05E8 \u05D0\u05EA \u05DB\u05DC \u05D4\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF.")
             else t("\u05E0\u05DB\u05E0\u05E1\u05D9\u05DD \u05E2\u05DD Google \u2013 \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF \u05E0\u05E4\u05EA\u05D7 \u05E2\u05DD \u05DB\u05DC \u05D4\u05D4\u05D2\u05D3\u05E8\u05D5\u05EA, \u05D5\u05D0\u05EA\u05D4 \u05DE\u05E0\u05D4\u05DC-\u05D4\u05E2\u05DC. \u05D0\u05D7\u05E8 \u05DB\u05DA \u05DE\u05E1\u05DA \u05D0\u05D7\u05D3 \u05DE\u05D0\u05E9\u05E8 \u05D0\u05EA \u05DB\u05DC \u05D4\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF."), 16f)
        i.optString("email").let { if (it.isNotEmpty()) line(t("\u05D7\u05E9\u05D1\u05D5\u05DF:") + " " + it) }
        if (stage == 0) button("\uD83D\uDD11 " + t("\u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google \u05D5\u05D4\u05EA\u05E7\u05E0\u05D4")) { go() }
    }

    private fun load() {
        info = null; draw()
        call("setupInfo", JSONObject().put("code", code), false) { r, err ->
            if (err != null) { toast("\uD83D\uDCE6 " + err); code = ""; draw() } else { info = r; draw() }
        }
    }

    private fun go() {
        val u = Cloud.user()
        if (u != null && Cloud.needsVerify()) { Cloud.verifyDialog(this, false); return }   // e-mail + password: the address is verified first
        if (u == null || u.email.isNullOrEmpty()) { Cloud.chooseSignIn(this); return }
        stage = 1; draw()
        call("setupRedeem", JSONObject().put("code", code), true) { r, err ->
            if (err != null) { stage = 0; draw(); toast("\uD83D\uDCE6 " + err); return@call }
            val st = r?.optJSONObject("settings")
            if (st != null) CallLogger.prefs(this).edit().putBoolean(Data.KEY_CONTACTS_AS_CLIENTS, st.optBoolean("contactsAsClients", true)).apply()
            Cloud.join { e2 ->
                runOnUiThread {
                    if (e2 != null && e2 != Cloud.NO_ORG) toast(e2)
                    Data.reset()
                    toast("\u2705 " + t("\u05DE\u05D7\u05D5\u05D1\u05E8 \u05DC") + (r?.optString("orgName") ?: ""))
                    stage = 2; permStep = -1; draw()
                }
            }
        }
    }

    /** An e-mail + password sign-in ended. */
    override fun onSignedIn(error: String?) {
        runOnUiThread { if (error != null) toast(error) else go() }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == Cloud.REQ_SIGN_IN) Cloud.onSignInResult(data) { err -> runOnUiThread { if (err != null) toast(err) else go() } }
        if (req == REQ_ROLE) nextPerm()
    }

    // ------------------------------------------------------------------ every permission from one screen
    private fun runtime(): Array<String> {
        val l = arrayListOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR, Manifest.permission.READ_CONTACTS, Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) l += Manifest.permission.POST_NOTIFICATIONS
        if (BuildConfig.PLAY) l -= Manifest.permission.READ_CALL_LOG   // not in the Google Play edition
        return l.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
    }
    private fun overlayOk() = Settings.canDrawOverlays(this)
    private fun batteryOk() = (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(packageName)
    private fun screeningOk(): Boolean {
        if (Build.VERSION.SDK_INT < 29) return true
        val rm = getSystemService(android.app.role.RoleManager::class.java) ?: return true
        return !rm.isRoleAvailable(android.app.role.RoleManager.ROLE_CALL_SCREENING) || rm.isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING)
    }
    private fun notifOk() = BuildConfig.PLAY || (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)

    private fun drawPerms() {
        line("\u2705 " + t("\u05D4\u05D4\u05EA\u05E7\u05E0\u05D4 \u05D1\u05E2\u05E0\u05DF \u05D4\u05D5\u05E9\u05DC\u05DE\u05D4. \u05E0\u05E9\u05D0\u05E8 \u05DC\u05D0\u05E9\u05E8 \u05D0\u05EA \u05D4\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA \u05D1\u05D8\u05DC\u05E4\u05D5\u05DF:"), 16f, Ui.TEXT)
        val rows = listOf(
            (runtime().isEmpty()) to t("\u05D8\u05DC\u05E4\u05D5\u05DF, \u05D0\u05E0\u05E9\u05D9 \u05E7\u05E9\u05E8, \u05D9\u05D5\u05DE\u05DF, \u05D4\u05EA\u05E8\u05D0\u05D5\u05EA, \u05DE\u05E6\u05DC\u05DE\u05D4, \u05DE\u05D9\u05E7\u05E8\u05D5\u05E4\u05D5\u05DF \u05D5\u05DE\u05D9\u05E7\u05D5\u05DD"),
            overlayOk() to t("\u05D4\u05E6\u05D2\u05D4 \u05DE\u05E2\u05DC \u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D5\u05EA (\u05D7\u05DC\u05D5\u05E0\u05D9\u05EA \u05DC\u05E7\u05D5\u05D7 \u05D1\u05E9\u05D9\u05D7\u05D4)"),
            screeningOk() to t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DE\u05EA\u05E7\u05E9\u05E8"),
            batteryOk() to t("\u05E1\u05D5\u05DC\u05DC\u05D4 \u05DC\u05DC\u05D0 \u05D4\u05D2\u05D1\u05DC\u05D4 (\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA \u05D1\u05D6\u05DE\u05DF)"),
            notifOk() to t("\u05D2\u05D9\u05E9\u05D4 \u05DC\u05D4\u05EA\u05E8\u05D0\u05D5\u05EA (\u05D6\u05D9\u05D4\u05D5\u05D9 \u05DC\u05E7\u05D5\u05D7\u05D5\u05EA \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4)"))
        rows.forEach { (ok, s) -> line((if (ok) "\u2705 " else "\u2B1C ") + s, 16f, if (ok) Theme.MINT else Ui.TEXT) }
        if (rows.all { it.first }) { line("\uD83C\uDF89 " + t("\u05D4\u05DB\u05DC \u05DE\u05D5\u05DB\u05DF!"), 18f, Theme.MINT); button("\uD83C\uDFE0 " + t("\u05DC\u05DE\u05E1\u05DA \u05D4\u05E8\u05D0\u05E9\u05D9")) { home() }; return }
        button("\u2705 " + t("\u05D0\u05E9\u05E8 \u05D0\u05EA \u05DB\u05DC \u05D4\u05D4\u05E8\u05E9\u05D0\u05D5\u05EA")) { permStep = 0; nextPerm() }
        button(t("\u05D0\u05D7\u05E8 \u05DB\u05DA"), false) { home() }
    }

    /** One after the other: the runtime ones together, then each special screen; back here after each. */
    private fun nextPerm() {
        when (permStep) {
            0 -> { permStep = 1; val r = runtime(); if (r.isNotEmpty()) { requestPermissions(r, REQ_PERMS); return }; nextPerm() }
            1 -> { permStep = 2; if (!overlayOk() && screen(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))) return; nextPerm() }
            2 -> { permStep = 3
                if (!screeningOk() && Build.VERSION.SDK_INT >= 29) { val rm = getSystemService(android.app.role.RoleManager::class.java)
                    try { startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING), REQ_ROLE); return } catch (e: Exception) { Err.log(e) } }
                nextPerm() }
            3 -> { permStep = 4; if (!batteryOk() && screen(NotifCheck.batteryIntent(this))) return; nextPerm() }
            4 -> { permStep = 5; if (!notifOk() && screen(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))) { toast(t("\u05DC\u05D1\u05D7\u05D5\u05E8 \u05D0\u05EA On IT \u05D5\u05DC\u05D4\u05E4\u05E2\u05D9\u05DC")); return }; nextPerm() }
            else -> { permStep = -1; draw() }
        }
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<String>, r: IntArray) {
        super.onRequestPermissionsResult(rc, p, r)
        if (rc == REQ_PERMS) {
            if (!BuildConfig.PLAY && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED && Build.VERSION.SDK_INT >= 29
                && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                // background location is asked on its own (Android shows "allow all the time" in settings)
                requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), REQ_PERMS + 10); return
            }
            nextPerm()
        }
        if (rc == REQ_PERMS + 10) nextPerm()
    }

    private fun home() { startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish() }

    /** A Firebase callable over HTTPS (no extra library): { data } -> { result } / { error }. */
    private fun call(fn: String, data: JSONObject, auth: Boolean, done: (JSONObject?, String?) -> Unit) {
        val exec = { token: String? ->
            Thread {
                var res: JSONObject? = null; var err: String? = null
                try {
                    val c = java.net.URL("https://europe-west1-bekis-e82cd.cloudfunctions.net/$fn").openConnection() as java.net.HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 120000
                    c.setRequestProperty("Content-Type", "application/json")
                    if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
                    c.outputStream.use { it.write(JSONObject().put("data", data).toString().toByteArray()) }
                    val ok = c.responseCode in 200..299
                    val body = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
                    val j = if (body.isEmpty()) JSONObject() else JSONObject(body)
                    if (j.has("error")) err = errText(j.getJSONObject("error")) else res = j.optJSONObject("result") ?: JSONObject()
                } catch (e: Exception) { err = t("\u05D0\u05D9\u05DF \u05D7\u05D9\u05D1\u05D5\u05E8 \u05DC\u05E9\u05E8\u05EA") + ": " + (e.message ?: "") }
                runOnUiThread { done(res, err) }
            }.start()
        }
        if (!auth) { exec(null); return }
        val u = Cloud.user() ?: run { done(null, t("\u05E6\u05E8\u05D9\u05DA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05E2\u05DD Google")); return }
        u.getIdToken(false).addOnSuccessListener { exec(it.token) }.addOnFailureListener { done(null, it.message) }
    }

    private fun errText(e: JSONObject): String {
        val st = e.optString("status"); val m = e.optString("message")
        return when {
            m.startsWith("email:") -> t("\u05D4\u05E7\u05D5\u05D3 \u05DE\u05D9\u05D5\u05E2\u05D3 \u05DC\u05D7\u05E9\u05D1\u05D5\u05DF") + " " + m.removePrefix("email:") + " \u2013 " + t("\u05E0\u05DB\u05E0\u05E1\u05D9\u05DD \u05E2\u05DD \u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D4\u05D6\u05D4")
            m == "member" -> t("\u05DB\u05D1\u05E8 \u05D7\u05D1\u05E8 \u05D1\u05D0\u05E8\u05D2\u05D5\u05DF \u05D4\u05D6\u05D4")
            st == "ALREADY_EXISTS" -> t("\u05DB\u05D1\u05E8 \u05D4\u05E9\u05EA\u05DE\u05E9\u05D5 \u05D1\u05E7\u05D5\u05D3 \u05D4\u05D6\u05D4")
            st == "DEADLINE_EXCEEDED" -> t("\u05D4\u05E7\u05D5\u05D3 \u05E4\u05D2 \u05EA\u05D5\u05E7\u05E3")
            st == "NOT_FOUND" -> t("\u05D4\u05E7\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05DE\u05E6\u05D0")
            else -> t("\u05D4\u05D4\u05EA\u05E7\u05E0\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4") + ": " + (m.ifEmpty { st })
        }
    }

    companion object {
        fun codeOf(i: Intent?): String {
            val d = i?.data ?: return (i?.getStringExtra("code") ?: "").uppercase().replace(Regex("[^A-Z0-9]"), "").take(8)
            return (d.getQueryParameter("c") ?: d.getQueryParameter("setup") ?: "").uppercase().replace(Regex("[^A-Z0-9]"), "").take(8)
        }
        /** The setup page copied "ONIT-SETUP:CODE": read it once (and clear it). */
        fun clip(c: Context): String = try {
            val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val s = cm.primaryClip?.getItemAt(0)?.coerceToText(c)?.toString() ?: ""
            val m = Regex("ONIT-SETUP:([A-Z0-9]{8})").find(s.uppercase())
            if (m != null) { if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip(); m.groupValues[1] } else ""
        } catch (e: Exception) { "" }
    }
}
