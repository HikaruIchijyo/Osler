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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.OslerDb
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.theme.AppSettings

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
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("QOTD", "Screen opened", "answeredToday=$answeredToday") }

    Column(Modifier.fillMaxSize()) {
        BackBar("Question of the day", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when {
                resolving -> HairlineCard {
                    Text("Question of the Day", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Checking today's question…",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> QotdCard(onStart = onStart, onReport = onReport, autoStart = if (answeredToday) false else autoStart)
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
