package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MedVaultColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = ObsidianVoid,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanPulse,
    secondary = EmeraldSafe,
    onSecondary = ObsidianVoid,
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = EmeraldSafe,
    tertiary = AmberCaution,
    onTertiary = ObsidianVoid,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberCaution,
    error = CrimsonAlert,
    onError = IceWhite,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonAlert,
    background = ObsidianVoid,
    onBackground = IceWhite,
    surface = ObsidianSurface,
    onSurface = IceWhite,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = SlateSecondary,
    outline = ObsidianCardBorder,
    outlineVariant = SlateMuted
)

private val MedVaultShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MedVaultTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MedVaultColorScheme,
        typography = MedVaultTypography,
        shapes = MedVaultShapes,
        content = content
    )
}
