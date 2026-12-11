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

    /** Ports as typed ("80, 443 554"): numbers 1-65535, no repeats, at most 12. */
    @JvmStatic
    fun parsePorts(s: String?): List<Int> =
        (s ?: "").split(Regex("[^0-9]+")).mapNotNull { it.toIntOrNull() }.filter { it in 1..65535 }.distinct().take(12)

    /** The ports of a device (older devices kept one "port"). */
    @JvmStatic
    fun portsOf(ports: List<*>?, port: Long): List<Int> =
        ports?.mapNotNull { (it as? Number)?.toInt() }?.filter { it in 1..65535 } ?: if (port > 0) listOf(port.toInt()) else emptyList()

    /** Ping is checked when asked, and always when no port is chosen. */
    @JvmStatic
    fun pingOf(ping: Boolean?, ports: List<Int>): Boolean = ports.isEmpty() || (ping ?: ports.isEmpty())

    /** What is checked, for the screen: "ping \u00B7 80 \u00B7 443". */
    @JvmStatic
    fun checks(ping: Boolean, ports: List<Int>): String = (listOfNotNull(if (ping) "ping" else null) + ports.map { it.toString() }).joinToString(" \u00B7 ")

    /** Common ports by name (the scan shows them). */
    val PORT_NAMES = mapOf(21 to "FTP", 22 to "SSH", 23 to "Telnet", 53 to "DNS", 80 to "HTTP", 443 to "HTTPS", 445 to "SMB", 554 to "RTSP",
        3389 to "RDP", 5000 to "NAS", 5001 to "NAS", 8000 to "Hikvision", 8080 to "HTTP", 8291 to "Winbox", 8443 to "HTTPS", 9100 to "Printer", 37777 to "Dahua")

    /** \uD83D\uDFE0 A check is slow above the device's own limit (slowMs), else above 4x its usual time and +150ms (same rule as the PC agent). */
    @JvmStatic
    fun slow(ms: Long, base: Long, slowMs: Long): Boolean =
        if (slowMs > 0) ms > slowMs else base > 0 && ms > maxOf(base * 4, base + 150)
}
