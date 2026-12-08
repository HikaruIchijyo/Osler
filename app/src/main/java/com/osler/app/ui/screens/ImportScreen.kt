package com.osler.app.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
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
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackInfo
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Step { Pick, Importing, Done, Error }

/** One file's outcome, kept for the summary after a batch import. */
private data class ImportOutcome(
    val name: String,
    val pack: PackInfo?,
    val questions: Int,
    val error: String?,
) {
    val ok: Boolean get() = pack != null
}

/** Import flow: picker -> import -> done. Secondary screens, no dock. Accepts several files at once. */
@Composable
fun ImportScreen(initialUris: List<Uri> = emptyList(), onBack: () -> Unit, onOpenQBank: () -> Unit) {
    var step by remember { mutableStateOf(Step.Pick) }
    var outcomes by remember { mutableStateOf<List<ImportOutcome>>(emptyList()) }
    var errorMessage by remember { mutableStateOf("") }
    var total by remember { mutableStateOf(0) }
    var index by remember { mutableStateOf(0) }
    var currentName by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun displayName(uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "pack"

    fun startImport(uris: List<Uri>) {
        val picks = uris.distinct()
        if (picks.isEmpty()) return
        step = Step.Importing
        outcomes = emptyList()
        total = picks.size
        index = 0
        currentName = ""
        errorMessage = ""
        scope.launch {
            val results = mutableListOf<ImportOutcome>()
            for ((i, uri) in picks.withIndex()) {
                index = i
                val name = displayName(uri)
                currentName = name
                val outcome = withContext(Dispatchers.IO) {
                    runCatching {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: error("The file could not be opened")
                        input.use { PackStore(context).importZip(it) }
                    }
                }
                val pack = outcome.getOrNull()
                if (pack != null) {
                    val counts = withContext(Dispatchers.IO) {
                        PackCatalog.row(context, pack.folderName)?.total
                            ?: PackRepository(context).questionCount(pack)
                    }
                    results += ImportOutcome(name, pack, counts, null)
                } else {
                    results += ImportOutcome(
                        name, null, 0,
                        outcome.exceptionOrNull()?.message ?: "The file couldn't be read as a pack.",
                    )
                }
                outcomes = results.toList()
                index = i + 1
            }
            if (results.none { it.ok }) {
                errorMessage = results.firstOrNull()?.error ?: "The files couldn't be read as packs."
                step = Step.Error
            } else {
                step = Step.Done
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
                Step.Importing -> Importing(index, total, currentName)
                Step.Done -> Done(outcomes)
                Step.Error -> ImportError(errorMessage)
            }
        }
        when (step) {
            Step.Done -> ActionDock("Open QBank", onOpenQBank, "Shelf", onBack)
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
private fun Importing(index: Int, total: Int, name: String) {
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
        if (total > 1) {
            LinearProgressIndicator(
                progress = { index.toFloat() / total },
                Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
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
private fun Done(outcomes: List<ImportOutcome>) {
    val cs = MaterialTheme.colorScheme
    val ok = outcomes.filter { it.ok }
    val failed = outcomes.filterNot { it.ok }
    val questions = ok.sumOf { it.questions }
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Check, Tone.Green, size = 64.dp, radius = 22.dp)
        Text(
            if (ok.size == 1) "Import complete" else "${ok.size} packs imported",
            Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface,
        )
        Text(
            if (questions > 0) "$questions questions are now on your Shelf." else "Everything is now on your Shelf.",
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
    if (ok.isNotEmpty()) {
        SectionLabel("Imported", Modifier.padding(top = 12.dp))
        ok.forEach { o -> OutcomeRow(o) }
    }
    if (failed.isNotEmpty()) {
        SectionLabel("Skipped", Modifier.padding(top = 12.dp))
        failed.forEach { o -> OutcomeRow(o) }
    }
}

@Composable
private fun OutcomeRow(o: ImportOutcome) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                if (o.ok) Icons.Rounded.Check else Icons.Rounded.Description,
                null,
                tint = if (o.ok) LocalOsler.current.tones.green else LocalOsler.current.tones.rose,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    o.pack?.title ?: o.name,
                    style = MaterialTheme.typography.titleSmall, color = cs.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        !o.ok -> o.error.orEmpty().ifBlank { "Couldn't be read as a pack." }
                        o.questions > 0 -> "${"%,d".format(o.questions)} questions"
                        else -> "Added to your Shelf"
                    },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ImportError(message: String) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Description, Tone.Rose, size = 64.dp, radius = 22.dp)
        Text("Couldn't import packs", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        Text(
            message.ifBlank { "The files couldn't be read as packs. Make sure they're valid Osler .zip files." },
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}
