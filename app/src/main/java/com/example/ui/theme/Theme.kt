package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val BossDeeColorScheme = darkColorScheme(
    primary = NeonPurple,
    onPrimary = Color(0xFF171102),
    primaryContainer = DeepNeonContainer,
    onPrimaryContainer = BossGold,
    secondary = ElectricViolet,
    onSecondary = Color(0xFF061636),
    secondaryContainer = Color(0xFF13264D),
    onSecondaryContainer = Color(0xFFC9DBFF),
    tertiary = WhatsAppGreen,
    onTertiary = WhatsAppDarkGreen,
    tertiaryContainer = WhatsAppDarkGreen,
    onTertiaryContainer = WhatsAppGreen,
    background = ObsidianBlack,
    onBackground = BossWhite,
    surface = ObsidianBlack,
    onSurface = BossWhite,
    surfaceVariant = CardPurple,
    onSurfaceVariant = SoftWhite,
    surfaceContainerLowest = Color(0xFF04060C),
    surfaceContainerLow = DeepPurpleBg,
    surfaceContainer = RoyalShadow,
    surfaceContainerHigh = CardPurple,
    surfaceContainerHighest = ElevatedPurple,
    outline = OutlinePurple,
    outlineVariant = Color(0xFF1C2C4D),
    error = DangerPink,
    onError = Color(0xFF2B050F),
    errorContainer = DangerContainer,
    onErrorContainer = Color(0xFFFFB4C2)
)

val BossDeeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun BossDeeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BossDeeColorScheme,
        typography = BossDeeTypography,
        shapes = BossDeeShapes,
        content = content
    )
}
