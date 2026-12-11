package com.clientcaller.app

/**
 * Monitoring rules shared by the screens - the first Kotlin code in On IT (the move from Java goes one piece at a time).
 * Kept free of Android so the automated tests check it on every build.
 */
object MonLogic {
    /** Checks in a row that must fail before a device counts as down (about 3 minutes at one check a minute). */
    const val DOWN_AFTER = 3

    private val HOST = Regex("[A-Za-z0-9.\\-:\\[\\]]{1,253}")

    /** A host as typed: an IP or a name only - nothing else is ever checked (no spaces, no commands). */
    @JvmStatic
    fun hostOk(h: String?): Boolean = h != null && HOST.matches(h)

    /** A duration for the screen: "5 \u05D3\u05E7'" / "2 \u05E9' 10 \u05D3\u05E7'" / "3 \u05D9\u05DE\u05D9\u05DD". */
    @JvmStatic
    fun dur(ms: Long): String {
        val m = maxOf(0L, ms / 60000)
        return when {
            m < 60 -> "$m \u05D3\u05E7'"
            m < 1440 -> "${m / 60} \u05E9'" + (if (m % 60 > 0) " ${m % 60} \u05D3\u05E7'" else "")
            else -> "${m / 1440} \u05D9\u05DE\u05D9\u05DD"
        }
    }

    /** The status after a check: up at once on success; down only after [DOWN_AFTER] failures in a row (a manual check: 2). */
    @JvmStatic
    fun next(prev: String?, fails: Int, ok: Boolean, manual: Boolean): String = when {
        ok -> "up"
        fails >= (if (manual) 2 else DOWN_AFTER) -> "down"
        else -> prev ?: "unknown"
    }

    /** A port as typed: 0 (= ping) when empty or not a number; never above 65535. */
    @JvmStatic
    fun port(s: String?): Int = (s?.trim()?.toIntOrNull() ?: 0).coerceIn(0, 65535)
}
