package app.openlane.vpn.vpn

import android.content.Context
import com.wireguard.android.backend.GoBackend

/** The WireGuard engine (wireguard-go, from the official WireGuard Android library). One per app. */
object WgEngine {
    @Volatile private var backend: GoBackend? = null

    fun backend(context: Context): GoBackend =
        backend ?: synchronized(this) { backend ?: GoBackend(context.applicationContext).also { backend = it } }
}
