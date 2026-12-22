package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.AiChatStore
import com.osler.app.data.AiChatThread
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.theme.LocalDockInset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiHomeScreen(
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { AiChatStore(context) }
    var chats by remember { mutableStateOf<List<AiChatThread>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    var renameFor by remember { mutableStateOf<AiChatThread?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    fun refresh() {
        scope.launch {
            chats = withContext(Dispatchers.IO) { store.list() }
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize()) {
        BackBar("AI chats", onBack) {
            RoundIconButton(Icons.Rounded.Tune, "AI settings", onOpenSettings)
            Spacer(Modifier.width(8.dp))
            RoundIconButton(Icons.Rounded.Add, "New chat", onNewChat)
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = LocalDockInset.current + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HairlineCard {
                    SectionLabel("Osler AI")
                    Text(
                        "Ask about any installed module or medical topic. Questions are sent to Gemini only when you tap Ask.",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    PillButton("New chat", onNewChat)
                }
            }
            item { SectionLabel("Recent chats") }
            if (loading) {
                item { Text("Loading…", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
            } else if (chats.isEmpty()) {
                item {
                    HairlineCard {
                        Text("No chats yet.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                        Text("Start a new chat to ask about a module or topic.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            } else {
                items(chats, key = { it.id }) { chat ->
                    val whenText = remember(chat.updatedAt) {
                        if (chat.updatedAt <= 0L) "" else SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(chat.updatedAt))
                    }
                    HairlineCard(onClick = { onOpenChat(chat.id) }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.Rounded.AutoAwesome, Tone.Violet, size = 40.dp, radius = 14.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(chat.title, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = listOfNotNull(chat.moduleTitle.takeIf { it.isNotBlank() }, whenText.takeIf { it.isNotBlank() }).joinToString(" · ")
                                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { renameFor = chat; renameDraft = chat.title }) {
                                androidx.compose.material3.Icon(Icons.Rounded.EditNote, contentDescription = "Rename chat", tint = cs.onSurfaceVariant)
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { store.delete(chat.id) }
                                    refresh()
                                }
                            }) {
                                androidx.compose.material3.Icon(Icons.Rounded.Delete, contentDescription = "Delete chat", tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    renameFor?.let { chat ->
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it.take(80) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                TextButton({
                    val id = chat.id
                    val name = renameDraft.trim().ifBlank { "New chat" }
                    scope.launch {
                        withContext(Dispatchers.IO) { store.rename(id, name) }
                        renameFor = null
                        refresh()
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ renameFor = null }) { Text("Cancel") } },
        )
    }
}
