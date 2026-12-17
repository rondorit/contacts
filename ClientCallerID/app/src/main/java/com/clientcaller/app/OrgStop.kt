package com.clientcaller.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * \u26D4 The platform stopped the organisation (did not pay / left the pilot): orgs/{org}.suspended. The org listener in Sync
 * keeps the mark; while it is on, every screen of the app is replaced by this one and the caller popup is not shown.
 * It goes away by itself when the platform lets the organisation work again.
 */
object OrgStop {
    private const val K = "org_suspended"
    private const val NOTE = "org_suspend_note"
    @JvmStatic fun on(c: Context) = CallLogger.prefs(c).getBoolean(K, false)
    @JvmStatic fun note(c: Context) = CallLogger.prefs(c).getString(NOTE, "") ?: ""

    /** From the organisation's document (Sync). */
    @JvmStatic fun mark(c: Context, suspended: Boolean, note: String?) {
        val was = on(c)
        CallLogger.prefs(c).edit().putBoolean(K, suspended).putString(NOTE, note ?: "").apply()
        if (suspended && !was) try { c.startActivity(Intent(c, OrgStopActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) } catch (e: Exception) { Err.log(e) }
    }

    @JvmStatic fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(a: Activity) {
                if (!on(a) || a is OrgStopActivity || a is PkgSetupActivity) return
                a.startActivity(Intent(a, OrgStopActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
                a.finish()
            }
            override fun onActivityCreated(a: Activity, b: Bundle?) { }
            override fun onActivityStarted(a: Activity) { }
            override fun onActivityPaused(a: Activity) { }
            override fun onActivityStopped(a: Activity) { }
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) { }
            override fun onActivityDestroyed(a: Activity) { }
        })
    }
}

class OrgStopActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        draw()
    }

    override fun onResume() { super.onResume(); check() }

    private fun draw() {
        val sv = ScrollView(this); sv.setBackgroundColor(Ui.BG)
        val box = LinearLayout(this); box.orientation = LinearLayout.VERTICAL; box.gravity = Gravity.CENTER_HORIZONTAL
        val p = Ui.dp(this, 24f); box.setPadding(p, p * 3, p, p)
        box.addView(Ui.text(this, "\u26D4", 64f, Ui.TEXT, false).apply { gravity = Gravity.CENTER })
        box.addView(Ui.text(this, T.t("\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05DE\u05D5\u05E9\u05D4\u05D4"), 26f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        val org = CallLogger.prefs(this).getString("cloud_org_name", "") ?: ""
        if (org.isNotEmpty()) box.addView(Ui.text(this, org, 18f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        box.addView(Ui.text(this, OrgStop.note(this).ifEmpty { T.t("\u05D4\u05E9\u05D9\u05DE\u05D5\u05E9 \u05D1-On IT \u05D4\u05D5\u05E4\u05E1\u05E7. \u05DC\u05E4\u05E8\u05D8\u05D9\u05DD \u05D5\u05DC\u05D7\u05D9\u05D3\u05D5\u05E9 \u2013 \u05E4\u05E0\u05D5 \u05DC-On IT.") }, 17f, Ui.MUTED, false).apply { gravity = Gravity.CENTER; setPadding(0, p, 0, 0) })
        box.addView(Ui.text(this, T.t("\u05D4\u05E0\u05EA\u05D5\u05E0\u05D9\u05DD \u05E0\u05E9\u05DE\u05E8\u05D9\u05DD, \u05D5\u05D9\u05D7\u05D6\u05E8\u05D5 \u05DB\u05E9\u05D4\u05D7\u05E9\u05D1\u05D5\u05DF \u05D9\u05D7\u05D5\u05D3\u05E9."), 14f, Ui.MUTED, false).apply { gravity = Gravity.CENTER; setPadding(0, p / 2, 0, 0) })
        val lp = { LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dp(this@OrgStopActivity, 14f) } }
        box.addView(Theme.primaryButton(this, "\uD83D\uDCAC " + T.t("\u05E4\u05E0\u05D9\u05D9\u05D4 \u05DC-On IT")).apply { setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/?text=" + Uri.encode(T.t("\u05E9\u05DC\u05D5\u05DD, \u05DC\u05D2\u05D1\u05D9 \u05D7\u05D9\u05D3\u05D5\u05E9 On IT") + " \u2013 " + org)))) } catch (e: Exception) { Err.log(e) } } }, lp())
        box.addView(Theme.secondaryButton(this, "\uD83D\uDD04 " + T.t("\u05D1\u05D3\u05D5\u05E7 \u05E9\u05D5\u05D1")).apply { setOnClickListener { check() } }, lp())
        sv.addView(box); setContentView(sv)
    }

    /** Asks the organisation's document again: working again -> back to the app. */
    private fun check() {
        val o = Cloud.org(); if (o.isEmpty() || Cloud.user() == null) { OrgStop.mark(this, false, ""); home(); return }
        Cloud.db().collection("orgs").document(o).get().addOnSuccessListener { d ->
            val s = d.getBoolean("suspended") == true
            OrgStop.mark(this, s, d.getString("suspendNote"))
            if (!s) home() else draw()
        }
    }

    private fun home() { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); finish() }

    @Deprecated("back leaves the app")
    override fun onBackPressed() { moveTaskToBack(true) }
}
