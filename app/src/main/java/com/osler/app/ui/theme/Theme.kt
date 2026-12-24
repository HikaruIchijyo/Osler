package com.osler.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode { Light, Dark, System, Black }

data class AppSettings(
    val mode: ThemeMode = ThemeMode.System,
    /** Default is Pandan lime, the Osler UI accent. */
    val accent: Int = 8,
    val dynamicColor: Boolean = false, // opt-in only
    val haptics: Boolean = true,
    val reduceMotion: Boolean = false,
    /** 0 = Clinical (serif, roomy), 1 = Compact (dense list), 2 = Focus (one question at a time, less chrome). */
    val qbankStyle: Int = 0,
    /** 0 = Rounded, 1 = Outlined, 2 = Filled, 3 = Sharp, 4 = Lucide. */
    val iconStyle: Int = 0,
    /** Reader body size: 0 = Standard, 1 = Large, 2 = Largest. */
    val readerTextSize: Int = 0,
    /** Frosted-glass surfaces over a soft glowing backdrop (Classic choice; Osler UI always uses it). */
    val glass: Boolean = true,
    /** Interface style: 0 = Classic, 1 = Osler UI (hero Home, pill controls, icon-only dock, Figtree + Bricolage). Osler UI is the default. */
    val uiStyle: Int = 1,
    /** Show a pack's own icon.png (from the imported zip) on home/shelf cards. */
    val packIcons: Boolean = false,
    /** Show the visible Highlight chip in question/reader tool rows. Off = long-press tooltip only. */
    val showHighlightChip: Boolean = true,
    /** File name of a user font in filesDir/fonts, applied to reader and quiz content only. */
    val contentFont: String = "",
    /** Epoch millis until which the "update available" card stays hidden after dismissal. */
    val updateSnoozeUntil: Long = 0L,
    /** Routes in the bottom bar, in order. Unknown routes are ignored; see [com.osler.app.ui.components.DockDefault]. */
    val dockRoutes: List<String> = com.osler.app.ui.components.DockDefault,
    /** 0 = bottom, 1 = top, 2 = hidden. */
    val dockPosition: Int = 0,
    /** Exam plan (local only): label, target date as epoch day, and question target. */
    val examName: String = "",
    val examDateEpochDay: Long = -1L,
    val examQuestionsTarget: Int = 0,
    /** Question of the Day local state (deterministic per local day; streak counts answered days). */
    val qotdEnabled: Boolean = true,
    val qotdDateEpochDay: Long = -1L,
    val qotdPack: String = "",
    val qotdQuestionId: Int = -1,
    val qotdStreak: Int = 0,
    val qotdLastAnsweredEpochDay: Long = -1L,
    val qotdLastCorrect: Boolean = false,
    /** Per-day QOTD record JSON map: {"epochDay":{"c":1|0,"s":streak}} (kept small). */
    val qotdHistoryJson: String = "{}",
    /** Epoch day when QOTD no-repeat pool was reset (ignore seen questions before this day). */
    val qotdSeenResetEpochDay: Long = -1L,
    /** Offline Doctordle (diagnosis-guess) daily drill: one deterministic case per local day. */
    val doctordleEnabled: Boolean = true,
    val doctordleDateEpochDay: Long = -1L,
    val doctordleCaseId: String = "",
    /** Today's guesses as JSON: [{"id":"..","name":"..","correct":false}] (bounded to 6). */
    val doctordleGuessesJson: String = "[]",
    val doctordleSolved: Boolean = false,
    val doctordleStreak: Int = 0,
    val doctordleLastAnsweredEpochDay: Long = -1L,
    /** Per-day Doctordle record: {"epochDay":{"c":1|0,"s":streak,"id":"caseId"}}. */
    val doctordleHistoryJson: String = "{}",
    /** Practice mode (separate from daily): current case, guesses, and seen-case ids (JSON array). */
    val doctordlePracticeCaseId: String = "",
    val doctordlePracticeGuessesJson: String = "[]",
    val doctordlePracticeSolved: Boolean = false,
    val doctordlePracticeAnswered: Boolean = false,
    val doctordlePracticeSeenJson: String = "[]",
    /** Exam plan selected qbank folder names (CSV). Empty means all qbank packs. */
    val examBankFolders: String = "",
    val examTemplate: String = "",
    /** Multiple exam plans JSON + active plan id (active plan fields above stay in sync). */
    val examPlansJson: String = "[]",
    val activeExamPlanId: String = "",
    /** In-app diagnostics. Debug entries are recorded only when enabled. */
    val debugLogging: Boolean = false,
    /** AI assistant (beta). Off by default; when on, module text may be sent to Google Gemini. */
    val aiConsent: Boolean = false,
    /** Gemini model used by the AI assistant. The API key itself never lives in AppSettings. */
    val aiModel: String = "gemini-2.5-flash",
    /** Legacy single custom persona (migrated into [aiPromptsJson]). Kept for migration only. */
    val aiSystemPrompt: String = "",
    /** Selectable AI instruction prompts (JSON). Always includes the built-in default. */
    val aiPromptsJson: String = "[]",
    /** Active prompt id from [aiPromptsJson]. */
    val aiActivePromptId: String = "default",
    /** Show local source/citation chips under AI answers when available. */
    val aiShowSources: Boolean = true,
    /** Show suggestion/mode chips in AI chat. */
    val aiSuggestions: Boolean = true,
    /** Allow attaching images to AI chat (sent only when you tap Ask). */
    val aiAllowImages: Boolean = false,
    /** Prefer concise answers. */
    val aiConcise: Boolean = false,
    /** Show online citation links (PubMed/PMC IDs) when present in AI answers. No auto-browsing. */
    val aiOnlineSources: Boolean = false,
    /** Home section order/visibility JSON (versioned). Empty = default layout. */
    val homeLayoutJson: String = "",
)

@Immutable
data class OslerExtras(
    val tones: Tones, val dock: Color, val dockBorder: Color, val dockElevation: Dp, val isDark: Boolean,
    val qbankStyle: Int = 0, val readerTextSize: Int = 0,
    val glass: Boolean = false, val tints: Tints = DarkTints, val oslerUi: Boolean = false,
    val packIcons: Boolean = false,
    val showHighlightChip: Boolean = true,
)

val LocalOsler = staticCompositionLocalOf<OslerExtras> { error("OslerTheme missing") }
/** User content font; null keeps the bundled serif used for stems and explanations. */
val LocalContentFont = staticCompositionLocalOf<androidx.compose.ui.text.font.FontFamily?> { null }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalHapticsOn = staticCompositionLocalOf { true }
val LocalIconStyle = staticCompositionLocalOf { 0 }
/** Bottom content padding = dock height + gesture inset on top-level screens, 0 on secondary screens. */
val LocalDockInset = compositionLocalOf { 0.dp }
/** True while the dock sits at the top edge; top-level screens then pad the top instead of the bottom. */
val LocalDockTop = compositionLocalOf { false }

val OslerUiShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

val ClassicShapes = Shapes(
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

private fun oslerUiLight(a: Accent) = lightColorScheme(
    primary = a.lightPrimary, onPrimary = Color.White, primaryContainer = a.lightContainer, onPrimaryContainer = a.onLightContainer,
    secondary = c(0xFF5E6358), onSecondary = Color.White,
    background = c(0xFFF5F1E8), onBackground = c(0xFF14150F), surface = c(0xFFF5F1E8), onSurface = c(0xFF14150F),
    surfaceVariant = c(0xFFECE7DA), onSurfaceVariant = c(0xFF6B6D62), outline = c(0xFF8D8F82), outlineVariant = c(0xFFDDD7C6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = c(0xFFF0EBDD),
    surfaceContainerHigh = Color.White, surfaceContainerHighest = c(0xFFE8E2D3), error = c(0xFFC0392B),
)

private fun oslerUiDark(a: Accent) = darkColorScheme(
    primary = a.darkPrimary, onPrimary = a.darkOnPrimary, primaryContainer = a.darkContainer, onPrimaryContainer = a.onDarkContainer,
    secondary = c(0xFFB8BBA9), onSecondary = c(0xFF1E2014),
    background = c(0xFF0B0C0F), onBackground = c(0xFFF5F1E8), surface = c(0xFF0B0C0F), onSurface = c(0xFFF5F1E8),
    surfaceVariant = c(0xFF1C1F26), onSurfaceVariant = c(0xFFA3A597), outline = c(0xFF6E7068), outlineVariant = c(0xFF262930),
    surfaceContainerLowest = c(0xFF08090B), surfaceContainerLow = c(0xFF14161B), surfaceContainer = c(0xFF1A1D23),
    surfaceContainerHigh = c(0xFF1C1F26), surfaceContainerHighest = c(0xFF252830), error = c(0xFFFF8A73),
)

private fun oslerUiBlack(a: Accent) = oslerUiDark(a).copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = c(0xFF0B0C0F), surfaceContainer = c(0xFF111317), surfaceContainerHigh = c(0xFF15171B),
    surfaceContainerHighest = c(0xFF1E2126), surfaceVariant = c(0xFF1E2126), outlineVariant = c(0xFF22252A),
)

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

/** AMOLED surfaces over wallpaper colours, so Material You also works in the pure-black mode. */
private fun blackifyDynamic(base: ColorScheme) = base.copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = c(0xFF0A0C0D), surfaceContainer = c(0xFF101314), surfaceContainerHigh = c(0xFF101314),
    surfaceContainerHighest = c(0xFF1B1F21), surfaceVariant = c(0xFF1B1F21), outlineVariant = c(0xFF212628),
)

/**
 * Wallpaper-derived tile colours. Category tiles, posters and progress dots use [Tints] instead of
 * the scheme, so Material You needs its own set or the app would stay on the fixed accent palette.
 */
private fun dynamicTints(s: ColorScheme) = Tints(
    listOf(s.primaryContainer, s.secondaryContainer, s.tertiaryContainer, s.primaryContainer, s.secondaryContainer, s.tertiaryContainer),
    listOf(s.onPrimaryContainer, s.onSecondaryContainer, s.onTertiaryContainer, s.onPrimaryContainer, s.onSecondaryContainer, s.onTertiaryContainer),
)

/**
 * Decorative tones under Material You. Teal/violet/blue/amber follow the wallpaper while the two
 * semantic tones stay put: green still means correct and coral still means attention.
 */
private fun dynamicTones(base: Tones, s: ColorScheme) = base.copy(
    teal = s.primary, violet = s.tertiary, blue = s.secondary, amber = s.secondary,
)

/**
 * Glass: cards and chips become translucent panels over the glowing backdrop. Menus and dialogs
 * (surfaceContainer, surfaceContainerHigh) stay opaque so they remain readable.
 */
private fun glassify(base: ColorScheme, dark: Boolean) = base.copy(
    // iOS-style glass: cards are translucent panels over the glow backdrop.
    // These tokens are already glass — do not copy(alpha=) on them (DESIGN.md §4).
    surfaceContainerLowest = Color.Transparent,
    surfaceContainerLow = if (dark) Color.White.copy(alpha = .07f) else Color.White.copy(alpha = .58f),
    surfaceContainerHighest = if (dark) Color.White.copy(alpha = .12f) else Color(0x1214150F),
    outlineVariant = if (dark) Color.White.copy(alpha = .16f) else Color(0x2214150F),
)

/** Soft radial glows (accent top-left, violet right, cyan bottom), the backdrop of glass and the Home hero. */
fun Modifier.glowBackdrop(primary: Color, strength: Float): Modifier = drawBehind {
    val w = size.width; val h = size.height
    drawRect(Brush.radialGradient(listOf(primary.copy(alpha = .30f * strength), Color.Transparent), Offset(w * .12f, h * .06f), w * .95f))
    drawRect(Brush.radialGradient(listOf(Color(0xFF7B5CFF).copy(alpha = .26f * strength), Color.Transparent), Offset(w * .98f, h * .34f), w * .95f))
    drawRect(Brush.radialGradient(listOf(Color(0xFF00A6C8).copy(alpha = .20f * strength), Color.Transparent), Offset(w * .28f, h), w * 1.05f))
}

/** Root backdrop: flat background, plus the glow in glass mode. */
@Composable
fun Modifier.oslerGround(): Modifier {
    val cs = MaterialTheme.colorScheme
    val x = LocalOsler.current
    val flat = this.background(cs.background)
    return if (x.glass) flat.glowBackdrop(cs.primary, if (x.isDark) 1f else .6f) else flat
}

@Composable
fun OslerTheme(settings: AppSettings, content: @Composable () -> Unit) {
    // Keep the icon-style mirror in sync before anything reads an icon during this composition.
    com.osler.app.ui.components.IconStyle.current =
        settings.iconStyle.coerceIn(0, com.osler.app.ui.components.IconStyle.COUNT - 1)
    val a = Accents[settings.accent.coerceIn(Accents.indices)]
    val oslerUi = settings.uiStyle == 1
    // Osler UI is one fixed look: dark surfaces with glass always on. Classic keeps the theme choice,
    // and glass stays dark-only, so Light is never rendered under it.
    val glass = settings.glass || oslerUi
    val mode = if (oslerUi) ThemeMode.Dark
    else if (glass && settings.mode == ThemeMode.Light) ThemeMode.Dark
    else settings.mode
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode) {
        ThemeMode.Light -> false
        ThemeMode.Dark, ThemeMode.Black -> true
        ThemeMode.System -> if (glass) true else systemDark
    }
    // Dynamic color (Material You) from the wallpaper, when the user opted in via Settings.
    val context = LocalContext.current
    val contentFamily = remember(settings.contentFont) {
        if (settings.contentFont.isBlank()) null else runCatching {
            val file = java.io.File(context.filesDir, "fonts/${settings.contentFont}")
            if (file.isFile) androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(file)) else null
        }.getOrNull()
    }
    val dynamic = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    val base = when {
        mode == ThemeMode.Black -> dynamic?.let(::blackifyDynamic) ?: if (oslerUi) oslerUiBlack(a) else blackScheme(a)
        dark -> dynamic ?: if (oslerUi) oslerUiDark(a) else darkScheme(a)
        else -> dynamic ?: if (oslerUi) oslerUiLight(a) else lightScheme(a)
    }
    val scheme = if (glass) glassify(base, dark) else base
    val style = settings.qbankStyle.coerceIn(0, 2)
    val readerSize = settings.readerTextSize.coerceIn(0, 2)
    val black = mode == ThemeMode.Black
    val dockColor = when {
        glass -> scheme.surfaceContainer // opaque so the bar stays readable over content
        !dark -> Color.White
        black -> if (oslerUi) c(0xFF0B0C0F) else c(0xFF080A0B)
        else -> if (oslerUi) c(0xFF101216) else c(0xFF0F181D)
    }
    val dockBorder = when {
        glass -> scheme.outlineVariant
        !dark -> if (oslerUi) c(0xFFDDD7C6) else c(0xFFDCE3E5)
        black -> if (oslerUi) c(0xFF22252A) else c(0xFF212628)
        else -> if (oslerUi) c(0xFF262930) else c(0xFF22333B)
    }
    val tones = dynamic?.let { dynamicTones(if (dark) (if (oslerUi) OslerUiDarkTones else DarkTones) else (if (oslerUi) OslerUiLightTones else LightTones), it) }
        ?: if (dark) (if (oslerUi) OslerUiDarkTones else DarkTones) else (if (oslerUi) OslerUiLightTones else LightTones)
    // Dynamic colour must reach the tile palette too or the change is invisible on the shelf.
    val tints = if (dynamic != null) dynamicTints(dynamic) else if (dark) DarkTints else LightTints
    val extras = OslerExtras(
        tones, dockColor, dockBorder, if (glass || black || !dark) 0.dp else 10.dp, dark, style, readerSize, glass,
        tints, oslerUi, settings.packIcons, settings.showHighlightChip,
    )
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
        LocalContentFont provides contentFamily,
        LocalReducedMotion provides settings.reduceMotion,
        LocalHapticsOn provides settings.haptics,
        LocalIconStyle provides settings.iconStyle,
        LocalContentColor provides scheme.onSurface,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = if (oslerUi) OslerUiTypography else OslerTypography,
            shapes = if (oslerUi) OslerUiShapes else ClassicShapes,
            content = content,
        )
    }
}

/**
 * Scales a colour's existing alpha instead of overwriting it, for glass tokens that are already
 * translucent. A small floor keeps hairlines and dividers from disappearing entirely on glass.
 */
fun Color.fade(f: Float): Color = copy(alpha = (alpha * f).coerceIn(0.05f, 1f))
