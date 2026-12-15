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
) {
    val flag: String get() = Countries.flag(countryCode)
    val speedMbps: Double get() = speedBps / 1_000_000.0
    val shortName: String get() = if (custom) name else name.removePrefix("public-vpn-").let { "Server $it" }
}

/** What the user asked to connect to. */
sealed class Target {
    data object Best : Target()
    data class Country(val code: String) : Target()
    data class Single(val serverId: String) : Target()

    fun encode(): String = when (this) {
        Best -> "best"
        is Country -> "country:$code"
        is Single -> "server:$serverId"
    }

    companion object {
        fun decode(s: String?): Target = when {
            s == null -> Best
            s.startsWith("country:") -> Country(s.removePrefix("country:"))
            s.startsWith("server:") -> Single(s.removePrefix("server:"))
            else -> Best
        }
    }
}
