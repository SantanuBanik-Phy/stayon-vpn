package app.openlane.vpn.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import app.openlane.vpn.ui.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.ProxyConfig
import app.openlane.vpn.data.ProxyType
import app.openlane.vpn.data.Settings
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.SectionTitle
import app.openlane.vpn.ui.theme.Coral
import app.openlane.vpn.vpn.ProxyCheck
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProxyScreen(onBack: () -> Unit) {
    val saved by Settings.proxy.collectAsState()
    val viaProxy by Settings.vpnViaProxy.collectAsState()
    val status by VpnController.status.collectAsState()
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var type by remember { mutableStateOf(saved.type) }
    var host by remember { mutableStateOf(saved.host) }
    var port by remember { mutableStateOf(if (saved.port > 0) saved.port.toString() else "") }
    var user by remember { mutableStateOf(saved.user) }
    var pass by remember { mutableStateOf(saved.pass) }
    var showPass by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ProxyCheck.Result?>(null) }
    val hostFocus = remember { FocusRequester() }
    var focusAsk by remember { mutableIntStateOf(0) }
    LaunchedEffect(focusAsk) {
        if (focusAsk > 0) { delay(350); runCatching { hostFocus.requestFocus() } }
    }

    fun looksLikeLink(text: String) = "://" in text || '@' in text || text.count { it == ':' } >= 3

    /** What the fields describe. A whole link typed into the address field counts too. */
    fun draft(): ProxyConfig {
        val fields = ProxyConfig(type, host.trim(), port.trim().toIntOrNull() ?: 0, user.trim(), pass)
        if (!looksLikeLink(host)) return fields
        val p = ProxyConfig.parse(host, type) ?: return fields
        return if (p.hasAuth) p else p.copy(user = fields.user, pass = fields.pass)
    }

    /** Fills every field from a link such as socks5://user:pass@host:port. */
    fun fillFrom(text: String): Boolean {
        if (!looksLikeLink(text)) return false
        val p = ProxyConfig.parse(text, type) ?: return false
        type = p.type; host = p.host; port = p.port.toString()
        if (p.hasAuth) { user = p.user; pass = p.pass }
        result = null
        return true
    }

    Column(
        Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Proxy", style = MaterialTheme.typography.titleLarge)
                Text(if (saved.enabled) "Saved: ${saved.label}" else "Off", style = MaterialTheme.typography.bodySmall,
                    color = if (saved.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        AppCard {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Router, MaterialTheme.colorScheme.secondary, 44)
                Spacer(Modifier.width(12.dp))
                Text(
                    "Save an HTTP or SOCKS5 proxy here. On Home, pick \"Proxy only\" to send every app through it without a VPN server. " +
                        "You can also send the VPN itself through it, for networks that block VPNs.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionTitle("Proxy type")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProxyType.entries.forEach { t ->
                FilterChip(
                    selected = type == t,
                    onClick = {
                        type = t; result = null
                        if (t != ProxyType.OFF && host.isEmpty()) focusAsk++
                        if (t == ProxyType.OFF && saved.enabled) {
                            Settings.setProxy(saved.copy(type = ProxyType.OFF))
                            Toast.makeText(ctx, app.openlane.vpn.data.I18n.tr("Proxy turned off"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    label = { Text(t.label) },
                )
            }
        }

        AnimatedVisibility(visible = type != ProxyType.OFF) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppCard {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = host,
                            // A paste arrives in one go: split it into the fields. Typed links are split on Test or Save.
                            onValueChange = { if (it.length - host.length < 2 || !fillFrom(it)) { host = it.trim(); result = null } },
                            label = { Text("Proxy address") },
                            placeholder = { Text("1.2.3.4, proxy.example.com, or paste a link") },
                            singleLine = true,
                            trailingIcon = {
                                if (host.isNotEmpty()) {
                                    IconButton(onClick = { host = ""; port = ""; user = ""; pass = ""; result = null; focusAsk++ }) {
                                        Icon(Icons.Rounded.Clear, "Clear address")
                                    }
                                } else {
                                    IconButton(onClick = {
                                        val clip = clipboard.getText()?.text.orEmpty()
                                        if (!fillFrom(clip)) host = clip.trim()
                                    }) { Icon(Icons.Rounded.ContentPaste, "Paste proxy") }
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth().focusRequester(hostFocus).testTag("proxy_host"),
                        )
                        OutlinedTextField(
                            value = port,
                            onValueChange = { v -> port = v.filter { it.isDigit() }.take(5); result = null },
                            label = { Text("Port") },
                            placeholder = { Text(if (type == ProxyType.SOCKS5) "1080" else "8080") },
                            singleLine = true,
                            isError = port.isNotEmpty() && (port.toIntOrNull() ?: 0) !in 1..65535,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth().testTag("proxy_port"),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = user,
                                onValueChange = { user = it; result = null },
                                label = { Text("Username") },
                                placeholder = { Text("optional") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.weight(1f).testTag("proxy_user"),
                            )
                            OutlinedTextField(
                                value = pass,
                                onValueChange = { pass = it; result = null },
                                label = { Text("Password") },
                                placeholder = { Text("optional") },
                                singleLine = true,
                                visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPass = !showPass }) {
                                        Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            if (showPass) "Hide password" else "Show password")
                                    }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                modifier = Modifier.weight(1f).testTag("proxy_pass"),
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            focus.clearFocus()
                            val d = draft()
                            fillFrom(host)
                            testing = true; result = null
                            scope.launch {
                                result = ProxyCheck.test(ctx, d)
                                testing = false
                            }
                        },
                        enabled = !testing && draft().enabled,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Test proxy")
                    }
                    Button(
                        onClick = {
                            focus.clearFocus()
                            val d = draft()
                            fillFrom(host)
                            Settings.setProxy(d)
                            app.openlane.vpn.data.ProxyStore.remember(d)
                            result?.takeIf { it.ok }?.let { r -> app.openlane.vpn.data.ProxyStore.record(d, true, r.ms, r.ip, r.country) }
                            Toast.makeText(
                                ctx,
                                app.openlane.vpn.data.I18n.tr(if (status.isActive) "Proxy saved. It's used from the next connection." else "Proxy saved. Start it from Home → Proxy only"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        enabled = draft().enabled,
                        modifier = Modifier.weight(1f),
                    ) { Text("Save & use") }
                }

                app.openlane.vpn.ui.AppCard {
                    app.openlane.vpn.ui.SwitchRow(
                        Icons.Rounded.Router, "Send the VPN through this proxy too",
                        "For networks that block VPNs. Only TCP servers can be used this way.",
                        viaProxy, onChange = Settings::setVpnViaProxy,
                    )
                }

                result?.let { r ->
                    AppCard {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (r.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null,
                                tint = if (r.ok) MaterialTheme.colorScheme.primary else Coral)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(r.message, style = MaterialTheme.typography.titleSmall, color = if (r.ok) MaterialTheme.colorScheme.primary else Coral)
                                if (r.ok) {
                                    val where = r.country?.let { "${Countries.flag(it)} ${Countries.name(it)}" } ?: ""
                                    Text("Exit address ${r.ip}  $where  ·  ${r.ms} ms", style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        Text(
            "Your proxy login stays on this phone, encrypted. In proxy-only mode the proxy sees which sites you visit (not the content of HTTPS pages). " +
                "Formats you can paste: host:port, user:pass@host:port, http://… or socks5://…",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Spacer(Modifier.height(24.dp))
    }
}
