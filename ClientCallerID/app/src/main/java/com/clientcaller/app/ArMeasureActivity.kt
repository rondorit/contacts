package com.clientcaller.app

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * \uD83D\uDCF1 Measuring a wall with the camera (ARCore): the cross in the middle of the screen is aimed, the big button marks.
 * 1 + 2: the wall's two ends where it meets the floor (the floor is what ARCore finds best) - the wall's length.
 * 3: the wall's top - the ray through the cross is cut with the wall's own vertical plane (through marks 1 and 2), so the
 *    ceiling itself need not be "seen" by ARCore - the ceiling height.
 * Opened by the plan page (onit://measure?id=...&org=...): the result is written to orgs/{org}/arMeasure/{id}, where the
 * page waits for it. Opened without an id: the result is copied to the clipboard.
 */
class ArMeasureActivity : Activity(), GLSurfaceView.Renderer {
    private var session: Session? = null
    private var askedInstall = false
    private var askedCamera = false
    private lateinit var glv: GLSurfaceView
    private lateinit var over: Overlay
    private lateinit var info: TextView
    private lateinit var mark: Button
    private lateinit var send: Button

    // the camera picture
    private var tex = -1
    private var prog = 0
    private var aPos = 0
    private var aTex = 0
    private val quad: FloatBuffer = buf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val quadTex: FloatBuffer = buf(FloatArray(8))
    private var texReady = false
    @Volatile private var geoDirty = true
    private var vw = 1
    private var vh = 1

    // the measuring; written on the GL thread, read by the overlay (under lock)
    private val lock = Any()
    private var a1: Anchor? = null
    private var a2: Anchor? = null
    private var topH = -1f                         // the wall's height once marked (m), else -1
    @Volatile private var wantMark = false
    @Volatile private var wantUndo = false
    private val vp = FloatArray(16)
    private var p1: FloatArray? = null             // world places of the marks, refreshed every frame
    private var p2: FloatArray? = null
    private var aim: FloatArray? = null            // where the cross is now, null = nothing under it
    private var tracking = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (!Modules.gate(this, Modules.PLANS)) return
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = FrameLayout(this)
        glv = GLSurfaceView(this)
        glv.preserveEGLContextOnPause = true
        glv.setEGLContextClientVersion(2)
        glv.setRenderer(this)
        glv.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        root.addView(glv, FrameLayout.LayoutParams(-1, -1))
        over = Overlay()
        root.addView(over, FrameLayout.LayoutParams(-1, -1))

        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setBackgroundColor(0xCC0F1314.toInt())
        val pad = Ui.dp(this, 12f)
        panel.setPadding(pad, pad, pad, pad)
        info = Ui.text(this, "", 16f, Ui.TEXT, true)
        info.gravity = Gravity.CENTER
        panel.addView(info)
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER
        val undo = Button(this); undo.text = "\u21B6"; undo.textSize = 20f
        undo.setOnClickListener { wantUndo = true }
        mark = Button(this); mark.textSize = 20f
        mark.setOnClickListener { wantMark = true }
        send = Button(this); send.textSize = 16f
        send.setOnClickListener { finishWith() }
        row.addView(undo, LinearLayout.LayoutParams(0, Ui.dp(this, 64f), 1f))
        row.addView(mark, LinearLayout.LayoutParams(0, Ui.dp(this, 64f), 3f))
        row.addView(send, LinearLayout.LayoutParams(0, Ui.dp(this, 64f), 2f))
        panel.addView(row)
        val lp = FrameLayout.LayoutParams(-1, -2); lp.gravity = Gravity.BOTTOM
        root.addView(panel, lp)
        setContentView(root)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (!::glv.isInitialized) return
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            if (!askedCamera) { askedCamera = true; requestPermissions(arrayOf(Manifest.permission.CAMERA), 71) }
            else { toast(T.t("\u05D0\u05D9\u05DF \u05D4\u05E8\u05E9\u05D0\u05D4 \u05DC\u05DE\u05E6\u05DC\u05DE\u05D4 \u2013 \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05DE\u05D3\u05D5\u05D3")); finish() }
            return
        }
        if (session == null) {
            try {
                if (ArCoreApk.getInstance().requestInstall(this, !askedInstall) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) { askedInstall = true; return }
                val s = Session(this)
                val c = Config(s)
                c.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                c.updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                c.focusMode = Config.FocusMode.AUTO
                s.configure(c)
                session = s
            } catch (e: Throwable) {
                Err.log(e)
                toast(T.t("\u05D4\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D4\u05D6\u05D4 \u05DC\u05D0 \u05EA\u05D5\u05DE\u05DA \u05D1\u05DE\u05D3\u05D9\u05D3\u05EA AR (\u05D3\u05E8\u05D5\u05E9 Google Play Services for AR)"))
                finish(); return
            }
        }
        try { session!!.resume() } catch (e: Throwable) { Err.log(e); toast(T.t("\u05D4\u05DE\u05E6\u05DC\u05DE\u05D4 \u05DC\u05D0 \u05D6\u05DE\u05D9\u05E0\u05D4 \u05DB\u05E8\u05D2\u05E2")); finish(); return }
        geoDirty = true
        glv.onResume()
    }

    override fun onPause() {
        super.onPause()
        if (!::glv.isInitialized) return
        glv.onPause()
        try { session?.pause() } catch (e: Throwable) { Err.log(e) }
    }

    override fun onDestroy() {
        try { session?.close() } catch (e: Throwable) { Err.log(e) }
        session = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ the camera picture + the measuring (GL thread)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        tex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        val vs = shader(GLES20.GL_VERTEX_SHADER, "attribute vec4 a_Position; attribute vec2 a_TexCoord; varying vec2 v_TexCoord; void main() { gl_Position = a_Position; v_TexCoord = a_TexCoord; }")
        val fs = shader(GLES20.GL_FRAGMENT_SHADER, "#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 v_TexCoord; uniform samplerExternalOES sTexture; void main() { gl_FragColor = texture2D(sTexture, v_TexCoord); }")
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs); GLES20.glAttachShader(prog, fs); GLES20.glLinkProgram(prog)
        aPos = GLES20.glGetAttribLocation(prog, "a_Position")
        aTex = GLES20.glGetAttribLocation(prog, "a_TexCoord")
        texReady = false
    }

    private fun shader(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src); GLES20.glCompileShader(s)
        return s
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        vw = w; vh = h
        GLES20.glViewport(0, 0, w, h)
        geoDirty = true
    }

    @Suppress("DEPRECATION")
    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        try {
            if (geoDirty) { geoDirty = false; s.setDisplayGeometry(windowManager.defaultDisplay.rotation, vw, vh); texReady = false }
            s.setCameraTextureName(tex)
            val frame = s.update()
            if (!texReady || frame.hasDisplayGeometryChanged()) {
                quad.position(0); quadTex.position(0)
                frame.transformCoordinates2d(Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, quad, Coordinates2d.TEXTURE_NORMALIZED, quadTex)
                texReady = true
            }
            if (frame.timestamp != 0L) {
                quad.position(0); quadTex.position(0)
                GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDepthMask(false)
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex)
                GLES20.glUseProgram(prog)
                GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad)
                GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, quadTex)
                GLES20.glEnableVertexAttribArray(aPos); GLES20.glEnableVertexAttribArray(aTex)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GLES20.glDisableVertexAttribArray(aPos); GLES20.glDisableVertexAttribArray(aTex)
            }
            val cam = frame.camera
            val ok = cam.trackingState == TrackingState.TRACKING
            val view = FloatArray(16); val proj = FloatArray(16); val m = FloatArray(16)
            cam.getViewMatrix(view, 0); cam.getProjectionMatrix(proj, 0, 0.05f, 100f)
            Matrix.multiplyMM(m, 0, proj, 0, view, 0)

            var changed = false
            if (wantUndo) {
                wantUndo = false
                if (topH >= 0f) topH = -1f
                else if (a2 != null) { a2!!.detach(); a2 = null }
                else if (a1 != null) { a1!!.detach(); a1 = null }
                changed = true
            }
            val w1 = a1?.let { val p = it.pose; floatArrayOf(p.tx(), p.ty(), p.tz()) }
            val w2 = a2?.let { val p = it.pose; floatArrayOf(p.tx(), p.ty(), p.tz()) }
            var at: FloatArray? = null
            var hit: HitResult? = null
            if (ok && (w1 == null || w2 == null)) {
                // the floor under the cross: a found floor first, else any surface / point ARCore knows there
                val hits = frame.hitTest(vw / 2f, vh / 2f)
                hit = hits.firstOrNull { val t = it.trackable; t is Plane && t.type == Plane.Type.HORIZONTAL_UPWARD_FACING && t.isPoseInPolygon(it.hitPose) }
                    ?: hits.firstOrNull { val t = it.trackable; (t is Plane && t.isPoseInPolygon(it.hitPose)) || t is Point }
                hit?.let { val p = it.hitPose; at = floatArrayOf(p.tx(), p.ty(), p.tz()) }
            } else if (ok && w1 != null && w2 != null) {
                val cp = cam.displayOrientedPose
                val z = cp.zAxis   // the camera looks along -Z
                at = ArGeo.rayWall(floatArrayOf(cp.tx(), cp.ty(), cp.tz()), floatArrayOf(-z[0], -z[1], -z[2]), w1, w2)
            }
            if (wantMark) {
                wantMark = false
                if (a1 == null || a2 == null) {
                    val h = hit
                    if (h != null) { val an = h.createAnchor(); if (a1 == null) a1 = an else a2 = an; changed = true }
                } else if (topH < 0f && at != null) {
                    val hh = ArGeo.height(at!!, w1!!, w2!!)
                    if (hh > 0.3f) { topH = hh; changed = true }
                }
            }
            synchronized(lock) {
                System.arraycopy(m, 0, vp, 0, 16)
                p1 = a1?.let { val p = it.pose; floatArrayOf(p.tx(), p.ty(), p.tz()) }
                p2 = a2?.let { val p = it.pose; floatArrayOf(p.tx(), p.ty(), p.tz()) }
                aim = at; tracking = ok
            }
            over.postInvalidate()
            if (changed) runOnUiThread { refresh() }
        } catch (e: Throwable) { Err.log(e) }
    }

    // ------------------------------------------------------------------ the screen

    private fun step(): Int = synchronized(lock) { if (a1 == null) 0 else if (a2 == null) 1 else if (topH < 0f) 2 else 3 }

    private fun widthM(): Float = synchronized(lock) { val a = p1; val b = p2; if (a != null && b != null) ArGeo.width(a, b) else 0f }

    private fun refresh() {
        val st = step()
        val w = widthM()
        info.text = when (st) {
            0 -> T.t("1. \u05DB\u05D5\u05D5\u05DF \u05D0\u05EA \u05D4\u05E6\u05DC\u05D1 \u05DC\u05E4\u05D9\u05E0\u05D4 \u05D4\u05EA\u05D7\u05EA\u05D5\u05E0\u05D4 \u05E9\u05DC \u05D4\u05E7\u05D9\u05E8 (\u05DE\u05E4\u05D2\u05E9 \u05D4\u05E7\u05D9\u05E8 \u05E2\u05DD \u05D4\u05E8\u05E6\u05E4\u05D4) \u05D5\u05E1\u05DE\u05DF")
            1 -> T.t("2. \u05E2\u05DB\u05E9\u05D9\u05D5 \u05D4\u05E4\u05D9\u05E0\u05D4 \u05D4\u05EA\u05D7\u05EA\u05D5\u05E0\u05D4 \u05D4\u05E9\u05E0\u05D9\u05D9\u05D4 \u05E9\u05DC \u05D0\u05D5\u05EA\u05D5 \u05E7\u05D9\u05E8")
            2 -> T.t("\u05D0\u05D5\u05E8\u05DA \u05D4\u05E7\u05D9\u05E8: ") + ArGeo.label(w) + "\n" + T.t("3. \u05DB\u05D5\u05D5\u05DF \u05DC\u05DE\u05E4\u05D2\u05E9 \u05D4\u05E7\u05D9\u05E8 \u05E2\u05DD \u05D4\u05EA\u05E7\u05E8\u05D4 \u05D5\u05E1\u05DE\u05DF (\u05D0\u05D5 \u05E9\u05DC\u05D7 \u05E8\u05E7 \u05D0\u05EA \u05D4\u05D0\u05D5\u05E8\u05DA)")
            else -> T.t("\u05D0\u05D5\u05E8\u05DA \u05D4\u05E7\u05D9\u05E8: ") + ArGeo.label(w) + " \u00B7 " + T.t("\u05D2\u05D5\u05D1\u05D4: ") + ArGeo.label(topH)
        }
        mark.text = if (st >= 3) "\u2713" else "\uFF0B " + T.t("\u05E1\u05DE\u05DF")
        mark.isEnabled = st < 3
        send.text = "\u2713 " + (if (intent?.data?.getQueryParameter("id").isNullOrEmpty()) T.t("\u05D4\u05E2\u05EA\u05E7 \u05DE\u05D9\u05D3\u05D5\u05EA") else T.t("\u05E9\u05DC\u05D7 \u05DC\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA"))
        send.isEnabled = st >= 2
    }

    /** The result goes to the plan page that asked (through the cloud), or to the clipboard. */
    private fun finishWith() {
        val w = Math.round(widthM() * 100f) / 100.0
        val h = if (topH > 0f) Math.round(topH * 100f) / 100.0 else 0.0
        if (w <= 0.0) return
        val id = intent?.data?.getQueryParameter("id") ?: ""
        val org = intent?.data?.getQueryParameter("org") ?: ""
        val u = Cloud.user()
        if (id.isEmpty() || u == null || !Regex("[A-Za-z0-9]{6,40}").matches(id)) {
            val txt = "" + w + " x " + h
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("On IT", txt))
            toast(T.t("\u05D4\u05DE\u05D9\u05D3\u05D5\u05EA \u05D4\u05D5\u05E2\u05EA\u05E7\u05D5: ") + txt)
            finish(); return
        }
        if (org != Cloud.org()) { toast(T.t("\u05D4\u05D0\u05E4\u05DC\u05D9\u05E7\u05E6\u05D9\u05D4 \u05DE\u05D7\u05D5\u05D1\u05E8\u05EA \u05DC\u05D0\u05E8\u05D2\u05D5\u05DF \u05D0\u05D7\u05E8 \u05DE\u05D6\u05D4 \u05E9\u05DC \u05D4\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA")); return }
        send.isEnabled = false
        val data = hashMapOf<String, Any>("w" to w, "h" to h, "by" to u.uid, "at" to System.currentTimeMillis())
        Cloud.db().collection("orgs").document(org).collection("arMeasure").document(id).set(data)
            .addOnSuccessListener { toast(T.t("\u05D4\u05DE\u05D9\u05D3\u05D5\u05EA \u05E0\u05E9\u05DC\u05D7\u05D5 \u05DC\u05EA\u05D5\u05DB\u05E0\u05D9\u05EA")); finish() }
            .addOnFailureListener { e -> Err.log(e); send.isEnabled = true; toast(T.t("\u05D4\u05E9\u05DC\u05D9\u05D7\u05D4 \u05E0\u05DB\u05E9\u05DC\u05D4: ") + e.message) }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    /** The cross, the marks and the measured lines, drawn over the camera picture. */
    private inner class Overlay : View(this@ArMeasureActivity) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.MINT; strokeWidth = Ui.dp(context, 3f).toFloat(); style = Paint.Style.STROKE }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Theme.MINT }
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = Ui.dp(context, 18f).toFloat(); textAlign = Paint.Align.CENTER; isFakeBoldText = true; setShadowLayer(6f, 0f, 0f, Color.BLACK) }
        private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = Ui.dp(context, 2f).toFloat(); style = Paint.Style.STROKE }

        override fun onDraw(c: Canvas) {
            val m = FloatArray(16); val a: FloatArray?; val b: FloatArray?; val at: FloatArray?; val ok: Boolean; val th: Float
            synchronized(lock) { System.arraycopy(vp, 0, m, 0, 16); a = p1; b = p2; at = aim; ok = tracking; th = topH }
            val w = width; val h = height
            val cx = w / 2f; val cy = h / 2f; val r = Ui.dp(context, 16f).toFloat()
            fun seg(p: FloatArray, q: FloatArray, label: String?) {
                val s1 = ArGeo.screen(m, p, w, h) ?: return
                val s2 = ArGeo.screen(m, q, w, h) ?: return
                c.drawLine(s1[0], s1[1], s2[0], s2[1], line)
                if (label != null) c.drawText(label, (s1[0] + s2[0]) / 2f, (s1[1] + s2[1]) / 2f - r / 2f, txt)
            }
            fun pt(p: FloatArray) { val s = ArGeo.screen(m, p, w, h) ?: return; c.drawCircle(s[0], s[1], r / 2.2f, dot) }
            if (a != null) pt(a)
            if (a != null && b != null) {
                pt(b); seg(a, b, ArGeo.label(ArGeo.width(a, b)))
                val hh = if (th > 0f) th else if (at != null) ArGeo.height(at, a, b) else -1f
                if (hh > 0.05f) {   // the wall's outline up to the marked / aimed height
                    val ta = floatArrayOf(a[0], a[1] + hh, a[2]); val tb = floatArrayOf(b[0], b[1] + hh, b[2])
                    seg(a, ta, ArGeo.label(hh)); seg(b, tb, null); seg(ta, tb, null)
                }
            } else if (a != null && at != null) seg(a, at, ArGeo.label(ArGeo.width(a, at)))
            cross.color = if (!ok) Color.RED else if (at != null) Theme.MINT else Color.YELLOW
            c.drawCircle(cx, cy, r, cross)
            c.drawLine(cx - r * 1.6f, cy, cx + r * 1.6f, cy, cross); c.drawLine(cx, cy - r * 1.6f, cx, cy + r * 1.6f, cross)
            if (!ok) c.drawText(T.t("\u05D4\u05D6\u05D6 \u05D0\u05EA \u05D4\u05D8\u05DC\u05E4\u05D5\u05DF \u05DC\u05D0\u05D8 \u05DE\u05E6\u05D3 \u05DC\u05E6\u05D3"), cx, cy - r * 3f, txt)
            else if (at == null && th < 0f) c.drawText(if (b == null) T.t("\u05DE\u05D7\u05E4\u05E9 \u05D0\u05EA \u05D4\u05E8\u05E6\u05E4\u05D4 \u2013 \u05DB\u05D5\u05D5\u05DF \u05DC\u05E8\u05E6\u05E4\u05D4 \u05D5\u05D4\u05D6\u05D6 \u05DC\u05D0\u05D8") else T.t("\u05DB\u05D5\u05D5\u05DF \u05D0\u05DC \u05D4\u05E7\u05D9\u05E8"), cx, cy - r * 3f, txt)
        }
    }

    companion object {
        private fun buf(a: FloatArray): FloatBuffer {
            val b = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            b.put(a); b.position(0)
            return b
        }
    }
}
