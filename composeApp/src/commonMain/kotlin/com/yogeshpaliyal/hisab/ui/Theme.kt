package com.yogeshpaliyal.hisab.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Material 3 with an Expressive feel, using stable APIs: Hisab's green brand scheme, tuned for
 * clear contrast (wallpaper colours are an option in Settings), roomier rounded shapes, heavier type for
 * headlines and numbers, and springy motion (see [Motion]).
 */

/** Platform colours (Material You on Android 12+), or null to use the brand scheme. */
@Composable
expect fun dynamicColorScheme(dark: Boolean): ColorScheme?

private val LightBrand = lightColorScheme(
    primary = Color(0xFF006C4C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF89F8C7),
    onPrimaryContainer = Color(0xFF002114),
    secondary = Color(0xFF3F5A4D),
    // Tonal buttons and chips sit on this: saturated enough to stand out from the background.
    secondaryContainer = Color(0xFFB9E6CC),
    onSecondaryContainer = Color(0xFF00210F),
    tertiary = Color(0xFF8B4A00),
    tertiaryContainer = Color(0xFFFFDCC2),
    onTertiaryContainer = Color(0xFF2D1600),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5FBF5),
    surface = Color(0xFFF5FBF5),
    onSurface = Color(0xFF151D18),
    onSurfaceVariant = Color(0xFF3D4943),
    outline = Color(0xFF5E6E65),
    outlineVariant = Color(0xFFBCCAC1),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF5EF),
    surfaceContainer = Color(0xFFE9EFE9),
    surfaceContainerHigh = Color(0xFFE4EAE3),
    surfaceContainerHighest = Color(0xFFDEE4DE),
)

private val DarkBrand = darkColorScheme(
    primary = Color(0xFF6CDBAC),
    onPrimary = Color(0xFF003826),
    primaryContainer = Color(0xFF005139),
    onPrimaryContainer = Color(0xFF89F8C7),
    secondary = Color(0xFFB3CCBE),
    secondaryContainer = Color(0xFF354B40),
    onSecondaryContainer = Color(0xFFCFE9D9),
    tertiary = Color(0xFFFFB77C),
    tertiaryContainer = Color(0xFF6A3800),
    onTertiaryContainer = Color(0xFFFFDCC2),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0E1512),
    surface = Color(0xFF0E1512),
    onSurface = Color(0xFFDEE5DF),
    onSurfaceVariant = Color(0xFFBFC9C2),
    outline = Color(0xFF8A958E),
    outlineVariant = Color(0xFF3F4943),
    surfaceContainerLowest = Color(0xFF09100D),
    surfaceContainerLow = Color(0xFF161D1A),
    surfaceContainer = Color(0xFF1A221E),
    surfaceContainerHigh = Color(0xFF252C28),
    surfaceContainerHighest = Color(0xFF303733),
)

private val HisabShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

private fun Typography.expressive(): Typography = copy(
    displayLarge = displayLarge.emphasis(),
    displayMedium = displayMedium.emphasis(),
    displaySmall = displaySmall.emphasis(),
    headlineLarge = headlineLarge.emphasis(),
    headlineMedium = headlineMedium.emphasis(),
    headlineSmall = headlineSmall.emphasis(),
    titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

private fun TextStyle.emphasis() = copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)

/** Shared motion specs: bouncy for things that move, snappy for colours. */
object Motion {
    fun <T> bouncy() = spring<T>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
    fun <T> snappy() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
}

/** Colours for money: "gets back" and "owes", readable in light and dark. */
object MoneyColors {
    @Composable
    fun positive(): Color = if (isSystemInDarkTheme()) Color(0xFF6CDBAC) else Color(0xFF006C4C)

    @Composable
    fun negative(): Color = MaterialTheme.colorScheme.error
}

/** [wallpaperColors]: use Material You colours from the wallpaper where available (off by default). */
@Composable
fun HisabTheme(wallpaperColors: Boolean = false, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = (if (wallpaperColors) dynamicColorScheme(dark) else null) ?: if (dark) DarkBrand else LightBrand
    MaterialTheme(
        colorScheme = colors,
        shapes = HisabShapes,
        typography = Typography().expressive(),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { content() }
    }
}
