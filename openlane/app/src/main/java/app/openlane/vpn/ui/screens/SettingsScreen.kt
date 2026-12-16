package app.openlane.vpn.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import app.openlane.vpn.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.openlane.vpn.BuildConfig
import app.openlane.vpn.data.AutoTarget
import app.openlane.vpn.data.DnsMode
import app.openlane.vpn.data.ProtoPref
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.SplitMode
import app.openlane.vpn.ui.ThemeGallery
import app.openlane.vpn.data.AppLanguage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material3.Slider
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import app.openlane.vpn.data.Updater
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.RadioRow
import app.openlane.vpn.ui.SectionTitle
import app.openlane.vpn.ui.SettingRow
import app.openlane.vpn.ui.SwitchRow
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(openApps: () -> Unit, openLog: () -> Unit, openProxy: () -> Unit, openProton: () -> Unit = {}) {
    val protonInfo by app.openlane.vpn.data.ProtonAccount.info.collectAsState()
    val viaProxy by Settings.vpnViaProxy.collectAsState()
    val ctx = LocalContext.current
    val killSwitch by Settings.killSwitch.collectAsState()
    val failover by Settings.autoFailover.collectAsState()
    val health by Settings.healthCheck.collectAsState()
    val verify by Settings.verifyExit.collectAsState()
    val dropAlert by Settings.dropAlert.collectAsState()
    val dns by Settings.dnsMode.collectAsState()
    val customDns by Settings.customDns.collectAsState()
    val split by Settings.splitMode.collectAsState()
    val splitApps by Settings.splitApps.collectAsState()
    val proto by Settings.protoPref.collectAsState()
    val allowLan by Settings.allowLan.collectAsState()
    val boot by Settings.connectOnBoot.collectAsState()
    val launch by Settings.connectOnLaunch.collectAsState()
    val autoTarget by Settings.autoTarget.collectAsState()
    val proxy by Settings.proxy.collectAsState()
    val glassOn by Settings.glassOn.collectAsState()
    val language by Settings.language.collectAsState()
    val glassOpacity by Settings.glassOpacity.collectAsState()
    val motion by Settings.motion.collectAsState()
    val dynamic by Settings.dynamicColor.collectAsState()
    val status by VpnController.status.collectAsState()

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 2.dp))
        if (status.isActive) {
            Text("Changes to DNS, split tunnelling and LAN apply the next time you connect.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 2.dp))
        }

        SectionTitle("Language")
        AppCard {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(AppLanguage.EN to "English", AppLanguage.BN to "বাংলা", AppLanguage.AUTO to "Auto").forEach { (l, name) ->
                    val on = language == l
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                            .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .border(if (on) 1.5.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(16.dp))
                            .clickable { Settings.setLanguage(l) }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(when (l) { AppLanguage.EN -> "Aa"; AppLanguage.BN -> "অ আ"; AppLanguage.AUTO -> "⚙" },
                            style = MaterialTheme.typography.titleMedium, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(6.dp))
                        androidx.compose.material3.Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        SectionTitle("Look & feel")
        AppCard {
            Column(Modifier.padding(vertical = 14.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                app.openlane.vpn.ui.AppearancePicker(Modifier.padding(horizontal = 14.dp))
                Spacer(Modifier.height(14.dp))
                Text("Colour theme", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                ThemeGallery(Modifier.padding(horizontal = 10.dp), columns = 5)
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(Icons.Rounded.BlurOn, "Glass effect", "Frosted see-through cards. Turn off for solid cards", glassOn, onChange = Settings::setGlassOn)
                AnimatedVisibility(visible = glassOn) {
                    Column(Modifier.padding(start = 66.dp, end = 20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Glass transparency", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text(
                                when {
                                    glassOpacity < 0.2f -> "Clear"
                                    glassOpacity < 0.5f -> "Frosted"
                                    glassOpacity < 0.8f -> "Milky"
                                    else -> "Almost solid"
                                },
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = 1f - glassOpacity,
                            onValueChange = { Settings.setGlassOpacity(1f - it) },
                            steps = 4,
                        )
                        Row {
                            Text("Less see-through", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Text("More see-through", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                SwitchRow(Icons.Rounded.Animation, "Moving background", "Slowly drifting colour glow. Turn off to save a little battery", motion, onChange = Settings::setMotion)
                if (Build.VERSION.SDK_INT >= 31) {
                    SwitchRow(Icons.Rounded.ColorLens, "Match my wallpaper", "Use Material You accent colours with the theme's backdrop", dynamic, onChange = Settings::setDynamicColor)
                }
            }
        }

        SectionTitle("Stay protected")
        AppCard {
            Column {
                SwitchRow(Icons.Rounded.Shield, "Kill switch", "Block the internet while the VPN reconnects, so nothing leaks", killSwitch, onChange = Settings::setKillSwitch)
                SettingRow(Icons.Rounded.Block, "Block connections without VPN",
                    "Android's own always-on lock. Turn on \"Always-on VPN\" and \"Block connections\" for Openlane.",
                    onClick = { openVpnSettings(ctx) }) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }
                SwitchRow(Icons.Rounded.SwapHoriz, "Auto-switch servers", "If a server fails or drops, move to the next best one by itself", failover, onChange = Settings::setAutoFailover)
                SwitchRow(Icons.Rounded.HealthAndSafety, "Dead-connection detection", "Spot \"connected but nothing loads\" and fix it", health, onChange = Settings::setHealthCheck)
                SwitchRow(Icons.Rounded.TravelExplore, "Verify location", "Check where your traffic really comes out after connecting", verify, onChange = Settings::setVerifyExit)
                SwitchRow(Icons.Rounded.NotificationsActive, "Drop alerts", "Loud notification if the VPN goes down", dropAlert, onChange = Settings::setDropAlert)
            }
        }

        SectionTitle("DNS & blocking")
        AppCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                DnsMode.entries.forEach { m ->
                    RadioRow(m.label, m.blurb, dns == m) { Settings.setDnsMode(m) }
                }
                if (dns == DnsMode.CUSTOM) {
                    var text by remember { mutableStateOf(customDns) }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it; Settings.setCustomDns(it) },
                        label = { Text("DNS servers, comma separated") },
                        placeholder = { Text("1.1.1.1, 8.8.8.8") },
                        singleLine = true,
                        isError = text.isNotBlank() && Settings.dnsServers().isEmpty(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }

        SectionTitle("Split tunnelling")
        AppCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                RadioRow("All apps use the VPN", null, split == SplitMode.OFF) { Settings.setSplitMode(SplitMode.OFF) }
                RadioRow("Skip the VPN for chosen apps", "Banking or local apps go direct", split == SplitMode.EXCLUDE) { Settings.setSplitMode(SplitMode.EXCLUDE) }
                RadioRow("Only chosen apps use the VPN", "Everything else goes direct", split == SplitMode.INCLUDE) { Settings.setSplitMode(SplitMode.INCLUDE) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow(Icons.AutoMirrored.Rounded.CallSplit, "Choose apps",
                    if (splitApps.isEmpty()) "Tap to pick apps" else "${splitApps.size} app${if (splitApps.size == 1) "" else "s"} chosen",
                    onClick = openApps) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        SectionTitle("Connection")
        AppCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                Text("Protocol", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                Text("TCP gets through strict Wi-Fi and firewalls. UDP is usually faster.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProtoPref.entries.forEach { p ->
                        FilterChip(selected = proto == p, onClick = { Settings.setProtoPref(p) },
                            label = { Text(when (p) { ProtoPref.ANY -> "Automatic"; ProtoPref.TCP -> "TCP"; ProtoPref.UDP -> "UDP" }) })
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Rotating IP", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                Text("Move to a fresh server (and a new address) every few minutes while connected. Harder to track.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                val rotate by Settings.rotateMinutes.collectAsState()
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 10 to "10 min", 30 to "30 min", 60 to "1 hour").forEach { (m, label) ->
                        FilterChip(selected = rotate == m, onClick = { Settings.setRotateMinutes(m) }, label = { Text(label) })
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow(Icons.Rounded.Router, "Proxy",
                    when {
                        !proxy.enabled -> "Not set up. Use one for proxy-only mode, or if your network blocks VPNs"
                        viaProxy -> "${proxy.label}  ·  VPN goes through it (TCP servers only)"
                        else -> "${proxy.label}  ·  used by proxy-only mode"
                    },
                    onClick = openProxy) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow(Icons.Rounded.Key, "Proton VPN account",
                    if (protonInfo.saved) "Login saved (${protonInfo.maskedUser}), encrypted on this phone" else "Add your Proton login: free plan gets 10 countries, paid plans every country",
                    onClick = openProton) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (Build.VERSION.SDK_INT >= 33) {
                    SwitchRow(Icons.Rounded.Lan, "Allow local network", "Printers, Chromecast and your router stay reachable", allowLan, onChange = Settings::setAllowLan)
                } else {
                    SwitchRow(Icons.Rounded.Lan, "Allow local network", "Needs Android 13 or newer", false, enabled = false) {}
                }
            }
        }

        SectionTitle("Auto-connect")
        AppCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                SwitchRow(Icons.Rounded.PowerSettingsNew, "Connect when the phone starts", null, boot, onChange = Settings::setConnectOnBoot)
                SwitchRow(Icons.Rounded.PlayCircle, "Connect when I open the app", null, launch, onChange = Settings::setConnectOnLaunch)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Auto-connect goes to", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                RadioRow("Where I was last", null, autoTarget == AutoTarget.LAST) { Settings.setAutoTarget(AutoTarget.LAST) }
                RadioRow("Fastest server", null, autoTarget == AutoTarget.BEST) { Settings.setAutoTarget(AutoTarget.BEST) }
                RadioRow("My favourite", "The first country or server you starred", autoTarget == AutoTarget.FAVORITE) { Settings.setAutoTarget(AutoTarget.FAVORITE) }
            }
        }

        SectionTitle("App updates")
        AppCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                val up by Updater.state.collectAsState()
                val autoUp by Settings.autoUpdate.collectAsState()
                val scope = rememberCoroutineScope()
                val line = when (val u = up) {
                    Updater.State.Checking -> "Checking…"
                    Updater.State.UpToDate -> "You have the newest version"
                    is Updater.State.Available -> "Version ${u.info.versionName} is available"
                    is Updater.State.Downloading -> "Downloading ${u.info.versionName}… ${(u.progress * 100).toInt()}%"
                    is Updater.State.Ready -> "Version ${u.info.versionName} downloaded, ready to install"
                    is Updater.State.Failed -> u.message
                    Updater.State.Idle -> "Tap to check now"
                }
                SettingRow(Icons.Rounded.SystemUpdate, "Openlane ${Updater.currentVersion}", line, onClick = {
                    when (val u = up) {
                        is Updater.State.Available -> scope.launch { Updater.downloadAndInstall(ctx, u.info) }
                        is Updater.State.Ready -> Updater.install(ctx, u.file)
                        is Updater.State.Downloading, Updater.State.Checking -> Unit
                        else -> {
                            Settings.setSkipVersion(0)
                            scope.launch { Updater.check(force = true) }
                        }
                    }
                })
                SwitchRow(Icons.Rounded.Autorenew, "Check for updates automatically", "Looks for a new version when you open the app", autoUp,
                    onChange = Settings::setAutoUpdate)
            }
        }

        SectionTitle("Help & about")
        AppCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                SettingRow(Icons.AutoMirrored.Rounded.ReceiptLong, "Connection log", "Copy it if something goes wrong", onClick = openLog)
                SettingRow(Icons.Rounded.PhoneAndroid, "Battery optimisation",
                    "If Android stops the VPN in the background, set Openlane to \"Unrestricted\"", onClick = { openAppSettings(ctx) }) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null)
                }
                SettingRow(Icons.Rounded.Info, "Openlane VPN ${BuildConfig.VERSION_NAME}",
                    "No ads, no account, no tracking, no time limits. Nothing about you is collected or sent anywhere by the app.")
                SettingRow(Icons.Rounded.Favorite, "Credits",
                    "Free servers by the VPN Gate project (University of Tsukuba) and its volunteers. Tunnel engine: OpenVPN 2.7 (GPLv2), built from the ics-openvpn sources with a small fix for SOCKS5 logins.")
                SettingRow(Icons.Rounded.Autorenew, "About free servers",
                    "Volunteer servers can see your traffic like any ISP would, and VPN Gate keeps connection logs. Use HTTPS sites, and import your own server for sensitive use. Openlane remembers every free server it has seen in the last day and a half (a week for India, UK, Bangladesh and USA), so more countries show up than in the official list.")
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    TextButton(onClick = { open(ctx, "https://www.vpngate.net/en/about_overview.aspx") }) { Text("VPN Gate") }
                    TextButton(onClick = { open(ctx, "https://openvpn.net/community/") }) { Text("OpenVPN") }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun openVpnSettings(ctx: android.content.Context) {
    runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

private fun openAppSettings(ctx: android.content.Context) {
    runCatching {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun open(ctx: android.content.Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
