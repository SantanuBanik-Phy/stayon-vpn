package app.stayon.vpn.data

import org.json.JSONObject

/** A server the app can connect to. */
sealed class Server {
    abstract val id: String
    abstract val name: String
    abstract val countryCode: String

    /** Your own WireGuard server (for example the free Oracle Cloud one). */
    data class Personal(
        override val id: String,
        override val name: String,
        override val countryCode: String,
        val wgConfig: String,
    ) : Server()

    /** A free volunteer server from the VPN Gate academic project (OpenVPN). */
    data class Free(
        override val id: String,
        override val name: String,
        override val countryCode: String,
        val countryName: String,
        val ip: String,
        val pingMs: Int,
        val speedBps: Long,
        val sessions: Int,
        val score: Long,
        val ovpnConfig: String,
    ) : Server()
}

fun Server.toJson(): JSONObject = JSONObject().apply {
    put("id", id); put("name", name); put("cc", countryCode)
    when (val s = this@toJson) {
        is Server.Personal -> { put("type", "wg"); put("cfg", s.wgConfig) }
        is Server.Free -> {
            put("type", "ovpn"); put("country", s.countryName); put("ip", s.ip)
            put("ping", s.pingMs); put("speed", s.speedBps); put("sessions", s.sessions)
            put("score", s.score); put("cfg", s.ovpnConfig)
        }
    }
}

fun serverFromJson(o: JSONObject): Server = when (o.getString("type")) {
    "wg" -> Server.Personal(o.getString("id"), o.getString("name"), o.optString("cc", ""), o.getString("cfg"))
    else -> Server.Free(
        o.getString("id"), o.getString("name"), o.optString("cc", ""), o.optString("country", ""),
        o.optString("ip", ""), o.optInt("ping", 0), o.optLong("speed", 0), o.optInt("sessions", 0),
        o.optLong("score", 0), o.getString("cfg"),
    )
}

/** "US" -> 🇺🇸 */
fun flagOf(cc: String): String {
    if (cc.length != 2) return "🌐"
    val up = cc.uppercase()
    if (!up.all { it in 'A'..'Z' }) return "🌐"
    return String(Character.toChars(0x1F1E6 + (up[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (up[1] - 'A')))
}

data class IpInfo(val ip: String, val country: String, val countryCode: String, val city: String, val isp: String)
