package com.example.vasupod.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val VayuDropDarkColors = darkColorScheme(
    primary = PrimaryMint,
    onPrimary = DarkText,
    primaryContainer = BackgroundGlow,
    onPrimaryContainer = SecondaryMint,
    secondary = SecondaryMint,
    onSecondary = DarkText,
    tertiary = AccentAmber,
    background = Background,
    onBackground = TextPrimary,
    surface = CardBackground,
    onSurface = TextPrimary,
    surfaceVariant = ReceiveBackground,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = ReceiveBackground,
    outline = ButtonBorder,
    outlineVariant = CardBorder
)

private val VayuDropLightColors = lightColorScheme(
    primary = Color(0xFF0C6158),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE1F2EE),
    onPrimaryContainer = Color(0xFF0B2B28),
    secondary = Color(0xFF11806F),
    onSecondary = Color.White,
    tertiary = Color(0xFFF2A33A),
    background = Color(0xFFF3F7F6),
    onBackground = Color(0xFF0B2B28),
    surface = Color.White,
    onSurface = Color(0xFF0B2B28),
    surfaceVariant = Color(0xFFE8F1EF),
    onSurfaceVariant = Color(0xFF4B6662),
    outline = Color(0xFFD5E2DF),
    outlineVariant = Color(0xFFC2D4D0)
)

@Composable
fun VasuPodTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) VayuDropDarkColors else VayuDropLightColors,
        typography = Typography,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp)
        ),
        content = content
    )
}
