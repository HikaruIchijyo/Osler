package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.PackCatalog
import com.osler.app.data.ProgressStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.PillButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Exam plan editor: name, target date (yyyy-MM-dd) and target question count, plus the live
 * status (countdown, remaining questions and pace).
 */
@Composable
fun ExamPlanScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val scope = rememberCoroutineScope()
    var name by remember(settings) { mutableStateOf(settings.examName) }
    var dateText by remember(settings) {
        mutableStateOf(
            if (settings.examDateEpochDay > 0) runCatching { LocalDate.ofEpochDay(settings.examDateEpochDay).toString() }.getOrDefault("")
            else ""
        )
    }
    var targetText by remember(settings) { mutableStateOf(settings.examQuestionsTarget.toString()) }
    var error by remember { mutableStateOf<String?>(null) }

    val answeredTotal by produceState(0, settings) {
        value = withContext(Dispatchers.IO) {
            val progress = ProgressStore(context)
            PackCatalog.rows(context).sumOf { progress.answeredCount(it.pack.folderName) }
        }
    }
    val plan = StudyInsights.examPlan(settings, answeredTotal)

    Column(Modifier.fillMaxSize()) {
        BackBar("Exam plan", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExamPlanStatus(plan)
            ExamPlanForm(
                name = name, dateText = dateText, targetText = targetText, error = error,
                onNameChange = { name = it },
                onDateChange = { dateText = it },
                onTargetChange = { targetText = it },
                onSave = {
                    val d = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                    val target = targetText.trim().toIntOrNull()
                    when {
                        d == null -> error = "Use yyyy-MM-dd, for example 2027-01-15."
                        target == null || target < 0 -> error = "The target question count must be a number >= 0."
                        else -> {
                            error = null
                            val next = settings.copy(
                                examName = name.trim(),
                                examDateEpochDay = d.toEpochDay(),
                                examQuestionsTarget = target,
                            )
                            scope.launch { store.update(next) }
                        }
                    }
                },
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ExamPlanStatus(
    plan: StudyInsights.ExamPlan?,
) {
    val cs = MaterialTheme.colorScheme
    if (plan == null) {
        HairlineCard {
            Text("No exam plan set", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            Text(
                "Set the exam date and the target question count to see the countdown, remaining questions and pace.",
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
            )
        }
        return
    }
    HairlineCard {
        Text(plan.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
        Text(
            StudyInsights.examDateLabel(plan.targetEpochDay),
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
        )
        Text(
            StudyInsights.countdownLabel(plan.daysLeft),
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (plan.daysLeft >= 0) cs.primary else cs.onSurfaceVariant,
        )
        Text(
            "${plan.answered} of ${plan.targetQuestions} answered · ${plan.remaining} remaining · pace ${plan.pacePerDay}/day",
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun ExamPlanForm(
    name: String,
    dateText: String,
    targetText: String,
    error: String?,
    onNameChange: (String) -> Unit,
    onDateChange: (String) -> Unit,
    onTargetChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    HairlineCard {
        Text("Exam details", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("Name (optional)") },
            shape = RoundedCornerShape(14.dp),
        )
        OutlinedTextField(
            value = dateText,
            onValueChange = onDateChange,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("Exam date (yyyy-MM-dd)") },
            shape = RoundedCornerShape(14.dp),
        )
        OutlinedTextField(
            value = targetText,
            onValueChange = onTargetChange,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("Target questions (0 or more)") },
            shape = RoundedCornerShape(14.dp),
        )
        error?.let { e ->
            Text(
                e,
                Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        PillButton("Save exam plan", onSave, Modifier.fillMaxWidth().padding(top = 14.dp))
    }
}
