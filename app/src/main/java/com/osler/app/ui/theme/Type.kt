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

/** Content styles, switched to the imported content font when the learner picked one. */
@androidx.compose.runtime.Composable
fun stemStyle(): TextStyle = LocalContentFont.current?.let { StemStyle.copy(fontFamily = it) } ?: StemStyle

@androidx.compose.runtime.Composable
fun explanationStyle(): TextStyle = LocalContentFont.current?.let { ExplanationStyle.copy(fontFamily = it) } ?: ExplanationStyle

/** Osler UI style: Figtree for UI text, Bricolage Grotesque for big display titles (both OFL). */
val Figtree: FontFamily = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_regular, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_semibold, FontWeight.Bold),
)
val Display: FontFamily = FontFamily(
    Font(R.font.bricolage_bold, FontWeight.SemiBold),
    Font(R.font.bricolage_bold, FontWeight.Bold),
    Font(R.font.bricolage_bold, FontWeight.ExtraBold),
)

private fun Typography.withFamily(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f), displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f), headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f), titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f), bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f), labelSmall = labelSmall.copy(fontFamily = f),
)

val OslerUiTypography: Typography = OslerTypography.withFamily(Figtree).let { base ->
    base.copy(
        displaySmall = s(40, 44, FontWeight.Bold, -1.0f, Display),
        headlineMedium = s(34, 38, FontWeight.Bold, -0.8f, Display),
        headlineSmall = s(26, 31, FontWeight.Bold, -0.5f, Display),
        titleLarge = s(22, 28, FontWeight.Bold, -0.3f, Display),
    )
}
