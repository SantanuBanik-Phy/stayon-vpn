package app.openlane.vpn.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.WgProfiles
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A WireGuard profile waiting for the person's OK. Files shared to Openlane, opened with it, picked in the
 * app or pasted all come here, and nothing is saved until they tap Import.
 */
object WgImport {
    data class Pending(val text: String, val fileName: String?, val info: WgProfiles.Info)

    val pending = MutableStateFlow<Pending?>(null)

    /** Offers [text] for import. Returns false (and says so) when it isn't a WireGuard profile. */
    fun offer(context: Context, text: String?, fileName: String? = null): Boolean {
        val t = text?.takeIf { it.length < 64_000 }?.replace("\r\n", "\n")
        val info = t?.let { WgProfiles.inspect(it, fileName) }
        if (t == null || info == null) {
            Toast.makeText(context, I18n.tr("That isn't a WireGuard file. Download one from your Proton account: Downloads, WireGuard configuration."), Toast.LENGTH_LONG).show()
            return false
        }
        pending.value = Pending(t, fileName, info)
        return true
    }

    fun readUri(context: Context, uri: Uri): Pair<String?, String?> {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { s -> String(s.readNBytesCompat(64_000), Charsets.UTF_8) }
        }.getOrNull()
        return text to name
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() < max) {
            val n = read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Handles a SEND or VIEW intent. Returns true when it was a WireGuard import attempt. */
    fun handleIntent(context: Context, intent: Intent?): Boolean {
        intent ?: return false
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                if (stream != null) {
                    val (text, name) = readUri(context, stream)
                    offer(context, text, name)
                } else offer(context, intent.getStringExtra(Intent.EXTRA_TEXT))
                true
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return false
                if (uri.scheme != "content" && uri.scheme != "file") return false
                val (text, name) = readUri(context, uri)
                offer(context, text, name)
                true
            }
            else -> false
        }
    }
}

/** The "Import WireGuard profile?" dialog. Shown over every screen while a profile waits for an OK. */
@Composable
fun WgImportDialog() {
    val p by WgImport.pending.collectAsState()
    val pending = p ?: return
    val ctx = LocalContext.current
    var name by remember(pending) { mutableStateOf(pending.info.name) }
    AlertDialog(
        onDismissRequest = { WgImport.pending.value = null },
        icon = { Icon(Icons.Rounded.Bolt, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Import WireGuard profile?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Countries.flag(pending.info.countryCode), fontSize = 26.sp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            if (pending.info.countryCode.isNotBlank()) Countries.name(pending.info.countryCode) else "WireGuard server",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text("${pending.info.host}:${pending.info.port}" + if (pending.info.proton) " · Proton VPN" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text("Name") },
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text("Its private key is encrypted on this phone and never leaves it.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                WgProfiles.add(pending.text, name, pending.fileName)
                    .onSuccess {
                        Toast.makeText(ctx, I18n.tr("WireGuard profile saved. Tap it to connect."), Toast.LENGTH_SHORT).show()
                        Nav.open.value = "proton"
                    }
                    .onFailure { Toast.makeText(ctx, I18n.tr(it.message ?: "Couldn't save it."), Toast.LENGTH_LONG).show() }
                WgImport.pending.value = null
            }) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = { WgImport.pending.value = null }) { Text("Cancel") } },
    )
}
