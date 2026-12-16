package com.nexus.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NexusDarkColorScheme = darkColorScheme(
    primary = NexusCyan,
    onPrimary = Color.Black,
    primaryContainer = NexusCyanContainer,
    onPrimaryContainer = NexusCyan,
    secondary = NexusViolet,
    onSecondary = Color.Black,
    secondaryContainer = NexusVioletContainer,
    onSecondaryContainer = NexusViolet,
    tertiary = NexusVioletDark,
    background = NexusBackground,
    onBackground = NexusOnSurface,
    surface = NexusSurface,
    onSurface = NexusOnSurface,
    surfaceVariant = NexusSurfaceVariant,
    onSurfaceVariant = NexusOnSurfaceVariant,
    outline = NexusOutline,
    error = NexusError,
    onError = Color.Black
)

// Light scheme is prepared but Phase 1 defaults to Dark (Premium Dark Design)
private val NexusLightColorScheme = lightColorScheme(
    primary = NexusCyanDark,
    onPrimary = Color.White,
    secondary = NexusVioletDark,
    background = Color(0xFFFFFBFE),
    surface = Color(0xFFFFFBFE),
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F)
)

@Composable
fun NexusTheme(
    darkTheme: Boolean = true, // Default: Premium Dark
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NexusDarkColorScheme else NexusLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = NexusTypography,
        content = content
    )
}
