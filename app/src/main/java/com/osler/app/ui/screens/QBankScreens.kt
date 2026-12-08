package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.PackQuestion
import com.osler.app.data.ProgressStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler

/** In-memory state for one question session; held by the navigation graph. */
class QuizSession {
    var folder by mutableStateOf("")
    var title by mutableStateOf("")
    var questions by mutableStateOf<List<PackQuestion>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var index by mutableStateOf(0)
    var chosen by mutableStateOf<Int?>(null)
    var answered by mutableStateOf(0)
    var correct by mutableStateOf(0)
    var finished by mutableStateOf(false)

    /** Bumped on every start so a slow, older load can't replace a newer session. */
    private var token = 0

    val current: PackQuestion? get() = questions.getOrNull(index)

    fun beginLoading(folder: String, title: String): Int {
        token++
        this.folder = folder
        this.title = title
        questions = emptyList()
        loading = true
        error = null
        index = 0
        chosen = null
        answered = 0
        correct = 0
        finished = false
        return token
    }

    fun load(token: Int, title: String, questions: List<PackQuestion>) {
        if (token != this.token) return
        this.title = title
        this.questions = questions
        loading = false
        error = if (questions.isEmpty()) "This pack doesn't contain any questions the app can read." else null
    }

    fun fail(token: Int, message: String) {
        if (token != this.token) return
        questions = emptyList()
        loading = false
        error = message
    }

    /** Locks in an answer and returns whether it was correct. */
    fun choose(option: Int): Boolean {
        if (chosen != null) return false
        val q = current ?: return false
        chosen = option
        answered++
        val right = option == q.correctIndex
        if (right) correct++
        return right
    }

    /** Moves on; returns false when the last question was already showing. */
    fun advance(): Boolean {
        if (index + 1 >= questions.size) {
            finished = true
            return false
        }
        index++
        chosen = null
        return true
    }
}

/** Question screen (secondary, no dock). Renders a real question from the installed pack. */
@Composable
fun QuestionScreen(session: QuizSession, onBack: () -> Unit, onFinish: () -> Unit) {
    val context = LocalContext.current
    val progress = remember { ProgressStore(context) }
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val question = session.current

    if (session.loading || question == null) {
        Column(Modifier.fillMaxSize()) {
            BackBar(session.title.ifBlank { "Question" }, onBack)
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (session.loading) {
                    CircularProgressIndicator(Modifier.size(40.dp), strokeWidth = 3.dp, color = MaterialTheme.colorScheme.primary)
                    Text("Loading questions…", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Text("Reading the pack on your device.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
                } else {
                    IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 56.dp, radius = 20.dp)
                    Text("No questions loaded", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                    Text(
                        session.error ?: "Import a question pack to start a session.",
                        Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(20.dp))
                    PillButton("Go back", onBack)
                }
            }
        }
        return
    }

    val revealed = session.chosen != null
    val last = session.index + 1 >= session.questions.size
    val fraction = (session.index + if (revealed) 1 else 0).toFloat() / session.questions.size

    Column(Modifier.fillMaxSize()) {
        BackBar(session.title, onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(50), color = cs.surfaceContainerHigh, border = BorderStroke(1.dp, cs.outlineVariant)) {
                    Text(
                        "Question ${session.index + 1} of ${session.questions.size}",
                        Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium, color = cs.onSurface,
                    )
                }
                Text("${session.correct} correct", style = MaterialTheme.typography.labelLarge, color = tones.green)
            }
            ProgressHairline(fraction, Modifier.padding(bottom = 4.dp), height = 5.dp)
            StemSlab(question.stem)
            question.options.forEachIndexed { i, text ->
                val state = when {
                    !revealed -> RailState.Default
                    i == question.correctIndex -> RailState.Correct
                    i == session.chosen -> RailState.Wrong
                    else -> RailState.Default
                }
                AnswerRail(
                    letter = ('A' + i).toString(),
                    text = text,
                    state = state,
                    enabled = !revealed,
                ) {
                    val right = session.choose(i)
                    progress.record(session.folder, question.id, right)
                }
            }
            if (revealed) {
                HairlineCard(Modifier.padding(top = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lightbulb, null, Modifier.size(18.dp), tint = tones.amber)
                        Text("Explanation", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                    }
                    Text(
                        question.explanation.ifBlank { "No explanation was included for this question." },
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface,
                    )
                }
                PillButton(
                    if (last) "See results" else "Next question",
                    {
                        if (!session.advance()) onFinish()
                    },
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Results (secondary, no dock) for the session that just finished. */
@Composable
fun ResultsScreen(session: QuizSession, onBack: () -> Unit, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val total = session.questions.size
    val answered = session.answered
    val correct = session.correct
    val score = if (answered > 0) correct * 100 / answered else 0

    Column(Modifier.fillMaxSize()) {
        BackBar("Session complete", onDone)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 52.dp, radius = 18.dp)
            Text("$score%", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.displaySmall, color = cs.onSurface)
            Text("$correct of $answered correct", style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
            if (answered < total) {
                Text("$total questions in this session", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Spacer(Modifier.height(28.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HairlineCard(Modifier.weight(1f), padding = 12.dp) {
                    Text("$correct", style = MaterialTheme.typography.titleLarge, color = tones.green)
                    Text("Correct", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                }
                HairlineCard(Modifier.weight(1f), padding = 12.dp) {
                    Text("${answered - correct}", style = MaterialTheme.typography.titleLarge, color = tones.rose)
                    Text("Incorrect", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(24.dp))
            PillButton("Back to bank", onBack, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            PillButton("Done", onDone, Modifier.fillMaxWidth(), filled = false)
        }
    }
}
