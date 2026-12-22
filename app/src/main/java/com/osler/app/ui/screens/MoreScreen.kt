package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.data.SettingsStore
import com.osler.app.ui.components.HubEntry
import com.osler.app.ui.components.HubGrid
import com.osler.app.ui.components.SectionLabel
import com.osler.app.ui.theme.AppSettings

/**
 * More hub: the entry point to the Clinical and Study hubs, pack management and settings.
 * Everything is a tile grid; the long lists live on their own root screens.
 */
@Composable
fun MoreScreen(
    onClinical: () -> Unit,
    onStudy: () -> Unit,
    onSettings: () -> Unit,
    onModules: () -> Unit,
    onImport: () -> Unit,
    onLogs: () -> Unit,
    onAi: () -> Unit = {},
    onDoctordle: () -> Unit = {},
    onAchievements: () -> Unit = {},
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("More", "More screen opened") }
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = AppSettings())
    val browse = buildList {
        add(HubEntry("clinical", "Clinical", "Diagnosis, drugs and reference libraries", Icons.Rounded.MedicalInformation, Tone.Teal))
        add(HubEntry("study", "Study", "Search, progress, review and flashcards", Icons.Rounded.School, Tone.Violet))
        add(HubEntry("achievements", "Achievements", "Local milestones and streak wins", Icons.Rounded.Trophy, Tone.Amber))
        if (settings.doctordleEnabled) {
            add(HubEntry("doctordle", "Doctordle", "One diagnosis case a day, offline", Icons.Rounded.Lightbulb, Tone.Amber))
        }
        if (settings.aiConsent) {
            add(HubEntry("ai", "AI chats", "Ask Osler AI about any installed module", Icons.Rounded.AutoAwesome, Tone.Violet))
        }
    }
    val packs = listOf(
        HubEntry("modules", "Modules", "Turn imported packs on or off", Icons.Rounded.Tune, Tone.Violet),
        HubEntry("import", "Import packs", "Add one or several .zip packs at once", Icons.Rounded.FileDownload, Tone.Teal),
    )
    val app = buildList {
        add(HubEntry("logs", "Logs", "App diagnostics and errors", Icons.Rounded.Description, Tone.Blue))
        add(HubEntry("settings", "Settings", "Appearance, navigation, study data", Icons.Rounded.Settings, Tone.Green))
    }
    TopLevelScreen("More", subtitle = "Clinical, study and app") {
        item { SectionLabel("Browse", Modifier.padding(top = 12.dp)) }
        item {
            HubGrid(browse) { e ->
                when (e.key) {
                    "clinical" -> onClinical()
                    "study" -> onStudy()
                    "doctordle" -> onDoctordle()
                    "ai" -> onAi()
                    "achievements" -> onAchievements()
                }
            }
        }
        item { SectionLabel("Packs", Modifier.padding(top = 12.dp)) }
        item {
            HubGrid(packs) { e ->
                when (e.key) {
                    "modules" -> onModules()
                    "import" -> onImport()
                }
            }
        }
        item { SectionLabel("App", Modifier.padding(top = 12.dp)) }
        item {
            HubGrid(app) { e ->
                when (e.key) {
                    "ai" -> onAi()
                    "logs" -> onLogs()
                    "settings" -> onSettings()
                }
            }
        }
        item {
            Text(
                "Tip: pick which screens sit in the bottom bar from Settings › Navigation.",
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
