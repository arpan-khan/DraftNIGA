package com.draftniga.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalReducedMotion = staticCompositionLocalOf { false }

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.r4),
    small = RoundedCornerShape(Radius.r8),
    medium = RoundedCornerShape(Radius.r12),
    large = RoundedCornerShape(Radius.r12),
    extraLarge = RoundedCornerShape(Radius.r12),
)

private val DarkScheme = darkColorScheme(
    primary = DarkInk.accent,
    onPrimary = DarkInk.onAccent,
    primaryContainer = DarkInk.raised,
    onPrimaryContainer = DarkInk.ink,
    secondary = DarkInk.ink2,
    onSecondary = DarkInk.bg,
    secondaryContainer = DarkInk.raised,
    onSecondaryContainer = DarkInk.ink,
    tertiary = DarkInk.amber,
    onTertiary = DarkInk.onEmber,
    tertiaryContainer = DarkInk.raised,
    onTertiaryContainer = DarkInk.ink,
    background = DarkInk.bg,
    onBackground = DarkInk.ink,
    surface = DarkInk.surface,
    onSurface = DarkInk.ink,
    surfaceVariant = DarkInk.raised,
    onSurfaceVariant = DarkInk.ink2,
    surfaceTint = DarkInk.accent,
    inverseSurface = DarkInk.ink,
    inverseOnSurface = DarkInk.bg,
    error = DarkInk.ember,
    onError = DarkInk.onEmber,
    errorContainer = DarkInk.raised,
    onErrorContainer = DarkInk.ember,
    outline = DarkInk.hairStrong,
    outlineVariant = DarkInk.hair,
    scrim = Color.Black,
)

private val LightScheme = lightColorScheme(
    primary = LightInk.accent,
    onPrimary = LightInk.onAccent,
    primaryContainer = LightInk.raised,
    onPrimaryContainer = LightInk.ink,
    secondary = LightInk.ink2,
    onSecondary = LightInk.bg,
    secondaryContainer = LightInk.raised,
    onSecondaryContainer = LightInk.ink,
    tertiary = LightInk.amber,
    onTertiary = LightInk.onEmber,
    tertiaryContainer = LightInk.raised,
    onTertiaryContainer = LightInk.ink,
    background = LightInk.bg,
    onBackground = LightInk.ink,
    surface = LightInk.surface,
    onSurface = LightInk.ink,
    surfaceVariant = LightInk.raised,
    onSurfaceVariant = LightInk.ink2,
    surfaceTint = LightInk.accent,
    inverseSurface = LightInk.ink,
    inverseOnSurface = LightInk.bg,
    error = LightInk.ember,
    onError = LightInk.onEmber,
    errorContainer = LightInk.raised,
    onErrorContainer = LightInk.ember,
    outline = LightInk.hairStrong,
    outlineVariant = LightInk.hair,
    scrim = Color.Black,
)

private val AppTypography = Typography(
    displayLarge = T.display,
    displayMedium = T.display,
    displaySmall = T.display,
    headlineLarge = T.lead,
    headlineMedium = T.lead,
    headlineSmall = T.name,
    titleLarge = T.name,
    titleMedium = T.nameS,
    titleSmall = T.nameS,
    bodyLarge = T.body,
    bodyMedium = T.body,
    bodySmall = T.small,
    labelLarge = T.nameS,
    labelMedium = T.label,
    labelSmall = T.label,
)

@Composable
fun DraftNigaTheme(themeMode: String, reducedMotion: Boolean = false, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        "light" -> false
        "system" -> systemDark
        else -> true
    }
    val ink = if (dark) DarkInk else LightInk
    val scheme = if (dark) DarkScheme else LightScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(
        LocalInk provides ink,
        LocalReducedMotion provides reducedMotion,
        LocalContentColor provides ink.ink,
    ) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
    }
}
