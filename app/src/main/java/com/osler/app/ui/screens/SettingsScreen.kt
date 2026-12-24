package com.osler.app.ui.screens

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.UpdateUiState
import com.osler.app.data.AiClient
import com.osler.app.data.AiKeyStore
import com.osler.app.data.AppLog
import com.osler.app.data.FontStore
import com.osler.app.data.StudyBackup
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Reads a picked backup up to a hard cap so a crafted file cannot exhaust memory. */
private fun readBackupText(resolver: ContentResolver, uri: Uri, limit: Int): String? {
    val bytes = readBackupBytes(resolver, uri, limit) ?: return null
    return String(bytes, Charsets.UTF_8)
}

private fun readBackupBytes(resolver: ContentResolver, uri: Uri, limit: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0
    resolver.openInputStream(uri)?.use { stream ->
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) return null
            out.write(buffer, 0, read)
        }
    } ?: return null
    return out.toByteArray()
}

private val ThemeModeOptions = listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.System, ThemeMode.Black)
private val ThemeModeLabels = listOf("Light", "Dark", "System", "AMOLED")
private val BankStyleLabels = listOf("Clinical", "Compact", "Focus")
private val ReaderSizeLabels = listOf("Standard", "Large", "Largest")
private val IconStyleLabels = listOf("Rounded", "Outlined", "Filled", "Sharp", "Lucide", "Line", "Glyph")

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    s: AppSettings,
    onChange: (AppSettings) -> Unit,
    onImport: () -> Unit,
    onModules: () -> Unit,
    update: UpdateUiState = UpdateUiState(),
    onCheckUpdate: () -> Unit = {},
    onSnoozeUpdate: () -> Unit = {},
    onLogs: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    initialCategory: String? = null,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Settings", "Settings screen opened") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = com.osler.app.ui.components.LocalToast.current
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<Pair<JSONObject, Int>?>(null) }
    var pendingEncryptedBytes by remember { mutableStateOf<ByteArray?>(null) }
    var restorePassphrase by remember { mutableStateOf("") }
    var fonts by remember { mutableStateOf(FontStore.list(context)) }
    var fontStatus by remember { mutableStateOf<String?>(null) }
    val aiKeyStore = remember { AiKeyStore(context) }
    var aiKeys by remember { mutableStateOf(aiKeyStore.listKeys()) }
    var aiHasKey by remember { mutableStateOf(aiKeyStore.hasKey()) }
    var aiKeyInput by remember { mutableStateOf("") }
    var aiKeyError by remember { mutableStateOf<String?>(null) }
    var aiKeyStatus by remember { mutableStateOf<String?>(null) }
    var aiTestingKey by remember { mutableStateOf(false) }
    var aiTab by remember { mutableStateOf(0) }
    var aiModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var aiModelStatus by remember { mutableStateOf<String?>(null) }
    var aiFetchingModels by remember { mutableStateOf(false) }
    val aiPrompts = remember(s.aiPromptsJson, s.aiSystemPrompt) { com.osler.app.data.AiPrompts.list(s) }

    fun refreshAiKeys() {
        aiKeys = aiKeyStore.listKeys()
        aiHasKey = aiKeys.isNotEmpty()
    }
    fun saveKeyAction() {
        val key = aiKeyInput.trim()
        if (key.isBlank() || aiTestingKey) return
        aiTestingKey = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { AiClient.testConnection(key) }
            aiTestingKey = false
            when (result) {
                is AiClient.Result.Ok -> {
                    val added = withContext(Dispatchers.IO) { aiKeyStore.addKey(key) }
                    if (added) {
                        aiKeyInput = ""
                        aiKeyError = null
                        refreshAiKeys()
                        aiKeyStatus = "API key verified and saved on this device."
                        toast.show("API key verified and saved on this device.")
                    } else {
                        aiKeyError = "The key must be 8-256 characters."
                    }
                }
                is AiClient.Result.Err -> {
                    aiKeyError = result.message
                    toast.show(result.message)
                }
            }
        }
    }
    fun fetchModelsAction() {
        val key = aiKeyStore.loadFirstKey()
        if (key.isNullOrBlank() || aiFetchingModels) {
            if (key.isNullOrBlank()) toast.show("Add an API key first.")
            return
        }
        aiFetchingModels = true
        aiModelStatus = "Fetching models…"
        scope.launch {
            val result = withContext(Dispatchers.IO) { AiClient.fetchModels(key) }
            aiFetchingModels = false
            when (result) {
                is AiClient.Result.Ok -> {
                    aiModels = result.value
                    val auto = if (!AiClient.isValidModel(s.aiModel) || s.aiModel == AiClient.DEFAULT_MODEL) AiClient.pickEconomicalModel(result.value) else null
                    if (auto != null && auto != s.aiModel) {
                        onChange(s.copy(aiModel = auto))
                        aiModelStatus = "${result.value.size} model(s) available. Auto-selected economical model: $auto."
                        toast.show("Models updated. Selected $auto.")
                    } else {
                        aiModelStatus = "${result.value.size} model(s) available for this key."
                        toast.show("Models updated.")
                    }
                }
                is AiClient.Result.Err -> {
                    aiModelStatus = result.message
                    toast.show(result.message)
                }
            }
        }
    }

    val importFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) { FontStore.import(context, uri) }
            if (name == null) {
                val msg = "That file isn't a .ttf or .otf font."
                fontStatus = msg
                toast.show(msg)
            } else {
                fonts = FontStore.list(context)
                onChange(s.copy(contentFont = name))
                val msg = "Using $name for article and question text."
                fontStatus = msg
                toast.show(msg)
            }
        }
    }

    var showExportDialog by remember { mutableStateOf(false) }
    var exportPassphraseText by remember { mutableStateOf("") }
    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pass = exportPassphraseText
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = StudyBackup.build(context, s)
                    val blob = com.osler.app.data.BackupCrypto.exportEncrypted(json.toString(), pass.takeIf { it.isNotBlank() }?.toCharArray())
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(blob.bytes)
                    } ?: error("no stream")
                }.isSuccess
            }
            val msg = if (ok) "Encrypted backup saved." else "Could not write the backup."
            backupStatus = msg
            toast.show(msg)
            exportPassphraseText = ""
        }
    }

    fun applyRestore(root: JSONObject, replace: Boolean) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val restored = StudyBackup.restore(context, root, replace)
                    StudyBackup.restoreSettings(root, s) to restored
                }.getOrNull()
            }
            if (result == null) {
                val msg = "Could not restore that backup."
                backupStatus = msg
                toast.show(msg)
            } else {
                onChange(result.first)
                val restored = result.second
                backupStatus = "Restored ${restored.packs} pack(s) and ${restored.chats} AI chat(s) from the backup."
                toast.show(backupStatus!!)
            }
        }
    }

    val restoreBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                val bytes = readBackupBytes(context.contentResolver, uri, StudyBackup.BACKUP_MAX_BYTES)
                    ?: return@withContext null
                if (com.osler.app.data.BackupCrypto.isEncryptedBackup(bytes)) {
                    val r = runCatching { JSONObject(com.osler.app.data.BackupCrypto.importEncrypted(bytes, null)) }
                    if (r.isSuccess) {
                        val obj = r.getOrThrow()
                        val count = (obj.optJSONArray("packs")?.length() ?: 0) + (obj.optJSONArray("aiChats")?.length() ?: 0)
                        Triple(obj, count, false)
                    } else {
                        val msg = r.exceptionOrNull()?.message.orEmpty()
                        if (msg.contains("Passphrase required")) {
                            pendingEncryptedBytes = bytes
                            Triple(JSONObject(), -1, true) // signal passphrase needed
                        } else null
                    }
                } else {
                    runCatching {
                        val obj = JSONObject(String(bytes, Charsets.UTF_8))
                        val count = (obj.optJSONArray("packs")?.length() ?: 0) + (obj.optJSONArray("aiChats")?.length() ?: 0)
                        Triple(obj, count, false)
                    }.getOrNull()
                }
            }
            when {
                parsed == null -> {
                    val msg = "That file is not an Osler backup."
                    backupStatus = msg
                    toast.show(msg)
                }
                parsed.third -> {
                    // passphrase prompt shown via pendingEncryptedBytes state
                    restorePassphrase = ""
                }
                else -> pendingRestore = parsed.first to parsed.second
            }
        }
    }

    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Export backup") },
            text = {
                Column {
                    Text(
                        "Backups are encrypted. Leave passphrase blank for a device-only backup, or set one to restore on another device.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = exportPassphraseText,
                        onValueChange = { exportPassphraseText = it },
                        label = { Text("Passphrase (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton({
                    showExportDialog = false
                    exportBackup.launch("osler-backup.zip")
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ showExportDialog = false; exportPassphraseText = "" }) { Text("Cancel") } },
        )
    }

    pendingEncryptedBytes?.let { bytes ->
        AlertDialog(
            onDismissRequest = { pendingEncryptedBytes = null; restorePassphrase = "" },
            title = { Text("Passphrase required") },
            text = {
                Column {
                    Text("This backup is protected with a passphrase.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        value = restorePassphrase,
                        onValueChange = { restorePassphrase = it },
                        label = { Text("Passphrase") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton({
                    val pw = restorePassphrase.toCharArray()
                    val result = runCatching {
                        val obj = JSONObject(com.osler.app.data.BackupCrypto.importEncrypted(bytes, pw))
                        val count = (obj.optJSONArray("packs")?.length() ?: 0) + (obj.optJSONArray("aiChats")?.length() ?: 0)
                        obj to count
                    }.getOrNull()
                    if (result == null) {
                        backupStatus = "Wrong passphrase or damaged backup."
                        toast.show(backupStatus!!)
                    } else {
                        pendingRestore = result
                    }
                    pendingEncryptedBytes = null
                    restorePassphrase = ""
                }) { Text("Unlock") }
            },
            dismissButton = { TextButton({ pendingEncryptedBytes = null; restorePassphrase = "" }) { Text("Cancel") } },
        )
    }

    pendingRestore?.let { (root, count) ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore backup") },
            text = {
                Text(
                    "This file has study data and AI chats for up to $count item(s). Merge keeps what is " +
                        "already on this device and adds the backup's data. Replace clears those packs " +
                        "and chats first — their current notes, highlights, progress and chat history " +
                        "will be lost.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton({ pendingRestore = null; applyRestore(root, replace = false) }) { Text("Merge") }
            },
            dismissButton = {
                Row {
                    TextButton({ pendingRestore = null; applyRestore(root, replace = true) }) { Text("Replace") }
                    TextButton({ pendingRestore = null }) { Text("Cancel") }
                }
            },
        )
    }

    var page by rememberSaveable { mutableStateOf<String?>(initialCategory) }
    // Osler UI is one fixed look: dark surfaces with glass always on. The theme and glass controls
    // belong to Classic, where glass is optional (and dark-only while it is on).
    val oslerUi = s.uiStyle == 1
    val darkOnly = s.glass
    val modeOptions = if (darkOnly) listOf(ThemeMode.Dark, ThemeMode.System, ThemeMode.Black) else ThemeModeOptions
    val modeLabels = if (darkOnly) listOf("Dark", "System", "AMOLED") else ThemeModeLabels
    val modeIndex = modeOptions.indexOf(s.mode).let { if (it >= 0) it else 0 }
    val cats = listOf(
        SettingsCat("Appearance", "Interface style, theme, accent, icons", Icons.Rounded.Palette, Tone.Violet) {
        item {
            HairlineCard {
                Text("Interface style", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Segmented(listOf("Classic", "Osler UI"), s.uiStyle) { i ->
                    // Each style has its own default accent: Teal for Classic, Pandan lime for Osler UI.
                    val accent = when { i == 1 && s.accent == 0 -> 8; i == 0 && s.accent == 8 -> 0; else -> s.accent }
                    // Entering Classic with glass still on cannot render Light, so normalise it then.
                    val mode = if (i == 0 && s.glass && s.mode == ThemeMode.Light) ThemeMode.Dark else s.mode
                    onChange(s.copy(uiStyle = i, accent = accent, mode = mode))
                }
                Text(
                    if (oslerUi) "Osler UI: big hero Home, pill controls, icon-only dock, always dark with glass."
                    else "Classic: the original layout, with light, dark and AMOLED themes.",
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!oslerUi) {
                    Spacer(Modifier.height(14.dp))
                    Text("Theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Segmented(modeLabels, modeIndex) { onChange(s.copy(mode = modeOptions[it])) }
                    Text(
                        if (darkOnly) "Glass is dark-only. AMOLED turns every surface pure black."
                        else "Light, Dark, follow the system, or AMOLED for pure black.",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    SwitchRow("Glass theme", s.glass) {
                        onChange(s.copy(glass = it, mode = if (it && s.mode == ThemeMode.Light) ThemeMode.Dark else s.mode))
                    }
                    Text(
                        "Frosted translucent cards over a soft glowing background.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        "Osler UI always uses the dark glass look. Switch to Classic to change the theme or turn glass off.",
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SwitchRow("Pack icons", s.packIcons) { onChange(s.copy(packIcons = it)) }
                Text("Show each pack's icon.png (from the imported zip) on home and shelf cards.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SwitchRow("Highlight chip", s.showHighlightChip) { onChange(s.copy(showHighlightChip = it)) }
                Text(
                    "Show the visible Highlight chip in question and reader tool rows. Off: the long-press selection tooltip is the highlight path.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s.dynamicColor) {
                    Text("Accent", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Using your wallpaper colours. Turn off dynamic colour to pick an accent.",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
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
                }
                Text("Icons", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge)
                Text("Choose icon style used across Osler. Line follows Baton's single 2 dp stroke; Glyph follows Sleeve's thin typographic marks.", Modifier.padding(top = 2.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconStyleLabels.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { label ->
                                val i = IconStyleLabels.indexOf(label)
                                FilterPill(label, s.iconStyle.coerceIn(0, IconStyleLabels.size - 1) == i) { onChange(s.copy(iconStyle = i)) }
                            }
                        }
                    }
                }
            }
        }

        },
        SettingsCat("Study", "Question of the day, Doctordle and exam plan", Icons.Rounded.Lightbulb, Tone.Amber) {
        item {
            HairlineCard {
                SwitchRow("Question of the day", s.qotdEnabled) {
                    onChange(s.copy(qotdEnabled = it))
                    com.osler.app.data.AppLog.i("Settings", "QOTD ${if (it) "enabled" else "disabled"}")
                }
                Text(
                    if (s.qotdEnabled) "Shows one question a day on Home and in Study. Your streak counts answered days."
                    else "QOTD is hidden and won’t be picked until you turn it on.",
                    Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            HairlineCard {
                SwitchRow("Doctordle", s.doctordleEnabled) {
                    onChange(s.copy(doctordleEnabled = it))
                    com.osler.app.data.AppLog.i("Settings", "Doctordle ${if (it) "enabled" else "disabled"}")
                }
                Text(
                    if (s.doctordleEnabled) "One diagnosis case a day in More › Doctordle, with streak analysis and no repeats until the pool runs out."
                    else "Doctordle is hidden in More and won't be picked until you turn it on.",
                    Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        },
        SettingsCat("Diagnostics", "Logs for debugging import and QOTD issues", Icons.Rounded.Tune, Tone.Teal) {
        item {
            HairlineCard {
                SwitchRow("Debug logging", s.debugLogging) {
                    onChange(s.copy(debugLogging = it))
                    com.osler.app.data.AppLog.setDebugEnabled(it)
                    com.osler.app.data.AppLog.i("Settings", "Debug logging ${if (it) "enabled" else "disabled"}")
                }
                Text("Keeps detailed debug events in memory for this session. Info/warnings/errors are always recorded.", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                com.osler.app.ui.components.PillButton("Open logs", onLogs, Modifier.fillMaxWidth())
            }
        }
        },
        SettingsCat("Navigation", "Bottom bar items and position", Icons.Rounded.Tune, Tone.Blue) {
        item {
            HairlineCard {
                Text("Position", style = MaterialTheme.typography.labelLarge)
                Text(
                    when (s.dockPosition) {
                        1 -> "The bar floats at the top of the screen."
                        2 -> "The bar is hidden; Home is still the first screen you land on."
                        else -> "The bar floats at the bottom of the screen."
                    },
                    Modifier.padding(top = 2.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Segmented(listOf("Bottom", "Top", "Hidden"), s.dockPosition.coerceIn(0, 2)) { onChange(s.copy(dockPosition = it)) }
            }
        }
        val bar = dockDests(s.dockRoutes)
        val setBar: (List<TopDest>) -> Unit = { next -> onChange(s.copy(dockRoutes = next.map { it.route })) }
        item {
            HairlineCard {
                Text("Items", style = MaterialTheme.typography.labelLarge)
                Text(
                    "${bar.size} of $MaxDock slots used. Home always stays in the bar, and it needs at least $MinDock screens.",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        bar.forEachIndexed { index, dest ->
            item(key = "nav-in-" + dest.route) {
                DockRow(
                    dest = dest,
                    index = index,
                    last = bar.lastIndex,
                    canRemove = dest != TopDest.Shelf && bar.size > MinDock,
                    onMove = { from, to -> setBar(bar.toMutableList().also { it.add(to, it.removeAt(from)) }) },
                    onRemove = { setBar(bar - dest) },
                )
            }
        }
        val rest = TopDest.entries.filter { it !in bar }
        if (rest.isNotEmpty()) {
            item(key = "nav-more-title") { SectionLabel("Add a screen", Modifier.padding(top = 12.dp)) }
            rest.forEach { dest ->
                item(key = "nav-out-" + dest.route) {
                    DockAddRow(dest, enabled = bar.size < MaxDock) { setBar(bar + dest) }
                }
            }
        }
        item(key = "nav-reset") {
            NavRow(
                Icons.Rounded.Replay, Tone.Rose, "Reset the bar", "Home, Library, Q-Bank, Tools and More",
                onClick = { onChange(s.copy(dockRoutes = DockDefault, dockPosition = 0)) },
            )
        }
        },
        SettingsCat("Question bank", "List style", Icons.Rounded.Checklist, Tone.Teal) {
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
        SettingsCat("Reader", "Text size and content font", Icons.Rounded.MenuBook, Tone.Blue) {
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
        item {
            HairlineCard {
                Text("Content font", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Used for articles, question stems and explanations. The interface keeps its own font.",
                    Modifier.padding(top = 2.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FontChoice(
                    name = "Default (Merriweather)",
                    selected = s.contentFont.isBlank(),
                    onClick = { onChange(s.copy(contentFont = "")) },
                )
                fonts.forEach { name ->
                    FontChoice(
                        name = name.substringBeforeLast('.'),
                        selected = s.contentFont == name,
                        onClick = { onChange(s.copy(contentFont = name)) },
                        onDelete = {
                            scope.launch {
                                withContext(Dispatchers.IO) { FontStore.delete(context, name) }
                                fonts = FontStore.list(context)
                                if (s.contentFont == name) onChange(s.copy(contentFont = ""))
                                val msg = "Removed ${name.substringBeforeLast('.')}."
                                fontStatus = msg
                                toast.show(msg)
                            }
                        },
                    )
                }
                Text(
                    fontStatus ?: "Import a .ttf or .otf file you already have on this phone.",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            NavRow(Icons.Rounded.Upload, Tone.Blue, "Import font", "Add a .ttf or .otf from this phone", onClick = {
                importFont.launch(
                    arrayOf(
                        "font/ttf", "font/otf", "application/x-font-ttf", "application/x-font-opentype",
                        "application/octet-stream",
                    )
                )
            })
        }

        },
        SettingsCat("Behaviour", "Dynamic colour, haptics, motion", Icons.Rounded.Tune, Tone.Amber) {
        item {
            HairlineCard(padding = 16.dp) {
                SwitchRow("Dynamic color (Android 12+)", s.dynamicColor) { onChange(s.copy(dynamicColor = it)) }
                SwitchRow("Haptic feedback", s.haptics) { onChange(s.copy(haptics = it)) }
                SwitchRow("Reduce motion", s.reduceMotion) { onChange(s.copy(reduceMotion = it)) }
            }
        }

        },
        SettingsCat("Library", "Modules and importing packs", Icons.Rounded.Style, Tone.Green) {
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
        SettingsCat("Study data", "Backup and restore", Icons.Rounded.FileDownload, Tone.Rose) {
        item {
            HairlineCard(padding = 16.dp) {
                Text(
                    "Your answers, review schedules, bookmarks, notes, highlights, AI chats and Doctordle data live only on this device. An encrypted backup lets you move them to another phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            NavRow(Icons.Rounded.FileDownload, Tone.Blue, "Export backup", "Save encrypted backup (device-only or passphrase)", onClick = {
                showExportDialog = true
            })
        }
        item {
            NavRow(Icons.Rounded.Upload, Tone.Amber, "Restore backup", "Merge study data from an Osler backup file", onClick = {
                restoreBackup.launch(arrayOf("application/zip", "application/json", "text/plain", "*/*"))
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
        SettingsCat("AI", "Optional Gemini assistant, off by default", Icons.Rounded.AutoAwesome, Tone.Violet) {
            // Tabs: Assistant (always), Model (only when a key exists), Keys (only when AI is on).
            val aiTabOptions = mutableListOf("Assistant")
            if (aiHasKey) aiTabOptions += "Model"
            if (s.aiConsent) aiTabOptions += "Keys"
            val aiTabIndex = aiTab.coerceIn(0, aiTabOptions.lastIndex.coerceAtLeast(0))
            val aiSelected = aiTabOptions.getOrElse(aiTabIndex) { "Assistant" }
            item {
                HairlineCard {
                    SectionLabel("AI settings")
                    Text(
                        "Assistant is always shown. Model appears once a key exists; Keys appears once " +
                            "the AI assistant is on.",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Segmented(aiTabOptions, aiTabIndex) { aiTab = it }
                }
            }
            when (aiSelected) {
                "Assistant" -> {
                item {
                    var promptSheetId by remember { mutableStateOf<String?>(null) }
                    var promptSheetMode by remember { mutableStateOf("pick") } // pick | view | edit
                    val sheetPrompt = aiPrompts.firstOrNull { it.id == promptSheetId }
                    var sheetName by remember(promptSheetId, promptSheetMode) { mutableStateOf(sheetPrompt?.name.orEmpty()) }
                    var sheetText by remember(promptSheetId, promptSheetMode) { mutableStateOf(sheetPrompt?.text.orEmpty()) }

                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HairlineCard {
                            SectionLabel("AI assistant (beta)")
                            SwitchRow("Use Gemini assistant", s.aiConsent) { onChange(s.copy(aiConsent = it)) }
                            Text(
                                "Off until you turn it on. When you ask a question, text from the module you " +
                                    "have open is sent to Google Gemini using your own API key. Questions and " +
                                    "answers stay in memory and are never put in a backup.",
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "AI can be wrong. Check important medical information against authoritative sources.",
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HairlineCard {
                            SectionLabel("Chat features")
                            SwitchRow("Suggestion chips", s.aiSuggestions) { onChange(s.copy(aiSuggestions = it)) }
                            SwitchRow("Show local sources", s.aiShowSources) { onChange(s.copy(aiShowSources = it)) }
                            SwitchRow("Allow image attachments", s.aiAllowImages) { onChange(s.copy(aiAllowImages = it)) }
                            SwitchRow("Online PubMed/PMC citations", s.aiOnlineSources) { onChange(s.copy(aiOnlineSources = it)) }
                            Text("Shows clickable PubMed/PMC links when the AI includes PMID/PMCID IDs. No automatic browsing.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SwitchRow("Prefer concise answers", s.aiConcise) { onChange(s.copy(aiConcise = it)) }
                            Text(
                                "Images are sent to Gemini only when you tap Ask. Local sources are opened inside Osler.",
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HairlineCard {
                            SectionLabel("Instructions / prompts")
                            Text(
                                "Tap a prompt to view, edit, or select it. The built-in safety rules always apply.",
                                Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                aiPrompts.forEach { p ->
                                    val active = s.aiActivePromptId == p.id
                                    HairlineCard(onClick = { promptSheetId = p.id; promptSheetMode = "pick" }) {
                                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                                Text(
                                                    p.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    if (active) "Active prompt" else "Tap to view / edit / select",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            if (active) {
                                                Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                    }
                                }
                            }
                            PillButton(
                                "New prompt",
                                onClick = {
                                    val fresh = com.osler.app.data.AiPrompts.newPrompt()
                                    val updated = com.osler.app.data.AiPrompts.upsert(s, fresh)
                                    onChange(updated)
                                    promptSheetId = fresh.id
                                    promptSheetMode = "edit"
                                    toast.show("New prompt added.")
                                },
                                modifier = Modifier.padding(top = 10.dp),
                                height = 46.dp,
                                filled = false,
                            )
                        }
                    }

                    if (sheetPrompt != null) {
                        androidx.compose.material3.ModalBottomSheet(
                            onDismissRequest = { promptSheetId = null },
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(sheetPrompt.name, style = MaterialTheme.typography.titleMedium)
                                if (promptSheetMode == "pick") {
                                    Text(
                                        "Choose an action for this prompt.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        PillButton("View", onClick = { promptSheetMode = "view" }, Modifier.weight(1f), height = 46.dp)
                                        PillButton("Edit", onClick = {
                                            promptSheetMode = "edit"; sheetName = sheetPrompt.name; sheetText = sheetPrompt.text
                                        }, Modifier.weight(1f), height = 46.dp, filled = false)
                                    }
                                    PillButton("Select", onClick = {
                                        onChange(s.copy(aiActivePromptId = sheetPrompt.id))
                                        promptSheetId = null
                                        toast.show("Active prompt: ${sheetPrompt.name}.")
                                    }, Modifier.fillMaxWidth(), height = 46.dp, filled = false)
                                } else if (promptSheetMode == "edit") {
                                    OutlinedTextField(
                                        value = sheetName,
                                        onValueChange = { sheetName = it.take(com.osler.app.data.AiPrompts.MAX_NAME) },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.large,
                                        label = { Text("Name") },
                                    )
                                    OutlinedTextField(
                                        value = sheetText,
                                        onValueChange = { sheetText = it.take(AiClient.MAX_PERSONA_CHARS) },
                                        modifier = Modifier.fillMaxWidth(),
                                        minLines = 6,
                                        maxLines = 14,
                                        shape = MaterialTheme.shapes.large,
                                        label = { Text("Instructions") },
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        PillButton("Save", onClick = {
                                            val updated = com.osler.app.data.AiPrompts.upsert(
                                                s, sheetPrompt.copy(name = sheetName, text = sheetText),
                                            ).copy(aiActivePromptId = sheetPrompt.id)
                                            onChange(updated)
                                            promptSheetId = null
                                            toast.show("Prompt saved and selected.")
                                        }, Modifier.weight(1f), height = 46.dp)
                                        PillButton("Cancel", onClick = { promptSheetMode = "pick" }, Modifier.weight(1f), height = 46.dp, filled = false)
                                    }
                                } else {
                                    HairlineCard {
                                        Text(
                                            sheetPrompt.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        PillButton("Select", onClick = {
                                            onChange(s.copy(aiActivePromptId = sheetPrompt.id))
                                            promptSheetId = null
                                            toast.show("Active prompt: ${sheetPrompt.name}.")
                                        }, Modifier.weight(1f), height = 46.dp)
                                        PillButton("Edit", onClick = {
                                            promptSheetMode = "edit"; sheetName = sheetPrompt.name; sheetText = sheetPrompt.text
                                        }, Modifier.weight(1f), height = 46.dp, filled = false)
                                    }
                                }
                                if (promptSheetMode != "edit") {
                                    if (sheetPrompt.id == com.osler.app.data.AiPrompts.DEFAULT_ID) {
                                        PillButton("Reset default", onClick = {
                                            val updated = com.osler.app.data.AiPrompts.resetDefault(s)
                                            onChange(updated)
                                            promptSheetId = com.osler.app.data.AiPrompts.DEFAULT_ID
                                            promptSheetMode = "pick"
                                            toast.show("Default prompt restored.")
                                        }, Modifier.fillMaxWidth(), height = 46.dp, filled = false)
                                    } else {
                                        PillButton("Delete", onClick = {
                                            val updated = com.osler.app.data.AiPrompts.delete(s, sheetPrompt.id)
                                            onChange(updated)
                                            promptSheetId = null
                                            toast.show("Prompt deleted.")
                                        }, Modifier.fillMaxWidth(), height = 46.dp, filled = false)
                                    }
                                }
                            }
                        }
                    }
                }
                }
                "Model" -> item {
                    HairlineCard {
                        SectionLabel("Model")
                        Text(
                            "Models are fetched from Google with your key. Flash is faster; Pro is more " +
                                "capable and may cost more.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(
                                "Fetch models",
                                onClick = { fetchModelsAction() },
                                modifier = Modifier.weight(1f),
                                enabled = !aiFetchingModels,
                            )
                            PillButton(
                                "Auto economical",
                                onClick = {
                                    val pick = com.osler.app.data.AiClient.pickEconomicalModel(aiModels)
                                    if (pick == null) {
                                        toast.show("Fetch models first.")
                                    } else {
                                        onChange(s.copy(aiModel = pick))
                                        toast.show("Model set to $pick")
                                        AppLog.i("AI", "Auto-selected economical model", pick)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                filled = false,
                                enabled = aiModels.isNotEmpty(),
                            )
                        }
                        aiModelStatus?.let { status ->
                            Text(
                                status,
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (aiModels.isEmpty()) {
                            Text(
                                "No models fetched yet.",
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                "Pick one:",
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                aiModels.forEach { m ->
                                    val selected = s.aiModel == m
                                    HairlineCard(
                                        onClick = {
                                            onChange(s.copy(aiModel = m))
                                            toast.show("Model set to $m.")
                                        },
                                    ) {
                                        Row(
                                            Modifier,
                                            Arrangement.SpaceBetween,
                                            Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                m,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            )
                                            if (selected) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    null,
                                                    Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "Keys" -> item {
                    HairlineCard {
                        SectionLabel("Your API keys")
                        Text(
                            "Stored encrypted on this device and sent only to Google. The list shows " +
                                "masked labels; the last four characters identify the key.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (aiKeys.isEmpty()) {
                            Text(
                                "No keys saved yet.",
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        aiKeys.forEach { k ->
                            Row(
                                Modifier.padding(top = 6.dp),
                                Arrangement.SpaceBetween,
                                Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        k.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    if (k.isExhausted) {
                                        Text(
                                            "Quota spent on this key.",
                                            Modifier.padding(top = 2.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                                PillButton(
                                    "Remove",
                                    onClick = {
                                        aiKeyStore.removeKey(k.id)
                                        refreshAiKeys()
                                        toast.show("Key removed.")
                                    },
                                    height = 40.dp,
                                    filled = false,
                                )
                            }
                        }
                        OutlinedTextField(
                            value = aiKeyInput,
                            onValueChange = { aiKeyInput = it.take(256) },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            singleLine = true,
                            shape = MaterialTheme.shapes.large,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            placeholder = {
                                Text(
                                    if (aiKeys.isEmpty()) "Paste a Gemini API key" else "Add another key",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                        )
                        aiKeyError?.let { error ->
                            Text(
                                error,
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        aiKeyStatus?.let { status ->
                            Text(
                                status,
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(
                                "Save key",
                                onClick = { saveKeyAction() },
                                Modifier.weight(1f),
                                height = 46.dp,
                                enabled = aiKeyInput.isNotBlank() && !aiTestingKey,
                            )
                        }
                    }
                }
            }
        },SettingsCat("About", "Version, licence and credits", Icons.Rounded.Info, Tone.Teal) {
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
                val available = update.available
                if (available != null) {
                    Text(
                        "Version ${available.version} is available.",
                        Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Release notes", onClick = {
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(available.url))
                                )
                            }
                        }, Modifier.weight(1f), tonal = true, height = 46.dp)
                        PillButton("Later", onSnoozeUpdate, Modifier.weight(1f), filled = false, height = 46.dp)
                    }
                } else {
                    Text(
                        when {
                            update.checking -> "Checking for updates…"
                            update.checked -> "You're on the latest version."
                            else -> "Update checks ask GitHub for the latest release. No account, no analytics."
                        },
                        Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!update.checking) {
                        Text(
                            "Check for updates",
                            Modifier.padding(top = 6.dp).heightIn(min = 44.dp).wrapContentHeight()
                                .tap(Role.Button, onClick = onCheckUpdate),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        },
    )
    val current = cats.firstOrNull { it.title == page }
    val openedDirect = !initialCategory.isNullOrBlank()
    BackHandler(enabled = current != null) {
        if (openedDirect && page == initialCategory && onBack != null) onBack() else page = null
    }
    val body: LazyListScope.() -> Unit = {
        cats.forEach { c -> item { NavRow(c.icon, c.tone, c.title, c.summary, { page = c.title }) } }
    }
    if (current != null) {
        Column(Modifier.fillMaxSize()) {
            BackBar(current.title, { if (openedDirect && page == initialCategory && onBack != null) onBack() else page = null })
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

/** Radio-style row for a content font; imported rows get a delete action. */
@Composable
private fun FontChoice(name: String, selected: Boolean, onClick: () -> Unit, onDelete: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).tap(Role.RadioButton, onClick = onClick),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (selected) cs.primary else cs.outlineVariant, CircleShape),
                Alignment.Center,
            ) {
                if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(cs.primary))
            }
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onDelete != null) {
            Box(Modifier.size(44.dp).tap(Role.Button, onClick = onDelete), Alignment.Center) {
                Icon(Icons.Rounded.Delete, "Delete $name", Modifier.size(20.dp), tint = cs.onSurfaceVariant)
            }
        }
    }
}

/** One bar slot in Settings › Navigation: reorder with the arrows, remove anything but Home. */
@Composable
private fun DockRow(
    dest: TopDest,
    index: Int,
    last: Int,
    canRemove: Boolean,
    onMove: (Int, Int) -> Unit,
    onRemove: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconChip(dest.dockIcon(), dest.dockTone, size = 40.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(dest.label, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1)
                Text(
                    if (dest == TopDest.Shelf) "Always in the bar" else "Slot ${index + 1}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            IconButton({ onMove(index, index - 1) }, enabled = index > 0, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.ExpandLess, "Move ${dest.label} up", Modifier.size(20.dp))
            }
            IconButton({ onMove(index, index + 1) }, enabled = index < last, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.ExpandMore, "Move ${dest.label} down", Modifier.size(20.dp))
            }
            if (canRemove) IconButton(onRemove, Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Close, "Remove ${dest.label} from the bar", Modifier.size(18.dp))
            }
        }
    }
}

/** A destination that is not in the bar yet; the add button is off while the bar is full. */
@Composable
private fun DockAddRow(dest: TopDest, enabled: Boolean, onAdd: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconChip(dest.dockIcon(), dest.dockTone, size = 40.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(dest.label, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1)
                Text("Not in the bar", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            IconButton(onAdd, enabled = enabled, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Add, "Add ${dest.label} to the bar", Modifier.size(20.dp))
            }
        }
    }
}
