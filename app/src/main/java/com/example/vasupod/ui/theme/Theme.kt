package com.example.vasupod.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VasuPodColors = darkColorScheme(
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

@Composable
fun VasuPodTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VasuPodColors,
        typography = Typography,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp)
        ),
        content = content
    )
}
