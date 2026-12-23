package com.osler.app.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.AlreadyInstalledException
import com.osler.app.data.ImportProgress
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackInfo
import com.osler.app.data.PackKind
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.data.formatBytes
import com.osler.app.ui.components.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class Step { Pick, Importing, Done, Error }

/** One file's outcome, kept for the summary after a batch import. */
private data class ImportOutcome(
    val name: String,
    val pack: PackInfo?,
    val questions: Int,
    val error: String?,
    val uri: Uri? = null,
    /** The pack was already on this device and was left untouched. */
    val duplicate: PackInfo? = null,
    val sizeBytes: Long = -1L,
    val elapsedMs: Long = 0L,
    val files: Int = 0,
    val log: List<String> = emptyList(),
    val sameFamilyIncoming: PackInfo? = null,
    val sameFamilyExisting: List<PackInfo> = emptyList(),
    val groupLabelOverride: String? = null,
) {
    val ok: Boolean get() = pack != null
    val skippedDuplicate: Boolean get() = duplicate != null
    val needsFamilyChoice: Boolean get() = sameFamilyIncoming != null
}

/** Import flow: picker -> import -> done. Secondary screens, no dock. Accepts several files at once. */
@Composable
fun ImportScreen(
    initialUris: List<Uri> = emptyList(),
    onBack: () -> Unit,
    onOpenQBank: () -> Unit,
    onOpenLibrary: () -> Unit = onBack,
    onOpenShelf: () -> Unit = onBack,
    onOpenMore: () -> Unit = onBack,
    onOpenPack: (String) -> Unit = {},
    onOpenVisualDx: (String) -> Unit = {},
    onOpenDrugs: (String) -> Unit = onOpenPack,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Import", "Import screen opened", "initialUris=${initialUris.size}") }
    var step by remember { mutableStateOf(Step.Pick) }
    var outcomes by remember { mutableStateOf<List<ImportOutcome>>(emptyList()) }
    var errorMessage by remember { mutableStateOf("") }
    var total by remember { mutableIntStateOf(0) }
    var index by remember { mutableIntStateOf(0) }
    var currentName by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(ImportProgress()) }
    var pendingUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var importBusy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun displayName(uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "pack"

    fun sizeOf(uri: Uri): Long =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else -1L
            }
        }.getOrNull() ?: -1L

    fun startImport(
        uris: List<Uri>,
        replace: Boolean = false,
        installAsSeparateCopy: Boolean = false,
        allowSameFamily: Boolean = false,
        groupLabelOverride: String? = null,
        mergeExisting: Boolean = false,
    ) {
        val picks = uris.distinct()
        if (picks.isEmpty() || importBusy) return
        importBusy = true
        step = Step.Importing
        val prior = if (mergeExisting) outcomes else emptyList()
        val carryPending = if (mergeExisting) pendingUris.filterNot { p -> picks.any { it.toString() == p.toString() } } else emptyList()
        if (!mergeExisting) {
            outcomes = emptyList()
            pendingUris = emptyList()
        } else {
            outcomes = prior
            pendingUris = emptyList()
        }
        total = picks.size
        index = 0
        currentName = ""
        errorMessage = ""
        progress = ImportProgress()
        com.osler.app.data.AppLog.i("Import", "Starting import", "count=${picks.size} replace=$replace separate=$installAsSeparateCopy allowSameFamily=$allowSameFamily group=$groupLabelOverride merge=$mergeExisting")
        scope.launch {
            try {
            val results = mutableListOf<ImportOutcome>()
            for ((i, uri) in picks.withIndex()) {
                index = i
                val name = displayName(uri)
                val fileSize = sizeOf(uri)
                currentName = name
                progress = ImportProgress(phase = "Opening", totalBytes = fileSize, log = listOf("[0s] Selected $name" + if (fileSize > 0) " (${formatBytes(fileSize)})" else ""))
                com.osler.app.data.AppLog.i("Import", "Importing file", "index=${i + 1}/$total name=$name bytes=$fileSize uri=$uri")
                val outcome = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = try {
                            context.contentResolver.openInputStream(uri)
                        } catch (se: SecurityException) {
                            com.osler.app.data.AppLog.e("Import", "Cannot open URI", "name=$name uri=$uri", se)
                            null
                        } ?: error("The file could not be opened. If you used \"Open with\", try importing from inside Osler (Home/More → Import) so the file picker can grant access.")
                        input.use {
                            PackStore(context).importZip(
                                it,
                                replace = replace,
                                totalBytes = fileSize,
                                onProgress = { p -> progress = p },
                                installAsSeparateCopy = installAsSeparateCopy,
                                allowSameFamily = allowSameFamily,
                            )
                        }
                    }
                }
                val pack = outcome.getOrNull()
                if (pack != null) {
                    if (!groupLabelOverride.isNullOrBlank()) {
                        withContext(Dispatchers.IO) {
                            val ms = com.osler.app.data.PackMetaStore(context)
                            val m = ms.get(pack.folderName)
                            ms.set(pack.folderName, m.copy(group = groupLabelOverride.trim()))
                        }
                    }
                    val counts = withContext(Dispatchers.IO) {
                        PackCatalog.row(context, pack.folderName)?.total
                            ?: PackRepository(context).questionCount(pack)
                    }
                    withContext(Dispatchers.IO) { runCatching { com.osler.app.data.ModuleSearchIndexer.indexPack(context, pack) } }
                    com.osler.app.data.AppLog.i("Import", "Imported pack", "name=$name id=${pack.id} folder=${pack.folderName} title=${pack.title} type=${pack.type} questions=$counts group=$groupLabelOverride")
                    results += ImportOutcome(
                        name = name,
                        pack = pack,
                        questions = counts,
                        error = null,
                        sizeBytes = fileSize,
                        elapsedMs = progress.elapsedMs,
                        files = progress.filesDone,
                        log = progress.log,
                        groupLabelOverride = groupLabelOverride,
                    )
                } else {
                    val failure = outcome.exceptionOrNull()
                    when (failure) {
                        is AlreadyInstalledException -> com.osler.app.data.AppLog.w("Import", "Same ID already installed", "name=$name existing=${failure.pack.folderName} id=${failure.pack.id} v=${failure.pack.version}")
                        is com.osler.app.data.SameFamilyException -> com.osler.app.data.AppLog.w("Import", "Same family conflict", "name=$name incoming=${failure.incoming.id}/${failure.incoming.title} existing=${failure.existing.joinToString { it.folderName + ":" + it.id }}")
                        else -> com.osler.app.data.AppLog.e("Import", "Import failed", "name=$name uri=$uri", failure)
                    }
                    results += when (failure) {
                        is AlreadyInstalledException -> ImportOutcome(name, null, 0, null, uri, failure.pack, sizeBytes = fileSize, elapsedMs = progress.elapsedMs, files = progress.filesDone, log = progress.log)
                        is com.osler.app.data.SameFamilyException -> ImportOutcome(
                            name, null, 0, null, uri,
                            sizeBytes = fileSize, elapsedMs = progress.elapsedMs, files = progress.filesDone, log = progress.log,
                            sameFamilyIncoming = failure.incoming, sameFamilyExisting = failure.existing,
                        )
                        else -> ImportOutcome(name, null, 0, failure?.message ?: "The file couldn't be read as a pack.", uri, sizeBytes = fileSize, elapsedMs = progress.elapsedMs, files = progress.filesDone, log = progress.log + "[!] ${failure?.message ?: "Import failed"}")
                    }
                }
                val mergedNow = if (mergeExisting) {
                    val byUri = (prior + results).associateBy { it.uri?.toString().orEmpty() }
                    (prior.map { byUri[it.uri?.toString().orEmpty()] ?: it } + results.filter { r -> prior.none { it.uri?.toString() == r.uri?.toString() } })
                } else {
                    results.toList()
                }
                outcomes = mergedNow
                index = i + 1
                val lastOutcome = results.lastOrNull()
                val needsChoiceNow = lastOutcome?.skippedDuplicate == true || lastOutcome?.needsFamilyChoice == true
                val hasMore = i < picks.lastIndex
                if (needsChoiceNow && hasMore) {
                    pendingUris = picks.drop(i + 1) + carryPending
                    com.osler.app.data.AppLog.i("Import", "Paused batch for user choice", "remaining=${pendingUris.size} name=$name")
                    step = Step.Done
                    return@launch
                }
                if (needsChoiceNow && !hasMore) {
                    // keep carryPending so user can resolve this then continue previous remainder
                    pendingUris = carryPending
                }
            }
            if (results.any { it.ok }) com.osler.app.data.PackCache.clear()
            val merged = if (mergeExisting && prior.isNotEmpty()) {
                val byUri = results.associateBy { it.uri?.toString().orEmpty() }
                prior.map { p -> byUri[p.uri?.toString().orEmpty()] ?: p } + results.filter { r -> prior.none { it.uri?.toString() == r.uri?.toString() } }
            } else results
            outcomes = merged
            pendingUris = carryPending
            if (merged.none { it.ok } && merged.none { it.skippedDuplicate } && merged.none { it.needsFamilyChoice }) {
                errorMessage = merged.firstOrNull()?.error ?: "The files couldn't be read as packs."
                step = Step.Error
            } else {
                step = Step.Done
            }
            com.osler.app.data.AppLog.i("Import", "Import batch finished", "ok=${merged.count { it.ok }} dup=${merged.count { it.skippedDuplicate }} family=${merged.count { it.needsFamilyChoice }} failed=${merged.count { !it.ok && !it.skippedDuplicate && !it.needsFamilyChoice }}")
            } finally {
                importBusy = false
            }
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        startImport(uris)
    }

    LaunchedEffect(initialUris) {
        if (initialUris.isNotEmpty()) startImport(initialUris)
    }
    Column(Modifier.fillMaxSize()) {
        BackBar("Import", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
            when (step) {
                Step.Pick -> Picker { launcher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")) }
                Step.Importing -> Importing(index, total, currentName, progress)
                Step.Done -> Done(
                    outcomes = outcomes,
                    onReplace = { o -> o.uri?.let { startImport(listOf(it), replace = true, mergeExisting = true) } },
                    onSeparateCopy = { o -> o.uri?.let { startImport(listOf(it), installAsSeparateCopy = true, mergeExisting = true) } },
                    onAddToGroup = { o -> o.uri?.let { startImport(listOf(it), allowSameFamily = true, mergeExisting = true) } },
                    onKeepSeparateGroup = { o -> o.uri?.let {
                        val incoming = o.sameFamilyIncoming
                        val source = incoming?.sourceLabel().orEmpty()
                        val label = when {
                            source.isNotBlank() -> "${incoming?.title ?: o.name} ($source)"
                            else -> "${incoming?.title ?: o.name} (separate)"
                        }
                        startImport(listOf(it), allowSameFamily = true, groupLabelOverride = label, mergeExisting = true)
                    } },
                )
                Step.Error -> ImportError(errorMessage, progress.log)
            }
        }
        when (step) {
            Step.Done -> {
                val hasChoices = outcomes.any { it.needsFamilyChoice || it.skippedDuplicate }
                val (label, action) = adaptiveImportAction(context, outcomes.filter { it.ok }, onOpenQBank, onOpenLibrary, onOpenShelf, onOpenMore, onOpenPack, onOpenVisualDx, onOpenDrugs)
                when {
                    hasChoices && pendingUris.isNotEmpty() -> ActionDock("Continue import", { startImport(pendingUris, mergeExisting = true) }, "Shelf", onOpenShelf)
                    hasChoices -> ActionDock("Shelf", onOpenShelf, "Import more", { step = Step.Pick })
                    pendingUris.isNotEmpty() -> ActionDock("Continue import", { startImport(pendingUris, mergeExisting = true) }, "Shelf", onOpenShelf)
                    else -> ActionDock(label, action, "Shelf", onOpenShelf)
                }
            }
            Step.Error -> ActionDock("Try again", { step = Step.Pick }, "Back", onBack)
            else -> {}
        }
    }
}

@Composable
private fun Picker(onPick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val line = cs.outlineVariant
    Column(Modifier.fillMaxWidth().drawBehind {
        drawRoundRect(line, cornerRadius = CornerRadius(14.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))))
    }.padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Description, Tone.Teal, size = 48.dp, radius = 18.dp)
        Text("Choose resource packs", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text("Pick one or several .zip packs from your device, or share them from Telegram into Osler. Everything you choose is imported in one go.", Modifier.padding(top = 4.dp, bottom = 20.dp),
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        PillButton("Choose files", onPick, Modifier.fillMaxWidth())
    }
    SectionLabel("What gets imported", Modifier.padding(top = 12.dp))
    listOf("Questions and explanations", "Reference articles", "Images and media").forEach { LogRow(it, true) }
}

@Composable
private fun Importing(index: Int, total: Int, name: String, progress: ImportProgress) {
    val cs = MaterialTheme.colorScheme
    HairlineCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(Icons.Rounded.Description, Tone.Teal)
            Column(Modifier.weight(1f)) {
                Text(
                    if (total > 1) "Importing ${index + 1} of $total…" else "Importing pack…",
                    style = MaterialTheme.typography.titleMedium, color = cs.onSurface,
                )
                Text(
                    name.ifBlank { "Unpacking files" },
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val elapsed = progress.elapsedMs / 1000.0
        val bytesText = when {
            progress.totalBytes > 0 -> "${formatBytes(progress.bytesDone)} / ${formatBytes(progress.totalBytes)}"
            progress.bytesDone > 0 -> formatBytes(progress.bytesDone)
            else -> "Starting…"
        }
        val pct = if (progress.totalBytes > 0) ((progress.bytesDone.toDouble() / progress.totalBytes.toDouble()) * 100).toInt().coerceIn(0, 100) else null
        Text(
            buildString {
                append(progress.phase.ifBlank { "Working" })
                if (pct != null) append(" · $pct%")
                append(" · ${progress.filesDone} files")
                append(" · $bytesText")
                append(" · ${String.format(Locale.US, "%.1f", elapsed)}s")
            },
            Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurfaceVariant,
        )
        if (progress.totalBytes > 0) {
            LinearProgressIndicator(
                progress = { (progress.bytesDone.toFloat() / progress.totalBytes.toFloat()).coerceIn(0f, 1f) },
                Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
        }
        if (progress.currentFile.isNotBlank()) {
            Text(
                progress.currentFile,
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (progress.log.isNotEmpty()) {
        SectionLabel("Import log", Modifier.padding(top = 4.dp))
        HairlineCard(padding = 14.dp) {
            progress.log.takeLast(30).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LogRow(text: String, done: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.heightIn(min = 40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(if (done) Icons.Rounded.Check else Icons.Rounded.Schedule, null, tint = if (done) LocalOsler.current.tones.green else cs.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (done) cs.onSurface else cs.onSurfaceVariant)
    }
}

@Composable
private fun Done(
    outcomes: List<ImportOutcome>,
    onReplace: (ImportOutcome) -> Unit,
    onSeparateCopy: (ImportOutcome) -> Unit,
    onAddToGroup: (ImportOutcome) -> Unit,
    onKeepSeparateGroup: (ImportOutcome) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ok = outcomes.filter { it.ok }
    val already = outcomes.filter { it.skippedDuplicate }
    val familyChoices = outcomes.filter { it.needsFamilyChoice }
    val failed = outcomes.filterNot { it.ok || it.skippedDuplicate || it.needsFamilyChoice }
    val questions = ok.sumOf { it.questions }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(if (ok.isEmpty()) Icons.Rounded.Info else Icons.Rounded.Check, if (ok.isEmpty()) Tone.Amber else Tone.Green, size = 64.dp, radius = 22.dp)
        Text(
            when {
                ok.isNotEmpty() && ok.size == 1 -> "Import complete"
                ok.isNotEmpty() -> "${ok.size} packs imported"
                already.isNotEmpty() -> if (already.size == 1) "Already installed" else "${already.size} packs already installed"
                familyChoices.isNotEmpty() -> "Same group found"
                else -> "Nothing imported"
            },
            Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface,
        )
        Text(
            when {
                ok.isEmpty() && already.isNotEmpty() -> "Same pack ID was detected before install. Nothing was changed yet — choose Replace or Separate copy below."
                ok.isEmpty() && familyChoices.isNotEmpty() -> "Same group detected (for example FCPS from different sources). Nothing was installed yet — choose Add to group or Keep separate below."
                (already.isNotEmpty() || familyChoices.isNotEmpty()) && ok.isNotEmpty() -> "Imported ${ok.size} pack${if (ok.size == 1) "" else "s"}. ${already.size + familyChoices.size} still need your choice below — they were not placed automatically."
                questions > 0 -> "$questions questions are ready."
                ok.isNotEmpty() -> {
                    val names = ok.mapNotNull { it.pack?.title }.take(2)
                    when {
                        names.isEmpty() -> "Imported and ready to use."
                        names.size == 1 -> "${names[0]} is ready to use."
                        else -> "${names[0]} and ${names[1]} are ready to use."
                    }
                }
                else -> "Nothing was changed."
            },
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (already.isNotEmpty() || familyChoices.isNotEmpty()) {
            Text(
                "Fast import is normal — Osler checked the pack, detected the conflict, and paused before placing it. Choose below; remaining selected files will continue after your choice.",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
    if (ok.isNotEmpty()) {
        SectionLabel("Imported", Modifier.padding(top = 12.dp))
        ok.forEach { o -> OutcomeRow(o) }
    }
    if (already.isNotEmpty()) {
        SectionLabel("Already installed", Modifier.padding(top = 12.dp))
        already.forEach { o -> AlreadyRow(o, onReplace = { onReplace(o) }, onSeparateCopy = { onSeparateCopy(o) }) }
    }
    if (familyChoices.isNotEmpty()) {
        SectionLabel("Same group found", Modifier.padding(top = 12.dp))
        familyChoices.forEach { o ->
            FamilyChoiceRow(
                o,
                onAddToGroup = { onAddToGroup(o) },
                onKeepSeparateGroup = { onKeepSeparateGroup(o) },
            )
        }
    }
    if (failed.isNotEmpty()) {
        SectionLabel("Skipped", Modifier.padding(top = 12.dp))
        failed.forEach { o -> OutcomeRow(o) }
    }
    val logs = outcomes.flatMap { it.log }
    if (logs.isNotEmpty()) {
        SectionLabel("Import log", Modifier.padding(top = 12.dp))
        HairlineCard(padding = 14.dp) {
            logs.takeLast(60).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AlreadyRow(o: ImportOutcome, onReplace: () -> Unit, onSeparateCopy: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val pack = o.duplicate ?: return
    HairlineCard(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Info, null, tint = tones.amber)
            Column(Modifier.weight(1f)) {
                Text(pack.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Same pack ID is already installed" + if (pack.version.isNotBlank()) " (v${pack.version})." else "." +
                        " Replace keeps a safe backup; separate copy keeps both (useful when files are from different sources).",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Existing: ${pack.sourceLabel().ifBlank { pack.folderName }} · ${pack.id}",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onSeparateCopy) { Text("Separate copy") }
            Spacer(Modifier.weight(1f))
            TextButton(onReplace) { Text("Replace") }
        }
    }
}

@Composable
private fun FamilyChoiceRow(o: ImportOutcome, onAddToGroup: () -> Unit, onKeepSeparateGroup: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val incoming = o.sameFamilyIncoming ?: return
    val existingNames = o.sameFamilyExisting.take(2).joinToString { "${it.title}${it.sourceLabel().takeIf(String::isNotBlank)?.let { s -> " ($s)" } ?: ""}" }
    val key = o.uri?.toString() ?: o.name
    val options = remember(o.sameFamilyExisting, incoming) {
        buildList {
            add("New group: ${incoming.title}")
            o.sameFamilyExisting.mapTo(this) { ex -> "Existing group: ${ex.title}" }
        }.distinct()
    }
    var expanded by remember(key) { mutableStateOf(false) }
    var selected by remember(key, options) { mutableStateOf(options.firstOrNull().orEmpty()) }
    HairlineCard(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Info, null, tint = tones.amber)
            Column(Modifier.weight(1f)) {
                Text(incoming.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Same group as $existingNames. Pick a parent/group before import so sources are not mixed up.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Incoming: ${incoming.sourceLabel().ifBlank { incoming.id }} · Existing IDs: ${o.sameFamilyExisting.joinToString { it.id }}",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(Modifier.padding(top = 10.dp)) {
            OutlinedButton(onClick = { expanded = true }) { Text(selected.ifBlank { "Choose group" }, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { opt ->
                    DropdownMenuItem(text = { Text(opt) }, onClick = { selected = opt; expanded = false })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onKeepSeparateGroup) { Text("Keep separate") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                if (selected.startsWith("Existing group:")) onAddToGroup() else onKeepSeparateGroup()
            }) { Text("Apply choice") }
        }
    }
}

@Composable
private fun OutcomeRow(o: ImportOutcome) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    HairlineCard(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                if (o.ok) Icons.Rounded.Check else Icons.Rounded.Description,
                null,
                tint = if (o.ok) tones.green else tones.rose,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    o.pack?.title ?: o.name,
                    style = MaterialTheme.typography.titleSmall, color = cs.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (o.sizeBytes > 0) add(formatBytes(o.sizeBytes))
                    if (o.files > 0) add("${o.files} files")
                    if (o.elapsedMs > 0) add(String.format(Locale.US, "%.1fs", o.elapsedMs / 1000.0))
                }.joinToString(" · ")
                val source = o.pack?.sourceLabel().orEmpty()
                val placement = when {
                    !o.ok -> null
                    !o.groupLabelOverride.isNullOrBlank() -> "Placed as separate group: ${o.groupLabelOverride}"
                    else -> "Installed as ${o.pack?.folderName.orEmpty()}"
                }
                Text(
                    when {
                        !o.ok -> o.error.orEmpty().ifBlank { "Couldn't be read as a pack." }
                        o.questions > 0 -> listOfNotNull(
                            "${"%,d".format(o.questions)} questions",
                            source.takeIf { it.isNotBlank() },
                            o.pack?.version?.takeIf { it.isNotBlank() }?.let { "v$it" },
                            placement,
                            meta.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        else -> listOfNotNull(
                            "Added to your Shelf",
                            source.takeIf { it.isNotBlank() },
                            o.pack?.version?.takeIf { it.isNotBlank() }?.let { "v$it" },
                            placement,
                            meta.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                    },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ImportError(message: String, log: List<String>) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Description, Tone.Rose, size = 64.dp, radius = 22.dp)
        Text("Couldn't import packs", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        Text(
            message.ifBlank { "The files couldn't be read as packs. Make sure they're valid Osler .zip files." },
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
    if (log.isNotEmpty()) {
        SectionLabel("Import log", Modifier.padding(top = 16.dp))
        HairlineCard(padding = 14.dp) {
            log.takeLast(60).forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

private fun adaptiveImportAction(
    context: android.content.Context,
    ok: List<ImportOutcome>,
    onOpenQBank: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenShelf: () -> Unit,
    onOpenMore: () -> Unit,
    onOpenPack: (String) -> Unit,
    onOpenVisualDx: (String) -> Unit,
    onOpenDrugs: (String) -> Unit,
): Pair<String, () -> Unit> {
    if (ok.isEmpty()) return "Shelf" to onOpenShelf
    val packs = ok.mapNotNull { it.pack }
    fun isVisualDx(p: PackInfo): Boolean {
        val t = "${p.title} ${p.id} ${p.folderName} ${p.type}".lowercase()
        return "visualdx" in t || "visual dx" in t
    }
    fun isDrug(p: PackInfo): Boolean {
        val t = "${p.title} ${p.id} ${p.folderName} ${p.type}".lowercase()
        return "drug" in t || "micromedex" in t || "etg" in t || "therapeutic" in t || "lexidrug" in t || "neofax" in t
    }
    val kinds = packs.map { p ->
        val t = p.type.lowercase()
        when {
            isVisualDx(p) -> "visualdx"
            t in setOf("qbank", "q-bank", "quiz", "mcq") -> "qbank"
            t in setOf("flashcard", "flashcards", "cards") -> "flashcards"
            t in setOf("article", "library", "uptodate", "lexidocs", "notes") || isDrug(p) -> "library"
            t == "visualdx" -> "visualdx"
            else -> "other"
        }
    }
    val single = packs.singleOrNull()
    return when {
        kinds.any { it == "visualdx" } -> {
            val vdx = packs.firstOrNull { isVisualDx(it) }
            if (vdx != null) "Open VisualDx" to { onOpenVisualDx(vdx.folderName) } else "Open VisualDx" to onOpenMore
        }
        kinds.all { it == "library" } -> {
            if (single != null) "Open ${single.title.take(28)}" to {
                if (isDrug(single)) onOpenDrugs(single.folderName) else onOpenPack(single.folderName)
            } else "Open Library" to onOpenLibrary
        }
        kinds.all { it == "flashcards" } -> "Open Shelf" to onOpenShelf
        kinds.any { it == "qbank" } -> "Open QBank" to onOpenQBank
        else -> "Open Shelf" to onOpenShelf
    }
}
