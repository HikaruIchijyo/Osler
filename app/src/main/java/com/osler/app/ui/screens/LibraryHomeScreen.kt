package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val CoverTones = listOf(Tone.Teal, Tone.Violet, Tone.Blue, Tone.Rose, Tone.Green, Tone.Amber)

/**
 * Library tab: reference books as covers, flashcard decks, and shortcuts to your highlights and
 * notes. Opening a book goes to its table of contents; a deck goes straight to the cards.
 */
@Composable
fun LibraryHomeScreen(
    onOpenPack: (CatalogRow) -> Unit,
    onReview: (Int) -> Unit,
    onNotebook: () -> Unit,
    onImport: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val rows by produceState<List<CatalogRow>?>(null) { value = withContext(Dispatchers.IO) { PackCatalog.rows(context) } }
    val list = rows
    var query by rememberSaveable { mutableStateOf("") }
    val books = list.orEmpty().filter { it.kind == PackKind.Library && isPdfEpub(context, it) }
        .filter { query.isBlank() || it.pack.title.contains(query, true) || it.pack.sourceLabel().contains(query, true) || it.pack.id.contains(query, true) }
    val decks = emptyList<CatalogRow>() // Library tab is for PDF/EPUB books only.

    TopLevelScreen("Library", subtitle = "PDF and EPUB books") {
        if (list == null) {
            item { Box(Modifier.fillMaxWidth().padding(top = 56.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp) } }
            return@TopLevelScreen
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search books") },
                shape = RoundedCornerShape(16.dp)
            )
        }
        item {
            if (LocalOsler.current.oslerUi) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CategoryTile("Saved", null, 0, Icons.Rounded.Bookmark) { onReview(1) }
                    CategoryTile("Highlights", null, 2, Icons.Rounded.Highlight) { onReview(2) }
                    CategoryTile("Notes", null, 3, Icons.Rounded.EditNote, onNotebook)
                }
            } else
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LibTile(Icons.Rounded.Bookmark, "Saved", Modifier.weight(1f)) { onReview(1) }
                LibTile(Icons.Rounded.Highlight, "Highlights", Modifier.weight(1f)) { onReview(2) }
                LibTile(Icons.Rounded.EditNote, "Notes", Modifier.weight(1f), onNotebook)
            }
        }
        if (books.isEmpty() && decks.isEmpty()) {
            item {
                HairlineCard(padding = 22.dp) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No books yet", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text("Import a PDF or EPUB pack to fill this shelf.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        PillButton("Import a pack", onImport, Modifier.fillMaxWidth().padding(top = 16.dp))
                    }
                }
            }
            return@TopLevelScreen
        }
        if (books.isNotEmpty()) {
            item { SectionHeader("Books · ${books.size}", Modifier.padding(top = 8.dp)) }
            books.chunked(2).forEach { pair ->
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { Cover(it, Modifier.weight(1f)) { onOpenPack(it) } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (decks.isNotEmpty()) {
            item { SectionHeader("Flashcards · ${decks.size}", Modifier.padding(top = 8.dp)) }
            decks.forEach { d ->
                item {
                    HairlineCard(onClick = { onOpenPack(d) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.Rounded.Style, CoverTones[(d.pack.folderName.hashCode() and Int.MAX_VALUE) % CoverTones.size])
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text(d.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${"%,d".format(d.total)} cards", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick, padding = 12.dp) {
        Icon(icon, null, tint = cs.primary)
        Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
    }
}

@Composable
private fun Cover(row: CatalogRow, modifier: Modifier, onClick: () -> Unit) {
    // A book cover is an identity element, so it is the one place a per-book colour is used.
    val fg = LocalOsler.current.tones.of(CoverTones[(row.pack.folderName.hashCode() and Int.MAX_VALUE) % CoverTones.size])
    Box(
        modifier.aspectRatio(.78f).clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(fg, fg.copy(alpha = .55f).compositeOverBlack())))
            .clickable(onClick = onClick).padding(14.dp),
        Alignment.BottomStart,
    ) {
        Text(row.pack.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

private fun Color.compositeOverBlack(): Color = this.compositeOver(Color.Black)

private fun isPdfEpub(context: android.content.Context, row: CatalogRow): Boolean {
    val store = PackStore(context)
    val dir = java.io.File(store.root, row.pack.folderName)
    if (!dir.isDirectory) return false
    val type = row.pack.type.lowercase()
    if (type == "pdf" || type == "epub" || type == "book") return true
    // DB-backed clinical libraries (VisualDX/Micromedex/Lexi) are not PDF/EPUB books.
    val hasDb = row.pack.dbName.endsWith(".db", true) || row.pack.dbName.endsWith(".sqlite", true) ||
        dir.listFiles()?.any { it.isFile && (it.name.endsWith(".db", true) || it.name.endsWith(".sqlite", true)) } == true
    if (hasDb) return false
    return dir.walkTopDown().maxDepth(3).any { it.isFile && (it.name.endsWith(".pdf", true) || it.name.endsWith(".epub", true)) }
}
