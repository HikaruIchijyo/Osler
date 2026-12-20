package com.osler.app.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.ui.components.HubEntry
import com.osler.app.ui.components.OslerIcons as Icons
import com.osler.app.ui.components.CompactNavRow

/**
 * Study hub: list rows (no grid) for study actions. Root destination so dock stays visible.
 */
@Composable
fun StudyScreen(
    onSearch: () -> Unit = {},
    onProgress: () -> Unit = {},
    onReview: () -> Unit = {},
    onFlashcards: () -> Unit = {},
    onNotebook: () -> Unit = {},
    onBookmarks: () -> Unit = {},
    onExamPlan: () -> Unit = {},
    onQotd: () -> Unit = {},
    showSearch: Boolean = true,
) {
    val entries = buildList {
        add(HubEntry("qotd", "Question of the day", "One daily question and your streak", Icons.Rounded.Lightbulb, Tone.Amber))
        add(HubEntry("examplan", "Exam plan", "Countdown, pace and target questions", Icons.Rounded.Schedule, Tone.Blue))
        if (showSearch) add(HubEntry("search", "Search", "Questions, articles and drugs", Icons.Rounded.Search, Tone.Blue))
        add(HubEntry("progress", "Progress", "Accuracy, weak spots and review queue", Icons.Rounded.Insights, Tone.Green))
        add(HubEntry("review", "Review", "Incorrect, saved, highlights and notes", Icons.Rounded.Replay, Tone.Rose))
        add(HubEntry("bookmarks", "Bookmarks", "Saved questions, articles and cards", Icons.Rounded.Bookmark, Tone.Amber))
        add(HubEntry("flashcards", "Flashcards", "Spaced review of questions you got wrong", Icons.Rounded.Style, Tone.Violet))
        add(HubEntry("notebook", "Notebook", "Your notes and highlights", Icons.Rounded.EditNote, Tone.Amber))
    }
    TopLevelScreen("Study", subtitle = "Practice, track and review") {
        item {
            androidx.compose.foundation.layout.Column(
                Modifier.padding(top = 2.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            ) {
                entries.forEach { e ->
                    CompactNavRow(e.title, e.meta, e.icon, e.tone) {
                        when (e.key) {
                            "qotd" -> onQotd()
                            "search" -> onSearch()
                            "progress" -> onProgress()
                            "review" -> onReview()
                            "bookmarks" -> onBookmarks()
                            "flashcards" -> onFlashcards()
                            "notebook" -> onNotebook()
                            "examplan" -> onExamPlan()
                        }
                    }
                }
            }
        }
    }
}
