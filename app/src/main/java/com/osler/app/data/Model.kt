package com.osler.app.data

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import com.osler.app.ui.theme.Tones
import androidx.compose.ui.graphics.Color

enum class Tone { Teal, Violet, Green, Amber, Rose, Blue }
fun Tones.of(t: Tone): Color = when (t) { Tone.Teal -> teal; Tone.Violet -> violet; Tone.Green -> green; Tone.Amber -> amber; Tone.Rose -> rose; Tone.Blue -> blue }

data class Resource(val name: String, val version: String, val type: String, val detail: String, val icon: ImageVector, val tone: Tone)
data class Bank(val name: String, val questions: Int, val done: Float, val accuracy: Int, val tone: Tone)
data class Calculator(val id: String, val name: String, val meta: String, val icon: ImageVector, val tone: Tone)
data class McqOption(val letter: String, val text: String)
data class SubBank(val id: String, val name: String, val questions: Int, val progress: Float)
data class BankGroup(val initials: String, val name: String, val tone: Tone, val subs: List<SubBank>) { val total get() = subs.sumOf { it.questions } }
data class Subject(val name: String, val questions: Int, val progress: Float)
data class Mcq(val subject: String, val stem: String, val options: List<McqOption>, val answer: Int, val explanation: String)
