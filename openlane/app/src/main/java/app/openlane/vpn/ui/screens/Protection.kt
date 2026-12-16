package app.openlane.vpn.ui.screens

import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.openlane.vpn.data.Countries
import app.openlane.vpn.data.DnsMode
import app.openlane.vpn.data.History
import app.openlane.vpn.data.Session
import app.openlane.vpn.data.Settings
import app.openlane.vpn.ui.AppCard
import app.openlane.vpn.ui.Fmt
import app.openlane.vpn.ui.IconBadge
import app.openlane.vpn.ui.Text
import app.openlane.vpn.ui.theme.Amber
import app.openlane.vpn.ui.theme.LocalPalette
import app.openlane.vpn.vpn.Phase
import app.openlane.vpn.vpn.VpnController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class Check(val title: String, val okText: String, val badText: String, val points: Int, val ok: Boolean, val fix: (() -> Unit)?)

/** A 0-100 protection score with what's on and one-tap fixes for what isn't. */
@Composable
fun ProtectionCheckCard() {
    val ctx = LocalContext.current
    val pal = LocalPalette.current
    val st by VpnController.status.collectAsState()
    val kill by Settings.killSwitch.collectAsState()
    val dns by Settings.dnsMode.collectAsState()
    val failover by Settings.autoFailover.collectAsState()
    val health by Settings.healthCheck.collectAsState()
    val drop by Settings.dropAlert.collectAsState()
    val alwaysOn by VpnController.alwaysOn.collectAsState()
    val openVpnSettings: () -> Unit = {
        runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val connected = st.phase == Phase.CONNECTED
    val checks = listOf(
        Check("Encrypted tunnel", "Connected and encrypting", "Not connected right now", 30, st.isActive, null),
        Check("Location", "Exit address checked from outside", if (connected) "Not verified yet" else "Checked after you connect", 10,
            connected && st.exit?.matches != false && st.exit != null, null),
        Check("Kill switch", "Internet held while reconnecting", "Off: traffic can leak during a reconnect", 15, kill) { Settings.setKillSwitch(true) },
        Check("Ad & tracker blocking", "Ads and trackers blocked by DNS", "Off: ads and trackers get through", 15,
            dns == DnsMode.ADBLOCK || dns == DnsMode.FAMILY || dns == DnsMode.MALWARE) { Settings.setDnsMode(DnsMode.ADBLOCK) },
        Check("Always-on VPN", "Android starts Openlane by itself", if (alwaysOn == null) "Connect once to check" else "Off in Android settings", 15,
            alwaysOn == true, openVpnSettings),
        Check("Auto-heal", "Dead links found and servers switched", "Off: a stuck connection stays stuck", 10, failover && health) {
            Settings.setAutoFailover(true); Settings.setHealthCheck(true)
        },
        Check("Drop alerts", "You hear about it if the VPN drops", "Off: drops are silent", 5, drop) { Settings.setDropAlert(true) },
    )
    val score = checks.filter { it.ok }.sumOf { it.points }
    val shown by animateFloatAsState(score / 100f, tween(900), label = "score")
    val grade = when {
        score >= 85 -> "Excellent"
        score >= 60 -> "Good"
        score >= 35 -> "Needs attention"
        else -> "Exposed"
    }
    val gradeColor = when {
        score >= 85 -> pal.accent
        score >= 60 -> pal.accent2
        else -> Amber
    }
    AppCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    Canvas(Modifier.size(84.dp)) {
                        val w = 9.dp.toPx()
                        val tl = Offset(w / 2, w / 2)
                        val sz = Size(size.width - w, size.height - w)
                        drawArc(track, 135f, 270f, false, tl, sz, style = Stroke(w, cap = StrokeCap.Round))
                        drawArc(Brush.sweepGradient(pal.gradient + pal.gradient.first(), center), 135f, 270f * shown, false, tl, sz,
                            style = Stroke(w, cap = StrokeCap.Round))
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        androidx.compose.material3.Text("$score", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
                        Text("of 100", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Protection score", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(grade, style = MaterialTheme.typography.titleLarge, color = gradeColor)
                    val todo = checks.count { !it.ok && it.fix != null }
                    Text(if (todo == 0) "Everything you can switch on is on." else if (todo == 1) "1 quick fix below" else "$todo quick fixes below",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(10.dp))
            checks.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (c.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null,
                        tint = if (c.ok) pal.accent else Amber, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.title, style = MaterialTheme.typography.titleSmall)
                        Text(if (c.ok) c.okText else c.badText, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                    if (!c.ok && c.fix != null) TextButton(onClick = c.fix) { Text("Fix") }
                    else Text("+${c.points}", style = MaterialTheme.typography.labelMedium,
                        color = if (c.ok) pal.accent else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Recent connections, newest first. */
@Composable
fun HistoryCard() {
    val sessions by History.sessions.collectAsState()
    AppCard {
        Column(Modifier.padding(vertical = 8.dp)) {
            if (sessions.isEmpty()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.History, size = 36)
                    Spacer(Modifier.width(12.dp))
                    Text("Your connections show up here: where, how long and how much data. Kept only on this phone.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val total = sessions.sumOf { it.durationMs }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${sessions.size} sessions · ${hours(total)} protected", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { History.clear() }) { Text("Clear history") }
                }
                sessions.take(6).forEach { SessionRow(it) }
            }
        }
    }
}

@Composable
private fun SessionRow(s: Session) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Text(if (s.proxy) "🔀" else Countries.flag(s.country), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    s.proxy -> "Proxy only"
                    s.country.isNotBlank() -> Countries.name(s.country) + if (s.proton) " · Proton" else ""
                    else -> "VPN"
                },
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text("${whenText(s.start)} · ${s.place}".trimEnd(' ', '·'), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(shortDuration(s.durationMs), style = MaterialTheme.typography.labelLarge)
            Text(Fmt.bytes(s.bytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shown on Home right after a connection ends. */
@Composable
fun SessionSummaryCard() {
    val s by History.justEnded.collectAsState()
    val pal = LocalPalette.current
    val session = s ?: return
    AppCard {
        Row(Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Shield, pal.accent, 40)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Session summary", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${shortDuration(session.durationMs)} protected · ${Fmt.bytes(session.bytes)}", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (session.proxy) "Proxy only" else listOf(Countries.flag(session.country) + " " + Countries.name(session.country), session.place)
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            IconButton(onClick = { History.dismissSummary() }) { Icon(Icons.Rounded.Close, "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

private fun shortDuration(ms: Long): String {
    val m = ms / 60_000
    return when {
        m < 1 -> "${(ms / 1000).coerceAtLeast(1)} s"
        m < 60 -> "$m min"
        else -> "${m / 60} h ${m % 60} min"
    }
}

private fun hours(ms: Long): String {
    val h = ms / 3_600_000.0
    return if (h < 1) "${ms / 60_000} min" else String.format(Locale.US, "%.1f h", h)
}

private fun whenText(ts: Long): String {
    val day = SimpleDateFormat("yyyyMMdd", Locale.US)
    val now = Date()
    return if (day.format(Date(ts)) == day.format(now)) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
    else SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(ts))
}

/**
 * Time protected over the last 7 days, as bars, with the daily average and how it compares with the week before.
 * Everything stays on this phone.
 */
@Composable
fun WeeklyStatsCard() {
    val daily by History.daily.collectAsState()
    val pal = LocalPalette.current
    val cal = java.util.Calendar.getInstance()
    val days = (6 downTo 0).map { back ->
        val c = cal.clone() as java.util.Calendar
        c.add(java.util.Calendar.DAY_OF_YEAR, -back)
        c.timeInMillis
    }
    val values = days.map { daily[History.dayKey(it)] ?: 0L }
    val prev = (13 downTo 7).sumOf { back ->
        val c = cal.clone() as java.util.Calendar
        c.add(java.util.Calendar.DAY_OF_YEAR, -back)
        daily[History.dayKey(c.timeInMillis)] ?: 0L
    }
    val total = values.sum()
    val max = (values.maxOrNull() ?: 0L).coerceAtLeast(60_000L)
    // Bars grow in once when the card appears.
    var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { shown = true }
    val grow by animateFloatAsState(if (shown) 1f else 0f, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "grow")
    val dayFmt = SimpleDateFormat("EEE", Locale.getDefault())
    AppCard {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Time protected · 7 days", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(hours(total), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Daily average", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(hours(total / 7), style = MaterialTheme.typography.titleSmall)
                }
            }
            if (prev > 0 || total > 0) {
                val change = if (prev > 0) ((total - prev) * 100 / prev).toInt() else 100
                Text(
                    when {
                        prev == 0L -> "New this week"
                        change >= 0 -> "Up $change% on the week before"
                        else -> "Down ${-change}% on the week before"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (prev == 0L || change >= 0) pal.accent else Amber,
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                values.forEachIndexed { i, v ->
                    val today = i == 6
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val frac = (v.toFloat() / max).coerceIn(0f, 1f)
                        Canvas(Modifier.fillMaxWidth().height(86.dp)) {
                            val h = size.height * (0.04f + 0.96f * frac) * grow
                            val w = size.width * 0.62f
                            val x = (size.width - w) / 2
                            drawRoundRect(
                                Brush.verticalGradient(if (v > 0) listOf(pal.accent, pal.accent2) else listOf(pal.accent.copy(alpha = 0.18f), pal.accent2.copy(alpha = 0.18f)),
                                    startY = size.height - h, endY = size.height),
                                topLeft = Offset(x, size.height - h), size = Size(w, h),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2, w / 2),
                                alpha = if (today) 1f else 0.8f,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(dayFmt.format(Date(days[i])).take(3), style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (today) FontWeight.Bold else FontWeight.Normal),
                            color = if (today) pal.accent else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}
