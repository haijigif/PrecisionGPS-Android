package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class TelemetryPalette(
    val excellent: Color,
    val good: Color,
    val fair: Color,
    val poor: Color,
    val chartGrid: Color,
    val chartFillStart: Color,
    val chartFillEnd: Color,
    val satelliteOverlay: Color,
    val recordingPulse: Color,
    val cardBorder: Color,
    val heroBackgroundTop: Color,
    val heroBackgroundBottom: Color
)

val DarkTelemetryPalette = TelemetryPalette(
    excellent = PrecisionEmerald,
    good = SignalCyan,
    fair = WarningAmber,
    poor = AlertCoral,
    chartGrid = Color(0xFF223347),
    chartFillStart = Color(0x5500E5FF),
    chartFillEnd = Color(0x0000E5FF),
    satelliteOverlay = Color(0xFFFFB300),
    recordingPulse = Color(0xFFFF4D4D),
    cardBorder = Color(0xFF22344A),
    heroBackgroundTop = Color(0xFF102030),
    heroBackgroundBottom = Color(0xFF0A121C)
)

val LightTelemetryPalette = TelemetryPalette(
    excellent = FieldEmerald,
    good = FieldTeal,
    fair = FieldAmber,
    poor = FieldCoral,
    chartGrid = Color(0xFFD2DEE9),
    chartFillStart = Color(0x40006D7E),
    chartFillEnd = Color(0x00006D7E),
    satelliteOverlay = Color(0xFFE65100),
    recordingPulse = Color(0xFFD32F2F),
    cardBorder = Color(0xFFCBD8E6),
    heroBackgroundTop = Color(0xFFE3F2F8),
    heroBackgroundBottom = Color(0xFFF6FAFD)
)

val LocalTelemetryPalette = staticCompositionLocalOf { DarkTelemetryPalette }

private val DarkColorScheme = darkColorScheme(
    primary = SignalCyan,
    onPrimary = Color(0xFF002026),
    primaryContainer = SignalCyanContainer,
    onPrimaryContainer = SignalCyanOnContainer,
    secondary = PrecisionEmerald,
    onSecondary = Color(0xFF002111),
    secondaryContainer = PrecisionEmeraldContainer,
    onSecondaryContainer = Color(0xFFB3FFD4),
    tertiary = WarningAmber,
    onTertiary = Color(0xFF2B1C00),
    tertiaryContainer = WarningAmberContainer,
    onTertiaryContainer = Color(0xFFFFE099),
    error = AlertCoral,
    onError = Color(0xFF330004),
    errorContainer = AlertCoralContainer,
    onErrorContainer = Color(0xFFFFDAD6),
    background = SlateVoid,
    onBackground = InkHighDark,
    surface = SlateSurface,
    onSurface = InkHighDark,
    surfaceVariant = SlateCard,
    onSurfaceVariant = InkMediumDark,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateCard,
    surfaceContainerHigh = SlateElevated,
    outline = SlateOutline,
    outlineVariant = SlateOutlineSubtle
)

private val LightColorScheme = lightColorScheme(
    primary = FieldTeal,
    onPrimary = Color.White,
    primaryContainer = FieldTealContainer,
    onPrimaryContainer = FieldTealOnContainer,
    secondary = FieldEmerald,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6F7E4),
    onSecondaryContainer = Color(0xFF002914),
    tertiary = FieldAmber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFECC2),
    onTertiaryContainer = Color(0xFF301D00),
    error = FieldCoral,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = DaylightCanvas,
    onBackground = InkHighLight,
    surface = DaylightSurface,
    onSurface = InkHighLight,
    surfaceVariant = DaylightCard,
    onSurfaceVariant = InkMediumLight,
    surfaceContainerLow = DaylightSurface,
    surfaceContainer = DaylightCard,
    surfaceContainerHigh = DaylightElevated,
    outline = DaylightOutline,
    outlineVariant = DaylightOutlineSubtle
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GpsPrecisionTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val telemetryPalette = if (darkTheme) DarkTelemetryPalette else LightTelemetryPalette

    CompositionLocalProvider(LocalTelemetryPalette provides telemetryPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
