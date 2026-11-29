package org.drishtimitra.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DrishtiColors = darkColorScheme(
    primary = Amber,
    onPrimary = OnAmber,
    primaryContainer = SurfaceRaised,
    onPrimaryContainer = Amber,
    secondary = Info,
    onSecondary = Night,
    secondaryContainer = SurfaceRaised,
    onSecondaryContainer = TextPrimary,
    tertiary = Success,
    onTertiary = Night,
    background = Night,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceRaised,
    onSurfaceVariant = TextSecondary,
    outline = Border,
    error = Danger,
    onError = Night
)

@Composable
fun DrishtiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DrishtiColors,
        typography = Typography,
        content = content
    )
}
