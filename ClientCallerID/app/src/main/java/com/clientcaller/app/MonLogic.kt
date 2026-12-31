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

    /** The port a scanned device is checked on by default: port 80 first (many devices don't answer ping but do answer on it), else another open one. */
    val CHECK_PREF = listOf(80, 443, 8080, 8443, 8000, 554, 22, 9100, 8291, 445, 3389, 5000, 5001, 37777, 21, 23, 53)

    @JvmStatic
    fun defaultPort(open: List<Int>): Int? = CHECK_PREF.firstOrNull { it in open } ?: open.firstOrNull()

    /** Common ports by name (the scan shows them). */
    val PORT_NAMES = mapOf(21 to "FTP", 22 to "SSH", 23 to "Telnet", 53 to "DNS", 80 to "HTTP", 443 to "HTTPS", 445 to "SMB", 554 to "RTSP",
        3389 to "RDP", 5000 to "NAS", 5001 to "NAS", 8000 to "Hikvision", 8080 to "HTTP", 8291 to "Winbox", 8443 to "HTTPS", 9100 to "Printer", 37777 to "Dahua")

    /** \uD83D\uDFE0 A check is slow above the device's own limit (slowMs), else above 4x its usual time and +150ms (same rule as the PC agent). */
    @JvmStatic
    fun slow(ms: Long, base: Long, slowMs: Long): Boolean =
        if (slowMs > 0) ms > slowMs else base > 0 && ms > maxOf(base * 4, base + 150)

    // ------------------------------------------------------------------ \uD83D\uDC64 a device's client

    /** A phone for comparing: digits only, +972 / 972 -> 0. */
    @JvmStatic
    fun phoneKey(p: String?): String {
        val d = (p ?: "").filter(Char::isDigit)
        return if (d.startsWith("972") && d.length > 10) "0" + d.substring(3) else d
    }

    private fun nameKey(s: String?): String = (s ?: "").trim().replace(Regex("\\s+"), " ").lowercase()

    /** Is the device this client's: by phone when both have one (the name may be written differently), else by the name. */
    @JvmStatic
    fun ofClient(devName: String?, devPhone: String?, name: String?, phone: String?): Boolean {
        val dp = phoneKey(devPhone)
        val p = phoneKey(phone)
        if (dp.length >= 7 && p.length >= 7) return dp == p
        val a = nameKey(devName)
        return a.isNotEmpty() && a == nameKey(name)
    }

    /** A client in the monitoring: name, phone (may be empty - typed, not linked to a client card) and how many devices. */
    data class Who(val name: String, val phone: String, val n: Int)

    /** The clients of the devices (name, phone), for the filter: one per client (by phone, else by name), most devices first. */
    @JvmStatic
    fun clients(devs: List<Pair<String, String>>): List<Who> {
        val by = LinkedHashMap<String, Who>()
        for ((name, phone) in devs) {
            if (name.isBlank() && phoneKey(phone).length < 7) continue
            val k = phoneKey(phone).let { if (it.length >= 7) "p:$it" else "n:" + nameKey(name) }
            val w = by[k]
            by[k] = if (w == null) Who(name.trim(), phone.trim(), 1) else w.copy(n = w.n + 1, name = w.name.ifEmpty { name.trim() })
        }
        return by.values.sortedWith(compareByDescending<Who> { it.n }.thenBy { it.name })
    }

    /**
     * 10.459: is the device the ticket's - the ticket's own MAC, else the ticket's client (phone / name).
     * A ticket with a MAC is about that device: the client's other devices still count (they are the client's equipment).
     */
    @JvmStatic
    fun ofTicket(devMac: String?, devName: String?, devPhone: String?, name: String?, phone: String?, mac: String?): Boolean {
        val k = macKey(mac)
        if (k.isNotEmpty() && macKey(devMac) == k) return true
        return ofClient(devName, devPhone, name, phone)
    }

    /** What the monitoring is searched for when it is opened from a ticket: its MAC (written AA:BB:...), else the client's name. */
    @JvmStatic
    fun ticketFind(mac: String?, name: String?): String {
        val k = macKey(mac)
        return if (k.isNotEmpty()) k.chunked(2).joinToString(":") else (name ?: "").trim().replace(Regex("\\s+"), " ")
    }

    /**
     * 10.505: why the state is not known: "forti" - the Forti / switch it is read from does not answer (not a fault of the device);
     * "behind" - a switch without an address whose devices do not say enough; "" - not checked yet.
     */
    @JvmStatic
    fun unknownWhy(err: String?, check: String?): String = when {
        (err ?: "").startsWith("SNMP") -> "forti"
        check == "behind" -> "behind"
        else -> ""
    }

    /** A device for [behindGuess]: its MAC's owner and place (share) come from the network table / the router maps. */
    data class Near(val id: String, val name: String, val client: String, val owner: String, val share: String)

    /** 10.505: which devices are probably behind a switch without an address: the same place in the router maps, or a name written in the switch's own name / owners. */
    @JvmStatic
    fun behindGuess(sw: Near, devs: List<Near>): List<String> {
        val share = nameKey(sw.share)
        val names = listOf(sw.owner, sw.name, sw.client).flatMap { it.split(',', '\u00B7', '/') }.map { nameKey(it) }.filter { n -> n.length > 3 && n.none { it.isDigit() } }
        return devs.filter { d ->
            d.id != sw.id && ((share.isNotEmpty() && nameKey(d.share) == share) ||
                listOf(d.owner, d.client, d.name).map { nameKey(it) }.any { m -> names.any { m == it || m.startsWith("$it ") || m.startsWith("$it,") } })
        }.map { it.id }
    }

    /** A MAC for comparing: hex digits only, upper case (12 of them, else empty). */
    @JvmStatic
    fun macKey(m: String?): String = (m ?: "").uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.let { if (it.length == 12) it else "" }

    /** The monitoring kind of an item from the client's equipment list (its type text). */
    @JvmStatic
    fun kindOfEquip(type: String?): String {
        val t = (type ?: "").lowercase()
        return when {
            "\u05E8\u05D0\u05D5\u05D8\u05E8" in t || "\u05DE\u05D5\u05D3\u05DD" in t || "\u05E0\u05EA\u05D1" in t || "router" in t -> "router"
            "\u05DE\u05EA\u05D2" in t || "switch" in t -> "switch"
            "\u05E0\u05E7\u05D5\u05D3\u05EA \u05D2\u05D9\u05E9\u05D4" in t || "access point" in t -> "ap"
            "ups" in t -> "ups"
            "\u05DE\u05E6\u05DC\u05DE\u05D4" in t || "camera" in t -> "camera"
            "\u05DE\u05E7\u05DC\u05D9\u05D8" in t || "nvr" in t || "dvr" in t -> "nvr"
            "\u05E9\u05E8\u05EA" in t || "server" in t || "nas" in t -> "server"
            "\u05DE\u05D7\u05E9\u05D1" in t -> "pc"
            "\u05DE\u05D3\u05E4\u05E1\u05EA" in t || "printer" in t -> "printer"
            else -> "other"
        }
    }

    /** \uD83D\uDCCA One change of state of a device (orgs/{org}/monEvents, written by the server). */
    data class Ev(val dev: String, val name: String, val client: String, val mac: String, val host: String,
                  val from: String, val to: String, val at: Long, val prevSince: Long, val err: String = "", val ms: Long = 0, val base: Long = 0)

    /** A device's line in the disconnections report. */
    class Row(val dev: String) {
        var name = ""; var client = ""; var mac = ""; var host = ""
        var downs = 0; var slows = 0; var downMs = 0L; var longest = 0L; var last = 0L; var open = false
        val evs = mutableListOf<Ev>()
    }

    /** The disconnections report between [from, to): events sorted by time, devices still down now, and a search (client / MAC / name / IP) or one device. */
    @JvmStatic
    fun report(evs: List<Ev>, downNow: Set<String>, from: Long, to: Long, q: String, dev: String?, now: Long): List<Row> {
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val qk = key(q)
        val ip = q.trim().takeIf { Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(it) } ?: ""   // a full IP: that address only (not .15, .150...)
        val by = LinkedHashMap<String, Row>()
        for (e in evs) {
            if (if (!dev.isNullOrEmpty()) e.dev != dev else if (ip.isNotEmpty()) e.host.trim() != ip else qk.isNotEmpty() && listOf(e.name, e.client, e.mac, e.host).none { key(it).contains(qk) }) continue
            val r = by.getOrPut(e.dev) { Row(e.dev) }
            if (e.name.isNotEmpty()) r.name = e.name
            if (e.client.isNotEmpty()) r.client = e.client
            if (e.mac.isNotEmpty()) r.mac = e.mac
            if (e.host.isNotEmpty()) r.host = e.host
            r.evs += e
            if (e.at in from until to) {
                if (e.to == "down") { r.downs++; r.last = maxOf(r.last, e.at) }
                if (e.to == "slow") r.slows++
            }
            if (e.from == "down" && e.prevSince > 0 && e.at >= from) {   // back up: the time it was down, inside the range
                r.downMs += maxOf(0L, minOf(e.at, to) - maxOf(e.prevSince, from))
                r.longest = maxOf(r.longest, e.at - e.prevSince)
            }
        }
        for (r in by.values) {   // went down and not back (yet, or not before the end of the range)
            val l = r.evs.lastOrNull() ?: continue
            if (l.to == "down" && l.at < to) {
                r.open = r.dev in downNow
                val ms = maxOf(0L, minOf(to, now) - maxOf(l.at, from))
                r.downMs += ms; r.longest = maxOf(r.longest, ms)
            }
        }
        return by.values.filter { it.downs > 0 || it.slows > 0 || it.downMs > 0 }.sortedWith(compareBy<Row>({ -it.downs }, { -it.downMs }))
    }

    /** The monitoring list's search: a full IP = that address only; otherwise any of the texts contains it (MAC / IP without separators, any case). */
    @JvmStatic
    /**
     * A MAC (or part of one) typed in a search, as 12-or-fewer hex digits, or null when the text is not MAC-like.
     * Separators (: - . space) are dropped, and a Hebrew keyboard's letters on the hex keys count as those letters
     * (\u05E9=a \u05E0=b \u05D1=c \u05D2=d \u05E7=e \u05DB=f), so a MAC typed without switching the keyboard is still found.
     */
    fun macQuery(q: String): String? {
        val heb = mapOf('\u05E9' to 'a', '\u05E0' to 'b', '\u05D1' to 'c', '\u05D2' to 'd', '\u05E7' to 'e', '\u05DB' to 'f')
        val t = q.trim().lowercase().filter { it !in ":-. " }.map { heb[it] ?: it }.joinToString("")
        if (t.length < 2 || t.length > 12 || t.any { it !in "0123456789abcdef" } || t.none { it.isDigit() } && t.length < 4) return null
        return t
    }

    fun find(texts: List<String>, host: String, q: String): Boolean {
        val t = q.trim()
        if (t.isEmpty()) return true
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(t)) return host.trim() == t
        fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val k = key(t); val m = macQuery(t)
        return k.isNotEmpty() && texts.any { val x = key(it); x.contains(k) || (m != null && x.contains(m)) }
    }
}
