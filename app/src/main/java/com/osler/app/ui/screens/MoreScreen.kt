package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * More hub: clinical modules (VisualDx, drugs/reference libraries), study tools, packs and settings.
 */
@Composable
fun MoreScreen(
    onSettings: () -> Unit,
    onModules: () -> Unit,
    onImport: () -> Unit,
    onReview: () -> Unit = {},
    onFlashcards: () -> Unit = {},
    onOpenVisualDx: (String) -> Unit = {},
    onOpenDrugs: (String) -> Unit = {},
    onOpenLibrary: (String) -> Unit = {},
    onSearch: () -> Unit = {},
    onProgress: () -> Unit = {},
) {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<CatalogRow>?>(null) }
    LaunchedEffect(Unit) {
        rows = withContext(Dispatchers.IO) { PackCatalog.rows(context) }
    }
    val clinical = rows.orEmpty().filter { it.kind.isLibrary && !isLexicomPack(it) }
    val visualDx = clinical.filter { isVisualDx(it) }
    val drugs = clinical.filter { isDrugLibrary(it) && !isVisualDx(it) }
    val otherClinical = clinical.filter { !isVisualDx(it) && !isDrugLibrary(it) }

    TopLevelScreen("More", subtitle = "Clinical modules, study and settings") {
        item { SectionLabel("Clinical", Modifier.padding(top = 12.dp)) }
        if (rows == null) {
            item { HairlineCard { androidx.compose.material3.Text("Loading modules…", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant) } }
        } else {
            if (visualDx.isEmpty() && drugs.isEmpty() && otherClinical.isEmpty()) {
                item {
                    HairlineCard {
                        androidx.compose.material3.Text(
                            "No clinical modules installed yet. Import VisualDx or a drug/reference pack to use them here.",
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            visualDx.forEach { row ->
                item {
                    NavRow(
                        Icons.Rounded.AutoAwesome, Tone.Violet,
                        row.pack.title.ifBlank { "VisualDx" },
                        "Diagnosis learning · images and differential workflow",
                        { onOpenVisualDx(row.pack.folderName) },
                    )
                }
            }
            drugs.forEach { row ->
                item {
                    NavRow(
                        Icons.Rounded.Medication, Tone.Teal,
                        row.pack.title,
                        "Drug monographs and reference",
                        { onOpenDrugs(row.pack.folderName) },
                    )
                }
            }
            otherClinical.forEach { row ->
                item {
                    NavRow(
                        Icons.AutoMirrored.Rounded.MenuBook, Tone.Blue,
                        row.pack.title,
                        "Clinical reference library",
                        { onOpenLibrary(row.pack.folderName) },
                    )
                }
            }
        }

        item { SectionLabel("Study", Modifier.padding(top = 12.dp)) }
        item { NavRow(Icons.Rounded.Search, Tone.Blue, "Search everything", "Questions, articles and drugs across packs", onSearch) }
        item { NavRow(Icons.Rounded.Insights, Tone.Green, "Progress", "Accuracy, weak spots and your review queue", onProgress) }
        item { NavRow(Icons.Rounded.Replay, Tone.Rose, "Review", "Incorrect, saved, highlights and notes", onReview) }
        item { NavRow(Icons.Rounded.Style, Tone.Violet, "Flashcards", "Spaced review of questions you got wrong", onFlashcards) }

        item { SectionLabel("Packs", Modifier.padding(top = 12.dp)) }
        item { NavRow(Icons.Rounded.Tune, Tone.Violet, "Modules", "Turn imported packs on or off", onModules) }
        item { NavRow(Icons.Rounded.FileDownload, Tone.Teal, "Import packs", "Add one or several .zip packs at once", onImport) }

        item { SectionLabel("App", Modifier.padding(top = 12.dp)) }
        item { NavRow(Icons.Rounded.Settings, Tone.Green, "Settings", "Appearance, question bank style and behaviour", onSettings) }
    }
}

private fun isVisualDx(row: CatalogRow): Boolean {
    val t = (row.pack.title + " " + row.pack.id + " " + row.pack.folderName).lowercase()
    return "visualdx" in t || "visual dx" in t
}

private fun isDrugLibrary(row: CatalogRow): Boolean {
    val t = (row.pack.title + " " + row.pack.id + " " + row.pack.folderName + " " + row.pack.type).lowercase()
    if (isLexicomPack(row) || "calculator" in t) return false
    return "drug" in t || "micromedex" in t || "lexidrug" in t || "pharmac" in t || "sanford" in t
}

private fun isLexicomPack(row: CatalogRow): Boolean {
    val t = (row.pack.title + " " + row.pack.id + " " + row.pack.folderName + " " + row.pack.type).lowercase()
    return "lexicom" in t || ("lexi" in t && "calc" in t)
}
