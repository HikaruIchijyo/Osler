package com.osler.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    enum class Kind { Question, Article, Drug }
}

// Short enough to feel instant, long enough that typing fast doesn't start a scan per keystroke.
private const val DEBOUNCE_MS = 90L
// One slow/broken pack must never pin the spinner forever; skip it and keep the other results.
private const val PACK_TIMEOUT_MS = 8_000L

/**
 * Global search across every installed pack: question stems, library articles and drug
 * monographs. Results open the exact item instead of dropping you at the pack's front page.
 *
 * Results are written to state after each pack, so the first answers appear as soon as they are
 * found; a previous result set stays on screen while a newer query is running. Every step is
 * cancellable and logged to the in-app log — a cancelled or failed read can no longer leave the
 * "Searching…" card up forever with nothing in Logs.
 */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenQuestion: (String, Int, String) -> Unit,
    onOpenArticle: (String, Int) -> Unit,
    onOpenDrug: (String, Int) -> Unit,
    root: Boolean = false,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val toast = LocalToast.current
    val repo = remember(context) { PackRepository(context) }
    val historyStore = remember(context) { SearchHistoryStore(context) }
    var query by rememberSaveable { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<CatalogRow>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    // Results are re-derived from the saved query on recreation, so they need no custom saver.
    var results by remember { mutableStateOf<List<Hit>>(emptyList()) }
    // Modules whose full hit list is open. Keyed by folder so a new query keeps the user's choices.
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var ranFor by remember { mutableStateOf("") }
    var historyVersion by remember { mutableIntStateOf(0) }
    val history = remember(historyVersion) { historyStore.all() }

    LaunchedEffect(Unit) {
        AppLog.i("Search", "Search screen opened", "restored=${results.size}")
        runCatching { withContext(Dispatchers.IO) { PackCatalog.rows(context) } }
            .onSuccess { rows = it; AppLog.i("Search", "Catalog loaded", "packs=${it.size}") }
            .onFailure { AppLog.e("Search", "Catalog load failed", it.message.orEmpty(), it) }
    }

    LaunchedEffect(query, rows) {
        val q = query.trim()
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
                for (row in rows) {
                    currentCoroutineContext().ensureActive()
                    val packHits: List<Hit> = try {
                        withTimeout(PACK_TIMEOUT_MS) {
                            when {
                                row.kind == PackKind.QBank || row.kind == PackKind.Flashcards ->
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
                        // A new keystroke cancelled us — let it take over instead of swallowing this.
                        if (!currentCoroutineContext().isActive) throw ce
                        failed++
                        AppLog.w("Search", "Pack search timed out", "q=$q pack=${row.pack.folderName}")
                        emptyList()
                    } catch (t: Throwable) {
                        failed++
                        AppLog.w("Search", "Pack search failed", "q=$q pack=${row.pack.folderName}: ${t.message}", t)
                        emptyList()
                    }
                    out += packHits
                    packsDone++
                    // Publish what we have so results appear pack by pack, not only at the very end.
                    withContext(Dispatchers.Main) { results = out.toList() }
                }
            }
            ranFor = q
            historyStore.add(q)
            historyVersion++
            val ms = SystemClock.elapsedRealtime() - started
            AppLog.i("Search", "Search finished", "q=$q packs=$packsDone failed=$failed hits=${out.size} ms=$ms")
        } catch (ce: CancellationException) {
            AppLog.i("Search", "Search cancelled", "q=$q hits=${out.size}")
            throw ce
        } catch (t: Throwable) {
            AppLog.e("Search", "Search failed", "q=$q: ${t.message}", t)
            toast.show("Search failed")
            ranFor = q
        } finally {
            // Only the run that still owns the effect may clear the spinner; a cancelled one must not
            // reset it for the replacement search that just started.
            if (currentCoroutineContext().isActive) searching = false
        }
    }

    val dockAtTop = com.osler.app.ui.theme.LocalDockTop.current
    val dockInset = com.osler.app.ui.theme.LocalDockInset.current
    val hasDock = dockInset > 0.dp
    // A bar at the top overlays the screen, so the content starts below it (the header adds the
    // status-bar padding itself). A bar at the bottom is handled by the list's content padding,
    // which lets results scroll under the glass; a hidden bar leaves the gesture inset to us.
    val barPad = if (hasDock && dockAtTop) Modifier.padding(top = DockHeight + DockBottomMargin) else Modifier
    val gesturePad = if (!hasDock || dockAtTop) Modifier.navigationBarsPadding() else Modifier
    Column(Modifier.fillMaxSize().then(barPad).then(gesturePad)) {
        if (root) {
            Text(
                "Search",
                Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        } else BackBar("Search", onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = 4.dp,
                bottom = (if (hasDock && !dockAtTop) dockInset else 0.dp) + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Questions, articles, drugs", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton({ query = "" }) {
                            Icon(Icons.Rounded.Close, "Clear search", tint = cs.onSurfaceVariant)
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.outlineVariant,
                        focusedContainerColor = cs.surfaceContainerLow,
                        unfocusedContainerColor = cs.surfaceContainerLow,
                    ),
                )
            }

            when {
                // Keep the last answer set visible while the next query runs — the spinner must
                // never mask results that are already on screen.
                results.isNotEmpty() -> {
                    // One section per module (pack), in the order packs were scanned. Each shows its
                    // best hit first; the rest stay one tap away behind that module's "Show all".
                    results.groupBy { it.folder }.forEach { (folder, hits) ->
                        val open = folder in expanded
                        item(key = "module-$folder") {
                            SectionLabel(
                                text = "${hits.first().packTitle} · ${hits.size} ${if (hits.size == 1) "hit" else "hits"}",
                                modifier = Modifier.padding(top = 8.dp),
                                action = if (hits.size == 1) null else if (open) "Show less" else "Show all (${hits.size})",
                                onAction = {
                                    expanded = if (open) expanded - folder else expanded + folder
                                    AppLog.i("Search", "Module results toggled", "folder=$folder expanded=${!open} hits=${hits.size}")
                                },
                            )
                        }
                        val visible = if (open) hits else hits.take(1)
                        items(visible.size, key = { i -> "hit-$folder-$i" }) { i ->
                            val hit = visible[i]
                            val icon = when (hit.kind) {
                                Hit.Kind.Question -> Icons.Rounded.Quiz
                                Hit.Kind.Article -> Icons.Rounded.MenuBook
                                Hit.Kind.Drug -> Icons.Rounded.Medication
                            }
                            val tone = when (hit.kind) {
                                Hit.Kind.Question -> Tone.Teal
                                Hit.Kind.Article -> Tone.Blue
                                Hit.Kind.Drug -> Tone.Violet
                            }
                            HairlineCard(onClick = {
                                when (hit.kind) {
                                    Hit.Kind.Question -> onOpenQuestion(hit.folder, hit.id, hit.title)
                                    Hit.Kind.Article -> onOpenArticle(hit.folder, hit.id)
                                    Hit.Kind.Drug -> onOpenDrug(hit.folder, hit.id)
                                }
                            }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconChip(icon, tone, size = 40.dp, radius = 13.dp)
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text(hit.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            hit.packTitle + (if (hit.snippet.isNotBlank()) " · ${hit.snippet}" else ""),
                                            Modifier.padding(top = 2.dp),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (searching) {
                        item(key = "refreshing") { LoadingCard("Refreshing…") }
                    }
                }
                searching -> item { LoadingCard("Searching…") }
                query.trim().length < 2 -> item {
                    Column {
                        HairlineCard {
                            Text("Search everything", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Type at least two letters. Osler looks through question stems, library articles and drug monographs in every module you have installed.",
                                Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (history.isNotEmpty()) {
                            SectionLabel(
                                "Recent searches",
                                Modifier.padding(top = 12.dp),
                                action = "Clear",
                                onAction = { historyStore.clear(); historyVersion++ },
                            )
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                history.forEach { term ->
                                    FilterPill(term, selected = false) { query = term }
                                }
                            }
                        }
                    }
                }
                ranFor.isNotEmpty() -> item {
                    HairlineCard { Text("No matches for \"$ranFor\".", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                else -> item {
                    HairlineCard { Text("Search everything", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun LoadingCard(text: String) {
    HairlineCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
