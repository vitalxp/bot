package app.taxicom.commandos.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * High-contrast TaxiCom palette (showcase + WCAG-oriented body text).
 * Dark: near-white on navy — never black/near-black on charcoal.
 * Light: near-ink on white/off-white — never muddy gray-on-gray.
 */

@kotlinx.serialization.Serializable
enum class ThemeMode { SYSTEM, DARK, LIGHT }

@kotlinx.serialization.Serializable
enum class ThemeAccent {
    TEAL,
    AMBER,
    HIGH_CONTRAST,
}

val Teal = Color(0xFF2ED9EF)
val TealDeep = Color(0xFF007C8A)
val Amber = Color(0xFFFFC107)
val AmberDim = Color(0xFFB8860B)
val Take = Color(0xFF2ECC71)
val TakeOnLight = Color(0xFF0B7A4B)
val Maybe = Color(0xFFFFC107)
val Skip = Color(0xFFFF5252)
val BoltGreen = Color(0xFF2ECC71)
val UberInk = Color(0xFF121417)
val UberFog = Color(0xFFF1F3F4)
val FreeNowPink = Color(0xFFE5004B)

val NightBg = Color(0xFF0B0E14)
val NightBgMid = Color(0xFF121722)
val NightBgDeep = Color(0xFF070A10)
val NightSurface = Color(0xFF161B26)
val NightVariant = Color(0xFF232A38)
val DayBg = Color(0xFFF4F6F8)
val DaySurface = Color(0xFFFFFFFF)
val DayVariant = Color(0xFFE6E9EE)

/** Dark-mode body / titles — high contrast on navy. */
private val DarkOn = Color(0xFFF1F3F4)
/** Dark-mode secondary labels — still clearly readable (not muddy #9AA0A6). */
private val DarkOnMuted = Color(0xFFC9CDD6)
/** Light-mode body. */
private val LightOn = Color(0xFF121417)
/** Light-mode secondary — dark enough on white AND on DayVariant. */
private val LightOnMuted = Color(0xFF3A3F4A)

private fun darkScheme(accent: ThemeAccent) = darkColorScheme(
    primary = when (accent) {
        ThemeAccent.TEAL -> Teal
        ThemeAccent.AMBER -> Amber
        ThemeAccent.HIGH_CONTRAST -> Color(0xFF5CEFFF)
    },
    onPrimary = Color(0xFF002F35),
    primaryContainer = when (accent) {
        ThemeAccent.TEAL, ThemeAccent.HIGH_CONTRAST -> Color(0xFF005965)
        ThemeAccent.AMBER -> Color(0xFF4A3800)
    },
    onPrimaryContainer = when (accent) {
        ThemeAccent.TEAL, ThemeAccent.HIGH_CONTRAST -> Color(0xFFB8F5FF)
        ThemeAccent.AMBER -> Color(0xFFFFE08A)
    },
    secondary = Amber,
    onSecondary = Color(0xFF1A1200),
    secondaryContainer = Color(0xFF4A3800),
    onSecondaryContainer = Color(0xFFFFE08A),
    tertiary = Take,
    onTertiary = Color(0xFF00391F),
    background = NightBg,
    onBackground = DarkOn,
    surface = NightSurface,
    onSurface = DarkOn,
    surfaceVariant = NightVariant,
    onSurfaceVariant = DarkOnMuted,
    outline = if (accent == ThemeAccent.HIGH_CONTRAST) Color(0xFF8B93A3) else Color(0xFF5A6475),
    outlineVariant = Color(0xFF3A4252),
    error = Skip,
    onError = Color(0xFF1A0505),
    inverseSurface = DarkOn,
    inverseOnSurface = NightBg,
    inversePrimary = TealDeep,
)

private fun lightScheme(accent: ThemeAccent) = lightColorScheme(
    primary = when (accent) {
        ThemeAccent.TEAL -> TealDeep
        ThemeAccent.AMBER -> AmberDim
        ThemeAccent.HIGH_CONTRAST -> Color(0xFF005662)
    },
    onPrimary = Color.White,
    primaryContainer = when (accent) {
        ThemeAccent.TEAL, ThemeAccent.HIGH_CONTRAST -> Color(0xFFB2EBF2)
        ThemeAccent.AMBER -> Color(0xFFFFE6A3)
    },
    onPrimaryContainer = when (accent) {
        ThemeAccent.TEAL, ThemeAccent.HIGH_CONTRAST -> Color(0xFF002F35)
        ThemeAccent.AMBER -> Color(0xFF3D2E00)
    },
    secondary = AmberDim,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE6A3),
    onSecondaryContainer = Color(0xFF3D2E00),
    tertiary = TakeOnLight,
    onTertiary = Color.White,
    background = DayBg,
    onBackground = LightOn,
    surface = DaySurface,
    onSurface = LightOn,
    surfaceVariant = DayVariant,
    onSurfaceVariant = LightOnMuted,
    outline = if (accent == ThemeAccent.HIGH_CONTRAST) Color(0xFF5A6575) else Color(0xFF8A919C),
    outlineVariant = Color(0xFFD0D4DB),
    error = Color(0xFFC62828),
    onError = Color.White,
    inverseSurface = NightSurface,
    inverseOnSurface = DarkOn,
    inversePrimary = Teal,
)

private val Type = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 48.sp, lineHeight = 56.sp, letterSpacing = (-1).sp),
    displayMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold, fontSize = 36.sp, lineHeight = 44.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
)

private val Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

val androidx.compose.material3.ColorScheme.brand: Color
    @Composable @ReadOnlyComposable get() = primary

val androidx.compose.material3.ColorScheme.money: Color
    @Composable @ReadOnlyComposable get() = secondary

/** Verdict TAKE — brighter in dark, deeper in light for text/icons. */
val androidx.compose.material3.ColorScheme.verdictTake: Color
    @Composable @ReadOnlyComposable get() =
        if (background.luminance() < 0.5f) Take else TakeOnLight

val androidx.compose.material3.ColorScheme.verdictMaybe: Color
    @Composable @ReadOnlyComposable get() = secondary

val androidx.compose.material3.ColorScheme.verdictSkip: Color
    @Composable @ReadOnlyComposable get() = error

private fun Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue

@Composable
fun TaxiCommandosTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    accent: ThemeAccent = ThemeAccent.TEAL,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> phoneInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val scheme = if (dark) darkScheme(accent) else lightScheme(accent)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = scheme, typography = Type, shapes = Shapes) {
        // Default LocalContentColor is black — fatal on dark cockpit. Always pair with onBackground.
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = scheme.background,
            contentColor = scheme.onBackground,
        ) {
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}

@Composable
private fun phoneInDarkTheme(): Boolean {
    // Locale wrap replaces LocalConfiguration. Night mode is read from the phone itself.
    LocalConfiguration.current
    val phone = Resources.getSystem().configuration
    return (phone.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
