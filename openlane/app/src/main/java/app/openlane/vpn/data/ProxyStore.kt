package app.openlane.vpn.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One proxy the person saved, with what Openlane last learned about it. */
data class SavedProxy(
    val cfg: ProxyConfig,
    /** Round trip through the proxy at the last check, in ms (0 = never checked). */
    val ms: Long = 0,
    val ip: String = "",
    val country: String = "",
    val ok: Boolean? = null,
    val checkedAt: Long = 0,
) {
    val key: String get() = keyOf(cfg)

    companion object {
        fun keyOf(c: ProxyConfig) = "${c.type.name}|${c.host.lowercase()}|${c.port}|${c.user}"
    }
}

/**
 * Every proxy the person has used, newest first (up to 8), so they can switch with one tap on Home and
 * Openlane can fall back to the next one when a proxy stops answering. Passwords are kept encrypted.
 */
object ProxyStore {
    private const val KEY = "saved_proxies"
    private const val MAX = 8
    private lateinit var prefs: SharedPreferences
    private val _list = MutableStateFlow<List<SavedProxy>>(emptyList())
    val list: StateFlow<List<SavedProxy>> = _list.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("openlane", Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY, "[]")) }.getOrNull() ?: JSONArray()
        val out = ArrayList<SavedProxy>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = runCatching { ProxyType.valueOf(o.optString("type")) }.getOrNull() ?: continue
            val pass = o.optString("pass").let { if (SecretBox.isSealed(it)) SecretBox.open(it) ?: "" else it }
            val cfg = ProxyConfig(type, o.optString("host"), o.optInt("port"), o.optString("user"), pass)
            if (!cfg.enabled) continue
            out += SavedProxy(cfg, o.optLong("ms"), o.optString("ip"), o.optString("country"),
                if (o.has("ok")) o.optBoolean("ok") else null, o.optLong("at"))
        }
        _list.value = out
        // Bring in the proxy saved before 3.3, if any.
        Settings.proxy.value.takeIf { it.enabled }?.let { if (out.none { s -> s.key == SavedProxy.keyOf(it) }) remember(it) }
    }

    private fun save() {
        if (!::prefs.isInitialized) return
        val arr = JSONArray()
        _list.value.forEach { s ->
            arr.put(JSONObject().put("type", s.cfg.type.name).put("host", s.cfg.host).put("port", s.cfg.port)
                .put("user", s.cfg.user).put("pass", if (s.cfg.pass.isEmpty()) "" else SecretBox.seal(s.cfg.pass) ?: "")
                .put("ms", s.ms).put("ip", s.ip).put("country", s.country).put("at", s.checkedAt)
                .apply { s.ok?.let { put("ok", it) } })
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    /** Adds [cfg] (or moves it to the front), keeping what was learned about it. */
    fun remember(cfg: ProxyConfig) {
        if (!cfg.enabled) return
        val k = SavedProxy.keyOf(cfg)
        val old = _list.value.firstOrNull { it.key == k }
        _list.value = (listOf(old?.copy(cfg = cfg) ?: SavedProxy(cfg)) + _list.value.filter { it.key != k }).take(MAX)
        save()
    }

    /** Stores the result of a check, for the cards on Home. */
    fun record(cfg: ProxyConfig, ok: Boolean, ms: Long, ip: String?, country: String?) {
        val k = SavedProxy.keyOf(cfg)
        if (_list.value.none { it.key == k }) return
        _list.value = _list.value.map {
            if (it.key != k) it else it.copy(ok = ok, ms = if (ok) ms else it.ms, ip = ip ?: it.ip, country = country ?: it.country,
                checkedAt = System.currentTimeMillis())
        }
        save()
    }

    fun find(cfg: ProxyConfig): SavedProxy? = SavedProxy.keyOf(cfg).let { k -> _list.value.firstOrNull { it.key == k } }

    fun remove(cfg: ProxyConfig) {
        val k = SavedProxy.keyOf(cfg)
        _list.value = _list.value.filter { it.key != k }
        save()
    }

    /** The saved proxy to try after [cfg] (one that hasn't just failed), or null. */
    fun next(cfg: ProxyConfig): SavedProxy? {
        val k = SavedProxy.keyOf(cfg)
        return _list.value.filter { it.key != k }.sortedWith(compareBy({ it.ok == false }, { if (it.ms > 0) it.ms else Long.MAX_VALUE })).firstOrNull()
    }
}
