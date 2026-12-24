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

/** Identity of the QOTD session, captured when the question is opened (not re-derived later). */
data class QotdLaunch(val folder: String, val questionId: Int, val epochDay: Long)

private sealed class QotdUiState {
    data object Loading : QotdUiState()
    data object Disabled : QotdUiState()
    data object Empty : QotdUiState()
    data class Error(val message: String) : QotdUiState()
    data class Ready(val qotd: StudyInsights.Qotd, val poolExhausted: Boolean = false, val seenCount: Int = 0) : QotdUiState()
}

private object QotdCardCache {
    var epochDay: Long = Long.MIN_VALUE
    var key: String = ""
    var state: QotdUiState? = null
}

/**
 * Home/Study entry for the Question of the Day. Shows today's deterministic question; tapping
 * it records the selection in settings and starts a one-question session.
 */
@Composable
fun QotdCard(
    onStart: (QotdLaunch) -> Unit,
    onReport: () -> Unit = {},
    autoStart: Boolean = false,
) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val today = StudyInsights.todayEpochDay()
    val cacheKey = listOf(settings.qotdEnabled, settings.qotdPack, settings.qotdQuestionId, settings.examBankFolders, settings.qotdSeenResetEpochDay).joinToString("|")
    val cached = QotdCardCache.state?.takeIf { QotdCardCache.epochDay == today && QotdCardCache.key == cacheKey }

    val state by produceState<QotdUiState>(
        initialValue = cached ?: QotdUiState.Loading,
        today,
        settings.qotdEnabled,
        settings.qotdDateEpochDay,
        settings.qotdPack,
        settings.qotdQuestionId,
        settings.examBankFolders,
        refresh,
    ) {
        if (cached != null && refresh == 0) {
            // Keep the resolved card stable across home visits; answer state comes from settings.
            value = cached
            return@produceState
        }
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
                    val seen = runCatching {
                        val db = com.osler.app.data.OslerDb(context)
                        db.importLegacyQotdHistory(settings.qotdHistoryJson)
                        db.seenQotdKeys(settings.qotdSeenResetEpochDay)
                    }.getOrDefault(emptySet())
                    val picked = StudyInsights.questionOfDay(
                        rows = rows,
                        settings = settings,
                        epochDay = today,
                        countFor = { row -> packStore.find(row.pack.folderName)?.let { repo.questionCount(it) } ?: row.total },
                        refAt = { row, index -> packStore.find(row.pack.folderName)?.let { repo.questionRefAt(it, index) } },
                        refById = { row, id -> packStore.find(row.pack.folderName)?.let { repo.questionRefsByIds(it, listOf(id)).firstOrNull() } },
                        seenKeys = seen,
                    )
                    Triple(picked, rows, seen.size)
                }
            }
        }
        val resolved = result.fold(
            onSuccess = { timed ->
                if (timed == null) {
                    AppLog.w("QOTD", "Timed out picking question", "day=$today")
                    QotdUiState.Error("Could not load today's question in time.")
                } else {
                    val (qotd, _, seenCount) = timed
                    if (qotd == null) QotdUiState.Empty
                    else QotdUiState.Ready(qotd, poolExhausted = seenCount >= qotd.totalCandidates && qotd.totalCandidates > 0, seenCount = seenCount)
                }
            },
            onFailure = { e ->
                AppLog.e("QOTD", "Failed to pick question", e.message ?: "unknown", e)
                QotdUiState.Error(e.message?.take(120) ?: "Could not load today's question.")
            }
        )
        QotdCardCache.epochDay = today
        QotdCardCache.key = cacheKey
        QotdCardCache.state = resolved
        value = resolved
    }

    val finalState = state
    var autoStarted by remember(autoStart, today) { mutableStateOf(false) }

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
            val oslerDb = remember { com.osler.app.data.OslerDb(context) }
            val dbAnsweredToday = rememberDbState(today, settings.qotdHistoryJson, settings.qotdLastAnsweredEpochDay) {
                oslerDb.importLegacyQotdHistory(settings.qotdHistoryJson)
                oslerDb.qotdHistoryDays().containsKey(today)
            }
            val answeredToday = dbAnsweredToday ?: StudyInsights.isQotdAnswered(settings, today)
            val dbLastCorrect = rememberDbState(dbAnsweredToday) {
                if (dbAnsweredToday == true) oslerDb.latestQotd()?.takeIf { it.first == today }?.second else null
            }
            val lastCorrect = dbLastCorrect ?: settings.qotdLastCorrect
            if (answeredToday) {
                val resultLabel = if (lastCorrect) "Correct" else "Incorrect"
                val resultColor = if (lastCorrect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                HairlineCard(onClick = onReport) {
                    Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Done today · $resultLabel",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = resultColor,
                    )
                    Text(
                        "Tap for streak and monthly analysis.",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return
            }

            val start: () -> Unit = {
                scope.launch {
                    val currentDay = StudyInsights.todayEpochDay()
                    store.update { latest ->
                        val alreadySavedToday = latest.qotdDateEpochDay == currentDay &&
                            latest.qotdPack == qotd.folder &&
                            latest.qotdQuestionId == qotd.questionId
                        if (alreadySavedToday) latest else latest.copy(
                            qotdDateEpochDay = currentDay,
                            qotdPack = qotd.folder,
                            qotdQuestionId = qotd.questionId,
                        )
                    }
                    onStart(QotdLaunch(qotd.folder, qotd.questionId, currentDay))
                }
            }
            if (autoStart && !autoStarted) {
                LaunchedEffect(qotd.folder, qotd.questionId, autoStart) {
                    autoStarted = true
                    start()
                }
            }
            // When auto-starting (QOTD screen), skip the intermediate details card.
            if (autoStart) {
                HairlineCard {
                    Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Opening today’s question…",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                return
            }
            HairlineCard(onClick = start) {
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
                if (finalState.poolExhausted) {
                    Text(
                        "No-repeat pool exhausted (${finalState.seenCount}/${qotd.totalCandidates} seen). Reset it in Settings › Study.",
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
    }
}
