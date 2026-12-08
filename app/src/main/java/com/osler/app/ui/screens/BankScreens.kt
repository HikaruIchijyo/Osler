package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackInfo
import com.osler.app.data.PackRepository
import com.osler.app.data.PackSystem
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val BankTones = listOf(Tone.Teal, Tone.Violet, Tone.Blue, Tone.Amber, Tone.Green, Tone.Rose)

private fun packTone(key: String): Tone = BankTones[(key.hashCode() and Int.MAX_VALUE) % BankTones.size]

private fun countLabel(count: Int): String =
    if (count == 1) "1 question" else "${"%,d".format(count)} questions"

/** Level 1 — installed question packs. */
@Composable
fun QBankScreen(onOpen: (String) -> Unit, onImport: () -> Unit, compact: Boolean = false) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    // The catalog is cached after the first scan, so this usually resolves in a few milliseconds.
    var rows by remember { mutableStateOf<List<CatalogRow>?>(null) }
    LaunchedEffect(Unit) {
        rows = withContext(Dispatchers.IO) { PackCatalog.rows(context).filter { it.kind.isBank } }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val list = rows
    val filtered = list.orEmpty().filter { it.pack.title.contains(query.trim(), ignoreCase = true) }
    val total = list.orEmpty().sumOf { it.total }
    val done = list.orEmpty().sumOf { it.done }

    TopLevelScreen(
        "Question bank",
        subtitle = when {
            list == null -> "Reading your packs…"
            list.isEmpty() -> "No packs installed yet"
            else -> "${list.size} pack${if (list.size == 1) "" else "s"} · ${"%,d".format(total)} questions"
        },
    ) {
        if (list == null) {
            item { BankLoading() }
            return@TopLevelScreen
        }
        if (list.isEmpty()) {
            item { NoBanks(onImport) }
            return@TopLevelScreen
        }
        if (compact) {
            item { CompactTotals(list.size, total, done, list.sumOf { it.correct }) }
        } else {
            item { BankTotals(list.size, total, done, list.sumOf { it.correct }) }
        }
        item { BankSearch(query, { query = it }, Modifier.padding(top = 2.dp)) }
        item { SectionHeader("Your packs", Modifier.padding(top = if (compact) 2.dp else 6.dp), "Import", onImport) }
        if (filtered.isEmpty()) {
            item {
                Text(
                    "No pack matches \"$query\".",
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }
        } else {
            // One card per pack family (FCPS → FCPS Ethics, FCPS Systemic Pathology), so related
            // packs stay grouped instead of scattering down the list.
            val families = filtered.groupBy { familyOf(it.pack) }.toList()
            itemsIndexed(families) { i, entry ->
                BankFamilyCard(entry.first, entry.second, onOpen = { folder -> onOpen(folder) }, compact = compact, modifier = Modifier.stagger(i))
            }
        }
    }
}

/** Leading acronym of a pack title ("FCPS Ethics" → "FCPS"), or the whole title when there isn't one. */
private fun familyOf(pack: PackInfo): String {
    val title = pack.title.trim().ifBlank { pack.id }
    val first = title.split(Regex("[\\s_:\\-–—]+")).firstOrNull { it.isNotBlank() } ?: return title
    val acronym = first.length in 2..6 && first.all { it.isUpperCase() || it.isDigit() }
    return if (acronym) first else title
}

/** Pack title with the family prefix removed, so a child row reads "Ethics" inside the FCPS card. */
private fun memberTitle(pack: PackInfo, family: String): String {
    val title = pack.title.trim()
    if (title.length <= family.length || !title.startsWith(family, ignoreCase = true)) return title
    return title.substring(family.length).trimStart(' ', '_', '-', '–', '—', ':').ifBlank { title }
}

@Composable
private fun BankFamilyCard(
    family: String,
    members: List<CatalogRow>,
    onOpen: (String) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val tone = packTone(family)
    val accent = LocalOsler.current.tones.of(tone)
    val total = members.sumOf { it.total }
    val done = members.sumOf { it.done }
    val pct = if (total > 0) done * 100 / total else 0
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Column {
            Row(Modifier.padding(horizontal = 16.dp, vertical = if (compact) 12.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
                InitialsChip(initials(family), tone)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(family, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${members.size} pack${if (members.size == 1) "" else "s"} · ${countLabel(total)}",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1,
                    )
                }
                if (total > 0) {
                    Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = .12f)) {
                        Text(
                            "$pct%",
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelLarge, color = accent, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            members.forEach { row ->
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = cs.outlineVariant.copy(alpha = .6f))
                BankMemberRow(row, family, tone, compact) { onOpen(row.pack.folderName) }
            }
        }
    }
}

@Composable
private fun BankMemberRow(row: CatalogRow, family: String, tone: Tone, compact: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val accent = LocalOsler.current.tones.of(tone)
    val fraction = if (row.total <= 0) 0f else (row.done.toFloat() / row.total).coerceIn(0f, 1f)
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                memberTitle(row.pack, family),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (row.total <= 0) "No questions yet" else "${row.done} / ${"%,d".format(row.total)}",
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
            )
            Box(Modifier.size(26.dp).padding(start = 4.dp), Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
            }
        }
        if (!compact) {
            Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                ProgressHairline(fraction, Modifier.weight(1f), height = 4.dp, color = accent)
                Text(
                    if (row.total <= 0) "—" else "${(fraction * 100).toInt()}%",
                    Modifier.padding(start = 10.dp),
                    style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** Compact summary strip used by the Compact list style: one line, no gradient card. */
@Composable
private fun CompactTotals(packs: Int, total: Int, done: Int, correct: Int) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$packs pack${if (packs == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                Text("${"%,d".format(total)} questions", Modifier.padding(top = 2.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            }
            Text("$done done", style = MaterialTheme.typography.labelMedium, color = tones.teal)
            Text("·", Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelMedium, color = cs.outlineVariant)
            Text("${"%,d".format(correct)} correct", style = MaterialTheme.typography.labelMedium, color = tones.green)
        }
    }
}

@Composable
private fun BankLoading() {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
        Text("Measuring your packs", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
    }
}

/** Gradient summary: whole-bank totals, then the answered share. */
@Composable
private fun BankTotals(packs: Int, total: Int, done: Int, correct: Int) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val fraction = if (total > 0) done.toFloat() / total else 0f
    val pct = (fraction * 100).toInt()
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Box(Modifier.background(Brush.linearGradient(listOf(cs.primary.copy(alpha = .16f), cs.primary.copy(alpha = .03f))))) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Your bank", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Bottom) {
                            Text("$pct%", style = MaterialTheme.typography.displaySmall, color = cs.onSurface)
                            Text(
                                "  answered",
                                Modifier.padding(bottom = 8.dp),
                                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                            )
                        }
                    }
                    ProgressRing(fraction, size = 62.dp, stroke = 6.dp, color = cs.primary) {
                        Text("$done", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BankTotal("Packs", "$packs", tones.teal, Modifier.weight(1f))
                    BankTotal("Questions", "%,d".format(total), tones.violet, Modifier.weight(1f))
                    BankTotal("Correct", "%,d".format(correct), tones.green, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BankTotal(label: String, value: String, tone: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = cs.surfaceContainerLow.copy(alpha = .72f), border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = .6f))) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = tone, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun BankSearch(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        placeholder = { Text("Search packs", style = MaterialTheme.typography.bodyMedium) },
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Rounded.Close, "Clear search", tint = cs.onSurfaceVariant) }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outlineVariant,
            focusedContainerColor = cs.surfaceContainerLow,
            unfocusedContainerColor = cs.surfaceContainerLow,
        ),
    )
}

@Composable
private fun NoBanks(onImport: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(padding = 22.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 56.dp, radius = 20.dp)
            Text("No question banks", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(
                "Import a resource pack to add question banks.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            PillButton("Import a pack", onImport, Modifier.fillMaxWidth().padding(top = 16.dp))
        }
    }
}

private fun initials(title: String): String {
    val parts = title.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "QB"
        parts.size == 1 -> parts.first().take(2).uppercase()
        else -> parts.take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
    }
}

/**
 * Level 2 — subjects and systems inside a pack. Subjects and systems can both be ticked one by
 * one (MedOS style); the floating bar starts a session with exactly the ticked boxes.
 */
@Composable
fun SubjectsScreen(folder: String, onBack: () -> Unit, onStart: (String, List<Int>, List<Int>) -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val row = produceState<CatalogRow?>(null, folder) {
        value = withContext(Dispatchers.IO) { PackCatalog.row(context, folder) }
    }.value

    Column(Modifier.fillMaxSize()) {
        BackBar(row?.pack?.title ?: "Bank", onBack)
        val d = row
        if (d == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        val tone = packTone(d.pack.id)
        val accent = LocalOsler.current.tones.of(tone)
        val fraction = if (d.total > 0) d.done.toFloat() / d.total else 0f
        val selectedSubjects = remember(d.pack.folderName) { mutableStateListOf<Int>() }
        val selectedSystems = remember(d.pack.folderName) { mutableStateListOf<Int>() }
        val subjectIds = d.subjects.map { it.id }
        val systemIds = d.systems.map { it.id }
        val allSubjects = subjectIds.isNotEmpty() && selectedSubjects.size == subjectIds.size
        val allSystems = systemIds.isNotEmpty() && selectedSystems.size == systemIds.size
        val pickedSubjects = selectedSubjects.toList()
        val pickedSystems = selectedSystems.toList()
        val pickCount = selectedSubjects.size + selectedSystems.size

        // Count the questions under the current tick boxes off the main thread.
        var matchCount by remember(d.pack.folderName) { mutableIntStateOf(d.total) }
        LaunchedEffect(pickedSubjects, pickedSystems) {
            matchCount = if (pickedSubjects.isEmpty() && pickedSystems.isEmpty()) d.total else withContext(Dispatchers.IO) {
                PackRepository(context).countQuestions(
                    d.pack,
                    pickedSubjects.takeIf { it.isNotEmpty() },
                    pickedSystems.takeIf { it.isNotEmpty() },
                )
            }
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 20.dp, end = 20.dp, top = 4.dp,
                    bottom = if (pickCount > 0) 116.dp else 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { PackHero(d, tone, fraction) }
                if (d.total > 0) {
                    item {
                        SectionLabel("Start a session", Modifier.padding(top = 4.dp))
                        StartAllCard(
                            total = matchCount,
                            subjects = selectedSubjects.size,
                            systems = selectedSystems.size,
                            accent = accent,
                        ) { onStart(folder, pickedSubjects, pickedSystems) }
                    }
                    if (d.subjects.isNotEmpty()) {
                        item {
                            SectionHeader("Subjects", Modifier.padding(top = 4.dp), "Select all") {
                                if (allSubjects) selectedSubjects.clear()
                                else { selectedSubjects.clear(); selectedSubjects.addAll(subjectIds) }
                            }
                        }
                        itemsIndexed(d.subjects) { i, subject ->
                            BankSelectRow(
                                name = subject.name,
                                meta = countLabel(subject.count),
                                tone = tone,
                                checked = selectedSubjects.contains(subject.id),
                                modifier = Modifier.stagger(i),
                            ) { toggle(selectedSubjects, subject.id) }
                        }
                    }
                    if (d.systems.isNotEmpty()) {
                        item {
                            SectionHeader("Systems", Modifier.padding(top = 4.dp), "Select all") {
                                if (allSystems) selectedSystems.clear()
                                else { selectedSystems.clear(); selectedSystems.addAll(systemIds) }
                            }
                        }
                        itemsIndexed(d.systems) { i, system ->
                            BankSelectRow(
                                name = system.name,
                                meta = countLabel(system.count),
                                tone = BankTones[(i + 2) % BankTones.size],
                                checked = selectedSystems.contains(system.id),
                                modifier = Modifier.stagger(i),
                            ) { toggle(selectedSystems, system.id) }
                        }
                    }
                } else {
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 56.dp, radius = 20.dp)
                            Text("No questions in this pack", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                            Text(
                                "This pack's database doesn't contain any questions the app can read.",
                                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                pickCount > 0,
                Modifier.align(Alignment.BottomCenter),
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 },
            ) {
                SelectionBar(
                    subjects = selectedSubjects.size,
                    systems = selectedSystems.size,
                    questions = matchCount,
                    onClear = { selectedSubjects.clear(); selectedSystems.clear() },
                    onStart = { onStart(folder, pickedSubjects, pickedSystems) },
                )
            }
        }
    }
}

private fun toggle(list: MutableList<Int>, id: Int) {
    if (!list.remove(id)) list.add(id)
}

private fun scopeLabel(subjects: Int, systems: Int): String {
    val parts = buildList {
        if (subjects > 0) add("$subjects subject${if (subjects == 1) "" else "s"}")
        if (systems > 0) add("$systems system${if (systems == 1) "" else "s"}")
    }
    return if (parts.isEmpty()) "every subject and system" else parts.joinToString(" and ")
}

@Composable
private fun BankSelectRow(
    name: String,
    meta: String,
    tone: Tone,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val accent = LocalOsler.current.tones.of(tone)
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (checked) accent.copy(alpha = .10f) else cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (checked) accent.copy(alpha = .55f) else cs.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InitialsChip(initials(name), tone)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            OslerCheck(if (checked) ToggleableState.On else ToggleableState.Off)
        }
    }
}

/** Floating bar above the navigation inset: clear + start a session with the ticked boxes. */
@Composable
private fun SelectionBar(subjects: Int, systems: Int, questions: Int, onClear: () -> Unit, onStart: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val count = subjects + systems
    var confirm by remember { mutableStateOf(false) }
    Surface(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
        shadowElevation = 10.dp,
    ) {
        if (confirm) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Start a session?", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    "${scopeLabel(subjects, systems)} · ${countLabel(questions)}",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ confirm = false }, Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp)) { Text("Back") }
                    Button(onStart, Modifier.weight(1.4f).height(46.dp), shape = RoundedCornerShape(14.dp)) { Text("Start bank") }
                }
            }
        } else {
            Row(Modifier.padding(10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Surface(
                    { onClear() },
                    Modifier.height(50.dp),
                    shape = RoundedCornerShape(14.dp), color = cs.surfaceContainerHigh,
                ) {
                    Box(Modifier.padding(horizontal = 16.dp), Alignment.Center) {
                        Icon(Icons.Rounded.Close, "Clear selection", tint = cs.onSurfaceVariant)
                    }
                }
                Button(
                    { confirm = true },
                    Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                    Text("  Start $count selected", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun PackHero(d: CatalogRow, tone: Tone, fraction: Float) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val accent = tones.of(tone)
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Box(Modifier.background(Brush.linearGradient(listOf(accent.copy(alpha = .18f), accent.copy(alpha = .04f))))) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(fraction, size = 66.dp, stroke = 6.dp, color = accent) {
                        Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                    }
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text("Your progress", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Bottom) {
                            Text("%,d".format(d.done), style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                            Text(" of ${"%,d".format(d.total)}", Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                        Text(
                            if (d.done > 0) "${d.correct * 100 / d.done}% correct so far" else "Not started yet",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BankTotal("Subjects", "${d.subjects.size}", tones.violet, Modifier.weight(1f))
                    BankTotal("Systems", "${d.systems.size}", tones.blue, Modifier.weight(1f))
                    BankTotal("Correct", "%,d".format(d.correct), tones.green, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StartAllCard(total: Int, subjects: Int, systems: Int, accent: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val filtered = subjects > 0 || systems > 0
    Surface(
        onClick,
        Modifier.fillMaxWidth().padding(top = 8.dp),
        shape = RoundedCornerShape(22.dp), color = cs.primaryContainer, contentColor = cs.onPrimaryContainer,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = .25f)),
    ) {
        Row(Modifier.padding(18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).background(cs.primary, RoundedCornerShape(16.dp)), Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, tint = cs.onPrimary, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(if (filtered) "Selected questions" else "All questions", style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer)
                Text(
                    "${countLabel(total)} · ${scopeLabel(subjects, systems)}",
                    style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = .74f),
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onPrimaryContainer.copy(alpha = .7f))
        }
    }
}

