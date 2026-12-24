package com.osler.app.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.AppLog
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.PackRepository
import com.osler.app.data.SearchHistoryStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.theme.LocalDockInset
import com.osler.app.ui.theme.fade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private data class Hit(
    val folder: String,
    val packTitle: String,
    val id: Int,
    val title: String,
    val snippet: String,
    val kind: Kind,
) {
    enum class Kind { Article, Drug, Flashcard, Question }
}

private enum class Scope(val label: String, val kinds: Set<Hit.Kind>?) {
    All("All", null),
    Questions("Questions", setOf(Hit.Kind.Question, Hit.Kind.Flashcard)),
    Articles("Articles", setOf(Hit.Kind.Article)),
    Drugs("Drugs", setOf(Hit.Kind.Drug));
}

// Short enough to feel instant, long enough that typing fast doesn't start a scan per keystroke.
private const val DEBOUNCE_MS = 90L
// One slow/broken pack must never pin the spinner forever; skip it and keep the other results.
private const val PACK_TIMEOUT_MS = 8_000L
private const val PREVIEW_COUNT = 3

/**
 * Global search across installed packs: library articles, drug monographs, and flashcards.
 * QBank/question results are intentionally excluded. Existing query/debounce/search logic and
 * navigation targets are preserved; this screen owns UI and recent-search persistence only.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenQuestion: (String, Int, String) -> Unit,
    onOpenArticle: (String, Int) -> Unit,
    onOpenDrug: (String, Int) -> Unit,
    root: Boolean = false,
    initialQuery: String = "",
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val toast = LocalToast.current
    val dockInset = LocalDockInset.current
    val repo = remember(context) { PackRepository(context) }
    val historyStore = remember(context) { SearchHistoryStore(context) }
    val focusRequester = remember { FocusRequester() }

    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initialQuery, TextRange(initialQuery.length))) }
    var rows by remember { mutableStateOf<List<CatalogRow>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var ranFor by remember { mutableStateOf("") }
    var historyVersion by remember { mutableIntStateOf(0) }
    val history = remember(historyVersion) { historyStore.all() }
    var scope by rememberSaveable { mutableStateOf(Scope.All.name) }
    var expandedRaw by rememberSaveable { mutableStateOf("") }
    var showAllRaw by rememberSaveable { mutableStateOf("") }
    val expanded = remember(expandedRaw) { expandedRaw.split('|').filter { it.isNotBlank() } }
    val showAll = remember(showAllRaw) { showAllRaw.split('|').filter { it.isNotBlank() } }
    var fullSource by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        AppLog.i("Search", "Search screen opened", "restored=${results.size}")
        runCatching { focusRequester.requestFocus() }
        runCatching { withContext(Dispatchers.IO) { PackCatalog.rows(context) } }
            .onSuccess { rows = it; AppLog.i("Search", "Catalog loaded", "packs=${it.size}") }
            .onFailure { AppLog.e("Search", "Catalog load failed", it.message.orEmpty(), it) }
    }

    LaunchedEffect(query.text, rows) {
        val q = query.text.trim()
        if (q.length < 2) {
            results = emptyList()
            ranFor = ""
            searching = false
            return@LaunchedEffect
        }
        searching = true
        val started = SystemClock.elapsedRealtime()
        AppLog.i("Search", "Search started", "q=$q packs=${rows.size}")
        delay(DEBOUNCE_MS)
        val out = mutableListOf<Hit>()
        var packsDone = 0
        var failed = 0
        try {
            withContext(Dispatchers.IO) {
                val seen = HashSet<String>()
                // Unified offline index (fast, ranked, code-only; includes specialty/tag prior).
                var indexedOk = false
                runCatching {
                    withTimeout(10_000L) {
                        val db = com.osler.app.data.OslerDb(context)
                        val titleByFolder = rows.associate { it.pack.folderName to it.pack.title }
                        fun addIndexed(indexed: List<com.osler.app.data.OslerDb.ModuleSearchHit>) {
                            for (h in indexed) {
                                val kind = when (h.kind) {
                                    "drug" -> Hit.Kind.Drug
                                    "library" -> Hit.Kind.Article
                                    "flashcard" -> Hit.Kind.Flashcard
                                    "question" -> Hit.Kind.Question
                                    else -> continue
                                }
                                val key = "${h.packFolder}|${kind.name.lowercase()}|${h.itemId}"
                                if (!seen.add(key)) continue
                                out += Hit(
                                    folder = h.packFolder,
                                    packTitle = titleByFolder[h.packFolder] ?: h.packFolder,
                                    id = h.itemId,
                                    title = h.title.ifBlank { "Result ${h.itemId}" },
                                    snippet = h.snippet,
                                    kind = kind,
                                )
                            }
                        }
                        // Fast path: query existing index first (no rebuild on every keystroke).
                        addIndexed(db.searchModuleContent(q, limit = 80))
                        if (out.isNotEmpty()) {
                            indexedOk = true
                            withContext(Dispatchers.Main) { results = out.toList() }
                        } else {
                            // Only build missing indexes when the fast path found nothing.
                            com.osler.app.data.ModuleSearchIndexer.ensureIndexed(context)
                            addIndexed(db.searchModuleContent(q, limit = 80))
                            indexedOk = true
                            if (out.isNotEmpty()) withContext(Dispatchers.Main) { results = out.toList() }
                        }
                    }
                }.onFailure { t ->
                    if (t !is CancellationException) AppLog.w("Search", "Unified index search failed", t.message.orEmpty(), t)
                    else if (!currentCoroutineContext().isActive) throw t
                }

                // Bounded deep fallback only for missing kinds / empty index results.
                val kindsCovered = out.map { it.kind }.toSet()
                val hasDrugOrLibrary = rows.any { it.kind == PackKind.Library }
                val missingLibraryKind = hasDrugOrLibrary && Hit.Kind.Drug !in kindsCovered && Hit.Kind.Article !in kindsCovered
                val needFallback = !indexedOk || out.isEmpty() || missingLibraryKind
                val fallbackDeadline = SystemClock.elapsedRealtime() + if (out.isEmpty()) 8_000L else 2_500L
                if (needFallback) for (row in rows) {
                    if (SystemClock.elapsedRealtime() > fallbackDeadline || out.size >= 60) break
                    currentCoroutineContext().ensureActive()
                    val rowKind = when {
                        row.kind == PackKind.QBank -> Hit.Kind.Question
                        row.kind == PackKind.Flashcards -> Hit.Kind.Flashcard
                        row.kind == PackKind.Library && repo.isLexiDatabase(row.pack) -> Hit.Kind.Drug
                        row.kind == PackKind.Library -> Hit.Kind.Article
                        else -> null
                    }
                    // Don't rescan kinds we already have enough of.
                    val kindCount = if (rowKind == null) 0 else out.count { it.kind == rowKind }
                    if (rowKind != null && rowKind in kindsCovered && kindCount >= 5) continue
                    val packHits: List<Hit> = try {
                        withTimeout(PACK_TIMEOUT_MS) {
                            when {
                                row.kind == PackKind.Flashcards ->
                                    repo.searchQuestions(row.pack, q, limit = 15).map { hit ->
                                        Hit(
                                            row.pack.folderName, row.pack.title, hit.id,
                                            hit.title.ifBlank { "Card ${hit.id}" },
                                            hit.stem.take(180), Hit.Kind.Flashcard,
                                        )
                                    }
                                row.kind == PackKind.QBank ->
                                    repo.searchQuestions(row.pack, q, limit = 15).map { hit ->
                                        Hit(
                                            row.pack.folderName, row.pack.title, hit.id,
                                            hit.title.ifBlank { "Question ${hit.id}" },
                                            hit.stem.take(180), Hit.Kind.Question,
                                        )
                                    }
                                row.kind == PackKind.Library && repo.isLexiDatabase(row.pack) ->
                                    repo.searchDrugs(row.pack, q, limit = 15).map { drug ->
                                        Hit(row.pack.folderName, row.pack.title, drug.id, drug.title, "Drug monograph", Hit.Kind.Drug)
                                    }
                                row.kind == PackKind.Library ->
                                    repo.searchLibrary(row.pack, q).take(15).map { doc ->
                                        Hit(row.pack.folderName, row.pack.title, doc.id, doc.title, doc.body.take(160), Hit.Kind.Article)
                                    }
                                else -> emptyList()
                            }
                        }
                    } catch (ce: CancellationException) {
                        if (!currentCoroutineContext().isActive) throw ce
                        failed++
                        AppLog.w("Search", "Pack search timed out", "pack=${row.pack.folderName}")
                        emptyList()
                    } catch (t: Throwable) {
                        failed++
                        AppLog.w("Search", "Pack search failed", "pack=${row.pack.folderName}: ${t.message}", t)
                        emptyList()
                    }
                    val fresh = packHits.filter { seen.add("${it.folder}|${it.kind.name.lowercase()}|${it.id}") }
                    if (fresh.isNotEmpty()) {
                        out += fresh
                        withContext(Dispatchers.Main) { results = out.toList() }
                    }
                    packsDone++
                }
            }
            ranFor = q
            historyStore.add(q)
            historyVersion++
            val ms = SystemClock.elapsedRealtime() - started
            AppLog.i("Search", "Search finished", "qLen=${q.length} packs=$packsDone failed=$failed hits=${out.size} ms=$ms")
        } catch (ce: CancellationException) {
            AppLog.i("Search", "Search cancelled", "qLen=${q.length} hits=${out.size}")
            throw ce
        } catch (t: Throwable) {
            AppLog.e("Search", "Search failed", "qLen=${q.length}: ${t.message}", t)
            toast.show("Search failed")
            ranFor = q
        } finally {
            if (query.text.trim() == q) searching = false
        }
    }

    val selectedScope = Scope.entries.firstOrNull { it.name == scope } ?: Scope.All
    val scopedResults = remember(results, selectedScope) {
        val kinds = selectedScope.kinds
        if (kinds == null) results else results.filter { it.kind in kinds }
    }
    val grouped = remember(scopedResults) { scopedResults.groupBy { it.folder } }
    val sourceCount = grouped.size
    val availableScopes = remember(results) {
        val present = results.map { it.kind }.toSet()
        Scope.entries.filter { it == Scope.All || (it.kinds?.any { k -> k in present } == true) }
    }
    LaunchedEffect(availableScopes, selectedScope) {
        if (selectedScope !in availableScopes) scope = Scope.All.name
    }
    // Default first 2 groups expanded/rest collapsed when new results arrive.
    LaunchedEffect(grouped.keys.toList()) {
        val keys = grouped.keys.toList()
        if (keys.isEmpty()) return@LaunchedEffect
        val known = expanded.filter { it in keys }
        expandedRaw = (if (known.isEmpty()) keys.take(2) else known).joinToString("|")
    }

    fun toggleExpandAll() {
        val keys = grouped.keys
        expandedRaw = (if (keys.isNotEmpty() && keys.all { it in expanded }) emptyList() else keys.toList()).joinToString("|")
    }

    val fullGroup = grouped.entries.firstOrNull { it.key == fullSource }
    if (fullSource.isNotBlank() && fullGroup != null) {
        val first = fullGroup.value.first()
        val (icon, tone) = when (first.kind) {
            Hit.Kind.Article -> Icons.Rounded.MenuBook to Tone.Blue
            Hit.Kind.Drug -> Icons.Rounded.Medication to Tone.Violet
            Hit.Kind.Flashcard -> Icons.Rounded.Style to Tone.Amber
            Hit.Kind.Question -> Icons.Rounded.Quiz to Tone.Teal
        }
        Column(Modifier.fillMaxSize()) {
            BackBar(first.packTitle, onBack = { fullSource = "" })
            androidx.compose.foundation.text.selection.SelectionContainer {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = LocalDockInset.current + 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "full-head") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconChip(icon, tone, size = 40.dp, radius = 13.dp)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("${fullGroup.value.size} results", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                            Text("Matches for \"${query.text}\"", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
                itemsIndexed(fullGroup.value, key = { i, hit -> "full-${hit.folder}-${hit.kind}-${hit.id}-$i" }) { _, hit ->
                    HitRow(
                        hit = hit,
                        query = query.text,
                        key = "full-${hit.folder}-${hit.kind}-${hit.id}",
                        onClick = {
                            when (hit.kind) {
                                Hit.Kind.Flashcard, Hit.Kind.Question -> onOpenQuestion(hit.folder, hit.id, hit.title)
                                Hit.Kind.Article -> onOpenArticle(hit.folder, hit.id)
                                Hit.Kind.Drug -> onOpenDrug(hit.folder, hit.id)
                            }
                        },
                    )
                }
            }
            }
        }
        return
    }

    TopLevelScreen("Search", subtitle = if (root) "Questions, articles, drugs and cards" else null) {
        item(key = "search-field") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).focusRequester(focusRequester),
                shape = CircleShape,
                placeholder = { Text("Questions, articles, drugs, cards", style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
                trailingIcon = {
                    if (query.text.isNotEmpty()) {
                        IconButton(onClick = { query = TextFieldValue("") }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Rounded.Close, "Clear search", tint = cs.onSurfaceVariant)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { ranFor = query.text.trim() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant,
                    focusedContainerColor = cs.surfaceContainerLow,
                    unfocusedContainerColor = cs.surfaceContainerLow,
                    focusedLeadingIconColor = cs.onSurfaceVariant,
                    unfocusedLeadingIconColor = cs.onSurfaceVariant,
                ),
            )
        }

        if (results.isNotEmpty()) {
            item(key = "scope-chips") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableScopes.forEach { s ->
                        val count = if (s.kinds == null) results.size else results.count { it.kind in s.kinds }
                        FilterPill("${s.label} $count", selected = selectedScope == s) { scope = s.name }
                    }
                }
            }
            item(key = "summary") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${scopedResults.size} result${if (scopedResults.size == 1) "" else "s"} in $sourceCount source${if (sourceCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant,
                    )
                    TextButton(onClick = { toggleExpandAll() }, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text(if (grouped.keys.isNotEmpty() && grouped.keys.all { it in expanded }) "Collapse all" else "Expand all")
                    }
                }
            }
        }

        when {
            searching && results.isEmpty() -> item(key = "loading") { LoadingCard("Searching…") }

            scopedResults.isNotEmpty() -> {
                grouped.entries.forEachIndexed { index, (folder, hits) ->
                    val isExpanded = folder in expanded
                    item(key = "group-$folder") {
                        SourceGroupCard(
                            folder = folder,
                            hits = hits,
                            query = ranFor.ifBlank { query.text.trim() },
                            expanded = isExpanded,
                            showAll = folder in showAll,
                            onToggle = { expandedRaw = (if (isExpanded) expanded - folder else expanded + folder).joinToString("|") },
                            onToggleShowAll = { fullSource = folder },
                            onOpenQuestion = onOpenQuestion,
                            onOpenArticle = onOpenArticle,
                            onOpenDrug = onOpenDrug,
                        )
                    }
                }
                if (searching) item(key = "refreshing") { LoadingCard("Refreshing…") }
            }

            query.text.trim().length < 2 -> {
                item(key = "empty-state") {
                    EmptyQueryState(
                        history = history,
                        onRun = { query = TextFieldValue(it, TextRange(it.length)) },
                        onRemove = { historyStore.remove(it); historyVersion++ },
                        onClear = { historyStore.clear(); historyVersion++ },
                        onScope = { label -> scope = when (label) { "Articles" -> Scope.Articles.name; "Drugs" -> Scope.Drugs.name; "Questions" -> Scope.Questions.name; "Flashcards" -> Scope.Questions.name; else -> Scope.All.name } },
                    )
                }
            }

            ranFor.isNotEmpty() -> item(key = "no-results") {
                HairlineCard {
                    Text("No matches for \"$ranFor\"", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                    Text(
                        "Try a different term, or check spelling. Search looks through questions, articles, drugs, and cards in your installed packs.",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "bottom-pad") { Spacer(Modifier.height(24.dp)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EmptyQueryState(
    history: List<String>,
    onRun: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onScope: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HairlineCard {
            Text("Search everything", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            Text(
                "Type at least two letters. Osler looks through articles, drugs, and flashcards in every installed pack.",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }
        if (history.isNotEmpty()) {
            SectionLabel("Recent searches", action = "Clear", onAction = onClear)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                history.take(8).forEach { term ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onRun(term) }, onLongClick = { onRemove(term) }),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerLow,
                        border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.History, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Text(term, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { onRemove(term) }, modifier = Modifier.size(44.dp)) {
                                Icon(Icons.Rounded.Close, "Remove $term", tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        SectionLabel("Search in")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Questions", "Articles", "Drugs").forEach { label ->
                FilterPill(label, selected = false) { onScope(label) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourceGroupCard(
    folder: String,
    hits: List<Hit>,
    query: String,
    expanded: Boolean,
    showAll: Boolean,
    onToggle: () -> Unit,
    onToggleShowAll: () -> Unit,
    onOpenQuestion: (String, Int, String) -> Unit,
    onOpenArticle: (String, Int) -> Unit,
    onOpenDrug: (String, Int) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val first = hits.first()
    val (icon, tone) = when (first.kind) {
        Hit.Kind.Article -> Icons.Rounded.MenuBook to Tone.Blue
        Hit.Kind.Drug -> Icons.Rounded.Medication to Tone.Violet
        Hit.Kind.Flashcard -> Icons.Rounded.Style to Tone.Amber
        Hit.Kind.Question -> Icons.Rounded.Quiz to Tone.Teal
    }
    val visible = if (showAll) hits else hits.take(PREVIEW_COUNT)
    HairlineCard(padding = 12.dp) {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onToggle).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconChip(icon, tone, size = 40.dp, radius = 13.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(first.packTitle, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${hits.size} match${if (hits.size == 1) "" else "es"}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            IconButton(onClick = onToggle, modifier = Modifier.size(44.dp)) {
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Collapse" else "Expand", tint = cs.onSurfaceVariant)
            }
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn()) {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visible.forEachIndexed { i, hit ->
                    HitRow(hit = hit, query = query, onClick = {
                        when (hit.kind) {
                            Hit.Kind.Flashcard, Hit.Kind.Question -> onOpenQuestion(hit.folder, hit.id, hit.title)
                            Hit.Kind.Article -> onOpenArticle(hit.folder, hit.id)
                            Hit.Kind.Drug -> onOpenDrug(hit.folder, hit.id)
                        }
                    }, key = "${hit.folder}-${hit.kind}-${hit.id}-$i")
                }
                if (hits.size > PREVIEW_COUNT) {
                    TextButton(onClick = onToggleShowAll, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("Show all ${hits.size}")
                    }
                }
            }
        }
    }
}

@Composable
private fun HitRow(hit: Hit, query: String, onClick: () -> Unit, key: String) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = cs.surfaceContainerHighest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                highlight(hit.title.ifBlank { "Untitled" }, query, cs.primary.fade(0.30f)),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (hit.snippet.isNotBlank()) {
                Text(
                    highlight(hit.snippet, query, cs.primary.fade(0.30f)),
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun highlight(text: String, query: String, bg: androidx.compose.ui.graphics.Color): AnnotatedString {
    val q = query.trim()
    if (q.length < 2) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        val regex = runCatching { Regex(Regex.escape(q), RegexOption.IGNORE_CASE) }.getOrNull() ?: return@buildAnnotatedString
        regex.findAll(text).forEach { m ->
            val start = m.range.first.coerceIn(0, text.length)
            val end = (m.range.last + 1).coerceIn(start, text.length)
            addStyle(SpanStyle(background = bg), start, end)
        }
    }
}

@Composable
private fun LoadingCard(text: String) {
    HairlineCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
