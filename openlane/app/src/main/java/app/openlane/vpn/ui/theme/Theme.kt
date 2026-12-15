package app.openlane.vpn.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.ThemeStyle

val Mint = Color(0xFF3DF5C8)
val Azure = Color(0xFF4C7DFF)
val Amber = Color(0xFFFFB547)
val Coral = Color(0xFFFF5C7A)
val Violet = Color(0xFF8B5CF6)
val Ink = Color(0xFF070B18)
val Night = Color(0xFF0C1228)
val NightCard = Color(0xFF141B36)
val NightCard2 = Color(0xFF1B2446)

/** Everything a theme changes: the backdrop, the glow blobs and the accent colours. */
@Immutable
data class Palette(
    val style: ThemeStyle,
    val dark: Boolean,
    /** Top, middle and bottom of the backdrop gradient. */
    val base: List<Color>,
    /** Four aurora glow colours (the first one follows the VPN state when connecting or failing). */
    val glow: List<Color>,
    val accent: Color,
    val accent2: Color,
    val accent3: Color,
    val glowAlpha: Float = if (dark) 0.55f else 0.38f,
) {
    val gradient: List<Color> get() = listOf(accent, accent2, accent3)
}

private fun c(v: Long) = Color(v)

val Palettes: Map<ThemeStyle, Palette> = listOf(
    Palette(ThemeStyle.AURORA, true, listOf(c(0xFF050817), c(0xFF0A0F2C), c(0xFF120B2E)),
        listOf(Violet, Azure, c(0xFFFF4FA3), Violet), Mint, Azure, Violet),
    Palette(ThemeStyle.MIDNIGHT, true, listOf(Color.Black, Color.Black, c(0xFF04050B)),
        listOf(c(0xFF1E3A8A), c(0xFF0891B2), c(0xFF4C1D95), c(0xFF1E40AF)), c(0xFF22E4FF), c(0xFF3B82F6), c(0xFF8B5CF6), glowAlpha = 0.32f),
    Palette(ThemeStyle.OCEAN, true, listOf(c(0xFF021526), c(0xFF03233C), c(0xFF052E4C)),
        listOf(c(0xFF0077B6), c(0xFF00B4D8), c(0xFF48CAE4), c(0xFF023E8A)), c(0xFF2EF2E0), c(0xFF38BDF8), c(0xFF6366F1)),
    Palette(ThemeStyle.SUNSET, true, listOf(c(0xFF170A1F), c(0xFF2A0D2C), c(0xFF3A1222)),
        listOf(c(0xFFFF6B6B), c(0xFFFF8E3C), c(0xFFD63384), c(0xFF7B2CBF)), c(0xFFFFB86B), c(0xFFFF5E8A), c(0xFFB44CFF)),
    Palette(ThemeStyle.EMERALD, true, listOf(c(0xFF03130C), c(0xFF072319), c(0xFF0A2B1D)),
        listOf(c(0xFF10B981), c(0xFF14B8A6), c(0xFF84CC16), c(0xFF0F766E)), c(0xFF6CFFB0), c(0xFF2DD4BF), c(0xFFC6F432)),
    Palette(ThemeStyle.ROYAL, true, listOf(c(0xFF0D0905), c(0xFF191108), c(0xFF140E22)),
        listOf(c(0xFFD4A017), c(0xFFB45309), c(0xFF6D28D9), c(0xFFA16207)), c(0xFFFFD37A), c(0xFFF59E0B), c(0xFFC084FC), glowAlpha = 0.45f),
    Palette(ThemeStyle.NEON, true, listOf(c(0xFF0A0014), c(0xFF12001F), c(0xFF00101A)),
        listOf(c(0xFFFF00C8), c(0xFF00E5FF), c(0xFF7C3AED), c(0xFFFF2BD6)), c(0xFFFF3FD8), c(0xFF00F0FF), c(0xFFF9F871), glowAlpha = 0.5f),
    Palette(ThemeStyle.FROST, false, listOf(c(0xFFEFF3FF), c(0xFFF4F0FF), c(0xFFEAF7FF)),
        listOf(Violet, Azure, c(0xFFFF4FA3), Violet), c(0xFF00866E), c(0xFF3557D6), c(0xFF7C3AED)),
    Palette(ThemeStyle.BLOSSOM, false, listOf(c(0xFFFFF1F5), c(0xFFFDF2FF), c(0xFFFFF7ED)),
        listOf(c(0xFFF472B6), c(0xFFC084FC), c(0xFFFDBA74), c(0xFFFB7185)), c(0xFFDB2777), c(0xFF9333EA), c(0xFFF97316)),
).associateBy { it.style }

/** The palette for [style]; SYSTEM resolves to Aurora or Frost. */
fun paletteFor(style: ThemeStyle, systemDark: Boolean): Palette = when (style) {
    ThemeStyle.SYSTEM -> Palettes.getValue(if (systemDark) ThemeStyle.AURORA else ThemeStyle.FROST)
    else -> Palettes.getValue(style)
}

val LocalPalette = staticCompositionLocalOf { Palettes.getValue(ThemeStyle.AURORA) }

private fun onColor(bg: Color) = if (bg.luminance() > 0.45f) Color(0xFF0B0D18) else Color.White

private fun schemeFor(p: Palette): ColorScheme {
    val mid = p.base[1]
    return if (p.dark) darkColorScheme(
        primary = p.accent,
        onPrimary = onColor(p.accent),
        primaryContainer = lerp(mid, p.accent, 0.28f),
        onPrimaryContainer = lerp(p.accent, Color.White, 0.35f),
        secondary = p.accent2,
        onSecondary = onColor(p.accent2),
        secondaryContainer = lerp(mid, p.accent2, 0.3f),
        onSecondaryContainer = lerp(p.accent2, Color.White, 0.6f),
        tertiary = p.accent3,
        onTertiary = onColor(p.accent3),
        error = Coral,
        background = Color.Transparent,
        onBackground = Color(0xFFE9ECFA),
        surface = lerp(mid, Color.White, 0.04f),
        onSurface = Color(0xFFE9ECFA),
        surfaceVariant = lerp(mid, Color.White, 0.08f),
        onSurfaceVariant = Color(0xFFADB4D3),
        surfaceContainer = lerp(mid, Color.White, 0.07f),
        surfaceContainerHigh = lerp(mid, Color.White, 0.10f),
        surfaceContainerHighest = lerp(mid, Color.White, 0.14f),
        surfaceContainerLow = lerp(mid, Color.White, 0.05f),
        surfaceContainerLowest = p.base[0],
        outline = lerp(mid, Color.White, 0.28f),
        outlineVariant = lerp(mid, Color.White, 0.16f),
    ) else lightColorScheme(
        primary = p.accent,
        onPrimary = Color.White,
        primaryContainer = lerp(Color.White, p.accent, 0.22f),
        onPrimaryContainer = lerp(p.accent, Color.Black, 0.55f),
        secondary = p.accent2,
        onSecondary = Color.White,
        secondaryContainer = lerp(Color.White, p.accent2, 0.18f),
        onSecondaryContainer = lerp(p.accent2, Color.Black, 0.55f),
        tertiary = p.accent3,
        error = Color(0xFFD0294A),
        background = Color.Transparent,
        surface = lerp(mid, Color.White, 0.5f),
        surfaceVariant = lerp(mid, p.accent2, 0.08f),
        surfaceContainer = Color.White,
        surfaceContainerHigh = lerp(Color.White, p.accent2, 0.06f),
        surfaceContainerHighest = lerp(Color.White, p.accent2, 0.1f),
        surfaceContainerLow = lerp(mid, Color.White, 0.7f),
    )
}

private val AppType = Typography().let { t ->
    t.copy(
        displaySmall = t.displaySmall.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

val MonoNumbers = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.2.sp)

/** The active palette, before [OpenlaneTheme] provides it (used by MainActivity for the system bars). */
@Composable
fun currentPalette(): Palette {
    val style by Settings.style.collectAsState()
    return paletteFor(style, isSystemInDarkTheme())
}

@Composable
fun isDarkUi(): Boolean = LocalPalette.current.dark

@Composable
fun OpenlaneTheme(content: @Composable () -> Unit) {
    val palette = currentPalette()
    val dynamic by Settings.dynamicColor.collectAsState()
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= 31 ->
            (if (palette.dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)).copy(background = Color.Transparent)
        else -> remember(palette) { schemeFor(palette) }
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = AppType, content = content)
    }
}
