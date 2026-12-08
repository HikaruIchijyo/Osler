package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.ui.components.*

/**
 * The More tab: pack management, settings and the about block. Settings itself sits one level
 * down from here, so the room is there for more screens later.
 */
@Composable
fun MoreScreen(
    onSettings: () -> Unit,
    onModules: () -> Unit,
    onImport: () -> Unit,
    onReview: () -> Unit = {},
    onFlashcards: () -> Unit = {},
) {
    TopLevelScreen("More", subtitle = "Study, packs and settings") {
        item { SectionLabel("Study", Modifier.padding(top = 12.dp)) }
        item {
            NavRow(
                Icons.Rounded.Replay, Tone.Rose,
                "Review", "Incorrect, saved, highlights and notes",
                onReview,
            )
        }
        item {
            NavRow(
                Icons.Rounded.Style, Tone.Violet,
                "Flashcards", "Spaced review of questions you got wrong",
                onFlashcards,
            )
        }
        item { SectionLabel("Packs", Modifier.padding(top = 12.dp)) }
        item {
            NavRow(
                Icons.Rounded.Tune, Tone.Violet,
                "Modules", "Turn imported packs on or off",
                onModules,
            )
        }
        item {
            NavRow(
                Icons.Rounded.FileDownload, Tone.Teal,
                "Import packs", "Add one or several .zip packs at once",
                onImport,
            )
        }

        item { SectionLabel("App", Modifier.padding(top = 12.dp)) }
        item {
            NavRow(
                Icons.Rounded.Settings, Tone.Green,
                "Settings", "Appearance, question bank style and behaviour",
                onSettings,
            )
        }
    }
}
