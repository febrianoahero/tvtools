package app.tvtools

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF2F5BEA), onPrimary = Color.White,
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF16181D),
    surface = Color.White, onSurface = Color(0xFF16181D),
    onSurfaceVariant = Color(0xFF6B7280), outline = Color(0xFFDCDFE5),
    error = Color(0xFFB91C1C), onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8DA6FF), onPrimary = Color(0xFF0B1B55),
    background = Color(0xFF111318), onBackground = Color(0xFFE6E8EE),
    surface = Color(0xFF1A1D24), onSurface = Color(0xFFE6E8EE),
    onSurfaceVariant = Color(0xFF9AA1AF), outline = Color(0xFF2E333D),
    error = Color(0xFFF87171), onError = Color(0xFF3B0A0A),
)

@Composable
fun TvToolsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
