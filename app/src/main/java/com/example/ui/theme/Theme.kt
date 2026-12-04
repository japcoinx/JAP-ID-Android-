package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalIdentityAccentColor = staticCompositionLocalOf { JapGold }

val JapShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

private fun buildJapColorScheme(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = JapObsidian,
    primaryContainer = JapGoldMutedBg,
    onPrimaryContainer = accent,
    secondary = JapSky,
    onSecondary = JapObsidian,
    secondaryContainer = JapSurfaceElevated,
    onSecondaryContainer = JapTextPrimary,
    tertiary = JapEmerald,
    onTertiary = JapObsidian,
    background = JapObsidian,
    onBackground = JapTextPrimary,
    surface = JapSurface,
    onSurface = JapTextPrimary,
    surfaceVariant = JapSurfaceElevated,
    onSurfaceVariant = JapTextSecondary,
    surfaceContainerLowest = JapObsidian,
    surfaceContainerLow = JapSurfaceMuted,
    surfaceContainer = JapSurface,
    surfaceContainerHigh = JapSurfaceElevated,
    surfaceContainerHighest = Color(0xFF1D2230),
    outline = JapBorderStrong,
    outlineVariant = JapBorder,
    error = JapRed,
    onError = Color.White,
    errorContainer = JapRedBg,
    onErrorContainer = Color(0xFFFCA5A5)
)

@Composable
fun JapIdTheme(
    identityAccentColor: Color = JapGold,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalIdentityAccentColor provides identityAccentColor) {
        MaterialTheme(
            colorScheme = buildJapColorScheme(identityAccentColor),
            typography = JapTypography,
            shapes = JapShapes,
            content = content
        )
    }
}
