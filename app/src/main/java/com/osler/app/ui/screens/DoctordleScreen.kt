package com.osler.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.AppLog
import com.osler.app.data.DiagnosisOption
import com.osler.app.data.DoctordleCase
import com.osler.app.data.DoctordleDaily
import com.osler.app.data.DoctordleRepository
import com.osler.app.data.OslerDb
import com.osler.app.data.SettingsStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.IconChip
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.components.PillButton
import com.osler.app.ui.components.OslerSelectableText
import com.osler.app.ui.components.SectionLabel
import com.osler.app.ui.theme.AppSettings
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DoctordleMode { Daily, Practice }

private data class LoadedDoctordle(
    val opts: List<DiagnosisOption>,
    val count: Int,
    val dayCase: DoctordleCase?,
    val practiceCase: DoctordleCase?,
    val settings: AppSettings,
)

/**
 * Offline Doctordle drill: daily deterministic case (QOTD-like) plus random practice mode.
 * Starts with the question (clue 1); each wrong guess reveals the next verbatim clue as a hint.
 * Reveal appears only after all attempts are used. Practice uses a separate no-repeat pool.
 */
@Composable
fun DoctordleScreen(onBack: () -> Unit, onReport: () -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()
    val settings by store.settings.collectAsState(initial = AppSettings())
    val repo = remember { DoctordleRepository(context) }
    val oslerDb = remember { OslerDb(context) }
    val cs = MaterialTheme.colorScheme
    val rose = LocalOsler.current.tones.rose
    val today = remember { DoctordleDaily.todayEpochDay() }
    val maxGuesses = DoctordleDaily.MAX_GUESSES

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var diagnoses by remember { mutableStateOf<List<DiagnosisOption>>(emptyList()) }
    var caseCount by remember { mutableIntStateOf(0) }
    var dailyCase by remember { mutableStateOf<DoctordleCase?>(null) }
    var practiceCase by remember { mutableStateOf<DoctordleCase?>(null) }
    var mode by rememberSaveable { mutableStateOf(DoctordleMode.Daily) }

    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<DiagnosisOption?>(null) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                // Read persisted settings first so the daily case is stable across restarts.
                val current = store.settings.first()
                val opts = repo.allDiagnoses()
                val c = repo.caseCount()
                val dayCase = DoctordleDaily.caseForDay(repo, current, today)
                val seen = DoctordleDaily.parseSeenIds(current.doctordlePracticeSeenJson)
                val practice = when {
                    current.doctordlePracticeCaseId.isNotBlank() ->
                        runCatching { repo.caseById(current.doctordlePracticeCaseId) }.getOrNull()
                    else -> DoctordleDaily.pickPracticeCase(repo, seen)
                }
                LoadedDoctordle(opts, c, dayCase, practice, current)
            }
        }
        result.onSuccess { loaded ->
            diagnoses = loaded.opts
            caseCount = loaded.count
            dailyCase = loaded.dayCase
            practiceCase = loaded.practiceCase
            val current = loaded.settings
            if (loaded.dayCase == null) {
                loadError = "No cases are bundled yet. Add cases to tools/doctordle/cases.jsonl and rebuild the asset."
            } else {
                val dayFix = current.doctordleDateEpochDay != today || current.doctordleCaseId != loaded.dayCase.caseId
                val practiceFix = loaded.practiceCase != null && current.doctordlePracticeCaseId != loaded.practiceCase.caseId
                if (dayFix || practiceFix) {
                    var next = current
                    if (dayFix) next = next.copy(doctordleDateEpochDay = today, doctordleCaseId = loaded.dayCase.caseId)
                    if (practiceFix) next = next.copy(
                        doctordlePracticeCaseId = loaded.practiceCase!!.caseId,
                        doctordlePracticeGuessesJson = "[]",
                        doctordlePracticeSolved = false,
                        doctordlePracticeAnswered = false,
                    )
                    store.update(next)
                }
            }
            AppLog.d("Doctordle", "Cases loaded", "day=$today case=${loaded.dayCase?.caseId.orEmpty()} practice=${loaded.practiceCase?.caseId.orEmpty()} cases=${loaded.count} diagnoses=${loaded.opts.size}")
            loading = false
        }.onFailure { e ->
            loadError = e.message ?: "Couldn't load Doctordle data."
            loading = false
        }
    }

    val isDaily = mode == DoctordleMode.Daily
    val dc = dailyCase
    val pc = practiceCase
    val case = if (isDaily) dc else pc
    val sameDay = settings.doctordleDateEpochDay == today && dc != null && settings.doctordleCaseId == dc.caseId
    val dailyGuesses = remember(settings.doctordleGuessesJson, sameDay) {
        if (sameDay) DoctordleDaily.parseGuesses(settings.doctordleGuessesJson) else emptyList()
    }
    val practiceGuesses = remember(settings.doctordlePracticeGuessesJson, settings.doctordlePracticeCaseId) {
        DoctordleDaily.parseGuesses(settings.doctordlePracticeGuessesJson)
    }
    val guesses = if (isDaily) dailyGuesses else practiceGuesses
    val answeredDaily = sameDay && DoctordleDaily.isAnsweredToday(settings, today)
    val answeredPractice = settings.doctordlePracticeAnswered && settings.doctordlePracticeCaseId.isNotBlank() && pc?.caseId == settings.doctordlePracticeCaseId
    val answered = if (isDaily) answeredDaily else answeredPractice
    val solved = if (isDaily) (answeredDaily && settings.doctordleSolved) else (answeredPractice && settings.doctordlePracticeSolved)
    val exhausted = guesses.size >= maxGuesses
    val streak = DoctordleDaily.effectiveStreak(settings, today)
    val seenPractice = remember(settings.doctordlePracticeSeenJson) { DoctordleDaily.parseSeenIds(settings.doctordlePracticeSeenJson) }
    val practiceExhausted = remember(seenPractice, caseCount) { caseCount > 0 && seenPractice.size >= caseCount }
    val allClues = remember(case) {
        if (case == null) emptyList() else case.clues.ifEmpty { listOf(case.clue) }
    }
    // Question first, then one new verbatim clue per wrong guess; full set only after answering.
    val revealedCount = if (answered) allClues.size else (guesses.size + 1).coerceIn(1, allClues.size.coerceAtLeast(1))
    val visibleClues = allClues.take(revealedCount)

    val suggestions = remember(query, guesses, answered) {
        if (answered) emptyList()
        else {
            val guessedIds = guesses.map { it.id }.toSet()
            repo.suggestionsFts(query, limit = 8).filter { it.diagnosisId !in guessedIds }
        }
    }

    fun commitDailyAnswer(solvedAnswer: Boolean) {
        val c = dailyCase ?: return
        val nextStreak = DoctordleDaily.streakAfterAnswer(settings, today)
        val next = settings.copy(
            doctordleSolved = solvedAnswer,
            doctordleStreak = nextStreak,
            doctordleLastAnsweredEpochDay = today,
            doctordleHistoryJson = DoctordleDaily.upsertHistory(settings, today, solvedAnswer, nextStreak, c.caseId),
        )
        scope.launch {
            store.update(next)
            withContext(Dispatchers.IO) {
                oslerDb.recordDoctordleRun(today, c.caseId, "daily", solvedAnswer, dailyGuesses.size)
                com.osler.app.data.Achievements.evaluateDoctordleRun(oslerDb, solved = solvedAnswer, guesses = dailyGuesses.size)
                com.osler.app.data.Achievements.evaluate(oslerDb, qotdStreak = next.qotdStreak, totalCorrectAnswers = oslerDb.doctordleStats().solved)
            }
        }
    }

    fun markPracticeSeen(caseId: String): String {
        val nextSeen = DoctordleDaily.parseSeenIds(settings.doctordlePracticeSeenJson).toMutableSet().apply { if (caseId.isNotBlank()) add(caseId) }
        return DoctordleDaily.serializeSeenIds(nextSeen)
    }

    fun loadNextPractice(resetPool: Boolean = false) {
        scope.launch {
            val current = store.settings.first()
            val seen = if (resetPool) emptySet() else DoctordleDaily.parseSeenIds(current.doctordlePracticeSeenJson)
            val picked = withContext(Dispatchers.IO) {
                DoctordleDaily.pickPracticeCase(repo, seen, excludeCaseId = current.doctordlePracticeCaseId)
            }
            if (picked == null) {
                practiceCase = null
                if (resetPool) {
                    store.update(current.copy(doctordlePracticeCaseId = "", doctordlePracticeGuessesJson = "[]", doctordlePracticeSolved = false, doctordlePracticeAnswered = false, doctordlePracticeSeenJson = "[]"))
                }
                return@launch
            }
            practiceCase = picked
            store.update(
                current.copy(
                    doctordlePracticeCaseId = picked.caseId,
                    doctordlePracticeGuessesJson = "[]",
                    doctordlePracticeSolved = false,
                    doctordlePracticeAnswered = false,
                    doctordlePracticeSeenJson = if (resetPool) "[]" else current.doctordlePracticeSeenJson,
                )
            )
            query = ""
            selected = null
        }
    }

    fun submitGuess() {
        val c = case ?: return
        if (answered || exhausted) return
        val pick = selected ?: suggestions.firstOrNull() ?: return
        if (guesses.any { it.id == pick.diagnosisId }) return
        val correct = DoctordleRepository.isCorrectGuess(pick, c)
        val option = diagnoses.firstOrNull { it.diagnosisId == pick.diagnosisId } ?: pick
        val nextGuesses = guesses + DoctordleDaily.Guess(option.diagnosisId, option.name, correct)
        query = ""
        selected = null
        if (isDaily) {
            val next = settings.copy(
                doctordleDateEpochDay = today,
                doctordleCaseId = c.caseId,
                doctordleGuessesJson = DoctordleDaily.serializeGuesses(nextGuesses),
            )
            if (correct) {
                val nextStreak = DoctordleDaily.streakAfterAnswer(next, today)
                scope.launch {
                    store.update(
                        next.copy(
                            doctordleSolved = true,
                            doctordleStreak = nextStreak,
                            doctordleLastAnsweredEpochDay = today,
                            doctordleHistoryJson = DoctordleDaily.upsertHistory(next, today, true, nextStreak, c.caseId),
                        )
                    )
                    withContext(Dispatchers.IO) {
                        oslerDb.recordDoctordleRun(today, c.caseId, "daily", true, nextGuesses.size)
                        com.osler.app.data.Achievements.evaluateDoctordleRun(oslerDb, solved = true, guesses = nextGuesses.size)
                        com.osler.app.data.Achievements.evaluate(oslerDb, qotdStreak = next.qotdStreak, totalCorrectAnswers = oslerDb.doctordleStats().solved)
                    }
                }
            } else {
                scope.launch { store.update(next) }
            }
        } else {
            scope.launch {
                store.update(
                    settings.copy(
                        doctordlePracticeCaseId = c.caseId,
                        doctordlePracticeGuessesJson = DoctordleDaily.serializeGuesses(nextGuesses),
                        doctordlePracticeSolved = correct,
                        doctordlePracticeAnswered = correct, // wrong+exhausted: wait for explicit Reveal
                        doctordlePracticeSeenJson = if (correct) markPracticeSeen(c.caseId) else settings.doctordlePracticeSeenJson,
                    )
                )
                if (correct) {
                    withContext(Dispatchers.IO) {
                        oslerDb.recordDoctordleRun(today, c.caseId, "practice", true, nextGuesses.size)
                        com.osler.app.data.Achievements.evaluateDoctordleRun(oslerDb, solved = true, guesses = nextGuesses.size)
                    }
                }
            }
        }
    }

    fun revealCurrent() {
        val c = case ?: return
        if (answered) return
        if (isDaily) {
            commitDailyAnswer(solvedAnswer = false)
        } else {
            scope.launch {
                store.update(
                    settings.copy(
                        doctordlePracticeCaseId = c.caseId,
                        doctordlePracticeAnswered = true,
                        doctordlePracticeSolved = false,
                        doctordlePracticeSeenJson = markPracticeSeen(c.caseId),
                    )
                )
                withContext(Dispatchers.IO) { oslerDb.recordDoctordleRun(today, c.caseId, "practice", false, practiceGuesses.size) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Doctordle", onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loading) {
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 32.dp), Arrangement.Center) {
                        CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
                    }
                }
                return@LazyColumn
            }
            if (loadError != null || (case == null && isDaily)) {
                item {
                    HairlineCard {
                        Text("Couldn't start Doctordle", style = MaterialTheme.typography.titleSmall, color = rose)
                        Text(
                            loadError ?: "No case available today.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                return@LazyColumn
            }
            if (case == null && !isDaily) {
                item {
                    HairlineCard {
                        Text("Practice pool complete", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                        Text(
                            "You've seen every bundled case in practice. Reset the pool to go again (daily streak/history stays intact).",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                item {
                    PillButton(text = "Reset practice pool", onClick = { loadNextPractice(resetPool = true) }, modifier = Modifier.fillMaxWidth())
                }
                return@LazyColumn
            }
            val case = case!!

            item {
                HairlineCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(
                            text = "Daily",
                            onClick = { mode = DoctordleMode.Daily; query = ""; selected = null },
                            filled = isDaily,
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            text = "Practice",
                            onClick = { mode = DoctordleMode.Practice; query = ""; selected = null },
                            filled = !isDaily,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconChip(Icons.Rounded.Lightbulb, Tone.Amber, size = 40.dp, radius = 13.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                if (isDaily) "TODAY'S CASE" else "PRACTICE CASE",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                            Text(
                                if (isDaily) {
                                    "${guesses.size} of $maxGuesses guesses · $revealedCount of ${allClues.size} clues · Streak $streak day${if (streak == 1) "" else "s"}"
                                } else {
                                    "${guesses.size} of $maxGuesses guesses · $revealedCount of ${allClues.size} clues · ${seenPractice.size} of $caseCount seen"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                    visibleClues.forEachIndexed { index, clueText ->
                        Row(Modifier.padding(top = 10.dp)) {
                            Text(
                                if (index == 0) "Q" else "H$index",
                                Modifier.width(26.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (index == 0) cs.primary else rose,
                            )
                            Text(
                                clueText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (answered && case.tags.isNotEmpty()) {
                        Text(
                            case.tags.joinToString(" · "),
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    if (!answered && !exhausted && revealedCount < allClues.size) {
                        Text(
                            "Wrong guesses reveal the remaining ${allClues.size - revealedCount} clue${if (allClues.size - revealedCount == 1) "" else "s"}, one at a time.",
                            Modifier.padding(top = 10.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }

            if (guesses.isNotEmpty()) {
                item { SectionLabel("Your guesses") }
                guesses.forEachIndexed { index, g ->
                    item(key = "guess-${index}") {
                        HairlineCard(padding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (g.correct) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
                                    null,
                                    tint = if (g.correct) cs.primary else rose,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("${index + 1}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    g.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            if (answered) {
                item {
                    HairlineCard {
                        Text(
                            if (solved) "Correct!" else "Answer revealed",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (solved) cs.primary else rose,
                        )
                        Text(
                            "Answer: ${case.diagnosis}",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = cs.onSurface,
                        )
                        Text(
                            if (isDaily) "You've done today's case. Come back tomorrow for a new one, or try Practice."
                            else "Practice case finished. This case won't repeat until you've seen every case.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                if (case.description.isNotBlank()) {
                    item {
                        HairlineCard {
                            Text(
                                "Case explanation",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                            OslerSelectableText(
                                case.description,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 10.dp),
                                color = cs.onSurface,
                            )
                        }
                    }
                }
                if (!isDaily) {
                    item {
                        if (practiceExhausted) {
                            HairlineCard {
                                Text("Practice pool complete", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                                Text(
                                    "You've seen every bundled case. Reset the practice pool to start over (daily streak/history is not affected).",
                                    Modifier.padding(top = 4.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    item {
                        PillButton(
                            text = if (practiceExhausted) "Reset practice pool" else "Next practice case",
                            onClick = { loadNextPractice(resetPool = practiceExhausted) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else if (exhausted) {
                item {
                    HairlineCard {
                        Text(
                            "No guesses left",
                            style = MaterialTheme.typography.titleMedium,
                            color = rose,
                        )
                        Text(
                            "Reveal the answer to record this case.",
                            Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                item {
                    PillButton(
                        text = "Reveal answer",
                        onClick = { revealCurrent() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; selected = null },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = CircleShape,
                        placeholder = { Text("Type a diagnosis…", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = ""; selected = null }, modifier = Modifier.size(44.dp)) {
                                    Icon(Icons.Rounded.Close, "Clear guess", tint = cs.onSurfaceVariant)
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitGuess() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = cs.primary,
                            unfocusedBorderColor = cs.outlineVariant,
                            focusedContainerColor = cs.surfaceContainerLow,
                            unfocusedContainerColor = cs.surfaceContainerLow,
                            focusedLeadingIconColor = cs.onSurfaceVariant,
                            unfocusedLeadingIconColor = cs.onSurfaceVariant,
                        ),
                    )
                }
                item {
                    PillButton(
                        text = "Submit guess",
                        onClick = { submitGuess() },
                        enabled = selected != null || suggestions.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotBlank()) {
                    if (suggestions.isNotEmpty()) {
                        item { SectionLabel("Suggestions") }
                        suggestions.forEach { option ->
                            item(key = "sugg-${option.diagnosisId}") {
                                HairlineCard(onClick = { selected = option; query = option.name }, padding = 12.dp) {
                                    Text(
                                        option.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected?.diagnosisId == option.diagnosisId) cs.primary else cs.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        item {
                            Text(
                                "Tap a suggestion to fill it, then submit your guess. ${diagnoses.size} diagnosis options available offline.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    } else {
                        item {
                            Text(
                                "No matching diagnosis. Try a different spelling.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                PillButton(
                    text = "Streak and monthly analysis",
                    onClick = onReport,
                    modifier = Modifier.fillMaxWidth(),
                    filled = false,
                )
            }

            item {
                Text(
                    "Daily mode gives one offline case per local day. Practice mode draws unseen cases at random (no repeats until the pool is exhausted). $caseCount bundled case${if (caseCount == 1) "" else "s"}, ${diagnoses.size} diagnosis options. Turn Doctordle off in Settings › Study.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}
