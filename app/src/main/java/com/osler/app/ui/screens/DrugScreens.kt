package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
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
import com.osler.app.data.DrugChapter
import com.osler.app.data.DrugEntry
import com.osler.app.data.DrugMonograph
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackRepository
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.fade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A Lexi-style drug database: A–Z index, search, and collapsible monographs.
 * Non-Lexi reference packs fall back to the generic library browser.
 */
@Composable
fun DrugsScreen(
    folder: String,
    onBack: () -> Unit,
    onOpenDoc: (Int) -> Unit,
    onOpenAiChat: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val repo = remember { PackRepository(context) }
    var row by remember(folder) { mutableStateOf<CatalogRow?>(null) }
    LaunchedEffect(folder) {
        row = withContext(Dispatchers.IO) { PackCatalog.row(context, folder) }
    }
    var lexi by remember(folder) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(folder, row) {
        val pack = row?.pack
        lexi = if (pack == null) null else withContext(Dispatchers.IO) { repo.isLexiDatabase(pack) }
    }
    when (lexi) {
        null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp)
        }
        false -> LibraryScreen(folder, onBack, onOpenDoc, onOpenAiChat, onOpenAiSettings)
        true -> DrugLibraryScreen(folder, onBack, onOpenDoc, onOpenAiChat, onOpenAiSettings)
    }
}

@Composable
private fun DrugLibraryScreen(
    folder: String,
    onBack: () -> Unit,
    onOpenDrug: (Int) -> Unit,
    onOpenAiChat: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val repo = remember { PackRepository(context) }
    var row by remember(folder) { mutableStateOf<CatalogRow?>(null) }
    LaunchedEffect(folder) {
        row = withContext(Dispatchers.IO) { PackCatalog.row(context, folder) }
    }
    val pack = row?.pack

    var chapters by remember(folder, pack) { mutableStateOf<List<DrugChapter>>(emptyList()) }
    LaunchedEffect(folder, pack) {
        chapters = if (pack == null) emptyList() else withContext(Dispatchers.IO) { repo.drugChapters(pack) }
    }
    var chapterId by rememberSaveable(folder) { mutableStateOf<Int?>(null) }
    val activeChapter = chapters.firstOrNull { it.id == chapterId } ?: chapters.firstOrNull { it.docCount > 0 }
    var letter by rememberSaveable(folder) { mutableStateOf<String?>(null) }
    var query by rememberSaveable(folder) { mutableStateOf("") }
    val q = query.trim()

    val drugs by produceState<List<DrugEntry>>(emptyList(), folder, pack, activeChapter?.id, letter, q) {
        value = if (pack == null) emptyList() else withContext(Dispatchers.IO) {
            if (q.length >= 2) repo.searchDrugs(pack, q)
            else activeChapter?.let { repo.drugs(pack, it.id, letter?.firstOrNull()) }.orEmpty()
        }
    }
    val searching = q.length >= 2
    var aiRequest by remember(folder) { mutableStateOf<AiExplainRequest?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackBar(pack?.title?.ifBlank { "Drug reference" } ?: "Drug reference", onBack) {
            RoundIconButton(
                icon = Icons.Rounded.AutoAwesome,
                desc = "Ask AI about this module",
                tint = cs.primary,
                onClick = {
                    val title = pack?.title?.ifBlank { "Drug reference" } ?: "Drug reference"
                    aiRequest = AiExplainRequest(
                        contextKey = "module:$folder",
                        contextType = "module",
                        title = title,
                        prompt = "Help me study this drug reference module: $title. Give a high-yield overview, common drug classes to know, and how to review it effectively.",
                        folder = folder,
                        moduleTitle = title,
                        contextJson = org.json.JSONObject().apply {
                            put("folder", folder)
                            put("title", title)
                            put("kind", "drug")
                        }.toString(),
                    )
                },
            )
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                DrugSearchField(query) { query = it }
            }
            if (!searching && chapters.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(chapters.filter { it.docCount > 0 }, key = { it.id }) { c ->
                            FilterPill(c.title.take(28), c.id == activeChapter?.id) { chapterId = c.id; letter = null }
                        }
                    }
                }
            }
            if (!searching && activeChapter != null) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterPill("All", letter == null) { letter = null } }
                        item { FilterPill("#", letter == "#") { letter = "#" } }
                        items(('A'..'Z').map { it.toString() }) { l ->
                            FilterPill(l, letter == l) { letter = if (letter == l) null else l }
                        }
                    }
                }
            }
            if (pack == null) {
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
                    }
                }
            } else if (searching) {
                if (drugs.isEmpty()) {
                    item { DrugEmpty("No drug matches \"$q\".") }
                } else {
                    item { SectionLabel("${drugs.size} result${if (drugs.size == 1) "" else "s"}") }
                    itemsIndexed(drugs, key = { _, d -> "s-${d.id}" }) { i, d ->
                        DrugRow(d, Modifier.stagger(i)) { onOpenDrug(d.id) }
                    }
                }
            } else if (drugs.isEmpty()) {
                item { DrugEmpty("No drugs in this list for the selected filter.") }
            } else {
                item {
                    SectionLabel(
                        buildString {
                            append(drugs.size)
                            append(if (drugs.size == 1) " monograph" else " monographs")
                        },
                    )
                }
                itemsIndexed(drugs, key = { _, d -> d.id }) { i, d ->
                    DrugRow(d, Modifier.stagger(i)) { onOpenDrug(d.id) }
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

/** One monograph, every section a collapsible card. */
@Composable
fun DrugMonographScreen(
    folder: String,
    docId: Int,
    onBack: () -> Unit,
    onAskAi: (folder: String, docId: Int, title: String) -> Unit = { _, _, _ -> },
    onOpenAiChat: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val repo = remember { PackRepository(context) }
    var failed by remember(folder, docId) { mutableStateOf(false) }
    var monograph by remember(folder, docId) { mutableStateOf<DrugMonograph?>(null) }
    LaunchedEffect(folder, docId) {
        monograph = withContext(Dispatchers.IO) {
            val pack = PackCatalog.row(context, folder)?.pack ?: run { failed = true; return@withContext null }
            runCatching { repo.drugMonograph(pack, docId) }.getOrElse { failed = true; null }
        }
    }
    val study = remember { StudyStore(context) }
    val key = "drug:$docId"
    var bookmarked by remember(folder, docId) { mutableStateOf(study.isBookmarked(folder, key)) }
    val m = monograph
    var aiRequest by remember { mutableStateOf<AiExplainRequest?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackBar(m?.title?.takeIf { it.isNotBlank() } ?: "Monograph", onBack) {
            if (m != null) {
                RoundIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    desc = "Ask AI about this drug",
                    tint = cs.primary,
                    onClick = {
                        aiRequest = AiExplainRequest(
                            contextKey = "drug:$folder:$docId",
                            contextType = "drug",
                            title = m.title.ifBlank { "Drug monograph" },
                            prompt = "Explain this drug monograph: ${m.title}. Give key uses, dosing considerations, contraindications, major adverse effects, and practical exam/clinical pearls.",
                            folder = folder,
                            moduleTitle = m.title,
                            docId = docId,
                            contextJson = org.json.JSONObject().apply { put("folder", folder); put("docId", docId); put("title", m.title) }.toString(),
                        )
                    },
                )
            }
            RoundIconButton(
                icon = Icons.Rounded.Bookmark,
                desc = if (bookmarked) "Remove bookmark" else "Bookmark",
                tint = if (bookmarked) cs.primary else cs.onSurfaceVariant,
                onClick = {
                    bookmarked = !bookmarked
                    study.setBookmarked(folder, key, bookmarked)
                    android.widget.Toast.makeText(context, if (bookmarked) "Saved to bookmarks" else "Removed bookmark", android.widget.Toast.LENGTH_SHORT).show()
                },
            )
        }
        if (m == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (failed) Text("This monograph couldn't be opened.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                else CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        val expanded = remember(m.id) { mutableStateMapOf<Int, Boolean>() }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HairlineCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InitialsChip(m.title.take(2).uppercase(), Tone.Teal)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(m.title, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                            if (m.chapter.isNotBlank()) {
                                Text(
                                    m.chapter,
                                    Modifier.padding(top = 4.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Text(
                        "${m.sections.size} section${if (m.sections.size == 1) "" else "s"} · tap a section to read",
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            if (m.sections.isEmpty()) {
                item {
                    HairlineCard {
                        Text("This monograph has no text the app can read.", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    }
                }
            } else {
                itemsIndexed(m.sections, key = { i, s -> "${m.id}-$i-${s.label}" }) { i, section ->
                    val isExpanded = expanded[i] ?: false
                    HairlineCard(onClick = { expanded[i] = !isExpanded }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    section.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = cs.primary,
                                )
                                if (!isExpanded) {
                                    Text(
                                        section.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(110),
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
                        if (isExpanded) {
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = cs.outlineVariant.fade(0.45f))
                            Spacer(Modifier.height(8.dp))
                            val searchOpener = LocalSearchOpener.current
                            OslerSelectableText(
                                text = section.body,
                                style = readerBody(),
                                onSearch = { q -> searchOpener?.invoke(q) },
                            )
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
private fun DrugSearchField(query: String, onQuery: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        placeholder = { Text("Search drugs and index terms", style = MaterialTheme.typography.bodyMedium) },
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
private fun DrugRow(drug: DrugEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerLow,
        border = cardBorder(),
    ) {
        Row(
            Modifier.clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InitialsChip(drug.title.take(2).uppercase(), Tone.Teal)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    drug.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Monograph",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun DrugEmpty(message: String) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(Modifier.fillMaxWidth().padding(top = 24.dp), padding = 20.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconChip(Icons.Rounded.Medication, Tone.Teal, size = 52.dp, radius = 18.dp)
            Text(
                message,
                Modifier.padding(top = 14.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
