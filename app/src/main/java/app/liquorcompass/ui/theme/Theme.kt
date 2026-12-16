package app.liquorcompass.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Amber = Color(0xFFF5A524)
val AlignGreen = Color(0xFF3DDC84)
val NorthRed = Color(0xFFE5484D)
val DialText = Color(0xFFECEDEE)
val DialMuted = Color(0xFF8A9096)

private val Scheme = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF1A1200),
    secondary = Amber,
    onSecondary = Color(0xFF1A1200),
    secondaryContainer = Color(0xFF3A2B0A),
    onSecondaryContainer = Amber,
    background = Color(0xFF0E0F12),
    onBackground = DialText,
    surface = Color(0xFF16181D),
    onSurface = DialText,
    surfaceVariant = Color(0xFF22252B),
    onSurfaceVariant = Color(0xFF9BA1A6),
    outline = Color(0xFF3A3F47),
)

@Composable
fun LiquorCompassTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
