package com.osler.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.osler.app.R

/** Inter: UI sans, bundled static weights (OFL). */
val Sans: FontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** Merriweather: stems and explanations only (OFL). */
val Serif: FontFamily = FontFamily(
    Font(R.font.merriweather_regular, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.merriweather_bold, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.merriweather_italic, FontWeight.Normal, FontStyle.Italic),
)

private const val TNUM = "tnum" // tabular numerals for ALL numbers, stats and timers

private fun s(size: Int, line: Int, w: FontWeight, track: Float = 0f, family: FontFamily = Sans) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = w, letterSpacing = track.sp, fontFeatureSettings = TNUM)

val OslerTypography = Typography(
    displaySmall = s(36, 42, FontWeight.SemiBold, -0.8f),
    headlineMedium = s(30, 36, FontWeight.SemiBold, -0.6f),
    headlineSmall = s(24, 30, FontWeight.SemiBold, -0.4f),
    titleLarge = s(22, 28, FontWeight.SemiBold, -0.3f),
    titleMedium = s(16, 22, FontWeight.SemiBold),
    titleSmall = s(14, 20, FontWeight.SemiBold, 0.1f),
    bodyLarge = s(16, 24, FontWeight.Normal),
    bodyMedium = s(14, 20, FontWeight.Normal),
    bodySmall = s(12, 16, FontWeight.Normal, 0.1f),
    labelLarge = s(14, 20, FontWeight.Medium),
    labelMedium = s(12, 16, FontWeight.Medium, 0.2f),
    labelSmall = s(11, 14, FontWeight.SemiBold, 0.9f),
)

/** Serif is ONLY for question stems and explanations. */
val StemStyle = s(16, 24, FontWeight.Normal, family = Serif)
val ExplanationStyle = s(14, 22, FontWeight.Normal, family = Serif)
