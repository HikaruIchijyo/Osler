package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Style
import androidx.compose.ui.graphics.compositeOver
import com.osler.app.data.ProgressStore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Home: resume card, progress, study shortcuts and the packs you are furthest into. */
@Composable
fun ShelfScreen(
    onOpenPack: (CatalogRow) -> Unit,
    onImport: () -> Unit,
    onResume: (String) -> Unit,
    onReview: () -> Unit,
    onFlashcards: () -> Unit,
) {
    val context = LocalContext.current
    // The catalog is cached after the first scan, so returning home never re-measures every pack.
    val loaded by produceState<HomeData?>(null) {
        value = withContext(Dispatchers.IO) {
            val rows = PackCatalog.rows(context)
            val progress = ProgressStore(context)
            HomeData(
                rows = rows,
                last = progress.last(),
                toRedo = rows.filter { it.kind == PackKind.QBank }.sumOf { progress.incorrect(it.pack.folderName).size },
            )
        }
    }
    val data = loaded
    if (data == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding(), Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp)
        }
        return
    }
    val rows = data.rows
    if (rows.isEmpty()) { EmptyShelf(onImport); return }

    val banks = rows.filter { it.kind == PackKind.QBank }
    val resume = banks.firstOrNull { it.pack.folderName == data.last } ?: banks.maxByOrNull { it.done }
    val answered = banks.sumOf { it.done }
    val total = banks.sumOf { it.total }
    val correct = banks.sumOf { it.correct }
    val cards = rows.filter { it.kind == PackKind.Flashcards }.sumOf { it.total }
    val greeting = remember { greeting() }
    val today = remember { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date()) }
    val cs = MaterialTheme.colorScheme

    TopLevelScreen(greeting, subtitle = today, top = { BrandBar(onImport) }) {
        if (resume != null) item { ResumeCard(resume, Modifier.stagger(0)) { onResume(resume.pack.folderName) } }
        if (total > 0) item {
            HairlineCard(Modifier.stagger(1)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val fraction = answered.toFloat() / total
                    ProgressRing(fraction, size = 72.dp, stroke = 7.dp, color = cs.primary) {
                        Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                    }
                    Row(Modifier.weight(1f)) {
                        HomeStat("Answered", "%,d".format(answered), cs.onSurface, Modifier.weight(1f))
                        HomeStat("Correct", if (answered == 0) "–" else "${correct * 100 / answered}%", cs.primary, Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().stagger(2), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile(Icons.Rounded.Replay, "Review", if (data.toRedo == 0) "Nothing to redo" else "${data.toRedo} to redo", Modifier.weight(1f), onReview)
                HomeTile(Icons.Rounded.Style, "Flashcards", if (cards == 0) "No decks yet" else "%,d cards".format(cards), Modifier.weight(1f), onFlashcards)
            }
        }
        item { SectionHeader("Continue", Modifier.padding(top = 8.dp)) }
        items2(rows.sortedByDescending { it.done }.take(4)) { i, p ->
            ShelfCard(p, Modifier.stagger(i + 3)) { onOpenPack(p) }
        }
    }
}

private data class HomeData(val rows: List<CatalogRow>, val last: String?, val toRedo: Int)

@Composable
private fun HomeStat(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = color)
    }
}

@Composable
private fun HomeTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, meta: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Icon(icon, null, tint = cs.primary)
        Text(title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text(meta, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

/** Resume card in the MedOS style: tinted surface, bank name, one round play button. */
@Composable
private fun ResumeCard(row: CatalogRow, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick, modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = cs.primary.copy(alpha = .12f).compositeOver(cs.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Resume", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (row.total <= 0) "No questions yet" else "${row.done} of ${"%,d".format(row.total)} answered",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
            }
            FilledIconButton(onClick, colors = IconButtonDefaults.filledIconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary)) {
                Icon(Icons.Rounded.PlayArrow, "Resume")
            }
        }
    }
}

private fun kindName(kind: PackKind): String = when (kind) {
    PackKind.QBank -> "Question bank"
    PackKind.Flashcards -> "Flashcards"
    PackKind.Library -> "Library"
    PackKind.Other -> "Resource"
}

private fun kindIcon(kind: PackKind) = when (kind) {
    PackKind.Library -> Icons.Rounded.AutoStories
    PackKind.Flashcards -> Icons.Rounded.Style
    else -> Icons.AutoMirrored.Rounded.LibraryBooks
}

private fun fractionOf(row: CatalogRow): Float =
    if (row.total <= 0) 0f else (row.done.toFloat() / row.total).coerceIn(0f, 1f)

private fun shelfMeta(row: CatalogRow): String {
    val name = kindName(row.kind)
    return when {
        row.kind == PackKind.Library -> name
        row.kind == PackKind.Flashcards -> "$name · ${"%,d".format(row.total)} cards"
        row.total <= 0 -> name
        row.done <= 0 -> "$name · ${"%,d".format(row.total)} questions"
        else -> "$name · ${row.done} of ${"%,d".format(row.total)} answered"
    }
}

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        hour < 21 -> "Good evening"
        else -> "Good night"
    }
}

private fun <T> androidx.compose.foundation.lazy.LazyListScope.items2(list: List<T>, row: @Composable (Int, T) -> Unit) =
    list.forEachIndexed { i, r -> item { row(i, r) } }

@Composable
private fun MiniStat(label: String, value: String, tone: Tone, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val fg = com.osler.app.ui.theme.LocalOsler.current.tones.of(tone)
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerLow, border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Box(Modifier.size(8.dp).background(fg, RoundedCornerShape(4.dp)))
            Text(value, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun ContinueCard(row: CatalogRow, modifier: Modifier, onResume: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // Same treatment as the QBank totals card: a soft primary wash over the surface, hairline border.
    val brush = Brush.linearGradient(listOf(cs.primary.copy(alpha = .16f), cs.primary.copy(alpha = .03f)))
    val shape = RoundedCornerShape(22.dp)
    val fraction = fractionOf(row)
    Surface(
        modifier.fillMaxWidth(),
        shape = shape,
        color = cs.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Box(Modifier.background(brush).padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (row.kind == PackKind.Library) "CONTINUE READING" else "CONTINUE STUDYING",
                        style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                    )
                    Text(row.pack.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            row.kind == PackKind.Library -> "Reference articles and notes"
                            row.kind == PackKind.Flashcards -> "${"%,d".format(row.total)} cards ready"
                            row.total <= 0 -> "No questions in this pack yet"
                            row.done <= 0 -> "${"%,d".format(row.total)} questions ready"
                            row.done >= row.total -> "All ${"%,d".format(row.total)} questions answered"
                            else -> "${row.done} of ${"%,d".format(row.total)} answered"
                        },
                        Modifier.padding(top = 2.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    )
                    val haptic = rememberHaptic()
                    Surface(
                        { haptic(Tick.Success); onResume() },
                        Modifier.height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.primary,
                        contentColor = cs.onPrimary,
                    ) {
                        Box(Modifier.padding(horizontal = 22.dp), Alignment.Center) {
                            Text(
                                when {
                                    row.kind == PackKind.Library -> "Open"
                                    row.kind == PackKind.Flashcards -> "Review"
                                    row.done <= 0 -> "Start"
                                    else -> "Continue"
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                ProgressRing(fraction, size = 88.dp, stroke = 7.dp, color = cs.primary, track = cs.primary.copy(alpha = .14f)) {
                    Text(if (row.kind == PackKind.Library) "LIB" else "${(fraction * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ShelfCard(row: CatalogRow, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InitialsChip(row.pack.title.take(2).uppercase(), Tone.Teal)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(shelfMeta(row), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(34.dp).background(cs.primaryContainer, RoundedCornerShape(12.dp)), Alignment.Center) {
                Icon(kindIcon(row.kind), null, Modifier.size(18.dp), tint = cs.onPrimaryContainer)
            }
        }
        if (row.total > 0 && row.kind != PackKind.Library) {
            ProgressHairline(fractionOf(row), Modifier.padding(top = 14.dp), height = 5.dp)
        }
    }
}

@Composable
private fun EmptyShelf(onImport: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    IconChip(Icons.AutoMirrored.Rounded.LibraryBooks, Tone.Teal, size = 68.dp, radius = 24.dp)
    Text("Your shelf is empty", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge)
    Text("Import a resource pack to add questions, flashcards, notes and calculators.", Modifier.padding(top = 4.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    PillButton("Import a resource", onImport, Modifier.fillMaxWidth())
}

@Composable
private fun BrandBar(onImport: () -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        BrandMark(size = 34.dp)
        Column {
            Text("Osler", style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold))
            Text("Clinical study companion", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    RoundIconButton(Icons.Rounded.FileDownload, "Import resource", onImport)
}
