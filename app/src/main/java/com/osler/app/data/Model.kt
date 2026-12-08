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

object Sample {
    val groups = listOf(
        BankGroup("US", "USMLE", Tone.Teal, listOf(SubBank("us1", "Step 1", 3603, .48f), SubBank("us2", "Step 2", 3993, .21f), SubBank("us3", "Step 3", 1550, .06f))),
        BankGroup("AM", "AMBOSS", Tone.Rose, listOf(SubBank("am1", "Step 1", 2838, .10f), SubBank("am2", "2 CK", 3501, 0f), SubBank("am3", "Step 3", 2243, 0f))),
        BankGroup("FC", "FCPS", Tone.Violet, listOf(SubBank("fc1", "Ethics", 27, .30f), SubBank("fc2", "Systemic Pathology", 2795, .05f))),
    )
    val subjects = listOf(Subject("Cardiology", 412, .62f), Subject("Renal", 268, .38f), Subject("Neurology", 301, .12f), Subject("Endocrine", 188, 0f), Subject("Pharmacology", 354, .22f))
    val resources = listOf(
        Resource("Internal Medicine QBank", "osler-core@2.4.1", "QBank", "1,240 questions · 18 subjects", Icons.Rounded.MonitorHeart, Tone.Teal),
        Resource("Pharmacology Notes", "osler-notes@1.3.0", "Reference", "212 articles", Icons.Rounded.MenuBook, Tone.Violet),
        Resource("Clinical Calculators", "osler-tools@3.0.2", "Calculators", "64 calculators", Icons.Rounded.Calculate, Tone.Blue),
    )
    val banks = listOf(Bank("Cardiology", 660, .62f, 71, Tone.Teal), Bank("Renal", 410, .38f, 66, Tone.Blue), Bank("Neurology", 520, .12f, 58, Tone.Violet))
    val calcs = listOf(
        Calculator("anion-gap", "Anion gap", "Renal · Electrolytes", Icons.Rounded.WaterDrop, Tone.Blue),
        Calculator("cha2ds2", "CHA2DS2-VASc", "Cardiology · Stroke risk", Icons.Rounded.Favorite, Tone.Teal),
        Calculator("gcs", "Glasgow Coma Scale", "Neurology · Trauma", Icons.Rounded.Psychology, Tone.Violet),
        Calculator("ca-corr", "Corrected calcium", "Endocrine · Electrolytes", Icons.Rounded.GpsFixed, Tone.Green),
        Calculator("wells", "Wells score", "Pulmonology · PE", Icons.Rounded.Schedule, Tone.Amber),
    )
    val questions = listOf(
        Mcq("Cardiology", "A 58-year-old man presents with crushing chest pain. ECG shows ST elevation in II, III and aVF. Which artery is most likely occluded?",
            listOf(McqOption("A", "Left anterior descending"), McqOption("B", "Left circumflex"), McqOption("C", "Right coronary artery"), McqOption("D", "Left main")),
            2, "Inferior STEMI reflects occlusion of the right coronary artery, which supplies the inferior wall in most patients."),
    )
}
