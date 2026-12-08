package com.osler.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.PackStore
import com.osler.app.data.Sample
import com.osler.app.data.Tone
import com.osler.app.ui.components.*

@Composable
fun ToolsScreen(onOpen: (String) -> Unit) {
    var query by remember { mutableStateOf("") }; var chip by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val packs = remember { PackStore(context).installedPacks() }
    TopLevelScreen("Tools", "${if (packs.isEmpty()) 0 else Sample.calcs.size} calculators") {
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, shape = MaterialTheme.shapes.medium,
                placeholder = { Text("Search calculators") }, leadingIcon = { Icon(Icons.Rounded.Search, null) })
        }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("All", "Cardio", "Renal", "Neuro").forEachIndexed { i, s -> FilterPill(s, i == chip) { chip = i } } } }
        if (packs.isNotEmpty()) itemsIndexed(Sample.calcs.filter { it.name.contains(query, true) }) { i, c -> NavRow(c.icon, c.tone, c.name, c.meta, { onOpen(c.id) }, Modifier.stagger(i)) }
        else item { EmptyTools() }
    }
}

@Composable
private fun EmptyTools() {
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconChip(Icons.Rounded.Calculate, Tone.Blue, size = 48.dp, radius = 18.dp)
        Text("No calculators yet", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
        Text("Import a resource pack that ships clinical calculators.", Modifier.padding(top = 4.dp, bottom = 20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Calculator detail (secondary, no dock): inputs, ResultSlab, Show working. Demo: anion gap. */
@Composable
fun CalculatorScreen(id: String, onBack: () -> Unit) {
    var na by remember { mutableStateOf("140") }; var cl by remember { mutableStateOf("104") }; var hco3 by remember { mutableStateOf("24") }
    var working by remember { mutableStateOf(false) }
    val gap = (na.toDoubleOrNull() ?: 0.0) - ((cl.toDoubleOrNull() ?: 0.0) + (hco3.toDoubleOrNull() ?: 0.0))
    val (text, band) = when { gap < 8 -> "Below the usual range" to Band.Warn; gap <= 12 -> "Within normal range" to Band.Normal; gap <= 20 -> "Elevated" to Band.Warn; else -> "Markedly elevated" to Band.Critical }
    Column(Modifier.fillMaxSize()) {
        BackBar(Sample.calcs.firstOrNull { it.id == id }?.name ?: "Calculator", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp)) {
            TypeChip("Renal · Electrolytes")
            NumberField("Sodium", na, "mEq/L") { na = it }; NumberField("Chloride", cl, "mEq/L") { cl = it }; NumberField("Bicarbonate", hco3, "mEq/L") { hco3 = it }
            ResultSlab("Result", "%.0f".format(gap), "mEq/L", text, band) { StatTile("8–12", "Reference", Modifier.weight(1f)); StatTile("Na − Cl − HCO₃", "Formula", Modifier.weight(2f)) }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tap { working = !working }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Show working", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.primary)
            }
            AnimatedVisibility(working) { Text("$na − ($cl + $hco3) = ${"%.0f".format(gap)} mEq/L", style = MaterialTheme.typography.bodyLarge) }
        }
        ActionDock("Copy result", { }, "Reset") { na = ""; cl = ""; hco3 = "" }
    }
}

@Composable
private fun NumberField(label: String, value: String, unit: String, onChange: (String) -> Unit) = Column {
    Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true, shape = MaterialTheme.shapes.medium,
        suffix = { Text(unit) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant))
}
