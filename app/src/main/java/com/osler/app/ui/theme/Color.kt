package com.osler.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Category tone foregrounds used for icon chips, dots and labels. */
@Immutable
data class Tones(val teal: Color, val violet: Color, val green: Color, val amber: Color, val rose: Color, val blue: Color)

val LightTones = Tones(Color(0xFF0F766E), Color(0xFF6D4AE0), Color(0xFF15803D), Color(0xFFB45309), Color(0xFFBE185D), Color(0xFF1D6FB8))
val DarkTones = Tones(Color(0xFF2DD4BF), Color(0xFFA78BFA), Color(0xFF4ADE80), Color(0xFFFBBF24), Color(0xFFF472B6), Color(0xFF60A5FA))

/** Osler UI style swaps pink for a coral that reads as "needs attention" (review, wrong answers). */
val OslerUiLightTones = LightTones.copy(rose = Color(0xFFC0392B))
val OslerUiDarkTones = DarkTones.copy(rose = Color(0xFFFF6A4D))

/**
 * Fixed highlighter hues. These are content decoration (like the identity tones), not theme
 * tokens: faded over the surface they read as distinct tints in both light and dark themes while
 * `onSurface` text stays legible. [id] -1 means "accent", the legacy default for existing marks.
 */
@Immutable
data class HighlightColor(val id: Int, val base: Color, val name: String)

val HighlightPalette: List<HighlightColor> = listOf(
    HighlightColor(0, Color(0xFFFFCA28), "Yellow"),
    HighlightColor(1, Color(0xFF66BB6A), "Green"),
    HighlightColor(2, Color(0xFF42A5F5), "Blue"),
    HighlightColor(3, Color(0xFFEC407A), "Pink"),
    HighlightColor(4, Color(0xFFAB47BC), "Purple"),
)

/** Background tint for a mark of [id], or the accent for legacy/unknown ids. */
fun highlightColorFor(id: Int, fallbackAccent: Color, alpha: Float = .28f): Color {
    val base = if (id < 0) fallbackAccent else (HighlightPalette.firstOrNull { it.id == id }?.base ?: fallbackAccent)
    return base.fade(alpha)
}

/** Muted tinted tiles (category tiles, covers, poster art): background + matching foreground per slot. */
@Immutable
data class Tints(val bg: List<Color>, val fg: List<Color>) {
    fun bg(i: Int) = bg[Math.floorMod(i, bg.size)]
    fun fg(i: Int) = fg[Math.floorMod(i, fg.size)]
}

val DarkTints = Tints(
    listOf(Color(0xFF1F3A2E), Color(0xFF3A2330), Color(0xFF1E2A4A), Color(0xFF3F3318), Color(0xFF2B2447), Color(0xFF123B3F)),
    listOf(Color(0xFF7BD88F), Color(0xFFE08AB0), Color(0xFF8AA8F5), Color(0xFFE3B45C), Color(0xFFB79CFF), Color(0xFF4CCFD2)),
)
val LightTints = Tints(
    listOf(Color(0xFFDCEBD0), Color(0xFFEBD6DE), Color(0xFFD6DEF0), Color(0xFFEFE3C6), Color(0xFFE2DAF2), Color(0xFFD2EAEA)),
    listOf(Color(0xFF2F7A43), Color(0xFFB0356B), Color(0xFF3A5FB8), Color(0xFF9A6A12), Color(0xFF6D4AE0), Color(0xFF16767A)),
)

/** Per-accent primary + container pairs. Teal is exact from the spec; the rest are proposed values. */
@Immutable
data class Accent(
    val name: String,
    val lightPrimary: Color, val lightContainer: Color, val onLightContainer: Color,
    val darkPrimary: Color, val darkContainer: Color, val onDarkContainer: Color,
    val darkOnPrimary: Color = Color(0xFF0D1214),
)

private fun c(v: Long) = Color(v)
val Accents = listOf(
    Accent("Teal", c(0xFF0F766E), c(0xFFD3F0EB), c(0xFF053F3A), c(0xFF2DD4BF), c(0xFF14403F), c(0xFFA8F0E4), c(0xFF04201D)),
    Accent("Blue", c(0xFF1D6FB8), c(0xFFD6E8F8), c(0xFF0B3558), c(0xFF60A5FA), c(0xFF17324F), c(0xFFD3E6FC)),
    Accent("Indigo", c(0xFF4F46E5), c(0xFFE0E1FB), c(0xFF1B1A5E), c(0xFF818CF8), c(0xFF25264F), c(0xFFE0E3FF)),
    Accent("Violet", c(0xFF6D4AE0), c(0xFFE6DFFB), c(0xFF2B1A6B), c(0xFFA78BFA), c(0xFF2E2552), c(0xFFE9E2FF)),
    Accent("Green", c(0xFF15803D), c(0xFFD5F0DE), c(0xFF0A3B1D), c(0xFF4ADE80), c(0xFF143A22), c(0xFFD3F8E0)),
    Accent("Amber", c(0xFFB45309), c(0xFFF8E5CC), c(0xFF4A2205), c(0xFFFBBF24), c(0xFF4A3510), c(0xFFFDEBC0)),
    Accent("Orange", c(0xFFC2410C), c(0xFFFAE0D3), c(0xFF4F1D07), c(0xFFFB923C), c(0xFF4D2713), c(0xFFFFE0CC)),
    Accent("Rose", c(0xFFBE185D), c(0xFFF9D9E7), c(0xFF4F0A29), c(0xFFF472B6), c(0xFF4D1733), c(0xFFFFD9EA)),
    Accent("Pandan", c(0xFF4E7A0B), c(0xFFE3F2C0), c(0xFF1F3305), c(0xFFC7F24A), c(0xFF2F3E10), c(0xFFDFF59A), c(0xFF0B0C0F)),
)
