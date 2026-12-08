package com.osler.app.data

import androidx.compose.ui.graphics.Color
import com.osler.app.ui.theme.Tones

/** Accent tones used across the UI. */
enum class Tone { Teal, Violet, Green, Amber, Rose, Blue }

fun Tones.of(t: Tone): Color = when (t) {
    Tone.Teal -> teal
    Tone.Violet -> violet
    Tone.Green -> green
    Tone.Amber -> amber
    Tone.Rose -> rose
    Tone.Blue -> blue
}
