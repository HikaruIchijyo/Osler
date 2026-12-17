package com.osler.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.osler.app.data.AppLog
import com.osler.app.data.CatalogRow
import com.osler.app.data.ModuleStore
import com.osler.app.data.PackCache
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.fade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → Modules: all installed packs, switched on/off or deleted. */
@Composable
fun ModulesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Modules", "Modules screen opened") }
    val store = remember { ModuleStore(context) }
    val packStore = remember { PackStore(context) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<CatalogRow>?>(null) }
    var disabled by remember { mutableStateOf(store.disabled()) }
    var revision by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<CatalogRow?>(null) }
    var exporting by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    val pendingSaveFile = remember { mutableStateOf<java.io.File?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val file = pendingSaveFile.value
        if (uri != null && file != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            file.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: error("Could not open destination")
                    }
                    notice = "Saved module to selected folder."
                    AppLog.i("Modules", "Saved module export", file.name)
                }.onFailure {
                    AppLog.e("Modules", "Save export failed", file.name, it)
                    notice = "Save failed: ${it.message ?: "unknown error"}"
                }
                pendingSaveFile.value = null
                exporting = null
            }
        } else {
            if (file != null) notice = "Save cancelled."
            pendingSaveFile.value = null
            exporting = null
        }
    }

    fun exportShare(row: CatalogRow) {
        if (exporting != null) return
        exporting = row.pack.folderName
        scope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) { packStore.exportZip(row.pack) }
                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, row.pack.title)
                    putExtra(Intent.EXTRA_TEXT, "Osler module export: ${row.pack.title}")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = android.content.ClipData.newRawUri(row.pack.title, uri)
                }
                context.startActivity(Intent.createChooser(intent, "Share module").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                notice = "Export ready: ${row.pack.title}"
            }.onFailure {
                AppLog.e("Modules", "Export failed", row.pack.folderName, it)
                notice = "Export failed: ${it.message ?: "unknown error"}"
            }
            exporting = null
        }
    }

    // Save asks which format first; the choice is shown as a dialog in the tree below.
    var saveFormatFor by remember { mutableStateOf<CatalogRow?>(null) }

    fun exportSave(row: CatalogRow) {
        if (exporting != null) return
        saveFormatFor = row
    }

    fun startSave(row: CatalogRow, mingmingStyle: Boolean) {
        saveFormatFor = null
        if (exporting != null) return
        exporting = row.pack.folderName
        scope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) { packStore.exportZip(row.pack, mingmingStyle = mingmingStyle) }
                pendingSaveFile.value = file
                saveLauncher.launch(file.name)
                notice = if (mingmingStyle) "Choose where to save Mingming-style ${row.pack.title}." else "Choose where to save ${row.pack.title}."
            }.onFailure {
                AppLog.e("Modules", "Export for save failed", row.pack.folderName, it)
                notice = "Export failed: ${it.message ?: "unknown error"}"
                pendingSaveFile.value = null
                exporting = null
            }
        }
    }

    LaunchedEffect(revision) {
        rows = withContext(Dispatchers.IO) {
            val catalog = PackCatalog.rows(context)
            // PackCatalog hides disabled packs, so read the installed list for the ones switched off.
            val visible = catalog.associateBy { it.pack.folderName }
            val all = PackStore(context).installedPacks()
            all.map { pack ->
                visible[pack.folderName] ?: CatalogRow(
                    pack = pack,
                    kind = PackKind.Other,
                    total = 0,
                    subjects = emptyList(),
                    systems = emptyList(),
                    done = 0,
                    correct = 0,
                )
            }
        }
    }

    val toDelete = pendingDelete
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete module?") },
            text = { Text("Delete “${toDelete.pack.title}” from this device? This removes its imported files. You can import it again later.") },
            confirmButton = {
                TextButton(onClick = {
                    val folder = toDelete.pack.folderName
                    pendingDelete = null
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            packStore.delete(folder)
                            store.setEnabled(folder, true) // clear disabled entry effect
                            PackCache.clear()
                        }
                        disabled = store.disabled()
                        revision++
                    }
                }) { Text("Delete", color = cs.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    saveFormatFor?.let { row ->
        AlertDialog(
            onDismissRequest = { saveFormatFor = null },
            title = { Text("Save format") },
            text = { Text("Choose the export format for ${row.pack.title}:") },
            confirmButton = { TextButton(onClick = { startSave(row, mingmingStyle = false) }) { Text("Osler pack") } },
            dismissButton = { TextButton(onClick = { startSave(row, mingmingStyle = true) }) { Text("Mingming style") } },
        )
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Modules", onBack)
        val list = rows
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        val shown = list.filter { row ->
            val q = query.trim()
            q.isBlank() || row.pack.title.contains(q, true) || row.pack.id.contains(q, true) || row.pack.type.contains(q, true) || row.pack.publisher.contains(q, true) || row.pack.sourceLabel().contains(q, true)
        }
        val metaStore = remember(context) { com.osler.app.data.PackMetaStore(context) }
        val groups = remember(shown, revision) {
            shown.groupBy { row -> familyOf(row.pack, metaStore.get(row.pack.folderName)) }
                .toSortedMap(java.lang.String.CASE_INSENSITIVE_ORDER)
        }
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HairlineCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconChip(Icons.Rounded.Tune, Tone.Violet, size = 36.dp, radius = 12.dp)
                        Text(
                            "Switch a module off to hide it without deleting files. Export/share makes a MingMing-compatible zip for this module. Delete removes imported files from this device.",
                            Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    singleLine = true,
                    label = { Text("Search modules") },
                    shape = RoundedCornerShape(16.dp)
                )
                notice?.let { Text(it, Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.labelMedium, color = cs.primary) }
            }
            if (list.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Tune, null, Modifier.size(36.dp), tint = cs.onSurfaceVariant)
                        Text("No modules installed", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text("Import a pack to add one.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
            } else if (shown.isEmpty()) {
                item { HairlineCard { Text("No modules match \"$query\".", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) } }
            } else {
                groups.forEach { (group, itemsInGroup) ->
                    val canCollapse = itemsInGroup.size > 1
                    // Groups start collapsed; single-module families show normally (no toggle).
                    val isExpanded = if (canCollapse) (expandedGroups[group] ?: false) else true
                    if (canCollapse) {
                        item(key = "group:$group") {
                            HairlineCard(onClick = { expandedGroups[group] = !isExpanded }, padding = 14.dp) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(group, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                        Text("${itemsInGroup.size} modules", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                    Text(if (isExpanded) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                                }
                            }
                        }
                    }
                    if (isExpanded) {
                        items(itemsInGroup, key = { it.pack.folderName }) { row ->
                            val on = row.pack.folderName !in disabled
                            ModuleRow(
                                row = row,
                                enabled = on,
                                exporting = exporting == row.pack.folderName,
                                onToggle = {
                                    val next = !on
                                    store.setEnabled(row.pack.folderName, next)
                                    disabled = store.disabled()
                                    revision++
                                },
                                onExportShare = { exportShare(row) },
                                onExportSave = { exportSave(row) },
                                onDelete = { pendingDelete = row }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleRow(row: CatalogRow, enabled: Boolean, exporting: Boolean, onToggle: () -> Unit, onExportShare: () -> Unit, onExportSave: () -> Unit, onDelete: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tone = when (row.kind) {
        PackKind.QBank -> Tone.Teal
        PackKind.Flashcards -> Tone.Violet
        PackKind.Library -> Tone.Blue
        PackKind.Other -> Tone.Amber
    }
    val icon = when (row.kind) {
        PackKind.QBank -> Icons.Rounded.MenuBook
        PackKind.Flashcards -> Icons.Rounded.School
        else -> Icons.Rounded.Tune
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (enabled) cs.outlineVariant else cs.outlineVariant.fade(.5f)),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(icon, tone, size = 38.dp, radius = 12.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    row.pack.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) cs.onSurface else cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when (row.kind) {
                        PackKind.QBank -> "${"%,d".format(row.total)} questions"
                        PackKind.Flashcards -> "Flashcards"
                        PackKind.Library -> "Library"
                        PackKind.Other -> row.pack.type.ifBlank { "Pack" }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onExportSave, enabled = !exporting) {
                Icon(Icons.Rounded.SaveAlt, contentDescription = "Save module to folder", tint = cs.primary)
            }
            IconButton(onClick = onExportShare, enabled = !exporting) {
                if (exporting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Share, contentDescription = "Share module", tint = cs.primary)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete module", tint = cs.error.copy(alpha = 0.85f))
            }
            Switch(checked = enabled, onCheckedChange = { onToggle() })
        }
    }
}
