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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import android.util.Base64

private data class ChatLine(
    val id: String,
    val mine: Boolean,
    val text: String,
    val at: Long = System.currentTimeMillis(),
    val sources: List<ChatSource> = emptyList(),
    val hasImage: Boolean = false,
)
private data class ChatSource(
    val title: String,
    val folder: String = "",
    val kind: String = "",
    val itemId: Int = -1,
    val url: String = "",
)

private fun parseSources(text: String): Pair<String, List<ChatSource>> {
    val marker = "```osler-sources"
    val start = text.indexOf(marker)
    if (start < 0) return text to emptyList()
    val end = text.indexOf("```", start + marker.length)
    if (end < 0) return text to emptyList()
    val json = text.substring(start + marker.length, end).trim()
    val clean = (text.substring(0, start) + text.substring(end + 3)).trim()
    val out = runCatching {
        val arr = org.json.JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val itemId = o.optInt("itemId", -1)
                val folder = o.optString("folder").trim()
                val kind = o.optString("kind").trim().lowercase()
                val title = o.optString("title").trim().ifBlank { kind.ifBlank { "Source" } }
                if (itemId > 0 && folder.isNotBlank() && kind in setOf("library","drug","question","flashcard")) {
                    add(ChatSource(title.take(80), folder.take(120), kind, itemId))
                }
            }
        }.take(5)
    }.getOrDefault(emptyList())
    return clean to out
}

private val PMID_RE = Regex("""(?i)(?:\bpmid\s*[:#]?\s*|pubmed\.ncbi\.nlm\.nih\.gov/)(\d{4,10})""")
private val PMCID_RE = Regex("""(?i)(?:\bpmc\s*[:#]?\s*|pmcid\s*[:#]?\s*|ncbi\.nlm\.nih\.gov/pmc/articles/)(PMC?\d{3,10})""")

private fun parsePubMedCitations(text: String): List<ChatSource> {
    val out = linkedMapOf<String, ChatSource>()
    PMCID_RE.findAll(text).forEach { m ->
        val raw = m.groupValues[1].uppercase()
        val id = if (raw.startsWith("PMC")) raw else "PMC$raw"
        val url = "https://pmc.ncbi.nlm.nih.gov/articles/$id/"
        out[url] = ChatSource(title = id, kind = "pmc", url = url)
    }
    PMID_RE.findAll(text).forEach { m ->
        val id = m.groupValues[1]
        val url = "https://pubmed.ncbi.nlm.nih.gov/$id/"
        out[url] = ChatSource(title = "PMID $id", kind = "pmid", url = url)
    }
    return out.values.take(5).toList()
}

private fun sourcesToJson(sources: List<ChatSource>): String {
    if (sources.isEmpty()) return ""
    return runCatching {
        val arr = org.json.JSONArray()
        sources.take(8).forEach { s ->
            arr.put(org.json.JSONObject().apply {
                put("title", s.title)
                put("folder", s.folder)
                put("kind", s.kind)
                put("itemId", s.itemId)
                put("url", s.url)
            })
        }
        arr.toString()
    }.getOrDefault("")
}

private fun sourcesFromJson(json: String): List<ChatSource> {
    if (json.isBlank()) return emptyList()
    return runCatching {
        val arr = org.json.JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                val itemId = o.optInt("itemId", -1)
                val folder = o.optString("folder").trim()
                val kind = o.optString("kind").trim().lowercase()
                val title = o.optString("title").trim().ifBlank { kind.ifBlank { "Source" } }
                val okLocal = itemId > 0 && folder.isNotBlank() && kind in setOf("library","drug","question","flashcard")
                val okUrl = url.startsWith("https://pubmed.ncbi.nlm.nih.gov/") || url.startsWith("https://pmc.ncbi.nlm.nih.gov/articles/")
                if (okLocal || okUrl) add(ChatSource(title.take(80), folder.take(120), kind, itemId, if (okUrl) url else ""))
            }
        }.take(8)
    }.getOrDefault(emptyList())
}

/** How long a key stays skipped after a quota error. */
private const val QUOTA_COOLDOWN_MS = AiClient.QUOTA_COOLDOWN_MS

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
    initialReference: String = "",
    onThreadCreated: (String) -> Unit = {},
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSource: (folder: String, kind: String, itemId: Int) -> Unit = { _, _, _ -> },
) {
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = AppSettings())
    val keyStore = remember { AiKeyStore(context) }
    val chatStore = remember { AiChatStore(context) }
    val scope = rememberCoroutineScope()

    var selectedFolder by remember(folder, chatId) { mutableStateOf(folder) }
    var moduleTitle by remember(folder, chatId) { mutableStateOf(if (folder.isBlank() && initialReference.isNotBlank()) "This case" else folder) }
    var reference by remember(folder, qid, docId, initialReference) { mutableStateOf(if (folder.isBlank()) initialReference else "") }
    var modules by remember { mutableStateOf<List<PackInfo>>(emptyList()) }
    var showModulePicker by remember { mutableStateOf(false) }
    var sourceHits by remember(selectedFolder, qid, docId) { mutableStateOf<List<com.osler.app.data.OslerDb.ModuleSearchHit>>(emptyList()) }
    LaunchedEffect(Unit) {
        modules = withContext(Dispatchers.IO) {
            runCatching { PackStore(context).installedPacks() }.getOrDefault(emptyList())
        }
    }
    LaunchedEffect(selectedFolder, qid, docId, initialReference) {
        if (selectedFolder.isBlank()) {
            moduleTitle = if (initialReference.isNotBlank()) "This case" else ""
            reference = initialReference
            sourceHits = emptyList()
            return@LaunchedEffect
        }
        val (title, ref, hits) = withContext(Dispatchers.IO) {
            val t = PackStore(context).find(selectedFolder)?.title?.take(120) ?: selectedFolder
            val built = AiContext.build(context, selectedFolder, qid, docId)
            val r = built.ifBlank { initialReference }
            val q = when {
                qid != null -> runCatching {
                    val pack = PackStore(context).find(selectedFolder)
                    if (pack != null) PackRepository(context).questions(pack, questionIds = listOf(qid)).firstOrNull()?.stem.orEmpty() else ""
                }.getOrDefault("")
                docId != null -> r.lineSequence().firstOrNull().orEmpty()
                else -> t
            }.take(120)
            val h = runCatching {
                val db = OslerDb(context)
                // Avoid expensive full re-index on every chat open; prewarm/install indexing covers normal cases.
                if (db.indexedPackCount() == 0) ModuleSearchIndexer.ensureIndexed(context)
                db.searchModuleContent(q.ifBlank { t }, limit = 6)
                    .filter { it.packFolder == selectedFolder || it.packFolder.isNotBlank() }
                    .take(5)
            }.getOrDefault(emptyList())
            Triple(t, r, h)
        }
        moduleTitle = title
        reference = ref
        sourceHits = hits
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
        lines = t?.messages?.map { m ->
            val stored = sourcesFromJson(m.sourcesJson)
            val (clean, parsed) = if (m.role == "assistant") parseSources(m.text) else m.text to emptyList()
            val display = if (m.role == "assistant") clean else m.text
            ChatLine(m.id, m.role == "user", display, m.at, (stored + parsed).distinctBy { it.url.ifBlank { "${it.folder}/${it.kind}/${it.itemId}" } })
        }.orEmpty()
        loaded = true
    }

    var input by remember { mutableStateOf("") }
    var draftQuestion by remember(prefill, qid, docId, moduleTitle) { mutableStateOf<String?>(null) }
    var networkError by remember { mutableStateOf<String?>(null) }
    var pendingImage by remember { mutableStateOf<AiClient.InlineImage?>(null) }
    var pendingImageBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    if (bytes.size > 4_000_000) return@runCatching "too_large"
                    val capped = if (bytes.size > 1_500_000) bytes.copyOf(1_500_000) else bytes
                    val mime = context.contentResolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
                    val bmp = runCatching { android.graphics.BitmapFactory.decodeByteArray(capped, 0, capped.size) }.getOrNull()
                    AiClient.InlineImage(mime, Base64.encodeToString(capped, Base64.NO_WRAP)) to bmp
                }.getOrNull()
            }
            when (loaded) {
                is Pair<*, *> -> {
                    pendingImage = loaded.first as? AiClient.InlineImage
                    pendingImageBitmap = loaded.second as? android.graphics.Bitmap
                }
                "too_large" -> networkError = "Image is too large (max 4 MB)."
                else -> networkError = "Could not load image."
            }
        }
    }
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
        onThreadCreated(created.id)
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
        val imageToSend = pendingImage
        val question = input.trim().ifBlank { draftQuestion?.trim().orEmpty() }
            .ifBlank { if (imageToSend != null) "What do you see in this image? Explain the key medical points." else "" }
        if (question.isBlank() || sending || !settings.aiConsent || !keyStore.hasKey()) return
        val preflight = preflightNetwork()
        if (preflight != null) {
            networkError = preflight
            return
        }
        val isRetry = question == lastFailedQuestion
        input = ""
        draftQuestion = null
        pendingImage = null
        pendingImageBitmap = null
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
                    if (existingUser == null) chatStore.appendMessage(tid, AiChatMessage(id = userLine.id, role = "user", text = if (imageToSend != null) "[Image attached] $question" else question, at = userLine.at))
                    chatStore.touchMeta(tid, folder = selectedFolder, moduleTitle = moduleTitle)
                    tid
                }
                val (allKeys, hasSaved) = withContext(Dispatchers.IO) {
                    keyStore.loadKeys() to keyStore.hasKey()
                }
                val promptText = buildString {
                    append(AiPrompts.activeText(settings))
                    if (settings.aiConcise) append("\n\n- Keep the answer concise.")
                    if (settings.aiShowSources && sourceHits.isNotEmpty()) {
                        append("\n\nWhen you use local related sources, end with a fenced block named osler-sources containing a JSON array of objects with keys title, kind, folder, itemId. Only use ids/folders from LOCAL RELATED SOURCES. Omit the block if no local source was used.")
                    }
                    if (settings.aiOnlineSources) {
                        append("\n\nIf you mention published evidence, cite it as PMID:12345678 or PMCID:PMC1234567 (only when confident). Do not invent IDs or URLs.")
                    }
                }
                var model = if (AiClient.isValidModel(settings.aiModel)) settings.aiModel else AiClient.DEFAULT_MODEL
                // Auto economical selection: when default/blank/invalid, prefer cheap capable flash-lite/flash.
                if (settings.aiModel.isBlank() || settings.aiModel == AiClient.DEFAULT_MODEL || !AiClient.isValidModel(settings.aiModel)) {
                    val firstKey = allKeys.firstOrNull { (id, _) -> !keyStore.isExhausted(id) }?.second ?: allKeys.firstOrNull()?.second
                    if (firstKey != null) {
                        val fetched = withContext(Dispatchers.IO) { AiClient.fetchModels(firstKey) }
                        val pick = if (fetched is AiClient.Result.Ok) AiClient.pickEconomicalModel(fetched.value) else null
                        if (!pick.isNullOrBlank()) model = pick
                    }
                }
                val contextWithSources = buildString {
                    append(reference)
                    if (settings.aiShowSources && sourceHits.isNotEmpty()) {
                        append("\n\n<<<LOCAL RELATED SOURCES>>>\n")
                        sourceHits.forEachIndexed { i, h ->
                            append(i + 1).append(". [").append(h.kind).append("] ")
                                .append(h.title.ifBlank { h.packFolder }).append(" (").append(h.packFolder).append(" #").append(h.itemId).append(")\n")
                        }
                        append("<<<END LOCAL RELATED SOURCES>>>")
                    }
                }
                val result = withContext(Dispatchers.IO) {
                    AiClient.generateWithFallback(
                        keys = allKeys,
                        hasSavedKeys = hasSaved,
                        model = model,
                        context = contextWithSources,
                        history = history,
                        question = question,
                        persona = promptText,
                        images = listOfNotNull(imageToSend),
                        isExhausted = { keyStore.isExhausted(it) },
                        markExhausted = { id, until -> keyStore.markExhausted(id, until) },
                        clearExhausted = { keyStore.clearExhausted(it) },
                    )
                }
                val reply = (result as? AiClient.Result.Ok)?.value
                val error = (result as? AiClient.Result.Err)?.message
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
                        PillButton(if (selectedFolder.isBlank()) "Choose module" else "Change module", { showModulePicker = true }, height = 40.dp, filled = false)
                        if (selectedFolder.isNotBlank()) PillButton("Clear module", {
                            selectedFolder = ""; moduleTitle = ""; reference = ""; sourceHits = emptyList()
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
                        Text("This draft will be included with your first Ask (add your own question below if you want).", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            if (lines.isEmpty() && !sending && settings.aiSuggestions) {
                item(key = "suggestions") {
                    HairlineCard {
                        SectionLabel("Suggestions")
                        val suggestions = buildList {
                            if (moduleTitle.isNotBlank()) {
                                add("Summarize this module")
                                add("Give key points")
                                add("Quiz me on this topic")
                                add("Find related topics")
                            } else {
                                add("Explain a concept")
                                add("Give key points")
                                add("Quiz me")
                            }
                        }
                        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            suggestions.forEach { sText ->
                                PillButton(sText, { input = sText }, height = 40.dp, filled = false)
                            }
                        }
                    }
                }
            }
            if (pendingImage != null) {
                item(key = "image") {
                    HairlineCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                                val bmp = pendingImageBitmap
                                if (bmp != null) {
                                    androidx.compose.foundation.Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Attached image",
                                        modifier = Modifier.size(56.dp).padding(2.dp),
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    )
                                }
                                Text("Image attached (sent with next Ask)", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                            Text("Remove", Modifier.clickable { pendingImage = null; pendingImageBitmap = null }.padding(8.dp), style = MaterialTheme.typography.labelMedium, color = cs.primary)
                        }
                    }
                }
            }
            items(lines, key = { it.id }) { line ->
                val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
                val (cleanText, parsedSources) = if (line.mine) line.text to emptyList() else parseSources(line.text)
                val displayText = cleanText
                val citedSources = (line.sources + parsedSources).distinctBy { it.url.ifBlank { "${it.folder}/${it.kind}/${it.itemId}" } }
                val pubmed = if (!line.mine && settings.aiOnlineSources) parsePubMedCitations(displayText) else emptyList()
                var expanded by remember(line.id) { mutableStateOf(!line.mine) }
                HairlineCard {
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = line.mine) { expanded = !expanded },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            Text(
                                if (line.mine) "You" else "Osler AI",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (line.mine) cs.primary else cs.onSurfaceVariant,
                            )
                        }
                        if (line.mine) {
                            Icon(
                                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (expanded) "Collapse" else "Expand",
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            "Copy",
                            Modifier.clickable { clipboard.setText(androidx.compose.ui.text.AnnotatedString(displayText)) }.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    if (!line.mine || expanded) {
                        SafeRichText(displayText, Modifier.padding(top = 6.dp))
                    } else {
                        Text(
                            displayText.replace("\n", " ").take(120) + if (displayText.length > 120) "…" else "",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    val localChips = when {
                        citedSources.isNotEmpty() -> citedSources.filter { it.url.isBlank() }
                        settings.aiShowSources && sourceHits.isNotEmpty() -> sourceHits.take(4).map { ChatSource(it.title, it.packFolder, it.kind, it.itemId) }
                        else -> emptyList()
                    }
                    val extChips = (citedSources.filter { it.url.isNotBlank() } + pubmed).distinctBy { it.url }
                    if (!line.mine && (settings.aiShowSources || extChips.isNotEmpty()) && (moduleTitle.isNotBlank() || localChips.isNotEmpty() || extChips.isNotEmpty())) {
                        SectionLabel("Sources")
                        if (settings.aiShowSources && moduleTitle.isNotBlank()) {
                            Text(
                                "Context: $moduleTitle",
                                Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        if (localChips.isNotEmpty()) {
                            Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                localChips.take(5).forEach { hit ->
                                    PillButton(
                                        hit.title.take(28).ifBlank { hit.kind },
                                        { onOpenSource(hit.folder, hit.kind, hit.itemId) },
                                        height = 34.dp,
                                        filled = false,
                                    )
                                }
                            }
                        }
                        if (extChips.isNotEmpty()) {
                            Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                extChips.take(5).forEach { hit ->
                                    PillButton(
                                        hit.title.take(28).ifBlank { "Source" },
                                        { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(hit.url))) } },
                                        height = 34.dp,
                                        filled = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (sending) {
                item(key = "thinking") {
                    HairlineCard { Text("Thinking…", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
                }
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .imePadding()
                .padding(bottom = LocalDockInset.current),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(AiContext.MAX_QUESTION_CHARS) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                singleLine = false,
                maxLines = 4,
                enabled = !sending,
                shape = MaterialTheme.shapes.large,
                placeholder = { Text(if (draftQuestion != null) "Add a question (draft will be included)" else "Ask a question", style = MaterialTheme.typography.bodyMedium) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default, keyboardType = KeyboardType.Text),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = cs.primary,
                    unfocusedBorderColor = cs.outlineVariant,
                    focusedContainerColor = cs.surfaceContainerLow,
                    unfocusedContainerColor = cs.surfaceContainerLow,
                ),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!sending && settings.aiAllowImages) {
                    PillButton(if (pendingImage == null) "Image" else "Image +", { imagePicker.launch("image/*") }, height = 44.dp, filled = false)
                }
                Spacer(Modifier.weight(1f))
                if (sending) {
                    PillButton("Stop", { currentJob?.cancel() }, height = 44.dp, filled = false)
                } else {
                    PillButton("Ask", { ask() }, height = 44.dp, enabled = input.isNotBlank() || draftQuestion != null || pendingImage != null)
                }
            }
        }
    }

    if (showModulePicker) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showModulePicker = false },
            containerColor = cs.surfaceContainer,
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
