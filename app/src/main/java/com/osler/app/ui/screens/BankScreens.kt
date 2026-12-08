package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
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
        TopLevelScreen("Question bank") { item { NoBanks() } }
        return
    }
    val total = rows.sumOf { it.total }
    val done = rows.sumOf { it.done }
    TopLevelScreen("Question bank", subtitle = "${rows.size} packs · $total questions") {
        item { BankSummary(rows.size, total, done) }
        item { SectionHeader("Packs", Modifier.padding(top = 8.dp)) }
        itemsIndexed(rows) { i, row -> BankRow(row, { onOpen(row.pack.folderName) }, Modifier.stagger(i)) }
    }
}

private data class PackBankRow(val pack: PackInfo, val total: Int, val done: Int) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    val percent: Int get() = (fraction * 100).toInt()
}

@Composable
private fun BankSummary(packs: Int, total: Int, done: Int) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val fraction = if (total > 0) done.toFloat() / total else 0f
    HairlineCard(padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(fraction, size = 78.dp, stroke = 7.dp, color = cs.primary) {
                Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            }
            Column(Modifier.weight(1f).padding(start = 18.dp)) {
                Text("Overall progress", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text("$done of $total answered", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                Text(
                    "$packs pack${if (packs == 1) "" else "s"} on your shelf",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
            Box(Modifier.size(10.dp).background(if (done > 0) tones.green else cs.outlineVariant, RoundedCornerShape(5.dp)))
        }
    }
}

@Composable
private fun NoBanks() {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 56.dp, radius = 20.dp)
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
                Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1)
                Text(
                    when {
                        row.total <= 0 -> "No questions yet"
                        row.done <= 0 -> "You haven't started · ${row.total} questions"
                        else -> "${row.done} of ${row.total} answered"
                    },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
            if (row.total > 0) {
                Text("${row.percent}%", style = MaterialTheme.typography.labelLarge, color = cs.primary)
            } else {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
            }
        }
        if (row.total > 0) {
            ProgressHairline(row.fraction, Modifier.padding(top = 14.dp), height = 5.dp)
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
                HairlineCard(padding = 18.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing(if (total > 0) done.toFloat() / total else 0f, size = 74.dp, stroke = 7.dp, color = tones.teal) {
                            Text("${if (total > 0) done * 100 / total else 0}%", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                        }
                        Column(Modifier.weight(1f).padding(start = 18.dp)) {
                            Text("Your progress", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text("$done of $total", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                            Text(
                                if (done > 0) "${correct * 100 / done}% correct so far" else "Not started yet",
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (total > 0) {
                item {
                    SectionLabel("Start a session", Modifier.padding(top = 4.dp))
                    StartAllCard(total, subjects.size) { onStart(folder, ALL_SUBJECTS) }
                }
                item { SectionHeader("Subjects", Modifier.padding(top = 4.dp)) }
                itemsIndexed(subjects) { i, subject ->
                    SubjectRow(subject.name, subject.count, Modifier.stagger(i)) { onStart(folder, subject.id) }
                }
            } else {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 56.dp, radius = 20.dp)
                        Text("No questions in this pack", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text("This pack's database doesn't contain any questions the app can read.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun StartAllCard(total: Int, subjects: Int, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = rememberHaptic()
    Surface(
        { haptic(Tick.Success); onClick() },
        Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(22.dp), color = cs.primaryContainer, contentColor = cs.onPrimaryContainer,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = .25f)),
    ) {
        Row(Modifier.padding(18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(cs.primary, RoundedCornerShape(16.dp)), Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, tint = cs.onPrimary, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("All questions", style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer)
                Text(
                    "$total across ${subjects.coerceAtLeast(1)} subject${if (subjects == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = .74f),
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onPrimaryContainer.copy(alpha = .7f))
        }
    }
}

@Composable
private fun SubjectRow(name: String, count: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InitialsChip(name.take(2).uppercase(), Tone.Violet)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1)
                Text("$count questions", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Box(Modifier.size(32.dp).background(cs.surfaceContainerHighest, RoundedCornerShape(12.dp)), Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            }
        }
    }
}

const val ALL_SUBJECTS = -1
