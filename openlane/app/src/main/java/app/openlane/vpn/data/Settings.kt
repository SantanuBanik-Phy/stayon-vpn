package app.openlane.vpn.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DnsMode(val label: String, val servers: List<String>, val blurb: String) {
    SERVER("VPN server's DNS", emptyList(), "Use what the VPN server hands out (falls back to Cloudflare)."),
    CLOUDFLARE("Cloudflare 1.1.1.1", listOf("1.1.1.1", "1.0.0.1"), "Fast and private."),
    ADBLOCK("Block ads & trackers", listOf("94.140.14.14", "94.140.15.15"), "AdGuard DNS: blocks ads, trackers and phishing."),
    MALWARE("Block malware", listOf("9.9.9.9", "149.112.112.112"), "Quad9: blocks known malicious domains."),
    FAMILY("Family filter", listOf("94.140.14.15", "94.140.15.16"), "AdGuard Family: blocks adult content, forces SafeSearch."),
    CUSTOM("Custom", emptyList(), "Up to 4 DNS servers you choose."),
}

enum class SplitMode { OFF, EXCLUDE, INCLUDE }
enum class ProtoPref { ANY, TCP, UDP }
/** Dark or light screens (or follow the phone). Works with every colour theme. */
enum class Appearance(val label: String) { SYSTEM("Auto"), DARK("Dark"), LIGHT("Light") }

/** Colour theme of the app. Each one has a dark and a light version (see [Appearance]). SYSTEM is old and means Aurora. */
enum class ThemeStyle(val label: String) {
    SYSTEM("Auto"), AURORA("Aurora"), JADE("Jade"), PLAIN("Plain"), MIDNIGHT("Midnight"), OCEAN("Ocean"), SUNSET("Sunset"),
    EMERALD("Emerald"), ROYAL("Gold"), NEON("Neon"), FROST("Frost"), BLOSSOM("Blossom"),
}

enum class ProxyType(val label: String) { OFF("Off"), HTTP("HTTP"), SOCKS5("SOCKS5") }

/** A proxy the VPN connection is sent through (for networks that block VPNs). */
data class ProxyConfig(val type: ProxyType, val host: String, val port: Int, val user: String, val pass: String) {
    val enabled: Boolean get() = type != ProxyType.OFF && host.isNotBlank() && port in 1..65535
    val hasAuth: Boolean get() = user.isNotEmpty()
    val label: String get() = if (enabled) "${type.label} $host:$port" else "Off"

    companion object {
        val NONE = ProxyConfig(ProxyType.OFF, "", 0, "", "")

        /** Parses "host:port", "user:pass@host:port", "socks5://user:pass@host:port", "http://host:port" and "host:port:user:pass". */
        fun parse(text: String, fallbackType: ProxyType = ProxyType.HTTP): ProxyConfig? {
            var t = text.trim()
            if (t.isEmpty()) return null
            var type = if (fallbackType == ProxyType.OFF) ProxyType.HTTP else fallbackType
            val scheme = t.substringBefore("://", "").lowercase()
            if (scheme.isNotEmpty()) {
                type = when {
                    scheme.startsWith("socks") -> ProxyType.SOCKS5
                    scheme.startsWith("http") -> ProxyType.HTTP
                    else -> return null
                }
                t = t.substringAfter("://")
            }
            t = t.trimEnd('/')
            var user = ""; var pass = ""
            val hostPort: String
            if ('@' in t) {
                val cred = t.substringBeforeLast('@'); hostPort = t.substringAfterLast('@')
                user = java.net.URLDecoder.decode(cred.substringBefore(':'), "UTF-8")
                pass = java.net.URLDecoder.decode(cred.substringAfter(':', ""), "UTF-8")
            } else {
                val parts = t.split(':')
                if (parts.size == 4) {
                    user = parts[2]; pass = parts[3]
                    hostPort = parts[0] + ":" + parts[1]
                } else hostPort = t
            }
            val host = hostPort.substringBeforeLast(':').removePrefix("[").removeSuffix("]").trim()
            val port = hostPort.substringAfterLast(':', "").trim().toIntOrNull() ?: return null
            if (host.isEmpty() || port !in 1..65535) return null
            return ProxyConfig(type, host, port, user, pass)
        }
    }
}
enum class AutoTarget { LAST, BEST, FAVORITE }
/** What the home screen's big button does: VPN (through a server) or Proxy only. */
enum class HomeMode { VPN, PROXY }
/** Which servers the VPN uses: Openlane's free volunteer servers, or Proton VPN free with your own login. */
enum class VpnProvider { FREE, PROTON }

/** All user settings, persisted in SharedPreferences and exposed as flows for the UI. */
object Settings {
    private lateinit var prefs: SharedPreferences

    private fun <T> flow(v: T) = MutableStateFlow(v)

    private val _dnsMode = flow(DnsMode.ADBLOCK); val dnsMode: StateFlow<DnsMode> = _dnsMode.asStateFlow()
    private val _customDns = flow(""); val customDns: StateFlow<String> = _customDns.asStateFlow()
    private val _splitMode = flow(SplitMode.OFF); val splitMode: StateFlow<SplitMode> = _splitMode.asStateFlow()
    private val _splitApps = flow(emptySet<String>()); val splitApps: StateFlow<Set<String>> = _splitApps.asStateFlow()
    private val _favorites = flow(emptySet<String>()); val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()
    private val _killSwitch = flow(true); val killSwitch: StateFlow<Boolean> = _killSwitch.asStateFlow()
    private val _autoFailover = flow(true); val autoFailover: StateFlow<Boolean> = _autoFailover.asStateFlow()
    private val _healthCheck = flow(true); val healthCheck: StateFlow<Boolean> = _healthCheck.asStateFlow()
    private val _verifyExit = flow(true); val verifyExit: StateFlow<Boolean> = _verifyExit.asStateFlow()
    private val _dropAlert = flow(true); val dropAlert: StateFlow<Boolean> = _dropAlert.asStateFlow()
    private val _connectOnBoot = flow(false); val connectOnBoot: StateFlow<Boolean> = _connectOnBoot.asStateFlow()
    private val _connectOnLaunch = flow(false); val connectOnLaunch: StateFlow<Boolean> = _connectOnLaunch.asStateFlow()
    private val _autoTarget = flow(AutoTarget.LAST); val autoTarget: StateFlow<AutoTarget> = _autoTarget.asStateFlow()
    private val _protoPref = flow(ProtoPref.ANY); val protoPref: StateFlow<ProtoPref> = _protoPref.asStateFlow()
    private val _allowLan = flow(false); val allowLan: StateFlow<Boolean> = _allowLan.asStateFlow()
    private val _style = flow(ThemeStyle.AURORA); val style: StateFlow<ThemeStyle> = _style.asStateFlow()
    private val _appearance = flow(Appearance.SYSTEM); val appearance: StateFlow<Appearance> = _appearance.asStateFlow()
    private val _proxy = flow(ProxyConfig.NONE); val proxy: StateFlow<ProxyConfig> = _proxy.asStateFlow()
    /** Frosted see-through cards. Off = solid cards. */
    private val _glassOn = flow(true); val glassOn: StateFlow<Boolean> = _glassOn.asStateFlow()
    /** 0 = most see-through, 1 = solid. */
    private val _glassOpacity = flow(0.15f); val glassOpacity: StateFlow<Float> = _glassOpacity.asStateFlow()
    /** Slowly moving colour glow behind the screens. */
    private val _motion = flow(true); val motion: StateFlow<Boolean> = _motion.asStateFlow()
    private val _language = flow(AppLanguage.AUTO); val language: StateFlow<AppLanguage> = _language.asStateFlow()
    /** Country shown in the home screen's server list. */
    private val _homeCountry = flow("IN"); val homeCountry: StateFlow<String> = _homeCountry.asStateFlow()
    private val _dynamicColor = flow(false); val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()
    private val _lastTarget = flow<String?>(null); val lastTarget: StateFlow<String?> = _lastTarget.asStateFlow()
    private val _onboarded = flow(false); val onboarded: StateFlow<Boolean> = _onboarded.asStateFlow()
    /** Countries to alert about when a free server comes online there. */
    private val _watch = flow(setOf("IN", "GB", "BD")); val watch: StateFlow<Set<String>> = _watch.asStateFlow()
    private val _autoUpdate = flow(true); val autoUpdate: StateFlow<Boolean> = _autoUpdate.asStateFlow()
    private val _skipVersion = flow(0); val skipVersion: StateFlow<Int> = _skipVersion.asStateFlow()
    private val _homeMode = flow(HomeMode.VPN); val homeMode: StateFlow<HomeMode> = _homeMode.asStateFlow()
    private val _provider = flow(VpnProvider.FREE); val provider: StateFlow<VpnProvider> = _provider.asStateFlow()
    /** Also send VPN connections through the saved proxy (for networks that block VPNs). */
    private val _vpnViaProxy = flow(false); val vpnViaProxy: StateFlow<Boolean> = _vpnViaProxy.asStateFlow()
    /** Proxy-only mode: switch to the next saved proxy when this one stops answering. */
    private val _proxyFailover = flow(true); val proxyFailover: StateFlow<Boolean> = _proxyFailover.asStateFlow()
    /** Connections pinned to the top of Home's Recent row (Target.encode() strings). */
    private val _pinned = flow<List<String>>(emptyList()); val pinned: StateFlow<List<String>> = _pinned.asStateFlow()
    /** Rotating IP: move to a fresh server every N minutes while connected (0 = off). */
    private val _rotateMinutes = flow(0); val rotateMinutes: StateFlow<Int> = _rotateMinutes.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("openlane", Context.MODE_PRIVATE)
        _dnsMode.value = enumOr(prefs.getString("dns", null), DnsMode.ADBLOCK)
        _customDns.value = prefs.getString("dns_custom", "") ?: ""
        _splitMode.value = enumOr(prefs.getString("split", null), SplitMode.OFF)
        _splitApps.value = prefs.getStringSet("split_apps", emptySet())?.toSet() ?: emptySet()
        _favorites.value = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
        _killSwitch.value = prefs.getBoolean("kill_switch", true)
        _autoFailover.value = prefs.getBoolean("failover", true)
        _healthCheck.value = prefs.getBoolean("health", true)
        _verifyExit.value = prefs.getBoolean("verify_exit", true)
        _dropAlert.value = prefs.getBoolean("drop_alert", true)
        _connectOnBoot.value = prefs.getBoolean("boot", false)
        _connectOnLaunch.value = prefs.getBoolean("launch", false)
        _autoTarget.value = enumOr(prefs.getString("auto_target", null), AutoTarget.LAST)
        _protoPref.value = enumOr(prefs.getString("proto", null), ProtoPref.ANY)
        _allowLan.value = prefs.getBoolean("allow_lan", false)
        _style.value = prefs.getString("style", null)?.let { enumOr(it, ThemeStyle.AURORA) }
            ?: when (prefs.getString("theme", null)) { "LIGHT" -> ThemeStyle.FROST; "SYSTEM" -> ThemeStyle.SYSTEM; else -> ThemeStyle.AURORA }
        // 1.8 split dark/light from the colour theme. Keep what people had: Frost and Blossom were the light themes.
        _appearance.value = prefs.getString("appearance", null)?.let { enumOr(it, Appearance.SYSTEM) } ?: when {
            !prefs.contains("style") && !prefs.contains("theme") -> Appearance.SYSTEM
            _style.value == ThemeStyle.FROST || _style.value == ThemeStyle.BLOSSOM -> Appearance.LIGHT
            _style.value == ThemeStyle.SYSTEM -> Appearance.SYSTEM
            else -> Appearance.DARK
        }
        if (_style.value == ThemeStyle.SYSTEM) _style.value = ThemeStyle.AURORA
        _language.value = enumOr(prefs.getString("language", null), AppLanguage.AUTO)
        I18n.lang = _language.value
        _glassOn.value = prefs.getBoolean("glass_on", true)
        _glassOpacity.value = prefs.getFloat("glass_opacity", 0.15f)
        _motion.value = prefs.getBoolean("motion", true)
        _homeCountry.value = prefs.getString("home_country", "IN") ?: "IN"
        val storedPass = prefs.getString("proxy_pass", "") ?: ""
        val pass = if (SecretBox.isSealed(storedPass)) SecretBox.open(storedPass) ?: "" else storedPass
        _proxy.value = ProxyConfig(
            enumOr(prefs.getString("proxy_type", null), ProxyType.OFF),
            prefs.getString("proxy_host", "") ?: "", prefs.getInt("proxy_port", 0),
            prefs.getString("proxy_user", "") ?: "", pass,
        )
        // Older versions kept the proxy password as plain text: encrypt it now.
        if (storedPass.isNotEmpty() && !SecretBox.isSealed(storedPass)) setProxy(_proxy.value)
        _homeMode.value = enumOr(prefs.getString("home_mode", null), HomeMode.VPN)
        _provider.value = enumOr(prefs.getString("vpn_provider", null), VpnProvider.FREE)
        // From 1.4 the proxy is its own mode on Home; sending the VPN through it is an extra option (off by default).
        _vpnViaProxy.value = prefs.getBoolean("vpn_via_proxy", false)
        _proxyFailover.value = prefs.getBoolean("proxy_failover", true)
        _dynamicColor.value = prefs.getBoolean("dynamic_color", false)
        _lastTarget.value = prefs.getString("last_target", null)
        _onboarded.value = prefs.getBoolean("onboarded", false)
        _watch.value = prefs.getStringSet("watch", null)?.toSet() ?: setOf("IN", "GB", "BD")
        _autoUpdate.value = prefs.getBoolean("auto_update", true)
        _skipVersion.value = prefs.getInt("skip_version", 0)
        _pinned.value = (prefs.getString("pinned", "") ?: "").split('|').filter { it.isNotBlank() }
        _rotateMinutes.value = prefs.getInt("rotate_min", 0)
    }

    fun toggleWatch(code: String) {
        val v = if (code in _watch.value) _watch.value - code else _watch.value + code
        _watch.value = v; prefs.edit().putStringSet("watch", v).apply()
    }
    fun setAutoUpdate(v: Boolean) { _autoUpdate.value = v; prefs.edit().putBoolean("auto_update", v).apply() }
    fun setSkipVersion(v: Int) { _skipVersion.value = v; prefs.edit().putInt("skip_version", v).apply() }

    private inline fun <reified E : Enum<E>> enumOr(s: String?, d: E): E =
        runCatching { enumValueOf<E>(s ?: return d) }.getOrDefault(d)

    fun setDnsMode(v: DnsMode) { _dnsMode.value = v; prefs.edit().putString("dns", v.name).apply() }
    fun setCustomDns(v: String) { _customDns.value = v; prefs.edit().putString("dns_custom", v).apply() }
    fun setSplitMode(v: SplitMode) { _splitMode.value = v; prefs.edit().putString("split", v.name).apply() }
    fun setSplitApps(v: Set<String>) { _splitApps.value = v; prefs.edit().putStringSet("split_apps", v).apply() }
    fun toggleSplitApp(pkg: String) = setSplitApps(if (pkg in _splitApps.value) _splitApps.value - pkg else _splitApps.value + pkg)
    fun toggleFavorite(key: String) {
        val v = if (key in _favorites.value) _favorites.value - key else _favorites.value + key
        _favorites.value = v; prefs.edit().putStringSet("favorites", v).apply()
    }
    fun setKillSwitch(v: Boolean) { _killSwitch.value = v; prefs.edit().putBoolean("kill_switch", v).apply() }
    fun setAutoFailover(v: Boolean) { _autoFailover.value = v; prefs.edit().putBoolean("failover", v).apply() }
    fun setHealthCheck(v: Boolean) { _healthCheck.value = v; prefs.edit().putBoolean("health", v).apply() }
    fun setVerifyExit(v: Boolean) { _verifyExit.value = v; prefs.edit().putBoolean("verify_exit", v).apply() }
    fun setDropAlert(v: Boolean) { _dropAlert.value = v; prefs.edit().putBoolean("drop_alert", v).apply() }
    fun setConnectOnBoot(v: Boolean) { _connectOnBoot.value = v; prefs.edit().putBoolean("boot", v).apply() }
    fun setConnectOnLaunch(v: Boolean) { _connectOnLaunch.value = v; prefs.edit().putBoolean("launch", v).apply() }
    fun setAutoTarget(v: AutoTarget) { _autoTarget.value = v; prefs.edit().putString("auto_target", v.name).apply() }
    fun setProtoPref(v: ProtoPref) { _protoPref.value = v; prefs.edit().putString("proto", v.name).apply() }
    fun setAllowLan(v: Boolean) { _allowLan.value = v; prefs.edit().putBoolean("allow_lan", v).apply() }
    fun setLanguage(v: AppLanguage) { _language.value = v; I18n.lang = v; prefs.edit().putString("language", v.name).apply() }
    fun setGlassOn(v: Boolean) { _glassOn.value = v; prefs.edit().putBoolean("glass_on", v).apply() }
    fun setGlassOpacity(v: Float) { _glassOpacity.value = v.coerceIn(0f, 1f); prefs.edit().putFloat("glass_opacity", _glassOpacity.value).apply() }
    fun setMotion(v: Boolean) { _motion.value = v; prefs.edit().putBoolean("motion", v).apply() }
    fun setHomeCountry(v: String) { _homeCountry.value = v; prefs.edit().putString("home_country", v).apply() }
    fun setStyle(v: ThemeStyle) { _style.value = v; prefs.edit().putString("style", v.name).apply() }
    fun setAppearance(v: Appearance) { _appearance.value = v; prefs.edit().putString("appearance", v.name).apply() }
    fun setProxy(v: ProxyConfig) {
        _proxy.value = v
        val pass = if (v.pass.isEmpty()) "" else SecretBox.seal(v.pass) ?: v.pass
        prefs.edit().putString("proxy_type", v.type.name).putString("proxy_host", v.host).putInt("proxy_port", v.port)
            .putString("proxy_user", v.user).putString("proxy_pass", pass).apply()
    }
    fun setHomeMode(v: HomeMode) { _homeMode.value = v; prefs.edit().putString("home_mode", v.name).apply() }
    fun setProvider(v: VpnProvider) { _provider.value = v; prefs.edit().putString("vpn_provider", v.name).apply() }
    fun setProxyFailover(v: Boolean) { _proxyFailover.value = v; prefs.edit().putBoolean("proxy_failover", v).apply() }
    fun setVpnViaProxy(v: Boolean) { _vpnViaProxy.value = v; prefs.edit().putBoolean("vpn_via_proxy", v).apply() }

    /** The proxy the VPN connection goes through, if the person asked for that. */
    fun vpnProxy(): ProxyConfig? = _proxy.value.takeIf { it.enabled && _vpnViaProxy.value }
    fun setDynamicColor(v: Boolean) { _dynamicColor.value = v; prefs.edit().putBoolean("dynamic_color", v).apply() }
    fun setLastTarget(v: String?) { _lastTarget.value = v; prefs.edit().putString("last_target", v).apply() }
    fun togglePinned(key: String) {
        val v = if (key in _pinned.value) _pinned.value - key else (listOf(key) + _pinned.value).take(6)
        _pinned.value = v; prefs.edit().putString("pinned", v.joinToString("|")).apply()
    }
    fun setRotateMinutes(v: Int) { _rotateMinutes.value = v; prefs.edit().putInt("rotate_min", v).apply() }
    fun setOnboarded() { _onboarded.value = true; prefs.edit().putBoolean("onboarded", true).apply() }

    /** DNS servers to hand to Android, or empty to use whatever the VPN server pushes. */
    fun dnsServers(): List<String> = when (val m = _dnsMode.value) {
        DnsMode.SERVER -> emptyList()
        DnsMode.CUSTOM -> _customDns.value.split(',', ' ', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.take(4)
        else -> m.servers
    }

    /** The favourite country (first one starred) used for "auto-connect to my favourite". */
    fun favoriteTarget(): Target? {
        val fav = _favorites.value
        fav.firstOrNull { it.startsWith("country:") }?.let { return Target.decode(it) }
        fav.firstOrNull { it.startsWith("server:") }?.let { return Target.decode(it) }
        return null
    }
}
