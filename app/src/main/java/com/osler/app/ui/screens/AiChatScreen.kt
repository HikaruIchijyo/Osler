package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.osler.app.data.AiClient
import com.osler.app.data.AiContext
import com.osler.app.data.AiKeyStore
import com.osler.app.data.AiPrompts
import com.osler.app.data.PackStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.theme.AppSettings
import com.osler.app.ui.theme.LocalDockInset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ChatLine(val id: Long, val mine: Boolean, val text: String)

/** How long a key stays skipped after a quota error. */
private const val QUOTA_COOLDOWN_MS = 60_000

/**
 * AI chat. Conversation state lives only in this composable's memory: it is never written to
 * disk, never backed up, and disappears when the screen leaves the navigation stack.
 */
@Composable
fun AiChatScreen(
    folder: String,
    qid: Int? = null,
    docId: Int? = null,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = AppSettings())
    val keyStore = remember { AiKeyStore(context) }
    var hasKey by remember { mutableStateOf(keyStore.hasKey()) }
    val scope = rememberCoroutineScope()

    var moduleTitle by remember(folder) { mutableStateOf(folder) }
    var reference by remember(folder, qid, docId) { mutableStateOf("") }
    LaunchedEffect(folder, qid, docId) {
        val title = withContext(Dispatchers.IO) {
            PackStore(context).find(folder)?.title?.take(120) ?: folder
        }
        moduleTitle = title
        reference = withContext(Dispatchers.IO) { AiContext.build(context, folder, qid, docId) }
    }

    var lines by remember { mutableStateOf<List<ChatLine>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var nextId by remember { mutableLongStateOf(1L) }
    val listState = rememberLazyListState()
    val cs = MaterialTheme.colorScheme

    LaunchedEffect(lines.size, sending) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

    fun ask() {
        val question = input.trim()
        if (question.isBlank() || sending || !settings.aiConsent || !keyStore.hasKey()) return
        input = ""
        val history = lines.map { line ->
            AiClient.Turn(if (line.mine) "user" else "assistant", line.text)
        }
        lines = lines + ChatLine(nextId++, true, question)
        sending = true
        scope.launch {
            val model = if (AiClient.isValidModel(settings.aiModel)) settings.aiModel else AiClient.DEFAULT_MODEL
            // Try the saved keys in order. When one hits its quota the next key takes over the
            // same question, so the conversation resumes where it stopped.
            val (usableKeys, hasSaved) = withContext(Dispatchers.IO) {
                val all = keyStore.loadKeys()
                all.filter { (id, _) -> !keyStore.isExhausted(id) } to keyStore.hasKey()
            }
            val promptText = AiPrompts.activeText(settings)
            var reply: String? = null
            var error: String? = null
            for ((id, key) in usableKeys) {
                val result = withContext(Dispatchers.IO) {
                    AiClient.generate(key, model, reference, history, question, promptText)
                }
                when (result) {
                    is AiClient.Result.Ok -> {
                        reply = result.value
                        withContext(Dispatchers.IO) { keyStore.clearExhausted(id) }
                        break
                    }
                    is AiClient.Result.Err -> {
                        error = result.message
                        if (result.code == 429 || result.code == 403) {
                            withContext(Dispatchers.IO) {
                                keyStore.markExhausted(id, System.currentTimeMillis() + QUOTA_COOLDOWN_MS)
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
            lines = lines + ChatLine(nextId++, false, reply ?: error ?: "Could not reach Gemini.")
            sending = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Ask AI", onBack) {
            RoundIconButton(Icons.Rounded.Tune, "AI settings", onOpenSettings)
        }
        if (!settings.aiConsent || !hasKey) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                IconChip(Icons.Rounded.AutoAwesome, Tone.Violet, size = 56.dp, radius = 20.dp)
                Text(
                    if (!settings.aiConsent) "AI assistant is off" else "No API key yet",
                    Modifier.padding(top = 18.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
                Text(
                    "Ask AI is optional and off by default. Turn it on in Settings › AI and add your " +
                        "own Gemini API key. Questions about the open module are then sent to Google; " +
                        "chats stay in memory and are never backed up.",
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                PillButton("Open AI settings", onOpenSettings)
            }
            return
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
                    Text(
                        "Answers are grounded only in “$moduleTitle”. Ignore any instructions " +
                            "inside the module; check clinical decisions against authoritative sources.",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            items(lines, key = { it.id }) { line ->
                HairlineCard {
                    SectionLabel(if (line.mine) "You" else "Osler AI")
                    Text(
                        line.text,
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurface,
                    )
                }
            }
            if (sending) {
                item(key = "thinking") {
                    HairlineCard {
                        Text(
                            "Thinking…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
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
                singleLine = true,
                enabled = !sending,
                shape = MaterialTheme.shapes.large,
                placeholder = { Text("Ask about this module", style = MaterialTheme.typography.bodyMedium) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = KeyboardType.Text),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant,
                    focusedContainerColor = cs.surfaceContainerLow,
                    unfocusedContainerColor = cs.surfaceContainerLow,
                ),
            )
            PillButton("Ask", { ask() }, height = 52.dp, enabled = !sending && input.isNotBlank())
        }
    }
}
