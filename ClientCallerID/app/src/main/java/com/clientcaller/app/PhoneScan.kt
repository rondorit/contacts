package com.clientcaller.app

import android.content.Context
import android.net.wifi.WifiManager
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * A network scan run by the phone itself, on the Wi-Fi it is connected to (at a client's site, with no agent PC there):
 * every address of the phone's network (by its real subnet mask) or of ranges the user chose, who answers (ping, or any TCP answer), the open common ports, the device's name and
 * web page title, and the Switcher devices' own broadcasts. The result has the same shape as the Windows agent's scan
 * (orgs/{org}/monScans/{pc}), so the server identifies the devices the same way. Android gives no MAC addresses.
 */
object PhoneScan {
    val PORTS = listOf(21, 22, 23, 53, 80, 443, 445, 554, 3389, 5000, 5001, 8000, 8080, 8291, 8443, 9100, 37777)
    private val SW_PORTS = listOf(20002, 20003, 10002, 10003)
    private const val SW_GROUP = "239.145.145.145"
    private val SW_MODELS = mapOf("030f" to "Switcher Mini", "01a8" to "Switcher Power Plug", "030b" to "Switcher Touch", "01a7" to "Switcher V2", "01a1" to "Switcher V2",
        "0317" to "Switcher V4", "0e01" to "Switcher Breeze", "0c01" to "Switcher Runner", "0c02" to "Switcher Runner Mini", "0f01" to "Switcher Runner S11",
        "0f02" to "Switcher Runner S12", "0f04" to "Switcher Light SL01", "0f07" to "Switcher Light SL01 Mini", "0f05" to "Switcher Light SL02",
        "0f08" to "Switcher Light SL02 Mini", "0f06" to "Switcher Light SL03", "031f" to "Switcher Heater")

    /** Address ranges: "10.0.0.0/16", "10.0.1.1-10.0.3.254", "10.0.1.1-254", "10.0.5.7"; several separated by , ; or spaces. */
    object Ranges {
        const val MAX = 65536L
        fun ip2n(s: String): Long {
            val p = s.trim().split(".")
            if (p.size != 4) return -1
            var n = 0L
            for (x in p) { val v = x.toIntOrNull() ?: return -1; if (v !in 0..255) return -1; n = n * 256 + v }
            return n
        }
        fun n2ip(n: Long) = "${(n shr 24) and 255}.${(n shr 16) and 255}.${(n shr 8) and 255}.${n and 255}"
        /** a.b.c.d/bits -> the usable hosts (no network / broadcast address) */
        fun cidr(c: String): LongRange? {
            val ip = c.substringBefore('/'); val bits = c.substringAfter('/', "").toIntOrNull() ?: return null
            val n = ip2n(ip); if (n < 0 || bits !in 8..32) return null
            val size = 1L shl (32 - bits); val net = n / size * size
            return if (bits >= 31) net..(net + size - 1) else (net + 1)..(net + size - 2)
        }
        fun label(r: LongRange, bits: Int) = n2ip(r.first - 1) + "/" + bits
        /** The text -> ranges with their labels, or an error (Hebrew). */
        fun parse(text: String): Pair<List<Pair<LongRange, String>>, String?> {
            val out = mutableListOf<Pair<LongRange, String>>()
            for (t in text.split(Regex("[\\s,;]+")).filter { it.isNotBlank() }) {
                val r: LongRange? = when {
                    t.contains("/") -> cidr(t)
                    t.contains("-") -> {
                        val a = ip2n(t.substringBefore('-')); val bs = t.substringAfter('-').trim()
                        val b = if (bs.matches(Regex("\\d{1,3}"))) (if (a >= 0) a / 256 * 256 + bs.toLong() else -1) else ip2n(bs)
                        if (a >= 0 && b >= a) a..b else null
                    }
                    else -> { val a = ip2n(t); if (a >= 0) a..a else null }
                }
                if (r == null) return emptyList<Pair<LongRange, String>>() to "\u05D8\u05D5\u05D5\u05D7 \u05DC\u05D0 \u05EA\u05E7\u05D9\u05DF: $t"
                out += r to t
            }
            val total = out.sumOf { it.first.last - it.first.first + 1 }
            if (total > MAX) return emptyList<Pair<LongRange, String>>() to "\u05D4\u05D8\u05D5\u05D5\u05D7 \u05D2\u05D3\u05D5\u05DC \u05DE\u05D3\u05D9 ($total \u05DB\u05EA\u05D5\u05D1\u05D5\u05EA) \u2013 \u05E2\u05D3 65,536 (/16) \u05D1\u05E1\u05E8\u05D9\u05E7\u05D4 \u05D0\u05D7\u05EA"
            return out to null
        }
    }

    /** The phone's network by its real mask ("10.0.0.0/22"); a huge one: its /16. */
    fun ownNet(): Pair<LongRange, String>? {
        val w = wifi() ?: return null
        var bits = 24
        try { for (ia in w.second.interfaceAddresses) if (ia.address is Inet4Address && ia.address.hostAddress == w.first) bits = ia.networkPrefixLength.toInt() } catch (e: Exception) { Err.log(e) }
        if (bits !in 8..30) bits = 24
        if (bits < 16) bits = 16
        val r = Ranges.cidr(w.first + "/" + bits) ?: return null
        return r to Ranges.label(r, bits)
    }

    @Volatile
    var running = false
        private set

    class Result(val data: Map<String, Any>?, val error: String?)

    /** The phone's Wi-Fi (or wired) address and its interface; never the cellular network. */
    fun wifi(): Pair<String, NetworkInterface>? {
        try {
            val ifs = NetworkInterface.getNetworkInterfaces() ?: return null
            var other: Pair<String, NetworkInterface>? = null
            while (ifs.hasMoreElements()) {
                val ni = ifs.nextElement()
                if (!ni.isUp || ni.isLoopback) continue
                val nm = ni.name ?: ""
                if (!nm.startsWith("wlan") && !nm.startsWith("eth")) continue
                val ads = ni.inetAddresses
                while (ads.hasMoreElements()) {
                    val a = ads.nextElement()
                    if (a is Inet4Address && a.isSiteLocalAddress) {
                        val ip = a.hostAddress ?: continue
                        if (nm.startsWith("wlan")) return ip to ni
                        if (other == null) other = ip to ni
                    }
                }
            }
            return other
        } catch (e: Exception) {
            return null
        }
    }

    /** A guess of what it is, from the open ports (as in the Windows agent). */
    fun guessKind(p: List<Int>): String = when {
        8291 in p -> "router"
        9100 in p -> "printer"
        37777 in p || 554 in p || 8000 in p -> if (445 in p) "server" else "camera"
        5000 in p || 5001 in p -> "server"
        3389 in p || 445 in p -> "pc"
        53 in p -> "router"
        else -> "other"
    }

    private fun ping(ip: String): Long {
        return try {
            val t0 = System.currentTimeMillis()
            val pr = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", ip).redirectErrorStream(true).start()
            val out = pr.inputStream.bufferedReader().use { it.readText() }
            if (!pr.waitFor(3, TimeUnit.SECONDS)) pr.destroy()
            if (!Regex("ttl[=:]", RegexOption.IGNORE_CASE).containsMatchIn(out)) -1L
            else Regex("time[=<]\\s*(\\d+)").find(out)?.groupValues?.get(1)?.toLongOrNull() ?: (System.currentTimeMillis() - t0)
        } catch (e: Exception) {
            -1L
        }
    }

    /** 1 = open, 0 = refused (the host is there), -1 = no answer. */
    private fun tcp(ip: String, port: Int, timeout: Int): Int {
        val s = Socket()
        return try {
            s.connect(InetSocketAddress(ip, port), timeout); 1
        } catch (e: ConnectException) {
            if ((e.message ?: "").contains("refused", true)) 0 else -1
        } catch (e: Exception) {
            -1
        } finally {
            try { s.close() } catch (e: Exception) { Err.log(e) }
        }
    }

    /** The device's web page over plain HTTP: title, Server header, login realm, redirect (its "fingerprint" for the identification). */
    private fun http(ip: String, port: Int): Map<String, Any>? {
        val s = Socket()
        return try {
            s.connect(InetSocketAddress(ip, port), 2000)
            s.soTimeout = 2500
            s.getOutputStream().write("GET / HTTP/1.0\r\nHost: $ip\r\nUser-Agent: Mozilla/5.0 (OnIT scan)\r\nAccept: */*\r\n\r\n".toByteArray())
            val buf = ByteArray(20000)
            var n = 0
            val ins = s.getInputStream()
            try {
                while (n < buf.size) { val r = ins.read(buf, n, buf.size - n); if (r <= 0) break; n += r }
            } catch (e: Exception) { Err.log(e) }
            if (n <= 0) return null
            val txt = String(buf, 0, n, Charsets.UTF_8)
            val head = txt.substringBefore("\r\n\r\n")
            fun hdr(k: String) = Regex("(?im)^$k:\\s*(.+)$").find(head)?.groupValues?.get(1)?.trim()?.take(100) ?: ""
            val title = Regex("(?is)<title[^>]*>([^<]{0,150})").find(txt)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim() ?: ""
            val status = Regex("^HTTP/\\S+\\s+(\\d+)").find(head)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val m = hashMapOf<String, Any>("port" to port, "status" to status, "server" to hdr("Server").take(80), "title" to title,
                "realm" to hdr("WWW-Authenticate").take(80), "loc" to hdr("Location"))
            if (title.isEmpty() && (m["server"] as String).isEmpty() && (m["realm"] as String).isEmpty()) null else m
        } catch (e: Exception) {
            null
        } finally {
            try { s.close() } catch (e: Exception) { Err.log(e) }
        }
    }

    private fun hex(b: ByteArray, from: Int, to: Int): String = (from until to).joinToString("") { "%02x".format(b[it].toInt() and 0xff) }

    /** Listens to the Switcher devices' status packets (broadcast, and the multicast group of newer firmware) until [stop]. */
    private fun switcher(ni: NetworkInterface, found: ConcurrentHashMap<String, Map<String, Any>>, stop: () -> Boolean): List<Thread> =
        SW_PORTS.map { port ->
            Thread {
                var sock: DatagramSocket? = null
                try {
                    sock = if (port < 20000) MulticastSocket(null as java.net.SocketAddress?).also {
                        it.reuseAddress = true
                        it.bind(InetSocketAddress(port))
                        try { it.joinGroup(InetSocketAddress(InetAddress.getByName(SW_GROUP), port), ni) } catch (e: Exception) { Err.log(e) }
                    } else DatagramSocket(null as java.net.SocketAddress?).also { it.reuseAddress = true; it.bind(InetSocketAddress(port)) }
                    sock.soTimeout = 1000
                    val buf = ByteArray(1024)
                    while (!stop()) {
                        val p = DatagramPacket(buf, buf.size)
                        try { sock.receive(p) } catch (e: Exception) { continue }
                        val b = p.data
                        if (p.length < 76 || b[0] != 0xfe.toByte() || b[1] != 0xf0.toByte()) continue
                        val name = String(b, 42, 32, Charsets.UTF_8).substringBefore('\u0000').trim()
                        val ip = p.address?.hostAddress ?: continue
                        found[ip] = hashMapOf("name" to name, "id" to hex(b, 18, 21), "model" to (SW_MODELS[hex(b, 74, 76)] ?: "Switcher"))
                    }
                } catch (e: Exception) {
                } finally {
                    try { sock?.close() } catch (e: Exception) { Err.log(e) }
                }
            }.also { it.isDaemon = true; it.start() }
        }

    /** Runs the scan (call it off the main thread). [progress]: stage ("ping" / "ports"), done, total, found. */
    fun run(ctx: Context, pc: String, targets: String, progress: (String, Int, Int, Int) -> Unit): Result {
        if (running) return Result(null, "busy")
        val w = wifi() ?: return Result(null, "wifi")
        val (parsed, err) = Ranges.parse(targets)
        if (err != null) return Result(null, err)
        val ranges = if (parsed.isNotEmpty()) parsed else listOfNotNull(ownNet())
        if (ranges.isEmpty()) return Result(null, "wifi")
        fun inRange(ip: String): Boolean { val x = Ranges.ip2n(ip); return ranges.any { x in it.first } }
        running = true
        val me = w.first
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        val sw = ConcurrentHashMap<String, Map<String, Any>>()
        val lock = try {
            (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("onit-scan").also { it.setReferenceCounted(false); it.acquire() }
        } catch (e: Exception) { null }
        switcher(w.second, sw) { done.get() }
        val all = LinkedHashSet<Long>().also { set -> ranges.forEach { r -> for (x in r.first) set.add(x) } }.map { Ranges.n2ip(it) }
        val big = all.size > 1024
        val pool = Executors.newFixedThreadPool(if (big) 96 else 48)
        try {
            // 1. who is there: ping, or any TCP answer (open / refused) for devices that do not answer ping
            val alive = ConcurrentHashMap<String, Long>()
            val noPing = ConcurrentHashMap.newKeySet<String>()
            val cnt = AtomicInteger(0)
            val ips = all
            ips.map { ip ->
                pool.submit(Runnable {
                    val ms = ping(ip)
                    if (ms >= 0) alive[ip] = ms
                    else if (listOf(80, 443, 22, 445).any { tcp(ip, it, 350) >= 0 }) { alive[ip] = 0L; noPing.add(ip) }
                    val n = cnt.incrementAndGet()
                    if (n % (if (big) 128 else 16) == 0) progress("ping", n, ips.size, alive.size)
                })
            }.forEach { try { it.get(if (big) 600L else 30L, TimeUnit.SECONDS) } catch (e: Exception) { Err.log(e) } }
            for (ip in sw.keys) if (inRange(ip) && !alive.containsKey(ip)) { alive[ip] = 0L; noPing.add(ip) }
            // 2. each one's open ports, name and web page
            val list = alive.keys.sortedBy { Ranges.ip2n(it) }
            val hosts = ConcurrentHashMap<String, Map<String, Any>>()
            val k = AtomicInteger(0)
            val names = Executors.newCachedThreadPool()
            list.map { ip ->
                pool.submit(Runnable {
                    val open = PORTS.filter { tcp(ip, it, 700) == 1 }
                    val name = try {
                        names.submit(java.util.concurrent.Callable<String> { InetAddress.getByName(ip).canonicalHostName }).get(1500, TimeUnit.MILLISECONDS).let { if (it == ip) "" else it }
                    } catch (e: Exception) { "" }
                    val fp = HashMap<String, Any>()
                    for (p in listOf(80, 8080, 8000)) if (p in open) { val h = http(ip, p); if (h != null) { fp["http"] = h; break } }
                    val s = sw[ip]
                    val m = hashMapOf<String, Any>("ip" to ip, "name" to ((s?.get("name") as? String)?.ifEmpty { null } ?: name), "mac" to "", "ping" to !noPing.contains(ip),
                        "ms" to (alive[ip] ?: 0L), "ports" to open, "kind" to guessKind(open), "me" to (ip == me), "fp" to fp)
                    if (s != null) m["switcher"] = s
                    hosts[ip] = m
                    progress("ports", k.incrementAndGet(), list.size, list.size)
                })
            }.forEach { try { it.get(60, TimeUnit.SECONDS) } catch (e: Exception) { Err.log(e) } }
            names.shutdownNow()
            return Result(hashMapOf("at" to System.currentTimeMillis(), "pc" to pc, "phone" to true, "nets" to ranges.map { it.second },
                "hosts" to list.mapNotNull { hosts[it] }, "ports" to PORTS), null)
        } catch (e: Exception) {
            return Result(null, e.message ?: "error")
        } finally {
            done.set(true)
            pool.shutdownNow()
            try { lock?.release() } catch (e: Exception) { Err.log(e) }
            running = false
        }
    }
}
