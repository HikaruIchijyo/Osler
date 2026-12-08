package com.osler.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.osler.app.data.Sample
import com.osler.app.data.of
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalDockInset
import com.osler.app.ui.theme.LocalOsler
import com.osler.app.ui.theme.OslerShapes

/** Secondary screen: no dock. StemSlab + AnswerRail + ActionDock; explanation after check. */
@Composable
fun QuestionScreen(onClose: () -> Unit, onFinish: () -> Unit) {
    val q = Sample.questions.first()
    var picked by remember { mutableIntStateOf(-1) }; var checked by remember { mutableStateOf(false) }
    val haptic = rememberHaptic()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundIconButton(Icons.Rounded.Close, "Close session", onClose, outlined = false)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(q.subject.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("12 / 40", style = MaterialTheme.typography.labelLarge)
            }
            Text("18:42", Modifier.width(44.dp), style = MaterialTheme.typography.labelLarge)
        }
        ProgressHairline(.30f, Modifier.padding(horizontal = 24.dp), height = 2.dp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
            StemSlab(q.stem)
            q.options.forEachIndexed { i, o ->
                val st = when { checked && i == q.answer -> RailState.Correct; checked && i == picked -> RailState.Wrong; i == picked -> RailState.Selected; else -> RailState.Default }
                AnswerRail(o.letter, o.text, st, enabled = !checked) { picked = i }
            }
            AnimatedVisibility(checked) {
                HairlineCard {
                    Text("EXPLANATION", style = MaterialTheme.typography.labelSmall, color = LocalOsler.current.tones.green)
                    Text(q.explanation, Modifier.padding(top = 6.dp), style = com.osler.app.ui.theme.ExplanationStyle)
                }
            }
        }
        ActionDock(if (checked) "Next" else "Check", { if (checked) onFinish() else if (picked >= 0) { checked = true; haptic(Tick.Success) } }, "Flag")
    }
}

@Composable
fun ResultsScreen(onDone: () -> Unit, onReview: () -> Unit) {
    val t = LocalOsler.current.tones
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).statusBarsPadding().padding(24.dp), Arrangement.spacedBy(12.dp)) {
            Text("SESSION COMPLETE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Results", style = MaterialTheme.typography.headlineMedium)
            ResultSlab("Score", "78%", null, "31 of 40 correct · Above the 70% pass mark", Band.Normal) {
                StatTile("42:10", "Time", Modifier.weight(1f)); StatTile("63 s", "Avg per item", Modifier.weight(1f)); StatTile("4", "Flagged", Modifier.weight(1f))
            }
            SectionLabel("By subject", Modifier.padding(top = 12.dp))
            listOf(Triple("Cardiology", .85f, t.teal), Triple("Renal", .70f, t.blue), Triple("Neurology", .62f, t.violet), Triple("Endocrine", .90f, t.green), Triple("Pharmacology", .55f, t.amber)).forEach { (n, p, c) ->
                Column { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(n, style = MaterialTheme.typography.labelLarge); Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    ProgressHairline(p, Modifier.padding(top = 6.dp), color = c) }
            }
        }
        ActionDock("Review incorrect", onReview, "Done", onDone)
    }
}
