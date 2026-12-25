package com.osler.app.ui.screens

import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.data.cleanHtml
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.fade
import com.osler.app.ui.theme.LocalDockInset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

private enum class VdxStep { Focus, Body, Findings, Results, Detail, Search }

private data class VdxFocus(val name: String, val moduleId: Int, val bodyLocation: String, val children: List<VdxFocus>)
private data class VdxFinding(
    val id: Int,
    val name: String,
    val imageName: String = "",
    val mouseoverImageName: String = "",
    val children: List<VdxFinding> = emptyList(),
)
private data class VdxQuestion(
    val title: String,
    val type: String, // radiogroup / checkbox / other
    val options: List<VdxFinding>,
)
private data class VdxModule(
    val lesionFindings: List<VdxFinding> = emptyList(),
    val distributionFindings: List<VdxFinding> = emptyList(),
    val questions: List<VdxQuestion> = emptyList(),
)
private data class VdxBodyArea(val title: String, val imageName: String = "", val findingIds: List<Int> = emptyList())
private data class VdxBodyConfig(val regions: List<VdxBodyArea> = emptyList(), val distribution: List<VdxBodyArea> = emptyList())
private data class VdxDx(val diagnosesModulesId: Int, val name: String, val matchCount: Int, val severity: Int)
private data class VdxDetail(val name: String, val fields: List<Pair<String, String>>, val imageFiles: List<String>)

@Composable
fun VisualDxScreen(
    folder: String,
    onBack: () -> Unit,
    onOpenAiChat: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var aiRequest by remember { mutableStateOf<AiExplainRequest?>(null) }

    var focuses by remember { mutableStateOf<List<VdxFocus>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableStateOf(VdxStep.Focus) }

    var selectedFocus by remember { mutableStateOf<VdxFocus?>(null) }
    var module by remember { mutableStateOf<VdxModule?>(null) }
    var bodyConfig by remember { mutableStateOf<VdxBodyConfig?>(null) }

    // selections
    var selectedRegions by remember { mutableStateOf(setOf<Int>()) }
    var selectedDistributions by remember { mutableStateOf(setOf<Int>()) }
    var selectedLesions by remember { mutableStateOf(setOf<Int>()) }
    var selectedDistFindings by remember { mutableStateOf(setOf<Int>()) }
    var radioAnswers by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var checkAnswers by remember { mutableStateOf(setOf<Int>()) }
    var extraFindingIds by remember { mutableStateOf(setOf<Int>()) }

    var differential by remember { mutableStateOf<List<VdxDx>>(emptyList()) }
    var detail by remember { mutableStateOf<VdxDetail?>(null) }
    var busy by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<VdxDx>>(emptyList()) }
    var expandedGroups by remember { mutableStateOf(setOf<String>()) }

    val packDir = remember(folder) {
        val store = PackStore(context)
        store.find(folder)?.let { File(store.root, it.folderName) }
    }

    fun packFile(rel: String): File? {
        val dir = packDir ?: return null
        val clean = rel.trim().trimStart('/', '\\')
        if (clean.isBlank()) return null
        val direct = File(dir, clean)
        if (direct.isFile) return direct
        // try common icon locations
        val name = File(clean).name
        listOf("Icons/$name", "icons/$name", "images/$name", "Medium/$name", clean.replace("\\", "/")).forEach {
            val f = File(dir, it)
            if (f.isFile) return f
        }
        return null
    }

    fun allSelectedFindingIds(): Set<Int> {
        val out = LinkedHashSet<Int>()
        val bc = bodyConfig
        if (bc != null) {
            selectedRegions.forEach { idx -> bc.regions.getOrNull(idx)?.findingIds?.let { out.addAll(it) } }
            selectedDistributions.forEach { idx -> bc.distribution.getOrNull(idx)?.findingIds?.let { out.addAll(it) } }
        }
        out.addAll(selectedLesions)
        out.addAll(selectedDistFindings)
        out.addAll(radioAnswers.values)
        out.addAll(checkAnswers)
        out.addAll(extraFindingIds)
        return out
    }

    LaunchedEffect(folder) {
        val dir = packDir ?: run { loadError = "VisualDx pack is not installed."; return@LaunchedEffect }
        runCatching {
            withContext(Dispatchers.IO) {
                val f = File(dir, "focusAreaList.json")
                if (!f.isFile) return@withContext emptyList<VdxFocus>()
                val arr = JSONArray(f.readText())
                fun parseFocus(o: JSONObject): VdxFocus = VdxFocus(
                    name = o.optString("name"),
                    moduleId = o.optInt("moduleId", -1),
                    bodyLocation = o.optString("bodyLocation"),
                    children = o.optJSONArray("children")?.let { c -> (0 until c.length()).map { parseFocus(c.getJSONObject(it)) } } ?: emptyList(),
                )
                (0 until arr.length()).map { parseFocus(arr.getJSONObject(it)) }
            }
        }.onSuccess { focuses = it }.onFailure { loadError = it.message ?: "Couldn't read VisualDx data." }
    }

    fun leafFocuses(nodes: List<VdxFocus>): List<VdxFocus> = nodes.flatMap { n ->
        val leaves = leafFocuses(n.children)
        when {
            n.moduleId > 0 && leaves.isEmpty() -> listOf(n)
            n.moduleId > 0 -> listOf(n.copy(children = emptyList())) + leaves
            else -> leaves
        }
    }

    suspend fun loadModule(focus: VdxFocus): VdxModule = withContext(Dispatchers.IO) {
        val dir = packDir ?: return@withContext VdxModule()
        val file = File(dir, "modules/${focus.moduleId}.json")
        if (!file.isFile) return@withContext VdxModule()
        val obj = JSONObject(file.readText())
        fun parseFinding(o: JSONObject, fallbackName: String = ""): VdxFinding {
            val name = o.optString("name").ifBlank { o.optString("shortName") }.ifBlank { fallbackName }
            val id = o.optInt("findingId", o.optInt("id", -1))
            val children = o.optJSONArray("childIcons")?.let { c -> (0 until c.length()).mapNotNull { i ->
                runCatching { parseFinding(c.getJSONObject(i)) }.getOrNull()
            } } ?: o.optJSONArray("children")?.let { c -> (0 until c.length()).mapNotNull { i ->
                runCatching { parseFinding(c.getJSONObject(i)) }.getOrNull()
            } } ?: emptyList()
            return VdxFinding(
                id = id,
                name = name,
                imageName = o.optString("imageName").ifBlank { o.optString("icon") },
                mouseoverImageName = o.optString("mouseoverImageName"),
                children = children,
            )
        }
        fun parseFindingList(key: String): List<VdxFinding> {
            val a = obj.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).mapNotNull { i -> runCatching { parseFinding(a.getJSONObject(i)) }.getOrNull() }
        }
        val questions = obj.optJSONArray("keyQuestionList")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                runCatching {
                    val o = a.getJSONObject(i)
                    val title = o.optString("title").ifBlank { o.optString("question") }.ifBlank { o.optString("name") }
                    val type = o.optString("type", if (o.has("options")) "radiogroup" else "checkbox")
                    val optsArr = o.optJSONArray("findings") ?: o.optJSONArray("options") ?: o.optJSONArray("answers")
                    val opts = optsArr?.let { oa -> (0 until oa.length()).mapNotNull { j -> runCatching { parseFinding(oa.getJSONObject(j)) }.getOrNull() } } ?: emptyList()
                    if (title.isBlank() && opts.isEmpty()) null else VdxQuestion(title, type, opts)
                }.getOrNull()
            }
        } ?: emptyList()
        VdxModule(
            lesionFindings = parseFindingList("visualFindingIconImageList").ifEmpty { parseFindingList("lesionFindingIconImageList") },
            distributionFindings = parseFindingList("distributionFindingIconImageList"),
            questions = questions,
        )
    }

    suspend fun loadBodyConfig(focus: VdxFocus): VdxBodyConfig? = withContext(Dispatchers.IO) {
        val dir = packDir ?: return@withContext null
        val loc = focus.bodyLocation.trim().removePrefix("BodyLocation/").removePrefix("bodyLocation/")
        if (loc.isBlank()) return@withContext null
        val candidates = listOf(
            File(dir, "BodyLocation/$loc/info.json"),
            File(dir, "BodyLocation/$loc/info.js"),
            File(dir, "BodyLocation/$loc.json"),
            File(dir, "BodyLocation/$loc/config.json"),
        )
        val file = candidates.firstOrNull { it.isFile } ?: return@withContext null
        val raw = file.readText().trim()
        val jsonText = when {
            raw.startsWith("{") || raw.startsWith("[") -> raw
            else -> {
                // info.js may be JS assignment like "var x = {...};" or "({...})"
                val start = raw.indexOf('{')
                val end = raw.lastIndexOf('}')
                if (start >= 0 && end > start) raw.substring(start, end + 1) else return@withContext null
            }
        }
        runCatching {
            val obj = JSONObject(jsonText)
            fun parseAreas(key: String): List<VdxBodyArea> {
                val a = obj.optJSONArray(key) ?: return emptyList()
                return (0 until a.length()).mapNotNull { i ->
                    runCatching {
                        val o = a.getJSONObject(i)
                        val ids = mutableListOf<Int>()
                        o.optJSONArray("findingIds")?.let { fa -> for (k in 0 until fa.length()) ids += fa.optInt(k) }
                        o.optJSONArray("findings")?.let { fa -> for (k in 0 until fa.length()) { val v = fa.opt(k); if (v is Int) ids += v else if (v is JSONObject) ids += v.optInt("findingId", v.optInt("id")) } }
                        VdxBodyArea(
                            title = o.optString("title").ifBlank { o.optString("name") }.ifBlank { o.optString("imageName") },
                            imageName = o.optString("imageName"),
                            findingIds = ids.filter { it > 0 },
                        )
                    }.getOrNull()
                }
            }
            VdxBodyConfig(
                regions = parseAreas("bodyLocation").ifEmpty { parseAreas("regions") },
                distribution = parseAreas("bodyDistribution").ifEmpty { parseAreas("distribution") },
            )
        }.getOrNull()
    }

    suspend fun resolveFindingNames(mod: VdxModule): VdxModule = withContext(Dispatchers.IO) {
        val dir = packDir ?: return@withContext mod
        val dbFile = File(dir, "VisualDX.db")
        if (!dbFile.isFile) return@withContext mod
        val ids = linkedSetOf<Int>()
        fun collect(list: List<VdxFinding>) { list.forEach { if (it.id > 0) ids += it.id; collect(it.children) } }
        collect(mod.lesionFindings); collect(mod.distributionFindings)
        mod.questions.forEach { collect(it.options) }
        if (ids.isEmpty()) return@withContext mod
        val names = mutableMapOf<Int, String>()
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { conn ->
            ids.chunked(400).forEach { chunk ->
                val ph = chunk.joinToString(",") { "?" }
                runCatching {
                    conn.rawQuery("SELECT id, shortName FROM Findings WHERE id IN ($ph)", chunk.map { it.toString() }.toTypedArray()).use { c ->
                        while (c.moveToNext()) names[c.getInt(0)] = cleanHtml(c.getString(1))
                    }
                }
                // Some DBs use different column names; fall back to name.
                if (names.keys.none { it in chunk }) {
                    runCatching {
                        conn.rawQuery("SELECT id, name FROM Findings WHERE id IN ($ph)", chunk.map { it.toString() }.toTypedArray()).use { c ->
                            while (c.moveToNext()) names[c.getInt(0)] = cleanHtml(c.getString(1))
                        }
                    }
                }
            }
        }
        fun fill(list: List<VdxFinding>): List<VdxFinding> = list.map { f ->
            val resolved = names[f.id]?.takeIf { it.isNotBlank() } ?: f.name
            f.copy(name = resolved, children = fill(f.children))
        }
        mod.copy(
            lesionFindings = fill(mod.lesionFindings),
            distributionFindings = fill(mod.distributionFindings),
            questions = mod.questions.map { q -> q.copy(options = fill(q.options)) },
        )
    }

    suspend fun loadDifferential(focus: VdxFocus, findingIds: Set<Int>): List<VdxDx> = withContext(Dispatchers.IO) {
        val dir = packDir ?: return@withContext emptyList()
        val dbFile = File(dir, "VisualDX.db")
        if (!dbFile.isFile || findingIds.isEmpty()) return@withContext emptyList()
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { conn ->
            val placeholders = findingIds.joinToString(",") { "?" }
            val args = mutableListOf<String>().apply { add(focus.moduleId.toString()); addAll(findingIds.map { it.toString() }) }
            conn.rawQuery(
                """
                SELECT diagnosesModulesId, diagnosisTitle, severity, sort, images, COUNT(DISTINCT findingId) as matchCount
                FROM DiagnosesModulesFindings
                WHERE moduleId = ? AND findingId IN ($placeholders)
                GROUP BY diagnosesModulesId
                ORDER BY matchCount DESC, severity ASC, sort ASC
                LIMIT 200
                """.trimIndent(), args.toTypedArray()
            ).use { c ->
                val out = mutableListOf<VdxDx>()
                while (c.moveToNext()) {
                    out += VdxDx(
                        diagnosesModulesId = c.getInt(0),
                        name = cleanHtml(c.getString(1)),
                        severity = c.getInt(2),
                        matchCount = c.getInt(5),
                    )
                }
                out
            }
        }
    }

    suspend fun loadDetail(dx: VdxDx): VdxDetail = withContext(Dispatchers.IO) {
        val dir = packDir ?: return@withContext VdxDetail(dx.name, emptyList(), emptyList())
        val dbFile = File(dir, "VisualDX.db")
        if (!dbFile.isFile) return@withContext VdxDetail(dx.name, emptyList(), emptyList())
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { conn ->
            val fieldNames = mutableMapOf<Int, String>()
            runCatching {
                conn.rawQuery("SELECT id, fieldName FROM Fields", emptyArray()).use { c ->
                    while (c.moveToNext()) fieldNames[c.getInt(0)] = cleanHtml(c.getString(1)).ifBlank { "Field ${c.getInt(0)}" }
                }
            }
            val fields = mutableListOf<Pair<String, String>>()
            conn.rawQuery(
                "SELECT fieldId, doc FROM Documents WHERE diagnosesModulesId = ? ORDER BY fieldId",
                arrayOf(dx.diagnosesModulesId.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val fid = c.getInt(0)
                    val body = cleanHtml(c.getString(1))
                    if (body.isNotBlank()) {
                        val label = fieldNames[fid] ?: visualDxFieldLabel(fid)
                        fields += label to body
                    }
                }
            }
            val images = mutableListOf<String>()
            conn.rawQuery(
                "SELECT imageId FROM Images WHERE diagnosesModulesId = ? ORDER BY imageId",
                arrayOf(dx.diagnosesModulesId.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val imageId = c.getInt(0)
                    val f = File(dir, "Medium/$imageId.jpg")
                    if (f.isFile) images += f.path
                }
            }
            VdxDetail(dx.name, fields, images)
        }
    }

    suspend fun searchDiagnoses(q: String): List<VdxDx> = withContext(Dispatchers.IO) {
        val dir = packDir ?: return@withContext emptyList()
        val dbFile = File(dir, "VisualDX.db")
        if (!dbFile.isFile || q.isBlank()) return@withContext emptyList()
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { conn ->
            val out = mutableListOf<VdxDx>()
            // Try FTS search table first, then plain table.
            val ran = runCatching {
                conn.rawQuery("SELECT id, dName FROM DiagnosesSearch WHERE dName MATCH ? LIMIT 80", arrayOf(q.trim() + "*")).use { c ->
                    while (c.moveToNext()) out += VdxDx(c.getInt(0), cleanHtml(c.getString(1)), 0, 0)
                }
            }.isSuccess
            if (!ran || out.isEmpty()) {
                runCatching {
                    conn.rawQuery("SELECT id, dName FROM Diagnoses WHERE dName LIKE ? ORDER BY dName LIMIT 80", arrayOf("%${q.trim()}%")).use { c ->
                        while (c.moveToNext()) out += VdxDx(c.getInt(0), cleanHtml(c.getString(1)), 0, 0)
                    }
                }
            }
            out
        }
    }

    fun resetToFocus() {
        selectedFocus = null; module = null; bodyConfig = null
        selectedRegions = emptySet(); selectedDistributions = emptySet()
        selectedLesions = emptySet(); selectedDistFindings = emptySet()
        radioAnswers = emptyMap(); checkAnswers = emptySet(); extraFindingIds = emptySet()
        differential = emptyList(); detail = null; query = ""; step = VdxStep.Focus
    }

    fun openFocus(focus: VdxFocus) {
        selectedFocus = focus; module = null; bodyConfig = null
        selectedRegions = emptySet(); selectedDistributions = emptySet()
        selectedLesions = emptySet(); selectedDistFindings = emptySet()
        radioAnswers = emptyMap(); checkAnswers = emptySet(); extraFindingIds = emptySet()
        differential = emptyList(); detail = null; query = ""; loadError = null
        busy = true
        scope.launch {
            runCatching {
                val m = loadModule(focus)
                val bc = loadBodyConfig(focus)
                val resolved = resolveFindingNames(m)
                resolved to bc
            }
                .onSuccess { (m, bc) ->
                    module = m; bodyConfig = bc
                    step = if (bc != null && (bc.regions.isNotEmpty() || bc.distribution.isNotEmpty())) VdxStep.Body else VdxStep.Findings
                }
                .onFailure { loadError = it.message ?: "Couldn't load this module." }
            busy = false
        }
    }

    fun buildDifferential() {
        val focus = selectedFocus ?: return
        val ids = allSelectedFindingIds()
        if (ids.isEmpty()) return
        busy = true
        scope.launch {
            runCatching { loadDifferential(focus, ids) }
                .onSuccess { differential = it; step = VdxStep.Results }
                .onFailure { loadError = it.message ?: "Couldn't build differential." }
            busy = false
        }
    }

    fun openDetail(dx: VdxDx) {
        busy = true
        scope.launch {
            runCatching { loadDetail(dx) }
                .onSuccess { detail = it; step = VdxStep.Detail }
                .onFailure { loadError = it.message ?: "Couldn't open diagnosis." }
            busy = false
        }
    }

    fun doSearch() {
        val q = searchQuery.trim()
        if (q.isBlank()) { searchResults = emptyList(); return }
        busy = true
        scope.launch {
            runCatching { searchDiagnoses(q) }
                .onSuccess { searchResults = it }
                .onFailure { loadError = it.message }
            busy = false
        }
    }

    val title = when (step) {
        VdxStep.Detail -> detail?.name ?: "Diagnosis"
        VdxStep.Search -> "Search diagnoses"
        VdxStep.Results -> "Differential"
        VdxStep.Findings -> selectedFocus?.name ?: "Findings"
        VdxStep.Body -> "Body location"
        VdxStep.Focus -> "VisualDx"
    }

    fun goBack() {
        when (step) {
            VdxStep.Detail -> { detail = null; step = VdxStep.Results }
            VdxStep.Search -> { searchQuery = ""; searchResults = emptyList(); step = if (selectedFocus == null) VdxStep.Focus else VdxStep.Findings }
            VdxStep.Results -> { differential = emptyList(); step = VdxStep.Findings }
            VdxStep.Findings -> {
                if (bodyConfig != null && (bodyConfig!!.regions.isNotEmpty() || bodyConfig!!.distribution.isNotEmpty())) step = VdxStep.Body
                else resetToFocus()
            }
            VdxStep.Body -> resetToFocus()
            VdxStep.Focus -> onBack()
        }
    }
    BackHandler { goBack() }

    Column(Modifier.fillMaxSize()) {
        BackBar(title, onBack = { goBack() }) {
            if (step == VdxStep.Detail && detail != null) {
                val settingsStore = remember { com.osler.app.data.SettingsStore(context) }
                val settingsState = settingsStore.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
                if (settingsState.value.aiConsent) {
                    RoundIconButton(
                        androidx.compose.material.icons.Icons.Rounded.AutoAwesome,
                        "Ask AI",
                        onClick = {
                            val d = detail!!
                            val contextText = buildString {
                                append("VisualDx diagnosis: ").append(d.name).append("\n")
                                d.fields.take(8).forEach { (k, v) -> append(k).append(": ").append(v.take(600)).append("\n") }
                            }
                            aiRequest = AiExplainRequest(
                                contextKey = "visualdx:$folder:${d.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").take(80)}",
                                contextType = "visualdx",
                                title = d.name,
                                prompt = "Explain this VisualDx diagnosis: key features, differential diagnosis clues, and what to look for. Be practical and exam-focused.",
                                folder = folder,
                                moduleTitle = "VisualDx",
                                contextJson = contextText.take(com.osler.app.data.AiContext.MAX_CONTEXT_CHARS),
                            )
                        },
                    )
                }
            }
        }

        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = cs.primary, trackColor = cs.surfaceVariant)

        when {
            loadError != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                HairlineCard(Modifier.padding(24.dp)) {
                    Text("Something went wrong", style = MaterialTheme.typography.titleMedium, color = cs.error)
                    Text(loadError ?: "Unknown error", Modifier.padding(top = 6.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton("Dismiss", onClick = { loadError = null })
                    }
                }
            }

            step == VdxStep.Detail && detail != null -> {
                val d = detail!!
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        HairlineCard {
                            Text(d.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                            Text("Review the diagnosis, images and clinical sections.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    if (d.imageFiles.isNotEmpty()) {
                        item { SectionLabel("Images · ${d.imageFiles.size}") }
                        item {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                d.imageFiles.take(60).forEach { path ->
                                    DiagnosisImage(path)
                                }
                            }
                        }
                    }
                    if (d.fields.isEmpty()) item {
                        HairlineCard { Text("No clinical sections found for this diagnosis in this pack.", color = cs.onSurfaceVariant) }
                    }
                    d.fields.forEach { (label, body) ->
                        item {
                            HairlineCard {
                                Text(label, style = MaterialTheme.typography.titleSmall, color = cs.primary, fontWeight = FontWeight.SemiBold)
                                Text(body, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(LocalDockInset.current)) }
                }
            }

            step == VdxStep.Search -> {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OutlinedTextField(
                            value = searchQuery, onValueChange = { searchQuery = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            placeholder = { Text("Search diagnoses", style = MaterialTheme.typography.bodyMedium) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
                            trailingIcon = { if (searchQuery.isNotBlank()) IconButton({ searchQuery = ""; searchResults = emptyList() }) { Icon(Icons.Rounded.Close, null, tint = cs.onSurfaceVariant) } },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = cs.primary,
                                unfocusedBorderColor = cs.outlineVariant,
                                focusedContainerColor = cs.surfaceContainerLow,
                                unfocusedContainerColor = cs.surfaceContainerLow,
                            ),
                        )
                    }
                    item {
                        PillButton("Search", onClick = { if (searchQuery.isNotBlank() && !busy) doSearch() })
                    }
                    if (searchResults.isEmpty() && searchQuery.isNotBlank() && !busy) {
                        item { HairlineCard { Text("No diagnoses matched \"$searchQuery\".", color = cs.onSurfaceVariant) } }
                    }
                    items(searchResults, key = { "s-${it.diagnosesModulesId}-${it.name}" }) { dx ->
                        HairlineCard(onClick = { openDetail(dx) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconChip(Icons.Rounded.MedicalInformation, Tone.Teal)
                                Text(dx.name, Modifier.weight(1f).padding(horizontal = 14.dp), style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(LocalDockInset.current)) }
                }
            }

            step == VdxStep.Results -> {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        HairlineCard {
                            Text("Differential diagnosis", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            val n = allSelectedFindingIds().size
                            Text("$n finding${if (n == 1) "" else "s"} selected · ${differential.size} possible match${if (differential.size == 1) "" else "es"}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    if (differential.isEmpty() && !busy) item {
                        HairlineCard {
                            Text("No matching diagnoses found for the selected findings.", color = cs.onSurfaceVariant)
                            Text("Try fewer or different findings.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    items(differential, key = { it.diagnosesModulesId }) { dx ->
                        HairlineCard(onClick = { openDetail(dx) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(dx.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                    Text("Match: ${dx.matchCount}" + if (dx.severity > 0) " · Severity ${dx.severity}" else "", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                                }
                                Surface(color = cs.primary.copy(alpha = 0.12f), shape = RoundedCornerShape(999.dp)) {
                                    Text("${dx.matchCount}", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(LocalDockInset.current)) }
                }
            }

            step == VdxStep.Body && bodyConfig != null -> {
                val bc = bodyConfig!!
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        HairlineCard {
                            Text("Where is it?", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            Text("Select body regions and distribution, then continue to findings.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    if (bc.regions.isNotEmpty()) {
                        item { SectionLabel("Body regions") }
                        item { FlowChoices(items = bc.regions, selected = selectedRegions, onToggle = { i -> selectedRegions = selectedRegions.toggle(i) }) { it.title.ifBlank { it.imageName } } }
                    }
                    if (bc.distribution.isNotEmpty()) {
                        item { SectionLabel("Distribution", Modifier.padding(top = 8.dp)) }
                        item { FlowChoices(items = bc.distribution, selected = selectedDistributions, onToggle = { i -> selectedDistributions = selectedDistributions.toggle(i) }) { it.title.ifBlank { it.imageName } } }
                    }
                    item {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Continue to findings", onClick = { step = VdxStep.Findings })
                            TextButton(onClick = { step = VdxStep.Findings }) { Text("Skip") }
                        }
                    }
                    item { Spacer(Modifier.height(LocalDockInset.current)) }
                }
            }

            step == VdxStep.Findings && selectedFocus != null -> {
                val m = module
                val visibleLesions = m?.lesionFindings.orEmpty().filter { query.isBlank() || it.name.contains(query, true) || it.children.any { c -> c.name.contains(query, true) } }
                val visibleDist = m?.distributionFindings.orEmpty().filter { query.isBlank() || it.name.contains(query, true) }
                val visibleQuestions = m?.questions.orEmpty().filter { q -> query.isBlank() || q.title.contains(query, true) || q.options.any { it.name.contains(query, true) } }
                val selectedCount = allSelectedFindingIds().size

                Column(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HairlineCard {
                                Text("Select findings", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                                Text("Pick lesion types, distribution and key-question answers. Then tap Build differential to see matching diagnoses.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                            OutlinedTextField(
                                value = query, onValueChange = { query = it },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                placeholder = { Text("Filter findings / questions", style = MaterialTheme.typography.bodyMedium) },
                                leadingIcon = { Icon(Icons.Rounded.FilterList, null, tint = cs.onSurfaceVariant) },
                                trailingIcon = { if (query.isNotBlank()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, null, tint = cs.onSurfaceVariant) } },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = cs.primary,
                                    unfocusedBorderColor = cs.outlineVariant,
                                    focusedContainerColor = cs.surfaceContainerLow,
                                    unfocusedContainerColor = cs.surfaceContainerLow,
                                ),
                            )
                        }
                    }

                    if (m == null && busy) item { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() } }

                    if (visibleLesions.isNotEmpty()) {
                        item { SectionLabel("Lesion type", Modifier.padding(horizontal = 20.dp)) }
                        item {
                            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                visibleLesions.forEach { f ->
                                    FindingCard(f, selected = f.id in selectedLesions, packDir = packDir,
                                        onToggle = { if (f.id > 0) selectedLesions = selectedLesions.toggle(f.id) })
                                    if (f.children.isNotEmpty() && f.id in selectedLesions) {
                                        Column(Modifier.padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            f.children.forEach { child ->
                                                FindingCard(child, selected = child.id in selectedLesions, packDir = packDir, compact = true,
                                                    onToggle = { if (child.id > 0) selectedLesions = selectedLesions.toggle(child.id) })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (visibleDist.isNotEmpty()) {
                        item { SectionLabel("Distribution", Modifier.padding(horizontal = 20.dp).padding(top = 6.dp)) }
                        item {
                            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                visibleDist.forEach { f ->
                                    FindingCard(f, selected = f.id in selectedDistFindings, packDir = packDir,
                                        onToggle = { if (f.id > 0) selectedDistFindings = selectedDistFindings.toggle(f.id) })
                                }
                            }
                        }
                    }

                    if (visibleQuestions.isNotEmpty()) {
                        item { SectionLabel("Key questions", Modifier.padding(horizontal = 20.dp).padding(top = 6.dp)) }
                        items(visibleQuestions, key = { "q-${it.title}-${it.type}-${it.options.size}" }) { q ->
                            HairlineCard(Modifier.padding(horizontal = 20.dp)) {
                                val isRadioGroup = q.type.equals("radiogroup", true) || q.type.equals("radio", true)
                                Text(q.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(if (isRadioGroup) "Choose one" else "Choose all that apply", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                                q.options.forEach { opt ->
                                    val isRadio = isRadioGroup
                                    val selected = if (isRadio) radioAnswers[q.title] == opt.id else opt.id in checkAnswers
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                if (opt.id <= 0) return@clickable
                                                if (isRadio) radioAnswers = radioAnswers + (q.title to opt.id)
                                                else checkAnswers = checkAnswers.toggle(opt.id)
                                            }
                                            .padding(vertical = 8.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isRadio) {
                                            RadioButton(selected = selected, onClick = {
                                                if (opt.id <= 0) return@RadioButton
                                                radioAnswers = radioAnswers + (q.title to opt.id)
                                            })
                                        } else {
                                            Checkbox(checked = selected, onCheckedChange = {
                                                if (opt.id <= 0) return@Checkbox
                                                checkAnswers = checkAnswers.toggle(opt.id)
                                            })
                                        }
                                        Text(opt.name.ifBlank { "Option ${opt.id}" }, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                                    }
                                }
                            }
                        }
                    }

                    if (m != null && visibleLesions.isEmpty() && visibleDist.isEmpty() && visibleQuestions.isEmpty()) {
                        item {
                            HairlineCard(Modifier.padding(horizontal = 20.dp)) {
                                Text("No findings/questions found for this focus area.", color = cs.onSurfaceVariant)
                                Text("You can still use Search to find diagnoses.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }

                    item { Spacer(Modifier.height(8.dp)) }
                }

                Surface(color = cs.surface, tonalElevation = 1.dp, shadowElevation = 6.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).navigationBarsPadding(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (selectedCount == 0) "Select findings to continue" else "$selectedCount finding${if (selectedCount == 1) "" else "s"} selected",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurfaceVariant
                            )
                            if (selectedCount == 0) Text("Then build the differential.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        if (selectedCount > 0) {
                            TextButton(onClick = {
                                selectedLesions = emptySet(); selectedDistFindings = emptySet(); radioAnswers = emptyMap(); checkAnswers = emptySet(); extraFindingIds = emptySet()
                            }) { Text("Clear") }
                        }
                        Button(onClick = { buildDifferential() }, enabled = selectedCount > 0 && !busy) {
                            Text("Build differential")
                        }
                    }
                }
                }
            }

            else -> { // Focus
                val filteredLeaves = leafFocuses(focuses).filter { query.isBlank() || it.name.contains(query, true) || it.bodyLocation.contains(query, true) }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        HairlineCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconChip(Icons.Rounded.AutoAwesome, Tone.Violet)
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text("Diagnosis learning", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                                    Text("Pick a focus area, select findings, build a differential, then open diagnosis details with images.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            placeholder = { Text("Search focus areas", style = MaterialTheme.typography.bodyMedium) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
                            trailingIcon = {
                                Row {
                                    if (query.isNotBlank()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, null, tint = cs.onSurfaceVariant) }
                                    IconButton({ step = VdxStep.Search; loadError = null }) { Icon(Icons.Rounded.ManageSearch, contentDescription = "Search diagnoses", tint = cs.onSurfaceVariant) }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = cs.primary,
                                unfocusedBorderColor = cs.outlineVariant,
                                focusedContainerColor = cs.surfaceContainerLow,
                                unfocusedContainerColor = cs.surfaceContainerLow,
                            ),
                        )
                    }
                    if (focuses.isEmpty() && loadError == null) item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
                    }

                    if (query.isNotBlank()) {
                        if (filteredLeaves.isEmpty()) item { HairlineCard { Text("No focus areas match \"$query\".", color = cs.onSurfaceVariant) } }
                        items(filteredLeaves, key = { "leaf-${it.moduleId}-${it.name}-${it.bodyLocation}" }) { focus ->
                            FocusLeafRow(focus = focus, onClick = { openFocus(focus) })
                        }
                    } else {
                        val groups = focuses
                        items(groups, key = { "g-${it.name}-${it.moduleId}" }) { node ->
                            FocusGroupCard(
                                node = node,
                                expanded = node.name in expandedGroups,
                                onToggle = { expandedGroups = if (node.name in expandedGroups) expandedGroups - node.name else expandedGroups + node.name },
                                onOpen = { openFocus(it) },
                            )
                        }
                    }
                    item { Spacer(Modifier.height(LocalDockInset.current)) }
                }
            }
        }
    }
    aiRequest?.let { req ->
        AiExplainSheet(
            request = req,
            onDismiss = { aiRequest = null },
            onOpenChat = { chatId -> aiRequest = null; onOpenAiChat(chatId) },
            onOpenAiSettings = { aiRequest = null; onOpenAiSettings() },
        )
    }
}

@Composable
private fun FocusGroupCard(
    node: VdxFocus,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpen: (VdxFocus) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val children = node.children
    val isLeaf = node.moduleId > 0 && children.isEmpty()
    if (isLeaf) {
        FocusLeafRow(node, onClick = { onOpen(node) })
        return
    }
    val leafCount = countLeaves(node)
    HairlineCard {
        Row(
            Modifier.fillMaxWidth().clickable { onToggle() }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FocusEmojiChip(focusEmoji(node.name, node.bodyLocation))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(node.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, fontWeight = FontWeight.SemiBold)
                Text("$leafCount module${if (leafCount == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = cs.onSurfaceVariant
            )
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = cs.outlineVariant.fade(0.5f))
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // If the group itself is a selectable module, show it first.
                if (node.moduleId > 0) {
                    FocusLeafRow(node.copy(children = emptyList(), name = "All ${node.name}"), onClick = { onOpen(node) }, compact = true)
                }
                children.forEach { child ->
                    if (child.children.isNotEmpty() && child.moduleId <= 0) {
                        // nested group
                        NestedFocusGroup(child, onOpen = onOpen)
                    } else {
                        FocusLeafRow(child, onClick = { onOpen(child) }, compact = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun NestedFocusGroup(node: VdxFocus, onOpen: (VdxFocus) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var expanded by remember(node.name, node.moduleId) { mutableStateOf(false) }
    HairlineCard(padding = 12.dp) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
            FocusEmojiChip(focusEmoji(node.name, node.bodyLocation))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(node.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, fontWeight = FontWeight.SemiBold)
                Text("${countLeaves(node)} modules", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = cs.onSurfaceVariant)
        }
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (node.moduleId > 0) {
                    FocusLeafRow(node.copy(children = emptyList(), name = "All ${node.name}"), onClick = { onOpen(node) }, compact = true)
                }
                node.children.forEach { child ->
                    if (child.children.isNotEmpty() && child.moduleId <= 0) {
                        NestedFocusGroup(child, onOpen = onOpen)
                    } else {
                        FocusLeafRow(child, onClick = { onOpen(child) }, compact = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusLeafRow(focus: VdxFocus, onClick: () -> Unit, compact: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(onClick = onClick, padding = if (compact) 10.dp else 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (compact) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(99.dp)).background(cs.primary.copy(alpha = 0.75f)))
                Spacer(Modifier.width(12.dp))
            } else {
                FocusEmojiChip(focusEmoji(focus.name, focus.bodyLocation))
            }
            Column(Modifier.weight(1f).padding(horizontal = if (compact) 0.dp else 14.dp)) {
                Text(focus.name, style = if (compact) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val loc = focus.bodyLocation.removePrefix("bl_").replace('_', ' ').trim()
                if (loc.isNotBlank() && !compact) Text(loc.replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale.getDefault()) else it.toString() }, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

private fun countLeaves(node: VdxFocus): Int {
    val childLeaves = node.children.sumOf { countLeaves(it) }
    return if (node.moduleId > 0) maxOf(1, childLeaves) else childLeaves
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> FlowChoices(items: List<T>, selected: Set<Int>, onToggle: (Int) -> Unit, label: (T) -> String) {
    val cs = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { index, item ->
            val on = index in selected
            Surface(
                onClick = { onToggle(index) },
                shape = RoundedCornerShape(999.dp),
                color = if (on) cs.primaryContainer else cs.surfaceContainerLow,
                border = androidx.compose.foundation.BorderStroke(1.dp, if (on) cs.primary else cs.outlineVariant),
            ) {
                Text(
                    label(item),
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) cs.onPrimaryContainer else cs.onSurface,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun FindingCard(
    finding: VdxFinding,
    selected: Boolean,
    packDir: File?,
    compact: Boolean = false,
    onToggle: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val imageFile = remember(finding.imageName, finding.mouseoverImageName, packDir) {
        val name = finding.imageName.ifBlank { finding.mouseoverImageName }
        if (name.isBlank() || packDir == null) null
        else resolvePackImage(packDir, name)
    }
    val bmp = remember(imageFile?.path) { imageFile?.let { BitmapFactory.decodeFile(it.path) } }
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) cs.primaryContainer else cs.surfaceContainerLow)
            .border(1.dp, if (selected) cs.primary else cs.outlineVariant, shape)
            .clickable { onToggle() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (bmp != null) {
            Image(
                bmp.asImageBitmap(), finding.name,
                Modifier.size(if (compact) 44.dp else 56.dp).clip(RoundedCornerShape(12.dp)).background(cs.surface),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(12.dp))
        } else {
            Box(
                Modifier.size(if (compact) 36.dp else 44.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) cs.primary.copy(alpha = 0.14f) else cs.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Circle, null, tint = if (selected) cs.primary else cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(finding.name.ifBlank { "Finding ${finding.id}" }, style = MaterialTheme.typography.bodyLarge, color = if (selected) cs.onPrimaryContainer else cs.onSurface, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (finding.children.isNotEmpty()) {
                Text("${finding.children.size} subtypes", style = MaterialTheme.typography.bodySmall, color = if (selected) cs.onPrimaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant)
            }
        }
        if (selected) {
            Icon(Icons.Rounded.Check, null, tint = cs.primary)
        }
    }
}

private fun resolvePackImage(packDir: File, name: String): File? {
    val clean = name.trim().trimStart('/', '\\').replace('\\', '/')
    if (clean.isBlank()) return null
    val direct = File(packDir, clean)
    if (direct.isFile) return direct
    val base = File(clean).name
    listOf("Icons/$base", "icons/$base", "images/$base", "Medium/$base", "media/$base", "assets/$base").forEach {
        val f = File(packDir, it)
        if (f.isFile) return f
    }
    return null
}

private fun Set<Int>.toggle(value: Int): Set<Int> = if (value in this) this - value else this + value

private fun visualDxFieldLabel(id: Int): String = when (id) {
    1 -> "ICD codes"; 2 -> "Synopsis"; 3 -> "Look for"; 4 -> "Diagnostic pearls"
    5 -> "Differential diagnosis & pitfalls"; 6 -> "Best tests"; 7 -> "Management pearls"
    8 -> "Therapy"; 9 -> "References"; 10 -> "Associated findings"; 11 -> "Associated medications"
    else -> "Section $id"
}

@Composable
private fun DiagnosisImage(path: String) {
    val cs = MaterialTheme.colorScheme
    val bmp = remember(path) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() } ?: return
    Image(
        bmp.asImageBitmap(), "Diagnosis image",
        Modifier.height(200.dp).widthIn(min = 140.dp, max = 320.dp).clip(RoundedCornerShape(16.dp))
            .border(1.dp, cs.outlineVariant, RoundedCornerShape(16.dp)),
        contentScale = ContentScale.Crop
    )
}

@Composable
private fun FocusEmojiChip(emoji: String) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.primary.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center
    ) {
        Text(emoji, style = MaterialTheme.typography.titleMedium)
    }
}

private fun focusEmoji(name: String, bodyLocation: String): String {
    val t = ("$name $bodyLocation").lowercase()
    return when {
        "oral" in t || "mouth" in t || "lip" in t -> "👄"
        "eye" in t || "vision" in t || "ocular" in t -> "👁️"
        "ear" in t || "hearing" in t -> "👂"
        "nose" in t || "nasal" in t -> "👃"
        "nail" in t -> "💅"
        "hair" in t || "scalp" in t -> "💇"
        "genital" in t || "groin" in t || "anogenital" in t -> "🩺"
        "pulmonary" in t || "lung" in t || "chest" in t || "respir" in t -> "🫁"
        "drug" in t || "medication" in t -> "💊"
        "public health" in t || "travel" in t -> "🌍"
        "pediatric" in t || "child" in t || "neonat" in t || "infant" in t -> "👶"
        "pregnan" in t || "obstet" in t -> "🤰"
        "fever" in t -> "🌡️"
        "bite" in t || "insect" in t || "infest" in t -> "🦟"
        "cosmetic" in t || "aesthetic" in t -> "✨"
        "emergency" in t || "acute" in t || "toxic" in t -> "🚨"
        "hand" in t || "foot" in t || "extrem" in t -> "🖐️"
        "skin" in t || "derm" in t || "rash" in t || "lesion" in t -> "🩹"
        "adult" in t -> "🧑"
        else -> "🩺"
    }
}
