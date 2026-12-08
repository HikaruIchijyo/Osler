package com.osler.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Category tone foregrounds used for icon chips, dots and labels. */
@Immutable
data class Tones(val teal: Color, val violet: Color, val green: Color, val amber: Color, val rose: Color, val blue: Color)

val LightTones = Tones(Color(0xFF0F766E), Color(0xFF6D4AE0), Color(0xFF15803D), Color(0xFFB45309), Color(0xFFBE185D), Color(0xFF1D6FB8))
val DarkTones = Tones(Color(0xFF2DD4BF), Color(0xFFA78BFA), Color(0xFF4ADE80), Color(0xFFFBBF24), Color(0xFFF472B6), Color(0xFF60A5FA))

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
    Accent("Teal", c(0xFF0F766E), c(0xFFD3F0EB), c(0xFF053F3A), c(0xFF4FD1C0), c(0xFF12403B), c(0xFFB9F2EA), c(0xFF00201C)),
    Accent("Blue", c(0xFF1D6FB8), c(0xFFD6E8F8), c(0xFF0B3558), c(0xFF60A5FA), c(0xFF17324F), c(0xFFD3E6FC)),
    Accent("Indigo", c(0xFF4F46E5), c(0xFFE0E1FB), c(0xFF1B1A5E), c(0xFF818CF8), c(0xFF25264F), c(0xFFE0E3FF)),
    Accent("Violet", c(0xFF6D4AE0), c(0xFFE6DFFB), c(0xFF2B1A6B), c(0xFFA78BFA), c(0xFF2E2552), c(0xFFE9E2FF)),
    Accent("Green", c(0xFF15803D), c(0xFFD5F0DE), c(0xFF0A3B1D), c(0xFF4ADE80), c(0xFF143A22), c(0xFFD3F8E0)),
    Accent("Amber", c(0xFFB45309), c(0xFFF8E5CC), c(0xFF4A2205), c(0xFFFBBF24), c(0xFF4A3510), c(0xFFFDEBC0)),
    Accent("Orange", c(0xFFC2410C), c(0xFFFAE0D3), c(0xFF4F1D07), c(0xFFFB923C), c(0xFF4D2713), c(0xFFFFE0CC)),
    Accent("Rose", c(0xFFBE185D), c(0xFFF9D9E7), c(0xFF4F0A29), c(0xFFF472B6), c(0xFF4D1733), c(0xFFFFD9EA)),
)
