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
import app.openlane.vpn.data.Appearance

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

private fun pal(style: ThemeStyle, dark: Boolean, base: List<Long>, glow: List<Long>, acc: List<Long>, glowAlpha: Float? = null) =
    Palette(style, dark, base.map(::c), glow.map(::c), c(acc[0]), c(acc[1]), c(acc[2]), glowAlpha ?: if (dark) 0.55f else 0.36f)

/** Dark versions of every colour theme. */
val DarkPalettes: Map<ThemeStyle, Palette> = listOf(
    pal(ThemeStyle.AURORA, true, listOf(0xFF050817, 0xFF0A0F2C, 0xFF120B2E),
        listOf(0xFF8B5CF6, 0xFF4C7DFF, 0xFFFF4FA3, 0xFF8B5CF6), listOf(0xFF3DF5C8, 0xFF4C7DFF, 0xFF8B5CF6)),
    // Jade: deep forest green with mint and soft white light (silk waves drift across it).
    pal(ThemeStyle.JADE, true, listOf(0xFF021510, 0xFF04241A, 0xFF063322),
        listOf(0xFF10B981, 0xFF6EE7B7, 0xFFE6FFF5, 0xFF34D399), listOf(0xFF3DFFB0, 0xFF10D9A0, 0xFFC8FFE6), 0.5f),
    // Plain: one flat colour, no glow. Calm and clean (dark grey-black).
    pal(ThemeStyle.PLAIN, true, listOf(0xFF0F1014, 0xFF0F1014, 0xFF0F1014),
        listOf(0xFF0F1014, 0xFF0F1014, 0xFF0F1014, 0xFF0F1014), listOf(0xFF2FD9B9, 0xFF4C7DFF, 0xFF8B5CF6), 0f),
    pal(ThemeStyle.MIDNIGHT, true, listOf(0xFF000000, 0xFF000000, 0xFF04050B),
        listOf(0xFF1E3A8A, 0xFF0891B2, 0xFF4C1D95, 0xFF1E40AF), listOf(0xFF22E4FF, 0xFF3B82F6, 0xFF8B5CF6), 0.32f),
    pal(ThemeStyle.OCEAN, true, listOf(0xFF021526, 0xFF03233C, 0xFF052E4C),
        listOf(0xFF0077B6, 0xFF00B4D8, 0xFF48CAE4, 0xFF023E8A), listOf(0xFF2EF2E0, 0xFF38BDF8, 0xFF6366F1)),
    pal(ThemeStyle.SUNSET, true, listOf(0xFF170A1F, 0xFF2A0D2C, 0xFF3A1222),
        listOf(0xFFFF6B6B, 0xFFFF8E3C, 0xFFD63384, 0xFF7B2CBF), listOf(0xFFFFB86B, 0xFFFF5E8A, 0xFFB44CFF)),
    pal(ThemeStyle.EMERALD, true, listOf(0xFF03130C, 0xFF072319, 0xFF0A2B1D),
        listOf(0xFF10B981, 0xFF14B8A6, 0xFF84CC16, 0xFF0F766E), listOf(0xFF6CFFB0, 0xFF2DD4BF, 0xFFC6F432)),
    pal(ThemeStyle.ROYAL, true, listOf(0xFF0D0905, 0xFF191108, 0xFF140E22),
        listOf(0xFFD4A017, 0xFFB45309, 0xFF6D28D9, 0xFFA16207), listOf(0xFFFFD37A, 0xFFF59E0B, 0xFFC084FC), 0.45f),
    pal(ThemeStyle.NEON, true, listOf(0xFF0A0014, 0xFF12001F, 0xFF00101A),
        listOf(0xFFFF00C8, 0xFF00E5FF, 0xFF7C3AED, 0xFFFF2BD6), listOf(0xFFFF3FD8, 0xFF00F0FF, 0xFFF9F871), 0.5f),
    pal(ThemeStyle.FROST, true, listOf(0xFF06121F, 0xFF0A1A2E, 0xFF0E1F38),
        listOf(0xFF38BDF8, 0xFF818CF8, 0xFF7DD3FC, 0xFF6366F1), listOf(0xFF7DD3FC, 0xFF60A5FA, 0xFFA78BFA), 0.42f),
    pal(ThemeStyle.BLOSSOM, true, listOf(0xFF1A0A16, 0xFF240C1F, 0xFF1F0D24),
        listOf(0xFFF472B6, 0xFFC084FC, 0xFFFB923C, 0xFFFB7185), listOf(0xFFF9A8D4, 0xFFD8B4FE, 0xFFFDBA74), 0.45f),
).associateBy { it.style }

/** Light versions: soft pastel backdrops, deeper accents so text and buttons stay readable. */
val LightPalettes: Map<ThemeStyle, Palette> = listOf(
    pal(ThemeStyle.AURORA, false, listOf(0xFFEFF3FF, 0xFFF4F0FF, 0xFFEAF7FF),
        listOf(0xFF8B5CF6, 0xFF4C7DFF, 0xFFFF4FA3, 0xFF8B5CF6), listOf(0xFF00866E, 0xFF3557D6, 0xFF7C3AED)),
    // Jade: white with fresh mint light and emerald accents (silk waves drift across it).
    pal(ThemeStyle.JADE, false, listOf(0xFFFFFFFF, 0xFFF1FFF8, 0xFFE3FBEF),
        listOf(0xFF6EE7B7, 0xFFA7F3D0, 0xFFFFFFFF, 0xFF34D399), listOf(0xFF059669, 0xFF10B981, 0xFF0F766E), 0.45f),
    // Plain: pure white, no glow.
    pal(ThemeStyle.PLAIN, false, listOf(0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF),
        listOf(0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF), listOf(0xFF0FB5A0, 0xFF3366FF, 0xFF7C4DFF), 0f),
    pal(ThemeStyle.MIDNIGHT, false, listOf(0xFFF3F5FA, 0xFFECEFF6, 0xFFF4F4FA),
        listOf(0xFF93C5FD, 0xFF67E8F9, 0xFFC4B5FD, 0xFF93C5FD), listOf(0xFF0E7490, 0xFF1D4ED8, 0xFF6D28D9), 0.3f),
    pal(ThemeStyle.OCEAN, false, listOf(0xFFE6F7FB, 0xFFE9F5FF, 0xFFEAF2FF),
        listOf(0xFF38BDF8, 0xFF22D3EE, 0xFF93C5FD, 0xFF60A5FA), listOf(0xFF0F8C83, 0xFF0369A1, 0xFF4F46E5)),
    pal(ThemeStyle.SUNSET, false, listOf(0xFFFFF3EC, 0xFFFFEFF3, 0xFFFFF1E6),
        listOf(0xFFFF8A80, 0xFFFFB074, 0xFFF472B6, 0xFFC084FC), listOf(0xFFD9480F, 0xFFE11D48, 0xFF9333EA)),
    pal(ThemeStyle.EMERALD, false, listOf(0xFFECFDF5, 0xFFEFFBF6, 0xFFF3FCE8),
        listOf(0xFF34D399, 0xFF2DD4BF, 0xFFBEF264, 0xFF5EEAD4), listOf(0xFF047857, 0xFF0F766E, 0xFF4D7C0F)),
    pal(ThemeStyle.ROYAL, false, listOf(0xFFFFF9EB, 0xFFFFF6E5, 0xFFF7F1FF),
        listOf(0xFFFCD34D, 0xFFFDBA74, 0xFFC4B5FD, 0xFFFDE68A), listOf(0xFFA16207, 0xFFB45309, 0xFF7E22CE)),
    pal(ThemeStyle.NEON, false, listOf(0xFFFDF0FF, 0xFFF0FBFF, 0xFFFBF2FF),
        listOf(0xFFF0ABFC, 0xFF67E8F9, 0xFFC4B5FD, 0xFFF9A8D4), listOf(0xFFC026D3, 0xFF0891B2, 0xFF7C3AED)),
    pal(ThemeStyle.FROST, false, listOf(0xFFE8F4FF, 0xFFEEF6FF, 0xFFF2F8FF),
        listOf(0xFF7DD3FC, 0xFFA5B4FC, 0xFFBAE6FD, 0xFF93C5FD), listOf(0xFF0369A1, 0xFF2563EB, 0xFF7C3AED)),
    pal(ThemeStyle.BLOSSOM, false, listOf(0xFFFFF1F5, 0xFFFDF2FF, 0xFFFFF7ED),
        listOf(0xFFF472B6, 0xFFC084FC, 0xFFFDBA74, 0xFFFB7185), listOf(0xFFDB2777, 0xFF9333EA, 0xFFF97316)),
).associateBy { it.style }

/** The colour themes people can pick (SYSTEM is only kept for old settings). */
val ThemeChoices: List<ThemeStyle> = ThemeStyle.entries.filter { it != ThemeStyle.SYSTEM }

/** The palette for [style] in dark or light. */
fun palette(style: ThemeStyle, dark: Boolean): Palette {
    val st = if (style == ThemeStyle.SYSTEM) ThemeStyle.AURORA else style
    return (if (dark) DarkPalettes else LightPalettes).getValue(st)
}

fun isDark(appearance: Appearance, systemDark: Boolean) = when (appearance) {
    Appearance.SYSTEM -> systemDark
    Appearance.DARK -> true
    Appearance.LIGHT -> false
}

val LocalPalette = staticCompositionLocalOf { palette(ThemeStyle.AURORA, true) }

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
        onTertiary = Color.White,
        error = Color(0xFFD0294A),
        background = Color.Transparent,
        onBackground = Color(0xFF12152B),
        onSurface = Color(0xFF12152B),
        onSurfaceVariant = Color(0xFF555B78),
        outline = lerp(Color(0xFF9097B4), p.accent2, 0.15f),
        outlineVariant = lerp(Color(0xFFDCE0EE), p.accent2, 0.12f),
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
    val appearance by Settings.appearance.collectAsState()
    return palette(style, isDark(appearance, isSystemInDarkTheme()))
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
