package com.osler.app.ui.screens

import androidx.compose.runtime.Composable
import com.osler.app.data.Tone
import com.osler.app.ui.components.HubEntry
import com.osler.app.ui.components.HubGrid
import com.osler.app.ui.components.OslerIcons as Icons

/**
 * Study hub: search, progress, review, flashcards and the notebook as a two-column grid.
 * A root destination, so the dock stays visible; More keeps a tile for it when it is unpinned.
 */
@Composable
fun StudyScreen(
    onSearch: () -> Unit = {},
    onProgress: () -> Unit = {},
    onReview: () -> Unit = {},
    onFlashcards: () -> Unit = {},
    onNotebook: () -> Unit = {},
    onExamPlan: () -> Unit = {},
) {
    val entries = listOf(
        HubEntry("search", "Search", "Questions, articles and drugs", Icons.Rounded.Search, Tone.Blue),
        HubEntry("progress", "Progress", "Accuracy, weak spots and review queue", Icons.Rounded.Insights, Tone.Green),
        HubEntry("review", "Review", "Incorrect, saved, highlights and notes", Icons.Rounded.Replay, Tone.Rose),
        HubEntry("flashcards", "Flashcards", "Spaced review of questions you got wrong", Icons.Rounded.Style, Tone.Violet),
        HubEntry("notebook", "Notebook", "Your notes and highlights", Icons.Rounded.EditNote, Tone.Amber),
        HubEntry("examplan", "Exam plan", "Countdown, pace and target questions", Icons.Rounded.Schedule, Tone.Blue),
    )
    TopLevelScreen("Study", subtitle = "Practice, track and review") {
        item {
            HubGrid(entries) { e ->
                when (e.key) {
                    "search" -> onSearch()
                    "progress" -> onProgress()
                    "review" -> onReview()
                    "flashcards" -> onFlashcards()
                    "notebook" -> onNotebook()
                    "examplan" -> onExamPlan()
                }
            }
        }
    }
}
