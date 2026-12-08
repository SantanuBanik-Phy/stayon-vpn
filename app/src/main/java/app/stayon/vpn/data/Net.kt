package app.stayon.vpn.data

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Net {
    fun get(url: String, timeoutMs: Int = 12000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "StayOnVPN/1.0")
        c.useCaches = false
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    /** True if the internet really works right now (through the VPN when it is on). */
    suspend fun reachable(): Boolean = withContext(Dispatchers.IO) {
        val urls = listOf("https://www.gstatic.com/generate_204", "https://cp.cloudflare.com/generate_204")
        urls.any { u ->
            runCatching {
                val c = URL(u).openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000; c.useCaches = false
                try { c.responseCode in 200..399 } finally { c.disconnect() }
            }.getOrDefault(false)
        }
    }

    /** Where the internet sees you coming from. Used to verify the exit location. */
    suspend fun ipInfo(): IpInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val o = JSONObject(get("https://ipwho.is/", 8000))
            if (!o.optBoolean("success", true)) null
            else IpInfo(
                ip = o.optString("ip"),
                country = o.optString("country"),
                countryCode = o.optString("country_code"),
                city = o.optString("city"),
                isp = o.optJSONObject("connection")?.optString("isp") ?: "",
            )
        }.getOrNull()
    }
}

/**
 * Free worldwide servers from VPN Gate (University of Tsukuba academic project).
 * Public list: https://www.vpngate.net/api/iphone/
 */
object VpnGate {
    private const val CACHE = "vpngate.json"

    suspend fun fetch(ctx: Context): List<Server.Free> = withContext(Dispatchers.IO) {
        val text = runCatching { Net.get("https://www.vpngate.net/api/iphone/", 20000) }
            .recoverCatching { Net.get("http://www.vpngate.net/api/iphone/", 20000) }
            .getOrThrow()
        val list = parse(text)
        if (list.isNotEmpty()) {
            val arr = JSONArray(); list.forEach { arr.put(it.toJson()) }
            File(ctx.filesDir, CACHE).writeText(arr.toString())
        }
        list
    }

    fun cached(ctx: Context): List<Server.Free> = runCatching {
        val arr = JSONArray(File(ctx.filesDir, CACHE).readText())
        (0 until arr.length()).map { serverFromJson(arr.getJSONObject(it)) as Server.Free }
    }.getOrDefault(emptyList())

    fun parse(csv: String): List<Server.Free> = csv.lineSequence()
        .filter { it.isNotBlank() && !it.startsWith("*") && !it.startsWith("#") }
        .mapNotNull { line ->
            val f = line.split(',')
            if (f.size < 15) return@mapNotNull null
            runCatching {
                val cfg = String(Base64.decode(f[14].trim(), Base64.DEFAULT))
                if (!cfg.contains("remote")) return@runCatching null
                Server.Free(
                    id = "vg-" + f[1],
                    name = f[0],
                    countryCode = f[6].uppercase(),
                    countryName = f[5],
                    ip = f[1],
                    pingMs = f[3].toIntOrNull() ?: 0,
                    speedBps = f[4].toLongOrNull() ?: 0,
                    sessions = f[7].toIntOrNull() ?: 0,
                    score = f[2].toLongOrNull() ?: 0,
                    ovpnConfig = cfg,
                )
            }.getOrNull()
        }
        .toList()
        .sortedByDescending { it.score }

    /** Picks a good server: high speed, low ping, not overloaded. */
    fun fastest(list: List<Server.Free>, countryCode: String? = null): Server.Free? =
        list.filter { countryCode == null || it.countryCode == countryCode }
            .filter { it.pingMs > 0 }
            .maxByOrNull { (it.speedBps / 1_000_000.0) - it.pingMs * 0.3 - it.sessions * 0.5 }
            ?: list.firstOrNull { countryCode == null || it.countryCode == countryCode }
}
