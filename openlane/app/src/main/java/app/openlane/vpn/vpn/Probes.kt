package app.openlane.vpn.vpn

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Network checks: where traffic really exits, whether the internet works, and how fast it is. */
object Probes {
    private fun get(url: String, timeoutMs: Int = 5000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.useCaches = false
        c.setRequestProperty("User-Agent", "OpenlaneVPN")
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** Looks up the public IP and its location. Tries two free services. */
    fun exitInfo(expectedCountry: String?): ExitInfo? {
        val tries = listOf<() -> ExitInfo?>(
            {
                val o = JSONObject(get("https://ipwho.is/"))
                if (!o.optBoolean("success", true)) null
                else ExitInfo(
                    ip = o.optString("ip"),
                    countryCode = o.optString("country_code"),
                    country = o.optString("country"),
                    city = o.optString("city"),
                    isp = o.optJSONObject("connection")?.optString("isp").orEmpty(),
                    matches = null,
                )
            },
            {
                val o = JSONObject(get("https://ipinfo.io/json"))
                ExitInfo(
                    ip = o.optString("ip"),
                    countryCode = o.optString("country"),
                    country = app.openlane.vpn.data.Countries.name(o.optString("country"), o.optString("country")),
                    city = o.optString("city"),
                    isp = o.optString("org"),
                    matches = null,
                )
            },
        )
        for (t in tries) {
            val info = runCatching { t() }.getOrNull() ?: continue
            if (info.ip.isBlank()) continue
            val match = expectedCountry?.takeIf { it.length == 2 }?.let { it.equals(info.countryCode, ignoreCase = true) }
            return info.copy(matches = match)
        }
        return null
    }

    /** True if a small request gets through. Used to spot "connected but nothing loads". */
    fun internetWorks(): Boolean {
        val urls = listOf("https://connectivitycheck.gstatic.com/generate_204", "https://cp.cloudflare.com/generate_204")
        for (u in urls) {
            try {
                val c = URL(u).openConnection() as HttpURLConnection
                c.connectTimeout = 7000
                c.readTimeout = 7000
                c.useCaches = false
                try {
                    if (c.responseCode in 200..399) return true
                } finally {
                    c.disconnect()
                }
            } catch (_: Exception) {
            }
        }
        return false
    }
}
