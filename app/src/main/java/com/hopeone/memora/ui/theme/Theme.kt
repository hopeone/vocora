package com.hopeone.memora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = PrimaryGreen, onPrimary = Surface,
    primaryContainer = SoftSage, onPrimaryContainer = PrimaryGreen,
    secondary = PrimaryGreen, onSecondary = Surface,
    secondaryContainer = SoftSage, onSecondaryContainer = PrimaryGreen,
    background = Background, onBackground = TextPrimary,
    surface = Surface, onSurface = TextPrimary,
    surfaceContainerHigh = SoftSage, surfaceVariant = SoftSage,
    onSurfaceVariant = TextSecondary, outline = TextSecondary,
    outlineVariant = Border, tertiary = PrimaryGreen
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAAD3BD), onPrimary = Color(0xFF15382A),
    secondaryContainer = Color(0xFF284C3D), onSecondaryContainer = Color(0xFFD6F2E2),
    primaryContainer = Color(0xFF284C3D), onPrimaryContainer = Color(0xFFD6F2E2),
    background = Color(0xFF121714), onBackground = Color(0xFFE7EDE8),
    surface = Color(0xFF1B231F), onSurface = Color(0xFFE7EDE8),
    surfaceContainerHigh = Color(0xFF26312A),
    onSurfaceVariant = Color(0xFFBFCBC2), outline = Color(0xFF89978D),
    outlineVariant = Color(0xFF37453C),
    secondary = Color(0xFFB0CCBA), tertiary = Color(0xFFA6CCD3)
)

/** 시스템 테마에 따라 Memora의 밝은 색상 또는 어두운 색상을 적용한다. */
@Composable
fun MemoraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = VocoraTypography,
        content = content
    )
}
