package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = DarkEmeraldPrimary,
    onPrimary = DarkOnEmeraldPrimary,
    primaryContainer = DarkEmeraldContainer,
    onPrimaryContainer = DarkOnEmeraldContainer,
    secondary = DarkFieldSageSecondary,
    onSecondary = DarkOnFieldSageSecondary,
    secondaryContainer = DarkFieldSageContainer,
    onSecondaryContainer = DarkOnFieldSageContainer,
    tertiary = DarkHarvestAmberTertiary,
    onTertiary = DarkOnHarvestAmberTertiary,
    tertiaryContainer = DarkHarvestAmberContainer,
    onTertiaryContainer = DarkOnHarvestAmberContainer,
    background = DarkBackground,
    onBackground = OnDarkSurface,
    surface = DarkSurface,
    onSurface = OnDarkSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = OnDarkSurfaceVariant,
    outline = OutlineDark
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = OnEmeraldPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = OnEmeraldContainer,
    secondary = FieldSageSecondary,
    onSecondary = OnFieldSageSecondary,
    secondaryContainer = FieldSageContainer,
    onSecondaryContainer = OnFieldSageContainer,
    tertiary = HarvestAmberTertiary,
    onTertiary = OnHarvestAmberTertiary,
    tertiaryContainer = HarvestAmberContainer,
    onTertiaryContainer = OnHarvestAmberContainer,
    background = LightBackground,
    onBackground = OnLightSurface,
    surface = LightSurface,
    onSurface = OnLightSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = OnLightSurfaceVariant,
    outline = OutlineLight
)

val GreenGuardianShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GreenGuardianTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = GreenGuardianShapes,
        content = content
    )
}
