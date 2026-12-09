package com.osler.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode { Light, Dark, System, Black }

data class AppSettings(
    val mode: ThemeMode = ThemeMode.System,
    val accent: Int = 0,
    val dynamicColor: Boolean = false, // opt-in only
    val haptics: Boolean = true,
    val reduceMotion: Boolean = false,
    /** 0 = Clinical (serif, roomy), 1 = Compact (dense list), 2 = Focus (one question at a time, less chrome). */
    val qbankStyle: Int = 0,
    /** 0 = Rounded, 1 = Outlined, 2 = Filled, 3 = Sharp, 4 = Lucide. */
    val iconStyle: Int = 0,
    /** Reader body size: 0 = Standard, 1 = Large, 2 = Largest. */
    val readerTextSize: Int = 0,
)

@Immutable
data class OslerExtras(
    val tones: Tones, val dock: Color, val dockBorder: Color, val dockElevation: Dp, val isDark: Boolean,
    val qbankStyle: Int = 0, val readerTextSize: Int = 0,
)

val LocalOsler = staticCompositionLocalOf<OslerExtras> { error("OslerTheme missing") }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalHapticsOn = staticCompositionLocalOf { true }
val LocalIconStyle = staticCompositionLocalOf { 0 }
/** Bottom content padding = dock height + gesture inset on top-level screens, 0 on secondary screens. */
val LocalDockInset = compositionLocalOf { 0.dp }

val OslerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp), extraLarge = RoundedCornerShape(28.dp),
)

private fun c(v: Long) = Color(v)

/** Compose's LocalView context is often a ContextThemeWrapper; unwrap to the Activity for window control. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun lightScheme(a: Accent) = lightColorScheme(
    primary = a.lightPrimary, onPrimary = Color.White, primaryContainer = a.lightContainer, onPrimaryContainer = a.onLightContainer,
    secondary = c(0xFF4A635F), onSecondary = Color.White,
    background = c(0xFFF5F7F8), onBackground = c(0xFF111718), surface = c(0xFFF5F7F8), onSurface = c(0xFF111718),
    surfaceVariant = c(0xFFE6ECED), onSurfaceVariant = c(0xFF566366), outline = c(0xFF8A9699), outlineVariant = c(0xFFDCE3E5),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = c(0xFFEFF3F4),
    surfaceContainerHigh = Color.White, surfaceContainerHighest = c(0xFFE6ECED), error = c(0xFFBA1A1A),
)

private fun darkScheme(a: Accent) = darkColorScheme(
    primary = a.darkPrimary, onPrimary = a.darkOnPrimary, primaryContainer = a.darkContainer, onPrimaryContainer = a.onDarkContainer,
    secondary = c(0xFFA9C7C1), onSecondary = c(0xFF133530),
    background = c(0xFF0B1115), onBackground = c(0xFFE6EDEE), surface = c(0xFF0B1115), onSurface = c(0xFFE6EDEE),
    surfaceVariant = c(0xFF223039), onSurfaceVariant = c(0xFF93A6AB), outline = c(0xFF677B80), outlineVariant = c(0xFF22333B),
    surfaceContainerLowest = c(0xFF080D10), surfaceContainerLow = c(0xFF111A1F), surfaceContainer = c(0xFF172228),
    surfaceContainerHigh = c(0xFF172228), surfaceContainerHighest = c(0xFF223039), error = c(0xFFFFB4AB),
)

private fun blackScheme(a: Accent) = darkScheme(a).copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = c(0xFF0A0C0D), surfaceContainer = c(0xFF101314), surfaceContainerHigh = c(0xFF101314),
    surfaceContainerHighest = c(0xFF1B1F21), surfaceVariant = c(0xFF1B1F21), outlineVariant = c(0xFF212628),
)

@Composable
fun OslerTheme(settings: AppSettings, content: @Composable () -> Unit) {
    // Keep the icon-style mirror in sync before anything reads an icon during this composition.
    com.osler.app.ui.components.IconStyle.current = settings.iconStyle
    val a = Accents[settings.accent.coerceIn(Accents.indices)]
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.Black -> true
        ThemeMode.System -> systemDark
    }
    // Dynamic color (Material You) from the wallpaper, when the user opted in via Settings.
    val context = LocalContext.current
    val dynamic = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    val scheme = when {
        settings.mode == ThemeMode.Black -> blackScheme(a)
        dark -> dynamic ?: darkScheme(a)
        else -> dynamic ?: lightScheme(a)
    }
    val style = settings.qbankStyle.coerceIn(0, 2)
    val readerSize = settings.readerTextSize.coerceIn(0, 2)
    val extras = when {
        settings.mode == ThemeMode.Black ->
            OslerExtras(DarkTones, c(0xFF080A0B), c(0xFF212628), 0.dp, true, style, readerSize) // AMOLED: flat
        dark -> OslerExtras(DarkTones, c(0xFF0F181D), c(0xFF22333B), 10.dp, true, style, readerSize)
        else -> OslerExtras(LightTones, Color.White, c(0xFFDCE3E5), 0.dp, false, style, readerSize)
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }
    CompositionLocalProvider(
        LocalOsler provides extras,
        LocalReducedMotion provides settings.reduceMotion,
        LocalHapticsOn provides settings.haptics,
        LocalIconStyle provides settings.iconStyle,
        LocalContentColor provides scheme.onSurface,
    ) {
        MaterialTheme(colorScheme = scheme, typography = OslerTypography, shapes = OslerShapes, content = content)
    }
}
