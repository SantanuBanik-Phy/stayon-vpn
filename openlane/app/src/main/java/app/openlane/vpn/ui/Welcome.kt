package app.openlane.vpn.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.openlane.vpn.ui.theme.LocalPalette
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue
import kotlin.math.sin

private data class Page(val icon: ImageVector?, val title: String, val text: String, val colors: List<Color>)

/**
 * A short welcome tour, shown once (first start, or the first start after updating to 3.0).
 * Swipe or tap Next; Skip closes it at any time.
 */
@Composable
fun WelcomeTour(onDone: () -> Unit) {
    val pal = LocalPalette.current
    val pages = remember {
        listOf(
            Page(null, "Welcome to Openlane", "A free VPN with no sign-up, no ads and no time limits.", listOf(Color(0xFF3FE6C8), Color(0xFF4A2EE0))),
            Page(Icons.Rounded.Public, "Go anywhere", "Tap a glowing pin on the world map, or let Smart connect pick the best server for streaming, gaming or privacy.",
                listOf(Color(0xFF1FB8F0), Color(0xFF8A2BE8))),
            Page(Icons.Rounded.Shield, "Stay protected", "Kill switch, ad and tracker blocking, rotating IP and a protection score with one-tap fixes.",
                listOf(Color(0xFF8C7DFF), Color(0xFFF0369E))),
            Page(Icons.Rounded.Tune, "Your way", "Free servers, your own Proton login, or a proxy for the whole phone. Light or dark, English or Bangla.",
                listOf(Color(0xFFFFD166), Color(0xFFF0369E))),
        )
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.size - 1

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B0C2A), Color(0xFF151447), Color(0xFF0A0B26))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        // soft glow that follows the page colours
        val c0 by animateColorAsState(pages[pager.currentPage].colors[0], tween(600), label = "c0")
        val c1 by animateColorAsState(pages[pager.currentPage].colors[1], tween(600), label = "c1")
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Brush.radialGradient(listOf(c0.copy(alpha = 0.35f), Color.Transparent), Offset(size.width * 0.2f, size.height * 0.25f), size.width * 0.8f),
                size.width * 0.8f, Offset(size.width * 0.2f, size.height * 0.25f))
            drawCircle(Brush.radialGradient(listOf(c1.copy(alpha = 0.30f), Color.Transparent), Offset(size.width * 0.9f, size.height * 0.6f), size.width * 0.8f),
                size.width * 0.8f, Offset(size.width * 0.9f, size.height * 0.6f))
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OpenlaneLogo(size = 30.dp)
                Spacer(Modifier.width(8.dp))
                Text("Openlane", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Spacer(Modifier.weight(1f))
                Text("Skip", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 8.dp))
            }
            HorizontalPager(pager, Modifier.weight(1f)) { i ->
                val p = pages[i]
                val offset = ((pager.currentPage - i) + pager.currentPageOffsetFraction)
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // The picture drifts a little slower than the page (parallax) and fades at the edges.
                    Box(
                        Modifier.size(220.dp).graphicsLayer {
                            translationX = offset * size.width * 0.35f
                            alpha = 1f - offset.absoluteValue.coerceIn(0f, 1f)
                            val s = 1f - 0.15f * offset.absoluteValue.coerceIn(0f, 1f)
                            scaleX = s; scaleY = s
                        },
                        contentAlignment = Alignment.Center,
                    ) { Picture(p) }
                    Spacer(Modifier.height(30.dp))
                    Text(p.title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold,
                        brush = Brush.linearGradient(listOf(Color.White, p.colors[0]))), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Text(p.text, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.78f), textAlign = TextAlign.Center)
                }
            }
            // page dots: the current one stretches into a pill
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
                pages.indices.forEach { i ->
                    val on = i == pager.currentPage
                    val w by animateDpAsState(if (on) 26.dp else 8.dp, tween(300), label = "dot")
                    Box(Modifier.padding(horizontal = 4.dp).width(w).height(8.dp).clip(CircleShape)
                        .background(if (on) Brush.horizontalGradient(pal.gradient) else Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0.3f)))))
                }
            }
            Box(
                Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp).fillMaxWidth().height(56.dp)
                    .clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(pal.gradient))
                    .clickable { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(last, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "cta") { l ->
                    Text(if (l) "Get started" else "Next", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun Picture(p: Page) {
    val inf = rememberInfiniteTransition(label = "pic")
    val t by inf.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "t")
    val shine by inf.animateFloat(-0.4f, 1.6f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart), label = "shine")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(Brush.radialGradient(listOf(p.colors[0].copy(alpha = 0.45f), Color.Transparent), c, size.width / 2), size.width / 2, c)
            // a few soft sparkles drifting gently around (not orbiting the button)
            for (k in 0 until 6) {
                val a = t + k * 1.05f
                val r = size.width * (0.36f + 0.06f * sin(a * 1.7f))
                val pos = Offset(c.x + r * kotlin.math.cos(k * 1.05f).toFloat(), c.y + r * kotlin.math.sin(k * 1.05f).toFloat() + 8f * sin(a))
                drawCircle(Color.White.copy(alpha = 0.25f + 0.25f * ((sin(a * 2) + 1) / 2)), 2.5f * density, pos)
            }
        }
        // gentle float up and down (read in the layer, so it does not recompose every frame)
        if (p.icon == null) {
            OpenlaneLogo(size = 132.dp, shine = true, modifier = Modifier.graphicsLayer { translationY = 6f * sin(t) * density })
        } else {
            Box(
                Modifier.size(132.dp).graphicsLayer { translationY = 6f * sin(t) * density }
                    .clip(RoundedCornerShape(40.dp)).background(Brush.linearGradient(p.colors)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width
                    val x = shine * w
                    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent),
                        Offset(x - w * 0.3f, x - w * 0.3f), Offset(x + w * 0.3f, x + w * 0.3f)))
                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.3f), Color.Transparent), Offset(w * 0.3f, w * 0.25f), w * 0.5f),
                        w * 0.5f, Offset(w * 0.3f, w * 0.25f))
                }
                Icon(p.icon, null, tint = Color.White, modifier = Modifier.size(64.dp))
            }
        }
    }
}
