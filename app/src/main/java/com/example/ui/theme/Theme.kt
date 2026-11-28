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

private val StadiumDarkColorScheme = darkColorScheme(
    primary = LiveCrimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF420D14),
    onPrimaryContainer = Color(0xFFFFD9DC),
    secondary = ChampionshipGold,
    onSecondary = Color(0xFF1A1200),
    secondaryContainer = Color(0xFF3A2D00),
    onSecondaryContainer = Color(0xFFFFE58F),
    tertiary = UpcomingEmerald,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF0A3828),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = StadiumBgDark,
    onBackground = StadiumTextPrimaryDark,
    surface = StadiumSurfaceDark,
    onSurface = StadiumTextPrimaryDark,
    surfaceVariant = StadiumCardDark,
    onSurfaceVariant = StadiumTextSecondaryDark,
    outline = StadiumBorderDark,
    outlineVariant = Color(0xFF1E293B),
)

private val PitchLightColorScheme = lightColorScheme(
    primary = LiveCrimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5E7),
    onPrimaryContainer = Color(0xFF7D0009),
    secondary = ChampionshipGoldDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF3CC),
    onSecondaryContainer = Color(0xFF473000),
    tertiary = UpcomingEmeraldDark,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF064E3B),
    background = PitchBgLight,
    onBackground = PitchTextPrimaryLight,
    surface = PitchSurfaceLight,
    onSurface = PitchTextPrimaryLight,
    surfaceVariant = PitchSurfaceVariantLight,
    onSurfaceVariant = PitchTextSecondaryLight,
    outline = PitchBorderLight,
    outlineVariant = Color(0xFFE2E8F0),
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun SltvbdTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StadiumDarkColorScheme else PitchLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content,
    )
}
