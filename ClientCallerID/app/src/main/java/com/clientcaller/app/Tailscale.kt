package com.clientcaller.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri

/**
 * \uD83D\uDD10 Tailscale from the monitoring screen: connect when the screen opens, disconnect when it is left.
 * The Tailscale app (com.tailscale.ipn) takes the broadcasts CONNECT_VPN / DISCONNECT_VPN on its IPNReceiver (the same ones Tasker uses).
 * A VPN that was already on before the screen opened is left on when leaving (it was not ours to turn off).
 */
object Tailscale {
    const val PKG = "com.tailscale.ipn"
    private const val RECV = "com.tailscale.ipn.IPNReceiver"
    private fun p(c: Context) = c.getSharedPreferences("mon", Context.MODE_PRIVATE)

    fun installed(c: Context): Boolean = try { c.packageManager.getPackageInfo(PKG, 0); true } catch (e: Exception) { false }
    /** connect when the monitoring opens (default: on) */
    fun auto(c: Context) = p(c).getBoolean("ts_auto", true)
    fun setAuto(c: Context, v: Boolean) = p(c).edit().putBoolean("ts_auto", v).apply()
    /**
     * The agents (sites "pc:<name>") whose monitoring needs Tailscale. Not chosen yet = every agent with "\u05D2\u05E0\u05D9\u05DD" in its name.
     * "All agents" (site "") never connects.
     */
    fun sites(c: Context): Set<String>? = p(c).getStringSet("ts_sites", null)?.toSet()
    fun setSites(c: Context, v: Set<String>) = p(c).edit().putStringSet("ts_sites", v.toSet()).apply()
    fun wanted(c: Context, site: String): Boolean {
        if (site.isEmpty()) return false
        val set = sites(c) ?: return site.contains("\u05D2\u05E0\u05D9\u05DD")
        return site in set
    }
    /**
     * Is the address inside one of this phone's own networks (the Wi-Fi it is on now)? Such a site is reached directly,
     * so Tailscale is not switched on for it. Tailscale's own interface (100.64.0.0/10) does not count.
     */
    fun sameNet(host: String): Boolean = try {
        val p = host.trim().split(".").map { it.toIntOrNull() ?: -1 }
        if (p.size != 4 || p.any { it !in 0..255 }) false
        else {
            val h = (p[0].toLong() shl 24) or (p[1].toLong() shl 16) or (p[2].toLong() shl 8) or p[3].toLong()
            java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.flatMap { it.interfaceAddresses }.any { ia ->
                val b = (ia.address as? java.net.Inet4Address)?.address
                val len = ia.networkPrefixLength.toInt()
                if (b == null || len !in 1..32) false
                else {
                    val ip = ((b[0].toLong() and 255) shl 24) or ((b[1].toLong() and 255) shl 16) or ((b[2].toLong() and 255) shl 8) or (b[3].toLong() and 255)
                    val mask = (0xFFFFFFFFL shl (32 - len)) and 0xFFFFFFFFL
                    (ip and 0xFFC00000L) != 0x64400000L && (h and mask) == (ip and mask)
                }
            }
        }
    } catch (e: Exception) { Err.log(e); false }

    /** disconnect when leaving the monitoring (default: on) */
    fun autoOff(c: Context) = p(c).getBoolean("ts_off", true)
    fun setAutoOff(c: Context, v: Boolean) = p(c).edit().putBoolean("ts_off", v).apply()

    /** a VPN is active on the phone now (Tailscale is the VPN in this case) */
    fun vpnOn(c: Context): Boolean = try {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    } catch (e: Exception) { false }

    fun connect(c: Context) = send(c, "com.tailscale.ipn.CONNECT_VPN")
    fun disconnect(c: Context) = send(c, "com.tailscale.ipn.DISCONNECT_VPN")
    private fun send(c: Context, action: String): Boolean = try {
        c.sendBroadcast(Intent(action).setClassName(PKG, RECV)); true
    } catch (e: Exception) { false }

    fun open(c: Context) {
        try { c.packageManager.getLaunchIntentForPackage(PKG)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } } catch (e: Exception) { Err.log(e) }
        install(c)
    }
    fun install(c: Context) {
        try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$PKG")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (x: Exception) { Err.log(x) } }
    }

    /** follows VPNs coming up / going down; cb(on) on any change. Returns the unregister. */
    fun watch(c: Context, cb: (Boolean) -> Unit): () -> Unit {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val req = android.net.NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        val call = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: Network) { cb(true) }
            override fun onLost(n: Network) { cb(vpnOn(c)) }
        }
        val stop: () -> Unit = { try { cm.unregisterNetworkCallback(call) } catch (e: Exception) { Err.log(e) } }
        return try { cm.registerNetworkCallback(req, call); stop } catch (e: Exception) { {} }
    }
}
