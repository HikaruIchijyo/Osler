package com.osler.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class BookmarkEntry(val row: CatalogRow, val key: String, val title: String, val meta: String)

@Composable
fun BookmarksScreen(
    onBack: () -> Unit,
    onOpenQuestion: (String, Int, String) -> Unit,
    onOpenDoc: (String, Int) -> Unit,
    onOpenDrug: (String, Int) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val study = remember { StudyStore(context) }
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val entries by produceState<List<BookmarkEntry>?>(null, revision) {
        value = withContext(Dispatchers.IO) {
            val rows = PackCatalog.rows(context)
            rows.flatMap { row ->
                study.bookmarks(row.pack.folderName).map { key ->
                    val meta = when {
                        key.startsWith("q:") -> "Question · ${row.pack.title}"
                        key.startsWith("doc:") -> "Article · ${row.pack.title}"
                        key.startsWith("drug:") -> "Drug · ${row.pack.title}"
                        key.startsWith("card:") -> "Flashcard · ${row.pack.title}"
                        else -> row.pack.title
                    }
                    val title = when {
                        key.startsWith("doc:") -> key.removePrefix("doc:").toIntOrNull()?.let { id ->
                            runCatching { com.osler.app.data.PackRepository(context).libraryDoc(row.pack, id)?.title }.getOrNull()
                        }?.takeIf { it.isNotBlank() } ?: itemLabel(key)
                        key.startsWith("drug:") -> key.removePrefix("drug:").toIntOrNull()?.let { id ->
                            runCatching { com.osler.app.data.PackRepository(context).drugMonograph(row.pack, id)?.title }.getOrNull()
                        }?.takeIf { it.isNotBlank() } ?: itemLabel(key)
                        else -> itemLabel(key)
                    }
                    BookmarkEntry(row, key, title, meta)
                }
            }.sortedBy { it.title.lowercase() }
        }
    }
    val q = query.trim()
    val filtered = remember(entries, q) {
        (entries ?: emptyList()).filter { q.isBlank() || it.title.contains(q, true) || it.meta.contains(q, true) || it.row.pack.title.contains(q, true) }
    }
    val selected = filtered.firstOrNull { it.row.pack.folderName + "|" + it.key == picked }?.takeIf { q.isBlank() || filtered.contains(it) }
    BackHandler(enabled = selected != null) { picked = null }

    Column(Modifier.fillMaxSize()) {
        BackBar("Bookmarks", onBack)
        if (selected != null) {
            BookmarkDetail(
                entry = selected,
                onOpen = {
                    when {
                        selected.key.startsWith("q:") -> selected.key.removePrefix("q:").toIntOrNull()?.let { onOpenQuestion(selected.row.pack.folderName, it, "Saved question") }
                        selected.key.startsWith("doc:") -> selected.key.removePrefix("doc:").toIntOrNull()?.let { onOpenDoc(selected.row.pack.folderName, it) }
                    }
                },
                onRemove = {
                    study.setBookmarked(selected.row.pack.folderName, selected.key, false)
                    picked = null
                    revision++
                },
            )
            return@Column
        }
        val list = entries
        if (list == null) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary) }
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Search bookmarks", style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear", tint = cs.onSurfaceVariant) } },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.outlineVariant,
                        focusedContainerColor = cs.surfaceContainerLow,
                        unfocusedContainerColor = cs.surfaceContainerLow,
                    ),
                )
            }
            if (filtered.isEmpty()) {
                item {
                    HairlineCard {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            IconChip(Icons.Rounded.Bookmark, Tone.Amber, size = 52.dp, radius = 18.dp)
                            Text(if (q.isNotBlank()) "No matching bookmarks" else "No bookmarks yet", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            Text(if (q.isNotBlank()) "Try a different name or pack." else "Bookmark a question, article, or flashcard to keep it here.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    }
                }
            } else {
                item { SectionLabel("${filtered.size} bookmark${if (filtered.size == 1) "" else "s"}") }
                filtered.forEach { e ->
                    item(key = "bm-${e.row.pack.folderName}-${e.key}") {
                        HairlineCard(onClick = { picked = e.row.pack.folderName + "|" + e.key }, padding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconChip(Icons.Rounded.Bookmark, Tone.Amber, size = 40.dp, radius = 13.dp)
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(e.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(e.meta, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun BookmarkDetail(entry: BookmarkEntry, onOpen: () -> Unit, onRemove: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val toast = LocalToast.current
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HairlineCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconChip(Icons.Rounded.Bookmark, Tone.Amber, size = 44.dp, radius = 14.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Text(entry.meta, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onOpen, shape = RoundedCornerShape(14.dp), enabled = entry.key.startsWith("q:") || entry.key.startsWith("doc:") || entry.key.startsWith("drug:") || entry.key.startsWith("card:")) { Text("Open") }
                OutlinedButton(onClick = { onRemove(); toast.show("Removed bookmark") }, shape = RoundedCornerShape(14.dp)) { Text("Remove") }
            }
        }
    }
}
tartsWith("q:") || entry.key.startsWith("doc:") || entry.key.startsWith("drug:") || entry.key.startsWith("card:")) { Text("Open") }
                OutlinedButton(onClick = { onRemove(); toast.show("Removed bookmark") }, shape = RoundedCornerShape(14.dp)) { Text("Remove") }
            }
        }
    }
}
