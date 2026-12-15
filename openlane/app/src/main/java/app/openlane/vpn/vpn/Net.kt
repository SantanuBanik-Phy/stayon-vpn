package app.openlane.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

/** Helpers for reaching the real (non-VPN) network while the tunnel is being rebuilt. */
object Net {
    fun underlying(context: Context): Network? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        return cm.allNetworks.firstOrNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@firstOrNull false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private val IPV4 = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    fun isIp(host: String) = IPV4.matches(host) || host.contains(':')

    /** Resolves a hostname outside the VPN (so it works even while the kill switch holds traffic). */
    fun resolve(context: Context, host: String): String? {
        if (isIp(host)) return host
        val net = underlying(context)
        val addrs: Array<InetAddress> = runCatching { net?.getAllByName(host) }.getOrNull()
            ?: runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: return null
        return (addrs.firstOrNull { it is Inet4Address } ?: addrs.firstOrNull())?.hostAddress
    }

    fun maskToPrefix(mask: String): Int? {
        val parts = mask.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return null
        var bits = 0
        for (p in parts) bits += Integer.bitCount(p and 0xff)
        return bits
    }

    /** Clears host bits, because VpnService.Builder.addRoute rejects addresses that have them. */
    fun network(address: String, prefix: Int): String? = runCatching {
        val bytes = InetAddress.getByName(address).address
        var remaining = prefix
        for (i in bytes.indices) {
            val keep = remaining.coerceIn(0, 8)
            val mask = if (keep == 0) 0 else (0xff shl (8 - keep)) and 0xff
            bytes[i] = (bytes[i].toInt() and mask).toByte()
            remaining -= keep
        }
        InetAddress.getByAddress(bytes).hostAddress
    }.getOrNull()
}
