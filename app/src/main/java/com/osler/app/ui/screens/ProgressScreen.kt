package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.ProgressStore
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PackProgress(
    val row: CatalogRow,
    val answered: Int,
    val correct: Int,
    val incorrect: Int,
    val due: Int,
)

/**
 * Progress dashboard: how much of each question bank is answered, how accurate the answers are,
 * and how many cards are due right now. Everything is computed from [ProgressStore]; nothing here
 * is a made-up number.
 */
@Composable
fun ProgressScreen(onBack: () -> Unit, onOpenBank: (String) -> Unit) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var packs by remember { mutableStateOf<List<PackProgress>>(emptyList()) }

    LaunchedEffect(Unit) {
        packs = withContext(Dispatchers.IO) {
            val progress = ProgressStore(context)
            PackCatalog.rows(context)
                .filter { it.kind == PackKind.QBank || it.kind == PackKind.Flashcards }
                .map { row ->
                    val folder = row.pack.folderName
                    PackProgress(
                        row = row,
                        answered = progress.answeredCount(folder),
                        correct = progress.correctCount(folder),
                        incorrect = progress.incorrect(folder).size,
                        due = progress.dueIds(folder).size,
                    )
                }
                .filter { it.answered > 0 }
                .sortedByDescending { it.answered }
        }
        loading = false
    }

    val answered = packs.sumOf { it.answered }
    val correct = packs.sumOf { it.correct }
    val incorrect = packs.sumOf { it.incorrect }
    val due = packs.sumOf { it.due }
    val accuracy = if (answered == 0) 0 else (correct * 100f / answered).toInt()

    Column(Modifier.fillMaxSize()) {
        BackBar("Progress", onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HairlineCard {
                    Text("Overall", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Metric("Answered", answered.toString(), Icons.Rounded.TaskAlt, Tone.Teal, Modifier.weight(1f))
                        Metric("Accuracy", if (answered == 0) "—" else "$accuracy%", Icons.Rounded.Insights, Tone.Green, Modifier.weight(1f))
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Metric("To review", incorrect.toString(), Icons.Rounded.School, Tone.Amber, Modifier.weight(1f))
                        Metric("Due now", due.toString(), Icons.Rounded.Timelapse, Tone.Rose, Modifier.weight(1f))
                    }
                }
            }

            if (loading) {
                item { HairlineCard { Text("Reading your progress…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            } else if (packs.isEmpty()) {
                item {
                    HairlineCard {
                        Text("Nothing answered yet", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Start a question bank and your accuracy, weak spots and review queue will appear here.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item { SectionLabel("By pack", Modifier.padding(top = 8.dp)) }
                items(packs.size) { index ->
                    val p = packs[index]
                    val pct = if (p.row.total > 0) p.answered.toFloat() / p.row.total else 0f
                    val acc = if (p.answered == 0) 0 else (p.correct * 100f / p.answered).toInt()
                    HairlineCard(onClick = { onOpenBank(p.row.pack.folderName) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.Rounded.School, Tone.Teal, size = 42.dp, radius = 14.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    p.row.pack.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${p.answered} of ${p.row.total} answered · $acc% correct",
                                    Modifier.padding(top = 2.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(10.dp))
                        ProgressHairline(pct.coerceIn(0f, 1f), height = 5.dp)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) {
                            Text("${p.incorrect} to review", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${p.due} due now", style = MaterialTheme.typography.labelSmall, color = if (p.due > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tone: Tone, modifier: Modifier = Modifier) {
    val fg = LocalOsler.current.tones.of(tone)
    Surface(
        modifier,
        shape = RoundedCornerShape(16.dp),
        color = fg.copy(alpha = .10f),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Icon(icon, null, Modifier.size(18.dp), tint = fg)
            Text(value, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
