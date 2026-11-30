package com.ontunnel.vpn

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Current theme flag. Read inside composition, so every screen recomposes when it changes. */
internal object Pal {
    var dark by mutableStateOf(true)
}

internal val Bg: Color get() = if (Pal.dark) Color(0xFF0A0E1A) else Color(0xFFF4F7FB)
internal val SurfaceC: Color get() = if (Pal.dark) Color(0xFF131A2B) else Color(0xFFFFFFFF)
internal val SurfaceHigh: Color get() = if (Pal.dark) Color(0xFF1C2744) else Color(0xFFE0F3F9)
internal val Accent: Color get() = if (Pal.dark) Color(0xFF00C2E8) else Color(0xFF0088A8)
internal val GreenOk: Color get() = if (Pal.dark) Color(0xFF2ECC71) else Color(0xFF1E9E55)
internal val Amber: Color get() = if (Pal.dark) Color(0xFFF5A623) else Color(0xFFE08A00)
internal val RedErr: Color get() = if (Pal.dark) Color(0xFFFF5C6C) else Color(0xFFD93646)
internal val TextMain: Color get() = if (Pal.dark) Color(0xFFE8EEF7) else Color(0xFF0F1A2B)
internal val TextMuted: Color get() = if (Pal.dark) Color(0xFF8A9BB5) else Color(0xFF5B6B84)
/** Icon colour drawn on top of coloured buttons. */
internal val OnHero: Color get() = if (Pal.dark) Color(0xFF06101F) else Color.White

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF00C2E8),
    onPrimary = Color(0xFF00232B),
    secondary = Color(0xFF00C2E8),
    background = Color(0xFF0A0E1A),
    onBackground = Color(0xFFE8EEF7),
    surface = Color(0xFF131A2B),
    onSurface = Color(0xFFE8EEF7),
    surfaceVariant = Color(0xFF1C2744),
    onSurfaceVariant = Color(0xFF8A9BB5),
    outline = Color(0xFF3A4A66),
    error = Color(0xFFFF5C6C),
    surfaceContainer = Color(0xFF131A2B),
    surfaceContainerHigh = Color(0xFF161F36),
    surfaceContainerHighest = Color(0xFF1C2744)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0088A8),
    onPrimary = Color.White,
    secondary = Color(0xFF0088A8),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0F1A2B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F1A2B),
    surfaceVariant = Color(0xFFE0F3F9),
    onSurfaceVariant = Color(0xFF5B6B84),
    outline = Color(0xFFB4C0D2),
    error = Color(0xFFD93646),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFE0F3F9)
)

internal fun appColorScheme(dark: Boolean) = if (dark) DarkScheme else LightScheme

internal val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Accent,
    unfocusedBorderColor = TextMuted.copy(alpha = 0.35f),
    focusedLabelColor = Accent,
    cursorColor = Accent,
    focusedTextColor = TextMain,
    unfocusedTextColor = TextMain
)
