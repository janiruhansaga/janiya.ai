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
import com.example.model.ThemeMode

private val JaniyaDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = VoidBlack,
    primaryContainer = ElevatedSlate,
    onPrimaryContainer = ElectricCyan,
    secondary = ElectricAzure,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF10284B),
    onSecondaryContainer = SoftIceText,
    tertiary = EmeraldOnline,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = SoftIceText,
    surface = CharcoalSurface,
    onSurface = SoftIceText,
    surfaceVariant = ElevatedSlate,
    onSurfaceVariant = MutedSteelText,
    outline = BorderGlow,
    error = CoralError,
    onError = Color.White,
)

private val JaniyaLightColorScheme = lightColorScheme(
    primary = LightPrimaryCyan,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EEFA),
    onPrimaryContainer = Color(0xFF003250),
    secondary = LightSecondaryAzure,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8FF),
    onSecondaryContainer = Color(0xFF0B2B5C),
    tertiary = Color(0xFF00875A),
    onTertiary = Color.White,
    background = IceBackground,
    onBackground = DeepInkText,
    surface = IceSurface,
    onSurface = DeepInkText,
    surfaceVariant = IceSurfaceVariant,
    onSurfaceVariant = MutedSlateText,
    outline = IceOutline,
    error = Color(0xFFD32F2F),
    onError = Color.White,
)

val JaniyaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun JaniyaAiTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (useDark) JaniyaDarkColorScheme else JaniyaLightColorScheme,
        typography = JaniyaTypography,
        shapes = JaniyaShapes,
        content = content,
    )
}
