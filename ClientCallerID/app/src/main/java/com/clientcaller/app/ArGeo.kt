package com.clientcaller.app

import kotlin.math.abs
import kotlin.math.hypot

/** The geometry of the AR wall measuring (no Android in here, so it is tested on the computer). World: meters, Y up. */
object ArGeo {
    /** The wall's length: between its two ends on the floor, along the floor (a height difference between the marks is ignored). */
    @JvmStatic fun width(a: FloatArray, b: FloatArray): Float = hypot(b[0] - a[0], b[2] - a[2])

    /**
     * Where a ray (from o, direction d) meets the wall: the vertical plane through the two floor marks a and b.
     * null when the ray runs beside the wall or meets it behind the camera / too far.
     */
    @JvmStatic fun rayWall(o: FloatArray, d: FloatArray, a: FloatArray, b: FloatArray): FloatArray? {
        val nx = -(b[2] - a[2]); val nz = b[0] - a[0]   // the wall's horizontal normal
        val den = d[0] * nx + d[2] * nz
        if (abs(den) < 1e-4f) return null
        val t = ((a[0] - o[0]) * nx + (a[2] - o[2]) * nz) / den
        if (t < 0.1f || t > 40f) return null
        return floatArrayOf(o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t)
    }

    /** A point's height above the floor the two marks stand on. */
    @JvmStatic fun height(p: FloatArray, a: FloatArray, b: FloatArray): Float = p[1] - (a[1] + b[1]) / 2f

    /** A world point on the screen (pixels) by the view-projection matrix (column-major, as OpenGL), or null behind the camera. */
    @JvmStatic fun screen(vp: FloatArray, p: FloatArray, w: Int, h: Int): FloatArray? {
        val x = vp[0] * p[0] + vp[4] * p[1] + vp[8] * p[2] + vp[12]
        val y = vp[1] * p[0] + vp[5] * p[1] + vp[9] * p[2] + vp[13]
        val ww = vp[3] * p[0] + vp[7] * p[1] + vp[11] * p[2] + vp[15]
        if (ww <= 0.01f) return null
        return floatArrayOf((x / ww * 0.5f + 0.5f) * w, (1f - (y / ww * 0.5f + 0.5f)) * h)
    }

    /** 4.183 -> "4.18 m" in the app's words; under a meter in centimeters. */
    @JvmStatic fun label(m: Float): String = if (m < 1f) Math.round(m * 100f).toString() + " cm" else (Math.round(m * 100f) / 100f).toString() + " m"
}
