package com.osler.app.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.Tone
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.HubEntry
import com.osler.app.ui.components.CompactNavRow
import com.osler.app.ui.components.OslerIcons as Icons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kinds of clinical pack a tile can open; kept in the tile key so the screen needs no lookup map. */
private const val KeyVisualDx = "visualdx:"
private const val KeyDrugs = "drugs:"
private const val KeyLibrary = "library:"

/**
 * Clinical hub: every installed clinical module as a two-column grid of tiles. This is a root
 * destination (the dock stays visible), and it also stays reachable from More when unpinned.
 */
@Composable
fun ClinicalScreen(
    onOpenVisualDx: (String) -> Unit = {},
    onOpenDrugs: (String) -> Unit = {},
    onOpenLibrary: (String) -> Unit = {},
) {
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Clinical", "Clinical screen opened") }
    var rows by remember { mutableStateOf<List<CatalogRow>?>(null) }
    LaunchedEffect(Unit) {
        rows = withContext(Dispatchers.IO) { PackCatalog.rows(context) }
    }
    val clinical = rows.orEmpty().filter { it.kind.isLibrary && !isLexicomPack(it) }
    val entries = clinical.map { row ->
        when {
            isVisualDx(row) -> HubEntry(
                KeyVisualDx + row.pack.folderName,
                row.pack.title.ifBlank { "VisualDx" },
                "Diagnosis learning · images and differentials",
                Icons.Rounded.AutoAwesome, Tone.Violet,
            )
            isDrugLibrary(row) -> HubEntry(
                KeyDrugs + row.pack.folderName,
                row.pack.title.ifBlank { "Drug reference" },
                "Drug monographs and reference",
                Icons.Rounded.Medication, Tone.Teal,
            )
            else -> HubEntry(
                KeyLibrary + row.pack.folderName,
                row.pack.title,
                "Clinical reference library",
                Icons.Rounded.MenuBook, Tone.Blue,
            )
        }
    }

    TopLevelScreen("Clinical", subtitle = "Diagnosis, drugs and reference libraries") {
        when {
            rows == null -> item {
                HairlineCard {
                    Text(
                        "Loading modules…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            entries.isEmpty() -> item {
                HairlineCard {
                    Text(
                        "No clinical modules installed yet. Import VisualDx or a drug/reference pack to see it here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> item {
                androidx.compose.foundation.layout.Column(
                    Modifier.padding(top = 2.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                ) {
                    entries.forEach { e ->
                        CompactNavRow(e.title, e.meta, e.icon, e.tone) {
                            val folder = e.key.substringAfter(':')
                            when {
                                e.key.startsWith(KeyVisualDx) -> onOpenVisualDx(folder)
                                e.key.startsWith(KeyDrugs) -> onOpenDrugs(folder)
                                else -> onOpenLibrary(folder)
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Packs are managed from More › Modules.",
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun isVisualDx(row: CatalogRow): Boolean {
    val t = (row.pack.title + " " + row.pack.id + " " + row.pack.folderName).lowercase()
    return "visualdx" in t || "visual dx" in t
}

internal fun isDrugLibrary(row: CatalogRow): Boolean {
    val t = (row.pack.title + " " + row.pack.id + " " + row.pack.folderName + " " + row.pack.type).lowercase()
    if (isLexicomPack(row) || "calculator" in t) return false
    return "drug" in t || "micromedex" in t || "lexidrug" in t || "pharmac" in t || "sanford" in t
}

internal fun isLexicomPack(row: CatalogRow): Boolean {
    val t = (row.pack.title + " " + row.pack.id + " " + row.pack.folderName + " " + row.pack.type).lowercase()
    return "lexicom" in t || ("lexi" in t && "calc" in t)
}
