package app.openlane.vpn.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import app.openlane.vpn.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * In-app updates. Reads a small update.json from Openlane's GitHub, and when a newer version is
 * out, downloads the APK, checks its SHA-256 and hands it to Android's installer. Android only
 * installs it over the current app when it is signed with the same key, so a tampered file fails.
 */
object Updater {
    private val FEEDS = listOf(
        "https://github.com/SantanuBanik-Phy/stayon-vpn/releases/download/openlane-v1.0.8/update.json",
        "https://raw.githubusercontent.com/SantanuBanik-Phy/stayon-vpn/claude/project-thread-la9p65/openlane/release/update.json",
    )
    private const val CHECK_EVERY_MS = 6 * 3600 * 1000L

    data class Info(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sha256: String,
        val size: Long,
        val notes: String,
    )

    sealed class State {
        data object Idle : State()
        data object Checking : State()
        data object UpToDate : State()
        data class Available(val info: Info) : State()
        data class Downloading(val info: Info, val progress: Float) : State()
        data class Ready(val info: Info, val file: File) : State()
        data class Failed(val message: String, val info: Info? = null) : State()
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()
    private var lastCheck = 0L

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** Checks for a newer version. Quietly does nothing if checked recently, unless [force]. */
    suspend fun check(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < CHECK_EVERY_MS) return
        if (_state.value is State.Downloading) return
        lastCheck = now
        _state.value = State.Checking
        val info = withContext(Dispatchers.IO) {
            FEEDS.firstNotNullOfOrNull { url -> runCatching { parse(get(url)) }.getOrNull() }
        }
        _state.value = when {
            info == null -> if (force) State.Failed("Couldn't reach the update server.") else State.Idle
            info.versionCode > BuildConfig.VERSION_CODE -> State.Available(info)
            else -> State.UpToDate
        }
    }

    /** Downloads the update, verifies it, then opens Android's installer. */
    suspend fun downloadAndInstall(context: Context, info: Info) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "Openlane-${info.versionName}.apk")
        dir.listFiles()?.filter { it.name.endsWith(".apk") && it != file }?.forEach { it.delete() }
        try {
            if (!(file.exists() && sha256(file).equals(info.sha256, ignoreCase = true))) {
                _state.value = State.Downloading(info, 0f)
                withContext(Dispatchers.IO) { download(info, file) }
                if (info.sha256.isNotBlank() && !sha256(file).equals(info.sha256, ignoreCase = true)) {
                    file.delete()
                    _state.value = State.Failed("The download was damaged. Please try again.", info)
                    return
                }
            }
            _state.value = State.Ready(info, file)
            install(context, file)
        } catch (e: Exception) {
            _state.value = State.Failed("Download failed: ${e.message ?: "network error"}", info)
        }
    }

    /** True if Android lets Openlane open the installer (the "Install unknown apps" switch). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun install(context: Context, file: File) {
        if (!canInstall(context)) {
            openInstallPermission(context)
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
            .onFailure { _state.value = State.Failed("Android couldn't open the installer: ${it.message}") }
    }

    private fun parse(text: String): Info {
        val o = JSONObject(text)
        return Info(
            versionCode = o.getInt("versionCode"),
            versionName = o.getString("versionName"),
            apkUrl = o.getString("apk"),
            sha256 = o.optString("sha256"),
            size = o.optLong("size"),
            notes = o.optString("notes"),
        )
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 12000
        c.readTimeout = 20000
        c.instanceFollowRedirects = true
        c.useCaches = false
        c.setRequestProperty("User-Agent", "OpenlaneVPN/${BuildConfig.VERSION_NAME}")
        return c
    }

    private fun get(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun download(info: Info, file: File) {
        val tmp = File(file.path + ".part")
        val c = open(info.apkUrl)
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: info.size
            var done = 0L
            var lastEmit = 0L
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (total > 0 && now - lastEmit > 200) {
                            lastEmit = now
                            _state.value = State.Downloading(info, (done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (!tmp.renameTo(file)) error("couldn't save the file")
        } finally {
            c.disconnect()
            tmp.delete()
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
