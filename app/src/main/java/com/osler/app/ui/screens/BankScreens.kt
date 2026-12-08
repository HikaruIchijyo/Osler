package com.osler.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.osler.app.data.BankGroup
import com.osler.app.data.PackStore
import com.osler.app.data.Sample
import com.osler.app.data.SubBank
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalDockInset
import com.osler.app.ui.theme.LocalOsler
import com.osler.app.ui.theme.OslerShapes

/** QBank: collapsible parent banks, sub-banks inside. Tapping a sub-bank opens its subjects. */
@Composable
fun QBankScreen(onOpenSub: (String) -> Unit, onResume: () -> Unit) {
    var expanded by remember { mutableStateOf(setOf("USMLE")) } // last used stays open, the rest collapsed
    val context = LocalContext.current
    val packs = remember { PackStore(context).installedPacks() }
    val groups: List<BankGroup> = if (packs.isNotEmpty()) {
        packs.map { p -> BankGroup(p.id.take(2).uppercase(), p.title, Tone.Teal, listOf(SubBank(p.id, "Questions", 0, 0f))) }
    } else Sample.groups
    val banks = groups.sumOf { it.subs.size }
    TopLevelScreen("QBank", "%,d questions across %d banks".format(groups.sumOf { it.total }, banks),
        trailing = { RoundIconButton(Icons.Rounded.Search, "Search banks", {}) }) {
        item {
            Surface(onResume, Modifier.fillMaxWidth().padding(top = 8.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Column(Modifier.weight(1f)) { Text("RESUME", style = MaterialTheme.typography.labelSmall); Text("Cardiology · 12 / 40", style = MaterialTheme.typography.titleMedium) }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                }
            }
        }
        itemsIndexed(groups) { i, g ->
            val open = g.name in expanded; val tone = LocalOsler.current.tones.of(g.tone)
            HairlineCard(Modifier.stagger(i)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).tap(Role.Button) { expanded = if (open) expanded - g.name else expanded + g.name },
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    InitialsChip(g.initials, g.tone)
                    Column(Modifier.weight(1f)) {
                        Text(g.name, style = MaterialTheme.typography.titleMedium)
                        Text("${g.subs.size} banks · %,d questions".format(g.total), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (open) "Collapse" else "Expand", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(open) {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        g.subs.forEach { s ->
                            Surface({ onOpenSub(s.id) }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(s.name, style = MaterialTheme.typography.titleMedium)
                                        Text("%,d questions".format(s.questions), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        ProgressHairline(s.progress, Modifier.padding(top = 8.dp), color = tone)
                                    }
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Secondary screen (no dock): pick subjects, then the setup sheet. */
@Composable
fun SubjectsScreen(subId: String, onBack: () -> Unit, onStart: () -> Unit) {
    val group = Sample.groups.first { g -> g.subs.any { it.id == subId } }; val sub = group.subs.first { it.id == subId }
    var selected by remember { mutableStateOf(setOf(0, 1)) }; var sheet by remember { mutableStateOf(false) }
    val subjects = Sample.subjects; val count = selected.sumOf { subjects[it].questions }
    val all = when { selected.isEmpty() -> ToggleableState.Off; selected.size == subjects.size -> ToggleableState.On; else -> ToggleableState.Indeterminate }
    Column(Modifier.fillMaxSize()) {
        BackBar("Subjects", onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(group.name.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(sub.name, style = MaterialTheme.typography.headlineMedium)
                Text("%,d questions".format(sub.questions), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 44.dp).tap(Role.Checkbox) { selected = if (all == ToggleableState.On) emptySet() else subjects.indices.toSet() },
                    Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { OslerCheck(all); Text("Select all", style = MaterialTheme.typography.labelLarge) }
                    Text("${selected.size} of ${subjects.size} selected", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            itemsIndexed(subjects) { i, s ->
                val on = i in selected
                HairlineCard(Modifier.stagger(i), onClick = { selected = if (on) selected - i else selected + i }, padding = 12.dp) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        OslerCheck(if (on) ToggleableState.On else ToggleableState.Off)
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium)
                            Text("${s.questions} questions", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            ProgressHairline(s.progress, Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
        ActionDock(if (selected.isEmpty()) "Select subjects" else "Start · %,d questions".format(count), { if (selected.isNotEmpty()) sheet = true }, "Clear") { selected = emptySet() }
    }
    if (sheet) SessionSetupSheet("${group.name} · ${sub.name}", "${selected.size} subjects · %,d questions".format(count), { sheet = false }, { sheet = false; onStart() })
}

@Composable
private fun SheetLabel(t: String) = Text(t.uppercase(), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Session sheet: count, mode, difficulty, order. Subjects were already chosen. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionSetupSheet(title: String, summary: String, onDismiss: () -> Unit, onStart: () -> Unit) {
    var count by remember { mutableIntStateOf(2) }; var mode by remember { mutableIntStateOf(0) }
    var diff by remember { mutableIntStateOf(0) }; var order by remember { mutableIntStateOf(0) }
    ModalBottomSheet(onDismiss, shape = OslerShapes.extraLarge.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(0.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(0.dp)),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, scrimColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .40f)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Start a session", style = MaterialTheme.typography.titleLarge)
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            SheetLabel("Questions"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("10", "20", "40", "80").forEachIndexed { i, s -> FilterPill(s, i == count) { count = i } } }
            SheetLabel("Mode"); Segmented(listOf("Tutor", "Timed", "Exam"), mode) { mode = it }
            SheetLabel("Difficulty"); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Mixed", "Easy", "Medium", "Hard").forEachIndexed { i, s -> FilterPill(s, i == diff) { diff = i } } }
            SheetLabel("Order"); Segmented(listOf("Random", "Sequential", "Unseen"), order) { order = it }
            PillButton("Start session", onStart, Modifier.fillMaxWidth().padding(top = 16.dp))
        }
    }
}
