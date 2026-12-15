package app.openlane.vpn.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.openlane.vpn.data.I18n
import app.openlane.vpn.data.InstalledApp
import app.openlane.vpn.data.InstalledApps
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.SplitMode
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.Pill
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.vpn.Mode
import app.openlane.vpn.vpn.VpnController
import kotlinx.coroutines.launch

@Composable
fun AppsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val chosen by Settings.splitApps.collectAsState()
    val mode by Settings.splitMode.collectAsState()
    val st by VpnController.status.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var apps by remember { mutableStateOf(InstalledApps.cached) }
    var failed by remember { mutableStateOf(false) }
    // What was in force when the screen opened, so we can offer to apply changes to a live connection.
    val startChosen = remember { chosen }
    val startMode = remember { mode }

    LaunchedEffect(Unit) {
        runCatching { InstalledApps.load(ctx) }
            .onSuccess { apps = it; failed = it.isEmpty() }
            .onFailure { failed = apps.isNullOrEmpty() }
    }

    val visible = remember(apps, query, showSystem, chosen) {
        val q = query.trim().lowercase()
        apps.orEmpty()
            .filter { showSystem || !it.system || it.pkg in chosen }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.contains(q) }
            .sortedWith(compareByDescending<InstalledApp> { it.pkg in chosen }.thenBy { it.label.lowercase() })
    }
    val changed = chosen != startChosen || mode != startMode
    val live = st.isActive

    fun toggle(pkg: String) {
        // Picking an app while split tunnelling is off turns on "skip the VPN" (the common case).
        if (mode == SplitMode.OFF && pkg !in chosen) {
            Settings.setSplitMode(SplitMode.EXCLUDE)
            Toast.makeText(ctx, I18n.tr("Split tunnelling on: ticked apps skip the VPN"), Toast.LENGTH_SHORT).show()
        }
        Settings.toggleSplitApp(pkg)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Column(Modifier.weight(1f)) {
                Text("Split tunnelling", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (chosen.isEmpty()) "No apps chosen" else "${chosen.size} app${if (chosen.size == 1) "" else "s"} chosen",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (chosen.isNotEmpty()) TextButton(onClick = { Settings.setSplitApps(emptySet()) }) { Text("Clear") }
        }

        // ---- mode ----
        ModePicker(mode) { Settings.setSplitMode(it) }
        Text(
            when (mode) {
                SplitMode.EXCLUDE -> "Ticked apps go straight to the internet. Everything else uses Openlane."
                SplitMode.INCLUDE -> if (chosen.isEmpty()) "Tick the apps that should use Openlane. Until you tick one, every app uses it."
                    else "Only ticked apps use Openlane. Everything else goes straight to the internet."
                SplitMode.OFF -> "Every app uses Openlane. Tick an app below to let it skip the VPN."
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )

        AnimatedVisibility(live && changed) {
            AppCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Your choice applies after a quick reconnect.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        if (st.mode == Mode.PROXY) VpnController.startProxy(ctx)
                        else VpnController.connect(ctx, st.target ?: app.openlane.vpn.data.Target.Best)
                        Toast.makeText(ctx, I18n.tr("Reconnecting with your app choices"), Toast.LENGTH_SHORT).show()
                        onBack()
                    }) { Text("Apply now") }
                }
            }
        }

        OutlinedTextField(
            value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("apps_search"),
            placeholder = { Text("Search apps") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear search") } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = showSystem, onClick = { showSystem = !showSystem }, label = { Text("Show system apps") })
            Spacer(Modifier.weight(1f))
            apps?.let { Text("${visible.size} apps", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(onClick = { scope.launch { apps = runCatching { InstalledApps.load(ctx, force = true) }.getOrNull() ?: apps } }) {
                Icon(Icons.Rounded.Refresh, "Reload apps")
            }
        }

        when {
            apps == null && !failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(10.dp))
                    Text("Loading your apps…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            apps.isNullOrEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("Openlane couldn't read your app list. Tap reload above. If it stays empty, check that Openlane is allowed to see installed apps in Android settings.",
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(if (query.isNotBlank()) "No app matches \"$query\"" else "No apps here. Try \"Show system apps\".",
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp)) {
                items(visible, key = { it.pkg }) { app ->
                    AppRow(app, app.pkg in chosen, mode) { toggle(app.pkg) }
                }
            }
        }
    }
}

@Composable
private fun ModePicker(mode: SplitMode, onMode: (SplitMode) -> Unit) {
    val pal = LocalPalette.current
    val options = listOf(SplitMode.OFF to "All apps", SplitMode.EXCLUDE to "Skip ticked", SplitMode.INCLUDE to "Only ticked")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)).padding(4.dp),
    ) {
        options.forEach { (m, label) ->
            val on = m == mode
            val bg by animateColorAsState(if (on) pal.accent else Color.Transparent, label = "mode")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50)).background(bg).clickable { onMode(m) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AppRow(app: InstalledApp, checked: Boolean, mode: SplitMode, onToggle: () -> Unit) {
    val ctx = LocalContext.current
    val px = with(LocalDensity.current) { 40.dp.roundToPx() }
    val icon by produceState<android.graphics.Bitmap?>(null, app.pkg) { value = InstalledApps.icon(ctx, app.pkg, px) }
    val bg by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent, label = "row")
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(16.dp)).background(bg)
            .clickable(onClick = onToggle).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            val bmp = icon
            if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(40.dp))
            else Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Android, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
            if (checked) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp).align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.surface, CircleShape))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(app.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (checked) {
                    Spacer(Modifier.width(6.dp))
                    Pill(if (mode == SplitMode.INCLUDE) "uses VPN" else "skips VPN")
                }
            }
        }
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
    }
}
