package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
                        Text(
                            "In ${here.name}",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                        )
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
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Violet, size = 52.dp, radius = 18.dp)
        Text(message, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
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

    Column(Modifier.fillMaxSize()) {
        BackBar(
            doc?.title?.takeIf { it.isNotBlank() } ?: "Article",
            onBack,
        ) {
            RoundIconButton(
                if (bookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                if (bookmarked) "Remove bookmark" else "Bookmark",
                onClick = { bookmarked = !bookmarked; study.setBookmarked(folder, key, bookmarked) },
            )
        }
        if (doc == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        val d = doc!!
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(d.title, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
            }
            if (d.body.isBlank()) {
                item {
                    Text("This article has no text the app can read.", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                }
            } else {
                val sections = parseReaderSections(d.body)
                itemsIndexed(sections) { _, sec ->
                    if (sec.heading.isNotBlank()) {
                        HairlineCard {
                            Text(sec.heading, style = MaterialTheme.typography.titleSmall, color = cs.primary)
                            if (sec.body.isNotBlank()) {
                                Text(
                                    sec.body,
                                    Modifier.padding(top = 8.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurface,
                                )
                            }
                        }
                    } else if (sec.body.isNotBlank()) {
                        Text(
                            sec.body,
                            style = MaterialTheme.typography.bodyLarge,
                            color = cs.onSurface,
                        )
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
            val looksHeading = first.length in 2..70 && !first.endsWith(".") && !first.endsWith(":") && rest.isNotBlank()
            if (looksHeading) {
                out += ReaderSection(first, rest)
                continue
            }
        }
        // Merge plain paragraphs into the last section when there's no heading.
        if (out.isNotEmpty() && out.last().heading.isBlank()) {
            val last = out.removeAt(out.lastIndex)
            out += ReaderSection("", (last.body + "\n\n" + block).trim())
        } else if (out.isNotEmpty() && out.last().body.isBlank()) {
            val last = out.removeAt(out.lastIndex)
            out += ReaderSection(last.heading, block)
        } else {
            out += ReaderSection("", block)
        }
    }
    // Avoid over-splitting: if we produced too many tiny "heading" sections from normal text, fall back.
    val headingCount = out.count { it.heading.isNotBlank() }
    if (headingCount == 0) return listOf(ReaderSection("", text.trim()))
    return out
}
