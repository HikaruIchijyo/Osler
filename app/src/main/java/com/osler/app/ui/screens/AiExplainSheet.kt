package com.osler.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.AiChatMessage
import com.osler.app.data.AiChatStore
import com.osler.app.data.AiClient
import com.osler.app.data.AiContext
import com.osler.app.data.AiKeyStore
import com.osler.app.data.AppLog
import com.osler.app.data.AiPrompts
import com.osler.app.data.SettingsStore
import com.osler.app.data.Tone
import com.osler.app.ui.theme.AppSettings
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.IconChip
import com.osler.app.ui.components.SectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AiExplainRequest(
    val contextKey: String,
    val contextType: String,
    val title: String,
    val prompt: String,
    val folder: String = "",
    val moduleTitle: String = "",
    val qid: Int? = null,
    val docId: Int? = null,
    val contextJson: String = "",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiExplainSheet(
    request: AiExplainRequest,
    onDismiss: () -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val req = request
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val keyStore = remember { AiKeyStore(context) }
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = AppSettings())
    val chatStore = remember { AiChatStore(context) }

    var loading by remember(req.contextKey) { mutableStateOf(true) }
    var answer by remember(req.contextKey) { mutableStateOf<String?>(null) }
    var error by remember(req.contextKey) { mutableStateOf<String?>(null) }
    var threadId by remember(req.contextKey) { mutableStateOf<String?>(null) }

    fun lastAssistantText(id: String): String? {
        val t = chatStore.load(id) ?: return null
        return t.messages.lastOrNull { it.role == "assistant" }?.text?.takeIf { it.isNotBlank() }
    }

    fun resolveThread(): String {
        val t = chatStore.openOrCreateContext(
            contextKey = req.contextKey,
            folder = req.folder,
            moduleTitle = req.moduleTitle,
            title = req.title,
            contextType = req.contextType,
            contextJson = req.contextJson,
        )
        threadId = t.id
        return t.id
    }

    suspend fun generate(force: Boolean) {
        loading = true
        error = null
        val id = withContext(Dispatchers.IO) { resolveThread() }
        threadId = id
        val cached = if (!force) withContext(Dispatchers.IO) { lastAssistantText(id) } else null
        if (cached != null) {
            answer = cached
            loading = false
            return
        }
        val consent = withContext(Dispatchers.IO) { settingsStore.settings.first().aiConsent }
        val hasStoredKey = withContext(Dispatchers.IO) { keyStore.hasKey() }
        if (!consent || !hasStoredKey) {
            loading = false
            error = null
            answer = null
            return
        }
        val prompt = req.prompt.take(AiContext.MAX_QUESTION_CHARS)
        val result = withContext(Dispatchers.IO) {
            val s = settingsStore.settings.first()
            val packCtx = AiContext.build(context, req.folder, req.qid, req.docId)
            val ctx = listOf(packCtx, req.contextJson.takeIf { it.isNotBlank() && packCtx.isBlank() }.orEmpty())
                .filter { it.isNotBlank() }
                .joinToString("\n\n")
            val (allKeys, hasSaved) = keyStore.loadKeys() to keyStore.hasKey()
            val promptText = AiPrompts.activeText(s)
            AiClient.generateWithFallback(
                keys = allKeys,
                hasSavedKeys = hasSaved,
                model = s.aiModel,
                context = ctx,
                history = emptyList(),
                question = prompt,
                persona = promptText,
                isExhausted = { keyStore.isExhausted(it) },
                markExhausted = { kid, until -> keyStore.markExhausted(kid, until) },
                clearExhausted = { keyStore.clearExhausted(it) },
            )
        }
        when (result) {
            is AiClient.Result.Ok -> {
                withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    // Avoid duplicate prompt if it was already the last user message.
                    val existing = chatStore.load(id)
                    val lastUser = existing?.messages?.lastOrNull { it.role == "user" }?.text
                    if (lastUser != prompt) {
                        chatStore.appendMessage(id, AiChatMessage(role = "user", text = prompt, at = now))
                    }
                    chatStore.appendMessage(id, AiChatMessage(role = "assistant", text = result.value, at = now + 1))
                }
                answer = result.value
                loading = false
            }
            is AiClient.Result.Err -> {
                AppLog.w("AiExplain", "Explain failed", "key=${req.contextKey}: ${result.message}")
                error = result.message
                loading = false
            }
        }
    }

    val hasKey = remember(req.contextKey) { keyStore.hasKey() }
    val canUseAi = settings.aiConsent && hasKey

    LaunchedEffect(req.contextKey) {
        // Run once per context. Read settings/key inside generate() to avoid restarts from async settings load.
        // If cancelled by composition leave, ignore silently (sheet dismissed).
        try {
            generate(force = false)
        } catch (_: kotlinx.coroutines.CancellationException) {
            // composition left / sheet dismissed; no UI error
        } catch (t: Throwable) {
            AppLog.w("AiExplain", "Explain failed", "key=${req.contextKey}: ${t.message}", t)
            error = t.message ?: "AI request failed."
            loading = false
        }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surface,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconChip(Icons.Rounded.AutoAwesome, Tone.Amber, size = 40.dp, radius = 13.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Ask AI", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text(req.title, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2)
                    }
                }
            }
            when {
                loading -> item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Getting explanation…", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
                !canUseAi -> item {
                    HairlineCard(padding = 16.dp) {
                        Text("AI setup required", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                        Text("Add your Gemini API key and enable AI to get explanations.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        FilledTonalButton(onClick = onOpenAiSettings, modifier = Modifier.padding(top = 10.dp)) {
                            androidx.compose.material3.Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Set up AI")
                        }
                    }
                }
                error != null -> item {
                    HairlineCard(padding = 16.dp) {
                        Text("Couldn't get explanation", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                        Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { scope.launch { generate(force = true) } }) { Text("Try again") }
                        }
                    }
                }
                answer != null -> {
                    item { SectionLabel("Explanation") }
                    item { HairlineCard(padding = 16.dp) { SafeRichText(answer.orEmpty()) } }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { scope.launch { generate(force = true) } }) {
                                androidx.compose.material3.Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Regenerate")
                            }
                            Button(onClick = { threadId?.let(onOpenChat) }, modifier = Modifier.weight(1f), enabled = threadId != null) {
                                Text("Continue in AI chat")
                            }
                        }
                    }
                }
            }
        }
    }
}
