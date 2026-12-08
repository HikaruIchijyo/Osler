package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.CalcDef
import com.osler.app.data.CalcField
import com.osler.app.data.CalcFieldType
import com.osler.app.data.Calculators
import com.osler.app.data.Tone
import com.osler.app.ui.components.*
import java.util.Locale

private val CalcTones = listOf(Tone.Blue, Tone.Teal, Tone.Violet, Tone.Amber, Tone.Green, Tone.Rose)

private fun calcTone(key: String): Tone = CalcTones[(key.hashCode() and Int.MAX_VALUE) % CalcTones.size]

/** Tools tab: every calculator, grouped and searchable. Works offline on a fresh install. */
@Composable
fun ToolsScreen(onOpen: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val term = query.trim()
    val matches = remember(term) {
        if (term.isEmpty()) Calculators.all
        else Calculators.all.filter {
            it.name.contains(term, true) || it.desc.contains(term, true) || it.group.contains(term, true)
        }
    }
    TopLevelScreen(
        "Tools",
        subtitle = if (term.isEmpty()) "${Calculators.all.size} clinical calculators" else "${matches.size} matching calculators",
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Search calculators", style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton({ query = "" }) {
                        Icon(Icons.Rounded.Close, "Clear search", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            )
        }
        if (matches.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconChip(Icons.Rounded.Calculate, Tone.Blue, size = 48.dp, radius = 18.dp)
                    Text("No calculator matches \"$query\"", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                }
            }
        } else {
            val sections = matches.groupBy { it.group }.toList()
            sections.forEach { (group, defs) ->
                item { SectionHeader(group, Modifier.padding(top = 4.dp)) }
                items(defs, key = { it.id }) { def ->
                    NavRow(Icons.Rounded.Calculate, calcTone(def.id), def.name, def.desc, onClick = { onOpen(def.id) })
                }
            }
        }
    }
}

private fun trimNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')

private fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

/** Calculator detail: number fields, option chips, live result and the interpretation bands. */
@Composable
fun CalculatorScreen(id: String, onBack: () -> Unit) {
    val def = remember(id) { Calculators.byId(id) }
    if (def == null) {
        Column(Modifier.fillMaxSize()) {
            BackBar("Calculator", onBack)
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                IconChip(Icons.Rounded.Calculate, Tone.Blue, size = 52.dp, radius = 18.dp)
                Text("Calculator not found", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
                Text("This calculator isn't part of this build.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        return
    }
    CalculatorBody(def, onBack)
}

@Composable
private fun CalculatorBody(def: CalcDef, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tones = com.osler.app.ui.theme.LocalOsler.current.tones
    val initial = remember(def) { def.initialValues() }
    val values = remember(def) { mutableStateMapOf<String, Double>().apply { putAll(initial) } }
    val texts = remember(def) {
        mutableStateMapOf<String, String>().apply {
            def.fields.filter { it.type == CalcFieldType.Number }.forEach { f ->
                initial[f.id]?.let { put(f.id, trimNumber(it)) }
            }
        }
    }
    var revision by remember(def) { mutableIntStateOf(0) }
    val result = remember(def, revision) {
        runCatching { def.compute(values.toMap()) }.getOrNull()
    }
    val band = result?.numeric?.let { def.bandFor(it) }

    Column(Modifier.fillMaxSize()) {
        BackBar(def.name, onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(def.desc, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)

            HairlineCard {
                def.fields.forEachIndexed { i, field ->
                    if (i > 0) Spacer(Modifier.height(14.dp))
                    when (field.type) {
                        CalcFieldType.Number -> NumberField(
                            field = field,
                            text = texts[field.id].orEmpty(),
                            onChange = { text ->
                                texts[field.id] = text
                                val parsed = parseNumber(text)
                                if (parsed != null) values[field.id] = parsed else values.remove(field.id)
                                revision++
                            },
                        )
                        CalcFieldType.Select -> SelectField(
                            field = field,
                            selected = values[field.id] ?: field.options.firstOrNull()?.value,
                            onSelect = { v -> values[field.id] = v; revision++ },
                        )
                    }
                }
            }

            if (result == null) {
                HairlineCard {
                    Text("Enter the values above to calculate.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            } else {
                val bandKind = when {
                    def.bands.size <= 1 -> Band.Normal
                    band == null -> Band.Normal
                    def.bands.indexOf(band) >= def.bands.lastIndex -> Band.Critical
                    def.bands.indexOf(band) == 0 -> Band.Normal
                    else -> Band.Warn
                }
                ResultSlab(
                    label = def.name,
                    value = result.value,
                    unit = result.unit.ifBlank { null },
                    interpretation = band?.label ?: result.note.ifBlank { "Result" },
                    band = bandKind,
                )
                if (def.bands.size > 1) {
                    SectionLabel("Interpretation", Modifier.padding(top = 4.dp))
                    def.bands.forEach { b ->
                        val on = b == band
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = if (on) cs.primaryContainer else cs.surfaceContainerLow,
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (on) cs.primary else cs.outlineVariant),
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(8.dp).background(
                                        if (on) cs.onPrimaryContainer else cs.outlineVariant,
                                        RoundedCornerShape(4.dp),
                                    ),
                                )
                                Text(
                                    b.label,
                                    Modifier.padding(start = 10.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (on) cs.onPrimaryContainer else cs.onSurface,
                                )
                            }
                        }
                    }
                }
                Text(
                    "For clinical reference only. Confirm values against your local protocol.",
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = tones.amber,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun NumberField(field: CalcField, text: String, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(field.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (field.optional) TypeChip("optional")
        }
        OutlinedTextField(
            value = text,
            onValueChange = onChange,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            shape = RoundedCornerShape(14.dp),
            suffix = if (field.unit.isNotBlank()) ({ Text(field.unit) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )
    }
}

@Composable
private fun SelectField(field: CalcField, selected: Double?, onSelect: (Double) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(field.label, style = MaterialTheme.typography.labelLarge)
        if (field.options.size <= 3) {
            val index = field.options.indexOfFirst { it.value == selected }.coerceAtLeast(0)
            Segmented(field.options.map { it.label }, index) { onSelect(field.options[it].value) }
        } else {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                field.options.forEach { o ->
                    FilterPill(o.label, selected == o.value, onClick = { onSelect(o.value) })
                }
            }
        }
    }
}
