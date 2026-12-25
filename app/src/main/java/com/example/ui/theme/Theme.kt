package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = StudioBgBottom,
    primaryContainer = AccentCyanDim,
    onPrimaryContainer = TextPrimary,
    secondary = AccentEmerald,
    onSecondary = StudioBgBottom,
    secondaryContainer = StudioSurfaceElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = AccentAmber,
    onTertiary = StudioBgBottom,
    error = AccentCoral,
    onError = TextPrimary,
    background = StudioBgBottom,
    onBackground = TextPrimary,
    surface = StudioSurface,
    onSurface = TextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = StudioOutline,
    outlineVariant = StudioOutlineSubtle
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RubikCubeTheme(
    content: @Composable () -> Unit
) {
    // Intentionally locked to the cohesive dark studio theme so glossy cube stickers pop dramatically.
    MaterialTheme(
        colorScheme = StudioDarkColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
