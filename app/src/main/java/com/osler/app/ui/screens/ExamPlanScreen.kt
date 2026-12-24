package com.osler.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.data.AppLog
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.ProgressStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.LocalToast
import com.osler.app.ui.components.PillButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private data class ExamTemplate(val key: String, val label: String, val defaultQuestions: Int)

private data class ExamPlanEntry(
    val id: String,
    val name: String,
    val dateEpochDay: Long,
    val targetQuestions: Int,
    val bankFolders: String,
    val template: String,
)

private fun parseExamPlans(json: String): List<ExamPlanEntry> = runCatching {
    val arr = org.json.JSONArray(json.ifBlank { "[]" })
    (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optString("id").trim().ifBlank { return@mapNotNull null }
        ExamPlanEntry(
            id = id,
            name = o.optString("name").trim(),
            dateEpochDay = o.optLong("dateEpochDay", -1L),
            targetQuestions = o.optInt("targetQuestions", 0).coerceAtLeast(0),
            bankFolders = o.optString("bankFolders", ""),
            template = o.optString("template", "custom"),
        )
    }
}.getOrDefault(emptyList())

private fun encodeExamPlans(plans: List<ExamPlanEntry>): String = org.json.JSONArray().also { arr ->
    plans.forEach { p ->
        arr.put(org.json.JSONObject().apply {
            put("id", p.id)
            put("name", p.name)
            put("dateEpochDay", p.dateEpochDay)
            put("targetQuestions", p.targetQuestions)
            put("bankFolders", p.bankFolders)
            put("template", p.template)
        })
    }
}.toString()

private val EXAM_TEMPLATES = listOf(
    ExamTemplate("fcps_part1", "FCPS Part 1", 5000),
    ExamTemplate("fcps_part2", "FCPS Part 2", 3000),
    ExamTemplate("mdcat", "MDCAT", 2000),
    ExamTemplate("mbbs_prof", "MBBS Prof", 2500),
    ExamTemplate("usmle_step1", "USMLE Step 1", 3500),
    ExamTemplate("usmle_step2", "USMLE Step 2 CK", 3000),
    ExamTemplate("plab", "PLAB", 1800),
    ExamTemplate("nle", "NLE", 2000),
    ExamTemplate("custom", "Custom", 0),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamPlanScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    var name by remember(settings.examName) { mutableStateOf(settings.examName) }
    var date by remember(settings.examDateEpochDay) {
        mutableStateOf(settings.examDateEpochDay.takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it).toString() } ?: "")
    }
    var target by remember(settings.examQuestionsTarget) { mutableStateOf(settings.examQuestionsTarget.takeIf { it > 0 }?.toString() ?: "") }
    var template by remember(settings.examTemplate) { mutableStateOf(settings.examTemplate.ifBlank { "custom" }) }
    var selectedBanks by remember(settings.examBankFolders) { mutableStateOf(StudyInsights.selectedExamBankFolders(settings)) }
    var editingPlanId by remember(settings.activeExamPlanId) { mutableStateOf(settings.activeExamPlanId) }
    var showDatePicker by remember { mutableStateOf(false) }
    // Saved plan summary expands on tap; the setup form below stays the editor.
    var showPlanDetails by remember { mutableStateOf(false) }
    val savedPlans = remember(settings.examPlansJson, settings.examName, settings.examDateEpochDay, settings.examQuestionsTarget, settings.examBankFolders, settings.examTemplate, settings.activeExamPlanId) {
        val parsed = parseExamPlans(settings.examPlansJson)
        if (parsed.isNotEmpty()) parsed
        else if (settings.examDateEpochDay > 0 || settings.examQuestionsTarget > 0 || settings.examName.isNotBlank()) {
            listOf(ExamPlanEntry(id = settings.activeExamPlanId.ifBlank { "legacy_exam_plan" }, name = settings.examName, dateEpochDay = settings.examDateEpochDay, targetQuestions = settings.examQuestionsTarget, bankFolders = settings.examBankFolders, template = settings.examTemplate))
        } else emptyList()
    }
    val hasSavedPlan = settings.examDateEpochDay > 0 || settings.examQuestionsTarget > 0 || savedPlans.isNotEmpty()
    var editing by remember(hasSavedPlan, editingPlanId) { mutableStateOf(!hasSavedPlan) }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = settings.examDateEpochDay.takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() }
    )

    val allBanks by produceState(emptyList<com.osler.app.data.CatalogRow>()) {
        value = withContext(Dispatchers.IO) { PackCatalog.rows(context).filter { it.kind == PackKind.QBank } }
    }
    fun scopedBanks(rows: List<com.osler.app.data.CatalogRow>): List<com.osler.app.data.CatalogRow> {
        if (selectedBanks.isEmpty()) return rows
        val filtered = rows.filter { it.pack.folderName in selectedBanks }
        return filtered.ifEmpty { rows }
    }
    val selectionMissing = selectedBanks.isNotEmpty() && allBanks.isNotEmpty() && allBanks.none { it.pack.folderName in selectedBanks }
    var answered by remember(selectedBanks, allBanks) { mutableIntStateOf(0) }
    LaunchedEffect(selectedBanks, allBanks) {
        answered = withContext(Dispatchers.IO) {
            val progress = ProgressStore(context)
            scopedBanks(allBanks).sumOf { progress.answeredCount(it.pack.folderName) }
        }
    }
    var scopedTotal by remember(selectedBanks, allBanks) { mutableIntStateOf(0) }
    LaunchedEffect(selectedBanks, allBanks) {
        scopedTotal = withContext(Dispatchers.IO) {
            scopedBanks(allBanks).sumOf { it.total.coerceAtLeast(0) }
        }
    }
    LaunchedEffect(Unit) { AppLog.d("ExamPlan", "Screen opened", "hasPlan=${settings.examDateEpochDay > 0 || settings.examQuestionsTarget > 0}") }
    val targetNum = target.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val parsedDate = runCatching { if (date.isBlank()) null else LocalDate.parse(date.trim()) }.getOrNull()
    val preview = StudyInsights.examPlan(
        settings.copy(examName = name, examDateEpochDay = parsedDate?.toEpochDay() ?: -1L, examQuestionsTarget = targetNum, examBankFolders = selectedBanks.joinToString(","), examTemplate = template),
        answeredTotal = answered,
    )

    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = datePickerState.selectedDateMillis
                    if (millis != null) {
                        val picked = Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                        date = picked.toString()
                        AppLog.i("ExamPlan", "Date selected", date)
                    }
                    showDatePicker = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Exam plan", onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HairlineCard(onClick = { if (hasSavedPlan) showPlanDetails = !showPlanDetails }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Current exam plan", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    if (hasSavedPlan) Icon(
                        if (showPlanDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        if (showPlanDetails) "Hide plan details" else "Show plan details",
                        Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!hasSavedPlan) {
                    Text(
                        "No exam plan saved yet. Create one below.",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val planTitle = settings.examName.ifBlank { EXAM_TEMPLATES.firstOrNull { it.key == settings.examTemplate }?.label ?: "Exam plan" }
                    val planDate = settings.examDateEpochDay.takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it).toString() } ?: "No date"
                    val planTarget = if (settings.examQuestionsTarget > 0) "${settings.examQuestionsTarget} questions" else "No target"
                    val planBanks = settings.examBankFolders.split(',').map { it.trim() }.filter { it.isNotBlank() }
                    val bankCount = if (planBanks.isEmpty()) "All qbanks" else "${planBanks.size} qbank${if (planBanks.size == 1) "" else "s"}"
                    val savedPreview = StudyInsights.examPlan(settings, answeredTotal = answered)
                    Text(planTitle, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "$planDate · $planTarget · $bankCount · ${savedPreview?.let { StudyInsights.countdownLabel(it.daysLeft) } ?: "Set a date"}",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (savedPreview != null && savedPreview.targetQuestions > 0 && savedPreview.daysLeft >= 0 && savedPreview.remaining > 0) {
                        Text("Pace: ${savedPreview.pacePerDay} questions/day", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (showPlanDetails) {
                        Spacer(Modifier.height(10.dp))
                        Text("Answered in selection: ${savedPreview?.answered ?: answered}${if ((savedPreview?.targetQuestions ?: 0) > 0) " / ${savedPreview?.targetQuestions}" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Remaining: ${savedPreview?.remaining ?: 0}", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val pace = when {
                            savedPreview == null -> "Set a valid target date to calculate pace."
                            savedPreview.targetQuestions <= 0 -> "Set a target question count to calculate pace."
                            savedPreview.remaining == 0 -> "Target reached."
                            savedPreview.daysLeft < 0 -> "Target date passed. ${savedPreview.remaining} questions still remaining."
                            savedPreview.daysLeft == 0 -> "Exam is today. ${savedPreview.remaining} questions remain."
                            else -> "Pace: ${savedPreview.pacePerDay} questions/day to finish on time."
                        }
                        Text(pace, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(if (editing) "Editing" else "Edit plan", { editing = true; showPlanDetails = true }, height = 38.dp)
                            TextButton(onClick = {
                                val nextTemplate = if (template == "custom") "fcps_part1" else "custom"
                                template = nextTemplate
                                name = EXAM_TEMPLATES.firstOrNull { it.key == nextTemplate }?.label ?: "New exam plan"
                                date = ""; target = ""; selectedBanks = emptySet(); editingPlanId = ""
                                editing = true; showPlanDetails = false
                                toast.show("New exam plan draft ready.")
                            }) { Text("New exam plan") }
                        }
                        if (savedPlans.isNotEmpty()) {
                            Text("Saved plans", Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                            savedPlans.forEach { plan ->
                                val active = plan.id == settings.activeExamPlanId || (settings.activeExamPlanId.isBlank() && plan.id == savedPlans.first().id)
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        editingPlanId = plan.id
                                        name = plan.name; date = plan.dateEpochDay.takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it).toString() } ?: ""
                                        target = plan.targetQuestions.takeIf { it > 0 }?.toString() ?: ""; template = plan.template.ifBlank { "custom" }
                                        selectedBanks = plan.bankFolders.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet()
                                        editing = true
                                        scope.launch { runCatching { store.update { it.copy(examName = plan.name, examDateEpochDay = plan.dateEpochDay, examQuestionsTarget = plan.targetQuestions, examBankFolders = plan.bankFolders, examTemplate = plan.template, activeExamPlanId = plan.id) } } }
                                        toast.show("Opened ${plan.name.ifBlank { "exam plan" }}.")
                                    }.padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(plan.name.ifBlank { "Exam plan" }, style = MaterialTheme.typography.bodyMedium, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                        Text(
                                            listOfNotNull(plan.dateEpochDay.takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it).toString() }, plan.targetQuestions.takeIf { it > 0 }?.let { "$it questions" }).joinToString(" · ").ifBlank { "No details" },
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (active) Text("Active", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        Text("Tap card to hide details.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("Tap to see full plan details.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            if (hasSavedPlan && !editing) {
                HairlineCard {
                    Text("Plan saved", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("Open details above to edit this plan or start a new one.", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Edit plan", { editing = true; showPlanDetails = true }, height = 38.dp)
                        TextButton(onClick = {
                            val nextTemplate = if (template == "custom") "fcps_part1" else "custom"
                            template = nextTemplate
                            name = EXAM_TEMPLATES.firstOrNull { it.key == nextTemplate }?.label ?: "New exam plan"
                            date = ""; target = ""; selectedBanks = emptySet(); editingPlanId = ""
                            editing = true; showPlanDetails = false
                            toast.show("New exam plan draft ready.")
                        }) { Text("New exam plan") }
                    }
                }
            } else {
            HairlineCard {
                Text("Setup", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Pick an exam, date, and the qbanks you are preparing from. Pace uses answered questions from selected banks.",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HairlineCard {
                Text("Major exam", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                // simple wrapped rows
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EXAM_TEMPLATES.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            rowItems.forEach { item ->
                                FilterChip(
                                    selected = template == item.key,
                                    onClick = {
                                        template = item.key
                                        if (item.key != "custom") {
                                            if (name.isBlank() || EXAM_TEMPLATES.any { it.label.equals(name, true) }) name = item.label
                                            if (target.isBlank() || target == "0") {
                                                val suggested = if (scopedTotal > 0) minOf(item.defaultQuestions, scopedTotal) else item.defaultQuestions
                                                target = suggested.toString()
                                            }
                                        }
                                        AppLog.i("ExamPlan", "Template selected", "template=${item.key}")
                                    },
                                    label = { Text(item.label) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; if (template != "custom") template = "custom" },
                    label = { Text("Exam name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
            }

            HairlineCard {
                Text("Target date", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("Exam date") },
                    placeholder = { Text(LocalDate.now().plusMonths(3).toString()) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    readOnly = false,
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Pick date", { showDatePicker = true })
                    if (date.isNotBlank()) TextButton(onClick = { date = "" }) { Text("Clear") }
                }
                if (date.isNotBlank() && parsedDate == null) {
                    Text("Use YYYY-MM-DD or pick from calendar.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }

            HairlineCard {
                Text("Question target", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                Text("Answered in selected banks: $answered / $scopedTotal", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it.filter(Char::isDigit).take(6) },
                    label = { Text("Target questions") },
                    placeholder = { Text((if (scopedTotal > 0) scopedTotal else 2000).toString()) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (scopedTotal > 0) TextButton(onClick = { target = scopedTotal.toString() }) { Text("Use all selected ($scopedTotal)") }
                    val tpl = EXAM_TEMPLATES.firstOrNull { it.key == template }
                    if (tpl != null && tpl.defaultQuestions > 0) TextButton(onClick = { target = tpl.defaultQuestions.toString() }) { Text("Default ${tpl.defaultQuestions}") }
                }
            }

            HairlineCard {
                Text("Qbanks for this exam", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    when {
                        selectionMissing -> "Selected banks were not found. Using all installed qbanks until you update the selection."
                        selectedBanks.isEmpty() -> "All available qbanks are included."
                        else -> "${selectedBanks.size} selected. QOTD and exam pace use this selection."
                    },
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selectionMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { selectedBanks = allBanks.map { it.pack.folderName }.toSet() }) { Text("Select all") }
                    TextButton(onClick = { selectedBanks = emptySet() }) { Text("All banks") }
                }
                if (allBanks.isEmpty()) {
                    Text("No qbanks imported yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    allBanks.forEach { row ->
                        val checked = selectedBanks.isEmpty() || row.pack.folderName in selectedBanks
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(row.pack.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                                Text("${row.total} questions", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { on ->
                                    val current = if (selectedBanks.isEmpty()) allBanks.map { it.pack.folderName }.toSet() else selectedBanks
                                    selectedBanks = if (on) current + row.pack.folderName else current - row.pack.folderName
                                    // empty means all selected; keep explicit selection unless all selected manually? normalize:
                                    if (selectedBanks.size == allBanks.size) selectedBanks = emptySet()
                                }
                            )
                        }
                    }
                }
            }

            HairlineCard {
                Text("Current status", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                if (preview == null) {
                    Text("Set a valid target date to see countdown and pace.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(StudyInsights.countdownLabel(preview.daysLeft), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "${preview.remaining} questions remaining · ${preview.answered} answered" + if (preview.targetQuestions > 0) " of ${preview.targetQuestions}" else "",
                        Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        when {
                            preview.targetQuestions <= 0 -> "Set a target question count to calculate pace."
                            preview.remaining == 0 -> "Target reached."
                            preview.daysLeft < 0 -> "Target date passed. ${preview.remaining} questions still remaining."
                            preview.daysLeft == 0 -> "Exam is today. ${preview.remaining} questions remain."
                            else -> "Pace: ${preview.pacePerDay} questions/day to finish on time."
                        },
                        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            var saving by remember { mutableStateOf(false) }
            var savedMsg by remember { mutableStateOf<String?>(null) }
            if (savedMsg != null) {
                Text(savedMsg!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (editing || !hasSavedPlan) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (saving) "Saving…" else "Save plan", {
                    if (saving) return@PillButton
                    val d = runCatching { if (date.isBlank()) -1L else LocalDate.parse(date.trim()).toEpochDay() }.getOrDefault(-1L)
                    val id = editingPlanId.ifBlank { "plan_${System.currentTimeMillis()}" }
                    val entry = ExamPlanEntry(id = id, name = name.trim(), dateEpochDay = d, targetQuestions = target.toIntOrNull()?.coerceAtLeast(0) ?: 0, bankFolders = selectedBanks.joinToString(","), template = template)
                    val nextPlans = (savedPlans.filterNot { it.id == id } + entry).sortedByDescending { it.dateEpochDay }
                    saving = true
                    scope.launch {
                        runCatching {
                            store.update { current ->
                                current.copy(
                                    examName = entry.name,
                                    examDateEpochDay = entry.dateEpochDay,
                                    examQuestionsTarget = entry.targetQuestions,
                                    examBankFolders = entry.bankFolders,
                                    examTemplate = entry.template,
                                    examPlansJson = encodeExamPlans(nextPlans),
                                    activeExamPlanId = id,
                                )
                            }
                        }
                            .onSuccess {
                                AppLog.i("ExamPlan", "Saved exam plan", "id=$id name=${entry.name} date=${entry.dateEpochDay} target=${entry.targetQuestions} banks=${selectedBanks.size}/${allBanks.size} template=$template plans=${nextPlans.size}")
                                savedMsg = "Exam plan saved."
                                toast.show("Exam plan saved.")
                                editingPlanId = id
                                editing = false
                                showPlanDetails = true
                                saving = false
                            }
                            .onFailure {
                                AppLog.e("ExamPlan", "Save failed", it.message ?: "unknown", it)
                                savedMsg = "Could not save plan: ${it.message}"
                                toast.show("Could not save exam plan.")
                                saving = false
                            }
                    }
                }, enabled = !saving)
                TextButton(enabled = !saving, onClick = {
                    name = ""; date = ""; target = ""; selectedBanks = emptySet(); template = "custom"; editingPlanId = ""
                    editing = true
                    toast.show("New exam plan draft ready.")
                }) { Text("New plan") }
                TextButton(enabled = !saving, onClick = {
                    val remaining = savedPlans.filterNot { it.id == editingPlanId && editingPlanId.isNotBlank() }
                    val active = remaining.firstOrNull()
                    saving = true
                    scope.launch {
                        runCatching {
                            store.update { current ->
                                current.copy(
                                    examName = active?.name ?: "", examDateEpochDay = active?.dateEpochDay ?: -1L,
                                    examQuestionsTarget = active?.targetQuestions ?: 0, examBankFolders = active?.bankFolders ?: "",
                                    examTemplate = active?.template ?: "", examPlansJson = encodeExamPlans(remaining), activeExamPlanId = active?.id ?: "",
                                )
                            }
                        }
                            .onSuccess {
                                AppLog.i("ExamPlan", "Cleared exam plan", "remaining=${remaining.size}")
                                savedMsg = if (active == null) "Exam plans cleared." else "Exam plan removed."
                                toast.show(savedMsg!!)
                                if (active == null) { name=""; date=""; target=""; selectedBanks=emptySet(); template="custom"; editingPlanId=""; editing=true } else {
                                    editingPlanId = active.id; name = active.name; date = active.dateEpochDay.takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it).toString() } ?: ""; target = active.targetQuestions.takeIf { it > 0 }?.toString() ?: ""; selectedBanks = active.bankFolders.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet(); template = active.template
                                }
                                saving = false
                            }
                            .onFailure { AppLog.e("ExamPlan", "Clear failed", it.message ?: "unknown", it); toast.show("Could not clear plan."); saving = false }
                    }
                }) { Text(if (editingPlanId.isNotBlank() && savedPlans.any { it.id == editingPlanId }) "Remove plan" else "Clear all") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
}
