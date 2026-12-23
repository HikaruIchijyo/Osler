package com.osler.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.EditNote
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
import com.osler.app.data.PackRepository
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.data.composeNote
import com.osler.app.data.noteEditorText
import com.osler.app.data.noteImages
import com.osler.app.ui.components.*
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One written note with the pack, topic and item it belongs to. */
private data class NoteEntry(
    val row: CatalogRow,
    val key: String,
    val topic: String,
    val title: String,
    val text: String,
    val tags: List<String>,
)

private val TagPattern = Regex("#([\\p{L}\\p{N}_-]{1,32})")

private fun tagsOf(text: String): List<String> =
    TagPattern.findAll(text).map { it.groupValues[1] }.distinct().toList()

/**
 * Notebook (secondary screen, no dock): every written note grouped by pack → subject or section,
 * searchable by note text, item title, pack or `#tag`. Tap opens the question or article at that
 * note; long-press edits or deletes it.
 */
@Composable
fun NotebookScreen(
    onBack: () -> Unit,
    onOpenQuestion: (folder: String, questionId: Int, title: String) -> Unit,
    onOpenDoc: (folder: String, docId: Int) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val study = remember { StudyStore(context) }
    var version by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }

    var entries by remember(version) { mutableStateOf<List<NoteEntry>?>(null) }
    LaunchedEffect(version) {
        entries = withContext(Dispatchers.IO) {
            val repo = PackRepository(context)
            PackCatalog.rows(context).flatMap { row ->
                val notes = study.notes(row.pack.folderName)
                if (notes.isEmpty()) return@flatMap emptyList()
                val qids = notes.mapNotNull { (key, _) ->
                    if (key.startsWith("q:")) key.removePrefix("q:").toIntOrNull() else null
                }
                val docIds = notes.mapNotNull { (key, _) ->
                    if (key.startsWith("doc:")) key.removePrefix("doc:").toIntOrNull() else null
                }
                val questions = if (qids.isEmpty()) emptyList() else runCatching {
                    repo.questions(row.pack, questionIds = qids)
                }.getOrDefault(emptyList())
                val subjects = row.subjects.associate { it.id to it.name }
                val systems = row.systems.associate { it.id to it.name }
                val byId = questions.associateBy { it.id }
                val docTitles = docIds.associateWith { id ->
                    runCatching { repo.libraryDoc(row.pack, id).title }.getOrDefault("")
                }
                notes.map { (key, text) ->
                    val qid = key.removePrefix("q:").toIntOrNull()
                    val docId = key.removePrefix("doc:").toIntOrNull()
                    val question = if (key.startsWith("q:")) qid?.let { byId[it] } else null
                    val topic = when {
                        question != null -> subjects[question.subjectId] ?: systems[question.systemId] ?: "Questions"
                        key.startsWith("q:") -> "Questions"
                        key.startsWith("doc:") -> "Articles"
                        else -> "Other"
                    }
                    val title = when {
                        question != null -> question.stem.replace('\n', ' ').trim()
                            .ifBlank { question.title }.ifBlank { itemLabel(key) }
                        key.startsWith("doc:") -> docId?.let { docTitles[it] }.orEmpty().ifBlank { itemLabel(key) }
                        else -> itemLabel(key)
                    }
                    NoteEntry(row = row, key = key, topic = topic, title = title, text = text, tags = tagsOf(text))
                }
            }.sortedWith(compareBy({ it.row.pack.title.lowercase() }, { it.topic.lowercase() }, { it.key }))
        }
    }

    val all = entries
    val q = query.trim()
    val shown = remember(all, q) {
        all.orEmpty().filter {
            q.isEmpty() || it.text.contains(q, true) || it.title.contains(q, true) ||
                it.row.pack.title.contains(q, true) || it.topic.contains(q, true) ||
                it.tags.any { tag -> tag.contains(q.removePrefix("#"), true) }
        }
    }

    var menuFor by remember { mutableStateOf<NoteEntry?>(null) }
    var editFor by remember { mutableStateOf<NoteEntry?>(null) }
    var draft by remember { mutableStateOf("") }
    var plainDraft by remember { mutableStateOf("") }
    var confirmDiscard by remember { mutableStateOf(false) }
    var deleteFor by remember { mutableStateOf<NoteEntry?>(null) }
    val rose = LocalOsler.current.tones.rose

    fun currentDraft(): String = composeNote(plainDraft, noteImages(draft), trimText = false)
    val closeEditor: () -> Unit = {
        if (editFor != null && currentDraft().trim() != editFor?.text?.trim()) confirmDiscard = true else editFor = null
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Notebook", onBack)
        if (all == null) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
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
                    placeholder = { Text("Search notes, titles, #tags", style = MaterialTheme.typography.bodyMedium) },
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
            item {
                val packs = all.map { it.row.pack.folderName }.distinct().size
                Text(
                    if (q.isEmpty()) {
                        "${all.size} note${if (all.size == 1) "" else "s"} · $packs pack${if (packs == 1) "" else "s"}"
                    } else {
                        "${shown.size} of ${all.size} notes"
                    },
                    Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
            if (all.isEmpty()) {
                item { NotebookEmpty() }
            } else if (shown.isEmpty()) {
                item {
                    HairlineCard {
                        Text("No note matches “$q”.", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                        Text(
                            "Search checks note text, item titles, pack names and #tags.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
            } else {
                shown.groupBy { it.row.pack.folderName }.forEach { (folder, packNotes) ->
                    val row = packNotes.first().row
                    item(key = "pack-$folder") {
                        SectionHeader("${row.pack.title} · ${packNotes.size}", Modifier.padding(top = 8.dp))
                    }
                    packNotes.groupBy { it.topic }.forEach { (topic, topicNotes) ->
                        item(key = "topic-$folder-$topic") {
                            SectionLabel(topic, Modifier.padding(top = 2.dp))
                        }
                        topicNotes.forEach { entry ->
                            item(key = "note-$folder-${entry.key}") {
                                NoteRow(entry, onClick = {
                                    when {
                                        entry.key.startsWith("q:") -> entry.key.removePrefix("q:").toIntOrNull()?.let {
                                            onOpenQuestion(folder, it, entry.title)
                                        }
                                        entry.key.startsWith("doc:") -> entry.key.removePrefix("doc:").toIntOrNull()?.let {
                                            onOpenDoc(folder, it)
                                        }
                                    }
                                }, onLongClick = { menuFor = entry })
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-press actions: edit or delete this note.
    menuFor?.let { entry ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text("Note") },
            text = {
                NoteDisplay(entry.text, style = MaterialTheme.typography.bodyMedium, maxLines = 6)
            },
            confirmButton = {
                TextButton({ menuFor = null; draft = entry.text; plainDraft = noteEditorText(entry.text); editFor = entry }) { Text("Edit") }
            },
            dismissButton = {
                Row {
                    TextButton({ menuFor = null; deleteFor = entry }) { Text("Delete", color = rose) }
                    TextButton({ menuFor = null }) { Text("Cancel") }
                }
            },
        )
    }

    editFor?.let { entry ->
        BackHandler { closeEditor() }
        AlertDialog(
            onDismissRequest = closeEditor,
            title = { Text("Edit note") },
            text = {
                Column {
                    OutlinedTextField(
                        value = plainDraft,
                        onValueChange = { plainDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 5,
                        placeholder = { Text("Write what matters to you…", style = MaterialTheme.typography.bodyMedium) },
                        shape = RoundedCornerShape(14.dp),
                    )
                    NoteImageControls(composeNote(plainDraft, noteImages(draft), trimText = false), { draft = it }, Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton({
                    study.setNote(entry.row.pack.folderName, entry.key, currentDraft())
                    editFor = null
                    version++
                }) { Text("Save") }
            },
            dismissButton = { TextButton(closeEditor) { Text("Cancel") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("This note has unsaved text. Leaving now drops it.") },
            confirmButton = {
                TextButton({ confirmDiscard = false; editFor = null; draft = ""; plainDraft = "" }) {
                    Text("Discard", color = rose)
                }
            },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text("Keep editing") } },
        )
    }

    deleteFor?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Delete note?") },
            text = { Text("This removes the note from this device. The question or article stays.") },
            confirmButton = {
                TextButton({
                    study.setNote(entry.row.pack.folderName, entry.key, "")
                    deleteFor = null
                    version++
                }) { Text("Delete", color = rose) }
            },
            dismissButton = { TextButton({ deleteFor = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NoteRow(entry: NoteEntry, onClick: () -> Unit, onLongClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(onClick = onClick, onLongClick = onLongClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.Top) {
            IconChip(Icons.Rounded.EditNote, Tone.Violet, size = 38.dp, radius = 13.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    entry.topic,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    entry.title,
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                NoteDisplay(
                    entry.text,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurface,
                    maxLines = 3,
                )
                if (entry.tags.isNotEmpty()) {
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        entry.tags.take(4).forEach { tag ->
                            Text("#$tag", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                        }
                    }
                }
            }
            Icon(
                Icons.Rounded.ChevronRight,
                null,
                Modifier.padding(top = 8.dp).size(20.dp),
                tint = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NotebookEmpty() {
    val cs = MaterialTheme.colorScheme
    HairlineCard(padding = 22.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconChip(Icons.Rounded.EditNote, Tone.Violet, size = 52.dp, radius = 18.dp)
            Text("Nothing written yet", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(
                "Notes you add to a question or article collect here, grouped by pack and topic. Add #tags to find them fast.",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }
    }
}
