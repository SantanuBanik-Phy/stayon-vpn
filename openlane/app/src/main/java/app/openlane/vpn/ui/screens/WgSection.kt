package app.openlane.vpn.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.Target
import app.openlane.vpn.data.WgProfiles
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.SectionTitle
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.WgImport
import app.openlane.vpn.vpn.VpnController

/**
 * WireGuard, the fastest engine: import the .conf files Proton gives every account (free and paid), or any
 * other WireGuard server's file, then connect with one tap. Proton mode on Home uses these first.
 */
@Composable
fun WireGuardSection(onConnect: (Target) -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val profiles by WgProfiles.servers.collectAsState()
    val ping by WgProfiles.ping.collectAsState()
    val status by VpnController.status.collectAsState()
    var deleting by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val (text, name) = WgImport.readUri(ctx, uri)
            WgImport.offer(ctx, text, name)
        }
    }
    LaunchedEffect(profiles.size) { if (profiles.isNotEmpty() && !status.isActive) runCatching { WgProfiles.measure() } }

    SectionTitle("WireGuard · fastest")
    AppCard {
        Column(Modifier.animateContentSize()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF2FD9B9), Color(0xFF4C7DFF), Color(0xFF8B5CF6)))),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Bolt, null, tint = Color.White) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("WireGuard engine", style = MaterialTheme.typography.titleMedium)
                    Text("Connects in about a second and is usually faster than OpenVPN. Works with Proton Free and paid.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (profiles.isEmpty()) {
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Step("1", "Open account.protonvpn.com and sign in.")
                    Step("2", "Downloads → WireGuard configuration: pick a platform (Android), a server, then Create.")
                    Step("3", "Download the .conf file and import it here (or share it to Openlane).")
                }
            }
            profiles.forEach { s ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                val active = status.isActive && status.server?.id == s.id
                Row(
                    Modifier.fillMaxWidth().clickable { onConnect(Target.Single(s.id)) }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.flag, fontSize = 24.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(s.countryName, s.operator.ifBlank { null }, if (active) I18n.tr("connected") else null).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    PingPill(ping[s.id])
                    IconButton(onClick = { deleting = s.id }) {
                        Icon(Icons.Rounded.DeleteOutline, "Remove ${s.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onConnect(Target.Single(s.id)) }) {
                        Icon(Icons.Rounded.PlayArrow, "Connect ${s.name}", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { runCatching { picker.launch(arrayOf("*/*")) } }) {
                    Icon(Icons.Rounded.FileOpen, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import WireGuard file")
                }
                OutlinedButton(onClick = {
                    val text = clipboard.getText()?.text
                    if (text.isNullOrBlank()) Toast.makeText(ctx, I18n.tr("Copy the WireGuard file's text first."), Toast.LENGTH_SHORT).show()
                    else WgImport.offer(ctx, text)
                }) {
                    Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste")
                }
            }
            Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (profiles.isEmpty()) "Each file holds a private key. Openlane encrypts it on this phone and never uploads it."
                    else "Proton mode on Home uses these first, fastest one first. Keys are encrypted on this phone.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    deleting?.let { id ->
        val s = WgProfiles.byId(id)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove this WireGuard profile?") },
            text = { Text((s?.name ?: "") + "\n" + I18n.tr("You can import it again later from your Proton account.")) },
            confirmButton = {
                TextButton(onClick = {
                    if (status.isActive && status.server?.id == id) VpnController.disconnect(ctx)
                    WgProfiles.remove(id); deleting = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Step(n: String, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(20.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center) {
            Text(n, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
