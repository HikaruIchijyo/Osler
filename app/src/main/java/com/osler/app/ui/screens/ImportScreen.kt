package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.delay

private enum class Step { Pick, Progress, Done }

/** Import flow: picker -> progress + log -> done. Secondary screens, no dock. */
@Composable
fun ImportScreen(onBack: () -> Unit, onOpenQBank: () -> Unit) {
    var step by remember { mutableStateOf(Step.Pick) }; var p by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(step) { if (step == Step.Progress) { while (p < 1f) { delay(120); p += .04f }; step = Step.Done } }
    val title = when (step) { Step.Pick -> "Import"; Step.Progress -> "Importing"; Step.Done -> "Import" }
    Column(Modifier.fillMaxSize()) {
        BackBar(title, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
            when (step) {
                Step.Pick -> Picker { step = Step.Progress }
                Step.Progress -> Progress(p)
                Step.Done -> Done()
            }
        }
        when (step) {
            Step.Progress -> ActionDock("Cancel", { step = Step.Pick; p = 0f })
            Step.Done -> ActionDock("Open QBank", onOpenQBank, "Shelf", onBack)
            else -> {}
        }
    }
}

@Composable
private fun Picker(onPick: () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth().drawBehind {
        drawRoundRect(line, cornerRadius = CornerRadius(14.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
    }.padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Description, Tone.Teal, size = 48.dp, radius = 18.dp)
        Text("Choose a resource pack", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
        Text("Pick a .osler file from your device. Questions, notes and media are added to your Shelf.", Modifier.padding(top = 4.dp, bottom = 20.dp),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        PillButton("Choose file", onPick, Modifier.fillMaxWidth())
    }
    SectionLabel("What gets imported", Modifier.padding(top = 12.dp))
    listOf("Questions and explanations", "Reference articles", "Images from the pack media folder").forEach { LogRow(it, true) }
}

@Composable
private fun Progress(p: Float) {
    HairlineCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(Icons.Rounded.Description, Tone.Teal)
            Column { Text("internal-medicine.osler", style = MaterialTheme.typography.titleMedium); Text("48.2 MB", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        ProgressHairline(p, Modifier.padding(top = 12.dp))
        Text("${(p * 100).toInt().coerceAtMost(100)}% · Copying media", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    SectionLabel("Log", Modifier.padding(top = 12.dp))
    LogRow("Reading manifest", true); LogRow("Validating 1,240 questions", true); LogRow("Indexing 212 articles", p > .3f); LogRow("Copying media (212 files)", p > .8f); LogRow("Building search index", p >= 1f)
}

@Composable
private fun LogRow(text: String, done: Boolean) = Row(Modifier.heightIn(min = 40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Icon(if (done) Icons.Rounded.Check else Icons.Rounded.Schedule, null, tint = if (done) LocalOsler.current.tones.green else MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Done() = Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    IconChip(Icons.Rounded.Check, Tone.Green, size = 64.dp, radius = 22.dp)
    Text("Import complete", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge)
    Text("Internal Medicine QBank is on your Shelf.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.padding(top = 32.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile("1,240", "Questions", Modifier.weight(1f)); StatTile("18", "Subjects", Modifier.weight(1f)); StatTile("212", "Media", Modifier.weight(1f))
    }
}
