package app.sphbuttons.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** The app's own palette (teal), used before Android 12 or when wallpaper colors are turned off. */
val BrandDark: ColorScheme = darkColorScheme(
    primary = Color(0xFF2FD4A7),
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF0E5141),
    onPrimaryContainer = Color(0xFF9AF5D4),
    secondary = Color(0xFFB1CCC2),
    onSecondary = Color(0xFF1C352D),
    secondaryContainer = Color(0xFF334B43),
    onSecondaryContainer = Color(0xFFCDE9DE),
    tertiary = Color(0xFFA6CCE0),
    onTertiary = Color(0xFF0A3445),
    background = Color(0xFF0B0E12),
    onBackground = Color(0xFFE3E7EC),
    surface = Color(0xFF0B0E12),
    onSurface = Color(0xFFE3E7EC),
    surfaceVariant = Color(0xFF232B36),
    onSurfaceVariant = Color(0xFFA9B3BF),
    surfaceContainerLowest = Color(0xFF07090C),
    surfaceContainerLow = Color(0xFF12161C),
    surfaceContainer = Color(0xFF161B22),
    surfaceContainerHigh = Color(0xFF1D232B),
    surfaceContainerHighest = Color(0xFF262E38),
    outline = Color(0xFF6C7784),
    outlineVariant = Color(0xFF3A434E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

val BrandLight: ColorScheme = lightColorScheme(
    primary = Color(0xFF006B55),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF7FF8D0),
    onPrimaryContainer = Color(0xFF002118),
    secondary = Color(0xFF4B635A),
    secondaryContainer = Color(0xFFCDE9DD),
    onSecondaryContainer = Color(0xFF072019),
    background = Color(0xFFF7FAF8),
    surface = Color(0xFFF7FAF8),
    surfaceContainer = Color(0xFFEBEFEC),
    surfaceContainerHigh = Color(0xFFE5E9E6),
    surfaceContainerHighest = Color(0xFFDFE3E1),
)

/** Material 3 Expressive with the phone's wallpaper colors (Android 12+) or the app's teal. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SphTheme(dark: Boolean = isSystemInDarkTheme(), wallpaperColors: Boolean = true, content: @Composable () -> Unit) {
    val c = LocalContext.current
    val scheme = when {
        wallpaperColors && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
        dark -> BrandDark
        else -> BrandLight
    }
    MaterialExpressiveTheme(colorScheme = scheme, motionScheme = MotionScheme.expressive(), content = content)
}

/** The car screen and car bar: always dark, for night driving and glare. */
@Composable
fun CarTheme(wallpaperColors: Boolean, content: @Composable () -> Unit) =
    SphTheme(dark = true, wallpaperColors = wallpaperColors, content = content)
