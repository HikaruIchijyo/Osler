package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.Tone
import com.osler.app.ui.components.*

@Composable
fun ToolsScreen(onOpen: (String) -> Unit) {
    TopLevelScreen("Tools", "0 calculators") {
        item { EmptyTools() }
    }
}

@Composable
private fun EmptyTools() {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Calculate, Tone.Blue, size = 48.dp, radius = 18.dp)
        Text("No calculators yet", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text("Import a resource pack that includes clinical calculators.", Modifier.padding(top = 4.dp, bottom = 20.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Calculator detail (secondary, no dock). */
@Composable
fun CalculatorScreen(id: String, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        BackBar("Calculator", onBack)
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            IconChip(Icons.Rounded.Calculate, Tone.Blue, size = 52.dp, radius = 18.dp)
            Text("Calculator not available", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text("This calculator isn't included in any installed pack yet.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
