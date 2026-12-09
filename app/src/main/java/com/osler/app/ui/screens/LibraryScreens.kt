package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.LibraryDoc
import com.osler.app.data.LibraryEntry
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackRepository
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class Crumb(val id: Int, val name: String)

/** A library pack: drill through its table of contents, or search every article. */
@Composable
fun LibraryScreen(folder: String, onBack: () -> Unit, onOpenDoc: (Int) -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val row by produceState<CatalogRow?>(null, folder) {
        value = withContext(Dispatchers.IO) { PackCatalog.row(context, folder) }
    }
    var crumbs by remember(folder) { mutableStateOf(listOf(Crumb(0, "Contents"))) }
    val here = crumbs.last()
    var query by rememberSaveable(folder) { mutableStateOf("") }
    val entries by produceState<List<LibraryEntry>>(emptyList(), folder, here.id, row) {
        val pack = row?.pack
        value = if (pack == null) emptyList() else withContext(Dispatchers.IO) {
            PackRepository(context).libraryEntries(pack, here.id)
        }
    }
    val results by produceState<List<LibraryDoc>>(emptyList(), folder, query) {
        val pack = row?.pack
        val q = query.trim()
        value = if (pack == null || q.length < 2) emptyList() else withContext(Dispatchers.IO) {
            PackRepository(context).searchLibrary(pack, q)
        }
    }
    val searching = query.trim().length >= 2
    val study = remember { StudyStore(context) }
    var lastDoc by remember(folder) { mutableStateOf<Int?>(null) }
    var lastTitle by remember(folder) { mutableStateOf("") }
    LaunchedEffect(folder, row) {
        if (row != null) withContext(Dispatchers.IO) {
            lastDoc = study.lastDoc(folder)
            lastTitle = study.lastDocTitle(folder)
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(
            if (crumbs.size > 1) here.name else (row?.pack?.title ?: "Library"),
            onBack = { if (crumbs.size > 1) crumbs = crumbs.dropLast(1) else onBack() },
        )
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { LibrarySearch(query) { query = it } }
            val resume = lastDoc
            if (!searching && resume != null && resume > 0) {
                item {
                    HairlineCard(onClick = { onOpenDoc(resume) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 44.dp, radius = 15.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text("Continue reading", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                                Text(
                                    lastTitle.ifBlank { "Last article" },
                                    Modifier.padding(top = 2.dp),
                                    style = MaterialTheme.typography.titleSmall, color = cs.onSurface,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
                        }
                    }
                }
            }
            if (row == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
                    }
                }
            } else if (searching) {
                if (results.isEmpty()) {
                    item { LibraryEmpty("No article matches \"${query.trim()}\".") }
                } else {
                    item { SectionLabel("${results.size} result${if (results.size == 1) "" else "s"}") }
                    itemsIndexed(results) { i, doc ->
                        LibraryResultRow(doc, Modifier.stagger(i)) { onOpenDoc(doc.id) }
                    }
                }
            } else if (entries.isEmpty()) {
                item { LibraryEmpty("This library has no entries the app can read.") }
            } else {
                if (crumbs.size > 1) {
                    item {
                        HairlineCard(padding = 12.dp) {
                            Text(
                                "In ${here.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
                itemsIndexed(entries) { i, entry ->
                    if (entry.docId == null) {
                        CategoryRow(entry.name, Modifier.stagger(i)) {
                            crumbs = crumbs + Crumb(entry.id, entry.name)
                        }
                    } else {
                        ArticleRow(entry.name, Modifier.stagger(i)) { onOpenDoc(entry.docId) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySearch(query: String, onQuery: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        placeholder = { Text("Search this library", style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Rounded.Close, "Clear search", tint = cs.onSurfaceVariant) }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outlineVariant,
            focusedContainerColor = cs.surfaceContainerLow,
            unfocusedContainerColor = cs.surfaceContainerLow,
        ),
    )
}

@Composable
private fun ArticleRow(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
            Text(
                title,
                Modifier.weight(1f).padding(horizontal = 12.dp),
                style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun CategoryRow(name: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = .7f)),
    ) {
        Row(Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            InitialsChip(name.take(2).uppercase(), Tone.Violet)
            Text(
                name,
                Modifier.weight(1f).padding(horizontal = 12.dp),
                style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun LibraryResultRow(doc: LibraryDoc, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick, padding = 14.dp) {
        Text(doc.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val snippet = doc.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        if (snippet.isNotBlank() && snippet != doc.title) {
            Text(
                snippet.take(140),
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LibraryEmpty(message: String) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(Modifier.fillMaxWidth().padding(top = 24.dp), padding = 20.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Violet, size = 52.dp, radius = 18.dp)
            Text(message, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** One article, with a bookmark and a private note. */
@Composable
fun ReaderScreen(folder: String, docId: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val doc by produceState<LibraryDoc?>(null, folder, docId) {
        value = withContext(Dispatchers.IO) {
            val pack = PackCatalog.row(context, folder)?.pack ?: return@withContext null
            PackRepository(context).libraryDoc(pack, docId)
        }
    }
    val study = remember { StudyStore(context) }
    val key = "doc:$docId"
    var bookmarked by remember(folder, docId) { mutableStateOf(study.isBookmarked(folder, key)) }
    var note by remember(folder, docId) { mutableStateOf(study.note(folder, key)) }
    var editing by remember(folder, docId) { mutableStateOf(false) }
    var marks by remember(folder, docId) { mutableStateOf(study.highlights(folder, key)) }
    var marking by remember(folder, docId) { mutableStateOf(false) }

    LaunchedEffect(doc?.id) {
        doc?.let { d ->
            withContext(Dispatchers.IO) { study.setLastDoc(folder, d.id, d.title) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(
            doc?.title?.takeIf { it.isNotBlank() } ?: "Article",
            onBack,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(
                    Icons.Rounded.Highlight,
                    if (marking) "Stop highlighting" else "Highlight sentences",
                    onClick = { marking = !marking },
                )
                Spacer(Modifier.width(8.dp))
                RoundIconButton(
                    if (bookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    if (bookmarked) "Remove bookmark" else "Bookmark",
                    onClick = { bookmarked = !bookmarked; study.setBookmarked(folder, key, bookmarked) },
                )
            }
        }
        if (doc == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        val d = doc!!
        val sections = remember(d.id, d.body) { parseReaderSections(d.body) }
        val expanded = remember(d.id) { mutableStateMapOf<Int, Boolean>() }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HairlineCard {
                    Text(d.title, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                    if (sections.isNotEmpty()) {
                        Text(
                            "${sections.size} section${if (sections.size == 1) "" else "s"}",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
            if (d.body.isBlank()) {
                item {
                    HairlineCard {
                        Text("This article has no text the app can read.", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    }
                }
            } else {
                itemsIndexed(sections, key = { i, sec -> "${d.id}-$i-${sec.heading}" }) { i, sec ->
                    val isExpanded = expanded[i] ?: (i == 0 || sec.heading.isBlank())
                    HairlineCard(onClick = { expanded[i] = !isExpanded }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    sec.heading.ifBlank { "Information" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = cs.primary,
                                )
                                if (!isExpanded && sec.body.isNotBlank()) {
                                    Text(
                                        sec.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(90),
                                        Modifier.padding(top = 4.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Icon(
                                if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse" else "Expand",
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (isExpanded && sec.body.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                            Spacer(Modifier.height(8.dp))
                            HighlightableBody(
                                sec.body, marks, marking,
                                onToggle = { sentence ->
                                    study.toggleHighlight(folder, key, sentence)
                                    marks = study.highlights(folder, key)
                                },
                            )
                        }
                    }
                }
            }
            item {
                if (editing) {
                    HairlineCard(Modifier.padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EditNote, null, Modifier.size(18.dp), tint = cs.primary)
                            Text("Your note", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                        }
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it; study.setNote(folder, key, it) },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            minLines = 4,
                            placeholder = { Text("Write what matters to you…", style = MaterialTheme.typography.bodyMedium) },
                            shape = RoundedCornerShape(14.dp),
                        )
                        Text(
                            "Saved automatically on this device.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    HairlineCard(Modifier.padding(top = 8.dp), onClick = { editing = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EditNote, null, Modifier.size(18.dp), tint = cs.primary)
                            Text(
                                if (note.isBlank()) "Add a note" else "Your note",
                                Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.labelLarge, color = cs.onSurface,
                            )
                        }
                        Text(
                            note.ifBlank { "Keep a personal note on this article." },
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (note.isBlank()) cs.onSurfaceVariant else cs.onSurface,
                            maxLines = if (note.isBlank()) 1 else 8,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Article text with saved sentence highlights. While highlighting is on, a tap marks or unmarks
 * the tapped sentence; marks persist on this device through [StudyStore].
 */
@Composable
private fun HighlightableBody(text: String, marked: Set<String>, editing: Boolean, onToggle: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val parts = remember(text) { Regex("[^.!?]+[.!?]*\\s*").findAll(text).map { it.range to it.value.trim() }.toList() }
    val tint = cs.primary.copy(alpha = .28f)
    val styled = remember(text, marked, tint) {
        buildAnnotatedString {
            append(text)
            parts.forEach { (range, sentence) ->
                if (sentence in marked) addStyle(SpanStyle(background = tint), range.first, range.last + 1)
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        styled,
        style = readerBody(),
        color = cs.onSurface,
        onTextLayout = { layout = it },
        modifier = Modifier.pointerInput(editing, parts) {
            if (editing) detectTapGestures { pos ->
                val off = layout?.getOffsetForPosition(pos) ?: return@detectTapGestures
                parts.firstOrNull { off in it.first }?.let { onToggle(it.second) }
            }
        },
    )
    if (editing) {
        Text(
            "Tap a sentence to highlight it.",
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.labelSmall,
            color = cs.primary,
        )
    }
}

private data class ReaderSection(val heading: String, val body: String)

private fun parseReaderSections(text: String): List<ReaderSection> {
    val blocks = text.replace("\r\n", "\n").split(Regex("\n{2,}")).map { it.trim() }.filter { it.isNotBlank() }
    if (blocks.isEmpty()) return emptyList()
    val out = mutableListOf<ReaderSection>()
    for (block in blocks) {
        val lines = block.lines()
        if (lines.size >= 2) {
            val first = lines.first().trim()
            val rest = lines.drop(1).joinToString("\n").trim()
            val looksHeading = first.length in 2..80 && !first.endsWith(".") && rest.isNotBlank() && !first.contains("  ")
            if (looksHeading) {
                out += ReaderSection(first.removeSuffix(":"), rest)
                continue
            }
        }
        // No heading detected.
        if (out.isEmpty()) out += ReaderSection("Overview", block) else {
            val last = out.last()
            if (last.heading == "Overview" || out.size == 1) {
                out[out.lastIndex] = ReaderSection(last.heading.ifBlank { "Overview" }, (last.body + "\n\n" + block).trim())
            } else {
                out += ReaderSection("Details", block)
            }
        }
    }
    if (out.isEmpty()) return listOf(ReaderSection("Overview", text.trim()))
    return out
}
