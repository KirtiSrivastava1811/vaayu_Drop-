package com.example.vasupod.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VayuDropColorScheme = darkColorScheme(
    primary = PrimaryMint,
    onPrimary = DarkText,
    secondary = SecondaryMint,
    onSecondary = DarkText,
    tertiary = AccentAmber,
    background = Background,
    onBackground = TextPrimary,
    surface = CardBackground,
    onSurface = TextPrimary,
    surfaceVariant = ReceiveBackground,
    onSurfaceVariant = TextSecondary,
    outline = CardBorder
)

@Composable
fun VasuPodTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VayuDropColorScheme,
        typography = Typography,
        content = content
    )
}
