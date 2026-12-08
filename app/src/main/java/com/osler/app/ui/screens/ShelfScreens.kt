package com.osler.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.data.PackInfo
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.ProgressStore
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shelf / Home. Continue card for the most recent pack, shelf preview of the rest. */
@Composable
fun ShelfScreen(onOpenPack: (String) -> Unit, onImport: () -> Unit, onOpenBank: () -> Unit) {
    val context = LocalContext.current
    // Scan and measure packs off the main thread; nothing here ships with the app.
    val loaded by produceState<List<PackRow>?>(null) {
        value = withContext(Dispatchers.IO) {
            val repo = PackRepository(context)
            val progress = ProgressStore(context)
            PackStore(context).installedPacks().map { pack ->
                PackRow(pack, repo.questionCount(pack), progress.answeredCount(pack.folderName))
            }
        }
    }
    val rows = loaded
    if (rows == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding(), Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp)
        }
        return
    }
    if (rows.isEmpty()) { EmptyShelf(onImport); return }

    val featured = rows.maxByOrNull { it.done } ?: rows.first()
    val totalQuestions = rows.sumOf { it.total }
    val totalDone = rows.sumOf { it.done }
    val greeting = remember { greeting() }
    val today = remember { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date()) }

    TopLevelScreen(greeting, subtitle = today, top = { BrandBar(onImport) }) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiniStat("Packs", "${rows.size}", Tone.Teal, Modifier.weight(1f))
                MiniStat("Questions", "$totalQuestions", Tone.Violet, Modifier.weight(1f))
                MiniStat("Answered", "$totalDone", Tone.Green, Modifier.weight(1f))
            }
        }
        item { ContinueCard(featured, Modifier.stagger(0)) { onOpenPack(featured.pack.folderName) } }
        item { SectionHeader("Your shelf", Modifier.padding(top = 12.dp), "See all", onOpenBank) }
        items2(rows) { i, p ->
            ShelfCard(p, Modifier.stagger(i + 2)) { onOpenPack(p.pack.folderName) }
        }
    }
}

private data class PackRow(val pack: PackInfo, val total: Int, val done: Int) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    val percent: Int get() = (fraction * 100).toInt()
}

private fun shelfMeta(row: PackRow): String {
    val name = row.pack.type.ifBlank { "Pack" }.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    return when {
        row.total <= 0 -> name
        row.done <= 0 -> "$name · ${row.total} questions"
        else -> "$name · ${row.done} of ${row.total} answered"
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
private fun ContinueCard(row: PackRow, modifier: Modifier, onResume: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val brush = Brush.linearGradient(listOf(cs.primary, cs.primary.copy(alpha = .78f)))
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier.fillMaxWidth().clip(shape).background(brush).drawBehind {
            drawCircle(Color.White.copy(alpha = .07f), radius = size.minDimension * .78f, center = Offset(size.width * .96f, -size.height * .12f))
            drawCircle(Color.White.copy(alpha = .05f), radius = size.minDimension * .5f, center = Offset(size.width * .78f, size.height * 1.05f))
        }.padding(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("CONTINUE STUDYING", style = MaterialTheme.typography.labelSmall, color = cs.onPrimary.copy(alpha = .78f))
                Text(row.pack.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge, color = cs.onPrimary, maxLines = 2)
                Text(
                    when {
                        row.total <= 0 -> "No questions in this pack yet"
                        row.done <= 0 -> "${row.total} questions ready"
                        row.done >= row.total -> "All ${row.total} questions answered"
                        else -> "${row.done} of ${row.total} answered"
                    },
                    Modifier.padding(top = 2.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onPrimary.copy(alpha = .82f),
                )
                val haptic = rememberHaptic()
                Surface(
                    { haptic(Tick.Success); onResume() },
                    Modifier.height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = cs.onPrimary,
                    contentColor = cs.primary,
                ) {
                    Box(Modifier.padding(horizontal = 22.dp), Alignment.Center) {
                        Text(if (row.done <= 0) "Start" else "Continue", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            ProgressRing(row.fraction, size = 92.dp, stroke = 8.dp, color = cs.onPrimary, track = cs.onPrimary.copy(alpha = .22f)) {
                Text("${row.percent}%", style = MaterialTheme.typography.titleMedium, color = cs.onPrimary)
            }
        }
    }
}

@Composable
private fun ShelfCard(row: PackRow, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            InitialsChip(row.pack.title.take(2).uppercase(), Tone.Teal)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1)
                Text(shelfMeta(row), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
            }
            Box(Modifier.size(34.dp).background(cs.primaryContainer, RoundedCornerShape(12.dp)), Alignment.Center) {
                Icon(Icons.Rounded.MonitorHeart, null, Modifier.size(18.dp), tint = cs.onPrimaryContainer)
            }
        }
        if (row.total > 0) {
            ProgressHairline(row.fraction, Modifier.padding(top = 14.dp), height = 5.dp)
        }
    }
}

@Composable
private fun EmptyShelf(onImport: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    IconChip(Icons.AutoMirrored.Rounded.LibraryBooks, Tone.Teal, size = 68.dp, radius = 24.dp)
    Text("Your shelf is empty", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge)
    Text("Import a resource pack to add questions, notes and calculators.", Modifier.padding(top = 4.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyMedium,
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
