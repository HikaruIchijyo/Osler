package com.osler.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.osler.app.data.*
import com.osler.app.ui.components.*
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.theme.AppSettings
import com.osler.app.ui.theme.LocalDockInset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ChatLine(val id: String, val mine: Boolean, val text: String, val at: Long = System.currentTimeMillis())

/** How long a key stays skipped after a quota error. */
private const val QUOTA_COOLDOWN_MS = 60_000

/**
 * AI chat. Messages are saved in the local SQLite chat DB (and included in StudyBackup) only
 * when the user explicitly sends a question / receives a reply. Nothing is auto-sent on open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(
    folder: String,
    qid: Int? = null,
    docId: Int? = null,
    chatId: String? = null,
    prefill: String? = null,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = AppSettings())
    val keyStore = remember { AiKeyStore(context) }
    val chatStore = remember { AiChatStore(context) }
    val scope = rememberCoroutineScope()

    var selectedFolder by remember(folder, chatId) { mutableStateOf(folder) }
    var moduleTitle by remember(folder, chatId) { mutableStateOf(folder) }
    var reference by remember(folder, qid, docId) { mutableStateOf("") }
    var modules by remember { mutableStateOf<List<PackInfo>>(emptyList()) }
    var showModulePicker by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        modules = withContext(Dispatchers.IO) {
            runCatching { PackStore(context).installedPacks() }.getOrDefault(emptyList())
        }
    }
    LaunchedEffect(selectedFolder, qid, docId) {
        if (selectedFolder.isBlank()) { moduleTitle = ""; reference = ""; return@LaunchedEffect }
        val title = withContext(Dispatchers.IO) {
            PackStore(context).find(selectedFolder)?.title?.take(120) ?: selectedFolder
        }
        moduleTitle = title
        reference = withContext(Dispatchers.IO) { AiContext.build(context, selectedFolder, qid, docId) }
    }

    var threadId by remember(chatId) { mutableStateOf(chatId) }
    var lines by remember(chatId) { mutableStateOf<List<ChatLine>>(emptyList()) }
    var loaded by remember(chatId) { mutableStateOf(chatId == null) }
    LaunchedEffect(chatId) {
        if (chatId.isNullOrBlank()) { loaded = true; return@LaunchedEffect }
        val t = withContext(Dispatchers.IO) { chatStore.load(chatId) }
        if (t != null) {
            if (selectedFolder.isBlank() && t.folder.isNotBlank()) selectedFolder = t.folder
            if (moduleTitle.isBlank() && t.moduleTitle.isNotBlank()) moduleTitle = t.moduleTitle
        }
        lines = t?.messages?.map { ChatLine(it.id, it.role == "user", it.text, it.at) }.orEmpty()
        loaded = true
    }

    var input by remember { mutableStateOf("") }
    var draftQuestion by remember(prefill, qid, docId, moduleTitle) { mutableStateOf<String?>(null) }
    LaunchedEffect(prefill, qid, docId, moduleTitle, loaded) {
        if (!loaded) return@LaunchedEffect
        if (lines.isNotEmpty()) { draftQuestion = null; return@LaunchedEffect }
        val draft = when {
            qid != null -> {
                val q = withContext(Dispatchers.IO) {
                    val f = folder
                    if (f.isBlank()) null
                    else {
                        val pack = PackStore(context).find(f) ?: return@withContext null
                        PackRepository(context).questions(pack, questionIds = listOf(qid)).firstOrNull()?.stem
                    }
                }
                q ?: "Explain this question and why the correct answer is right."
            }
            !prefill.isNullOrBlank() -> prefill
            docId != null -> "Summarize this article and give key clinical points."
            moduleTitle.isNotBlank() -> "Help me study $moduleTitle."
            else -> ""
        }
        draftQuestion = draft.take(AiContext.MAX_QUESTION_CHARS).takeIf { it.isNotBlank() }
    }
    var sending by remember { mutableStateOf(false) }
    var networkError by remember { mutableStateOf<String?>(null) }
    var lastFailedQuestion by remember { mutableStateOf<String?>(null) }
    var currentJob by remember { mutableStateOf<Job?>(null) }
    val listState = rememberLazyListState()
    val cs = MaterialTheme.colorScheme

    LaunchedEffect(lines.size, sending) {
        if (lines.isNotEmpty()) listState.animateScrollToItem((lines.size - 1 + if (sending) 1 else 0).coerceAtLeast(0))
    }

    fun ensureThread(firstUserText: String): String {
        val existing = threadId
        if (!existing.isNullOrBlank()) return existing
        val created = chatStore.create(folder = selectedFolder, moduleTitle = moduleTitle, firstUserText = firstUserText)
        threadId = created.id
        return created.id
    }

    fun preflightNetwork(): String? {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return "Internet permission is not granted for Osler. Allow network access in App info, then try again."
        }
        val hasNet = try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val net = cm?.activeNetwork
            val caps = net?.let { cm.getNetworkCapabilities(it) }
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } catch (_: SecurityException) {
            // Missing ACCESS_NETWORK_STATE at runtime; allow the request and let the HTTP layer report errors.
            true
        }
        if (!hasNet) {
            return "No internet connection. If Wi-Fi/mobile data is on, check that Osler's app network access is allowed (some systems block per-app internet)."
        }
        return null
    }

    fun ask() {
        val question = input.trim().ifBlank { draftQuestion?.trim().orEmpty() }
        if (question.isBlank() || sending || !settings.aiConsent || !keyStore.hasKey()) return
        val preflight = preflightNetwork()
        if (preflight != null) {
            networkError = preflight
            return
        }
        val isRetry = question == lastFailedQuestion
        input = ""
        draftQuestion = null
        networkError = null
        lastFailedQuestion = null
        val baseLines = if (isRetry && lines.lastOrNull()?.mine == false) lines.dropLast(1) else lines
        val history = baseLines.map { line -> AiClient.Turn(if (line.mine) "user" else "assistant", line.text) }
        val existingUser = if (isRetry) baseLines.lastOrNull()?.takeIf { it.mine && it.text == question } else null
        val userLine = existingUser ?: ChatLine(java.util.UUID.randomUUID().toString(), true, question)
        if (existingUser == null) lines = baseLines + userLine else lines = baseLines
        sending = true
        currentJob?.cancel()
        currentJob = scope.launch {
            try {
                val id = withContext(Dispatchers.IO) {
                    val tid = ensureThread(question)
                    if (existingUser == null) chatStore.appendMessage(tid, AiChatMessage(id = userLine.id, role = "user", text = question, at = userLine.at))
                    chatStore.touchMeta(tid, folder = selectedFolder, moduleTitle = moduleTitle)
                    tid
                }
                val (usableKeys, hasSaved) = withContext(Dispatchers.IO) {
                    val all = keyStore.loadKeys()
                    all.filter { (kid, _) -> !keyStore.isExhausted(kid) } to keyStore.hasKey()
                }
                val promptText = AiPrompts.activeText(settings)
                var reply: String? = null
                var error: String? = null
                var model = if (AiClient.isValidModel(settings.aiModel)) settings.aiModel else AiClient.DEFAULT_MODEL
                // Auto economical selection: when default/blank/invalid, prefer cheap capable flash-lite/flash.
                if (settings.aiModel.isBlank() || settings.aiModel == AiClient.DEFAULT_MODEL || !AiClient.isValidModel(settings.aiModel)) {
                    val firstKey = usableKeys.firstOrNull()?.second
                    if (firstKey != null) {
                        val fetched = withContext(Dispatchers.IO) { AiClient.fetchModels(firstKey) }
                        if (fetched is AiClient.Result.Ok) {
                            val pick = AiClient.pickEconomicalModel(fetched.value)
                            if (!pick.isNullOrBlank()) model = pick
                        }
                    }
                }
                for ((kid, key) in usableKeys) {
                    val result = withContext(Dispatchers.IO) {
                        AiClient.generate(key, model, reference, history, question, promptText)
                    }
                    when (result) {
                        is AiClient.Result.Ok -> {
                            reply = result.value
                            withContext(Dispatchers.IO) { keyStore.clearExhausted(kid) }
                            break
                        }
                        is AiClient.Result.Err -> {
                            error = result.message
                            if (result.code == 429 || result.code == 403) {
                                withContext(Dispatchers.IO) {
                                    keyStore.markExhausted(kid, System.currentTimeMillis() + QUOTA_COOLDOWN_MS)
                                }
                                continue
                            }
                            break
                        }
                    }
                }
                if (usableKeys.isEmpty()) {
                    error = if (hasSaved) {
                        "No usable API key right now (keys are cooling down after quota). Add another key or try again shortly."
                    } else {
                        "No API key found. Add your Gemini API key in Settings › AI."
                    }
                }
                val answer = reply ?: error ?: "Could not reach Gemini."
                val aiLine = ChatLine(java.util.UUID.randomUUID().toString(), false, answer)
                lines = lines + aiLine
                withContext(Dispatchers.IO) {
                    chatStore.appendMessage(id, AiChatMessage(id = aiLine.id, role = "assistant", text = answer, at = aiLine.at))
                    chatStore.touchMeta(id, folder = selectedFolder, moduleTitle = moduleTitle)
                }
                if (reply == null) {
                    networkError = error
                    lastFailedQuestion = question
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                if (currentJob === coroutineContext[kotlinx.coroutines.Job]) {
                    val stopped = ChatLine(java.util.UUID.randomUUID().toString(), false, "Stopped.")
                    lines = lines + stopped
                    networkError = "Request stopped."
                }
            } finally {
                if (currentJob === coroutineContext[kotlinx.coroutines.Job]) {
                    sending = false
                    currentJob = null
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Ask AI", onBack) {
            RoundIconButton(Icons.Rounded.Tune, "AI settings", onOpenSettings)
        }
        LazyColumn(
            Modifier.fillMaxSize().weight(1f),
            state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "grounding") {
                HairlineCard {
                    SectionLabel("This chat")
                    val grounding = when {
                        moduleTitle.isNotBlank() -> "Local reference: “$moduleTitle”. Only this selected module's local text may be used as context."
                        else -> "No module selected. You can ask general questions, or pick an installed module for grounded answers."
                    }
                    Text(grounding, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(if (moduleTitle.isBlank()) "Choose module" else "Change module", { showModulePicker = true }, height = 40.dp, filled = false)
                        if (moduleTitle.isNotBlank()) PillButton("Clear module", {
                            selectedFolder = ""; moduleTitle = ""; reference = ""
                        }, height = 40.dp, filled = false)
                    }
                    Text("Questions are sent to Gemini only when you tap Ask. Local chat history stays on this device.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            if (networkError != null) {
                item(key = "neterr") {
                    HairlineCard {
                        SectionLabel("Connection")
                        Text(networkError.orEmpty(), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (lastFailedQuestion != null && !sending) {
                                PillButton("Retry", {
                                    val q = lastFailedQuestion ?: return@PillButton
                                    input = q
                                    lastFailedQuestion = null
                                    networkError = null
                                    ask()
                                }, height = 40.dp)
                            }
                            PillButton("App network settings", {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    })
                                }
                            }, height = 40.dp, filled = false)
                            PillButton("AI settings", onOpenSettings, height = 40.dp, filled = false)
                        }
                    }
                }
            }
            val draft = draftQuestion
            if (lines.isEmpty() && !sending && draft != null) {
                item(key = "draft") {
                    HairlineCard {
                        SectionLabel("Draft question (not sent)")
                        SafeRichText(draft, Modifier.padding(top = 6.dp))
                        Text("Tap Ask to send this draft, or type your own question below.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            items(lines, key = { it.id }) { line ->
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                HairlineCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SectionLabel(if (line.mine) "You" else "Osler AI") }
                        Text(
                            "Copy",
                            Modifier.clickable { clipboard.setText(androidx.compose.ui.text.AnnotatedString(line.text)) }.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary,
                        )
                    }
                    SafeRichText(line.text, Modifier.padding(top = 6.dp))
                }
            }
            if (sending) {
                item(key = "thinking") {
                    HairlineCard { Text("Thinking…", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .imePadding()
                .padding(bottom = LocalDockInset.current),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(AiContext.MAX_QUESTION_CHARS) },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                singleLine = false,
                maxLines = 5,
                enabled = !sending,
                shape = MaterialTheme.shapes.large,
                placeholder = { Text("Ask a question (sent only when you tap Ask)", style = MaterialTheme.typography.bodyMedium) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default, keyboardType = KeyboardType.Text),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant,
                    focusedContainerColor = cs.surfaceContainerLow,
                    unfocusedContainerColor = cs.surfaceContainerLow,
                ),
            )
            if (sending) {
                PillButton("Stop", { currentJob?.cancel() }, height = 52.dp, filled = false)
            } else {
                PillButton("Ask", { ask() }, height = 52.dp, enabled = input.isNotBlank() || draftQuestion != null)
            }
        }
    }

    if (showModulePicker) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showModulePicker = false },
            containerColor = cs.surfaceContainerHigh.copy(alpha = 0.96f),
            contentColor = cs.onSurface,
            scrimColor = cs.scrim.copy(alpha = 0.32f),
            tonalElevation = 0.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Ask about a module", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text("Select an installed module to use as local context. No files are uploaded.", Modifier.padding(top = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                if (modules.isEmpty()) {
                    Text("No modules installed.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 420.dp)) {
                        items(modules, key = { it.folderName }) { p ->
                            HairlineCard(onClick = {
                                selectedFolder = p.folderName
                                moduleTitle = p.title
                                showModulePicker = false
                            }) {
                                Text(p.title, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                                val sub = listOfNotNull(p.type.takeIf { it.isNotBlank() }, p.version.takeIf { it.isNotBlank() }).joinToString(" · ")
                                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}
