package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timelapse
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.AppLog
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.PackRepository
import com.osler.app.data.ProgressStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private data class PackProgress(
    val row: CatalogRow,
    val answered: Int,
    val correct: Int,
    val incorrect: Int,
    val due: Int,
    val weakest: List<ProgressStore.SubjectStat>,
    val comeback: List<Int>,
    val comebackDue: Int,
    val masteredWrong: List<Int>,
    val labels: Map<Int, String>,
)

/**
 * Progress dashboard: how much of each question bank is answered, how accurate the answers are,
 * and how many cards are due right now. Everything is computed from [ProgressStore]; nothing here
 * is a made-up number.
 */
@Composable
fun ProgressScreen(
    onBack: () -> Unit,
    onOpenBank: (String) -> Unit,
    onOpenQuestion: (folder: String, questionId: Int, title: String) -> Unit = { f, _, _ -> onOpenBank(f) },
) {
    val context = LocalContext.current
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val progressStore = remember { ProgressStore(context) }
    var loading by remember { mutableStateOf(true) }
    var packs by remember { mutableStateOf<List<PackProgress>>(emptyList()) }
    var reloadToken by remember { mutableIntStateOf(0) }

    var loadError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reloadToken) {
        loading = true
        loadError = null
        AppLog.d("Progress", "Loading progress screen", "reload=$reloadToken")
        try {
            val result = withContext(Dispatchers.IO) {
                try {
                    kotlinx.coroutines.withTimeout(15000) {
                        val progress = ProgressStore(context)
                        val repo = PackRepository(context)
                        val rows = PackCatalog.rows(context).filter { it.kind == PackKind.QBank || it.kind == PackKind.Flashcards }
                        AppLog.d("Progress", "Catalog loaded", "packs=${rows.size}")
                        val mapped = ArrayList<PackProgress>()
                        for (row in rows) {
                            ensureActive() // synchronous DB work needs an explicit cancellation point
                            val folder = row.pack.folderName
                            val answeredIds = progress.answered(folder)
                            if (answeredIds.isEmpty()) continue
                            val activeIncorrect = progress.incorrect(folder)
                            val masteredWrong = progress.incorrect(folder)
                                .filter { progress.schedule(folder, it)?.mastered == true }
                                .sorted()
                            // Read only the questions we actually show. Loading every question in
                            // every bank (and cleaning all that HTML) used to stall this screen.
                            val questions = if (row.kind == PackKind.QBank) {
                                repo.questions(row.pack, questionIds = answeredIds)
                            } else emptyList()
                            val labels = questions.associate { q -> q.id to (q.title.ifBlank { q.stem }) }
                            AppLog.d("Progress", "Pack loaded", "folder=$folder answered=${answeredIds.size} labels=${labels.size}")
                            mapped += PackProgress(
                                row = row,
                                answered = answeredIds.size,
                                correct = progress.correctCount(folder),
                                incorrect = activeIncorrect.size,
                                due = progress.dueIds(folder).size,
                                weakest = progress.weakestSubjects(
                                    folder,
                                    questions,
                                    5,
                                    row.subjects.associate { it.id to it.name },
                                ),
                                comeback = activeIncorrect.sorted(),
                                comebackDue = progress.comebackDueCount(folder),
                                masteredWrong = masteredWrong,
                                labels = labels,
                            )
                        }
                        Result.success(mapped.sortedByDescending { it.answered })
                    }
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    Result.failure(Exception("Loading progress timed out."))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Result.failure(e)
                }
            }
            result.onSuccess {
                packs = it
                AppLog.i("Progress", "Progress loaded", "packsWithProgress=${it.size} answered=${it.sumOf { p -> p.answered }}")
            }.onFailure {
                loadError = it.message ?: "Could not read progress."
                AppLog.e("Progress", "Progress load failed", loadError ?: "unknown", it)
            }
        } finally {
            loading = false
        }
    }

    val answered = packs.sumOf { it.answered }
    val correct = packs.sumOf { it.correct }
    val incorrect = packs.sumOf { it.incorrect }
    val due = packs.sumOf { it.due }
    val accuracy = if (answered == 0) 0 else (correct * 100f / answered).toInt()
    val examPlan = StudyInsights.examPlan(settings, answered)
    LaunchedEffect(Unit) { AppLog.d("Progress", "Screen opened", "examPlan=${examPlan != null}") }
    LaunchedEffect(loading, packs.size, answered, loadError) {
        if (!loading) {
            when {
                loadError != null -> AppLog.w("Progress", "Progress screen shows error", loadError ?: "unknown")
                packs.isEmpty() -> AppLog.i("Progress", "Progress screen empty", "no qbank packs with tracked progress; import a qbank and answer questions")
                answered == 0 -> AppLog.i("Progress", "Progress screen has packs but no answers", "packs=${packs.size}")
                else -> AppLog.d("Progress", "Progress screen ready", "packs=${packs.size} answered=$answered due=$due")
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Progress", onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                HairlineCard {
                    Text("Overall", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Metric("Answered", answered.toString(), Icons.Rounded.TaskAlt, Tone.Teal, Modifier.weight(1f))
                        Metric("Accuracy", if (answered == 0) "—" else "$accuracy%", Icons.Rounded.Insights, Tone.Green, Modifier.weight(1f))
                    }
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Metric("To review", incorrect.toString(), Icons.Rounded.School, Tone.Amber, Modifier.weight(1f))
                        Metric("Due now", due.toString(), Icons.Rounded.Timelapse, Tone.Rose, Modifier.weight(1f))
                    }
                }
            }

            item {
                HairlineCard {
                    Text("Exam plan", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    if (examPlan == null) {
                        Text(
                            "No exam plan set. Add one in Exam plan to see countdown and pace here.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(examPlan.name, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            StudyInsights.countdownLabel(examPlan.daysLeft),
                            Modifier.padding(top = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            "${examPlan.answered} of ${examPlan.targetQuestions} answered · ${examPlan.remaining} remaining",
                            Modifier.padding(top = 2.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (examPlan.targetQuestions > 0 && examPlan.daysLeft >= 0 && examPlan.remaining > 0) {
                            Text(
                                "Pace: ${examPlan.pacePerDay} questions/day",
                                Modifier.padding(top = 2.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (loading) {
                item { HairlineCard { Text("Reading your progress…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            } else if (loadError != null) {
                item {
                    HairlineCard {
                        Text("Couldn't load progress", style = MaterialTheme.typography.titleSmall)
                        Text(loadError!!, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Open Logs for details.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else if (packs.isEmpty()) {
                item {
                    HairlineCard {
                        Text("Nothing answered yet", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Start a question bank and your accuracy, weak spots and review queue will appear here.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "If you expected progress here, enable Debug logging in Settings > About, reopen Progress, then share Logs.",
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                item { SectionLabel("By pack", Modifier.padding(top = 8.dp)) }
                items(packs.size) { index ->
                    val p = packs[index]
                    val pct = if (p.row.total > 0) p.answered.toFloat() / p.row.total else 0f
                    val acc = if (p.answered == 0) 0 else (p.correct * 100f / p.answered).toInt()
                    HairlineCard(onClick = { onOpenBank(p.row.pack.folderName) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.Rounded.School, Tone.Teal, size = 42.dp, radius = 14.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    p.row.pack.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${p.answered} of ${p.row.total} answered · $acc% correct",
                                    Modifier.padding(top = 2.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(10.dp))
                        ProgressHairline(pct.coerceIn(0f, 1f), height = 5.dp)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) {
                            Text("${p.incorrect} to review", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${p.due} due now", style = MaterialTheme.typography.labelSmall, color = if (p.due > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (packs.any { it.weakest.isNotEmpty() }) {
                    item { SectionLabel("Weakest subjects", Modifier.padding(top = 8.dp)) }
                    packs.forEach { p ->
                        if (p.weakest.isNotEmpty()) {
                            item(key = "weak-${p.row.pack.folderName}") {
                                HairlineCard(padding = 14.dp) {
                                    Text(p.row.pack.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    Spacer(Modifier.height(8.dp))
                                    p.weakest.forEach { st ->
                                        Surface(
                                            onClick = { onOpenBank(p.row.pack.folderName) },
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(st.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    Text("${st.accuracy}% correct · ${st.missed} missed · ${st.answered} answered", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (packs.any { it.comeback.isNotEmpty() || it.comebackDue > 0 }) {
                    item { SectionLabel("Comeback", Modifier.padding(top = 8.dp)) }
                    packs.forEach { p ->
                        if (p.comeback.isNotEmpty() || p.comebackDue > 0) {
                            item(key = "comeback-${p.row.pack.folderName}") {
                                HairlineCard(padding = 14.dp) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(p.row.pack.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                            Text("${p.comeback.size} to redo · ${p.comebackDue} due now", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(onClick = { onOpenBank(p.row.pack.folderName) }) { Text("Open bank") }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    p.comeback.forEach { id ->
                                        val label = p.labels[id]?.takeIf { it.isNotBlank() } ?: "Question $id"
                                        Surface(
                                            onClick = { onOpenQuestion(p.row.pack.folderName, id, "Question $id") },
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text("Question $id", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (packs.any { it.masteredWrong.isNotEmpty() }) {
                    item { SectionLabel("Suspended", Modifier.padding(top = 8.dp)) }
                    packs.forEach { p ->
                        if (p.masteredWrong.isNotEmpty()) {
                            item(key = "suspended-${p.row.pack.folderName}") {
                                HairlineCard(padding = 14.dp) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(p.row.pack.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                            Text("Marked as known — not in comeback loop", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(onClick = { onOpenBank(p.row.pack.folderName) }) { Text("Open bank") }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    p.masteredWrong.forEach { id ->
                                        val label = p.labels[id]?.takeIf { it.isNotBlank() } ?: "Question $id"
                                        Surface(
                                            onClick = { onOpenQuestion(p.row.pack.folderName, id, "Question $id") },
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text("Question $id", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                                    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun Metric(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tone: Tone, modifier: Modifier = Modifier) {
    val fg = LocalOsler.current.tones.of(tone)
    Surface(
        modifier,
        shape = RoundedCornerShape(16.dp),
        color = fg.copy(alpha = .10f),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Icon(icon, null, Modifier.size(18.dp), tint = fg)
            Text(value, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
