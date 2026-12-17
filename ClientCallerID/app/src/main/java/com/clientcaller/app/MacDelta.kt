package com.clientcaller.app

/**
 * The MAC delta report: every MAC address the monitoring saw (network scans of the agent PCs, the switch's MAC table)
 * against what identifies it in the system - the network table (owner), a client's card, a monitored device, or the
 * server's identification of the scan (client card / Switcher name). Rows with none of these are "unidentified".
 * Also the other side: addresses registered in the network table that no scan saw.
 */
object MacDelta {
    /** One sighting: a scan host or a switch MAC-table row. */
    data class Seen(val mac: String, val ip: String = "", val name: String = "", val vendor: String = "", val ai: String = "",
                    val where: String = "", val at: Long = 0L, val owner: String = "",
                    /** a switch MAC-table row: "<switch>|<port>" (one physical port, whatever the VLAN) */ val port: String = "",
                    /** read from a router's device list (its diagnosis): whose router it is behind */ val behind: String = "")

    data class Row(val key: String, val mac: String, val ips: List<String>, val names: List<String>, val vendor: String, val ai: String,
                   val wheres: List<String>, val at: Long, val how: String, val who: String, val random: Boolean,
                   val ports: List<String> = emptyList(), /** NEAR: the table's MAC of the same router */ val nearKey: String = "") {
        val identified get() = how.isNotEmpty()
    }

    fun key(m: String?): String = (m ?: "").uppercase().filter { it in "0123456789ABCDEF" }
    fun pretty(k: String): String = if (k.length == 12) k.chunked(2).joinToString(":") else k
    /** A randomized ("private") MAC: phones and laptops on Wi-Fi - it changes, so it will never be in a table. */
    fun random(k: String): Boolean = k.length == 12 && k[1] in "26AE"

    const val NET = "net"; const val CARD = "card"; const val MON = "mon"; const val SCAN = "scan"; const val PROXY = "proxy"; const val BEHIND = "behind"
    /**
     * a MAC of the same router as a known one: a router owns a block of 8 addresses (same first 5 bytes, same last byte
     * except its low 3 bits) - the table holds the label's MAC (D-Link: ...3 / ...B, ...2 / ...A) and the switch sees another
     * one of the block (WAN / LAN / Wi-Fi).
     */
    const val NEAR = "near"
    /** by the switch port: the other MACs on that port all belong to one owner (or to a few sharing one switch). */
    const val PORT = "port"
    /** A MAC with this many IP addresses or more is a router doing proxy-ARP. */
    const val PROXY_IPS = 4
    /** A port with more owners than this is an uplink / a shared trunk - it says nothing about who a MAC belongs to. */
    const val PORT_MAX_OWNERS = 4

    /** The one owner of another MAC in [k]'s block of 8 in [known] -> (who, that key); null when none or more than one owner. */
    fun nearOf(k: String, known: Map<String, String>): Pair<String, String>? {
        if (k.length != 12) return null
        val base = k.take(10); val last = k.takeLast(2).toIntOrNull(16) ?: return null
        val hits = LinkedHashMap<String, String>()   // who -> the neighbour key
        for (x in (last and 0xF8)..(last or 0x07)) {
            if (x == last) continue
            val kk = base + "%02X".format(x)
            val w = known[kk]; if (!w.isNullOrBlank()) hits.putIfAbsent(w, kk)
        }
        return if (hits.size == 1) hits.entries.first().let { it.key to it.value } else null
    }

    /**
     * net / cards / monitored: MAC key -> the name it is known by. A MAC is identified by the first that knows it
     * (network table, client card, monitored device, the scan's own owner); the rest of its sightings are merged.
     */
    fun build(seen: List<Seen>, net: Map<String, String>, cards: Map<String, String>, monitored: Map<String, String>): List<Row> {
        val by = LinkedHashMap<String, MutableList<Seen>>()
        for (s in seen) { val k = key(s.mac); if (k.length == 12 && k != "000000000000" && k != "FFFFFFFFFFFF") by.getOrPut(k) { mutableListOf() }.add(s) }
        // who a MAC belongs to (a person, not a device): the network table / router map first, then the client cards
        val known = HashMap<String, String>(cards.filterValues { it.isNotBlank() }).apply { putAll(net.filterValues { it.isNotBlank() }) }
        // 1) exact: network table, card, monitoring, the scan's own owner; 2) a neighbouring MAC of a known one
        val first = by.map { (k, ss) ->
            val scanOwner = ss.firstOrNull { it.owner.isNotBlank() }?.owner ?: ""
            val behind = ss.firstOrNull { it.behind.isNotBlank() }?.behind ?: ""
            val ips = ss.map { it.ip }.filter { it.isNotBlank() }.distinct()
            val near = if (ips.size < PROXY_IPS && net[k].isNullOrBlank() && cards[k].isNullOrBlank()) nearOf(k, known) else null
            val (how, who) = when {
                // one MAC answering for many IP addresses: a router / firewall doing proxy-ARP, not a device
                ips.size >= PROXY_IPS -> PROXY to "\u05E0\u05EA\u05D1 / \u05D7\u05D5\u05DE\u05EA \u05D0\u05E9 (${ips.size} IP)"
                !net[k].isNullOrBlank() -> NET to net[k]!!
                !cards[k].isNullOrBlank() -> CARD to cards[k]!!
                near != null -> NEAR to near.first
                !monitored[k].isNullOrBlank() -> MON to monitored[k]!!
                scanOwner.isNotBlank() -> SCAN to scanOwner
                behind.isNotBlank() -> BEHIND to ("\u05DE\u05DB\u05E9\u05D9\u05E8 \u05D1\u05E8\u05E9\u05EA \u05E9\u05DC " + behind)
                else -> "" to ""
            }
            Row(k, pretty(k), ips, ss.map { it.name }.filter { it.isNotBlank() }.distinct(),
                ss.firstOrNull { it.vendor.isNotBlank() }?.vendor ?: "", ss.firstOrNull { it.ai.isNotBlank() }?.ai ?: "",
                ss.map { it.where }.filter { it.isNotBlank() }.distinct(), ss.maxOf { it.at }, how, who, random(k),
                ss.map { it.port }.filter { it.isNotBlank() }.distinct(), if (how == NEAR) near!!.second else "")
        }
        // 3) by the switch port: the owners (network table / card / neighbour) seen on each port
        val owners = HashMap<String, LinkedHashSet<String>>()
        for (r in first) if (r.how == NET || r.how == CARD || r.how == NEAR) for (p in r.ports) owners.getOrPut(p) { LinkedHashSet() }.add(r.who)
        return first.map { r ->
            if (r.identified || r.ports.isEmpty()) return@map r
            // every informative port of this MAC (1..PORT_MAX_OWNERS owners) must say the same
            val says = r.ports.mapNotNull { p -> owners[p]?.takeIf { it.size in 1..PORT_MAX_OWNERS }?.let { p to it.toList() } }
            if (says.isEmpty() || says.map { it.second }.distinct().size != 1) return@map r
            val (p, who) = says.first()
            val portName = p.substringAfter('|')
            r.copy(how = PORT, who = (if (who.size == 1) who[0] else "\u05D0\u05D7\u05D3 \u05DE: " + who.joinToString(" / ")) +
                " (\u05E4\u05D5\u05E8\u05D8 $portName)")
        }.sortedWith(compareBy<Row>({ it.identified }, { it.random }, { it.wheres.firstOrNull() ?: "" }, { it.key }))
    }

    /**
     * Registered in the network table but never seen by a scan / the switch. A seen MAC that differs only in the last
     * byte (\u00B11..\u00B13) is noted: a router's label MAC and the MAC it answers with (WAN / LAN / Wi-Fi) are often neighbours.
     */
    fun notSeen(net: Map<String, String>, rows: List<Row>): List<Pair<String, String>> {
        // seen = seen itself, or another MAC of its router (its block of 8) was seen and matched to it
        val seen = rows.map { it.key }.toHashSet() + rows.map { it.nearKey }.filter { it.isNotEmpty() }
        val byPrefix = rows.groupBy { it.key.take(10) }
        return net.filterKeys { it.length == 12 && it !in seen }.map { (k, who) ->
            val last = k.takeLast(2).toInt(16)
            val near = byPrefix[k.take(10)].orEmpty().filter { r -> val d = Math.abs(r.key.takeLast(2).toInt(16) - last); d in 1..3 }
            pretty(k) to (who + near.joinToString("") { r -> " \u00B7 \uD83D\uDD0E \u05E0\u05E8\u05D0\u05EA\u05D4 \u05DB\u05EA\u05D5\u05D1\u05EA \u05E7\u05E8\u05D5\u05D1\u05D4 " + r.mac + (r.ips.firstOrNull()?.let { " ($it)" } ?: "") + " \u2013 \u05DB\u05E0\u05E8\u05D0\u05D4 \u05DE\u05DE\u05E9\u05E7 \u05D0\u05D7\u05E8 \u05E9\u05DC \u05D0\u05D5\u05EA\u05D5 \u05E0\u05EA\u05D1" })
        }.sortedBy { it.second }
    }

    // ---- why a network-table MAC was not seen: what can be said about it from what the monitoring can see
    const val W_NEAR = "near"; const val W_UP = "up"; const val W_DOWN = "down"; const val W_WAIT = "wait"
    const val W_SWITCH = "switch"; const val W_INSCAN = "inscan"; const val W_OUT = "out"; const val W_UNK = "unk"

    fun ipN(ip: String?): Long? {
        val p = (ip ?: "").trim().split('.'); if (p.size != 4) return null
        var n = 0L; for (x in p) { val v = x.toIntOrNull() ?: return null; if (v !in 0..255) return null; n = n * 256 + v }; return n
    }
    /** A scanned network as the agent labels it: "175.16.0.0/22", "10.0.0.1-50", "10.0.0.1-10.0.0.9" or one address. */
    fun netRange(label: String): LongRange? {
        val t = label.trim()
        if ('/' in t) { val a = ipN(t.substringBefore('/')) ?: return null; val b = t.substringAfter('/').toIntOrNull() ?: return null
            if (b !in 0..32) return null; val mask = if (b == 0) 0L else (0xFFFFFFFFL shl (32 - b)) and 0xFFFFFFFFL
            val base = a and mask; return base..(base or (mask.inv() and 0xFFFFFFFFL)) }
        if ('-' in t) { val a = ipN(t.substringBefore('-')) ?: return null; val r = t.substringAfter('-')
            val b = if ('.' in r) ipN(r) else r.toIntOrNull()?.let { (a / 256) * 256 + it }; return if (b != null && b >= a) a..b else null }
        return ipN(t)?.let { it..it }
    }
    /** A MAC that differs from [k] only in the last byte (\u00B11..\u00B18): another interface of the same router was seen. */
    /** The seen MAC closest to [k] in the last byte (\u00B11..\u00B18, same first 5 bytes), or null. */
    fun nearSeenKey(k: String, seen: Collection<String>): String? {
        if (k.length != 12) return null
        val last = k.takeLast(2).toIntOrNull(16) ?: return null
        return seen.filter { it.length == 12 && it != k && it.take(10) == k.take(10) }
            .mapNotNull { s -> s.takeLast(2).toIntOrNull(16)?.let { s to Math.abs(it - last) } }.filter { it.second <= 8 }.minByOrNull { it.second }?.first
    }
    fun nearSeen(k: String, seen: Collection<String>): Boolean = k.length == 12 && seen.any { s -> s.length == 12 && s != k && s.take(10) == k.take(10) &&
        Math.abs((s.takeLast(2).toIntOrNull(16) ?: -99) - (k.takeLast(2).toIntOrNull(16) ?: 99)) <= 8 }

    /**
     * Why [k] (in the network table) was not seen. ping: the state of a monitored check of its MAC / IP ("up" / "down" / other / null = none);
     * fdbRead: the switch / Forti table was read (it sees every port and VLAN); nets: the networks the agent's scan covered.
     */
    fun why(k: String, ip: String, near: Boolean, ping: String?, fdbRead: Boolean, nets: List<LongRange>): String {
        if (near) return W_NEAR
        if (ping == "up" || ping == "slow") return W_UP
        if (ping == "down") return W_DOWN
        if (ping != null) return W_WAIT
        if (fdbRead) return W_SWITCH
        val n = ipN(ip)
        if (n != null && nets.isNotEmpty()) return if (nets.any { n in it }) W_INSCAN else W_OUT
        return W_UNK
    }
    fun whyHe(w: String): String = when (w) {
        W_NEAR -> "\uD83D\uDD0E " + T.t("\u05DB\u05E0\u05E8\u05D0\u05D4 \u05E4\u05E2\u05D9\u05DC \u2013 \u05E0\u05E8\u05D0\u05EA\u05D4 \u05DB\u05EA\u05D5\u05D1\u05EA \u05D0\u05D7\u05E8\u05EA \u05E9\u05DC \u05D0\u05D5\u05EA\u05D5 \u05E0\u05EA\u05D1")
        W_UP -> "\uD83D\uDFE2 " + T.t("\u05E2\u05D5\u05E0\u05D4 \u05DC\u05E4\u05D9\u05E0\u05D2 \u2013 \u05E4\u05E2\u05D9\u05DC; \u05E8\u05E7 \u05D4-MAC \u05E9\u05DC\u05D5 \u05DC\u05D0 \u05E0\u05E8\u05D0\u05D4 (\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9 \u05E0\u05EA\u05D1 / \u05D1\u05E8\u05E9\u05EA \u05D0\u05D7\u05E8\u05EA)")
        W_DOWN -> "\uD83D\uDD34 " + T.t("\u05DC\u05D0 \u05E2\u05D5\u05E0\u05D4 \u05DC\u05E4\u05D9\u05E0\u05D2 \u2013 \u05DB\u05D1\u05D5\u05D9 / \u05DE\u05E0\u05D5\u05EA\u05E7")
        W_WAIT -> "\u26AA " + T.t("\u05D1\u05E0\u05D9\u05D8\u05D5\u05E8, \u05E2\u05D5\u05D3 \u05DC\u05D0 \u05E0\u05D1\u05D3\u05E7")
        W_SWITCH -> "\uD83D\uDD34 " + T.t("\u05DC\u05D0 \u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E1\u05D5\u05D5\u05D9\u05E5' \u2013 \u05DB\u05E0\u05E8\u05D0\u05D4 \u05DB\u05D1\u05D5\u05D9 / \u05DE\u05E0\u05D5\u05EA\u05E7")
        W_INSCAN -> "\uD83D\uDFE0 " + T.t("\u05D1\u05D8\u05D5\u05D5\u05D7 \u05D4\u05E1\u05E8\u05D9\u05E7\u05D4 \u05D5\u05DC\u05D0 \u05E2\u05E0\u05D4 \u2013 \u05DB\u05E0\u05E8\u05D0\u05D4 \u05DB\u05D1\u05D5\u05D9")
        W_OUT -> "\uD83C\uDF10 " + T.t("\u05DE\u05D7\u05D5\u05E5 \u05DC\u05E8\u05E9\u05EA \u05E9\u05DC \u05D4\u05E1\u05D5\u05DB\u05DF \u2013 \u05DC\u05D1\u05D3\u05D5\u05E7 \u05D1\u05E4\u05D9\u05E0\u05D2 \u05D0\u05D5 \u05DC\u05E7\u05E8\u05D5\u05D0 \u05D0\u05EA \u05D4-Forti")
        else -> "\u2754 " + T.t("\u05D0\u05D9\u05DF IP \u05D5\u05D0\u05D9\u05DF \u05E7\u05E8\u05D9\u05D0\u05EA \u05E1\u05D5\u05D5\u05D9\u05E5' \u2013 \u05D0\u05D9 \u05D0\u05E4\u05E9\u05E8 \u05DC\u05D3\u05E2\u05EA \u05DE\u05DB\u05D0\u05DF")
    }
    /** The order the reasons are summed up in: the ones that need action first. */
    val WHY_ORDER = listOf(W_DOWN, W_SWITCH, W_INSCAN, W_OUT, W_UNK, W_WAIT, W_UP, W_NEAR)

    private val MAC_IN_TEXT = Regex("(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}|(?:[0-9A-Fa-f]{4}\\.){2}[0-9A-Fa-f]{4}|(?<![0-9A-Za-z])(?=[0-9]*[A-Fa-f])[0-9A-Fa-f]{12}(?![0-9A-Za-z])")

    /** MAC addresses written anywhere in a client's card -> that client's name. */
    fun macsIn(text: String?): List<String> = MAC_IN_TEXT.findAll(text ?: "").map { key(it.value) }.filter { it.length == 12 }.toList()

    private fun c(v: Any?) = "\"" + (v?.toString() ?: "").replace("\"", "\"\"") + "\""

    fun howHe(h: String): String = when (h) {
        NET -> T.t("\u05D8\u05D1\u05DC\u05EA \u05E8\u05E9\u05EA"); CARD -> T.t("\u05DB\u05E8\u05D8\u05D9\u05E1 \u05DC\u05E7\u05D5\u05D7")
        PROXY -> T.t("\u05E9\u05E2\u05E8 / Proxy-ARP")
        NEAR -> T.t("MAC \u05E9\u05DB\u05DF"); PORT -> T.t("\u05DC\u05E4\u05D9 \u05E4\u05D5\u05E8\u05D8")
        MON -> T.t("\u05D1\u05E0\u05D9\u05D8\u05D5\u05E8"); SCAN -> T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 \u05D1\u05E1\u05E8\u05D9\u05E7\u05D4")
        BEHIND -> T.t("\u05DE\u05D0\u05D7\u05D5\u05E8\u05D9 \u05E0\u05EA\u05D1"); else -> ""
    }

    /** A table for Excel (UTF-8 with BOM): the rows shown, and the registered-but-unseen ones at the end. */
    fun csv(rows: List<Row>, unseen: List<Pair<String, String>>, why: (String) -> String = { "" }, fmt: (Long) -> String): String {
        val sb = StringBuilder("\uFEFF")
        sb.append(listOf("MAC", "IP", T.t("\u05E9\u05DD \u05D1\u05E8\u05E9\u05EA"), T.t("\u05D9\u05E6\u05E8\u05DF"), T.t("\u05D6\u05D9\u05D4\u05D5\u05D9 AI"),
            T.t("\u05D0\u05D9\u05E4\u05D4 \u05E0\u05E8\u05D0\u05D4"), T.t("\u05E0\u05E8\u05D0\u05D4 \u05DC\u05D0\u05D7\u05E8\u05D5\u05E0\u05D4"), T.t("\u05DE\u05D6\u05D5\u05D4\u05D4"),
            T.t("\u05E9\u05DC \u05DE\u05D9"), T.t("\u05DE\u05E7\u05D5\u05E8 \u05D4\u05D6\u05D9\u05D4\u05D5\u05D9"), T.t("MAC \u05D0\u05E7\u05E8\u05D0\u05D9")).joinToString(",") { c(it) }).append("\r\n")
        for (r in rows) sb.append(listOf(r.mac, r.ips.joinToString(" "), r.names.joinToString(" "), r.vendor, r.ai, r.wheres.joinToString(" | "),
            if (r.at > 0) fmt(r.at) else "", if (r.identified) "\u2713" else "\u2717", r.who, howHe(r.how), if (r.random) "\u2713" else "").joinToString(",") { c(it) }).append("\r\n")
        if (unseen.isNotEmpty()) {
            sb.append("\r\n").append(c(T.t("\u05D1\u05D8\u05D1\u05DC\u05EA \u05D4\u05E8\u05E9\u05EA \u05D5\u05DC\u05D0 \u05E0\u05E8\u05D0\u05D5 \u05D1\u05E1\u05E8\u05D9\u05E7\u05D4"))).append("\r\n")
            for ((m, o) in unseen) sb.append(c(m)).append(',').append(c(o)).append(',').append(c(why(key(m)).let { if (it.isEmpty()) "" else whyHe(it) })).append("\r\n")
        }
        return sb.toString()
    }
}
