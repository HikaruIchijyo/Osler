package com.osler.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.Flashcard
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackQuestion
import com.osler.app.data.PackRepository
import com.osler.app.data.PackStore
import com.osler.app.data.ProgressStore
import com.osler.app.data.StudyStore
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Flashcard deck for one pack: tap to flip, swipe-free buttons, bookmark per card. */
@Composable
fun FlashcardScreen(
    folder: String,
    onBack: () -> Unit,
    onAskAi: (folder: String, title: String) -> Unit = { _, _ -> },
    onOpenAiChat: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val study = remember { StudyStore(context) }
    var cards by remember(folder) { mutableStateOf<List<Flashcard>?>(null) }
    var title by remember(folder) { mutableStateOf("Flashcards") }
    var index by remember(folder) { mutableIntStateOf(0) }
    var flipped by remember(folder) { mutableStateOf(false) }
    var bookmarked by remember(folder) { mutableStateOf(false) }
    var aiRequest by remember(folder) { mutableStateOf<AiExplainRequest?>(null) }

    LaunchedEffect(folder) {
        val loaded = withContext(Dispatchers.IO) {
            val pack = PackCatalog.row(context, folder)?.pack ?: return@withContext null
            pack.title to PackRepository(context).flashcards(pack)
        }
        cards = loaded?.second.orEmpty()
        title = loaded?.first ?: "Flashcards"
    }

    Column(Modifier.fillMaxSize()) {
        val toast = LocalToast.current
        BackBar(title, onBack) {
            if (cards.orEmpty().isNotEmpty()) {
                val card = cards!![index.coerceIn(0, cards!!.lastIndex)]
                RoundIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    desc = "Ask AI about this deck",
                    tint = cs.primary,
                    onClick = {
                        val safeTitle = title.ifBlank { "Flashcards" }
                        val keySuffix = safeTitle.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(48).ifBlank { "deck" }
                        aiRequest = AiExplainRequest(
                            contextKey = "flashcards:$folder:$keySuffix",
                            contextType = "flashcards",
                            title = safeTitle,
                            prompt = "Help me review this flashcard deck: $safeTitle. Quiz me on the key concepts, explain important distinctions, and give high-yield clinical pearls.",
                            folder = folder,
                            moduleTitle = safeTitle,
                            contextJson = org.json.JSONObject().apply {
                                put("folder", folder)
                                put("title", safeTitle)
                            }.toString(),
                        )
                    },
                )
                RoundIconButton(
                    icon = Icons.Rounded.Bookmark,
                    desc = if (bookmarked) "Remove bookmark" else "Bookmark card",
                    tint = if (bookmarked) cs.primary else cs.onSurfaceVariant,
                    onClick = {
                        bookmarked = !bookmarked
                        study.setBookmarked(folder, "card:${card.id}", bookmarked)
                        toast.show(if (bookmarked) "Saved to bookmarks" else "Removed bookmark")
                    },
                )
            }
        }
        val list = cards
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        if (list.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                IconChip(Icons.Rounded.School, Tone.Violet, size = 56.dp, radius = 20.dp)
                Text("No cards in this pack", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    "This pack doesn't contain any flashcards the app can read.",
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            return@Column
        }

        val safeIndex = index.coerceIn(0, list.lastIndex)
        val card = list[safeIndex]
        // Keep the bookmark in sync when the card changes.
        LaunchedEffect(folder, card.id) {
            bookmarked = study.isBookmarked(folder, "card:${card.id}")
            flipped = false
        }
        val reduce = com.osler.app.ui.theme.LocalReducedMotion.current

        Column(
            Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    "Card ${safeIndex + 1} of ${list.size}",
                    style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
                )
                RoundIconButton(Icons.Rounded.Shuffle, "Shuffle deck", onClick = {
                    cards = list.shuffled()
                    index = 0
                    flipped = false
                }, outlined = false)
            }
            ProgressHairline((safeIndex + 1).toFloat() / list.size, height = 5.dp, color = tones.violet)

            Surface(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(card.id, flipped) { detectTapGestures { flipped = !flipped } },
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant),
            ) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    AnimatedContent(
                        targetState = flipped,
                        transitionSpec = {
                            val f = tween<Float>(if (reduce) 0 else 180)
                            fadeIn(f) togetherWith fadeOut(f)
                        },
                        label = "cardFace",
                    ) { back ->
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                if (back) "ANSWER" else "QUESTION",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (back) tones.green else tones.violet,
                            )
                            Text(
                                (if (back) card.back else card.front).ifBlank { "No text on this card." },
                                Modifier.padding(top = 12.dp),
                                style = MaterialTheme.typography.headlineSmall,
                                color = cs.onSurface,
                            )
                            if (card.title.isNotBlank()) {
                                Text(
                                    card.title,
                                    Modifier.padding(top = 16.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Text(
                if (flipped) "Tap the card to see the question again." else "Tap the card to reveal the answer.",
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { if (safeIndex > 0) { index = safeIndex - 1; flipped = false } },
                    enabled = safeIndex > 0,
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = btnShape(14.dp),
                ) {
                    Icon(Icons.Rounded.ChevronLeft, null, Modifier.size(20.dp))
                    Text("Previous", Modifier.padding(start = 4.dp))
                }
                Button(
                    onClick = { if (safeIndex < list.lastIndex) { index = safeIndex + 1; flipped = false } },
                    enabled = safeIndex < list.lastIndex,
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = btnShape(14.dp),
                ) {
                    Text("Next")
                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp).padding(start = 4.dp))
                }
            }
        }
    }
    aiRequest?.let { req ->
        AiExplainSheet(
            request = req,
            onDismiss = { aiRequest = null },
            onOpenChat = { chatId -> aiRequest = null; onOpenAiChat(chatId) },
            onOpenAiSettings = { aiRequest = null; onOpenAiSettings() },
        )
    }
}


private data class DueCard(val folder: String, val packTitle: String, val question: PackQuestion)

/**
 * Spaced-repetition review of questions the learner got wrong. Due cards come from
 * [ProgressStore] (a wrong answer is due immediately; a right answer doubles the gap) and the
 * question text is read from the real pack — nothing is fabricated. "Again" and "Got it" use the
 * same record() call as the Q-Bank, so the two screens never disagree.
 */
@Composable
fun DueFlashcardsScreen(onBack: () -> Unit, onOpenQuestion: (String, Int) -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val progress = remember { ProgressStore(context) }
    val store = remember { PackStore(context) }
    val repo = remember { PackRepository(context) }
    val revision = progress.revision

    var cards by remember { mutableStateOf<List<DueCard>?>(null) }
    var revealed by remember { mutableStateOf(false) }

    LaunchedEffect(revision) {
        val loaded = withContext(Dispatchers.IO) {
            val due = progress.allDueIds()
            val byFolder = due.groupBy({ it.first }, { it.second })
            val out = mutableListOf<DueCard>()
            for ((folder, ids) in byFolder) {
                val pack = store.find(folder) ?: continue
                val qs = runCatching { repo.questions(pack, questionIds = ids.toSet()) }.getOrDefault(emptyList())
                val byId = qs.associateBy { it.id }
                ids.forEach { id -> byId[id]?.let { out += DueCard(folder, pack.title, it) } }
            }
            out
        }
        // Keep the current card stable when the list refreshes after a rating.
        val current = cards?.firstOrNull()
        cards = if (current == null) loaded else {
            val rest = loaded.filterNot { it.folder == current.folder && it.question.id == current.question.id }
            listOf(current) + rest
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar("Flashcards", onBack)
        val list = cards
        if (list == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        if (list.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                IconChip(Icons.Rounded.School, Tone.Violet, size = 56.dp, radius = 20.dp)
                Text("No cards due", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    "Answer questions in the question bank first. Questions you get wrong come back here for review.",
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
            return@Column
        }

        val card = list.first()
        val q = card.question
        val reduce = com.osler.app.ui.theme.LocalReducedMotion.current

        Column(
            Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("${list.size} card${if (list.size == 1) "" else "s"} due", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                Text(card.packTitle, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
            ProgressHairline(1f / list.size.coerceAtLeast(1), height = 5.dp, color = tones.violet)

            Surface(
                Modifier.fillMaxWidth().weight(1f).pointerInput(card.folder, q.id, revealed) { detectTapGestures { revealed = !revealed } },
                shape = RoundedCornerShape(22.dp),
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.outlineVariant),
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.Center) {
                    AnimatedContent(
                        targetState = revealed,
                        transitionSpec = { val f = tween<Float>(if (reduce) 0 else 180); fadeIn(f) togetherWith fadeOut(f) },
                        label = "dueFace",
                    ) { back ->
                        Column(Modifier.fillMaxWidth()) {
                            Text(if (back) "ANSWER" else "QUESTION", style = MaterialTheme.typography.labelSmall, color = if (back) tones.green else tones.violet)
                            OslerSelectableText(
                                text = q.stem,
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                            if (back) {
                                val correct = q.options.getOrNull(q.correctIndex).orEmpty()
                                if (correct.isNotBlank()) {
                                    Text("Correct answer", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.labelSmall, color = tones.green)
                                    OslerSelectableText(
                                        text = correct,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.padding(top = 6.dp),
                                    )
                                }
                                if (q.explanation.isNotBlank()) {
                                    Text("Explanation", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.labelSmall, color = tones.violet)
                                    OslerSelectableText(
                                        text = q.explanation,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(top = 6.dp),
                                        color = cs.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                if (revealed) "Rate how it went, or tap the card to hide the answer." else "Tap the card to reveal the answer.",
                Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            )

            if (!revealed) {
                Button(onClick = { revealed = true }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = btnShape(14.dp)) {
                    Text("Show answer")
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            progress.record(card.folder, q.id, false)
                            cards = list.drop(1)
                            revealed = false
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = btnShape(14.dp),
                        border = BorderStroke(1.dp, tones.rose.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = tones.rose),
                    ) { Text("Again") }
                    Button(
                        onClick = {
                            progress.record(card.folder, q.id, true)
                            cards = list.drop(1)
                            revealed = false
                        },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape = btnShape(14.dp),
                    ) { Text("Got it") }
                }
            }

            TextButton(onClick = { onOpenQuestion(card.folder, q.id) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Open full question")
            }
        }
    }
}
