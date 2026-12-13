package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.PackRepository
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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

/**
 * Global search across every installed pack: question stems, library articles and drug
 * monographs. Results open the exact item instead of dropping you at the pack's front page.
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
    var query by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<CatalogRow>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Hit>>(emptyList()) }
    var ranFor by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        rows = withContext(Dispatchers.IO) { PackCatalog.rows(context) }
    }

    LaunchedEffect(query, rows) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList(); ranFor = ""; searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(280)
        val found = withContext(Dispatchers.IO) {
            val repo = PackRepository(context)
            val out = mutableListOf<Hit>()
            rows.forEach { row ->
                when {
                    row.kind == PackKind.QBank || row.kind == PackKind.Flashcards -> {
                        repo.searchQuestions(row.pack, q, limit = 15).forEach { hit ->
                            out += Hit(
                                row.pack.folderName, row.pack.title, hit.id,
                                hit.title.ifBlank { "Question ${hit.id}" },
                                hit.stem.take(180), Hit.Kind.Question,
                            )
                        }
                    }
                    row.kind == PackKind.Library -> {
                        if (repo.isLexiDatabase(row.pack)) {
                            repo.searchDrugs(row.pack, q, limit = 15).forEach { drug ->
                                out += Hit(row.pack.folderName, row.pack.title, drug.id, drug.title, "Drug monograph", Hit.Kind.Drug)
                            }
                        } else {
                            repo.searchLibrary(row.pack, q).take(15).forEach { doc ->
                                out += Hit(row.pack.folderName, row.pack.title, doc.id, doc.title, doc.body.take(160), Hit.Kind.Article)
                            }
                        }
                    }
                }
            }
            out
        }
        results = found
        ranFor = q
        searching = false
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
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextField(
                            query,
                            { query = it },
                            Modifier.weight(1f),
                            placeholder = { Text("Questions, articles, drugs") },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            ),
                        )
                        if (query.isNotEmpty()) {
                            RoundIconButton(Icons.Rounded.Close, "Clear", { query = "" })
                        }
                    }
                }
            }

            when {
                searching -> item { LoadingCard("Searching…") }
                query.trim().length < 2 -> item {
                    HairlineCard {
                        Text("Search everything", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Type at least two letters. Osler looks through question stems, library articles and drug monographs in every module you have installed.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                results.isEmpty() && ranFor.isNotEmpty() -> item {
                    HairlineCard { Text("No matches for \"$ranFor\".", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                else -> {
                    val groups = listOf(
                        Hit.Kind.Question to "Questions",
                        Hit.Kind.Article to "Articles",
                        Hit.Kind.Drug to "Drugs",
                    )
                    groups.forEach { (kind, label) ->
                        val inGroup = results.filter { it.kind == kind }
                        if (inGroup.isNotEmpty()) {
                            item { SectionLabel(label, Modifier.padding(top = 8.dp)) }
                            items(inGroup.size) { i ->
                                val hit = inGroup[i]
                                val icon = when (kind) {
                                    Hit.Kind.Question -> Icons.Rounded.Quiz
                                    Hit.Kind.Article -> Icons.AutoMirrored.Rounded.MenuBook
                                    Hit.Kind.Drug -> Icons.Rounded.Medication
                                }
                                val tone = when (kind) {
                                    Hit.Kind.Question -> Tone.Teal
                                    Hit.Kind.Article -> Tone.Blue
                                    Hit.Kind.Drug -> Tone.Violet
                                }
                                HairlineCard(onClick = {
                                    when (kind) {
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
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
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
