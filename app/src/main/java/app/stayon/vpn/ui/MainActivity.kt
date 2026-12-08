package app.stayon.vpn.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import app.stayon.vpn.data.Server
import app.stayon.vpn.vpn.OpenVpnBridge
import app.stayon.vpn.vpn.VpnController
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var pending: Server? = null
    private var ovpnTries = 0

    /** Shown in the "add server" dialog after scanning a QR code or opening a file. */
    var importedConfig by mutableStateOf<String?>(null)
    var showInstallOpenVpn by mutableStateOf(false)

    private val vpnPerm = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val s = pending
        if (r.resultCode == Activity.RESULT_OK && s != null) VpnController.connect(s)
        else toast("VPN permission is needed to protect you")
    }

    private val ovpnPerm = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val s = pending
        if (r.resultCode == Activity.RESULT_OK && s != null && ovpnTries < 3) requestConnect(s)
        else toast("Please allow StayOn to use OpenVPN for Android")
    }

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val qrScan = registerForActivityResult(ScanContract()) { r ->
        r.contents?.let { importedConfig = it }
    }

    private val fileOpen = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }
            .getOrNull()?.let { importedConfig = it } ?: toast("Could not read that file")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { StayOnTheme { AppRoot(this) } }
    }

    fun requestConnect(server: Server) {
        pending = server
        when (server) {
            is Server.Personal -> {
                ovpnTries = 0
                val i = VpnController.vpnPermissionIntent()
                if (i != null) vpnPerm.launch(i) else VpnController.connect(server)
            }
            is Server.Free -> {
                if (!VpnController.ovpn.isInstalled()) { showInstallOpenVpn = true; return }
                lifecycleScope.launch {
                    val i = VpnController.ovpn.permissionIntent()
                    if (i != null) { ovpnTries++; ovpnPerm.launch(i) }
                    else { ovpnTries = 0; VpnController.connect(server) }
                }
            }
        }
    }

    fun scanQr() = qrScan.launch(
        ScanOptions().setPrompt("Scan your server's WireGuard QR code")
            .setBeepEnabled(false).setOrientationLocked(false)
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
    )

    fun openFile() = fileOpen.launch(arrayOf("*/*"))

    fun openOpenVpnStore() {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${OpenVpnBridge.PKG}"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/${OpenVpnBridge.PKG}/"))
        runCatching { startActivity(market) }.onFailure { runCatching { startActivity(web) } }
    }

    fun openUrl(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

    fun openVpnSettings() {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) }
            .onFailure { toast("Open Settings → Network → VPN") }
    }

    fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
}
