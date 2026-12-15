package app.openlane.vpn.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** .ovpn profiles the user imported (their own server, Proton free, a friend's server...). */
object CustomProfiles {
    private lateinit var dir: File
    private val _servers = MutableStateFlow<List<Server>>(emptyList())
    val servers: StateFlow<List<Server>> = _servers.asStateFlow()

    fun init(context: Context) {
        dir = File(context.filesDir, "profiles").apply { mkdirs() }
        load()
    }

    private fun indexFile() = File(dir, "index.json")

    private fun load() {
        val arr = runCatching { JSONArray(indexFile().readText()) }.getOrNull() ?: JSONArray()
        val list = ArrayList<Server>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            val cfg = runCatching { File(dir, "$id.ovpn").readText() }.getOrNull() ?: continue
            list += toServer(id, o.getString("name"), cfg, o.optString("user").ifEmpty { null }, o.optString("pass").ifEmpty { null })
        }
        _servers.value = list
    }

    private fun save() {
        val arr = JSONArray()
        _servers.value.forEach { s ->
            arr.put(JSONObject().put("id", s.id.removePrefix("custom:")).put("name", s.name)
                .put("user", s.username ?: "").put("pass", s.password ?: ""))
        }
        indexFile().writeText(arr.toString())
    }

    private fun toServer(id: String, name: String, cfg: String, user: String?, pass: String?): Server {
        val (proto, port) = ServerRepository.protoAndPort(cfg) ?: (Proto.UDP to 1194)
        return Server(
            id = "custom:$id", name = name, ip = ServerRepository.remoteHost(cfg) ?: "?", port = port, proto = proto,
            countryCode = "", countryName = "My server", config = cfg, custom = true, username = user, password = pass,
        )
    }

    fun needsCredentials(cfg: String): Boolean = Regex("""(?m)^\s*auth-user-pass\b""").containsMatchIn(cfg)

    fun add(name: String, cfg: String, user: String?, pass: String?): Server? {
        if (ServerRepository.protoAndPort(cfg) == null) return null
        val id = UUID.randomUUID().toString().take(12)
        File(dir, "$id.ovpn").writeText(cfg)
        val s = toServer(id, name.ifBlank { "My server" }, cfg, user?.ifBlank { null }, pass?.ifBlank { null })
        _servers.value = _servers.value + s
        save()
        return s
    }

    fun remove(serverId: String) {
        val id = serverId.removePrefix("custom:")
        File(dir, "$id.ovpn").delete()
        _servers.value = _servers.value.filterNot { it.id == serverId }
        save()
    }
}
