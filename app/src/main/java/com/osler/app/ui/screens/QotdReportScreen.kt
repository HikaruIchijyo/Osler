package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.SettingsStore
import com.osler.app.data.StudyInsights
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.theme.LocalOsler
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun QotdReportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val today = remember { LocalDate.now() }
    val month = remember(today) { YearMonth.from(today) }
    val history = remember(settings.qotdHistoryJson) { StudyInsights.qotdHistory(settings) }
    val answeredToday = StudyInsights.isQotdAnswered(settings, today.toEpochDay())
    val monthDays = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val monthEntries = monthDays.mapNotNull { d -> history[d.toEpochDay()] }
    val attempted = monthEntries.size
    val correct = monthEntries.count { it.correct }
    val accuracy = if (attempted == 0) 0 else (correct * 100 / attempted)
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones

    Column(Modifier.fillMaxSize()) {
        BackBar("QOTD streak", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HairlineCard {
                val resultLabel = when {
                    !answeredToday -> "Not attempted today"
                    settings.qotdLastCorrect -> "Today: Correct"
                    else -> "Today: Incorrect"
                }
                val resultColor = when {
                    !answeredToday -> cs.onSurfaceVariant
                    settings.qotdLastCorrect -> cs.primary
                    else -> cs.error
                }
                Text(resultLabel, style = MaterialTheme.typography.titleMedium, color = resultColor)
                Text(
                    "Streak ${settings.qotdStreak} day${if (settings.qotdStreak == 1) "" else "s"} · ${if (answeredToday) "Come back tomorrow for a new question." else "Answer today's question to keep your streak."}",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                )
            }

            HairlineCard {
                Text(
                    "${month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${month.year}",
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface,
                )
                Text(
                    "Your Question of the Day activity this month.",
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
                                    rec?.correct == true -> cs.primary.copy(alpha = .18f)
                                    rec != null -> cs.error.copy(alpha = .14f)
                                    isToday -> cs.surfaceContainerHighest
                                    else -> cs.surfaceContainerLow
                                }
                                val fg = when {
                                    day == null -> androidx.compose.ui.graphics.Color.Transparent
                                    rec?.correct == true -> cs.primary
                                    rec != null -> cs.error
                                    else -> cs.onSurface
                                }
                                Box(
                                    Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(bg),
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
                    LegendDot(color = cs.error, label = "Incorrect")
                    LegendDot(color = cs.onSurfaceVariant, label = "Missed")
                }
            }

            HairlineCard {
                Text("Analysis", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Spacer(Modifier.height(10.dp))
                StatRow("Attempted this month", "$attempted / ${month.lengthOfMonth()}")
                StatRow("Correct", "$correct")
                StatRow("Accuracy", "$accuracy%")
                StatRow("Current streak", "${settings.qotdStreak} day${if (settings.qotdStreak == 1) "" else "s"}")
                Text(
                    if (attempted == 0) "No QOTD attempts recorded this month yet."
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
