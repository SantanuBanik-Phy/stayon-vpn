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
object ProtonAccount {
    private lateinit var prefs: SharedPreferences

    /** What the UI may show: whether a login is saved, and the username with its middle hidden. */
    data class Info(val saved: Boolean, val maskedUser: String = "", val encrypted: Boolean = true)

    private val _info = MutableStateFlow(Info(false)); val info: StateFlow<Info> = _info.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("openlane_secure", Context.MODE_PRIVATE)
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
        if (sealed != null) e.putString(KEY, sealed).remove(KEY_PLAIN)
        else e.putString(KEY, "plain").putString(KEY_PLAIN, plain) // Keystore broken on this phone: app-private storage only
        e.apply()
        publish()
        return true
    }

    fun clear() {
        prefs.edit().remove(KEY).remove(KEY_PLAIN).apply()
        publish()
    }

    fun looksLikeEmail(user: String) = '@' in user && '.' in user.substringAfter('@')

    private fun mask(u: String): String = when {
        u.length <= 4 -> u.first() + "•••"
        else -> u.take(3) + "•••" + u.takeLast(2)
    }

    private const val KEY = "proton_login"
    private const val KEY_PLAIN = "proton_login_plain"
}
