package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.AiClient
import com.osler.app.data.AiKeyStore
import com.osler.app.data.AiPrompts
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

private fun buildDoctordleExplainPrompt(case: DoctordleCase, guesses: List<DoctordleDaily.Guess>, solved: Boolean): String {
    val clueText = case.clues.ifEmpty { listOf(case.clue) }.mapIndexed { i, c -> "${i + 1}. $c" }.joinToString("\n")
    val guessText = if (guesses.isEmpty()) "No guesses were made."
    else guesses.mapIndexed { i, g -> "${i + 1}. ${g.name} (${if (g.correct) "correct" else "incorrect"})" }.joinToString("\n")
    val outcome = if (solved) "The user solved it." else "The answer was revealed / user did not solve it."
    return buildString {
        append("Explain this Doctordle case.\n\n")
        append("Diagnosis: ").append(case.diagnosis).append('\n')
        append("Outcome: ").append(outcome).append('\n')
        append("Guesses:\n").append(guessText).append("\n\n")
        append("Clues (verbatim):\n").append(clueText).append("\n\n")
        if (case.description.isNotBlank()) append("Case note:\n").append(case.description.take(1600)).append("\n\n")
        append("Give a short explanation: why this diagnosis fits the clues, key discriminators, and main mimics to rule out. Keep it brief.")
    }
}

/**
 * Offline Doctordle drill: daily deterministic case (QOTD-like) plus random practice mode.
 * Starts with the question (clue 1); each wrong guess reveals the next verbatim clue as a hint.
 * Reveal appears only after all attempts are used. Practice uses a separate no-repeat pool.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DoctordleScreen(
    onBack: () -> Unit,
    onReport: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onOpenAiChat: (prefill: String, context: String) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()
    val settings by store.settings.collectAsState(initial = AppSettings())
    val repo = remember { DoctordleRepository(context) }
    val oslerDb = remember { OslerDb(context) }
    val cs = MaterialTheme.colorScheme
    val rose = LocalOsler.current.tones.rose
    val today = DoctordleDaily.todayEpochDay()
    val maxGuesses = DoctordleDaily.MAX_GUESSES

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var diagnoses by remember { mutableStateOf<List<DiagnosisOption>>(emptyList()) }
    var caseCount by remember { mutableIntStateOf(0) }
    var dailyCase by remember { mutableStateOf<DoctordleCase?>(null) }
    var practiceCase by remember { mutableStateOf<DoctordleCase?>(null) }
    var mode by rememberSaveable { mutableStateOf(DoctordleMode.Daily) }

    var query by remember { mutableStateOf(TextFieldValue("")) }
    var selected by remember { mutableStateOf<DiagnosisOption?>(null) }
    var showExplain by remember { mutableStateOf(false) }
    var explainLoading by remember { mutableStateOf(false) }
    var explainText by remember { mutableStateOf<String?>(null) }
    var explainError by remember { mutableStateOf<String?>(null) }
    var explainJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var explainPrompt by remember { mutableStateOf("") }
    var explainQuestion by remember { mutableStateOf("") }
    val keyStore = remember { AiKeyStore(context) }

    LaunchedEffect(today) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                // Read persisted settings first so the daily case is stable across restarts.
                val current = store.settings.first()
                oslerDb.importLegacyHistories(current.qotdHistoryJson, current.doctordleHistoryJson)
                val dbHistory = oslerDb.doctordleDailyDays().mapValues { (day, rec) ->
                    DoctordleDaily.DayRecord(day, rec.solved, 0, rec.caseId, true)
                }
                val opts = repo.allDiagnoses()
                val c = repo.caseCount()
                val dayCase = DoctordleDaily.caseForDay(repo, current, today, dbHistory)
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
                    val alreadyDoneToday = oslerDb.doctordleToday(today) != null
                    store.update { fresh ->
                        var next = fresh
                        if (fresh.doctordleDateEpochDay != today || fresh.doctordleCaseId != loaded.dayCase!!.caseId) {
                            next = next.copy(
                                doctordleDateEpochDay = today,
                                doctordleCaseId = loaded.dayCase.caseId,
                                doctordleGuessesJson = if (alreadyDoneToday) fresh.doctordleGuessesJson else "[]",
                                doctordleSolved = if (alreadyDoneToday) fresh.doctordleSolved else false,
                            )
                        }
                        if (loaded.practiceCase != null && fresh.doctordlePracticeCaseId != loaded.practiceCase.caseId) {
                            next = next.copy(
                                doctordlePracticeCaseId = loaded.practiceCase.caseId,
                                doctordlePracticeGuessesJson = "[]",
                                doctordlePracticeSolved = false,
                                doctordlePracticeAnswered = false,
                            )
                        }
                        next
                    }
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
    val dbToday = rememberDbState(settings.doctordleLastAnsweredEpochDay, settings.doctordleDateEpochDay) {
        oslerDb.doctordleToday(today)
    }
    val dbStreak = rememberDbState(dbToday) { oslerDb.doctordleStreak(today) }
    val answeredDaily = sameDay && (dbToday != null || DoctordleDaily.isAnsweredToday(settings, today))
    val answeredPractice = settings.doctordlePracticeAnswered && settings.doctordlePracticeCaseId.isNotBlank() && pc?.caseId == settings.doctordlePracticeCaseId
    val answered = if (isDaily) answeredDaily else answeredPractice
    val solved = if (isDaily) (dbToday?.solved ?: (answeredDaily && settings.doctordleSolved)) else (answeredPractice && settings.doctordlePracticeSolved)
    val exhausted = guesses.size >= maxGuesses
    val streak = dbStreak ?: DoctordleDaily.effectiveStreak(settings, today)
    val seenPractice = remember(settings.doctordlePracticeSeenJson) { DoctordleDaily.parseSeenIds(settings.doctordlePracticeSeenJson) }
    val practiceExhausted = remember(seenPractice, caseCount) { caseCount > 0 && seenPractice.size >= caseCount }
    val allClues = remember(case) {
        if (case == null) emptyList() else case.clues.ifEmpty { listOf(case.clue) }
    }
    // Question first, then one new verbatim clue per wrong guess; full set only after answering.
    val revealedCount = if (answered) allClues.size else (guesses.size + 1).coerceIn(1, allClues.size.coerceAtLeast(1))
    val visibleClues = allClues.take(revealedCount)

    val suggestions = remember(query.text, guesses, answered) {
        if (answered) emptyList()
        else {
            val guessedIds = guesses.map { it.id }.toSet()
            repo.suggestionsFts(query.text, limit = 8).filter { it.diagnosisId !in guessedIds }
        }
    }

    fun startExplain() {
        val c = case ?: return
        if (!answered) return
        val prompt = buildDoctordleExplainPrompt(c, guesses, solved)
        val caseContext = buildString {
            append("Doctordle case\n")
            append("Diagnosis: ").append(c.diagnosis).append('\n')
            append("Outcome: ").append(if (solved) "Solved by the user." else "Answer revealed / not solved.").append('\n')
            val clueText = c.clues.ifEmpty { listOf(c.clue) }.filter { it.isNotBlank() }
            if (clueText.isNotEmpty()) {
                append("Clues:\n")
                clueText.forEachIndexed { i, clue -> append(i + 1).append(". ").append(clue.take(220)).append('\n') }
            }
            if (c.description.isNotBlank()) append("Case note: ").append(c.description.take(500))
        }.trim()
        explainPrompt = caseContext
        explainQuestion = buildString {
            append("Explain why ${c.diagnosis} is the diagnosis for this Doctordle case. ")
            append("Give key discriminators and common mimics to rule out.")
        }
        explainText = null
        explainError = null
        showExplain = true
        if (!settings.aiConsent) {
            explainError = "AI consent is off. Enable AI in Settings to use explanations."
            return
        }
        if (!keyStore.hasKey()) {
            explainError = "No Gemini API key found. Add a key in Settings › AI."
            return
        }
        explainLoading = true
        explainJob?.cancel()
        val job = scope.launch {
            try {
                val (allKeys, hasSaved) = withContext(Dispatchers.IO) {
                    keyStore.loadKeys() to keyStore.hasKey()
                }
                val promptText = AiPrompts.activeText(settings)
                var model = if (AiClient.isValidModel(settings.aiModel)) settings.aiModel else AiClient.DEFAULT_MODEL
                if (settings.aiModel.isBlank() || settings.aiModel == AiClient.DEFAULT_MODEL || !AiClient.isValidModel(settings.aiModel)) {
                    val firstKey = allKeys.firstOrNull { (id, _) -> !keyStore.isExhausted(id) }?.second ?: allKeys.firstOrNull()?.second
                    if (firstKey != null) {
                        val fetched = withContext(Dispatchers.IO) { AiClient.fetchModels(firstKey) }
                        if (fetched is AiClient.Result.Ok) {
                            val pick = AiClient.pickEconomicalModel(fetched.value)
                            if (!pick.isNullOrBlank()) model = pick
                        }
                    }
                }
                val result = withContext(Dispatchers.IO) {
                    AiClient.generateWithFallback(
                        keys = allKeys,
                        hasSavedKeys = hasSaved,
                        model = model,
                        context = caseContext,
                        history = emptyList(),
                        question = prompt,
                        persona = promptText,
                        isExhausted = { keyStore.isExhausted(it) },
                        markExhausted = { id, until -> keyStore.markExhausted(id, until) },
                        clearExhausted = { keyStore.clearExhausted(it) },
                    )
                }
                explainText = (result as? AiClient.Result.Ok)?.value
                explainError = (result as? AiClient.Result.Err)?.message
            } catch (_: kotlinx.coroutines.CancellationException) {
                if (explainJob === coroutineContext[kotlinx.coroutines.Job]) explainError = "Request stopped."
            } finally {
                if (explainJob === coroutineContext[kotlinx.coroutines.Job]) explainLoading = false
            }
        }
        explainJob = job
    }

    fun commitDailyAnswer(solvedAnswer: Boolean) {
        val c = dailyCase ?: return
        scope.launch {
            val latest = store.settings.first()
            withContext(Dispatchers.IO) {
                oslerDb.importLegacyDoctordleHistory(latest.doctordleHistoryJson)
                oslerDb.recordDoctordleRun(today, c.caseId, "daily", solvedAnswer, dailyGuesses.size)
                com.osler.app.data.Achievements.evaluateDoctordleRun(oslerDb, solved = solvedAnswer, guesses = dailyGuesses.size)
                com.osler.app.data.Achievements.evaluate(
                    oslerDb,
                    qotdStreak = oslerDb.qotdStreak(today),
                    totalCorrectAnswers = oslerDb.qotdHistoryDays().count { it.value },
                )
            }
            store.update { fresh ->
                fresh.copy(
                    doctordleSolved = solvedAnswer,
                    doctordleLastAnsweredEpochDay = today,
                )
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
                    store.update { it.copy(doctordlePracticeCaseId = "", doctordlePracticeGuessesJson = "[]", doctordlePracticeSolved = false, doctordlePracticeAnswered = false, doctordlePracticeSeenJson = "[]") }
                }
                return@launch
            }
            practiceCase = picked
            store.update { fresh ->
                fresh.copy(
                    doctordlePracticeCaseId = picked.caseId,
                    doctordlePracticeGuessesJson = "[]",
                    doctordlePracticeSolved = false,
                    doctordlePracticeAnswered = false,
                    doctordlePracticeSeenJson = if (resetPool) "[]" else fresh.doctordlePracticeSeenJson,
                )
            }
            query = TextFieldValue("")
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
        query = TextFieldValue("")
        selected = null
        if (isDaily) {
            scope.launch {
                val latest = store.settings.first()
                val base = latest.copy(
                    doctordleDateEpochDay = today,
                    doctordleCaseId = c.caseId,
                    doctordleGuessesJson = DoctordleDaily.serializeGuesses(nextGuesses),
                )
                if (correct) {
                    withContext(Dispatchers.IO) {
                        oslerDb.importLegacyDoctordleHistory(latest.doctordleHistoryJson)
                        oslerDb.recordDoctordleRun(today, c.caseId, "daily", true, nextGuesses.size)
                        com.osler.app.data.Achievements.evaluateDoctordleRun(oslerDb, solved = true, guesses = nextGuesses.size)
                        com.osler.app.data.Achievements.evaluate(
                            oslerDb,
                            qotdStreak = oslerDb.qotdStreak(today),
                            totalCorrectAnswers = oslerDb.qotdHistoryDays().count { it.value },
                        )
                    }
                    store.update { fresh ->
                        fresh.copy(
                            doctordleDateEpochDay = today,
                            doctordleCaseId = c.caseId,
                            doctordleGuessesJson = DoctordleDaily.serializeGuesses(nextGuesses),
                            doctordleSolved = true,
                            doctordleLastAnsweredEpochDay = today,
                        )
                    }
                } else {
                    store.update { fresh ->
                        fresh.copy(
                            doctordleDateEpochDay = today,
                            doctordleCaseId = c.caseId,
                            doctordleGuessesJson = DoctordleDaily.serializeGuesses(nextGuesses),
                        )
                    }
                }
            }
        } else {
            scope.launch {
                store.update { fresh ->
                    val seenJson = if (correct) {
                        val nextSeen = DoctordleDaily.parseSeenIds(fresh.doctordlePracticeSeenJson).toMutableSet().apply { if (c.caseId.isNotBlank()) add(c.caseId) }
                        DoctordleDaily.serializeSeenIds(nextSeen)
                    } else fresh.doctordlePracticeSeenJson
                    fresh.copy(
                        doctordlePracticeCaseId = c.caseId,
                        doctordlePracticeGuessesJson = DoctordleDaily.serializeGuesses(nextGuesses),
                        doctordlePracticeSolved = correct,
                        doctordlePracticeAnswered = correct, // wrong+exhausted: wait for explicit Reveal
                        doctordlePracticeSeenJson = seenJson,
                    )
                }
                if (correct) {
                    withContext(Dispatchers.IO) {
                        oslerDb.recordDoctordleRun(today, c.caseId, "practice", true, nextGuesses.size)
                        com.osler.app.data.Achievements.evaluateDoctordleRun(oslerDb, solved = true, guesses = nextGuesses.size)
                        com.osler.app.data.Achievements.evaluate(
                            oslerDb,
                            qotdStreak = oslerDb.qotdStreak(today),
                            totalCorrectAnswers = oslerDb.qotdHistoryDays().count { it.value },
                        )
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
                store.update { fresh ->
                    val nextSeen = DoctordleDaily.parseSeenIds(fresh.doctordlePracticeSeenJson).toMutableSet().apply { if (c.caseId.isNotBlank()) add(c.caseId) }
                    fresh.copy(
                        doctordlePracticeCaseId = c.caseId,
                        doctordlePracticeAnswered = true,
                        doctordlePracticeSolved = false,
                        doctordlePracticeSeenJson = DoctordleDaily.serializeSeenIds(nextSeen),
                    )
                }
                withContext(Dispatchers.IO) { oslerDb.recordDoctordleRun(today, c.caseId, "practice", false, practiceGuesses.size) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Doctordle", onBack) {
            Surface(color = cs.surfaceContainerHighest, shape = CircleShape) {
                Text("🔥 $streak", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loading) {
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 32.dp), Arrangement.Center) {
                        CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
                    }
                }
            } else if (loadError != null || (case == null && isDaily)) {
                item {
                    HairlineCard {
                        Text("Couldn't start Doctordle", style = MaterialTheme.typography.titleSmall, color = rose)
                        Text(loadError ?: "No case available today.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
            } else if (case == null && !isDaily) {
                item {
                    HairlineCard {
                        Text("Practice pool complete", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                        Text("You've seen every bundled case in practice. Reset the pool to go again (daily streak/history stays intact).", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
                item { PillButton(text = "Reset practice pool", onClick = { loadNextPractice(resetPool = true) }, modifier = Modifier.fillMaxWidth()) }
            } else {
                val case = case!!
                item {
                    HairlineCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(text = "Daily", onClick = { mode = DoctordleMode.Daily; query = TextFieldValue(""); selected = null }, filled = isDaily, modifier = Modifier.weight(1f))
                            PillButton(text = "Practice", onClick = { mode = DoctordleMode.Practice; query = TextFieldValue(""); selected = null }, filled = !isDaily, modifier = Modifier.weight(1f))
                        }
                        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.Rounded.Lightbulb, Tone.Amber, size = 40.dp, radius = 13.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(if (isDaily) "TODAY'S CASE" else "PRACTICE CASE", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                                Text("Clue $revealedCount of ${allClues.size}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                        // 6 pips
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (i in 0 until maxGuesses) {
                                val g = guesses.getOrNull(i)
                                val pipColor = when {
                                    g == null -> cs.surfaceContainerHighest
                                    g.correct -> cs.primary
                                    else -> rose
                                }
                                androidx.compose.foundation.layout.Box(Modifier.weight(1f).height(8.dp).background(pipColor, CircleShape))
                            }
                        }
                        visibleClues.forEachIndexed { index, clueText ->
                            Row(Modifier.padding(top = 10.dp)) {
                                Surface(color = cs.primary.copy(alpha = 0.14f), shape = CircleShape) {
                                    Text(if (index == 0) "Q" else "H$index", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = cs.primary)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(clueText, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, modifier = Modifier.weight(1f))
                            }
                        }
                        if (!answered && !exhausted && revealedCount < allClues.size) {
                            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = cs.surfaceContainerHighest, shape = CircleShape) {
                                    Text("H${revealedCount}", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text("Unlocks after your next wrong guess", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }

                if (guesses.isNotEmpty()) {
                    item { SectionLabel("Your guesses · ${guesses.size} of $maxGuesses") }
                    guesses.forEachIndexed { index, g ->
                        item(key = "guess-$index") {
                            HairlineCard(padding = 12.dp) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(if (g.correct) Icons.Rounded.CheckCircle else Icons.Rounded.Close, null, tint = if (g.correct) cs.primary else rose, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text("${index + 1}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                    Spacer(Modifier.width(10.dp))
                                    Text(g.name, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                if (answered) {
                    item {
                        HairlineCard {
                            Text(if (solved) "Correct!" else "Answer revealed", style = MaterialTheme.typography.titleMedium, color = if (solved) cs.primary else rose)
                            Text("Answer: ${case.diagnosis}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                            Text(if (isDaily) "You've done today's case. Come back tomorrow for a new one, or try Practice." else "Practice case finished. This case won't repeat until you've seen every case.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            PillButton(
                                text = "Explain with AI",
                                onClick = { startExplain() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (case.description.isNotBlank()) {
                        item {
                            HairlineCard {
                                Text("Case explanation", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                                OslerSelectableText(case.description, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp), color = cs.onSurface)
                            }
                        }
                    }
                    if (!isDaily) {
                        item {
                            if (practiceExhausted) {
                                HairlineCard {
                                    Text("Practice pool complete", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                                    Text("You've seen every bundled case. Reset the practice pool to start over (daily streak/history is not affected).", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                        item { PillButton(text = if (practiceExhausted) "Reset practice pool" else "Next practice case", onClick = { loadNextPractice(resetPool = practiceExhausted) }, modifier = Modifier.fillMaxWidth()) }
                    }
                } else if (exhausted) {
                    item {
                        HairlineCard {
                            Text("No guesses left", style = MaterialTheme.typography.titleMedium, color = rose)
                            Text("Reveal the answer to record this case.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    item { PillButton(text = "Reveal answer", onClick = { revealCurrent() }, modifier = Modifier.fillMaxWidth()) }
                }

                item {
                    PillButton(text = "Streak and monthly analysis", onClick = onReport, modifier = Modifier.fillMaxWidth(), filled = false)
                }
                item { Text("Daily mode gives one offline case per local day. Practice mode draws unseen cases at random (no repeats until the pool is exhausted). $caseCount bundled cases, ${diagnoses.size} diagnosis options.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
            }
        }

        if (!loading && case != null && !answered && !exhausted) {
            // Pinned input above keyboard (never hidden)
            Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (query.text.isNotBlank() && suggestions.isNotEmpty() && selected == null) {
                    HairlineCard(padding = 8.dp) {
                        suggestions.take(5).forEach { option ->
                            val name = option.name
                            val q = query.text.trim()
                            val matchLen = if (q.isNotEmpty() && name.startsWith(q, ignoreCase = true)) q.length else 0
                            androidx.compose.foundation.layout.Row(
                                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { selected = option; query = TextFieldValue(option.name, selection = TextRange(option.name.length)) }.padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (matchLen > 0) {
                                    Text(
                                        text = androidx.compose.ui.text.buildAnnotatedString {
                                            append(name.take(matchLen))
                                            addStyle(androidx.compose.ui.text.SpanStyle(color = cs.primary), 0, matchLen)
                                            append(name.drop(matchLen))
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Text(name, style = MaterialTheme.typography.bodyMedium, color = if (selected?.diagnosisId == option.diagnosisId) cs.primary else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                } else if (query.text.isNotBlank()) {
                    Text("No matching diagnosis. Try a different spelling.", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; selected = null },
                        singleLine = true,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        shape = CircleShape,
                        placeholder = { Text("Type a diagnosis…", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
                        trailingIcon = { if (query.text.isNotEmpty()) IconButton(onClick = { query = TextFieldValue(""); selected = null }, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.Close, "Clear guess", tint = cs.onSurfaceVariant) } },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submitGuess() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = cs.primary,
                            unfocusedBorderColor = cs.outlineVariant,
                            focusedContainerColor = cs.surfaceContainerLow,
                            unfocusedContainerColor = cs.surfaceContainerLow,
                        ),
                    )
                    androidx.compose.material3.FilledIconButton(
                        onClick = { submitGuess() },
                        enabled = selected != null || suggestions.isNotEmpty(),
                        modifier = Modifier.size(52.dp),
                        colors = androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Submit guess")
                    }
                }
            }
        }
    }

    if (showExplain) {
        ModalBottomSheet(
            onDismissRequest = {
                explainJob?.cancel()
                explainLoading = false
                showExplain = false
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = cs.surface,
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconChip(Icons.Rounded.Lightbulb, Tone.Amber, size = 40.dp, radius = 13.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("Why this diagnosis?", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            Text(case?.diagnosis.orEmpty(), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                when {
                    explainLoading -> item {
                        Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = cs.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("Explaining the case…", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                        PillButton(text = "Stop", onClick = { explainJob?.cancel(); explainLoading = false; explainError = "Request stopped." }, modifier = Modifier.fillMaxWidth(), filled = false)
                    }
                    explainError != null -> item {
                        HairlineCard {
                            Text(explainError!!, style = MaterialTheme.typography.bodyMedium, color = rose)
                            val needsSetup = !settings.aiConsent || !keyStore.hasKey()
                            if (needsSetup) {
                                Spacer(Modifier.height(8.dp))
                                PillButton(text = "Open AI settings", onClick = { showExplain = false; onOpenAiSettings() }, modifier = Modifier.fillMaxWidth())
                            } else {
                                Spacer(Modifier.height(8.dp))
                                PillButton(text = "Try again", onClick = { startExplain() }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    explainText != null -> item {
                        HairlineCard {
                            val preview = explainText!!.take(900)
                            SafeRichText(preview, modifier = Modifier.fillMaxWidth())
                            if (explainText!!.length > 900) {
                                Text("…", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (!explainLoading) {
                    item {
                        PillButton(
                            text = "Continue in AI chat",
                            onClick = {
                                explainJob?.cancel(); explainJob = null
                                showExplain = false
                                onOpenAiChat(explainQuestion, explainPrompt)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = explainQuestion.isNotBlank(),
                        )
                    }
                    item {
                        PillButton(text = "Close", onClick = { explainJob?.cancel(); explainJob = null; showExplain = false }, modifier = Modifier.fillMaxWidth(), filled = false)
                    }
                }
            }
        }
    }
}
