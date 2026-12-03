package info.piepgras.mandelbrotviewer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = BrandLight,
    secondary = BrandGrey,
    tertiary = Accent,
)

private val LightColorScheme = lightColorScheme(
    primary = Brand,
    secondary = BrandGrey,
    tertiary = Accent,
)

/**
 * Dynamic colour is on by default: on Android 12+ the app takes the user's
 * wallpaper palette (iOS has no such thing, and uses the app's own). Turn it off (dynamicColor = false) if the app's own colours
 * carry meaning - a game board, a chart, a status indicator - because wallpaper
 * colours will otherwise silently override them.
 */
@Composable
fun MandelbrotviewerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = (if (dynamicColor) dynamicColorScheme(darkTheme) else null)
        ?: if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}

/** The wallpaper-derived scheme where the platform has one (Android 12 and later), else null. */
@Composable
expect fun dynamicColorScheme(darkTheme: Boolean): ColorScheme?
