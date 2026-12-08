package com.osler.app.ui.screens

import android.net.Uri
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

/** Import flow: picker -> import -> done. Secondary screens, no dock. */
@Composable
fun ImportScreen(initialUri: Uri? = null, onBack: () -> Unit, onOpenQBank: () -> Unit) {
    var step by remember { mutableStateOf(Step.Pick) }
    var imported by remember { mutableStateOf<PackInfo?>(null) }
    var questionCount by remember { mutableStateOf(0) }
    var errorMessage by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun startImport(uri: Uri) {
        step = Step.Importing
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error("The file could not be opened")
                    input.use { PackStore(context).importZip(it) }
                }
            }
            val pack = outcome.getOrNull()
            if (pack != null) {
                imported = pack
                val counts = withContext(Dispatchers.IO) {
                    PackCatalog.row(context, pack.folderName)?.total ?: PackRepository(context).questionCount(pack)
                }
                questionCount = counts
                step = Step.Done
            } else {
                errorMessage = outcome.exceptionOrNull()?.message ?: "The file couldn't be read as a pack."
                step = Step.Error
            }
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) startImport(uri)
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null) startImport(initialUri)
    }
    Column(Modifier.fillMaxSize()) {
        BackBar("Import", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
            when (step) {
                Step.Pick -> Picker { launcher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*")) }
                Step.Importing -> Importing()
                Step.Done -> Done(imported, questionCount)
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
        Text("Choose a resource pack", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text("Pick a .zip resource pack from your device, or share one from Telegram into Osler. Its contents will be added to your Shelf.", Modifier.padding(top = 4.dp, bottom = 20.dp),
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        PillButton("Choose file", onPick, Modifier.fillMaxWidth())
    }
    SectionLabel("What gets imported", Modifier.padding(top = 12.dp))
    listOf("Questions and explanations", "Reference articles", "Images and media").forEach { LogRow(it, true) }
}

@Composable
private fun Importing() {
    val cs = MaterialTheme.colorScheme
    HairlineCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconChip(Icons.Rounded.Description, Tone.Teal)
            Column { Text("Importing pack…", style = MaterialTheme.typography.titleMedium, color = cs.onSurface); Text("Unpacking files", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
        }
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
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
private fun Done(pack: PackInfo?, questions: Int) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Check, Tone.Green, size = 64.dp, radius = 22.dp)
        Text("Import complete", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        if (pack != null) {
            Text(pack.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(
                if (questions > 0) "$questions questions are now on your Shelf." else "The pack is now on your Shelf.",
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        } else {
            Text("The pack is now on your Shelf.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ImportError(message: String) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Description, Tone.Rose, size = 64.dp, radius = 22.dp)
        Text("Couldn't import pack", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        Text(
            message.ifBlank { "The file couldn't be read as a pack. Make sure it's a valid Osler .zip file." },
            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}
