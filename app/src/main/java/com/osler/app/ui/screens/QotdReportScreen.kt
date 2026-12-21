package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.theme.LocalOsler
import com.osler.app.ui.theme.fade
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Monthly QOTD report: persisted day history, an explicit today marker, and a plain-language summary. */
@Composable
fun QotdReportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val today = remember { LocalDate.now() }
    var month by remember(today) { mutableStateOf(YearMonth.from(today)) }
    val todayDay = today.toEpochDay()
    val storedHistory = remember(settings.qotdHistoryJson, todayDay) {
        val base = StudyInsights.qotdHistory(settings)
        val repairedJson = StudyInsights.repairQotdHistory(settings, todayDay)
        if (repairedJson != null) StudyInsights.qotdHistory(settings.copy(qotdHistoryJson = repairedJson)) else base
    }
    val answeredToday = StudyInsights.isQotdAnswered(settings, todayDay)
    // Persist repaired history once so calendar/stats stay consistent everywhere.
    androidx.compose.runtime.LaunchedEffect(settings.qotdHistoryJson, settings.qotdStreak, settings.qotdLastAnsweredEpochDay, todayDay) {
        val repairedJson = StudyInsights.repairQotdHistory(settings, todayDay)
        if (repairedJson != null) store.update(settings.copy(qotdHistoryJson = repairedJson))
    }
    val history = remember(storedHistory, answeredToday, settings.qotdLastCorrect, settings.qotdStreak, todayDay) {
        if (answeredToday && !storedHistory.containsKey(todayDay)) {
            storedHistory + (todayDay to StudyInsights.QotdDay(todayDay, settings.qotdLastCorrect, settings.qotdStreak))
        } else storedHistory
    }
    val monthLabel = "${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}"
    val monthDays = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val monthEntries = monthDays.mapNotNull { d -> history[d.toEpochDay()] }
    val attempted = monthEntries.size
    val correct = monthEntries.count { it.known && it.correct }
    val known = monthEntries.count { it.known }
    val accuracy = if (known == 0) 0 else (correct * 100 / known)
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones

    Column(Modifier.fillMaxSize()) {
        BackBar("QOTD streak", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HairlineCard {
                val streak = StudyInsights.effectiveStreak(settings, todayDay)
                val resultLabel = when {
                    !answeredToday -> "Not attempted today"
                    settings.qotdLastCorrect -> "Today: Correct"
                    else -> "Today: Incorrect"
                }
                val resultColor = when {
                    !answeredToday -> cs.onSurfaceVariant
                    settings.qotdLastCorrect -> cs.primary
                    else -> tones.rose
                }
                Text(resultLabel, style = MaterialTheme.typography.titleMedium, color = resultColor)
                Text(
                    "Streak $streak day${if (streak == 1) "" else "s"} · ${if (answeredToday) "Come back tomorrow for a new question." else "Answer today's question to keep your streak."}",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }

            HairlineCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(monthLabel, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    TextButton(onClick = { month = month.minusMonths(1) }) { Text("Previous") }
                    TextButton(
                        onClick = { month = month.plusMonths(1) },
                        enabled = month < YearMonth.from(today),
                    ) { Text("Next") }
                }
                Text(
                    "Your Question of the Day activity in this month.",
                    Modifier.padding(top = 2.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("M", "T", "W", "T", "F", "S", "S").forEach { label ->
                        Text(
                            label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val firstDow = (month.atDay(1).dayOfWeek.value + 6) % 7 // Monday=0
                val cells: List<LocalDate?> = List(firstDow) { null } + monthDays
                val rows = (cells.size + 6) / 7
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (r in 0 until rows) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (c in 0 until 7) {
                                val day = cells.getOrNull(r * 7 + c)
                                val rec = day?.let { history[it.toEpochDay()] }
                                val isToday = day == today
                                val bg = when {
                                    day == null -> androidx.compose.ui.graphics.Color.Transparent
                                    rec == null -> if (isToday) cs.surfaceContainerHighest else cs.surfaceContainerLow
                                    !rec.known -> tones.amber.fade(.22f)
                                    rec.correct -> cs.primary.fade(.24f)
                                    else -> tones.rose.fade(.20f)
                                }
                                val fg = when {
                                    day == null -> androidx.compose.ui.graphics.Color.Transparent
                                    rec == null -> cs.onSurface
                                    !rec.known -> tones.amber
                                    rec.correct -> cs.primary
                                    else -> tones.rose
                                }
                                val label = if (day == null) "" else buildString {
                                    append("${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${day.dayOfMonth}")
                                    append(
                                        when {
                                            rec == null -> ", no attempt"
                                            !rec.known -> ", attempted"
                                            rec.correct -> ", correct"
                                            else -> ", incorrect"
                                        }
                                    )
                                    if (isToday) append(", today")
                                }
                                Box(
                                    Modifier.weight(1f).aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(bg)
                                        .border(
                                            if (isToday) 2.dp else 0.dp,
                                            if (isToday) cs.primary else androidx.compose.ui.graphics.Color.Transparent,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .semantics(mergeDescendants = true) { contentDescription = label },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (day != null) {
                                        Text(
                                            day.dayOfMonth.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = fg,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LegendDot(color = cs.primary, label = "Correct")
                    LegendDot(color = tones.rose, label = "Incorrect")
                    LegendDot(color = tones.amber, label = "Attempted")
                }
                Text(
                    "Today's date is outlined in the accent colour.",
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }

            HairlineCard {
                Text("Analysis", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Spacer(Modifier.height(10.dp))
                StatRow("Attempted in ${month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())}", "$attempted / ${month.lengthOfMonth()}")
                StatRow("Correct", "$correct")
                StatRow("Accuracy", "$accuracy%")
                StatRow("Current streak", "$streak day${if (streak == 1) "" else "s"}")
                Text(
                    if (attempted == 0) "No QOTD attempts recorded in this month yet."
                    else if (accuracy >= 70) "Good consistency. Keep the daily streak going."
                    else "Review missed questions and try to answer daily.",
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun LegendDot(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
