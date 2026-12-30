package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AmanDarkColorScheme = darkColorScheme(
    primary = AmanMint,
    onPrimary = AmanOnMint,
    primaryContainer = AmanMintContainer,
    onPrimaryContainer = AmanMint,
    secondary = AmanEmerald,
    onSecondary = AmanOnMint,
    secondaryContainer = AmanMintSoft,
    onSecondaryContainer = AmanTextPrimary,
    tertiary = AmanTealGlow,
    onTertiary = AmanOnMint,
    background = AmanMidnight,
    onBackground = AmanTextPrimary,
    surface = AmanMidnight,
    onSurface = AmanTextPrimary,
    surfaceVariant = AmanSurfaceElevated,
    onSurfaceVariant = AmanTextSecondary,
    surfaceContainerLowest = AmanMidnightDeep,
    surfaceContainerLow = AmanSurface,
    surfaceContainer = AmanSurfaceElevated,
    surfaceContainerHigh = AmanSurfaceHighest,
    outline = AmanCardBorder,
    outlineVariant = AmanMintBorder,
    error = AmanError,
    onError = AmanErrorContainer,
    errorContainer = AmanErrorContainer,
    onErrorContainer = AmanOnErrorContainer,
)

private val AmanShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AmanAiTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AmanDarkColorScheme,
        typography = Typography,
        shapes = AmanShapes,
        content = content,
    )
}
