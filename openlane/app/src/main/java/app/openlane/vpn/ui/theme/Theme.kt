package app.openlane.vpn.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.openlane.vpn.data.Settings
import app.openlane.vpn.data.ThemeMode

val Mint = Color(0xFF3DF5C8)
val Azure = Color(0xFF4C7DFF)
val Amber = Color(0xFFFFB547)
val Coral = Color(0xFFFF5C7A)
val Violet = Color(0xFF8B5CF6)
val Ink = Color(0xFF070B18)
val Night = Color(0xFF0C1228)
val NightCard = Color(0xFF141B36)
val NightCard2 = Color(0xFF1B2446)

private val DarkScheme = darkColorScheme(
    primary = Mint,
    onPrimary = Color(0xFF00241B),
    primaryContainer = Color(0xFF0F3D35),
    onPrimaryContainer = Mint,
    secondary = Azure,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1C2B5E),
    onSecondaryContainer = Color(0xFFDDE4FF),
    tertiary = Amber,
    error = Coral,
    background = Color.Transparent,
    onBackground = Color(0xFFE7EBFF),
    surface = Night,
    onSurface = Color(0xFFE7EBFF),
    surfaceVariant = NightCard,
    onSurfaceVariant = Color(0xFFA9B2D6),
    surfaceContainer = NightCard,
    surfaceContainerHigh = NightCard2,
    surfaceContainerHighest = Color(0xFF222C54),
    surfaceContainerLow = Color(0xFF10162E),
    surfaceContainerLowest = Ink,
    outline = Color(0xFF3A4570),
    outlineVariant = Color(0xFF262F55),
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF00806A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB8F5E6),
    onPrimaryContainer = Color(0xFF00382D),
    secondary = Color(0xFF3557D6),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE4FF),
    tertiary = Color(0xFFB86E00),
    error = Color(0xFFD0294A),
    background = Color.Transparent,
    surface = Color(0xFFF5F7FF),
    surfaceVariant = Color(0xFFE6EAF8),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEEF1FC),
    surfaceContainerLow = Color(0xFFF9FAFF),
)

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

@Composable
fun isDarkUi(): Boolean {
    val mode by Settings.theme.collectAsState()
    return when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
}

@Composable
fun OpenlaneTheme(content: @Composable () -> Unit) {
    val dark = isDarkUi()
    val dynamic by Settings.dynamicColor.collectAsState()
    val ctx = LocalContext.current
    val scheme = when {
        dynamic && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(colorScheme = scheme, typography = AppType, content = content)
}
