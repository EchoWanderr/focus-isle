package com.focusisle.timer.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.focusisle.timer.data.ThemeMode

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6BD4FF),
    onPrimary = Color(0xFF00344A),
    primaryContainer = Color(0xFF004E6B),
    onPrimaryContainer = Color(0xFFB9E9FF),
    secondary = Color(0xFF67E0D0),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF005048),
    onSecondaryContainer = Color(0xFFA0F3E7),
    tertiary = Color(0xFFA8C7FF),
    onTertiary = Color(0xFF0A2F5C),
    tertiaryContainer = Color(0xFF224A7A),
    onTertiaryContainer = Color(0xFFD5E3FF),
    background = Color(0xFF030D17),
    onBackground = Color(0xFFD6E7F5),
    surface = Color(0xFF071522),
    onSurface = Color(0xFFD6E7F5),
    surfaceVariant = Color(0xFF102838),
    onSurfaceVariant = Color(0xFF9EBDD0),
    outline = Color(0xFF6E8DA1),
    outlineVariant = Color(0xFF284658),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF00688C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC0E8FF),
    onPrimaryContainer = Color(0xFF00344A),
    secondary = Color(0xFF006B62),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF9DF2E7),
    onSecondaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFF315F9B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD4E3FF),
    onTertiaryContainer = Color(0xFF001C3A),
    background = Color(0xFFF3F9FE),
    onBackground = Color(0xFF0A1E2B),
    surface = Color(0xFFFAFDFF),
    onSurface = Color(0xFF0A1E2B),
    surfaceVariant = Color(0xFFDDEAF2),
    onSurfaceVariant = Color(0xFF3E5565),
    outline = Color(0xFF6D8494),
    outlineVariant = Color(0xFFBDCFDB),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val FocusShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(30.dp),
)

private val BaseTypography = Typography()
private val FocusTypography = BaseTypography.copy(
    headlineLarge = BaseTypography.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

@Composable
fun FocusIsleTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity() ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    val colors = if (dark) DarkColors else LightColors
    // MaterialTheme does not set LocalContentColor on its own. Without this, Text outside a
    // Surface falls back to black, which is unreadable on the dark ocean background.
    CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
        MaterialTheme(
            colorScheme = colors,
            typography = FocusTypography,
            shapes = FocusShapes,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
