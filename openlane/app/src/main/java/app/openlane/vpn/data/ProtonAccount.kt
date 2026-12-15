package app.openlane.vpn.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The person's own Proton VPN OpenVPN login (the "OpenVPN / IKEv2 username" and password from
 * account.protonvpn.com, not their Proton email). Typed once, kept only on this phone, encrypted
 * with a Keystore key (see [SecretBox]). Never logged, never sent anywhere except to Proton's
 * VPN server during login.
 */
/** Which Proton servers this login may use. Learned by itself from connects, or set by hand. */
enum class ProtonPlan(val label: String) {
    /** Not known yet: free servers are used, paid countries are tried when picked. */
    UNKNOWN("Detect automatically"),
    /** Free plan: 10 countries. */
    FREE("Proton Free"),
    /** Any paid plan (VPN Plus, Unlimited, Duo, Family...): every country. */
    PAID("Proton Plus / paid"),
}

object ProtonAccount {
    private lateinit var prefs: SharedPreferences
    private val _plan = MutableStateFlow(ProtonPlan.UNKNOWN)
    /** The plan of the saved login: decides which countries are unlocked. */
    val plan: StateFlow<ProtonPlan> = _plan.asStateFlow()
    /** True once this login has connected at least once (so a later refusal means "not on your plan", not "wrong login"). */
    val loginWorks: Boolean get() = prefs.getBoolean(KEY_WORKS, false)

    /** What the UI may show: whether a login is saved, and the username with its middle hidden. */
    data class Info(val saved: Boolean, val maskedUser: String = "", val encrypted: Boolean = true)

    private val _info = MutableStateFlow(Info(false)); val info: StateFlow<Info> = _info.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("openlane_secure", Context.MODE_PRIVATE)
        _plan.value = runCatching { ProtonPlan.valueOf(prefs.getString(KEY_PLAN, null) ?: "UNKNOWN") }.getOrDefault(ProtonPlan.UNKNOWN)
        publish()
    }

    private fun publish() {
        val login = login()
        _info.value = if (login == null) Info(false) else Info(true, mask(login.first), SecretBox.isSealed(prefs.getString(KEY, null)))
    }

    /** (username, password), or null when none is saved. */
    fun login(): Pair<String, String>? {
        val raw = prefs.getString(KEY, null) ?: return null
        val plain = if (SecretBox.isSealed(raw)) SecretBox.open(raw) else prefs.getString(KEY_PLAIN, null)
        plain ?: return null
        val user = plain.substringBefore('\n')
        val pass = plain.substringAfter('\n', "")
        return if (user.isBlank() || pass.isEmpty()) null else user to pass
    }

    /** Saves a login. Returns false if it looks wrong (empty, or an email address). */
    fun save(user: String, pass: String): Boolean {
        val u = user.trim()
        if (u.isEmpty() || pass.isEmpty()) return false
        val plain = u + "\n" + pass
        val sealed = SecretBox.seal(plain)
        val e = prefs.edit()
        // A different login may be on a different plan: learn it again.
        if (login()?.first != u) { e.putString(KEY_PLAN, ProtonPlan.UNKNOWN.name).putBoolean(KEY_WORKS, false); _plan.value = ProtonPlan.UNKNOWN }
        if (sealed != null) e.putString(KEY, sealed).remove(KEY_PLAIN)
        else e.putString(KEY, "plain").putString(KEY_PLAIN, plain) // Keystore broken on this phone: app-private storage only
        e.apply()
        publish()
        return true
    }

    fun clear() {
        prefs.edit().remove(KEY).remove(KEY_PLAIN).remove(KEY_PLAN).remove(KEY_WORKS).apply()
        _plan.value = ProtonPlan.UNKNOWN
        publish()
    }

    fun setPlan(p: ProtonPlan) {
        _plan.value = p
        prefs.edit().putString(KEY_PLAN, p.name).apply()
    }

    /** Called after a Proton connect works. A paid-only server that lets us in proves a paid plan. */
    fun connected(paidServer: Boolean) {
        prefs.edit().putBoolean(KEY_WORKS, true).apply()
        if (paidServer && _plan.value != ProtonPlan.PAID) setPlan(ProtonPlan.PAID)
    }

    fun looksLikeEmail(user: String) = '@' in user && '.' in user.substringAfter('@')

    private fun mask(u: String): String = when {
        u.length <= 4 -> u.first() + "•••"
        else -> u.take(3) + "•••" + u.takeLast(2)
    }

    private const val KEY = "proton_login"
    private const val KEY_PLAIN = "proton_login_plain"
    private const val KEY_PLAN = "proton_plan"
    private const val KEY_WORKS = "proton_login_works"
}
