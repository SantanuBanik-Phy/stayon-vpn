package app.openlane.vpn.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.Updater
import app.openlane.vpn.ui.theme.Coral
import app.openlane.vpn.ui.theme.Mint
import kotlinx.coroutines.launch

/** A glass card that slides in at the top when a new version is out, and runs the update. */
@Composable
fun UpdateBanner() {
    val state by Updater.state.collectAsState()
    val skip by Settings.skipVersion.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val info = when (val s = state) {
        is Updater.State.Available -> s.info.takeIf { it.versionCode != skip }
        is Updater.State.Downloading -> s.info
        is Updater.State.Ready -> s.info
        is Updater.State.Failed -> s.info
        else -> null
    }

    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(info != null, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            val i = info ?: return@AnimatedVisibility
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), strong = true).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.SystemUpdate, Mint, 40)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Openlane ${i.versionName} is here", style = MaterialTheme.typography.titleMedium)
                        Text(
                            i.notes.ifBlank { "A newer version with fixes and improvements." },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                when (val s = state) {
                    is Updater.State.Downloading -> {
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                        Text("Downloading… ${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                    is Updater.State.Ready -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!Updater.canInstall(ctx)) {
                            Text("Allow Openlane to install updates, then tap Install.", style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
                        } else Spacer(Modifier.weight(1f))
                        Button(onClick = { Updater.install(ctx, s.file) }) { Text("Install") }
                    }
                    is Updater.State.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.message, color = Coral, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { Updater.downloadAndInstall(ctx, i) } }) { Text("Retry") }
                    }
                    else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { Settings.setSkipVersion(i.versionCode) }) { Text("Later") }
                        Button(onClick = { scope.launch { Updater.downloadAndInstall(ctx, i) } }) { Text("Update now") }
                    }
                }
            }
        }
    }
}
