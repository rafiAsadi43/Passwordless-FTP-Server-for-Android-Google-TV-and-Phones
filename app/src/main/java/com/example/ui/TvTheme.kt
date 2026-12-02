package com.example.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val TvBackground = Color(0xFF090D16)
val TvSurface = Color(0xFF131D31)
val TvSurfaceElevated = Color(0xFF1E293B)
val TvFocusRing = Color(0xFF38BDF8)
val TvFocusBackground = Color(0xFF1E3A5F)
val TvPrimary = Color(0xFF38BDF8)
val TvPrimaryVariant = Color(0xFF0284C7)
val TvGreen = Color(0xFF10B981)
val TvGreenGlow = Color(0x3310B981)
val TvRed = Color(0xFFEF4444)
val TvRedGlow = Color(0x33EF4444)
val TvAmber = Color(0xFFF59E0B)
val TvTextPrimary = Color(0xFFF8FAFC)
val TvTextSecondary = Color(0xFF94A3B8)
val TvConsoleBg = Color(0xFF050811)
val TvConsoleBorder = Color(0xFF1E293B)

private val DarkColorScheme = darkColorScheme(
    primary = TvPrimary,
    background = TvBackground,
    surface = TvSurface,
    onPrimary = Color.Black,
    onBackground = TvTextPrimary,
    onSurface = TvTextPrimary
)

@Composable
fun TvFtpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
