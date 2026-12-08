package app.stayon.vpn.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Small on-device store. No account, nothing leaves the phone. */
class Prefs(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("stayon", Context.MODE_PRIVATE)

    var autoReconnect: Boolean
        get() = p.getBoolean("autoReconnect", true)
        set(v) = p.edit().putBoolean("autoReconnect", v).apply()

    var dropAlerts: Boolean
        get() = p.getBoolean("dropAlerts", true)
        set(v) = p.edit().putBoolean("dropAlerts", v).apply()

    var excludedApps: Set<String>
        get() = p.getStringSet("excludedApps", emptySet()) ?: emptySet()
        set(v) = p.edit().putStringSet("excludedApps", v).apply()

    var lastServer: Server?
        get() = p.getString("lastServer", null)?.let { runCatching { serverFromJson(JSONObject(it)) }.getOrNull() }
        set(v) = p.edit().putString("lastServer", v?.toJson()?.toString()).apply()

    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit().putBoolean("onboarded", v).apply()

    fun personalServers(): List<Server.Personal> {
        val raw = p.getString("personal", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull {
            runCatching { serverFromJson(arr.getJSONObject(it)) as Server.Personal }.getOrNull()
        }
    }

    fun savePersonal(list: List<Server.Personal>) {
        val arr = JSONArray(); list.forEach { arr.put(it.toJson()) }
        p.edit().putString("personal", arr.toString()).apply()
    }

    fun addPersonal(name: String, countryCode: String, cfg: String): Server.Personal {
        val s = Server.Personal(UUID.randomUUID().toString(), name, countryCode.uppercase(), cfg.trim())
        savePersonal(personalServers() + s)
        return s
    }

    fun removePersonal(id: String) = savePersonal(personalServers().filterNot { it.id == id })
}
