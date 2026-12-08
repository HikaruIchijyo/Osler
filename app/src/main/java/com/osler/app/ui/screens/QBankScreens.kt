package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.ui.components.*

/** Question screen (secondary, no dock). Shows an empty state until a question pack is loaded. */
@Composable
fun QuestionScreen(onBack: () -> Unit, onFinish: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        BackBar("Question", onBack)
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 52.dp, radius = 18.dp)
            Text("No questions loaded", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text("Import a question pack to start a session.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            PillButton("Go back", onBack)
        }
    }
}

/** Results (secondary, no dock). */
@Composable
fun ResultsScreen(onReview: () -> Unit, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        BackBar("Session complete", onDone)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            ScoreDial(0f)
            Text("No session data", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Text("Complete a question session to see your results here.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.height(40.dp))
            PillButton("Done", onDone, Modifier.fillMaxWidth())
            Spacer(Modifier.height(28.dp))
        }
    }
}
