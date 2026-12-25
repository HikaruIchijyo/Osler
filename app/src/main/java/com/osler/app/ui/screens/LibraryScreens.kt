package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.util.Log
import com.osler.app.data.AppLog
import com.osler.app.data.CatalogRow
import com.osler.app.data.LibraryDoc
import com.osler.app.data.LibraryEntry
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.data.composeNote
import com.osler.app.data.noteEditorText
import com.osler.app.data.noteImages
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import com.osler.app.ui.theme.fade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class Crumb(val id: Int, val name: String)

/** A library pack: drill through its table of contents, or search every article. */
@Composable
fun LibraryScreen(
    folder: String,
    onBack: () -> Unit,
    onOpenDoc: (Int) -> Unit,
    onOpenAiChat: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var row by remember(folder) { mutableStateOf<CatalogRow?>(null) }
    LaunchedEffect(folder) {
        row = withContext(Dispatchers.IO) {
            val pack = PackStore(context).find(folder) ?: return@withContext null
            CatalogRow(pack, PackCatalog.kindOf(pack, PackRepository(context)), 0, emptyList(), emptyList(), 0, 0)
        }
    }
    var crumbs by remember(folder) { mutableStateOf(listOf(Crumb(0, "Contents"))) }
    val here = crumbs.last()
    var query by rememberSaveable(folder) { mutableStateOf("") }
    var entries by remember(folder, here.id, row) { mutableStateOf<List<LibraryEntry>?>(null) }
    LaunchedEffect(folder, here.id, row) {
        val pack = row?.pack
        entries = if (pack == null) emptyList() else withContext(Dispatchers.IO) {
            PackRepository(context).libraryEntries(pack, here.id)
        }
    }
    var results by remember(folder, query) { mutableStateOf<List<LibraryDoc>?>(null) }
    LaunchedEffect(folder, query) {
        val pack = row?.pack
        val q = query.trim()
        results = if (pack == null || q.length < 2) null else withContext(Dispatchers.IO) {
            PackRepository(context).searchLibrary(pack, q)
        }
    }
    val searching = query.trim().length >= 2
    val study = remember { StudyStore(context) }
    var aiRequest by remember(folder) { mutableStateOf<AiExplainRequest?>(null) }
    var lastDoc by remember(folder) { mutableStateOf<Int?>(null) }
    var lastTitle by remember(folder) { mutableStateOf("") }
    LaunchedEffect(folder, row) {
        if (row != null) withContext(Dispatchers.IO) {
            lastDoc = study.lastDoc(folder)
            lastTitle = study.lastDocTitle(folder)
        }
    }
    // Warm the reader cache for "Continue reading" so opening it feels instant.
    LaunchedEffect(folder, lastDoc) {
        val id = lastDoc?.takeIf { it > 0 } ?: return@LaunchedEffect
        val key = "$folder#$id"
        if (ReaderCache.get(key) != null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val pack = PackStore(context).find(folder) ?: return@withContext
                val doc = PackRepository(context).libraryDoc(pack, id)
                val sections = parseReaderSections(doc.body)
                ReaderCache.put(key, ReaderState.Ready(doc, sections))
            } catch (_: Throwable) {
                // Prefetch is best-effort; the reader will show its own error state if needed.
            }
        }
    }

    // Row models are built once per load, not on every recomposition inside LazyColumn's
    // non-composable item scope (where remember() is not allowed either).
    val loaded = entries
    val display = remember(loaded) { if (loaded == null) emptyList() else libraryRows(loaded) }

    Column(Modifier.fillMaxSize()) {
        BackBar(
            if (crumbs.size > 1) here.name else (row?.pack?.title ?: "Library"),
            onBack = { if (crumbs.size > 1) crumbs = crumbs.dropLast(1) else onBack() },
        ) {
            if (crumbs.size == 1) {
                RoundIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    desc = "Ask AI about this module",
                    tint = cs.primary,
                    onClick = {
                        val title = row?.pack?.title?.ifBlank { "This module" } ?: "This module"
                        aiRequest = AiExplainRequest(
                            contextKey = "module:$folder",
                            contextType = "module",
                            title = title,
                            prompt = "Help me study this module: $title. Give a high-yield overview, key topics to focus on, and how to approach it.",
                            folder = folder,
                            moduleTitle = title,
                            contextJson = org.json.JSONObject().apply {
                                put("folder", folder)
                                put("title", title)
                                put("kind", "library")
                            }.toString(),
                        )
                    },
                )
            }
        }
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
            val loadedEntries = loaded
            if (row == null || (!searching && loadedEntries == null)) {
                // A 3 GB UpToDate pack takes a few seconds to read its table of contents; show that
                // it is working instead of the "no entries" message.
                item { LibraryLoading("Opening ${row?.pack?.title ?: "library"}…") }
            } else if (searching) {
                val found = results
                if (found == null) {
                    item { LibraryLoading("Searching ${row?.pack?.title ?: "library"}…") }
                } else if (found.isEmpty()) {
                    item { LibraryEmpty("No article matches \"${query.trim()}\".") }
                } else {
                    item { SectionLabel("${found.size} result${if (found.size == 1) "" else "s"}") }
                    itemsIndexed(found) { i, doc ->
                        LibraryResultRow(doc, Modifier.stagger(i)) { onOpenDoc(doc.id) }
                    }
                }
            } else if (loadedEntries.isNullOrEmpty()) {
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
                val shown = display
                items(shown) { rowItem ->
                    when (rowItem) {
                        is LibraryRow.Header -> SectionLabel(rowItem.text, Modifier.padding(top = 8.dp))
                        is LibraryRow.Entry -> {
                            val entry = rowItem.entry
                            if (entry.docId == null) {
                                CategoryRow(entry.name, Modifier.stagger(rowItem.index)) {
                                    crumbs = crumbs + Crumb(entry.id, entry.name)
                                }
                            } else {
                                ArticleRow(entry.name, Modifier.stagger(rowItem.index)) { onOpenDoc(entry.docId) }
                            }
                        }
                    }
                }
            }
        }
    }
    aiRequest?.let { req ->
        AiExplainSheet(
            request = req,
            onDismiss = { aiRequest = null },
            onOpenChat = { chatId -> aiRequest = null; onOpenAiChat(chatId) },
            onOpenAiSettings = { aiRequest = null; onOpenAiSettings() },
        )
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
        border = cardBorder(),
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
        color = cs.surfaceContainerLow,
        border = cardBorder(),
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

@Composable
private fun LibraryLoading(message: String) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(Modifier.fillMaxWidth().padding(top = 24.dp), padding = 20.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp, color = cs.primary)
            Text(
                message,
                Modifier.padding(start = 14.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

/** A TOC row: either a section/letter header or a real entry. */
private sealed interface LibraryRow {
    data class Header(val text: String) : LibraryRow
    data class Entry(val entry: LibraryEntry, val index: Int) : LibraryRow
}

/**
 * Adds A–Z headers once a level holds more than a couple of screens of entries. UpToDate puts its
 * 28 specialties and roughly 20 000 patient-education / drug articles in one flat root list.
 */
private fun libraryRows(entries: List<LibraryEntry>): List<LibraryRow> {
    if (entries.size <= 200) return entries.mapIndexed { i, e -> LibraryRow.Entry(e, i) }
    val rows = ArrayList<LibraryRow>(entries.size + 40)
    var sectionsStarted = false
    var articlesStarted = false
    var letter = ""
    entries.forEachIndexed { i, entry ->
        if (entry.docId != null) {
            if (!articlesStarted) {
                rows += LibraryRow.Header("Articles A–Z")
                articlesStarted = true
                letter = ""
            }
            val first = entry.name.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
            val next = if (first.length == 1 && first[0] in 'A'..'Z') first else "#"
            if (next != letter) {
                rows += LibraryRow.Header(next)
                letter = next
            }
        } else if (!sectionsStarted) {
            rows += LibraryRow.Header("Sections")
            sectionsStarted = true
        }
        rows += LibraryRow.Entry(entry, i)
    }
    return rows
}

/** What the reader is showing: a spinner, a failure with a reason, or the article. */
private sealed interface ReaderState {
    data object Loading : ReaderState
    data class Failed(val reason: String) : ReaderState
    data class Ready(val doc: LibraryDoc, val sections: List<ReaderSection>) : ReaderState
}

private object ReaderCache {
    private val max = 6
    private val map = object : LinkedHashMap<String, ReaderState.Ready>(max, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ReaderState.Ready>?): Boolean = size > max
    }
    @Synchronized fun get(key: String): ReaderState.Ready? = map[key]
    @Synchronized fun put(key: String, value: ReaderState.Ready) { map[key] = value }
}

/** One article, with a bookmark and a private note. */
@Composable
fun ReaderScreen(
    folder: String,
    docId: Int,
    onBack: () -> Unit,
    onAskAi: () -> Unit = {},
    onOpenAiChat: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val cs = MaterialTheme.colorScheme
    val cacheKey = "$folder#$docId"
    var attempt by remember(folder, docId) { mutableIntStateOf(0) }
    val cached = remember(folder, docId) { ReaderCache.get(cacheKey) }
    var state by remember(folder, docId, attempt) { mutableStateOf<ReaderState>(cached ?: ReaderState.Loading) }
    LaunchedEffect(folder, docId, attempt) {
        val existing = ReaderCache.get(cacheKey)
        if (existing != null && attempt == 0) {
            state = existing
        } else {
            state = existing ?: ReaderState.Loading
            val loaded = withContext(Dispatchers.IO) {
                val started = android.os.SystemClock.elapsedRealtime()
                Log.i("OslerPack", "reader $folder#$docId start")
                try {
                    val result = kotlinx.coroutines.withTimeoutOrNull(20000L) {
                        val pack = PackStore(context).find(folder)
                            ?: return@withTimeoutOrNull ReaderState.Failed("This library isn't installed on this device any more.")
                        val doc = PackRepository(context).libraryDoc(pack, docId)
                        // Reading a 100 000-character monograph and splitting it into sections on the main
                        // thread froze the reader on a spinner; both run here, off the UI thread.
                        // Progressive pass: show the first slice quickly, then finish full parse.
                        if (doc.body.length > 12000) {
                            val preview = parseReaderSections(doc.body.take(12000))
                            if (preview.isNotEmpty()) {
                                withContext(Dispatchers.Main) {
                                    val current = state
                                    if (current !is ReaderState.Ready) state = ReaderState.Ready(doc, preview)
                                }
                            }
                        }
                        val sections = parseReaderSections(doc.body)
                        Log.i(
                            "OslerPack",
                            "reader ${pack.folderName}#$docId opened in " +
                                "${android.os.SystemClock.elapsedRealtime() - started} ms " +
                                "(${doc.body.length} chars, ${sections.size} sections)",
                        )
                        ReaderState.Ready(doc, sections)
                    }
                    result ?: run {
                        Log.w("OslerPack", "reader $folder#$docId timed out after ${android.os.SystemClock.elapsedRealtime() - started} ms")
                        ReaderState.Failed("This article took too long to open. Try again.")
                    }
                } catch (t: Throwable) {
                    if (t is kotlinx.coroutines.CancellationException) throw t
                    Log.w("OslerPack", "reader $folder#$docId failed: ${t.message}", t)
                    ReaderState.Failed(t.message?.takeIf { it.isNotBlank() } ?: "The article couldn't be read.")
                }
            }
            if (loaded is ReaderState.Ready) ReaderCache.put(cacheKey, loaded)
            state = loaded
        }
    }
    val ready = state as? ReaderState.Ready
    var slow by remember(folder, docId, attempt) { mutableStateOf(false) }
    LaunchedEffect(state, folder, docId, attempt) {
        if (state is ReaderState.Loading) {
            slow = false
            delay(2500)
            slow = true
        } else {
            slow = false
        }
    }
    val study = remember { StudyStore(context) }
    val key = "doc:$docId"
    var bookmarked by remember(folder, docId) { mutableStateOf(study.isBookmarked(folder, key)) }
    var note by remember(folder, docId) { mutableStateOf(study.note(folder, key)) }
    var plainNote by remember(folder, docId) { mutableStateOf(noteEditorText(study.note(folder, key))) }
    var editing by remember(folder, docId) { mutableStateOf(false) }
    var confirmDeleteNote by remember(folder, docId) { mutableStateOf(false) }
    var noteBeforeEdit by remember(folder, docId) { mutableStateOf("") }
    var plainBeforeEdit by remember(folder, docId) { mutableStateOf("") }
    var marks by remember(folder, docId) { mutableStateOf(study.highlights(folder, key)) }
    var marking by remember(folder, docId) { mutableStateOf(false) }
    val setMarks: (Set<com.osler.app.data.HighlightMark>) -> Unit = { next ->
        study.setHighlights(folder, key, next)
        marks = next
    }
    val toast = LocalToast.current
    var aiRequest by remember(folder, docId) { mutableStateOf<AiExplainRequest?>(null) }

    LaunchedEffect(ready?.doc?.id) {
        ready?.doc?.let { d ->
            withContext(Dispatchers.IO) { study.setLastDoc(folder, d.id, d.title) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(
            ready?.doc?.title?.takeIf { it.isNotBlank() } ?: "Article",
            onBack,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (settings.showHighlightChip) {
                    val hasMarks = marks.isNotEmpty()
                    RoundIconButton(
                        icon = if (hasMarks) Icons.Rounded.Remove else Icons.Rounded.Highlight,
                        desc = when {
                            hasMarks -> "Remove highlight"
                            marking -> "Stop highlighting"
                            else -> "Highlight sentences"
                        },
                        onClick = {
                            if (hasMarks) {
                                setMarks(emptySet())
                                marking = false
                            } else {
                                marking = !marking
                            }
                        },
                    )
                }
                Spacer(Modifier.width(8.dp))
                RoundIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    desc = "Ask AI about this article",
                    onClick = {
                        val title = ready?.doc?.title?.ifBlank { "Article" } ?: "Article"
                        aiRequest = AiExplainRequest(
                            contextKey = "article:$folder:$docId",
                            contextType = "article",
                            title = title,
                            prompt = "Summarize this article and explain the key clinical points.",
                            folder = folder,
                            moduleTitle = title,
                            docId = docId,
                            contextJson = org.json.JSONObject().apply {
                                put("folder", folder)
                                put("docId", docId)
                                put("title", title)
                            }.toString(),
                        )
                    },
                )
                Spacer(Modifier.width(8.dp))
                RoundIconButton(
                    icon = Icons.Rounded.Bookmark,
                    desc = if (bookmarked) "Remove bookmark" else "Bookmark",
                    tint = if (bookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = {
                        bookmarked = !bookmarked
                        study.setBookmarked(folder, key, bookmarked)
                        toast.show(if (bookmarked) "Saved to bookmarks" else "Removed bookmark")
                    },
                )
            }
        }
        if (ready == null) {
            when (val s = state) {
                is ReaderState.Failed -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        HairlineCard {
                            Text("This article can't be opened", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            Text(
                                s.reason,
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                            TextButton({ attempt++ }, Modifier.padding(top = 4.dp)) { Text("Try again") }
                            TextButton(onBack) { Text("Go back") }
                        }
                    }
                }
                else -> {
                    ReaderSkeleton(slow = slow, onRetry = { attempt++ })
                }
            }
            return@Column
        }
        val d = ready.doc
        val sections = ready.sections
        val expanded = remember(d.id) { mutableStateMapOf<Int, Boolean>().apply { if (sections.isNotEmpty()) put(0, true) } }
        val allExpanded = sections.isNotEmpty() && sections.indices.all { expanded[it] == true }

        LazyColumn(
            Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HairlineCard {
                    Text(d.title, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                    if (sections.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${sections.size} section${if (sections.size == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                            )
                            Text(
                                if (allExpanded) "Collapse all" else "Expand all",
                                modifier = Modifier.clickable {
                                    val target = !allExpanded
                                    sections.indices.forEach { expanded[it] = target }
                                }.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.primary,
                            )
                        }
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
                    val isExpanded = expanded[i] == true
                    HairlineCard(onClick = { expanded[i] = !isExpanded }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    sec.heading.ifBlank { "Information" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isExpanded) cs.primary else cs.onSurface,
                                )
                                if (!isExpanded && sec.body.isNotBlank()) {
                                    Text(
                                        sec.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(110),
                                        Modifier.padding(top = 4.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 2,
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
                        androidx.compose.animation.AnimatedVisibility(visible = isExpanded && sec.body.isNotBlank()) {
                            Column {
                                Spacer(Modifier.height(10.dp))
                                HorizontalDivider(color = cs.outlineVariant.fade(0.45f))
                                Spacer(Modifier.height(10.dp))
                                HighlightableBody(
                                    sec.body, marks, marking,
                                    onMarks = setMarks,
                                )
                            }
                        }
                    }
                }
            }
            item {
                if (editing) {
                    HairlineCard(Modifier.padding(top = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EditNote, null, Modifier.size(18.dp), tint = cs.primary)
                            Text("Your note", Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                            if (study.note(folder, key).isNotBlank()) {
                                TextButton(onClick = { confirmDeleteNote = true }) { Text("Delete", color = LocalOsler.current.tones.rose) }
                            }
                            TextButton(onClick = {
                                note = noteBeforeEdit
                                plainNote = plainBeforeEdit
                                study.setNote(folder, key, noteBeforeEdit)
                                editing = false
                            }) { Text("Cancel") }
                            TextButton(onClick = {
                                val full = composeNote(plainNote, noteImages(note), trimText = false)
                                note = full
                                study.setNote(folder, key, full)
                                editing = false
                            }) { Text("Save") }
                        }
                        OutlinedTextField(
                            value = plainNote,
                            onValueChange = { plainNote = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            minLines = 4,
                            placeholder = { Text("Write what matters to you…", style = MaterialTheme.typography.bodyMedium) },
                            shape = RoundedCornerShape(14.dp),
                        )
                        NoteImageControls(composeNote(plainNote, noteImages(note), trimText = false), { note = it }, Modifier.padding(top = 8.dp))
                        Text(
                            "Tap Save to keep this note on this device.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        )
                    }
                } else {
                    HairlineCard(Modifier.padding(top = 8.dp), onClick = { noteBeforeEdit = note; plainBeforeEdit = plainNote; editing = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EditNote, null, Modifier.size(18.dp), tint = cs.primary)
                            Text(
                                if (note.isBlank()) "Add a note" else "Your note",
                                Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.labelLarge, color = cs.onSurface,
                            )
                        }
                        if (note.isBlank()) {
                            Text(
                                "Keep a personal note on this article.",
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                        } else {
                            NoteDisplay(
                                note,
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurface,
                                maxLines = 8,
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmDeleteNote) {
        AlertDialog(
            onDismissRequest = { confirmDeleteNote = false },
            title = { Text("Delete note?") },
            text = { Text("This removes the note from this device. The article stays.") },
            confirmButton = {
                TextButton({
                    study.setNote(folder, key, "")
                    note = ""
                    plainNote = ""
                    editing = false
                    confirmDeleteNote = false
                    AppLog.i("Library", "Note deleted", "folder=$folder doc=$docId")
                    toast.show("Note deleted.")
                }) { Text("Delete", color = LocalOsler.current.tones.rose) }
            },
            dismissButton = { TextButton({ confirmDeleteNote = false }) { Text("Cancel") } },
        )
    }
    aiRequest?.let { req ->
        AiExplainSheet(
            request = req,
            onDismiss = { aiRequest = null },
            onOpenChat = { chatId -> aiRequest = null; onOpenAiChat(chatId) },
            onOpenAiSettings = { aiRequest = null; onOpenAiSettings() },
        )
    }
}

/** Article text with saved exact-selection highlights, shared with the quiz stem renderer. */
@Composable
private fun HighlightableBody(
    text: String,
    marks: Set<com.osler.app.data.HighlightMark>,
    editing: Boolean,
    onMarks: (Set<com.osler.app.data.HighlightMark>) -> Unit,
) {
    val searchOpener = LocalSearchOpener.current
    var activeColorId by rememberSaveable { mutableStateOf(-1) }
    if (editing) {
        HighlightableText(
            text, marks, true, style = readerBody(),
            activeColorId = activeColorId,
            onActiveColorChange = { activeColorId = it },
            onMarks = onMarks,
        )
    } else {
        OslerSelectableText(
            text = text,
            style = readerBody(),
            marks = marks,
            onSearch = { q -> searchOpener?.invoke(q) },
            onHighlight = { start, end ->
                onMarks(com.osler.app.data.toggleHighlight(marks, text, start, end, activeColorId))
            },
        )
    }
}

@Composable
private fun ReaderSkeleton(slow: Boolean, onRetry: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            HairlineCard {
                Box(Modifier.fillMaxWidth(0.72f).height(22.dp).clip(RoundedCornerShape(8.dp)).background(cs.surfaceContainerHighest))
                Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.36f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(cs.surfaceContainerHighest))
            }
        }
        items(4) { i ->
            HairlineCard {
                Box(Modifier.fillMaxWidth(if (i % 2 == 0) 0.52f else 0.42f).height(14.dp).clip(RoundedCornerShape(6.dp)).background(cs.surfaceContainerHighest))
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(cs.surfaceContainerHigh))
                Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.92f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(cs.surfaceContainerHigh))
                Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.84f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(cs.surfaceContainerHigh))
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.primary)
                Text(
                    if (slow) "Still reading this article…" else "Loading article…",
                    Modifier.padding(start = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            if (slow) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onRetry) { Text("Try again") }
                }
            }
        }
    }
}

internal data class ReaderSection(val heading: String, val body: String)

/** Longer section text is split so Compose never lays out a single 100 000-character Text. */
private const val MAX_SECTION_CHARS = 6000

/**
 * Splits cleaned article text into headed sections. Runs in linear time: an earlier version used
 * repeated string concatenation, which on a 300 000-character monograph copied gigabytes of text.
 */
internal fun parseReaderSections(text: String): List<ReaderSection> {
    if (text.isBlank()) return emptyList()
    val blocks = text.replace("\r\n", "\n").split(Regex("\n{2,}"))
    val sections = mutableListOf<ReaderSection>()
    val heading = StringBuilder()
    val body = StringBuilder()
    var hasHeading = false

    fun commit() {
        val content = body.toString().trim()
        val title = heading.toString().trim()
        if (content.isNotEmpty() || title.isNotEmpty()) {
            sections += ReaderSection(title, content)
        }
        heading.setLength(0)
        body.setLength(0)
        hasHeading = false
    }

    for (raw in blocks) {
        val block = raw.trim()
        if (block.isEmpty()) continue
        val nl = block.indexOf('\n')
        val first = (if (nl >= 0) block.substring(0, nl) else block).trim()
        val rest = if (nl >= 0) block.substring(nl + 1).trim() else ""
        val looksHeading = nl >= 0 && first.length in 2..80 && !first.endsWith(".") &&
            rest.isNotBlank() && !first.contains("  ")
        if (looksHeading) {
            commit()
            heading.append(first.removeSuffix(":"))
            hasHeading = true
            body.append(rest)
        } else {
            if (!hasHeading && body.isEmpty()) {
                heading.append("Overview")
                hasHeading = true
            }
            if (body.isNotEmpty()) body.append("\n\n")
            body.append(block)
        }
    }
    commit()
    if (sections.isEmpty()) return listOf(ReaderSection("Overview", text.trim()))
    return sections.flatMap { chunkSection(it) }
}

/** Keeps one section per card, but caps the text each card has to render. */
private fun chunkSection(section: ReaderSection): List<ReaderSection> {
    val text = section.body
    if (text.length <= MAX_SECTION_CHARS) return listOf(section)
    val parts = mutableListOf<ReaderSection>()
    var start = 0
    var part = 1
    while (start < text.length) {
        var end = minOf(start + MAX_SECTION_CHARS, text.length)
        if (end < text.length) {
            val brk = text.lastIndexOf('\n', end)
            if (brk > start + MAX_SECTION_CHARS / 2) end = brk
        }
        val chunk = text.substring(start, end).trim()
        if (chunk.isNotEmpty()) {
            val title = if (part == 1) section.heading else "${section.heading} (continued)"
            parts += ReaderSection(title, chunk)
            part++
        }
        start = end
    }
    return parts.ifEmpty { listOf(section) }
}
