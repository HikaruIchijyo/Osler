package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.ModuleStore
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Settings → Modules: all installed packs, switched on or off without deleting them. */
@Composable
fun ModulesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val store = remember { ModuleStore(context) }
    var rows by remember { mutableStateOf<List<CatalogRow>?>(null) }
    var disabled by remember { mutableStateOf(store.disabled()) }
    var revision by remember { mutableIntStateOf(0) }

    LaunchedEffect(revision) {
        rows = withContext(Dispatchers.IO) {
            val catalog = PackCatalog.rows(context)
            // PackCatalog hides disabled packs, so read the installed list for the ones switched off.
            val visible = catalog.associateBy { it.pack.folderName }
            val all = com.osler.app.data.PackStore(context).installedPacks()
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

    Column(Modifier.fillMaxSize()) {
        BackBar("Modules", onBack)
        val list = rows
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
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
                            "Switching a module off hides it from the shelf, question bank and library. Its files stay on your device, and you can switch it back on any time.",
                            Modifier.padding(start = 12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
            if (list.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Tune, null, Modifier.size(36.dp), tint = cs.onSurfaceVariant)
                        Text("No modules installed", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text("Import a pack to add one.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
            } else {
                items(list, key = { it.pack.folderName }) { row ->
                    val on = row.pack.folderName !in disabled
                    ModuleRow(row, on) {
                        val next = on.not()
                        store.setEnabled(row.pack.folderName, next)
                        disabled = store.disabled()
                        revision++
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleRow(row: CatalogRow, enabled: Boolean, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tone = when (row.kind) {
        PackKind.QBank -> Tone.Teal
        PackKind.Flashcards -> Tone.Violet
        PackKind.Library -> Tone.Blue
        PackKind.Other -> Tone.Amber
    }
    val icon = when (row.kind) {
        PackKind.QBank -> Icons.AutoMirrored.Rounded.MenuBook
        PackKind.Flashcards -> Icons.Rounded.School
        else -> Icons.Rounded.Tune
    }
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (enabled) cs.outlineVariant else cs.outlineVariant.copy(alpha = .5f)),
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
            Switch(checked = enabled, onCheckedChange = { onToggle() })
        }
    }
}
