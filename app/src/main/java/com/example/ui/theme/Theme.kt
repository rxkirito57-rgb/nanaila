package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val NanailaDarkColorScheme = darkColorScheme(
    primary = NeonPurple,
    onPrimary = Color(0xFF0B0618),
    primaryContainer = DeepPurpleContainer,
    onPrimaryContainer = Color(0xFFEDE4FF),
    secondary = ElectricBlue,
    onSecondary = Color(0xFF00141C),
    secondaryContainer = DeepBlueContainer,
    onSecondaryContainer = Color(0xFFCFF4FF),
    tertiary = MagentaGlow,
    onTertiary = Color(0xFF1E0424),
    background = VoidBlack,
    onBackground = TextPrimary,
    surface = DeepObsidian,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = VoidBlack,
    surfaceContainerLow = DeepObsidian,
    surfaceContainer = SurfaceElevated,
    surfaceContainerHigh = SurfaceGlass,
    surfaceContainerHighest = SurfaceHighest,
    outline = HairlineGlow,
    outlineVariant = Color(0xFF1F223A),
    error = ErrorCrimson,
    onError = Color(0xFF28040D),
    errorContainer = ErrorContainerDark,
    onErrorContainer = Color(0xFFFFD9E0)
)

val NanailaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun NanailaTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = NanailaDarkColorScheme,
        typography = NanailaTypography,
        shapes = NanailaShapes,
        content = content
    )
}
