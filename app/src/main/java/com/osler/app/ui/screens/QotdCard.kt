package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackQuestion
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed class QotdUiState {
    data object Loading : QotdUiState()
    data class Ready(val qotd: StudyInsights.Qotd?) : QotdUiState()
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
    val today = StudyInsights.todayEpochDay()

    val state by produceState<QotdUiState>(
        QotdUiState.Loading,
        today,
        settings.qotdDateEpochDay,
        settings.qotdPack,
        settings.qotdQuestionId,
    ) {
        value = withContext(Dispatchers.IO) {
            val rows = PackCatalog.rows(context)
            val questionsByFolder: (String) -> List<PackQuestion> = { folder ->
                val p = PackStore(context).find(folder)
                if (p == null) emptyList() else PackRepository(context).questions(p)
            }
            QotdUiState.Ready(StudyInsights.questionOfDay(rows, questionsByFolder, settings, today))
        }
    }

    val qotd = (state as? QotdUiState.Ready)?.qotd
    val loading = state is QotdUiState.Loading

    if (loading) {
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

    if (qotd == null) {
        HairlineCard {
            Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "No question is available today.",
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    if (StudyInsights.isQotdAnswered(settings, today)) {
        HairlineCard {
            Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "Answered today.",
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodyMedium,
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
            onStart(qotd.folder, listOf(qotd.questionId), qotd.bankTitle)
        }
    }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Question of the Day",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                qotd.label,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Text(
            qotd.bankTitle,
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
