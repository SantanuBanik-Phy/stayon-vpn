package app.openlane.vpn.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.ProtonAccount
import app.openlane.vpn.data.ProtonServers
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Target
import app.openlane.vpn.data.VpnProvider
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.shape.RoundedCornerShape
import app.openlane.vpn.data.ProtonPlan
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.SectionTitle
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.theme.Amber
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch

/** Proton VPN: the person's own login (kept encrypted on the phone) and Proton's free servers by country. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProtonScreen(onBack: () -> Unit, onConnect: (Target) -> Unit) {
    val info by ProtonAccount.info.collectAsState()
    val servers by ProtonServers.servers.collectAsState()
    val ping by ProtonServers.ping.collectAsState()
    val pinging by ProtonServers.pinging.collectAsState()
    val status by VpnController.status.collectAsState()
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var editing by remember { mutableStateOf(!info.saved) }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val plan by ProtonAccount.plan.collectAsState()

    LaunchedEffect(Unit) {
        runCatching { ProtonServers.refreshIfStale() }
        if (!status.isActive && ProtonServers.ping.value.isEmpty()) runCatching { ProtonServers.measure() }
    }

    val connect: (Target) -> Unit = { t ->
        if (!ProtonAccount.info.value.saved && app.openlane.vpn.data.WgProfiles.forTarget(t).isEmpty()) {
            Toast.makeText(ctx, I18n.tr("Add your Proton login first."), Toast.LENGTH_SHORT).show()
        } else {
            Settings.setProvider(VpnProvider.PROTON)
            Settings.setHomeMode(app.openlane.vpn.data.HomeMode.VPN)
            onConnect(t)
        }
    }

    Column(
        Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Proton VPN", style = MaterialTheme.typography.titleLarge)
                Text(if (info.saved) "Login saved · ${plan.label}" else "Proton servers with your own Proton login",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (info.saved) ProtonViolet else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // ---- the honest summary ----
        AppCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Key, ProtonViolet, 40)
                    Spacer(Modifier.width(12.dp))
                    Text("Proton VPN in Openlane", style = MaterialTheme.typography.titleMedium)
                }
                Bullet("Proton Free: 10 countries (Singapore, Japan, Netherlands, USA, Canada, Romania, Poland, Norway, Switzerland, Mexico). One device at a time.")
                Bullet("A paid Proton plan (VPN Plus, Unlimited) unlocks all ${ProtonServers.countryCount} countries, India, UK and Bangladesh included.")
                Bullet("Openlane learns your plan by itself: the first time a paid country lets you in, everything unlocks. You can also set it below.")
                Bullet("You need your own account from proton.me. Openlane never creates accounts or stores your login anywhere but this phone.")
            }
        }

        // ---- login ----
        SectionTitle("Your Proton login (OpenVPN)")
        if (info.saved && !editing) {
            AppCard {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = ProtonViolet)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("OpenVPN username ${info.maskedUser}", style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(4.dp))
                                Text(if (info.encrypted) "Encrypted with this phone's secure key store" else "Saved in Openlane's private storage",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { editing = true; user = ""; pass = "" }) { Text("Change login") }
                        TextButton(onClick = {
                            ProtonAccount.clear()
                            editing = true
                            Toast.makeText(ctx, I18n.tr("Proton login removed from this phone"), Toast.LENGTH_SHORT).show()
                        }) { Text("Remove") }
                    }
                }
            }
        } else {
            AppCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Use the OpenVPN / IKEv2 username and password, not your Proton email. Sign in at account.protonvpn.com, then Account → OpenVPN username, and copy both.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://account.protonvpn.com/login")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) {
                        Icon(Icons.Rounded.Public, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                        Text("Open Proton account page")
                    }
                    val saveLogin = {
                        if (user.isNotBlank() && pass.isNotEmpty()) {
                            focus.clearFocus()
                            if (ProtonAccount.save(user, pass)) {
                                user = ""; pass = ""; editing = false
                                Toast.makeText(ctx, I18n.tr("Proton login saved, encrypted on this phone"), Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    OutlinedTextField(
                        value = user, onValueChange = { user = it.trim() },
                        label = { Text("OpenVPN username") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                        isError = ProtonAccount.looksLikeEmail(user),
                        supportingText = if (ProtonAccount.looksLikeEmail(user)) ({ Text("That looks like an email. Proton's OpenVPN username is a random-looking text.") }) else null,
                        modifier = Modifier.fillMaxWidth().testTag("proton_user"),
                    )
                    OutlinedTextField(
                        value = pass, onValueChange = { pass = it },
                        label = { Text("OpenVPN password") }, singleLine = true,
                        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (showPass) "Hide password" else "Show password")
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { saveLogin() }),
                        modifier = Modifier.fillMaxWidth().testTag("proton_pass"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { saveLogin() },
                            enabled = user.isNotBlank() && pass.isNotEmpty(),
                        ) { Text("Save login") }
                        if (info.saved) TextButton(onClick = { editing = false }) { Text("Cancel") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text("Encrypted on this phone with a key that can't leave it. Only sent to Proton's VPN server when you connect.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // ---- plan ----
        if (info.saved) {
            SectionTitle("Your Proton plan")
            AppCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProtonPlan.entries.forEach { p ->
                            FilterChip(
                                selected = plan == p, onClick = { ProtonAccount.setPlan(p) },
                                label = { Text(when (p) { ProtonPlan.UNKNOWN -> "Auto"; ProtonPlan.FREE -> "Free"; ProtonPlan.PAID -> "Plus / paid" }, maxLines = 1) },
                                leadingIcon = if (p == ProtonPlan.PAID) ({ Icon(Icons.Rounded.WorkspacePremium, null, tint = PlusGold, modifier = Modifier.size(16.dp)) }) else null,
                            )
                        }
                    }
                    Text(
                        when (plan) {
                            ProtonPlan.UNKNOWN -> "Detecting: free countries work now. Tap a gold country to try it; if your plan allows it, every country unlocks."
                            ProtonPlan.FREE -> "Proton Free: 10 countries. Upgraded? Pick Auto or Plus and connect to a paid country."
                            ProtonPlan.PAID -> "Paid plan: all ${ProtonServers.countryCount} countries are open, and Fastest picks from them too."
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ---- WireGuard: the fastest way in ----
        WireGuardSection(onConnect = { t ->
            Settings.setProvider(VpnProvider.PROTON)
            Settings.setHomeMode(app.openlane.vpn.data.HomeMode.VPN)
            onConnect(t)
        })

        // ---- servers ----
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Servers by country", Modifier.weight(1f))
            if (pinging) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else IconButton(onClick = { scope.launch { runCatching { ProtonServers.measure() } } }) {
                Icon(Icons.Rounded.NetworkCheck, "Test ping", tint = MaterialTheme.colorScheme.primary)
            }
        }
        AppCard(onClick = { connect(Target.Proton(null)) }) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("⚡", fontSize = 26.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Fastest Proton server", style = MaterialTheme.typography.titleMedium)
                    Text("Openlane pings them from your phone and picks the quickest", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.PlayArrow, "Connect fastest Proton", tint = ProtonViolet)
            }
        }
        if (servers.isEmpty()) {
            Text("Loading Proton's server list…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
            placeholder = { Text("Search ${ProtonServers.countryCount} countries") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
        )
        val q = query.trim()
        ProtonServers.countries(servers, ping).filter { g ->
            q.isEmpty() || Countries.name(g.code).contains(q, true) || g.code.equals(q, true) || g.cities.any { it.contains(q, true) }
        }.forEach { g ->
            val expanded = open == g.code
            val lockedC = g.paidOnly && plan == ProtonPlan.FREE
            val goC: (Target) -> Unit = { t ->
                if (lockedC) Toast.makeText(ctx, I18n.tr("Needs a paid Proton plan. Set your plan to Auto or Plus if you upgraded."), Toast.LENGTH_LONG).show()
                else connect(t)
            }
            AppCard {
                Column(Modifier.animateContentSize()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { open = if (expanded) null else g.code }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(Countries.flag(g.code), fontSize = 28.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Countries.name(g.code), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                                if (g.paidOnly && plan != ProtonPlan.PAID) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(if (lockedC) Icons.Rounded.Lock else Icons.Rounded.WorkspacePremium, "Needs a paid plan", tint = PlusGold, modifier = Modifier.size(16.dp))
                                }
                            }
                            Text(g.cities.joinToString(" · ").ifBlank { "${g.servers.size} servers" } + "  ·  ${g.servers.size} servers",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        PingPill(g.bestPing)
                        IconButton(onClick = { goC(Target.Proton(g.code)) }) {
                            Icon(Icons.Rounded.PlayArrow, "Connect ${Countries.name(g.code)}", tint = ProtonViolet)
                        }
                        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AnimatedVisibility(expanded) {
                        Column {
                            g.servers.sortedWith(compareBy({ ping[it.name] == null }, { ping[it.name] ?: 0 })).forEach { s ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                Row(
                                    Modifier.fillMaxWidth().clickable { goC(Target.Single("pv:${s.name}:udp")) }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(s.name.replace("-FREE", " free"), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                        Text(s.city, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    PingPill(ping[s.name])
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.Warning, null, Modifier.size(16.dp), tint = Amber)
            Spacer(Modifier.width(8.dp))
            Text(
                "Openlane isn't made by Proton. It connects to Proton's servers with the standard OpenVPN settings Proton " +
                    "publishes, using your own login, the same way Proton's guides for other OpenVPN apps do. Server list from the " +
                    "open-source gluetun project, refreshed by Openlane.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Bullet(text: String) {
    Row {
        Text("•", color = ProtonViolet, modifier = Modifier.padding(end = 8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
