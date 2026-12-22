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
import com.osler.app.data.DiagnosisOption
import com.osler.app.data.DoctordleCase
import com.osler.app.data.DoctordleRepository
import com.osler.app.ui.components.HairlineCard
import com.osler.app.ui.components.IconChip
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.components.PillButton
import com.osler.app.ui.components.SectionLabel
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class GuessResult(
    val option: DiagnosisOption,
    val correct: Boolean,
)

/** Offline Doctordle: guess the diagnosis from a bundled clinical clue. */
@Composable
fun DoctordleScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { DoctordleRepository(context) }
    val cs = MaterialTheme.colorScheme
    val rose = LocalOsler.current.tones.rose

    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var diagnoses by remember { mutableStateOf<List<DiagnosisOption>>(emptyList()) }
    var caseCount by remember { mutableIntStateOf(0) }
    var currentCase by remember { mutableStateOf<DoctordleCase?>(null) }
    var seenCaseIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<DiagnosisOption?>(null) }
    var guesses by remember { mutableStateOf<List<GuessResult>>(emptyList()) }
    var revealed by remember { mutableStateOf(false) }
    var won by remember { mutableStateOf(false) }

    val maxGuesses = 6
    val noCases = "No cases are bundled yet. Add cases to tools/doctordle/cases.jsonl and rebuild the asset."

    fun resetRound(next: DoctordleCase?) {
        currentCase = next
        query = ""
        selected = null
        guesses = emptyList()
        revealed = false
        won = false
    }

    fun pickNewCase(excludeCurrent: Boolean) {
        scope.launch {
            val exclude = if (excludeCurrent) seenCaseIds + listOfNotNull(currentCase?.caseId) else seenCaseIds
            val next = withContext(Dispatchers.IO) {
                runCatching { repo.randomCase(exclude) }.getOrNull()
            }
            if (next == null) {
                loadError = noCases
            } else {
                loadError = null
                resetRound(next)
            }
        }
    }

    LaunchedEffect(Unit) {
        loading = true
        loadError = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val opts = repo.allDiagnoses()
                val c = repo.caseCount()
                val first = repo.randomCase(emptySet())
                Triple(opts, c, first)
            }
        }
        result.onSuccess { (opts, c, first) ->
            diagnoses = opts
            caseCount = c
            if (first == null) {
                loadError = noCases
            } else {
                resetRound(first)
            }
            loading = false
        }.onFailure { e ->
            loadError = e.message ?: "Couldn't load Doctordle data."
            loading = false
        }
    }

    val suggestions = remember(query, diagnoses, guesses, revealed) {
        if (revealed) emptyList()
        else {
            val guessedIds = guesses.map { it.option.diagnosisId }.toSet()
            DoctordleRepository.suggestions(query, diagnoses, limit = 8)
                .filter { it.diagnosisId !in guessedIds }
        }
    }

    fun submitGuess() {
        val c = currentCase ?: return
        val pick = selected ?: suggestions.firstOrNull() ?: return
        if (revealed) return
        if (guesses.any { it.option.diagnosisId == pick.diagnosisId }) return
        val correct = DoctordleRepository.isCorrectGuess(pick, c)
        val nextGuesses = guesses + GuessResult(pick, correct)
        guesses = nextGuesses
        query = ""
        selected = null
        if (correct) {
            won = true
            revealed = true
            seenCaseIds = seenCaseIds + c.caseId
        } else if (nextGuesses.size >= maxGuesses) {
            won = false
            revealed = true
            seenCaseIds = seenCaseIds + c.caseId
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
            if (loadError != null) {
                item {
                    HairlineCard {
                        Text("Couldn't start Doctordle", style = MaterialTheme.typography.titleSmall, color = rose)
                        Text(loadError ?: "", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
                return@LazyColumn
            }

            val case = currentCase
            if (case != null) {
                item {
                    HairlineCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconChip(Icons.Rounded.Lightbulb, com.osler.app.data.Tone.Teal, size = 40.dp, radius = 13.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("CLUE", style = MaterialTheme.typography.labelSmall, color = cs.primary)
                                Text("${guesses.size} of $maxGuesses guesses", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                        Text(case.clue, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                        if (case.tags.isNotEmpty()) {
                            Text(case.tags.joinToString(" · "), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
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
                                Text(g.option.name, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (!revealed) {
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
                                    Text(option.name, style = MaterialTheme.typography.bodyMedium, color = if (selected?.diagnosisId == option.diagnosisId) cs.primary else cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        item {
                            Text(
                                "Tap a suggestion to fill it, then submit your guess. ${diagnoses.size} diagnoses available offline.",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                    } else {
                        item {
                            Text("No matching diagnosis. Try a different spelling.", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
            } else {
                item {
                    HairlineCard {
                        Text(if (won) "Correct!" else "Out of guesses", style = MaterialTheme.typography.titleMedium, color = if (won) cs.primary else rose)
                        Text("Answer: ${case?.diagnosis.orEmpty()}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                        Text(
                            "Solved ${seenCaseIds.size} of $caseCount case${if (caseCount == 1) "" else "s"} in this session.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(
                        text = if (revealed) "Next case" else "Skip case",
                        onClick = { pickNewCase(excludeCurrent = true) },
                        modifier = Modifier.weight(1f),
                        filled = false,
                    )
                    if (!revealed && currentCase != null) {
                        PillButton(
                            text = "Reveal",
                            onClick = {
                                val c = currentCase
                                if (c != null) {
                                    revealed = true
                                    won = false
                                    seenCaseIds = seenCaseIds + c.caseId
                                }
                            },
                            modifier = Modifier.weight(1f),
                            tonal = true,
                        )
                    }
                }
            }

            item {
                Text(
                    "Offline Doctordle-style drill. $caseCount bundled case${if (caseCount == 1) "" else "s"}, ${diagnoses.size} diagnosis options. Cases are not repeated in this session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}
