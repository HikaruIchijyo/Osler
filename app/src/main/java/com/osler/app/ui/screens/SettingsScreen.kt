package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.StudyBackup
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val ThemeModeOptions = listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System, ThemeMode.Black)
private val ThemeModeLabels = listOf("Light", "Dark", "System", "AMOLED")
private val BankStyleLabels = listOf("Clinical", "Compact", "Focus")
private val ReaderSizeLabels = listOf("Standard", "Large", "Largest")
private val IconStyleLabels = listOf("Rounded", "Outlined", "Filled", "Sharp", "Lucide")

@Composable
fun SettingsScreen(
    s: AppSettings,
    onChange: (AppSettings) -> Unit,
    onImport: () -> Unit,
    onModules: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupStatus by remember { mutableStateOf<String?>(null) }

    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = StudyBackup.build(context, s)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toString(2).toByteArray())
                    } ?: error("no stream")
                }.isSuccess
            }
            backupStatus = if (ok) "Backup saved." else "Could not write the backup."
        }
    }

    val restoreBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("no stream")
                    val root = JSONObject(text)
                    val packs = StudyBackup.restore(context, root)
                    StudyBackup.restoreSettings(root, s) to packs
                }.getOrNull()
            }
            if (result == null) {
                backupStatus = "That file is not an Osler backup."
            } else {
                onChange(result.first)
                backupStatus = "Restored ${result.second} pack(s) from the backup."
            }
        }
    }

    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val cats = listOf(
        SettingsCat("Appearance", "Theme, interface style, glass, accent, icons", OslerIcons.Rounded.Palette, Tone.Violet) {
        item {
            HairlineCard {
                Segmented(ThemeModeLabels, ThemeModeOptions.indexOf(s.mode)) { onChange(s.copy(mode = ThemeModeOptions[it])) }
                Spacer(Modifier.height(14.dp))
                Text("Interface style", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Segmented(listOf("Classic", "Stream"), s.uiStyle) { i ->
                    // Each style has its own default accent: Teal for Classic, Pandan lime for Stream.
                    val accent = when { i == 1 && s.accent == 0 -> 8; i == 0 && s.accent == 8 -> 0; else -> s.accent }
                    onChange(s.copy(uiStyle = i, accent = accent))
                }
                Text("Stream: big hero Home, pill controls, icon-only dock, Figtree and Bricolage type.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                SwitchRow("Glass theme", s.glass) { onChange(s.copy(glass = it)) }
                Text("Frosted translucent cards over a soft glowing background. Works in both styles.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SwitchRow("Pack icons", s.packIcons) { onChange(s.copy(packIcons = it)) }
                Text("Show each pack's icon.png (from the imported zip) on home and shelf cards.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Accent", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(7.dp)) {
                    Accents.forEachIndexed { i, a ->
                        val on = i == s.accent; val c = if (LocalOsler.current.isDark) a.darkPrimary else a.lightPrimary
                        Box(Modifier.size(44.dp).tap(Role.RadioButton) { onChange(s.copy(accent = i)) }, Alignment.Center) {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(c).then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier), Alignment.Center) {
                                if (on) Icon(Icons.Rounded.Check, a.name, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.background)
                            }
                        }
                    }
                }
                Text("Icons", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
                Text("Choose icon style used across Osler.", Modifier.padding(top = 2.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconStyleLabels.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { label ->
                                val i = IconStyleLabels.indexOf(label)
                                FilterPill(label, s.iconStyle.coerceIn(0, 4) == i) { onChange(s.copy(iconStyle = i)) }
                            }
                        }
                    }
                }
            }
        }

        },
        SettingsCat("Question bank", "List style", OslerIcons.Rounded.Checklist, Tone.Teal) {
        item {
            HairlineCard {
                Text("List style", style = MaterialTheme.typography.labelLarge)
                Text(
                    when (s.qbankStyle) {
                        1 -> "Compact packs the totals and tightens every row."
                        2 -> "Focus shows one question at a time, with less chrome around it."
                        else -> "Clinical keeps the large summary card and roomy rows."
                    },
                    Modifier.padding(top = 2.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Segmented(BankStyleLabels, s.qbankStyle.coerceIn(0, 2)) { onChange(s.copy(qbankStyle = it)) }
            }
        }

        },
        SettingsCat("Reader", "Text size", OslerIcons.Rounded.MenuBook, Tone.Blue) {
        item {
            HairlineCard {
                Text("Text size", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Applies to library articles and drug monographs.",
                    Modifier.padding(top = 2.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Segmented(ReaderSizeLabels, s.readerTextSize.coerceIn(0, 2)) { onChange(s.copy(readerTextSize = it)) }
            }
        }

        },
        SettingsCat("Behaviour", "Dynamic colour, haptics, motion", OslerIcons.Rounded.Tune, Tone.Amber) {
        item {
            HairlineCard(padding = 16.dp) {
                SwitchRow("Dynamic color (Android 12+)", s.dynamicColor) { onChange(s.copy(dynamicColor = it)) }
                SwitchRow("Haptic feedback", s.haptics) { onChange(s.copy(haptics = it)) }
                SwitchRow("Reduce motion", s.reduceMotion) { onChange(s.copy(reduceMotion = it)) }
            }
        }

        },
        SettingsCat("Library", "Modules and importing packs", OslerIcons.Rounded.Style, Tone.Green) {
        item {
            HairlineCard(padding = 16.dp) {
                Text(
                    "Modules are the packs you've imported. Switch one off to hide it, or delete it to remove its files from this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { NavRow(Icons.Rounded.Tune, Tone.Violet, "Modules", "Turn packs on/off or delete them", onModules) }
        item { NavRow(Icons.Rounded.FileDownload, Tone.Teal, "Import resource", "Add a .zip pack, or share one from Telegram", onImport) }

        },
        SettingsCat("Study data", "Backup and restore", OslerIcons.Rounded.FileDownload, Tone.Rose) {
        item {
            HairlineCard(padding = 16.dp) {
                Text(
                    "Your answers, review schedules, bookmarks, notes and highlights live only on this device. A JSON backup lets you move them to another phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            NavRow(Icons.Rounded.FileDownload, Tone.Blue, "Export backup", "Save answers, notes and highlights as JSON", onClick = {
                exportBackup.launch("osler-backup.json")
            })
        }
        item {
            NavRow(Icons.Rounded.Upload, Tone.Amber, "Restore backup", "Replace study data from an Osler JSON file", onClick = {
                restoreBackup.launch(arrayOf("application/json", "text/plain", "*/*"))
            })
        }
        backupStatus?.let { status ->
            item {
                HairlineCard {
                    Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        },
        SettingsCat("About", "Version, licence and credits", OslerIcons.Rounded.Info, Tone.Teal) {
        item {
            HairlineCard(padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(size = 34.dp)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("Osler", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Version ${com.osler.app.BuildConfig.VERSION_NAME} · AGPL-3.0",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "Offline exam prep for medical question banks, flashcards and library packs you import yourself.",
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "QBank packs: search for MingMing Khan on Telegram to find the source.",
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        },
    )
    val current = cats.firstOrNull { it.title == page }
    BackHandler(enabled = current != null) { page = null }
    val body: LazyListScope.() -> Unit = {
        cats.forEach { c -> item { NavRow(c.icon, c.tone, c.title, c.summary, { page = c.title }) } }
    }
    if (current != null) {
        Column(Modifier.fillMaxSize()) {
            BackBar(current.title, { page = null })
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = LocalDockInset.current + 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = current.content,
            )
        }
    } else if (onBack == null) {
        TopLevelScreen("Settings", subtitle = "Appearance, modules and study options", content = body)
    } else {
        Column(Modifier.fillMaxSize()) {
            BackBar("Settings", onBack)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = body,
            )
        }
    }
}

private class SettingsCat(
    val title: String, val summary: String, val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tone: Tone, val content: LazyListScope.() -> Unit,
)
