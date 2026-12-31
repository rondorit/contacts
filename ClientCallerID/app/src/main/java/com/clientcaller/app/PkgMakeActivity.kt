package com.clientcaller.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.firestore.ListenerRegistration
import org.json.JSONArray
import org.json.JSONObject

/**
 * \uD83D\uDCE6 Setup packages from the phone: choose what to install (a monitoring site at a client / a new technician; the platform
 * also a business / a private customer), get one link + code to send. The list below: what waits and what was installed.
 * The server keeps them (setupMake -> setupCodes/{CODE}); the link setup.html?c=CODE does the rest on the other device.
 */
class PkgMakeActivity : Activity() {
    private lateinit var box: LinearLayout
    private var kind = "site"
    private var made: JSONObject? = null
    private val codes = LinkedHashMap<String, Map<String, Any?>>()
    private val regs = ArrayList<ListenerRegistration>()
    private val f = HashMap<String, android.view.View>()

    private fun t(s: String) = T.t(s)
    private fun dp(v: Int) = Ui.dp(this, v.toFloat())
    private val platform get() = Cloud.isOwner() && "beki" == Cloud.org()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.applyWindow(this)
        if (!Modules.on(this, Modules.MONITOR)) kind = "tech"   // \uD83E\uDDFE no monitoring in the plan: no monitoring-site package
        val sv = ScrollView(this); sv.setBackgroundColor(Ui.BG)
        box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(16), dp(16), dp(32))
        sv.addView(box); setContentView(sv)
        val me = Cloud.user()?.uid ?: ""
        val put = { s: com.google.firebase.firestore.QuerySnapshot? ->
            s?.documents?.forEach { codes[it.id] = it.data ?: emptyMap() }
            s?.documentChanges?.forEach { if (it.type == com.google.firebase.firestore.DocumentChange.Type.REMOVED) codes.remove(it.document.id) }
            draw()
        }
        if (me.isNotEmpty()) regs += Cloud.db().collection("setupCodes").whereEqualTo("by", me).addSnapshotListener { s, _ -> put(s) }
        if (Cloud.org().isNotEmpty()) regs += Cloud.db().collection("setupCodes").whereEqualTo("org", Cloud.org()).addSnapshotListener { s, _ -> put(s) }
        draw()
    }

    override fun onDestroy() { regs.forEach { it.remove() }; super.onDestroy() }

    private fun text(s: String, size: Float, color: Int = Ui.TEXT, bold: Boolean = false) = Ui.text(this, s, size, color, bold)
    private fun lp(top: Int = 8) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
    private fun field(key: String, hint: String, type: Int = InputType.TYPE_CLASS_TEXT): EditText {
        val old = (f[key] as? EditText)?.text?.toString() ?: ""
        val e = EditText(this).apply { this.hint = hint; inputType = type; setText(old); setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED) }
        f[key] = e; box.addView(e, lp()); return e
    }
    private fun check(key: String, label: String, def: Boolean): CheckBox {
        val old = (f[key] as? CheckBox)?.isChecked ?: def
        val c = CheckBox(this).apply { text = label; isChecked = old; setTextColor(Ui.TEXT); textSize = 15f }
        f[key] = c; box.addView(c, lp(2)); return c
    }
    private fun v(key: String) = (f[key] as? EditText)?.text?.toString()?.trim() ?: ""
    private fun on(key: String) = (f[key] as? CheckBox)?.isChecked ?: false

    private val KINDS get() = (if (Modules.on(this, Modules.MONITOR)) listOf("site" to "\uD83D\uDEF0\uFE0F " + t("\u05D0\u05EA\u05E8 \u05E0\u05D9\u05D8\u05D5\u05E8 \u05D0\u05E6\u05DC \u05DC\u05E7\u05D5\u05D7")) else emptyList()) + listOf("tech" to "\uD83D\uDC77 " + t("\u05D8\u05DB\u05E0\u05D0\u05D9 / \u05DE\u05E0\u05D4\u05DC \u05D7\u05D3\u05E9")) +
        (if (platform) listOf("biz" to "\uD83C\uDFE2 " + t("\u05E2\u05E1\u05E7 \u05E9\u05E7\u05D5\u05E0\u05D4 On IT"), "solo" to "\uD83D\uDC64 " + t("\u05D0\u05D3\u05DD \u05E4\u05E8\u05D8\u05D9")) else emptyList())

    private fun draw() {
        box.removeAllViews()
        box.addView(text("\uD83D\uDCE6 " + t("\u05D7\u05D1\u05D9\u05DC\u05EA \u05D4\u05EA\u05E7\u05E0\u05D4"), 24f, bold = true))
        box.addView(text(t("\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D0\u05D7\u05D3 \u05E9\u05DE\u05EA\u05E7\u05D9\u05DF \u05D4\u05DB\u05DC: \u05DE\u05D9 \u05E9\u05E4\u05D5\u05EA\u05D7 \u05D0\u05D5\u05EA\u05D5 \u05DE\u05E7\u05D1\u05DC \u05D0\u05EA \u05D4\u05D4\u05EA\u05E7\u05E0\u05D4 \u05D4\u05DE\u05EA\u05D0\u05D9\u05DE\u05D4 \u05DC\u05DE\u05DB\u05E9\u05D9\u05E8, \u05D5\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05D2\u05D3\u05D9\u05E8\u05D4 \u05D0\u05EA \u05E2\u05E6\u05DE\u05D4 \u05DC\u05D1\u05D3."), 14f, Ui.MUTED), lp())
        KINDS.forEach { (k, label) ->
            val bt = if (k == kind) Theme.primaryButton(this, "\u2713 $label") else Theme.secondaryButton(this, label)
            bt.setOnClickListener { kind = k; made = null; draw() }
            box.addView(bt, lp(6))
        }
        when (kind) {
            "site" -> {
                val names = try { Data.get(this).let { s -> (0 until s.ownRows()).map { s.name(it) }.distinct() } } catch (e: Exception) { emptyList<String>() }
                val old = v("client")
                val a = AutoCompleteTextView(this).apply { hint = t("\u05DC\u05E7\u05D5\u05D7 / \u05D0\u05EA\u05E8 (\u05DE\u05DB\u05E8\u05D8\u05D9\u05E1 \u05D4\u05DC\u05E7\u05D5\u05D7)"); setText(old); threshold = 1; setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED)
                    setAdapter(ArrayAdapter(this@PkgMakeActivity, android.R.layout.simple_dropdown_item_1line, names)) }
                f["client"] = a; box.addView(a, lp())
                check("scan", "\uD83D\uDD0D " + t("\u05DC\u05E1\u05E8\u05D5\u05E7 \u05D0\u05EA \u05D4\u05E8\u05E9\u05EA \u05D5\u05DC\u05D4\u05D5\u05E1\u05D9\u05E3 \u05DC\u05E0\u05D9\u05D8\u05D5\u05E8 \u05D0\u05EA \u05DE\u05D4 \u05E9\u05E2\u05D5\u05E0\u05D4"), true)
                check("p80", "\uD83D\uDD0C " + t("\u05D1\u05D3\u05D9\u05E7\u05D4 \u05D1\u05E4\u05D5\u05E8\u05D8 80 \u05DB\u05E9\u05D0\u05D9\u05DF ping"), true)
                check("notify", "\uD83D\uDCF2 " + t("\u05DC\u05D4\u05D5\u05D3\u05D9\u05E2 \u05D2\u05DD \u05DC\u05DC\u05E7\u05D5\u05D7 \u05E2\u05DC \u05E0\u05D9\u05EA\u05D5\u05E7\u05D9\u05DD"), false)
                check("auto", "\uD83D\uDE80 " + t("\u05DC\u05D4\u05E4\u05E2\u05D9\u05DC \u05E2\u05DD Windows \u05D5\u05DC\u05D4\u05E9\u05D0\u05D9\u05E8 \u05D1\u05E8\u05E7\u05E2"), true)
            }
            "tech" -> {
                field("name", t("\u05E9\u05DD \u05D0\u05D9\u05E9 \u05D4\u05E6\u05D5\u05D5\u05EA"))
                field("mail", t("Gmail \u05E9\u05DC\u05D5 (\u05D7\u05D5\u05D1\u05D4 \u05DC\u05DE\u05E0\u05D4\u05DC \u2013 \u05E8\u05E7 \u05D4\u05D5\u05D0 \u05D9\u05D5\u05DB\u05DC \u05DC\u05D4\u05E9\u05EA\u05DE\u05E9 \u05D1\u05E7\u05D5\u05D3)"), InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_CLASS_TEXT)
                if (Cloud.isOwner()) check("admin", "\u2B50 " + t("\u05DE\u05E0\u05D4\u05DC"), false)
                check("contacts", "\uD83D\uDCC7 " + t("\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DB\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), true)
            }
            else -> {
                field("name", if (kind == "biz") t("\u05E9\u05DD \u05D4\u05E2\u05E1\u05E7") else t("\u05E9\u05DD"))
                field("mail", t("Gmail \u05E9\u05DC \u05D4\u05DC\u05E7\u05D5\u05D7 (\u05D7\u05D5\u05D1\u05D4 \u2013 \u05E8\u05E7 \u05D4\u05D5\u05D0 \u05D9\u05D5\u05DB\u05DC \u05DC\u05D4\u05E9\u05EA\u05DE\u05E9 \u05D1\u05E7\u05D5\u05D3)"), InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or InputType.TYPE_CLASS_TEXT)
                if (kind == "biz") field("team", t("\u05D0\u05E0\u05E9\u05D9 \u05E6\u05D5\u05D5\u05EA \u2013 \u05E9\u05D5\u05E8\u05D4 \u05DC\u05DB\u05DC \u05D0\u05D7\u05D3: \u05E9\u05DD, Gmail"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
                check("contacts", "\uD83D\uDCC7 " + t("\u05D0\u05E0\u05E9\u05D9 \u05D4\u05E7\u05E9\u05E8 \u05E9\u05DC \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DB\u05DC\u05E7\u05D5\u05D7\u05D5\u05EA"), true)
                // \uD83E\uDDFE the plan: modules the whole organisation may use (its owner too) and its daily limits
                box.addView(text("\uD83E\uDDFE " + t("\u05D4\u05DE\u05E1\u05DC\u05D5\u05DC \u2013 \u05DE\u05D5\u05D3\u05D5\u05DC\u05D9\u05DD \u05DE\u05D5\u05E8\u05E9\u05D9\u05DD \u05D5\u05DE\u05D2\u05D1\u05DC\u05D5\u05EA"), 17f, bold = true), lp(16))
                box.addView(text(t("\u05DE\u05D4 \u05E4\u05EA\u05D5\u05D7 \u05DC\u05DB\u05DC \u05D4\u05D0\u05E8\u05D2\u05D5\u05DF, \u05DB\u05D5\u05DC\u05DC \u05D4\u05DE\u05E0\u05D4\u05DC \u05E9\u05DC\u05D5. \u05DE\u05E9\u05E0\u05D9\u05DD \u05D1\u05DB\u05DC \u05E8\u05D2\u05E2 \u05D1\u05E4\u05D0\u05E0\u05DC \u05D4\u05E4\u05DC\u05D8\u05E4\u05D5\u05E8\u05DE\u05D4 \u2190 \u05DE\u05E1\u05DC\u05D5\u05DC."), 13f, Ui.MUTED), lp(2))
                Modules.KEYS.forEach { k -> check("plan_" + k, Modules.name(k), k != Modules.MONITOR) }   // the monitoring: only when sold
                field("bot", "\uD83E\uDD16 " + t("\u05E4\u05E0\u05D9\u05D5\u05EA \u05DC\u05D1\u05D5\u05D8 \u05D1\u05D9\u05D5\u05DD (\u05E8\u05D9\u05E7 = 200)"), InputType.TYPE_CLASS_NUMBER)
                field("ai", "\u2728 " + t("\u05D1\u05E7\u05E9\u05D5\u05EA AI \u05D1\u05D9\u05D5\u05DD (\u05E8\u05D9\u05E7 = 200)"), InputType.TYPE_CLASS_NUMBER)
                // \uD83E\uDD16 the customer's own WhatsApp bot (optional): registered off now, turned on and joined to the new organisation at install
                box.addView(text("\uD83E\uDD16 " + t("\u05D1\u05D5\u05D8 \u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4 \u05DE\u05E9\u05DC\u05D5 (\u05DC\u05D0 \u05D7\u05D5\u05D1\u05D4)"), 17f, bold = true), lp(16))
                box.addView(text(t("\u05DE\u05D5\u05E1\u05D9\u05E4\u05D9\u05DD \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8 \u05D1-Meta (WhatsApp \u2190 API Setup \u2190 Add phone number) \u05D5\u05DE\u05D3\u05D1\u05D9\u05E7\u05D9\u05DD \u05D0\u05EA \u05D4-Phone number ID \u05E9\u05DC\u05D5. \u05D4\u05D1\u05D5\u05D8 \u05E0\u05D3\u05DC\u05E7 \u05D5\u05DE\u05EA\u05D7\u05D1\u05E8 \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF \u05DB\u05E9\u05D4\u05D7\u05D1\u05D9\u05DC\u05D4 \u05DE\u05D5\u05EA\u05E7\u05E0\u05EA."), 13f, Ui.MUTED), lp(4))
                field("botPid", t("Phone number ID \u05E9\u05DC \u05D4\u05DE\u05E1\u05E4\u05E8 \u05D4\u05D7\u05D3\u05E9"), InputType.TYPE_CLASS_NUMBER)
                field("botName", t("\u05E9\u05DD \u05D1\u05D1\u05E8\u05DB\u05D4 \u05E9\u05DC \u05D4\u05D1\u05D5\u05D8 (\u05E8\u05D9\u05E7 = \u05E9\u05DD \u05D4\u05E2\u05E1\u05E7)"))
                field("botTok", t("Access token (\u05E8\u05D9\u05E7 = \u05DB\u05DE\u05D5 \u05D1\u05D1\u05D5\u05D8 \u05E9\u05DC\u05D9)"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                field("botSec", t("App secret (\u05E8\u05D9\u05E7 = \u05DB\u05DE\u05D5 \u05D1\u05D1\u05D5\u05D8 \u05E9\u05DC\u05D9)"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
            }
        }
        val days = field("days", t("\u05EA\u05D5\u05E7\u05E3 \u05D1\u05D9\u05DE\u05D9\u05DD (\u05D1\u05E8\u05D9\u05E8\u05EA \u05DE\u05D7\u05D3\u05DC 14)"), InputType.TYPE_CLASS_NUMBER)
        if (days.text.isEmpty()) days.setText("14")
        val mk = Theme.primaryButton(this, "\uD83D\uDCE6 " + t("\u05E6\u05D5\u05E8 \u05D7\u05D1\u05D9\u05DC\u05D4")); mk.setOnClickListener { make(mk) }
        box.addView(mk, lp(12))
        made?.let { m ->
            val code = m.optString("code"); val link = m.optString("link")
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Theme.raisedBg(this@PkgMakeActivity); setPadding(dp(16), dp(14), dp(16), dp(14)) }
            card.addView(text("\u2705 " + t("\u05D4\u05D7\u05D1\u05D9\u05DC\u05D4 \u05DE\u05D5\u05DB\u05E0\u05D4"), 17f, Theme.MINT, true))
            card.addView(text(code.take(4) + "-" + code.drop(4), 28f, Ui.TEXT, true).apply { gravity = Gravity.CENTER; textDirection = android.view.View.TEXT_DIRECTION_LTR })
            card.addView(text(link, 13f, Ui.MUTED).apply { gravity = Gravity.CENTER; textDirection = android.view.View.TEXT_DIRECTION_LTR })
            val wa = Theme.primaryButton(this, "\uD83D\uDCAC " + t("\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")); wa.setOnClickListener { share(code, link, true) }
            val cp = Theme.secondaryButton(this, "\uD83D\uDCCB " + t("\u05D4\u05E2\u05EA\u05E7 \u05E7\u05D9\u05E9\u05D5\u05E8")); cp.setOnClickListener { copy(link) }
            val sh = Theme.secondaryButton(this, "\u2197\uFE0F " + t("\u05E9\u05D9\u05EA\u05D5\u05E3")); sh.setOnClickListener { share(code, link, false) }
            m.optJSONObject("bot")?.let { bt -> card.addView(text("\uD83E\uDD16 " + t("\u05D4\u05D1\u05D5\u05D8 \u05E0\u05E8\u05E9\u05DD \u05D5\u05DE\u05D7\u05DB\u05D4 \u2013 \u05D9\u05D9\u05D3\u05DC\u05E7 \u05DB\u05E9\u05D4\u05D7\u05D1\u05D9\u05DC\u05D4 \u05EA\u05D5\u05EA\u05E7\u05DF") + ": " + bt.optString("phone").ifEmpty { bt.optString("pid") }, 13f, Ui.MUTED), lp(6)) }
            card.addView(wa, lp()); card.addView(cp, lp(6)); card.addView(sh, lp(6))
            box.addView(card, lp(12))
        }
        if (codes.isNotEmpty()) {
            box.addView(text(t("\u05D7\u05D1\u05D9\u05DC\u05D5\u05EA \u05E9\u05E0\u05D5\u05E6\u05E8\u05D5"), 17f, bold = true), lp(20))
            codes.entries.sortedByDescending { (it.value["at"] as? Number)?.toLong() ?: 0L }.take(30).forEach { (id, c) ->
                val k = c["kind"] as? String ?: ""
                val icon = mapOf("site" to "\uD83D\uDEF0\uFE0F", "tech" to "\uD83D\uDC77", "biz" to "\uD83C\uDFE2", "solo" to "\uD83D\uDC64")[k] ?: "\uD83D\uDCE6"
                val used = (c["usedAt"] as? Number)?.toLong() ?: 0L; val exp = (c["exp"] as? Number)?.toLong() ?: 0L
                val st = if (used > 0) "\u2705 " + t("\u05D4\u05D5\u05EA\u05E7\u05DF") + " " + fmt(used) else if (exp < System.currentTimeMillis()) "\u231B " + t("\u05E4\u05D2 \u05EA\u05D5\u05E7\u05E3") else "\u23F3 " + t("\u05DE\u05DE\u05EA\u05D9\u05DF \u05E2\u05D3") + " " + fmt(exp)
                val name = (c["name"] as? String)?.ifEmpty { null } ?: (c["client"] as? String)?.ifEmpty { null } ?: ""
                val row = text("$icon  ${id.take(4)}-${id.drop(4)}  \u00B7  $name\n$st", 14f)
                row.setPadding(dp(12), dp(10), dp(12), dp(10)); row.background = Theme.fieldBg(this)
                row.setOnClickListener {
                    val link = "https://rondorit.github.io/contacts/setup.html?c=$id"
                    val acts = ArrayList<Pair<String, () -> Unit>>()
                    if (used == 0L) { acts += ("\uD83D\uDCAC " + t("\u05E9\u05DC\u05D7 \u05D1\u05D5\u05D5\u05D0\u05D8\u05E1\u05D0\u05E4")) to { share(id, link, true) }; acts += ("\uD83D\uDCCB " + t("\u05D4\u05E2\u05EA\u05E7 \u05E7\u05D9\u05E9\u05D5\u05E8")) to { copy(link) } }
                    acts += ("\uD83D\uDDD1\uFE0F " + t("\u05DE\u05D7\u05E7")) to { del(id) }
                    AlertDialog.Builder(this).setTitle("$icon $id").setItems(acts.map { it.first }.toTypedArray()) { _, w -> acts[w].second() }
                        .setNegativeButton(t("\u05E1\u05D2\u05D5\u05E8"), null).show()
                }
                box.addView(row, lp(6))
            }
        }
    }

    private fun fmt(t: Long) = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.ROOT).format(java.util.Date(t))

    private fun copy(s: String) {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("link", s))
        Toast.makeText(this, t("\u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D4\u05D5\u05E2\u05EA\u05E7"), Toast.LENGTH_SHORT).show()
    }
    private fun share(code: String, link: String, wa: Boolean) {
        val msg = t("\u05D4\u05EA\u05E7\u05E0\u05EA On IT \u2013 \u05E4\u05D5\u05EA\u05D7\u05D9\u05DD \u05D0\u05EA \u05D4\u05E7\u05D9\u05E9\u05D5\u05E8 \u05D1\u05DE\u05DB\u05E9\u05D9\u05E8 \u05E9\u05E2\u05DC\u05D9\u05D5 \u05DE\u05EA\u05E7\u05D9\u05E0\u05D9\u05DD, \u05D5\u05D4\u05DB\u05DC \u05DE\u05D5\u05D2\u05D3\u05E8 \u05DC\u05D1\u05D3:") + "\n" + link + "\n" + t("\u05E7\u05D5\u05D3:") + " " + code
        try {
            if (wa) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/?text=" + Uri.encode(msg))))
            else startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, msg), "\uD83D\uDCE6"))
        } catch (e: Exception) { copy(link) }
    }
    private fun del(id: String) { Cloud.db().collection("setupCodes").document(id).delete().addOnFailureListener { Toast.makeText(this, t("\u05E0\u05DB\u05E9\u05DC") + ": " + it.message, Toast.LENGTH_LONG).show() } }

    private fun make(b: android.widget.Button) {
        val d = JSONObject().put("kind", kind).put("org", Cloud.org()).put("days", v("days").toIntOrNull() ?: 14)
        val st = JSONObject()
        when (kind) {
            "site" -> {
                val cl = v("client"); d.put("client", cl).put("name", cl)
                try { val s = Data.get(this); val r = (0 until s.ownRows()).firstOrNull { s.name(it) == cl }; if (r != null) d.put("clientPhone", s.firstPhone(r)) } catch (e: Exception) { Err.log(e) }
                st.put("scan", on("scan")).put("addFound", on("scan")).put("check", if (on("p80")) "both" else "ping").put("notifyClient", on("notify")).put("autostart", on("auto")).put("background", on("auto"))
            }
            else -> {
                d.put("name", v("name")).put("email", v("mail"))
                if ((kind == "biz" || kind == "solo") && v("name").isEmpty()) { Toast.makeText(this, t("\u05E9\u05DD \u05D4\u05E2\u05E1\u05E7 / \u05D4\u05DC\u05E7\u05D5\u05D7"), Toast.LENGTH_LONG).show(); return }
                if (kind == "tech") d.put("role", if (on("admin")) "admin" else "tech")
                // a package that makes an owner / a manager is for one named Google account
                if ((kind == "biz" || kind == "solo" || d.optString("role") == "admin") && !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(v("mail"))) {
                    Toast.makeText(this, t("\u05D7\u05D5\u05D1\u05D4 \u05DC\u05DE\u05DC\u05D0 \u05D0\u05EA \u05D4-Gmail \u05E9\u05DC \u05DE\u05D9 \u05E9\u05DE\u05E7\u05D1\u05DC \u05D0\u05EA \u05D4\u05D7\u05D1\u05D9\u05DC\u05D4 \u2013 \u05E8\u05E7 \u05D4\u05D5\u05D0 \u05D9\u05D5\u05DB\u05DC \u05DC\u05D4\u05E9\u05EA\u05DE\u05E9 \u05D1\u05E7\u05D9\u05E9\u05D5\u05E8"), Toast.LENGTH_LONG).show(); return }
                if (kind == "biz") d.put("team", JSONArray(v("team").lines().filter { it.isNotBlank() }.map { l ->
                    val p = l.split(Regex("[,;\\t]")).map { it.trim() }; JSONObject().put("name", p.firstOrNull { !it.contains("@") } ?: "").put("email", p.firstOrNull { it.contains("@") } ?: "") }))
                st.put("contactsAsClients", on("contacts"))
                if (kind == "biz" || kind == "solo") {
                    val al = JSONObject(); Modules.KEYS.forEach { k -> if (k == Modules.MONITOR) { if (on("plan_" + k)) al.put(k, true) } else if (Modules.parent(k) != null) al.put(k, on("plan_" + k)) else if (!on("plan_" + k)) al.put(k, false) }
                    d.put("allowed", al)
                    v("bot").toIntOrNull()?.let { if (it > 0) st.put("botLimit", it) }
                    v("ai").toIntOrNull()?.let { if (it > 0) st.put("aiLimit", it) }
                    val bp = v("botPid").filter { it.isDigit() }
                    if (bp.isNotEmpty()) d.put("bot", JSONObject().put("pid", bp).put("name", v("botName")).put("token", v("botTok")).put("appSecret", v("botSec")))
                }
            }
        }
        d.put("settings", st)
        b.isEnabled = false; b.text = "\u23F3 " + t("\u05D9\u05D5\u05E6\u05E8\u2026")
        val u = Cloud.user() ?: run { Toast.makeText(this, t("\u05E6\u05E8\u05D9\u05DA \u05DB\u05E0\u05D9\u05E1\u05D4 \u05DC\u05E2\u05E0\u05DF"), Toast.LENGTH_LONG).show(); draw(); return }
        u.getIdToken(false).addOnSuccessListener { tok ->
            Thread {
                var res: JSONObject? = null; var err: String? = null
                try {
                    val c = java.net.URL("https://europe-west1-bekis-e82cd.cloudfunctions.net/setupMake").openConnection() as java.net.HttpURLConnection
                    c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 60000
                    c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer " + tok.token)
                    c.outputStream.use { it.write(JSONObject().put("data", d).toString().toByteArray()) }
                    val ok = c.responseCode in 200..299
                    val j = JSONObject(((if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "").ifEmpty { "{}" })
                    if (j.has("error")) { val m = j.getJSONObject("error").optString("message"); err = if (m.contains("platform")) t("\u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC \u05D4\u05E4\u05DC\u05D8\u05E4\u05D5\u05E8\u05DE\u05D4 \u05D9\u05D5\u05E6\u05E8 \u05D7\u05D1\u05D9\u05DC\u05D4 \u05DC\u05E2\u05E1\u05E7 / \u05DC\u05E7\u05D5\u05D7 \u05E4\u05E8\u05D8\u05D9") else if (m.contains("admin")) t("\u05E8\u05E7 \u05DE\u05E0\u05D4\u05DC \u05D1\u05D0\u05E8\u05D2\u05D5\u05DF")
                        else if (m.contains("need-email")) t("\u05D7\u05D5\u05D1\u05D4 \u05DC\u05DE\u05DC\u05D0 \u05D0\u05EA \u05D4-Gmail \u05E9\u05DC \u05DE\u05D9 \u05E9\u05DE\u05E7\u05D1\u05DC \u05D0\u05EA \u05D4\u05D7\u05D1\u05D9\u05DC\u05D4")
                        else if (m.contains("bot-in-use")) t("\u05D4-Phone number ID \u05D4\u05D6\u05D4 \u05DB\u05D1\u05E8 \u05E9\u05D9\u05D9\u05DA \u05DC\u05D1\u05D5\u05D8 \u05D0\u05D7\u05E8")
                        else if (m.contains("bot-token")) t("\u05D7\u05E1\u05E8 Access token \u05DC\u05D1\u05D5\u05D8")
                        else if (m.contains("bot-secret")) t("\u05D7\u05E1\u05E8 App secret \u05DC\u05D1\u05D5\u05D8, \u05D0\u05D5 \u05E9\u05D4\u05D5\u05D0 \u05DC\u05D0 32 \u05EA\u05D5\u05D5\u05D9\u05DD")
                        else if (m.startsWith("meta:")) t("Meta \u05DC\u05D0 \u05DE\u05D0\u05E9\u05E8\u05EA \u05D0\u05EA \u05D4\u05DE\u05E1\u05E4\u05E8 \u05E2\u05DD \u05D4-token \u05D4\u05D6\u05D4") + " \u2013 " + m.drop(5) else m }
                    else res = j.optJSONObject("result")
                } catch (e: Exception) { err = e.message }
                runOnUiThread {
                    if (err != null) Toast.makeText(this, t("\u05E0\u05DB\u05E9\u05DC") + ": " + err, Toast.LENGTH_LONG).show() else { made = res; Toast.makeText(this, "\uD83D\uDCE6 " + t("\u05D4\u05D7\u05D1\u05D9\u05DC\u05D4 \u05DE\u05D5\u05DB\u05E0\u05D4"), Toast.LENGTH_SHORT).show() }
                    draw()
                }
            }.start()
        }.addOnFailureListener { Toast.makeText(this, it.message, Toast.LENGTH_LONG).show(); draw() }
    }
}
