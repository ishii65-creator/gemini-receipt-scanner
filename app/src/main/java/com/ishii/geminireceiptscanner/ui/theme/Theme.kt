package com.ishii.geminireceiptscanner.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFFD97706),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF451A03),
    secondary = Color(0xFF1E3A5F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0ECFA),
    onSecondaryContainer = Color(0xFF0F243E),
    background = Color(0xFFFFFCF5),
    onBackground = Color(0xFF1C1917),
    surface = Color.White,
    onSurface = Color(0xFF1C1917),
    surfaceVariant = Color(0xFFF5EFE3),
    onSurfaceVariant = Color(0xFF57534E),
    outlineVariant = Color(0xFFE7DFD1)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFBBF24),
    onPrimary = Color(0xFF3B1A00),
    primaryContainer = Color(0xFF5C3404),
    onPrimaryContainer = Color(0xFFFEF3C7),
    secondary = Color(0xFF93C5FD),
    onSecondary = Color(0xFF0C2340),
    secondaryContainer = Color(0xFF1E3A5F),
    onSecondaryContainer = Color(0xFFDBEAFE),
    background = Color(0xFF12110F),
    onBackground = Color(0xFFF5F5F4),
    surface = Color(0xFF1C1A17),
    onSurface = Color(0xFFF5F5F4),
    surfaceVariant = Color(0xFF292520),
    onSurfaceVariant = Color(0xFFD6D3D1),
    outlineVariant = Color(0xFF3F3A34)
)

@Composable
fun GeminiReceiptScannerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
