package app.openlane.vpn.data

enum class Proto { TCP, UDP }

/** One place you can connect to: a VPN Gate volunteer server or a profile you imported. */
data class Server(
    val id: String,
    val name: String,
    val ip: String,
    val port: Int,
    val proto: Proto,
    val countryCode: String,
    val countryName: String,
    val score: Long = 0,
    val pingMs: Int = 0,
    val speedBps: Long = 0,
    val sessions: Int = 0,
    val uptimeMs: Long = 0,
    val operator: String = "",
    val config: String,
    val custom: Boolean = false,
    val username: String? = null,
    val password: String? = null,
    /** When this server was last listed or confirmed alive (0 for imported profiles). */
    val lastSeen: Long = 0,
    /** A Proton VPN free server (needs the person's own Proton login). */
    val proton: Boolean = false,
    val city: String = "",
    /** A Proton server for paid plans only (Plus, Unlimited...). */
    val protonPaid: Boolean = false,
    /** A WireGuard profile the person imported (config holds the decrypted wg-quick text, in memory only). */
    val wg: Boolean = false,
) {
    val flag: String get() = Countries.flag(countryCode)
    val speedMbps: Double get() = speedBps / 1_000_000.0
    val shortName: String get() = when {
        custom || wg -> name
        proton -> "Proton " + name.replace("-FREE", "")
        else -> name.removePrefix("public-vpn-").let { "Server $it" }
    }
}

/** What the user asked to connect to. */
sealed class Target {
    data object Best : Target()
    data class Country(val code: String) : Target()
    data class Single(val serverId: String) : Target()
    /** Proton VPN servers (free, or every country with a paid login): fastest in [code], or fastest anywhere when null. */
    data class Proton(val code: String?) : Target()

    val isProton: Boolean get() = this is Proton || (this is Single && (serverId.startsWith("pv:") || serverId.startsWith("wg:")))

    fun encode(): String = when (this) {
        Best -> "best"
        is Country -> "country:$code"
        is Single -> "server:$serverId"
        is Proton -> if (code == null) "proton" else "proton:$code"
    }

    companion object {
        fun decode(s: String?): Target = when {
            s == null -> Best
            s == "proton" -> Proton(null)
            s.startsWith("proton:") -> Proton(s.removePrefix("proton:"))
            s.startsWith("country:") -> Country(s.removePrefix("country:"))
            s.startsWith("server:") -> Single(s.removePrefix("server:"))
            else -> Best
        }
    }
}
