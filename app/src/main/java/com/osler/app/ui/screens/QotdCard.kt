package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.AppLog
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private sealed class QotdUiState {
    data object Loading : QotdUiState()
    data object Disabled : QotdUiState()
    data object Empty : QotdUiState()
    data class Error(val message: String) : QotdUiState()
    data class Ready(val qotd: StudyInsights.Qotd) : QotdUiState()
}

/**
 * Home/Study entry for the Question of the Day. Shows today's deterministic question; tapping
 * it records the selection in settings and starts a one-question session.
 */
@Composable
fun QotdCard(
    onStart: (String, List<Int>, String) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val today = StudyInsights.todayEpochDay()

    val state by produceState<QotdUiState>(
        initialValue = QotdUiState.Loading,
        today,
        settings.qotdEnabled,
        settings.qotdDateEpochDay,
        settings.qotdPack,
        settings.qotdQuestionId,
        settings.examBankFolders,
        refresh,
    ) {
        if (!settings.qotdEnabled) {
            value = QotdUiState.Disabled
            return@produceState
        }
        value = QotdUiState.Loading
        val result = withContext(Dispatchers.IO) {
            runCatching {
                withTimeoutOrNull(12_000L) {
                    val rows = PackCatalog.rows(context)
                    val packStore = PackStore(context)
                    val repo = PackRepository(context)
                    val picked = StudyInsights.questionOfDay(
                        rows = rows,
                        settings = settings,
                        epochDay = today,
                        countFor = { row -> packStore.find(row.pack.folderName)?.let { repo.questionCount(it) } ?: row.total },
                        refAt = { row, index -> packStore.find(row.pack.folderName)?.let { repo.questionRefAt(it, index) } },
                        refById = { row, id -> packStore.find(row.pack.folderName)?.let { repo.questionRefsByIds(it, listOf(id)).firstOrNull() } },
                    )
                    picked to rows
                }
            }
        }
        value = result.fold(
            onSuccess = { timed ->
                if (timed == null) {
                    AppLog.w("QOTD", "Timed out picking question", "day=$today")
                    QotdUiState.Error("Could not load today's question in time.")
                } else {
                    val (qotd, _) = timed
                    if (qotd == null) QotdUiState.Empty else QotdUiState.Ready(qotd)
                }
            },
            onFailure = { e ->
                AppLog.e("QOTD", "Failed to pick question", e.message ?: "unknown", e)
                QotdUiState.Error(e.message?.take(120) ?: "Could not load today's question.")
            }
        )
    }

    val finalState = state

    when (finalState) {
        QotdUiState.Loading -> {
            HairlineCard {
                Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Picking today’s question…",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }
        QotdUiState.Disabled -> {
            HairlineCard {
                Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "QOTD is off. Enable it in Settings > Study.",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }
        QotdUiState.Empty -> {
            HairlineCard {
                Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "No question available. Import a QBank or check selected exam banks in Exam plan.",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return
        }
        is QotdUiState.Error -> {
            HairlineCard(onClick = { refresh++ }) {
                Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    finalState.message,
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Tap to retry", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            return
        }
        is QotdUiState.Ready -> {
            val qotd = finalState.qotd
            if (StudyInsights.isQotdAnswered(settings, today)) {
                HairlineCard(onClick = {
                    scope.launch {
                        val latest = store.settings.first()
                        val currentDay = StudyInsights.todayEpochDay()
                        val alreadySavedToday = latest.qotdDateEpochDay == currentDay &&
                            latest.qotdPack == qotd.folder &&
                            latest.qotdQuestionId == qotd.questionId
                        if (!alreadySavedToday) {
                            store.update(latest.copy(qotdDateEpochDay = currentDay, qotdPack = qotd.folder, qotdQuestionId = qotd.questionId))
                        }
                        onStart(qotd.folder, listOf(qotd.questionId), "Question of the day")
                    }
                }) {
                    Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Answered today · Streak ${settings.qotdStreak}",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Come back tomorrow for a new question. Tap to review today's question.",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return
            }

            HairlineCard(onClick = {
                scope.launch {
                    val latest = store.settings.first()
                    val currentDay = StudyInsights.todayEpochDay()
                    val alreadySavedToday = latest.qotdDateEpochDay == currentDay &&
                        latest.qotdPack == qotd.folder &&
                        latest.qotdQuestionId == qotd.questionId
                    if (!alreadySavedToday) {
                        store.update(
                            latest.copy(
                                qotdDateEpochDay = currentDay,
                                qotdPack = qotd.folder,
                                qotdQuestionId = qotd.questionId,
                            )
                        )
                    }
                    onStart(qotd.folder, listOf(qotd.questionId), "Question of the day")
                }
            }) {
                Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    qotd.label.ifBlank { "Today's question" },
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    qotd.bankTitle + " · Tap to answer",
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
