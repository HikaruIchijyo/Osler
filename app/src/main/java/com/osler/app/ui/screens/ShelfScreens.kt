package com.osler.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.data.PackInfo
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.ProgressStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Shelf / Home. Continue card for the most recent pack, shelf preview of the rest. */
@Composable
fun ShelfScreen(onOpenPack: (String) -> Unit, onImport: () -> Unit, onOpenBank: () -> Unit) {
    val context = LocalContext.current
    val packs = remember { PackStore(context).installedPacks() }
    if (packs.isEmpty()) { EmptyShelf(onImport); return }

    val repo = remember { PackRepository(context) }
    val progress = remember { ProgressStore(context) }
    val rows = remember(packs) {
        packs.map { pack ->
            val total = repo.questionCount(pack)
            val done = progress.answeredCount(pack.folderName)
            PackRow(pack, total, done)
        }
    }
    val featured = rows.maxByOrNull { it.done } ?: rows.first()
    val greeting = remember { greeting() }
    val today = remember { SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date()) }

    TopLevelScreen(greeting, eyebrow = today, top = { BrandBar(onImport) }) {
        item { ContinueCard(featured, Modifier.stagger(0)) { onOpenPack(featured.pack.folderName) } }
        item { SectionHeader("Shelf", Modifier.padding(top = 12.dp), "See all", onOpenBank) }
        items2(rows) { i, p ->
            NavRow(
                Icons.Rounded.MonitorHeart, Tone.Teal, p.pack.title,
                shelfMeta(p), { onOpenPack(p.pack.folderName) }, Modifier.stagger(i + 2),
            )
        }
    }
}

private data class PackRow(val pack: PackInfo, val total: Int, val done: Int) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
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
private fun ContinueCard(row: PackRow, modifier: Modifier, onResume: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = cs.primary, contentColor = cs.onPrimary) {
        Row(Modifier.padding(20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(row.pack.type.ifBlank { "PACK" }.uppercase(), style = MaterialTheme.typography.labelSmall)
                Text(row.pack.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        row.total <= 0 -> "No questions in this pack yet"
                        row.done <= 0 -> "${row.total} questions ready"
                        row.done >= row.total -> "All ${row.total} questions answered"
                        else -> "${row.done} of ${row.total} answered"
                    },
                    Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium,
                )
                ProgressHairline(row.fraction, Modifier.width(150.dp).padding(bottom = 14.dp), color = cs.onPrimary, track = cs.onPrimary.copy(alpha = .25f))
                PillButton(if (row.done <= 0) "Start" else "Continue", onResume, tonal = true, height = 44.dp)
            }
            TickRing(row.fraction)
        }
    }
}

/** Lab-instrument dial: tick ring + progress arc. */
@Composable
private fun TickRing(progress: Float) {
    val fg = LocalContentColor.current
    Box(Modifier.size(96.dp), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val tick = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.6.dp.toPx())))
            drawCircle(fg.copy(.35f), radius = 44.dp.toPx(), style = tick)
            val arcSize = Size(68.dp.toPx(), 68.dp.toPx()); val tl = Offset(14.dp.toPx(), 14.dp.toPx())
            drawArc(fg.copy(.25f), 0f, 360f, false, tl, arcSize, style = Stroke(6.dp.toPx()))
            drawArc(fg, -90f, 360f * progress, false, tl, arcSize, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
        }
        Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun EmptyShelf(onImport: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    IconChip(Icons.AutoMirrored.Rounded.LibraryBooks, Tone.Teal, size = 64.dp, radius = 22.dp)
    Text("Your shelf is empty", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge)
    Text("Import a resource pack to add questions, notes and calculators.", Modifier.padding(top = 4.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    PillButton("Import a resource", onImport, Modifier.fillMaxWidth())
}

@Composable
private fun BrandBar(onImport: () -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        BrandMark(size = 32.dp)
        Text("Osler", style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp))
    }
    RoundIconButton(Icons.Rounded.FileDownload, "Import resource", onImport)
}
