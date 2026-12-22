package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightClinicalColorScheme = lightColorScheme(
    primary = ClinicalNavy,
    onPrimary = Color.White,
    primaryContainer = ClinicalNavyContainer,
    onPrimaryContainer = OnClinicalNavyContainer,
    secondary = PrecisionCyan,
    onSecondary = Color.White,
    secondaryContainer = PrecisionCyanContainer,
    onSecondaryContainer = OnPrecisionCyanContainer,
    tertiary = ClinicalEmerald,
    onTertiary = Color.White,
    tertiaryContainer = ClinicalEmeraldContainer,
    onTertiaryContainer = OnClinicalEmeraldContainer,
    background = AlabasterBg,
    onBackground = DeepSlateInk,
    surface = PureSurface,
    onSurface = DeepSlateInk,
    surfaceVariant = SoftIceSurfaceVariant,
    onSurfaceVariant = MutedSlateInk,
    surfaceContainerLowest = PureSurface,
    surfaceContainerLow = Color(0xFFF9FBFD),
    surfaceContainer = Color(0xFFF0F5FA),
    surfaceContainerHigh = SoftIceSurfaceVariant,
    outline = HairlineOutline,
    outlineVariant = SubtleOutline,
    error = AlertCrimson,
    onError = Color.White,
    errorContainer = AlertCrimsonContainer,
    onErrorContainer = OnAlertCrimsonContainer
)

private val DarkClinicalColorScheme = darkColorScheme(
    primary = DarkPrimaryCyan,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondaryTeal,
    onSecondary = DarkOnPrimary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkSecondaryTeal,
    onTertiary = DarkOnPrimary,
    tertiaryContainer = DarkSecondaryContainer,
    onTertiaryContainer = DarkOnSecondaryContainer,
    background = DarkConsoleBg,
    onBackground = DarkOnSurface,
    surface = DarkConsoleSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkConsoleSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = Color(0xFF07101A),
    surfaceContainerLow = DarkConsoleSurface,
    surfaceContainer = Color(0xFF14293D),
    surfaceContainerHigh = DarkConsoleSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = Color(0xFF1E374F),
    error = DarkError,
    onError = DarkOnPrimary,
    errorContainer = DarkErrorContainer,
    onErrorContainer = Color(0xFFFEE2E2)
)

val ClinicalShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RadioSuiviTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkClinicalColorScheme else LightClinicalColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ClinicalShapes,
        content = content
    )
}
