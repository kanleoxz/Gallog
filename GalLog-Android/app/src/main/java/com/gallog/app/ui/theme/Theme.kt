package com.gallog.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SakuraPink = Color(0xFFFF6B9D)
val SakuraSoft = Color(0xFFFFE4EE)
val TwilightIndigo = Color(0xFF6C63FF)
val MintTeal = Color(0xFF2EC4B6)
val AmberGold = Color(0xFFFFB703)
val SlateMuted = Color(0xFF8D99AE)

private val LightColors = lightColorScheme(
    primary = SakuraPink,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5EE),
    onPrimaryContainer = Color(0xFF5D1131),
    secondary = TwilightIndigo,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7E5FF),
    onSecondaryContainer = Color(0xFF1F1666),
    tertiary = MintTeal,
    background = Color(0xFFFAF8FC),
    onBackground = Color(0xFF1E1B24),
    surface = Color.White,
    onSurface = Color(0xFF1E1B24),
    surfaceVariant = Color(0xFFF3EFF7),
    onSurfaceVariant = Color(0xFF5C5568),
    outline = Color(0xFFE2DCEB)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF85B0),
    onPrimary = Color(0xFF470822),
    primaryContainer = Color(0xFF641838),
    onPrimaryContainer = Color(0xFFFFD8E6),
    secondary = Color(0xFF9B94FF),
    onSecondary = Color(0xFF1A125C),
    secondaryContainer = Color(0xFF2D266F),
    onSecondaryContainer = Color(0xFFE4E1FF),
    tertiary = Color(0xFF56DFD1),
    background = Color(0xFF13111A),
    onBackground = Color(0xFFF2EEF8),
    surface = Color(0xFF1C1926),
    onSurface = Color(0xFFF2EEF8),
    surfaceVariant = Color(0xFF262234),
    onSurfaceVariant = Color(0xFFB8B0C6),
    outline = Color(0xFF3A344B)
)

@Composable
fun GalLogTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
