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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.osler.app.data.AppLog
import com.osler.app.data.CatalogRow
import com.osler.app.data.displayTitle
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
import java.io.File
import java.util.Locale

/** Human-size label for an installed pack's files, using decimal-free binary multiples. */
private fun moduleSizeLabel(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
}

/** One consistent icon + decorative tone per family, chosen from the family name. */
private fun familyVisual(family: String): Pair<androidx.compose.ui.graphics.vector.ImageVector, Tone> {
    val icons = listOf(
        Icons.Rounded.MenuBook, Icons.Rounded.School, Icons.Rounded.Quiz,
        Icons.Rounded.MedicalInformation, Icons.Rounded.Style, Icons.Rounded.Archive,
    )
    val tones = listOf(Tone.Blue, Tone.Violet, Tone.Teal, Tone.Green, Tone.Amber, Tone.Rose)
    val index = family.fold(0) { acc, c -> acc + c.code } % icons.size
    return icons[index] to tones[index]
}

/** Settings → Modules: all installed packs, switched on/off or deleted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesScreen(onBack: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val toast = LocalToast.current
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Modules", "Modules screen opened") }
    val store = remember { ModuleStore(context) }
    val packStore = remember { PackStore(context) }
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<CatalogRow>?>(null) }
    val sizeCache = remember { mutableStateMapOf<String, Long>() }
    var sizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var disabled by remember { mutableStateOf(store.disabled()) }
    // Rows/pack list revision. Bumped by rescan and delete/install-side changes.
    var dataRevision by remember { mutableIntStateOf(0) }
    // Size revision. Bumped only when on-disk contents may have changed (rescan/delete),
    // so toggling a module never triggers a filesystem walk.
    var sizeRevision by remember { mutableIntStateOf(0) }
    var sizeForce by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<CatalogRow?>(null) }
    var exporting by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }
    var hiddenExpanded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<CatalogRow?>(null) }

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
                    toast.show("Saved to folder"); notice = null
                    AppLog.i("Modules", "Saved module export", file.name)
                }.onFailure {
                    AppLog.e("Modules", "Save export failed", file.name, it)
                    toast.show("Save failed"); notice = null
                }
                pendingSaveFile.value = null
                exporting = null
            }
        } else {
            if (file != null) toast.show("Save cancelled"); notice = null
            pendingSaveFile.value = null
            exporting = null
        }
    }

    // Share asks which format first, exactly like Save does.
    var shareFormatFor by remember { mutableStateOf<CatalogRow?>(null) }
    var metadataFor by remember { mutableStateOf<CatalogRow?>(null) }

    fun exportShare(row: CatalogRow) {
        if (exporting != null) return
        shareFormatFor = row
    }

    fun startShare(row: CatalogRow, mingmingStyle: Boolean) {
        shareFormatFor = null
        if (exporting != null) return
        exporting = row.pack.folderName
        scope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) { packStore.exportZip(row.pack, mingmingStyle = mingmingStyle) }
                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                val label = if (mingmingStyle) "Osler MingMing-style module export: " else "Osler module export: "
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, row.pack.title)
                    putExtra(Intent.EXTRA_TEXT, label + row.pack.title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    clipData = android.content.ClipData.newRawUri(row.pack.title, uri)
                }
                context.startActivity(Intent.createChooser(intent, "Share module").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                toast.show("Export ready"); notice = null
                AppLog.i("Modules", "Shared module export", "${file.name} mingming=$mingmingStyle")
            }.onFailure {
                AppLog.e("Modules", "Export failed", row.pack.folderName, it)
                toast.show("Export failed") ; notice = null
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
                toast.show(if (mingmingStyle) "Choose folder for MingMing export" else "Choose folder to save") ; notice = null
            }.onFailure {
                AppLog.e("Modules", "Export for save failed", row.pack.folderName, it)
                toast.show("Export failed") ; notice = null
                pendingSaveFile.value = null
                exporting = null
            }
        }
    }

    LaunchedEffect(dataRevision) {
        val scanned = withContext(Dispatchers.IO) {
            val catalog = PackCatalog.rows(context)
            // PackCatalog hides disabled packs, so read the installed list for the ones switched off.
            val visible = catalog.associateBy { it.pack.folderName }
            val all = packStore.installedPacks()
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
        rows = scanned
        AppLog.d("Modules", "Scanned ${scanned.size} installed modules")
    }

    // Refresh when returning to this screen (e.g. after importing a module). Catalog is
    // rescanned, but sizes are only walked for folders not already cached.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var seenResume by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        // If already resumed when this effect registers, ON_RESUME won't fire for the initial
        // entry, so the next one is a genuine return (e.g. from Import).
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            seenResume = true
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                if (seenResume) dataRevision++ else seenResume = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Measure on-disk sizes off the main thread. Cached per folder so ordinary recompositions
    // and enable/disable toggles don't re-walk the filesystem. A real rescan (or delete) forces
    // a fresh walk; otherwise only never-measured folders are measured.
    LaunchedEffect(rows, sizeRevision) {
        val snapshot = rows ?: return@LaunchedEffect
        val force = sizeForce
        if (force) sizeForce = false
        val measured = withContext(Dispatchers.IO) {
            val out = LinkedHashMap<String, Long>()
            snapshot.forEach { row ->
                val folder = row.pack.folderName
                val cached = if (force) null else sizeCache[folder]
                val bytes = cached ?: run {
                    val dir = File(packStore.root, folder)
                    runCatching { dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } }.getOrDefault(0L)
                }
                out[folder] = bytes
            }
            out
        }
        // Drop entries for packs no longer installed.
        val live = measured.keys
        sizeCache.keys.toList().forEach { if (it !in live) sizeCache.remove(it) }
        measured.forEach { (k, v) -> sizeCache[k] = v }
        sizes = measured
        AppLog.d("Modules", "Measured sizes for ${measured.size} modules (force=$force)")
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
                        sizeCache.remove(folder)
                        // Delete changes what's on disk and which packs exist.
                        dataRevision++
                        sizeRevision++
                        sizeForce = true
                        toast.show("Module deleted")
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

    shareFormatFor?.let { row ->
        AlertDialog(
            onDismissRequest = { shareFormatFor = null },
            title = { Text("Share format") },
            text = { Text("Choose the export format for ${row.pack.title}:") },
            confirmButton = { TextButton(onClick = { startShare(row, mingmingStyle = false) }) { Text("Osler pack") } },
            dismissButton = { TextButton(onClick = { startShare(row, mingmingStyle = true) }) { Text("Mingming style") } },
        )
    }

    metadataFor?.let { row ->
        val p = row.pack
        AlertDialog(
            onDismissRequest = { metadataFor = null },
            title = { Text("Module metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetadataLine("Title", p.title)
                    MetadataLine("Folder", p.folderName)
                    MetadataLine("ID", p.id)
                    MetadataLine("Type", p.type)
                    MetadataLine("Version", p.version)
                    MetadataLine("Installed", p.installedAt)
                    MetadataLine("DB", p.dbName)
                    MetadataLine("Publisher", p.publisher)
                    MetadataLine("Source", p.source)
                    MetadataLine("Tags", p.tags.joinToString(", "))
                    MetadataLine("Description", p.description)
                }
            },
            confirmButton = { TextButton(onClick = { metadataFor = null }) { Text("Close") } },
        )
    }

    val selectedRow = selected
    if (selectedRow != null) {
        val on = selectedRow.pack.folderName !in disabled
        val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = sheetState,
            containerColor = cs.surfaceContainerHigh.copy(alpha = 0.96f),
            contentColor = cs.onSurface,
            scrimColor = cs.scrim.copy(alpha = 0.32f),
            tonalElevation = 0.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(selectedRow.pack.displayTitle(), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    when (selectedRow.kind) {
                        PackKind.QBank -> "${"%,d".format(selectedRow.total)} questions · ${if (on) "Enabled" else "Disabled"}"
                        PackKind.Flashcards -> "Flashcards · ${if (on) "Enabled" else "Disabled"}"
                        PackKind.Library -> "Library · ${if (on) "Enabled" else "Disabled"}"
                        PackKind.Other -> "${selectedRow.pack.type.ifBlank { "Pack" }} · ${if (on) "Enabled" else "Disabled"}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Enabled", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                    Switch(checked = on, onCheckedChange = {
                        val next = !on
                        store.setEnabled(selectedRow.pack.folderName, next)
                        disabled = store.disabled()
                        // Toggle only flips visibility; no filesystem walk and no catalog rescan needed.
                        toast.show(if (next) "Module enabled" else "Module disabled")
                        AppLog.i("Modules", "Module toggled", "${selectedRow.pack.folderName} enabled=$next")
                    })
                }
                HorizontalDivider(color = cs.outlineVariant)
                ModuleActionRow("Metadata", Icons.Rounded.Info, cs.primary) {
                    metadataFor = selectedRow; selected = null
                }
                ModuleActionRow("Share module", Icons.Rounded.Share, cs.primary, loading = exporting == selectedRow.pack.folderName) {
                    val row = selectedRow; selected = null; exportShare(row)
                }
                ModuleActionRow("Save to folder", Icons.Rounded.SaveAlt, cs.primary, loading = exporting == selectedRow.pack.folderName) {
                    val row = selectedRow; selected = null; exportSave(row)
                }
                ModuleActionRow("Delete module", Icons.Rounded.DeleteOutline, cs.error) {
                    pendingDelete = selectedRow; selected = null
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackBar("Modules", onBack, trailing = {
            RoundIconButton(Icons.Rounded.Replay, "Rescan modules", onClick = {
                // Manual rescan = fresh catalog + fresh on-disk measurement.
                dataRevision++
                sizeRevision++
                sizeForce = true
                toast.show("Modules rescanned")
                AppLog.d("Modules", "Manual rescan requested")
            })
        })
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
        // Read per-pack meta once per data refresh (not per recomposition / per row walk).
        val metas = remember(list, dataRevision) {
            list.associate { row -> row.pack.folderName to metaStore.get(row.pack.folderName) }
        }
        // Disabled packs are kept installed but collapsed into a disclosure, like search-only data
        // in the reference design: nothing is deleted, and re-enabling stays one tap away.
        val (shownOn, shownOff) = shown.partition { it.pack.folderName !in disabled }
        val groups = remember(shownOn, metas) {
            shownOn.groupBy { row -> familyOf(row.pack, metas[row.pack.folderName]) }
                .toSortedMap(java.lang.String.CASE_INSENSITIVE_ORDER)
        }
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary") {
                val active = list.filter { it.pack.folderName !in disabled }
                val hidden = list.size - active.size
                val totalBytes = list.sumOf { sizes[it.pack.folderName] ?: 0L }
                HairlineCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconChip(
                            if (list.isEmpty()) Icons.Rounded.Folder else Icons.Rounded.Style,
                            if (list.isEmpty()) Tone.Amber else Tone.Green,
                            size = 44.dp,
                        )
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                if (list.isEmpty()) "No content installed" else "${
                                    active.size
                                } module${if (active.size == 1) "" else "s"} · ${moduleSizeLabel(totalBytes)}",
                                style = MaterialTheme.typography.titleMedium,
                                color = cs.onSurface,
                            )
                            Text(
                                if (list.isEmpty()) "The app ships no medical data" else
                                    if (hidden == 0) "On this device · ${sizes.size} measured folder${if (sizes.size == 1) "" else "s"}"
                                    else "$hidden hidden · switched off, not shown elsewhere",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
                PillButton(
                    "Import a module",
                    onImport,
                    Modifier.fillMaxWidth().padding(top = 10.dp),
                    filled = false,
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    singleLine = true,
                    label = { Text("Search modules") },
                    shape = RoundedCornerShape(16.dp)
                )
                // feedback shown via toast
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
                    val (groupIcon, groupTone) = familyVisual(group)
                    val groupBytes = itemsInGroup.sumOf { sizes[it.pack.folderName] ?: 0L }
                    if (canCollapse) {
                        item(key = "group:$group") {
                            HairlineCard(onClick = { expandedGroups[group] = !isExpanded }, padding = 14.dp) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconChip(groupIcon, groupTone, size = 40.dp)
                                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                        Text(group, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${itemsInGroup.size} module${if (itemsInGroup.size == 1) "" else "s"} · ${moduleSizeLabel(groupBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                        )
                                    }
                                    Text(if (isExpanded) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                                }
                            }
                        }
                    }
                    if (isExpanded) {
                        items(itemsInGroup, key = { it.pack.folderName }) { row ->
                            ModuleRow(
                                row = row,
                                enabled = true,
                                bytes = sizes[row.pack.folderName] ?: 0L,
                                exporting = exporting == row.pack.folderName,
                                onClick = { selected = row },
                            )
                        }
                    }
                }
                if (shownOff.isNotEmpty()) {
                    item(key = "hidden") {
                        val hiddenBytes = shownOff.sumOf { sizes[it.pack.folderName] ?: 0L }
                        HairlineCard(onClick = { hiddenExpanded = !hiddenExpanded }, padding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconChip(Icons.Rounded.Archive, Tone.Amber, size = 40.dp)
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text("Hidden modules (${shownOff.size})", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                    Text(
                                        "Switched off · ${moduleSizeLabel(hiddenBytes)} · tap to ${if (hiddenExpanded) "hide" else "show"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    if (hiddenExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    null, Modifier.size(20.dp), tint = cs.onSurfaceVariant,
                                )
                            }
                            if (hiddenExpanded) {
                                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = cs.outlineVariant)
                                Text(
                                    "Hidden packs stay on this device but do not appear in Shelf, QBank or Search.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                                shownOff.forEach { row ->
                                    Box(Modifier.padding(top = 8.dp)) {
                                        ModuleRow(
                                            row = row,
                                            enabled = false,
                                            bytes = sizes[row.pack.folderName] ?: 0L,
                                            exporting = exporting == row.pack.folderName,
                                            onClick = { selected = row },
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

@Composable
private fun ModuleActionRow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, loading: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(icon, null, tint = tint)
            Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
        }
    }
}

@Composable
private fun MetadataLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun ModuleRow(row: CatalogRow, enabled: Boolean, bytes: Long, exporting: Boolean, onClick: () -> Unit) {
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
    HairlineCard(onClick = onClick, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
                Text(
                    listOf(row.pack.id.ifBlank { row.pack.folderName }, moduleSizeLabel(bytes))
                        .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (exporting) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(if (enabled) "On" else "Off", style = MaterialTheme.typography.labelMedium, color = if (enabled) cs.primary else cs.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Open module", Modifier.padding(start = 6.dp).size(18.dp), tint = cs.onSurfaceVariant)
        }
    }
}
