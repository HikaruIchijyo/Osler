package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.data.AppLog
import com.osler.app.ui.components.LocalToast
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.osler.app.ui.theme.StemStyle
import com.osler.app.ui.theme.stemStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.osler.app.data.PackQuestion
import com.osler.app.data.ProgressStore
import com.osler.app.data.StudyStore
import com.osler.app.data.SettingsStore
import com.osler.app.data.QuestionLinks
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.data.composeNote
import com.osler.app.data.noteEditorText
import com.osler.app.data.noteImages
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
    /** Highlighted option before it is submitted. */
    var selected by mutableStateOf<Int?>(null)
    /** Submitted option; null until the answer is locked in. */
    var chosen by mutableStateOf<Int?>(null)
    var answered by mutableStateOf(0)
    var correct by mutableStateOf(0)
    var finished by mutableStateOf(false)
    /** Timed sessions show a running clock and hold the explanation back. */
    var timed by mutableStateOf(false)
    var startedAt by mutableLongStateOf(0L)
    /** Explicit QOTD identity, set at launch; never inferred from the title or re-read UI state. */
    var qotd by mutableStateOf(false)
    var qotdDay by mutableLongStateOf(0L)
    var qotdQuestionId by mutableIntStateOf(0)
    var qotdPack by mutableStateOf("")

    /** Bumped on every start so a slow, older load can't replace a newer session. */
    private var token = 0

    val current: PackQuestion? get() = questions.getOrNull(index)

    fun beginLoading(folder: String, title: String, timed: Boolean = false): Int {
        token++
        this.timed = timed
        this.folder = folder
        this.title = title
        questions = emptyList()
        loading = true
        error = null
        index = 0
        selected = null
        chosen = null
        answered = 0
        correct = 0
        finished = false
        qotd = false
        qotdDay = 0L
        qotdQuestionId = 0
        qotdPack = ""
        return token
    }

    fun load(token: Int, title: String, questions: List<PackQuestion>) {
        if (token != this.token) return
        this.title = title
        this.questions = questions
        startedAt = System.currentTimeMillis()
        loading = false
        error = if (questions.isEmpty()) "This pack doesn't contain any questions the app can read." else null
    }

    fun fail(token: Int, message: String) {
        if (token != this.token) return
        questions = emptyList()
        loading = false
        error = message
    }

    /** Highlights an option; answers stay changeable until they are submitted. */
    fun select(option: Int) {
        if (chosen == null) selected = option
    }

    /** Locks in the highlighted answer and returns whether it was correct. */
    fun submit(): Boolean {
        if (chosen != null) return false
        val option = selected ?: return false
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
        selected = null
        chosen = null
        return true
    }
}

/** Question screen (secondary, no dock). Renders a real question from the installed pack. */
@Composable
fun QuestionScreen(session: QuizSession, onBack: () -> Unit, onFinish: () -> Unit, onOpenQuestion: (String, Int, String) -> Unit = { _, _, _ -> }, onAskAi: (Int) -> Unit = {}, onOpenAiChat: (String) -> Unit = {}, onOpenAiSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val progress = remember { ProgressStore(context) }
    val settingsStore = remember { SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val scope = rememberCoroutineScope()
    val study = remember { StudyStore(context) }
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val toast = LocalToast.current
    val question = session.current
    val studyKey = question?.let { "q:${it.id}" }.orEmpty()
    var bookmarked by remember(session.folder, studyKey) {
        mutableStateOf(studyKey.isNotBlank() && study.isBookmarked(session.folder, studyKey))
    }
    var note by remember(session.folder, studyKey) {
        mutableStateOf(if (studyKey.isBlank()) "" else study.note(session.folder, studyKey))
    }
    var plainNote by remember(session.folder, studyKey) {
        mutableStateOf(noteEditorText(if (studyKey.isBlank()) "" else study.note(session.folder, studyKey)))
    }
    var editingNote by remember(session.folder, studyKey) { mutableStateOf(false) }
    var confirmDeleteNote by remember(session.folder, studyKey) { mutableStateOf(false) }
    var marks by remember(session.folder, studyKey) { mutableStateOf(if (studyKey.isBlank()) emptySet() else study.highlights(session.folder, studyKey)) }
    var marking by remember(session.folder, studyKey) { mutableStateOf(false) }
    val setMarks: (Set<com.osler.app.data.HighlightMark>) -> Unit = { next ->
        if (studyKey.isNotBlank()) {
            study.setHighlights(session.folder, studyKey, next)
            marks = next
        }
    }
    val showHighlightChip = settings.showHighlightChip
    val latestNote by rememberUpdatedState(note)
    DisposableEffect(session.folder, studyKey) {
        onDispose { if (studyKey.isNotBlank()) study.setNote(session.folder, studyKey, latestNote) }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(session.timed, session.folder) {
        while (session.timed && !session.finished) { delay(1000); now = System.currentTimeMillis() }
    }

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
    val focus = LocalOsler.current.qbankStyle == 2
    var showExplanation by remember(session.index, revealed) { mutableStateOf(!focus) }
    var aiRequest by remember { mutableStateOf<AiExplainRequest?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            BackBar(session.title, onBack) {
                RoundIconButton(
                    icon = Icons.Rounded.Bookmark,
                    desc = if (bookmarked) "Remove bookmark" else "Bookmark question",
                    tint = if (bookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    onClick = {
                        if (studyKey.isNotBlank()) {
                            bookmarked = !bookmarked
                            study.setBookmarked(session.folder, studyKey, bookmarked)
                            toast.show(if (bookmarked) "Saved to bookmarks" else "Removed bookmark")
                            AppLog.i("QBank", "Bookmark toggled", "folder=${session.folder} key=$studyKey bookmarked=$bookmarked")
                        }
                    },
                )
            }
            val scroll = rememberScrollState()
            LaunchedEffect(editingNote, scroll.maxValue) { if (editingNote) scroll.animateScrollTo(scroll.maxValue) }
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll)
                    .imePadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 136.dp),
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
                    if (session.timed) {
                        val secs = ((now - session.startedAt) / 1000).coerceAtLeast(0)
                        Text("%d:%02d".format(secs / 60, secs % 60), style = MaterialTheme.typography.labelLarge, color = cs.primary)
                    } else if (!focus) Text("${session.correct} correct", style = MaterialTheme.typography.labelLarge, color = tones.green)
                }
                ProgressHairline(fraction, Modifier.padding(bottom = 4.dp), height = 5.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showHighlightChip) {
                        val hasMarks = marks.isNotEmpty()
                        ToolChip(
                            icon = if (hasMarks) Icons.Rounded.Remove else Icons.Rounded.Highlight,
                            label = if (hasMarks) "Remove highlight" else "Highlight",
                            on = hasMarks || marking,
                            onClick = {
                                if (hasMarks) {
                                    setMarks(emptySet())
                                    marking = false
                                } else {
                                    marking = !marking
                                }
                            },
                        )
                    }
                    if (!focus) ToolChip(Icons.Rounded.EditNote, "Note", editingNote) { editingNote = !editingNote }
                    if (settings.aiConsent && question.id > 0) {
                        ToolChip(Icons.Rounded.AutoAwesome, "Ask AI", false) {
                            aiRequest = AiExplainRequest(
                                contextKey = "qbank:${session.folder}:${question.id}",
                                contextType = "qbank_question",
                                title = "Explain this question",
                                prompt = "Explain this question and why the correct answer is right. Include why the other options are wrong and the key exam pearl.",
                                folder = session.folder,
                                moduleTitle = session.title,
                                qid = question.id,
                                contextJson = org.json.JSONObject().apply {
                                    put("folder", session.folder)
                                    put("qid", question.id)
                                    put("stem", question.stem.take(180))
                                }.toString(),
                            )
                        }
                    }
                }
                HighlightableStem(
                    question.stem, marks, marking,
                    style = if (focus) stemStyle().copy(fontSize = 18.sp, lineHeight = 28.sp) else stemStyle(),
                ) { setMarks(it) }
                question.options.forEachIndexed { i, text ->
                    val state = when {
                        !revealed -> if (i == session.selected) RailState.Selected else RailState.Default
                        i == question.correctIndex -> RailState.Correct
                        i == session.chosen -> RailState.Wrong
                        else -> RailState.Default
                    }
                    AnswerRail(
                        letter = ('A' + i).toString(),
                        text = text,
                        state = state,
                        enabled = !revealed,
                    ) { session.select(i) }
                }
                if (revealed && !session.timed && focus && !showExplanation) {
                    ToolChip(Icons.Rounded.Lightbulb, "Show explanation", false) { showExplanation = true }
                }
                if (revealed && !session.timed && showExplanation) {
                    HairlineCard(Modifier.padding(top = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lightbulb, null, Modifier.size(18.dp), tint = tones.amber)
                            Text("Explanation", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                        }
                        Text(
                            question.explanation.ifBlank { "No explanation was included for this question." },
                            Modifier.padding(top = 8.dp), style = readerBody(), color = cs.onSurface,
                        )
                    }
                }
                if (revealed) QuestionReferences(question, session.folder, onOpenQuestion)
                if (editingNote && !focus) {
                    HairlineCard(Modifier.padding(top = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EditNote, null, Modifier.size(18.dp), tint = cs.primary)
                            Text("Your note", Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                            if (studyKey.isNotBlank() && study.note(session.folder, studyKey).isNotBlank()) {
                                TextButton(onClick = { confirmDeleteNote = true }) { Text("Delete", color = tones.rose) }
                            }
                            TextButton(onClick = {
                                note = if (studyKey.isNotBlank()) study.note(session.folder, studyKey) else ""
                                plainNote = noteEditorText(note)
                                editingNote = false
                            }) { Text("Cancel") }
                            TextButton(onClick = {
                                if (studyKey.isNotBlank()) {
                                    val full = composeNote(plainNote, noteImages(note), trimText = false)
                                    note = full
                                    study.setNote(session.folder, studyKey, full)
                                    AppLog.i("QBank", "Note saved", "folder=${session.folder} question=${question.id}")
                                    toast.show(if (full.isBlank()) "Note cleared." else "Note saved.")
                                }
                                editingNote = false
                            }) { Text("Save") }
                        }
                        OutlinedTextField(
                            value = plainNote,
                            onValueChange = { plainNote = it },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            minLines = 3,
                            placeholder = { Text("Why you missed it, a pearl to remember…", style = MaterialTheme.typography.bodyMedium) },
                            shape = RoundedCornerShape(14.dp),
                        )
                        NoteImageControls(composeNote(plainNote, noteImages(note), trimText = false), { note = it }, Modifier.padding(top = 8.dp))
                        Text(
                            "Tap Save to keep this note on this device.",
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                        )
                    }
                } else if (!focus) {
                    HairlineCard(Modifier.padding(top = 4.dp), onClick = { editingNote = true }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EditNote, null, Modifier.size(18.dp), tint = cs.primary)
                            Text(
                                if (note.isBlank()) "Add a note" else "Your note",
                                Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.labelLarge, color = cs.onSurface,
                            )
                        }
                        if (note.isBlank()) {
                            Text(
                                "Keep a private note on this question.",
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurfaceVariant,
                            )
                        } else {
                            NoteDisplay(
                                note,
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = cs.onSurface,
                                maxLines = 8,
                            )
                        }
                    }
                }
            }
        }
        QuizActionBar(
            revealed = revealed,
            canSubmit = session.selected != null,
            last = last,
            isQotd = session.qotd,
            singleQuestion = session.questions.size <= 1 && !session.qotd,
            onCancel = onBack,
            onSubmit = {
                val alreadyAnswered = session.chosen != null
                val right = session.submit()
                if (!alreadyAnswered && session.chosen != null) {
                    progress.record(session.folder, question.id, right, session.chosen)
                    // QOTD bookkeeping uses the identity captured at launch. Re-read settings inside
                    // the coroutine so a slow tap can't write a stale snapshot over a newer answer.
                    if (session.qotd && question.id > 0 && session.qotdQuestionId == question.id) {
                        val today = session.qotdDay
                        scope.launch {
                            val latest = settingsStore.settings.first()
                            if (latest.qotdLastAnsweredEpochDay == today) {
                                com.osler.app.data.AppLog.d("QOTD", "Skipped duplicate QOTD answer record", "day=$today")
                                return@launch
                            }
                            val next = latest.copy(
                                qotdDateEpochDay = today,
                                qotdPack = session.qotdPack,
                                qotdQuestionId = session.qotdQuestionId,
                                qotdLastAnsweredEpochDay = today,
                                qotdLastCorrect = right,
                            )
                            settingsStore.update(next)
                            val streak = withContext(Dispatchers.IO) {
                                val db = com.osler.app.data.OslerDb(context)
                                db.importLegacyQotdHistory(latest.qotdHistoryJson)
                                db.recordQotd(today, session.qotdPack, session.qotdQuestionId, session.chosen ?: -1, right, completed = true)
                                val currentStreak = db.qotdStreak(today)
                                com.osler.app.data.Achievements.evaluate(db, qotdStreak = currentStreak, totalCorrectAnswers = db.qotdHistoryDays().count { it.value })
                                currentStreak
                            }
                            com.osler.app.data.AppLog.i("QOTD", "Recorded answer", "correct=$right streak=$streak day=$today")
                        }
                    }
                }
            },
            onNext = { if (!session.advance()) onFinish() },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
    aiRequest?.let { req ->
        AiExplainSheet(
            request = req,
            onDismiss = { aiRequest = null },
            onOpenChat = { chatId -> aiRequest = null; onOpenAiChat(chatId) },
            onOpenAiSettings = { aiRequest = null; onOpenAiSettings() },
        )
    }
    if (confirmDeleteNote) {
        AlertDialog(
            onDismissRequest = { confirmDeleteNote = false },
            title = { Text("Delete note?") },
            text = { Text("This removes the note from this device. The question stays.") },
            confirmButton = {
                TextButton({
                    study.setNote(session.folder, studyKey, "")
                    note = ""
                    plainNote = ""
                    editingNote = false
                    confirmDeleteNote = false
                    AppLog.i("QBank", "Note deleted", "folder=${session.folder} question=${question.id}")
                    toast.show("Note deleted.")
                }) { Text("Delete", color = tones.rose) }
            },
            dismissButton = { TextButton({ confirmDeleteNote = false }) { Text("Cancel") } },
        )
    }
}

/** Floating answer controls, MedOS style: cancel on the left, the one primary action on the right. */
@Composable
private fun QuizActionBar(
    revealed: Boolean,
    canSubmit: Boolean,
    last: Boolean,
    isQotd: Boolean = false,
    singleQuestion: Boolean = false,
    onCancel: () -> Unit,
    onSubmit: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = rememberHaptic()
    val toast = LocalToast.current
    if (LocalOsler.current.oslerUi) {
        Row(
            modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 14.dp, vertical = 12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            Surface(
                onCancel,
                Modifier.weight(1f).height(52.dp),
                shape = CircleShape,
                color = cs.surfaceContainerHigh.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Cancel", style = MaterialTheme.typography.titleMedium, color = cs.onSurface) }
            }
            Button(
                onClick = { haptic(Tick.Success); if (revealed) onNext() else onSubmit() },
                modifier = Modifier.weight(1.7f).height(52.dp),
                enabled = revealed || canSubmit,
                shape = CircleShape,
            ) {
                Text(
                    when {
                        !revealed -> "Submit answer"
                        isQotd -> "Analysis"
                        singleQuestion -> "Done"
                        last -> "See results"
                        else -> "Next question"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        return
    }
    Surface(
        modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
        shadowElevation = 10.dp,
    ) {
        Row(Modifier.padding(10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f).height(50.dp),
                shape = btnShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = cs.surfaceContainer.copy(alpha = 0.92f), contentColor = cs.onSurface),
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.85f)),
            ) { Text("Cancel") }
            Button(
                onClick = { haptic(Tick.Success); if (revealed) onNext() else onSubmit() },
                modifier = Modifier.weight(1.7f).height(50.dp),
                enabled = revealed || canSubmit,
                shape = btnShape(14.dp),
            ) {
                Text(
                    when {
                        !revealed -> "Submit answer"
                        isQotd -> "Analysis"
                        singleQuestion -> "Done"
                        last -> "See results"
                        else -> "Next question"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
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
    val nbme = (180 + (score * 1.2)).toInt().coerceIn(120, 300)
    val pass = nbme >= 196
    val showNbme = total >= 5 && !session.qotd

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
            if (showNbme) {
                Spacer(Modifier.height(16.dp))
                HairlineCard(Modifier.fillMaxWidth(), padding = 16.dp) {
                    Text("NBME-style estimate", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                        Text("$nbme", style = MaterialTheme.typography.headlineMedium, color = cs.onSurface, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(10.dp))
                        Text(if (pass) "Pass range estimate" else "Below pass estimate", style = MaterialTheme.typography.bodyMedium, color = if (pass) tones.green else tones.rose, modifier = Modifier.padding(bottom = 4.dp))
                    }
                    Text("Estimate only, based on this session percentage. Not an official NBME score.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(16.dp))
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

@Composable
private fun ToolChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = rememberHaptic()
    Surface(
        { haptic(Tick.Select); onClick() },
        shape = RoundedCornerShape(14.dp),
        color = if (on) cs.primaryContainer else cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (on) androidx.compose.ui.graphics.Color.Transparent else cs.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onPrimaryContainer else cs.onSurface)
        }
    }
}

/**
 * Question stem with exact-selection highlighting. Highlights read in the accent tint; while
 * Highlight is on, long-press and drag to select, tap a word to mark it, or tap a highlight to
 * remove it. Marks are saved on this device.
 */
@Composable
private fun HighlightableStem(
    text: String,
    marks: Set<com.osler.app.data.HighlightMark>,
    editing: Boolean,
    style: TextStyle = stemStyle(),
    onMarks: (Set<com.osler.app.data.HighlightMark>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val searchOpener = LocalSearchOpener.current
    var activeColorId by rememberSaveable { mutableStateOf(-1) }
    Surface(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = cs.surfaceContainerLow,
        border = BorderStroke(if (editing) 1.5.dp else 1.dp, if (editing) cs.primary else cs.outlineVariant),
    ) {
        Column(Modifier.padding(20.dp)) {
            if (editing) {
                HighlightableText(
                    text, marks, true, style = style,
                    activeColorId = activeColorId,
                    onActiveColorChange = { activeColorId = it },
                    onMarks = onMarks,
                )
            } else {
                OslerSelectableText(
                    text = text,
                    style = style,
                    marks = marks,
                    onSearch = { q -> searchOpener?.invoke(q) },
                    onHighlight = { start, end ->
                        onMarks(com.osler.app.data.toggleHighlight(marks, text, start, end, activeColorId))
                    },
                )
            }
        }
    }
}


/** Answer-review links: explicit refs plus a local heuristic, capped at three. */
@Composable
private fun QuestionReferences(
    question: PackQuestion,
    folder: String,
    onOpenQuestion: (String, Int, String) -> Unit,
) {
    val context = LocalContext.current
    var links by remember(question.id, folder) { mutableStateOf(emptyList<QuestionLinks.Related>()) }
    LaunchedEffect(question.id, folder) {
        links = withContext(Dispatchers.IO) {
            if (folder.isBlank()) return@withContext emptyList()
            val p = PackStore(context).find(folder) ?: return@withContext emptyList()
            val repo = PackRepository(context)
            val explicit = repo.questionRefs(p)
            val explicitIds = (explicit[question.id] ?: emptyList()).filter { it > 0 && it != question.id }.distinct()
            val explicitPool = if (explicitIds.isEmpty()) emptyList() else repo.questions(p, questionIds = explicitIds)
            if (explicitIds.isNotEmpty() && explicitPool.size >= explicitIds.size.coerceAtMost(3)) {
                // Fast path: resolve explicit refs only (no full-bank scan).
                val byId = explicitPool.associateBy { it.id }
                val resolved = explicitIds.mapNotNull { id -> byId[id]?.let { q -> QuestionLinks.Related(q.id, q.title.ifBlank { q.stem }.ifBlank { "Question ${q.id}" }, "linked") } }
                if (resolved.size >= minOf(3, explicitIds.size)) return@withContext resolved.take(3)
            }
            // Bounded fallback: sample same subject/system instead of loading the whole bank.
            val candidateIds = LinkedHashSet<Int>()
            candidateIds += explicitIds
            if (question.subjectId > 0) candidateIds += repo.pickQuestionIds(p, subjectIds = listOf(question.subjectId), count = 24)
            if (question.systemId > 0) candidateIds += repo.pickQuestionIds(p, systemIds = listOf(question.systemId), count = 24)
            if (candidateIds.isEmpty()) candidateIds += repo.pickQuestionIds(p, count = 24)
            candidateIds.remove(question.id)
            val pool = if (candidateIds.isEmpty()) explicitPool else repo.questions(p, questionIds = candidateIds.take(48).toList())
            QuestionLinks.related(question, pool, explicit)
        }
    }
    if (links.isEmpty()) return
    HairlineCard(Modifier.padding(top = 4.dp)) {
        Text("Related", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        links.forEach { l ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).tap(onClick = { onOpenQuestion(folder, l.id, l.label) }).padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(l.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
