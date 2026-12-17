package com.osler.app.ui.screens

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
import com.osler.app.ui.components.PillButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private data class ExamTemplate(val key: String, val label: String, val defaultQuestions: Int)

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
    var name by remember(settings.examName) { mutableStateOf(settings.examName) }
    var date by remember(settings.examDateEpochDay) {
        mutableStateOf(settings.examDateEpochDay.takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it).toString() } ?: "")
    }
    var target by remember(settings.examQuestionsTarget) { mutableStateOf(settings.examQuestionsTarget.takeIf { it > 0 }?.toString() ?: "") }
    var template by remember(settings.examTemplate) { mutableStateOf(settings.examTemplate.ifBlank { "custom" }) }
    var selectedBanks by remember(settings.examBankFolders) { mutableStateOf(StudyInsights.selectedExamBankFolders(settings)) }
    var showDatePicker by remember { mutableStateOf(false) }
    // Saved plan summary expands on tap; the setup form below stays the editor.
    var showPlanDetails by remember { mutableStateOf(false) }
    val hasSavedPlan = settings.examDateEpochDay > 0 || settings.examQuestionsTarget > 0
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
    val answered by produceState(0, selectedBanks, allBanks) {
        value = withContext(Dispatchers.IO) {
            val progress = ProgressStore(context)
            scopedBanks(allBanks).sumOf { progress.answeredCount(it.pack.folderName) }
        }
    }
    val scopedTotal by produceState(0, selectedBanks, allBanks) {
        value = withContext(Dispatchers.IO) {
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
                if (preview == null) {
                    Text(
                        "No exam plan saved yet.",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(preview.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(StudyInsights.countdownLabel(preview.daysLeft), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "${preview.answered} of ${preview.targetQuestions} answered · ${preview.remaining} remaining",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (preview.targetQuestions > 0 && preview.daysLeft >= 0 && preview.remaining > 0) {
                        Text("Pace: ${preview.pacePerDay} questions/day", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selectedBanks.isNotEmpty()) {
                        Text("Banks selected: ${selectedBanks.size}", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (showPlanDetails) {
                        Text("Template: ${EXAM_TEMPLATES.firstOrNull { it.key == template }?.label ?: template}", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Edit the fields below and save, or start a new plan.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextButton(onClick = {
                                name = ""; date = ""; target = ""; template = "custom"; selectedBanks = emptySet()
                                showPlanDetails = false
                            }) { Text("New plan") }
                        }
                    }
                }
            }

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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (saving) "Saving…" else "Save plan", {
                    if (saving) return@PillButton
                    val d = runCatching { if (date.isBlank()) -1L else LocalDate.parse(date.trim()).toEpochDay() }.getOrDefault(-1L)
                    val next = settings.copy(
                        examName = name.trim(),
                        examDateEpochDay = d,
                        examQuestionsTarget = target.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        examBankFolders = selectedBanks.joinToString(","),
                        examTemplate = template,
                    )
                    saving = true
                    scope.launch {
                        runCatching { store.update(next) }
                            .onSuccess {
                                AppLog.i("ExamPlan", "Saved exam plan", "name=${next.examName} date=${next.examDateEpochDay} target=${next.examQuestionsTarget} banks=${selectedBanks.size}/${allBanks.size} template=$template")
                                savedMsg = "Exam plan saved."
                                onBack()
                            }
                            .onFailure {
                                AppLog.e("ExamPlan", "Save failed", it.message ?: "unknown", it)
                                savedMsg = "Could not save plan: ${it.message}"
                                saving = false
                            }
                    }
                }, enabled = !saving)
                TextButton(enabled = !saving, onClick = {
                    name = ""; date = ""; target = ""; selectedBanks = emptySet(); template = "custom"
                    saving = true
                    scope.launch {
                        runCatching { store.update(settings.copy(examName = "", examDateEpochDay = -1L, examQuestionsTarget = 0, examBankFolders = "", examTemplate = "")) }
                            .onSuccess { AppLog.i("ExamPlan", "Cleared exam plan"); savedMsg = "Exam plan cleared."; onBack() }
                            .onFailure { AppLog.e("ExamPlan", "Clear failed", it.message ?: "unknown", it); savedMsg = "Could not clear plan."; saving = false }
                    }
                }) { Text("Clear") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
