package com.osler.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.data.Sample
import com.osler.app.ui.components.*

/** Shelf / Home. Hero resume card, stat tiles, shelf preview, focus areas. */
@Composable
fun ShelfScreen(onResume: () -> Unit, onImport: () -> Unit, onOpenBank: () -> Unit, empty: Boolean = false) {
    if (empty) { EmptyShelf(onImport); return }
    TopLevelScreen("Good evening", eyebrow = "Tue 8 Dec", top = { BrandBar(onImport) }) {
        item { ResumeHero(Modifier.stagger(0), onResume) }
        item {
            Row(Modifier.stagger(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("7", "Day streak", Modifier.weight(1f)); StatTile("46", "Done today", Modifier.weight(1f)); StatTile("74%", "Accuracy", Modifier.weight(1f))
            }
        }
        item { SectionHeader("Shelf", Modifier.padding(top = 12.dp), "See all", onOpenBank) }
        items2(Sample.resources.take(2)) { i, r -> NavRow(r.icon, r.tone, r.name, r.detail, onOpenBank, Modifier.stagger(i + 2)) }
        item { SectionHeader("Focus areas", Modifier.padding(top = 12.dp)) }
        item {
            val t = com.osler.app.ui.theme.LocalOsler.current.tones
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("Pharm", 55, t.amber), Triple("Neuro", 62, t.violet), Triple("Renal", 70, t.blue)).forEach { (n, p, c) ->
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Row(Modifier.height(44.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(c, androidx.compose.foundation.shape.CircleShape))
                            Text(n, style = MaterialTheme.typography.labelLarge); Text("$p%", style = MaterialTheme.typography.labelLarge, color = c)
                        }
                    }
                }
            }
        }
    }
}

private fun <T> androidx.compose.foundation.lazy.LazyListScope.items2(list: List<T>, row: @Composable (Int, T) -> Unit) =
    list.forEachIndexed { i, r -> item { row(i, r) } }

@Composable
private fun ResumeHero(modifier: Modifier, onResume: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = cs.primary, contentColor = cs.onPrimary) {
        Row(Modifier.padding(20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column {
                Text("CONTINUE · TUTOR", style = MaterialTheme.typography.labelSmall)
                Text("Cardiology", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge)
                Text("12 of 40 · 18 min left", Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium)
                ProgressHairline(.30f, Modifier.width(150.dp).padding(bottom = 14.dp), color = cs.onPrimary, track = cs.onPrimary.copy(alpha = .25f))
                PillButton("Resume", onResume, tonal = true, height = 44.dp)
            }
            TickRing(0.30f)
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
    IconChip(Icons.AutoMirrored.Rounded.LibraryBooks, com.osler.app.data.Tone.Teal, size = 64.dp, radius = 22.dp)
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
