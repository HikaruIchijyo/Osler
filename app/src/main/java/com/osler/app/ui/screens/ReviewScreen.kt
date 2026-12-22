package com.osler.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import com.osler.app.ui.theme.LocalOsler
import androidx.compose.foundation.lazy.LazyColumn
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.ProgressStore
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.ExplanationStyle
import com.osler.app.ui.theme.explanationStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class ReviewData(
    val incorrect: List<Pair<CatalogRow, List<Int>>>,
    val bookmarks: List<Pair<CatalogRow, String>>,
    val highlights: List<Triple<CatalogRow, String, String>>,
    val notes: List<Triple<CatalogRow, String, String>>,
)

/** "q:123" -> question 123, "doc:45" -> article 45. */
fun itemLabel(key: String): String = when {
    key.startsWith("q:") -> "Question ${key.removePrefix("q:")}"
    key.startsWith("doc:") -> "Article ${key.removePrefix("doc:")}"
    else -> key
}

/**
 * Review hub (secondary screen, no dock): incorrect MCQs to reattempt, saved items, highlights and
 * notes across every installed pack. Each bank also shows its own review card on its screen.
 */
@Composable
fun ReviewScreen(
    initialTab: Int,
    onBack: () -> Unit,
    onReattempt: (folder: String, questionIds: List<Int>, title: String) -> Unit,
    onOpenDoc: (folder: String, docId: Int) -> Unit,
    onNotebook: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Review", "Review screen opened", "tab=$initialTab") }
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    val data by produceState<ReviewData?>(null) {
        value = withContext(Dispatchers.IO) {
            val rows = PackCatalog.rows(context)
            val progress = ProgressStore(context)
            val study = StudyStore(context)
            ReviewData(
                incorrect = rows.filter { it.kind == PackKind.QBank }
                    .map { it to progress.activeIncorrect(it.pack.folderName).sorted() }.filter { it.second.isNotEmpty() },
                bookmarks = rows.flatMap { r -> study.bookmarks(r.pack.folderName).map { r to it } },
                highlights = rows.flatMap { r -> study.allHighlights(r.pack.folderName).map { Triple(r, it.first, it.second.text) } },
                notes = rows.flatMap { r -> study.notes(r.pack.folderName).map { Triple(r, it.first, it.second) } },
            )
        }
    }
    val d = data

    fun open(row: CatalogRow, key: String, title: String) {
        when {
            key.startsWith("q:") -> key.removePrefix("q:").toIntOrNull()?.let { onReattempt(row.pack.folderName, listOf(it), title) }
            key.startsWith("doc:") -> key.removePrefix("doc:").toIntOrNull()?.let { onOpenDoc(row.pack.folderName, it) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Review", onBack)
        if (d == null) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary) }
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                val labels = listOf("Wrong ${d.incorrect.sumOf { it.second.size }}", "Saved ${d.bookmarks.size}", "Marks ${d.highlights.size}", "Notes ${d.notes.size}")
                if (LocalOsler.current.oslerUi) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        labels.forEachIndexed { i, l -> FilterPill(l, tab == i) { tab = i } }
                    }
                } else Segmented(labels, tab) { tab = it }
            }
            when (tab) {
                0 -> if (d.incorrect.isEmpty()) item { ReviewEmpty(Icons.Rounded.Replay, "Nothing to redo", "Questions you get wrong collect here so you can reattempt them.") }
                else d.incorrect.forEach { (row, ids) ->
                    item(key = "inc-${row.pack.folderName}") {
                        HairlineCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${ids.size} incorrect", style = MaterialTheme.typography.bodySmall, color = com.osler.app.ui.theme.LocalOsler.current.tones.rose)
                                }
                                Button({ onReattempt(row.pack.folderName, ids, "Reattempt · ${row.pack.title}") }, shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) { Text("Reattempt") }
                            }
                        }
                    }
                }
                1 -> if (d.bookmarks.isEmpty()) item { ReviewEmpty(Icons.Rounded.Bookmark, "No bookmarks yet", "Tap the bookmark on a question or article to keep it here.") }
                else d.bookmarks.forEach { (row, key) ->
                    item(key = "bm-${row.pack.folderName}-$key") { ReviewRow(row.pack.title, itemLabel(key), null, false) { open(row, key, "Saved question") } }
                }
                2 -> if (d.highlights.isEmpty()) item { ReviewEmpty(Icons.Rounded.EditNote, "No highlights yet", "Use Highlight on a question, then tap a sentence to mark it.") }
                else d.highlights.forEach { (row, key, text) ->
                    item(key = "hl-${row.pack.folderName}-$key-${text.hashCode()}") { ReviewRow(row.pack.title, itemLabel(key), text, true) { open(row, key, "Highlighted question") } }
                }
                else -> item {
                    HairlineCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.Rounded.EditNote, Tone.Violet, size = 42.dp, radius = 14.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(
                                    if (d.notes.isEmpty()) "Nothing written yet" else "${d.notes.size} note${if (d.notes.size == 1) "" else "s"} in the Notebook",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = cs.onSurface,
                                )
                                Text(
                                    "Every note, grouped by pack and topic, searchable and editable in one place.",
                                    Modifier.padding(top = 2.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        Button(
                            onNotebook,
                            Modifier.padding(top = 14.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        ) { Text("Open Notebook") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewRow(pack: String, label: String, text: String?, mark: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            Text(pack, Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!text.isNullOrBlank()) {
            if (mark) {
                // Highlights read in the accent tint, the same colour used on the question screen.
                Text(
                    buildAnnotatedString { withStyle(SpanStyle(background = cs.primary.copy(alpha = .28f))) { append(text) } },
                    Modifier.padding(top = 8.dp), style = explanationStyle(), color = cs.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
            } else Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReviewEmpty(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(icon, Tone.Teal, size = 56.dp, radius = 20.dp)
        Text(title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text(body, Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
