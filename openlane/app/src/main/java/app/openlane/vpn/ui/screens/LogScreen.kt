package app.openlane.vpn.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.openlane.vpn.BuildConfig
import app.openlane.vpn.ui.theme.Amber
import app.openlane.vpn.ui.theme.Coral
import app.openlane.vpn.vpn.VpnController

@Composable
fun LogScreen(onBack: () -> Unit) {
    val lines by VpnController.log.collectAsState()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val list = rememberLazyListState()

    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.scrollToItem(lines.size - 1) }

    fun fullText() = "Openlane VPN ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE}\n" + lines.joinToString("\n")

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Connection log", style = MaterialTheme.typography.titleLarge)
                Text("${lines.size} lines · stays on this phone", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { clipboard.setText(AnnotatedString(fullText())) }) { Icon(Icons.Rounded.ContentCopy, "Copy") }
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, fullText())
                runCatching { ctx.startActivity(Intent.createChooser(send, "Share log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }) { Icon(Icons.Rounded.Share, "Share") }
            IconButton(onClick = { VpnController.clearLog() }) { Icon(Icons.Rounded.DeleteSweep, "Clear") }
        }
        if (lines.isEmpty()) {
            Text("Nothing yet. Connect once and every step shows here.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp))
        }
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            items(lines) { line ->
                val color = when {
                    line.contains("error", true) || line.contains("fatal", true) || line.contains("failed", true) -> Coral
                    line.contains("warn", true) || line.contains("retry", true) || line.contains("reconnect", true) -> Amber
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp, color = color)
            }
        }
    }
}
