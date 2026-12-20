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

private val LightColorScheme = lightColorScheme(
    primary = BurntTerracotta,
    onPrimary = Color.White,
    primaryContainer = TerracottaSoftContainer,
    onPrimaryContainer = TerracottaDeepOnContainer,
    secondary = SageOlive,
    onSecondary = Color.White,
    secondaryContainer = SageSoftContainer,
    onSecondaryContainer = SageDeepOnContainer,
    tertiary = OchreAmber,
    onTertiary = Color.White,
    tertiaryContainer = OchreSoftContainer,
    onTertiaryContainer = OchreDeepOnContainer,
    background = ParchmentBackground,
    onBackground = EspressoInk,
    surface = IvorySurface,
    onSurface = EspressoInk,
    surfaceVariant = SoftSandSurfaceVariant,
    onSurfaceVariant = MutedUmber,
    surfaceContainerLowest = IvorySurface,
    surfaceContainerLow = ParchmentBackground,
    surfaceContainer = SoftSandSurfaceVariant,
    surfaceContainerHigh = WarmLinenSurfaceContainer,
    outline = HairlineSepia,
    outlineVariant = HairlineSepia,
    error = EditorialError,
    onError = Color.White,
    errorContainer = EditorialErrorContainer,
    onErrorContainer = Color(0xFF410E0B)
)

private val DarkColorScheme = darkColorScheme(
    primary = SoftTerracotta,
    onPrimary = Color(0xFF3E1105),
    primaryContainer = DarkTerracottaContainer,
    onPrimaryContainer = DarkTerracottaOnContainer,
    secondary = MutedSage,
    onSecondary = Color(0xFF0E2C20),
    secondaryContainer = DarkSageContainer,
    onSecondaryContainer = DarkSageOnContainer,
    tertiary = WarmGold,
    onTertiary = Color(0xFF382100),
    tertiaryContainer = DarkGoldContainer,
    onTertiaryContainer = DarkGoldOnContainer,
    background = DarkEspressoBackground,
    onBackground = WarmLinenText,
    surface = DarkCharcoalSurface,
    onSurface = WarmLinenText,
    surfaceVariant = DarkUmberSurfaceVariant,
    onSurfaceVariant = WarmTaupeText,
    surfaceContainerLowest = DarkEspressoBackground,
    surfaceContainerLow = DarkCharcoalSurface,
    surfaceContainer = DarkUmberSurfaceVariant,
    surfaceContainerHigh = DarkSandSurfaceContainer,
    outline = DarkHairline,
    outlineVariant = DarkHairline,
    error = DarkError,
    onError = Color(0xFF4D0E09),
    errorContainer = DarkErrorContainer,
    onErrorContainer = Color(0xFFFFDAD6)
)

val LinguaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun LinguaBridgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LinguaTypography,
        shapes = LinguaShapes,
        content = content
    )
}
