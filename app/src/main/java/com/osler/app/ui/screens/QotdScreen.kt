package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard

@Composable
fun QotdScreen(onBack: () -> Unit, onStart: (QotdLaunch) -> Unit, onReport: () -> Unit = {}, autoStart: Boolean = false) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val scope = rememberCoroutineScope()
    val today = StudyInsights.todayEpochDay()
    val oslerDb = remember { com.osler.app.data.OslerDb(context) }
    val dbState = rememberDbState(today, settings.qotdHistoryJson, settings.qotdLastAnsweredEpochDay) {
        runCatching {
            oslerDb.importLegacyQotdHistory(settings.qotdHistoryJson)
            val history = oslerDb.qotdHistoryDays()
            val latest = oslerDb.latestQotd()
            (history.containsKey(today)) to latest
        }.getOrDefault(false to null)
    }
    val dbAnswered = dbState?.first
    val settingsAnswered = StudyInsights.isQotdAnswered(settings, today)
    val answeredToday = dbAnswered == true || settingsAnswered
    val resolving = dbAnswered == null && !settingsAnswered
    val lastCorrect = dbState?.second?.takeIf { it.first == today }?.second ?: settings.qotdLastCorrect
    val dbStreak = rememberDbState(dbState) { oslerDb.qotdStreak(today) }
    val streak = dbStreak ?: StudyInsights.streakFromHistory(StudyInsights.qotdHistory(settings).keys, today)
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("QOTD", "Screen opened", "answeredToday=$answeredToday") }
    Column(Modifier.fillMaxSize()) {
        BackBar("Question of the day", onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when {
                answeredToday -> {
                    val resultLabel = if (lastCorrect) "Correct" else "Incorrect"
                    val resultColor = if (lastCorrect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    HairlineCard(onClick = onReport) {
                        Text("You've done today's question", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Result: $resultLabel · Streak $streak.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = resultColor,
                        )
                        Text(
                            "Tap to see your streak and monthly analysis.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                resolving -> {
                    HairlineCard {
                        Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Checking today's question…",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    QotdCard(onStart = onStart, onReport = onReport, autoStart = autoStart)
                }
            }
            if (!autoStart || answeredToday) {
                HairlineCard {
                    Text("How it works", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "One deterministic question per local day from your enabled QBank packs. You can turn it off in Settings > Study.",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Answered today: ${if (answeredToday) "yes" else "not yet"} · Streak: $streak",
                        Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                HairlineCard(onClick = {
                    scope.launch { store.update(settings.copy(qotdSeenResetEpochDay = today)) }
                }) {
                    Text("Reset QOTD no-repeat pool", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "If you've seen every question, reset the no-repeat pool to allow repeats (history stays).",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
