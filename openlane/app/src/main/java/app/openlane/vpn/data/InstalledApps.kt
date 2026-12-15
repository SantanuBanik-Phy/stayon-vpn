package app.openlane.vpn.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One installed app that can use the internet. */
data class InstalledApp(val pkg: String, val label: String, val system: Boolean, val launchable: Boolean)

/**
 * The phone's apps for split tunnelling. Labels load once (one package-manager call, no icons) and are
 * kept for the session, so the picker opens instantly the second time. Icons load lazily per row.
 */
object InstalledApps {
    private val lock = Mutex()
    @Volatile private var cache: List<InstalledApp>? = null
    @Volatile private var loadedAt = 0L
    private val icons = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    val cached: List<InstalledApp>? get() = cache

    suspend fun load(context: Context, force: Boolean = false): List<InstalledApp> = lock.withLock {
        cache?.takeIf { !force && System.currentTimeMillis() - loadedAt < 5 * 60_000 }?.let { return it }
        val list = withContext(Dispatchers.IO) { query(context.applicationContext) }
        cache = list
        loadedAt = System.currentTimeMillis()
        list
    }

    private fun query(ctx: Context): List<InstalledApp> {
        val pm = ctx.packageManager
        val launchable = runCatching {
            val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val res = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(main, PackageManager.ResolveInfoFlags.of(0L))
                else @Suppress("DEPRECATION") pm.queryIntentActivities(main, 0)
            res.mapNotNull { it.activityInfo?.packageName }.toSet()
        }.getOrDefault(emptySet())
        val packages: List<PackageInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            else @Suppress("DEPRECATION") pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }.getOrElse {
            // Some phones fail on one big call; fall back to the plain list.
            runCatching {
                @Suppress("DEPRECATION") pm.getInstalledPackages(0)
            }.getOrDefault(emptyList())
        }
        return packages.asSequence()
            .filter { it.packageName != ctx.packageName }
            .filter { pi ->
                val perms = pi.requestedPermissions
                perms == null && pi.packageName in launchable || perms?.contains(android.Manifest.permission.INTERNET) == true
            }
            .mapNotNull { pi ->
                val ai = pi.applicationInfo ?: return@mapNotNull null
                val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pi.packageName).ifBlank { pi.packageName }
                InstalledApp(
                    pkg = pi.packageName,
                    label = label,
                    system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 &&
                        pi.packageName !in launchable,
                    launchable = pi.packageName in launchable,
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    /** The app's icon at [px] pixels, cached. Null if it has none or can't be drawn. */
    suspend fun icon(context: Context, pkg: String, px: Int): Bitmap? {
        icons.get(pkg)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(pkg).toBitmap(px, px, Bitmap.Config.ARGB_8888)
            }.getOrNull()?.also { icons.put(pkg, it) }
        }
    }
}
