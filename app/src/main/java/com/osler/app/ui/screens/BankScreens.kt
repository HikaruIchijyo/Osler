package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.PackInfo
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.ProgressStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler

/** Level 1 — installed question packs. */
@Composable
fun QBankScreen(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val packs = remember { PackStore(context).installedPacks() }
    val repo = remember { PackRepository(context) }
    val progress = remember { ProgressStore(context) }
    val rows = remember(packs) {
        packs.map { pack -> PackBankRow(pack, repo.questionCount(pack), progress.answeredCount(pack.folderName)) }
    }
    if (rows.isEmpty()) {
        TopLevelScreen("QBank") { item { NoBanks() } }
        return
    }
    TopLevelScreen("QBank", subtitle = "${rows.size} packs · ${rows.sumOf { it.total }} questions") {
        itemsIndexed(rows) { i, row -> BankRow(row, { onOpen(row.pack.folderName) }, Modifier.stagger(i)) }
    }
}

private data class PackBankRow(val pack: PackInfo, val total: Int, val done: Int) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}

@Composable
private fun NoBanks() {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 52.dp, radius = 18.dp)
        Text("No question banks", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text("Import a resource pack to add question banks.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun BankRow(row: PackBankRow, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InitialsChip(row.pack.title.take(2).uppercase(), Tone.Teal)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    when {
                        row.total <= 0 -> "No questions yet"
                        row.done <= 0 -> "You haven't started · ${row.total} questions"
                        else -> "${row.done} of ${row.total} answered"
                    },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
        }
        if (row.total > 0) {
            ProgressHairline(row.fraction, Modifier.padding(top = 14.dp))
        }
    }
}

/** Level 2 — subjects inside a pack, with an "all questions" entry. */
@Composable
fun SubjectsScreen(folder: String, onBack: () -> Unit, onStart: (String, Int) -> Unit) {
    val context = LocalContext.current
    val pack = remember(folder) { PackStore(context).find(folder) }
    val repo = remember { PackRepository(context) }
    val progress = remember { ProgressStore(context) }
    if (pack == null) {
        Column(Modifier.fillMaxSize()) {
            BackBar("Bank", onBack)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This pack isn't installed", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    val total = remember(pack) { repo.questionCount(pack) }
    val subjects = remember(pack) { repo.subjects(pack) }
    val done = remember(pack) { progress.answeredCount(pack.folderName) }
    val correct = remember(pack) { progress.correctCount(pack.folderName) }
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones

    Column(Modifier.fillMaxSize()) {
        BackBar(pack.title, onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                HairlineCard {
                    Text("Progress", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween, Alignment.Bottom) {
                        Text("$done of $total", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                        Text(
                            if (done > 0) "${(correct * 100 / done)}% correct" else "Not started",
                            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                        )
                    }
                    ProgressHairline(if (total > 0) done.toFloat() / total else 0f, Modifier.padding(top = 10.dp), color = tones.teal)
                }
            }
            if (total > 0) {
                item {
                    SectionLabel("Start a session", Modifier.padding(top = 4.dp))
                    HairlineCard(onClick = { onStart(folder, ALL_SUBJECTS) }, modifier = Modifier.padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InitialsChip("ALL", Tone.Violet)
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text("All questions", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                                Text("$total across ${subjects.size.coerceAtLeast(1)} subject${if (subjects.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
                        }
                    }
                }
                itemsIndexed(subjects) { i, subject ->
                    HairlineCard(onClick = { onStart(folder, subject.id) }, modifier = Modifier.stagger(i + 1)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            InitialsChip(subject.name.take(2).uppercase(), Tone.Teal)
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text(subject.name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                                Text("${subject.count} questions", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
                        }
                    }
                }
            } else {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 52.dp, radius = 18.dp)
                        Text("No questions in this pack", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text("This pack's database doesn't contain any questions the app can read.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

const val ALL_SUBJECTS = -1
