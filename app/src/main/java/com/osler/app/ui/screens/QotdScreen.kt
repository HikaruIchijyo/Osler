package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.OslerDb
import com.osler.app.data.PackQuestion
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.OslerSelectableText
import com.osler.app.ui.components.SectionLabel
import com.osler.app.ui.theme.AppSettings
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class QotdDoneState(
    val question: PackQuestion?,
    val chosen: Int,
    val correct: Boolean,
)

@Composable
fun QotdScreen(onBack: () -> Unit, onStart: (QotdLaunch) -> Unit, onReport: () -> Unit = {}, autoStart: Boolean = false) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = AppSettings())
    val today = StudyInsights.todayEpochDay()
    val oslerDb = remember { OslerDb(context) }
    val dbState = rememberDbState(today, settings.qotdHistoryJson, settings.qotdLastAnsweredEpochDay) {
        runCatching {
            oslerDb.importLegacyQotdHistory(settings.qotdHistoryJson)
            val history = oslerDb.qotdHistoryDays()
            val latest = oslerDb.latestQotd()
            (history.containsKey(today)) to latest
        }.getOrDefault(false to null)
    }
    val answeredToday = (dbState?.first == true) || StudyInsights.isQotdAnswered(settings, today)
    val resolving = dbState == null && !answeredToday

    val done = rememberDbState(answeredToday, today, settings.qotdPack, settings.qotdQuestionId) {
        if (!answeredToday) return@rememberDbState null
        withContext(Dispatchers.IO) {
            runCatching {
                val rec = oslerDb.qotdRecord(today)
                val packName = rec?.pack?.takeIf { it.isNotBlank() } ?: settings.qotdPack
                val qid = rec?.questionId?.takeIf { it > 0 } ?: settings.qotdQuestionId
                val chosen = rec?.answerIndex ?: -1
                val correct = rec?.correct ?: settings.qotdLastCorrect
                val q = if (packName.isNotBlank() && qid > 0) {
                    val pack = PackStore(context).find(packName)
                    if (pack != null) PackRepository(context).questions(pack, questionIds = listOf(qid)).firstOrNull() else null
                } else null
                QotdDoneState(question = q, chosen = chosen, correct = correct)
            }.getOrNull()
        }
    }
    val loading = resolving || (answeredToday && done == null)

    // Auto-start path: keep UI minimal to avoid a visible "extra screen" blink.
    if (autoStart && !answeredToday) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
        }
        // Still mount QotdCard so it can resolve and auto-start.
        Box(Modifier.size(0.dp)) {
            QotdCard(onStart = onStart, onReport = onReport, autoStart = true)
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Question of the day", onBack)
        SelectionContainer {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
            when {
                loading -> QotdLoadingCard()
                answeredToday -> QotdDoneCard(done = done, onReport = onReport)
                else -> QotdCard(onStart = onStart, onReport = onReport, autoStart = true)
            }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun QotdLoadingCard() {
    val cs = MaterialTheme.colorScheme
    HairlineCard {
        Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
        Text(
            "Loading question…",
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun QotdDoneCard(done: QotdDoneState?, onReport: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val rose = LocalOsler.current.tones.rose
    if (done == null) {
        QotdLoadingCard()
        return
    }
    val q = done.question
    if (q == null) {
        HairlineCard(onClick = onReport) {
            val resultLabel = if (done.correct) "Correct" else "Incorrect"
            Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
            Text("Done today · $resultLabel", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = if (done.correct) cs.primary else rose)
            Text("Tap for streak and monthly analysis.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        return
    }

    HairlineCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = cs.onSurface, modifier = Modifier.weight(1f))
            Surface(color = (if (done.correct) cs.primary else rose).copy(alpha = 0.14f), shape = MaterialTheme.shapes.small) {
                Text(
                    if (done.correct) "Correct" else "Incorrect",
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (done.correct) cs.primary else rose,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        SectionLabel("Question")
        OslerSelectableText(q.stem, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp), color = cs.onSurface)
        Spacer(Modifier.height(12.dp))
        q.options.forEachIndexed { index, option ->
            val isCorrect = index == q.correctIndex
            val isChosen = index == done.chosen
            val bg = when {
                isCorrect -> cs.primary.copy(alpha = 0.12f)
                isChosen && !isCorrect -> rose.copy(alpha = 0.10f)
                else -> cs.surfaceContainerLow
            }
            val border = when {
                isCorrect -> cs.primary.copy(alpha = 0.45f)
                isChosen && !isCorrect -> rose.copy(alpha = 0.45f)
                else -> cs.outlineVariant
            }
            val label = when {
                isCorrect && isChosen -> "Correct answer · Your answer"
                isCorrect -> "Correct answer"
                isChosen -> "Your answer"
                else -> null
            }
            Surface(
                color = bg,
                shape = MaterialTheme.shapes.medium,
                border = androidx.compose.foundation.BorderStroke(1.dp, border),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    if (label != null) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCorrect) cs.primary else rose,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            "${('A' + index)}.",
                            style = MaterialTheme.typography.labelLarge,
                            color = when {
                                isCorrect -> cs.primary
                                isChosen -> rose
                                else -> cs.onSurfaceVariant
                            },
                            modifier = Modifier.width(28.dp),
                        )
                        OslerSelectableText(
                            option,
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        if (q.explanation.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            SectionLabel("Explanation")
            OslerSelectableText(q.explanation, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp), color = cs.onSurface)
        }
    }

    HairlineCard(onClick = onReport) {
        Text("Streak and monthly analysis", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
        Text("Tap to see your streak and monthly report.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}
