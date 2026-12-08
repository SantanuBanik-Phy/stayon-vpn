package app.stayon.vpn.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0B1020)
val Surface1 = Color(0xFF141B30)
val Surface2 = Color(0xFF1C2540)
val Mint = Color(0xFF2EE6A6)
val Sky = Color(0xFF4DA3FF)
val Rose = Color(0xFFFF5C7A)
val Amber = Color(0xFFFFC24D)
val TextDim = Color(0xFF9AA4C0)

val BgBrush = Brush.verticalGradient(listOf(Color(0xFF101935), Bg, Bg))

@Composable
fun StayOnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mint, onPrimary = Bg,
            secondary = Sky, onSecondary = Bg,
            background = Bg, onBackground = Color.White,
            surface = Surface1, onSurface = Color.White,
            surfaceVariant = Surface2, onSurfaceVariant = TextDim,
            error = Rose,
        ),
        content = content,
    )
}
