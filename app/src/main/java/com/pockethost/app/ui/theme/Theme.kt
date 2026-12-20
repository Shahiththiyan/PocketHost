package com.pockethost.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SlateBg = Color(0xFF0B1120)
val SlateCard = Color(0xFF131C31)
val SlateCardBorder = Color(0xFF23324D)
val SlateSurfaceVariant = Color(0xFF1C2942)
val SkyAccent = Color(0xFF38BDF8)
val LiveGreen = Color(0xFF22C55E)
val WarnAmber = Color(0xFFF59E0B)
val ErrorRed = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val ConsoleBg = Color(0xFF060A14)

private val PocketHostColorScheme = darkColorScheme(
    primary = SkyAccent,
    onPrimary = Color(0xFF042030),
    secondary = LiveGreen,
    onSecondary = Color(0xFF03210F),
    background = SlateBg,
    onBackground = TextPrimary,
    surface = SlateCard,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = SlateCardBorder,
    error = ErrorRed,
    onError = Color.White
)

@Composable
fun PocketHostTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PocketHostColorScheme,
        content = content
    )
}
