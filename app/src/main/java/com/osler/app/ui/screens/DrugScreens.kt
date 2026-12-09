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
import androidx.compose.runtime.mutableIntStateOf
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
import com.osler.app.data.PackStore
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A Lexi-style drug database: A–Z index, search, and collapsible monographs.
 * Non-Lexi reference packs fall back to the generic library browser.
 */
@Composable
fun DrugsScreen(folder: String, onBack: () -> Unit, onOpenDoc: (Int) -> Unit) {
    val context = LocalContext.current
    val repo = remember { PackRepository(context) }
    val row by produceState<CatalogRow?>(null, folder) {
        value = withContext(Dispatchers.IO) {
            val pack = PackStore(context).find(folder) ?: return@withContext null
            CatalogRow(pack, PackCatalog.kindOf(pack, PackRepository(context)), 0, emptyList(), emptyList(), 0, 0)
        }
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
        false -> LibraryScreen(folder, onBack, onOpenDoc)
        true -> DrugLibraryScreen(folder, onBack, onOpenDoc)
    }
}

@Composable
private fun DrugLibraryScreen(folder: String, onBack: () -> Unit, onOpenDrug: (Int) -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val repo = remember { PackRepository(context) }
    val row by produceState<CatalogRow?>(null, folder) {
        value = withContext(Dispatchers.IO) {
            val pack = PackStore(context).find(folder) ?: return@withContext null
            CatalogRow(pack, PackCatalog.kindOf(pack, PackRepository(context)), 0, emptyList(), emptyList(), 0, 0)
        }
    }
    val pack = row?.pack

    val chapters by produceState<List<DrugChapter>>(emptyList(), folder, pack) {
        value = if (pack == null) emptyList() else withContext(Dispatchers.IO) { repo.drugChapters(pack) }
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

    Column(Modifier.fillMaxSize()) {
        BackBar(pack?.title?.ifBlank { "Drug reference" } ?: "Drug reference", onBack)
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
}

/** One monograph, every section a collapsible card. */
private sealed interface MonographState {
    data object Loading : MonographState
    data class Failed(val reason: String) : MonographState
    data class Ready(val monograph: DrugMonograph) : MonographState
}

@Composable
fun DrugMonographScreen(folder: String, docId: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val repo = remember { PackRepository(context) }
    var attempt by remember(folder, docId) { mutableIntStateOf(0) }
    val state by produceState<MonographState>(MonographState.Loading, folder, docId, attempt) {
        value = MonographState.Loading
        value = withContext(Dispatchers.IO) {
            val started = android.os.SystemClock.elapsedRealtime()
            android.util.Log.i("OslerPack", "monograph $folder#$docId start")
            try {
                kotlinx.coroutines.withTimeout(20000) {
                    val pack = PackStore(context).find(folder)
                        ?: return@withTimeout MonographState.Failed("This library isn't installed on this device any more.")
                    val monograph = repo.drugMonograph(pack, docId)
                        ?: return@withTimeout MonographState.Failed("This monograph isn't in the pack.")
                    android.util.Log.i("OslerPack", "monograph ${pack.folderName}#$docId opened in ${android.os.SystemClock.elapsedRealtime() - started} ms (${monograph.sections.size} sections)")
                    MonographState.Ready(monograph)
                }
            } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                android.util.Log.w("OslerPack", "monograph $folder#$docId timed out after ${android.os.SystemClock.elapsedRealtime() - started} ms")
                MonographState.Failed("This monograph took too long to open. Try again.")
            } catch (t: Throwable) {
                android.util.Log.w("OslerPack", "monograph $folder#$docId failed: ${t.message}", t)
                MonographState.Failed(t.message?.takeIf { it.isNotBlank() } ?: "The monograph couldn't be read.")
            }
        }
    }
    var slow by remember(folder, docId, attempt) { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (state is MonographState.Loading) { kotlinx.coroutines.delay(6000); slow = true }
    }
    val study = remember { StudyStore(context) }
    val key = "drug:$docId"
    var bookmarked by remember(folder, docId) { mutableStateOf(study.isBookmarked(folder, key)) }
    val ready = state as? MonographState.Ready
    val m = ready?.monograph

    Column(Modifier.fillMaxSize()) {
        BackBar(m?.title?.takeIf { it.isNotBlank() } ?: "Monograph", onBack) {
            if (m != null) {
                RoundIconButton(
                    if (bookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    if (bookmarked) "Remove bookmark" else "Bookmark",
                    onClick = { bookmarked = !bookmarked; study.setBookmarked(folder, key, bookmarked) },
                )
            }
        }
        if (m == null) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                when (val s = state) {
                    is MonographState.Failed -> HairlineCard {
                        Text("This monograph can't be opened", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text(s.reason, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        TextButton({ attempt++ }, Modifier.padding(top = 4.dp)) { Text("Try again") }
                        TextButton(onBack) { Text("Go back") }
                    }
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
                        Text(if (slow) "Still reading this monograph…" else "Reading monograph…", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        if (slow) TextButton({ attempt++ }, Modifier.padding(top = 4.dp)) { Text("Try again") }
                    }
                }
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
                    val isExpanded = expanded[i] ?: (i == 0)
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
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                            Spacer(Modifier.height(8.dp))
                            Text(section.body, style = readerBody(), color = cs.onSurface)
                        }
                    }
                }
            }
        }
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
        border = BorderStroke(1.dp, cs.outlineVariant),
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
