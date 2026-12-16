package app.openlane.vpn.data

import android.content.Context
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * WireGuard profiles the person imported, such as the .conf files Proton gives every account (free and
 * paid) under account.protonvpn.com → Downloads → WireGuard configuration.
 *
 * Each file holds a private key, so it is stored only in encrypted form (SecretBox: a Keystore key that
 * can't leave the phone) and decrypted into memory when the app starts. Nothing is ever logged.
 */
object WgProfiles {
    private lateinit var dir: File
    private val _servers = MutableStateFlow<List<Server>>(emptyList())
    val servers: StateFlow<List<Server>> = _servers.asStateFlow()

    /** Live ping (ms) to each profile's server, by id. */
    private val _ping = MutableStateFlow<Map<String, Int>>(emptyMap())
    val ping: StateFlow<Map<String, Int>> = _ping.asStateFlow()

    fun init(context: Context) {
        dir = File(context.noBackupFilesDir, "wg").apply { mkdirs() }
        load()
    }

    private fun indexFile() = File(dir, "index.json")

    private fun load() {
        val arr = runCatching { JSONArray(indexFile().readText()) }.getOrNull() ?: JSONArray()
        val list = ArrayList<Server>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            val text = SecretBox.open(runCatching { File(dir, "$id.sealed").readText() }.getOrNull()) ?: continue
            val info = inspect(text) ?: continue
            list += toServer(id, o.optString("name").ifBlank { info.name }, info, text)
        }
        _servers.value = list
    }

    private fun save() {
        val arr = JSONArray()
        _servers.value.forEach { s -> arr.put(JSONObject().put("id", s.id.removePrefix("wg:")).put("name", s.name)) }
        indexFile().writeText(arr.toString())
    }

    /** What a profile looks like, read from its text without keeping the key anywhere new. */
    data class Info(val name: String, val host: String, val port: Int, val countryCode: String, val address: String, val proton: Boolean)

    /** Parses a wg-quick file. Returns null when it isn't a usable WireGuard profile. */
    fun inspect(text: String, fileName: String? = null): Info? {
        val cfg = runCatching { Config.parse(text.byteInputStream()) }.getOrNull() ?: return null
        val peer = cfg.peers.firstOrNull() ?: return null
        val ep = peer.endpoint.orElse(null) ?: return null
        // Proton writes the server under [Peer] as a comment, e.g. "# NL-FREE#123" or "# US-NY#45".
        val peerComment = Regex("""(?ms)^\s*\[Peer\]\s*$(.*?)(^\s*\[|\z)""").find(text)?.groupValues?.get(1)
            ?.lineSequence()?.map { it.trim() }?.firstOrNull { it.startsWith("#") }?.removePrefix("#")?.trim()?.takeIf { it.isNotBlank() }
        val file = fileName?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
        val cc = listOfNotNull(peerComment, file).firstNotNullOfOrNull { s ->
            Regex("""(?:^|[^A-Za-z])([A-Z]{2})(?:-[A-Z0-9]+)?#\d+""").find(s)?.groupValues?.get(1)
                ?: Regex("""(?:^|[-_ ])([A-Za-z]{2})[-_](?:FREE[-_#]?|[A-Za-z]{2,3}[-_#]?)?\d+""").find(s)?.groupValues?.get(1)
        }?.uppercase(Locale.ROOT)?.takeIf { code -> code.length == 2 && Locale.getISOCountries().contains(code) }
            ?.let { if (it == "UK") "GB" else it }
        val proton = peerComment?.let { Regex("""^[A-Z]{2}(-[A-Z0-9]+)*#\d+$""").matches(it) } == true ||
            cfg.`interface`.dnsServers.any { it.hostAddress == "10.2.0.1" }
        val name = (peerComment ?: file ?: ep.host).take(40)
        val addr = cfg.`interface`.addresses.firstOrNull { it.address is java.net.Inet4Address }?.address?.hostAddress
            ?: cfg.`interface`.addresses.firstOrNull()?.address?.hostAddress ?: ""
        return Info(name, ep.host, ep.port, cc ?: "", addr, proton)
    }

    private fun toServer(id: String, name: String, info: Info, text: String) = Server(
        id = "wg:$id", name = name, ip = info.host, port = info.port, proto = Proto.UDP,
        countryCode = info.countryCode,
        countryName = if (info.countryCode.isNotBlank()) Countries.name(info.countryCode) else "WireGuard",
        operator = if (info.proton) "Proton VPN" else "",
        config = text, wg = true,
    )

    /** Saves a profile, encrypted. Returns the new server, or an error message. */
    fun add(text: String, name: String, fileName: String? = null): Result<Server> {
        val info = inspect(text, fileName) ?: return Result.failure(IllegalArgumentException("That isn't a WireGuard profile."))
        val sealed = SecretBox.seal(text) ?: return Result.failure(IllegalStateException("This phone couldn't encrypt the profile, so it wasn't saved."))
        val id = UUID.randomUUID().toString().take(12)
        File(dir, "$id.sealed").writeText(sealed)
        val s = toServer(id, name.trim().ifBlank { info.name }.take(40), info, text)
        _servers.value = _servers.value + s
        save()
        return Result.success(s)
    }

    fun remove(serverId: String) {
        File(dir, serverId.removePrefix("wg:") + ".sealed").delete()
        _servers.value = _servers.value.filterNot { it.id == serverId }
        save()
    }

    fun byId(id: String): Server? = _servers.value.firstOrNull { it.id == id }

    val any: Boolean get() = _servers.value.isNotEmpty()

    /**
     * Profiles to try first for [target]: the picked one (then the others as backups), or, for a Proton
     * target, the profiles in that country (all of them for "fastest"). Empty for the free servers.
     */
    fun forTarget(target: Target): List<Server> {
        val all = _servers.value
        return when (target) {
            is Target.Single -> if (!target.serverId.startsWith("wg:")) emptyList()
                else all.filter { it.id == target.serverId } + all.filter { it.id != target.serverId }
                    .sortedBy { _ping.value[it.id] ?: Int.MAX_VALUE }
            is Target.Proton -> all.filter { target.code == null || it.countryCode == target.code }
            else -> emptyList()
        }
    }

    /** The profile after [id], for "Next server". */
    fun nextAfter(id: String): Server? {
        val all = _servers.value
        if (all.size < 2) return null
        val i = all.indexOfFirst { it.id == id }
        return all[(i + 1).mod(all.size)]
    }

    /** Pings each profile's server (TCP 443 answers on Proton's servers) and sorts the quickest first. */
    suspend fun sortByPing(list: List<Server>): List<Server> = coroutineScope {
        val res = list.map { s -> async(Dispatchers.IO) { s.id to ServerRepository.tcpPing(s.ip, 443, 1500) } }.awaitAll()
        val map = _ping.value.toMutableMap()
        res.forEach { (id, ms) -> if (ms != null) map[id] = ms else map.remove(id) }
        _ping.value = map
        list.sortedBy { map[it.id] ?: Int.MAX_VALUE }
    }

    suspend fun measure() { sortByPing(_servers.value) }

    /**
     * The profile as WireGuard should run it: the person's split tunnelling and DNS choice applied.
     * Openlane itself always stays inside the tunnel, so its location check sees the VPN.
     */
    fun runConfig(text: String, splitMode: SplitMode, apps: Set<String>, dns: List<String>, self: String): Config {
        val out = StringBuilder()
        var section = ""
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.lowercase(Locale.ROOT)
                out.append(raw).append('\n')
                if (section == "[interface]") {
                    when (splitMode) {
                        SplitMode.EXCLUDE -> apps.filter { it != self }.takeIf { it.isNotEmpty() }
                            ?.let { out.append("ExcludedApplications = ").append(it.joinToString(", ")).append('\n') }
                        SplitMode.INCLUDE -> if (apps.isNotEmpty())
                            out.append("IncludedApplications = ").append((apps + self).joinToString(", ")).append('\n')
                        SplitMode.OFF -> Unit
                    }
                    if (dns.isNotEmpty()) out.append("DNS = ").append(dns.joinToString(", ")).append('\n')
                }
                continue
            }
            val key = line.substringBefore('=').trim().lowercase(Locale.ROOT)
            if (section == "[interface]" && (key == "excludedapplications" || key == "includedapplications" || (dns.isNotEmpty() && key == "dns"))) continue
            out.append(raw).append('\n')
        }
        var cfg = Config.parse(out.toString().byteInputStream())
        if (cfg.`interface`.dnsServers.isEmpty()) {
            // No DNS in the file: use Cloudflare inside the tunnel rather than leak lookups to the network.
            cfg = Config.parse((out.toString().replaceFirst(Regex("(?im)^\\s*\\[Interface\\]\\s*$"), "[Interface]\nDNS = 1.1.1.1"))
                .byteInputStream())
        }
        return cfg
    }
}
