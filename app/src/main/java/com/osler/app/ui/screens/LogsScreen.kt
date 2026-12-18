package com.osler.app.ui.screens

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.osler.app.data.AppLog
import com.osler.app.data.LogLevel
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.SectionLabel
import androidx.core.content.FileProvider

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LogsScreen(onBack: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Logs", "Logs screen opened") }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val toast = com.osler.app.ui.components.LocalToast.current
    var filter by remember { mutableStateOf<LogLevel?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val all = remember(tick) { AppLog.snapshot() }
    val list = remember(all, filter) { all.filter { filter == null || it.level == filter } }
    val state = rememberLazyListState()
    var copied by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(list.size, filter) {
        if (list.isNotEmpty()) state.animateScrollToItem((list.size - 1).coerceAtLeast(0))
    }

    fun shareLogs() {
        runCatching {
            val file = AppLog.writeToCache(context, filter)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Osler logs")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = android.content.ClipData.newRawUri("Osler logs", uri)
            }
            context.startActivity(Intent.createChooser(intent, "Share logs").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            toast.show("Share sheet opened.")
        }.onFailure {
            AppLog.e("Logs", "Share logs failed", it.message ?: "share failed", it)
            val msg = "Could not share logs: ${it.message}"
            copied = msg
            toast.show(msg)
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Logs", onBack)
        LazyColumn(state = state, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                HairlineCard {
                    Text("${all.size} events", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Shows app diagnostics. DEBUG appears only when debug logging is enabled in Settings.",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(AppLog.asText(filter)))
                            copied = "Copied all logs"
                            toast.show("Copied all logs.")
                        }) { Text("Copy all") }
                        TextButton(onClick = { shareLogs() }) { Text("Share file") }
                        TextButton(onClick = { AppLog.clear(); tick++; copied = "Logs cleared"; toast.show("Logs cleared.") }) { Text("Clear") }
                        TextButton(onClick = { tick++ }) { Text("Refresh") }
                    }
                    copied?.let {
                        Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All ${all.size}") })
                    FilterChip(selected = filter == LogLevel.INFO, onClick = { filter = LogLevel.INFO }, label = { Text("Info ${all.count { it.level == LogLevel.INFO }}") })
                    FilterChip(selected = filter == LogLevel.WARN, onClick = { filter = LogLevel.WARN }, label = { Text("Warn ${all.count { it.level == LogLevel.WARN }}") })
                    FilterChip(selected = filter == LogLevel.ERROR, onClick = { filter = LogLevel.ERROR }, label = { Text("Err ${all.count { it.level == LogLevel.ERROR }}") })
                    if (AppLog.isDebugEnabled() || all.any { it.level == LogLevel.DEBUG }) {
                        FilterChip(selected = filter == LogLevel.DEBUG, onClick = { filter = LogLevel.DEBUG }, label = { Text("Debug ${all.count { it.level == LogLevel.DEBUG }}") })
                    }
                }
            }
            if (list.isEmpty()) {
                item { HairlineCard { Text("No logs for this filter.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            }
            itemsIndexed(list, key = { i, e -> "${e.epochMs}-$i-${e.tag}" }) { _, e ->
                val line = e.line()
                HairlineCard(modifier = Modifier.combinedClickable(
                    onClick = { copied = "Long press to copy a log line" },
                    onLongClick = {
                        clipboard.setText(AnnotatedString(line))
                        copied = "Copied log line"
                        toast.show("Copied log line.")
                    }
                )) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(e.timeText(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(e.level.name, style = MaterialTheme.typography.labelSmall, color = when (e.level) {
                            LogLevel.ERROR -> MaterialTheme.colorScheme.error
                            LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
                            LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                            LogLevel.INFO -> MaterialTheme.colorScheme.primary
                        })
                        Text(e.tag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(e.message, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface)
                    if (e.detail.isNotBlank()) {
                        Text(e.detail, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
