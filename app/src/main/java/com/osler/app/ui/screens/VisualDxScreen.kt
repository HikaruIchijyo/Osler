package com.osler.app.ui.screens

import android.database.sqlite.SQLiteDatabase
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private data class VdxFocus(val name: String, val moduleId: Int, val bodyLocation: String, val children: List<VdxFocus>)
private data class VdxFinding(val id: Int, val name: String, val imagePath: String, val children: List<VdxFinding>)
private data class VdxModule(val lesionFindings: List<VdxFinding>, val questionFindings: List<VdxFinding>)
private data class VdxDx(val diagnosesModulesId: Int, val name: String, val matchCount: Int, val severity: Int)
private data class VdxDetail(val name: String, val fields: List<Pair<String, String>>, val imageFiles: List<String>)

@Composable
fun VisualDxScreen(folder: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var focuses by remember { mutableStateOf<List<VdxFocus>>(emptyList()) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var selectedFocus by remember { mutableStateOf<VdxFocus?>(null) }
    var module by remember { mutableStateOf<VdxModule?>(null) }
    var selectedFindings by remember { mutableStateOf(setOf<Int>()) }
    var differential by remember { mutableStateOf<List<VdxDx>>(emptyList()) }
    var detail by remember { mutableStateOf<VdxDetail?>(null) }
    var busy by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val packDir = remember(folder) {
        val store = PackStore(context)
        store.find(folder)?.let { File(store.root, it.folderName) }
    }

    LaunchedEffect(folder) {
        val dir = packDir ?: run { loadError = "VisualDx pack is not installed."; return@LaunchedEffect }
        runCatching {
            withContext(Dispatchers.IO) {
                val f = File(dir, "focusAreaList.json")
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
        if (n.moduleId > 0) listOf(n) + leaves else leaves
    }

    suspend fun loadModule(focus: VdxFocus): VdxModule {
        val dir = packDir ?: return VdxModule(emptyList(), emptyList())
        return withContext(Dispatchers.IO) {
            val file = File(dir, "modules/${focus.moduleId}.json")
            if (!file.isFile) return@withContext VdxModule(emptyList(), emptyList())
            val obj = JSONObject(file.readText())
            fun parseFinding(o: JSONObject, fallbackName: String = ""): VdxFinding {
                val name = o.optString("name").ifBlank { o.optString("shortName") }.ifBlank { fallbackName }
                return VdxFinding(
                    id = o.optInt("findingId"),
                    name = name,
                    imagePath = o.optString("imageName").ifBlank { o.optString("mouseoverImageName") },
                    children = o.optJSONArray("childIcons")?.let { c -> (0 until c.length()).map { parseFinding(c.getJSONObject(it)) } } ?: emptyList(),
                )
            }
            val lesions = obj.optJSONArray("visualFindingIconImageList")?.let { a -> (0 until a.length()).map { parseFinding(a.getJSONObject(it)) } } ?: emptyList()
            val questions = obj.optJSONArray("keyQuestionList")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val o = a.getJSONObject(i)
                    val opts = o.optJSONArray("options") ?: o.optJSONArray("answers")
                    val children = opts?.let { oa -> (0 until oa.length()).map { j -> parseFinding(oa.getJSONObject(j), o.optString("question")) } } ?: emptyList()
                    val qName = o.optString("question").ifBlank { o.optString("name") }
                    if (qName.isBlank() && children.isEmpty()) null
                    else VdxFinding(o.optInt("id", o.optInt("findingId")), qName, "", children)
                }
            } ?: emptyList()
            VdxModule(lesions, questions)
        }
    }

    suspend fun loadDifferential(focus: VdxFocus, findingIds: Set<Int>): List<VdxDx> {
        val dir = packDir ?: return emptyList()
        return withContext(Dispatchers.IO) {
            val db = File(dir, "VisualDX.db")
            if (!db.isFile || findingIds.isEmpty()) return@withContext emptyList()
            SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY).use { conn ->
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
                            name = c.getString(1) ?: "",
                            severity = c.getInt(2),
                            matchCount = c.getInt(5),
                        )
                    }
                    out
                }
            }
        }
    }

    suspend fun loadDetail(dx: VdxDx): VdxDetail {
        val dir = packDir ?: return VdxDetail(dx.name, emptyList(), emptyList())
        return withContext(Dispatchers.IO) {
            val db = File(dir, "VisualDX.db")
            if (!db.isFile) return@withContext VdxDetail(dx.name, emptyList(), emptyList())
            SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY).use { conn ->
                val fieldNames = mutableMapOf<Int, String>()
                runCatching {
                    conn.rawQuery("SELECT id, fieldName FROM Fields", emptyArray()).use { c ->
                        while (c.moveToNext()) fieldNames[c.getInt(0)] = c.getString(1) ?: "Field ${c.getInt(0)}"
                    }
                }
                val fields = mutableListOf<Pair<String, String>>()
                conn.rawQuery(
                    "SELECT fieldId, doc FROM Documents WHERE diagnosesModulesId = ? ORDER BY fieldId",
                    arrayOf(dx.diagnosesModulesId.toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        val fid = c.getInt(0)
                        val body = (c.getString(1) ?: "").trim()
                        if (body.isNotBlank()) fields += (fieldNames[fid] ?: "Section $fid") to body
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
    }

    fun openFocus(focus: VdxFocus) {
        selectedFocus = focus
        module = null
        selectedFindings = emptySet()
        differential = emptyList()
        detail = null
        query = ""
        busy = true
        scope.launch {
            runCatching { loadModule(focus) }.onSuccess { module = it }.onFailure { loadError = it.message }
            busy = false
        }
    }

    fun buildDifferential() {
        val focus = selectedFocus ?: return
        if (selectedFindings.isEmpty()) return
        busy = true
        scope.launch {
            runCatching { loadDifferential(focus, selectedFindings) }.onSuccess { differential = it }.onFailure { loadError = it.message }
            busy = false
        }
    }

    fun openDetail(dx: VdxDx) {
        busy = true
        scope.launch {
            runCatching { loadDetail(dx) }.onSuccess { detail = it }.onFailure { loadError = it.message }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(
            when {
                detail != null -> detail!!.name
                selectedFocus != null -> selectedFocus!!.name
                else -> "VisualDx"
            },
            onBack = {
                when {
                    detail != null -> detail = null
                    selectedFocus != null -> { selectedFocus = null; module = null; differential = emptyList(); selectedFindings = emptySet() }
                    else -> onBack()
                }
            }
        )

        when {
            loadError != null -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text(loadError ?: "Error", color = cs.error, modifier = Modifier.padding(24.dp))
            }
            detail != null -> {
                val d = detail!!
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (d.imageFiles.isNotEmpty()) {
                        item { SectionLabel("Images · ${d.imageFiles.size}") }
                        item {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                d.imageFiles.take(40).forEach { path ->
                                    val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                                    if (bmp != null) {
                                        Image(
                                            bmp.asImageBitmap(), null,
                                            Modifier.height(180.dp).clip(RoundedCornerShape(16.dp)),
                                            contentScale = ContentScale.Fit
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (d.fields.isEmpty()) item { Text("No detail content found for this diagnosis.", color = cs.onSurfaceVariant) }
                    d.fields.forEach { (label, body) ->
                        item {
                            HairlineCard {
                                Text(label, style = MaterialTheme.typography.titleSmall, color = cs.primary, fontWeight = FontWeight.SemiBold)
                                Text(body, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            selectedFocus == null -> {
                val leaves = leafFocuses(focuses)
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        HairlineCard {
                            Text("Diagnosis learning workflow", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            Text("Choose a focus area, select findings, then build a differential and open diagnosis details with images.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    }
                    if (focuses.isEmpty() && loadError == null) item { CircularProgressIndicator(Modifier.padding(24.dp)) }
                    items(leaves) { focus ->
                        HairlineCard(onClick = { openFocus(focus) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconChip(Icons.Rounded.AutoAwesome, Tone.Violet)
                                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                    Text(focus.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                    if (focus.bodyLocation.isNotBlank()) Text(focus.bodyLocation.removePrefix("bl_").replace('_', ' '), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                }
                                Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            else -> {
                val focus = selectedFocus!!
                val m = module
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            placeholder = { Text("Filter findings") },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) }
                        )
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { buildDifferential() }, enabled = selectedFindings.isNotEmpty() && !busy) {
                                Text("Build differential (${selectedFindings.size})")
                            }
                            if (selectedFindings.isNotEmpty()) {
                                TextButton({ selectedFindings = emptySet(); differential = emptyList() }) { Text("Clear") }
                            }
                        }
                    }
                    if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

                    if (differential.isNotEmpty()) {
                        item { SectionLabel("Differential · ${differential.size}") }
                        items(differential.take(120)) { dx ->
                            HairlineCard(onClick = { openDetail(dx) }) {
                                Text(dx.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                Text("Matches ${dx.matchCount} finding${if (dx.matchCount == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }

                    val findings = (m?.lesionFindings.orEmpty() + m?.questionFindings.orEmpty())
                        .let { list -> if (query.isBlank()) list else list.filter { it.name.contains(query, true) || it.children.any { c -> c.name.contains(query, true) } } }
                    if (findings.isNotEmpty()) {
                        item { SectionLabel("Findings · tap to select") }
                        findings.forEach { finding ->
                            item {
                                FindingRow(finding, selectedFindings, packDir) { id ->
                                    selectedFindings = if (id in selectedFindings) selectedFindings - id else selectedFindings + id
                                    differential = emptyList()
                                }
                            }
                        }
                    } else if (m != null && !busy) {
                        item { Text("No findings found for this module.", color = cs.onSurfaceVariant) }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun FindingRow(finding: VdxFinding, selected: Set<Int>, packDir: File?, onToggle: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val hasChildren = finding.children.isNotEmpty()
        val isSelected = finding.id in selected
        HairlineCard(onClick = { if (finding.id > 0 && !hasChildren) onToggle(finding.id) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (finding.imagePath.isNotBlank() && packDir != null) {
                    val path = remember(finding.imagePath, packDir) { File(packDir, finding.imagePath.removePrefix("/")).path }
                    val bmp = remember(path) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }
                    if (bmp != null) {
                        Image(bmp.asImageBitmap(), null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                        Spacer(Modifier.width(10.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(finding.name.ifBlank { "Finding ${finding.id}" }, style = MaterialTheme.typography.bodyLarge, color = if (isSelected) cs.primary else cs.onSurface)
                    if (hasChildren) Text("${finding.children.size} options", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                if (finding.id > 0 && !hasChildren) {
                    Checkbox(checked = isSelected, onCheckedChange = { onToggle(finding.id) })
                }
            }
        }
        if (hasChildren) {
            Column(Modifier.padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                finding.children.forEach { child ->
                    val childSelected = child.id in selected
                    HairlineCard(onClick = { if (child.id > 0) onToggle(child.id) }, padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (child.imagePath.isNotBlank() && packDir != null) {
                                val path = remember(child.imagePath, packDir) { File(packDir, child.imagePath.removePrefix("/")).path }
                                val bmp = remember(path) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }
                                if (bmp != null) {
                                    Image(bmp.asImageBitmap(), null, Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                                    Spacer(Modifier.width(10.dp))
                                }
                            }
                            Text(child.name.ifBlank { "Finding ${child.id}" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (childSelected) cs.primary else cs.onSurface)
                            Checkbox(checked = childSelected, onCheckedChange = { if (child.id > 0) onToggle(child.id) })
                        }
                    }
                }
            }
        }
    }
}
