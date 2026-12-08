package app.stayon.vpn.ui

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stayon.vpn.BuildConfig
import app.stayon.vpn.vpn.VpnController

@Composable
fun SettingsScreen(act: MainActivity) {
    val prefs = VpnController.prefs
    var autoRe by remember { mutableStateOf(prefs.autoReconnect) }
    var alerts by remember { mutableStateOf(prefs.dropAlerts) }
    var showApps by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }
    var showAlwaysOn by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Text("Settings", fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(vertical = 16.dp))

        Section("Stay protected")
        ToggleRow("Reconnect automatically", "If the connection drops, StayOn brings it back by itself", autoRe) {
            autoRe = it; prefs.autoReconnect = it
        }
        ToggleRow("Loud drop alerts", "Vibrating alert the moment you stop being protected", alerts) {
            alerts = it; prefs.dropAlerts = it
        }
        LinkRow("Always-on VPN + kill switch", "Start on boot and block internet if the VPN is off") { showAlwaysOn = true }
        LinkRow("Apps that skip the VPN", "${prefs.excludedApps.size} apps excluded (banking, calls, cameras…)") { showApps = true }

        Section("Servers")
        LinkRow("Free private server guide", "Your own fast WireGuard server on Oracle Cloud for \$0") { showGuide = true }
        LinkRow("Free worldwide servers", "Powered by the VPN Gate academic project") { act.openUrl("https://www.vpngate.net/en/") }

        Section("Privacy")
        Text(
            "StayOn has no account, no login, no ads, no tracking and no payments. Your server configs stay on this phone. " +
                "It only contacts: your chosen VPN server, vpngate.net for the free server list, ipwho.is to show what " +
                "websites see, and Google/Cloudflare test addresses to check the connection works.",
            color = TextDim, fontSize = 13.sp,
        )
        Spacer(Modifier.height(16.dp))
        Text("StayOn VPN ${BuildConfig.VERSION_NAME}", color = TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(24.dp))
    }

    if (showAlwaysOn) AlertDialog(
        onDismissRequest = { showAlwaysOn = false },
        title = { Text("Turn on Always-on VPN") },
        text = {
            Text(
                "Android can keep StayOn running all the time and block all internet when it's off (a real kill switch).\n\n" +
                    "1. Tap Open settings.\n2. Tap the ⚙ next to StayOn VPN.\n3. Turn on \"Always-on VPN\".\n" +
                    "4. Turn on \"Block connections without VPN\".\n\n" +
                    "This works with your private servers. For free worldwide servers, set it for \"OpenVPN for Android\" instead."
            )
        },
        confirmButton = { TextButton({ showAlwaysOn = false; act.openVpnSettings() }) { Text("Open settings") } },
        dismissButton = { TextButton({ showAlwaysOn = false }) { Text("Close") } },
    )

    if (showGuide) AlertDialog(
        onDismissRequest = { showGuide = false },
        title = { Text("Your own server for \$0") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Oracle Cloud's Always Free plan includes an Arm server and 10 TB of traffic a month. " +
                        "Sign-up asks for a card only to check you're a real person; Always Free resources aren't charged.\n\n" +
                        "1. Sign up at oracle.com/cloud/free and pick the home region in the country you want.\n" +
                        "2. Create instance → Ubuntu 24.04 → shape VM.Standard.A1.Flex (1 OCPU, 6 GB) → Always Free.\n" +
                        "3. In the instance's subnet → Security list → add ingress rule: UDP, port 51820, source 0.0.0.0/0.\n" +
                        "4. Open Cloud Shell or SSH into the server and run the setup script from this app's GitHub repo " +
                        "(server/oracle-wireguard-setup.sh).\n" +
                        "5. It prints a QR code. In StayOn: Servers → My private servers → Add server → Scan QR code.\n\n" +
                        "Done. The script makes 5 device profiles; scan a different one on each phone.",
                    fontSize = 13.sp,
                )
            }
        },
        confirmButton = { TextButton({ showGuide = false; act.openUrl("https://www.oracle.com/cloud/free/") }) { Text("Open Oracle") } },
        dismissButton = { TextButton({ showGuide = false }) { Text("Close") } },
    )

    if (showApps) AppPicker(onClose = { showApps = false })
}

@Composable
private fun AppPicker(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = VpnController.prefs
    var chosen by remember { mutableStateOf(prefs.excludedApps) }
    val apps = remember {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(i, PackageManager.GET_META_DATA)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != ctx.packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Apps that skip the VPN") },
        text = {
            Column {
                Text("Takes effect next time you connect to a private server.", color = TextDim, fontSize = 12.sp)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(apps, key = { it.first }) { (pkg, label) ->
                        val on = pkg in chosen
                        Row(
                            Modifier.fillMaxWidth().clickable { chosen = if (on) chosen - pkg else chosen + pkg }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(on, { chosen = if (on) chosen - pkg else chosen + pkg }, colors = CheckboxDefaults.colors(checkedColor = Mint))
                            Text(label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ prefs.excludedApps = chosen; onClose() }) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

@Composable
private fun Section(title: String) {
    Text(title.uppercase(), color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
}

@Composable
private fun ToggleRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, color = TextDim, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Mint, checkedThumbColor = Bg))
    }
}

@Composable
private fun LinkRow(title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, color = TextDim, fontSize = 13.sp)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = TextDim)
    }
}
