package com.osler.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import com.osler.app.ui.theme.glowBackdrop
import com.osler.app.ui.theme.fade
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.data.displaySource
import com.osler.app.data.displayTitle
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.osler.app.data.AppLog
import com.osler.app.data.AnkiExport
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackInfo
import com.osler.app.data.PackKind
import com.osler.app.data.PdfExport
import com.osler.app.data.ProgressStore
import com.osler.app.data.PackRepository
import com.osler.app.data.PackSystem
import com.osler.app.data.QuestionExport
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import com.osler.app.ui.theme.LocalOsler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BankTones = listOf(Tone.Teal, Tone.Violet, Tone.Blue, Tone.Amber, Tone.Green, Tone.Rose)

private fun packTone(key: String): Tone = BankTones[(key.hashCode() and Int.MAX_VALUE) % BankTones.size]

private fun countLabel(count: Int): String =
    if (count == 1) "1 question" else "${"%,d".format(count)} questions"

/** Level 1 — installed question packs. */
@Composable
fun QBankScreen(
    onOpen: (String) -> Unit,
    onReview: () -> Unit = {},
    compact: Boolean = false,
    onProgress: () -> Unit = {},
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("QBank", "QBank screen opened") }
    // The catalog is cached after the first scan, so this usually resolves in a few milliseconds.
    var rows by remember { mutableStateOf<List<CatalogRow>?>(null) }
    var review by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val banks = PackCatalog.rows(context).filter { it.kind.isBank }
            val progress = ProgressStore(context)
            review = banks.associate { it.pack.folderName to progress.activeIncorrect(it.pack.folderName).size }
            rows = banks
        }
    }
    var query by rememberSaveable { mutableStateOf("") }
    // Which families are open. Survives rotation and process death; everything starts collapsed.
    val expanded = rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) { mutableStateListOf<String>() }
    val list = rows
    val filtered = list.orEmpty().filter { it.pack.title.contains(query.trim(), ignoreCase = true) }
    val total = list.orEmpty().sumOf { it.total }
    val done = list.orEmpty().sumOf { it.done }
    val metaStore = remember { com.osler.app.data.PackMetaStore(context) }
    // Only QBank packs form families in the organizer; flashcard/library packs stay standalone.
    val qBankPacks = filtered.filter { it.kind == PackKind.QBank }
    val families = remember(qBankPacks) { qBankPacks.groupBy { familyOf(it.pack, metaStore.get(it.pack.folderName)) }.toList() }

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
            item { NoBanks() }
            return@TopLevelScreen
        }
        if (compact) {
            item { CompactTotals(list.size, total, done, list.sumOf { it.correct }) }
        } else {
            item { BankTotals(list.size, total, done, list.sumOf { it.correct }) }
        }
        item { BankProgressCard(onProgress, list, done, review) }
        item { ReviewCard(review.values.sum(), onReview, "across your banks", Modifier.padding(top = 2.dp)) }
        item { BankSearch(query, { query = it }, Modifier.padding(top = 2.dp)) }
        item { Text("Tip: open a module for actions like reattempt/export. Manage installed modules from Settings > Modules.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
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
            item {
                val allOpen = families.all { it.first in expanded }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text(
                        "${families.size} group${if (families.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
                    )
                    TextButton({
                        if (allOpen) expanded.clear()
                        else families.forEach { if (it.first !in expanded) expanded.add(it.first) }
                    }) { Text(if (allOpen) "Collapse all" else "Expand all") }
                }
            }
            itemsIndexed(families, key = { _, e -> e.first }) { i, entry ->
                val family = entry.first
                // While searching, matching groups open by themselves so hits are never hidden.
                val open = family in expanded || query.isNotBlank()
                BankFamilyCard(
                    family, entry.second,
                    open = open,
                    review = review,
                    onToggle = { if (family in expanded) expanded.remove(family) else expanded.add(family) },
                    onOpen = { folder -> onOpen(folder) },
                    compact = compact,
                    modifier = Modifier.stagger(i),
                )
            }
        }
    }
}

/** Leading acronym of a pack title ("FCPS Ethics" → "FCPS"), or the whole title when there isn't one. */
internal fun familyOf(pack: PackInfo, meta: com.osler.app.data.PackMeta? = null): String {
    val override = meta?.group?.takeIf { it.isNotBlank() }
    if (override != null) return override
    val title = pack.title.trim().ifBlank { pack.id }
    val first = title.split(Regex("[\\s_:\\-–—]+")).firstOrNull { it.isNotBlank() } ?: return title
    val acronym = first.length in 2..6 && first.all { it.isUpperCase() || it.isDigit() }
    return if (acronym) first else title
}

/** Pack title with the family prefix removed, so a child row reads "Ethics" inside the FCPS card. */
private fun memberTitle(pack: PackInfo, family: String, meta: com.osler.app.data.PackMeta? = null): String {
    val title = (meta?.displayName?.takeIf { it.isNotBlank() } ?: pack.title).trim()
    if (title.length <= family.length || !title.startsWith(family, ignoreCase = true)) return title
    return title.substring(family.length).trimStart(' ', '_', '-', '–', '—', ':').ifBlank { title }
}

/**
 * One collapsible group (FCPS, USMLE, AMBOSS…). The header carries the group colour, a row of
 * member dots and the overall progress; the members slide open underneath, each with its own
 * colour stripe and dot so neighbouring banks never look alike.
 */
@Composable
private fun BankFamilyCard(
    family: String,
    members: List<CatalogRow>,
    open: Boolean,
    review: Map<String, Int>,
    onToggle: () -> Unit,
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
    val rotation by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
    Surface(
        modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (open) cs.primary.copy(alpha = .45f) else cs.outlineVariant),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = if (compact) 12.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InitialsChip(initials(family), tone)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(family, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${members.size} bank${if (members.size == 1) "" else "s"} · ${countLabel(total)}",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1,
                    )
                    if (!open) {
                        // Colour key for the banks hidden inside this group.
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            members.take(8).forEach { m ->
                                Box(Modifier.size(7.dp).clip(CircleShape).background(LocalOsler.current.tones.of(packTone(m.pack.folderName))))
                            }
                            if (members.size > 8) Text("+${members.size - 8}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
                if (total > 0) {
                    Surface(shape = RoundedCornerShape(50), color = cs.primary.copy(alpha = .12f)) {
                        Text(
                            "$pct%",
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            style = MaterialTheme.typography.labelLarge, color = cs.primary, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    if (open) "Collapse $family" else "Expand $family",
                    Modifier.padding(start = 6.dp).size(22.dp).rotate(rotation),
                    tint = cs.onSurfaceVariant,
                )
            }
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column {
                    members.forEach { row ->
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = cs.outlineVariant.fade(.6f))
                        BankMemberRow(row, family, compact, review[row.pack.folderName] ?: 0) { onOpen(row.pack.folderName) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BankMemberRow(row: CatalogRow, family: String, compact: Boolean, toReview: Int, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val accent = LocalOsler.current.tones.of(packTone(row.pack.folderName))
    val fraction = if (row.total <= 0) 0f else (row.done.toFloat() / row.total).coerceIn(0f, 1f)
    val context = androidx.compose.ui.platform.LocalContext.current
    val meta = remember(row.pack.folderName) { com.osler.app.data.PackMetaStore(context).get(row.pack.folderName) }
    val source = row.pack.displaySource(meta)
    val display = memberTitle(row.pack, family, meta)
    val showSource = source.isNotBlank() && !display.equals(source, ignoreCase = true)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable(onClick = onClick)) {
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = if (compact) 10.dp else 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(accent))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(
                        display,
                        style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (showSource || row.pack.version.isNotBlank()) {
                        Text(
                            listOfNotNull(source.takeIf { showSource }, row.pack.version.takeIf { it.isNotBlank() }?.let { "v$it" }).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    if (row.total <= 0) "No questions yet" else "${row.done} / ${"%,d".format(row.total)}",
                    style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                )
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.padding(start = 4.dp).size(16.dp), tint = cs.onSurfaceVariant)
            }
            if (toReview > 0) {
                val rose = LocalOsler.current.tones.rose
                Surface(Modifier.padding(top = 8.dp), shape = RoundedCornerShape(8.dp), color = rose.copy(alpha = .14f)) {
                    Text(
                        "$toReview to review",
                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall, color = rose,
                    )
                }
            }
            if (!compact) {
                Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProgressHairline(fraction, Modifier.weight(1f), height = 4.dp, color = cs.primary)
                    Text(
                        if (row.total <= 0) "—" else "${(fraction * 100).toInt()}%",
                        Modifier.padding(start = 10.dp),
                        style = MaterialTheme.typography.labelSmall, color = cs.primary, fontWeight = FontWeight.SemiBold,
                    )
                }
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
private fun BankProgressCard(
    onProgress: () -> Unit,
    packs: List<CatalogRow>,
    done: Int,
    review: Map<String, Int>,
) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val total = packs.sumOf { it.total }
    val correct = packs.sumOf { it.correct }
    val toReview = review.values.sum()
    val fraction = if (total > 0) done.toFloat() / total else 0f
    val acc = if (done == 0) 0 else (correct * 100f / done).toInt()
    Surface(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(onClick = onProgress),
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Progress", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    Text(
                        "${packs.size} pack${if (packs.size == 1) "" else "s"} · ${"%,d".format(total)} questions",
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.titleMedium,
                        color = cs.onSurface,
                    )
                }
                Text("Open progress →", style = MaterialTheme.typography.labelMedium, color = cs.primary)
            }
            ProgressHairline(fraction.coerceIn(0f, 1f), height = 5.dp, color = cs.primary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BankProgressMetric("Answered", "$done / ${"%,d".format(total)}", tones.teal, Modifier.weight(1f))
                BankProgressMetric("Accuracy", if (done == 0) "—" else "$acc%", tones.green, Modifier.weight(1f))
                BankProgressMetric("To review", "$toReview", tones.amber, Modifier.weight(1f))
                BankProgressMetric("Due now", "$toReview", tones.rose, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BankProgressMetric(label: String, value: String, tone: Color, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier,
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerLow.fade(.72f),
        border = BorderStroke(1.dp, cs.outlineVariant.fade(.6f)),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(value, style = MaterialTheme.typography.titleSmall, color = tone, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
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
    val extras = LocalOsler.current
    val tones = extras.tones
    val dark = extras.isDark
    val fraction = if (total > 0) done.toFloat() / total else 0f
    val pct = (fraction * 100).toInt()
    val tileBorder = if (dark) Color.White.copy(alpha = 0.14f) else cs.outlineVariant.fade(0.6f)
    val packsBg = if (dark) Color(0xFF193D3B).copy(alpha = 0.72f) else tones.teal.copy(alpha = 0.10f)
    val questionsBg = if (dark) Color(0xFF292B46).copy(alpha = 0.72f) else tones.violet.copy(alpha = 0.10f)
    val correctBg = if (dark) Color(0xFF302C43).copy(alpha = 0.72f) else tones.green.copy(alpha = 0.10f)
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
                    BankTotal("Packs", "$packs", tones.teal, Modifier.weight(1f), packsBg, tileBorder)
                    BankTotal("Questions", "%,d".format(total), tones.violet, Modifier.weight(1f), questionsBg, tileBorder)
                    BankTotal("Correct", "%,d".format(correct), tones.green, Modifier.weight(1f), correctBg, tileBorder)
                }
            }
        }
    }
}

@Composable
private fun BankTotal(
    label: String,
    value: String,
    tone: Color,
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
) {
    val cs = MaterialTheme.colorScheme
    val bg = if (containerColor != Color.Unspecified) containerColor else cs.surfaceContainerLow.fade(.72f)
    val border = if (borderColor != Color.Unspecified) borderColor else cs.outlineVariant.fade(.6f)
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = bg, border = BorderStroke(1.dp, border)) {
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
private fun NoBanks() {
    val cs = MaterialTheme.colorScheme
    HairlineCard(padding = 22.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 56.dp, radius = 20.dp)
            Text("No question banks", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(
                "Import a resource pack from Home or More to add question banks.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
            )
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
 * Level 2 — subjects and systems inside one bank. A review card appears here when this bank has
 * incorrect answers; a floating bar sets Tutor/Timed, the question count and starts the session.
 */
@Composable
fun SubjectsScreen(
    folder: String,
    onBack: () -> Unit,
    onReattempt: (folder: String, questionIds: List<Int>, title: String) -> Unit,
    onStart: (folder: String, subjectIds: List<Int>, systemIds: List<Int>, timed: Boolean, count: Int) -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var row by remember(folder) { mutableStateOf<CatalogRow?>(null) }
    LaunchedEffect(folder) {
        row = withContext(Dispatchers.IO) { PackCatalog.row(context, folder) }
    }
    var allRows by remember { mutableStateOf<List<CatalogRow>>(emptyList()) }
    LaunchedEffect(Unit) {
        allRows = withContext(Dispatchers.IO) { PackCatalog.rows(context) }
    }

    val oslerUi = LocalOsler.current.oslerUi
    val px = if (oslerUi) Modifier.padding(horizontal = 20.dp) else Modifier
    Column(Modifier.fillMaxSize()) {
        val d = row
        val metaStore = remember { com.osler.app.data.PackMetaStore(context) }
        var meta by remember(d?.pack?.folderName) { mutableStateOf(d?.pack?.folderName?.let { metaStore.get(it) } ?: com.osler.app.data.PackMeta()) }
        val shownTitle = d?.pack?.let { it.displayTitle(meta) } ?: "Bank"
        if (!oslerUi || d == null) BackBar(shownTitle, onBack)
        if (d == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp, color = cs.primary)
            }
            return@Column
        }
        LaunchedEffect(d.pack.folderName) { meta = metaStore.get(d.pack.folderName) }
        val tone = packTone(d.pack.folderName)
        val fraction = if (d.total > 0) d.done.toFloat() / d.total else 0f
        val wrongIds = remember(d.pack.folderName, d.done) { ProgressStore(context).activeIncorrect(d.pack.folderName).sorted() }
        val scope = rememberCoroutineScope()
        var pending by remember(d.pack.folderName) { mutableStateOf<ByteArray?>(null) }
        var exportStatus by remember(d.pack.folderName) { mutableStateOf<String?>(null) }
        var wrongOnly by remember(d.pack.folderName) { mutableStateOf(false) }
        var showOrganize by remember(d.pack.folderName) { mutableStateOf(false) }

        val toast = com.osler.app.ui.components.LocalToast.current
        val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            val bytes = pending
            pending = null
            if (uri == null || bytes == null) {
                exportStatus = null
                toast.show("Export cancelled.")
            } else scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("no output stream")
                    }.isSuccess
                }
                val msg = if (ok) "PDF saved." else "Could not write the PDF."
                exportStatus = null
                toast.show(msg)
            }
        }
        val ankiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            val bytes = pending
            pending = null
            if (uri == null || bytes == null) {
                exportStatus = null
                toast.show("Export cancelled.")
            } else scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("no output stream")
                    }.isSuccess
                }
                val msg = if (ok) "Anki deck saved." else "Could not write the deck."
                exportStatus = null
                toast.show(msg)
            }
        }
        val selectedSubjects = remember(d.pack.folderName) { mutableStateListOf<Int>() }
        val selectedSystems = remember(d.pack.folderName) { mutableStateListOf<Int>() }
        var timed by remember(d.pack.folderName) { mutableStateOf(false) }
        var wanted by remember(d.pack.folderName) { mutableIntStateOf(40) }
        val subjectIds = d.subjects.map { it.id }
        val systemIds = d.systems.map { it.id }
        val pickedSubjects = selectedSubjects.toList()
        val pickedSystems = selectedSystems.toList()

        // Questions under the current ticks, counted off the main thread.
        var pool by remember(d.pack.folderName) { mutableIntStateOf(d.total) }
        LaunchedEffect(pickedSubjects, pickedSystems) {
            pool = if (pickedSubjects.isEmpty() && pickedSystems.isEmpty()) d.total else withContext(Dispatchers.IO) {
                PackRepository(context).countQuestions(d.pack, pickedSubjects.takeIf { it.isNotEmpty() }, pickedSystems.takeIf { it.isNotEmpty() })
            }
        }
        val count = wanted.coerceIn(1, maxOf(1, pool))

        // Build the file first (off the main thread), then hand the picker a ready payload.
        fun startExport(anki: Boolean) {
            if (pool <= 0 || (wrongOnly && wrongIds.isEmpty())) return
            scope.launch {
                exportStatus = "Preparing export…"
                toast.show("Preparing export…")
                val built = withContext(Dispatchers.IO) {
                    runCatching {
                        // Wrong answers are a whole-bank scope of their own: mixing them with the
                        // subject/system ticks would make the count on the card a lie.
                        val ids = if (wrongOnly) wrongIds.toSet() else null
                        val qs = PackRepository(context).questions(
                            d.pack,
                            if (wrongOnly) null else pickedSubjects.takeIf { it.isNotEmpty() },
                            if (wrongOnly) null else pickedSystems.takeIf { it.isNotEmpty() },
                            0,
                            ids,
                        )
                        if (qs.isEmpty()) error("no questions")
                        val stamp = QuestionExport.stamp()
                        if (anki) {
                            val deck = AnkiExport.build(d.pack.title, qs, stamp, ids)
                            Triple(deck.fileName, deck.text.toByteArray(), false)
                        } else {
                            val doc = PdfExport.build(d.pack.title, qs.size, QuestionExport.blocks(qs), stamp)
                            Triple(doc.fileName, doc.text.toByteArray(), true)
                        }
                    }
                }
                built.onSuccess { (name, bytes, isPdf) ->
                    pending = bytes
                    exportStatus = null
                    if (isPdf) pdfLauncher.launch(name) else ankiLauncher.launch(name)
                }.onFailure {
                    exportStatus = null
                    toast.show("Nothing to export with these filters.")
                }
            }
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = if (oslerUi) 0.dp else 20.dp, end = if (oslerUi) 0.dp else 20.dp, top = if (oslerUi) 0.dp else 4.dp,
                    bottom = if (d.total > 0 && !oslerUi) 250.dp else 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (oslerUi) {
                    item { OslerUiBankHero(d.pack.displayTitle(meta), "${familyOf(d.pack, meta)} · ${countLabel(d.total)}", onBack) }
                    if (d.total > 0) item {
                        Box(px) {
                            OslerUiStartControls(
                                summary = if (pickedSubjects.isEmpty() && pickedSystems.isEmpty()) "Mixed · all subjects · ${"%,d".format(pool)} available"
                                else "${scopeLabel(pickedSubjects.size, pickedSystems.size)} · ${"%,d".format(pool)} available",
                                timed = timed, onTimed = { timed = it },
                                count = count, canMinus = count > 10, canPlus = count < pool,
                                onCount = { wanted = it.coerceIn(10, maxOf(10, pool)) },
                                onStart = { onStart(folder, pickedSubjects, pickedSystems, timed, count) },
                            )
                        }
                    }
                } else item { PackHero(d, tone, fraction, meta) }
                item {
                    Box(px) {
                        BankIdentityCard(
                            pack = d.pack,
                            meta = meta,
                            onEdit = { showOrganize = !showOrganize },
                        )
                    }
                }
                if (showOrganize) {
                    item {
                        Box(px) {
                            BankOrganizeCard(
                                pack = d.pack,
                                meta = meta,
                                allPacks = allRows,
                                onSave = { updated ->
                                    metaStore.set(d.pack.folderName, updated)
                                    meta = updated
                                    showOrganize = false
                                    AppLog.i("QBank", "Saved qbank details", "folder=${d.pack.folderName} name=${updated.displayName} group=${updated.group}")
                                    toast.show("QBank details saved.")
                                },
                                onReset = {
                                    metaStore.clear(d.pack.folderName)
                                    meta = com.osler.app.data.PackMeta()
                                    showOrganize = false
                                    AppLog.i("QBank", "Reset qbank details", "folder=${d.pack.folderName}")
                                    toast.show("QBank details reset.")
                                },
                            )
                        }
                    }
                }
                if (wrongIds.isNotEmpty()) item {
                    Box(px) { ReviewCard(wrongIds.size, onClick = { onReattempt(folder, wrongIds, "Reattempt · ${d.pack.displayTitle(meta)}") }) }
                }
                if (oslerUi && d.total > 0) item {
                    HairlineCard(px) {
                        Row {
                            OslerUiStat("Questions", "%,d".format(d.total), cs.onSurface, Modifier.weight(1f))
                            OslerUiStat("Used", "%,d".format(d.done), cs.onSurface, Modifier.weight(1f))
                            OslerUiStat("Correct", if (d.done == 0) "–" else "${d.correct * 100 / d.done}%", cs.primary, Modifier.weight(1f))
                        }
                    }
                }
                if (d.total > 0) {
                    if (d.subjects.isNotEmpty()) {
                        item {
                            val all = selectedSubjects.size == subjectIds.size
                            SectionHeader("Subjects · ${d.subjects.size}", px.padding(top = 4.dp), if (all) "Clear" else "Select all") {
                                selectedSubjects.clear(); if (!all) selectedSubjects.addAll(subjectIds)
                            }
                        }
                        itemsIndexed(d.subjects) { i, subject ->
                            BankSelectRow(subject.name, countLabel(subject.count), BankTones[i % BankTones.size], selectedSubjects.contains(subject.id), px.stagger(i)) { toggle(selectedSubjects, subject.id) }
                        }
                    }
                    if (d.systems.isNotEmpty()) {
                        item {
                            val all = selectedSystems.size == systemIds.size
                            SectionHeader("Systems · ${d.systems.size}", px.padding(top = 4.dp), if (all) "Clear" else "Select all") {
                                selectedSystems.clear(); if (!all) selectedSystems.addAll(systemIds)
                            }
                        }
                        itemsIndexed(d.systems) { i, system ->
                            BankSelectRow(system.name, countLabel(system.count), BankTones[(i + 3) % BankTones.size], selectedSystems.contains(system.id), px.stagger(i)) { toggle(selectedSystems, system.id) }
                        }
                    }
                    item {
                        Box(px.padding(top = 4.dp)) {
                            ExportCard(
                                count = if (wrongOnly) wrongIds.size else pool,
                                wrongOnly = wrongOnly,
                                wrongCount = wrongIds.size,
                                filtered = pickedSubjects.isNotEmpty() || pickedSystems.isNotEmpty(),
                                status = exportStatus,
                                onWrongOnly = { wrongOnly = it },
                                onPdf = { startExport(false) },
                                onAnki = { startExport(true) },
                            )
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
            if (d.total > 0 && !oslerUi) {
                FloatingStartBar(
                    summary = when {
                        pickedSubjects.isEmpty() && pickedSystems.isEmpty() -> "Mixed · all subjects · ${"%,d".format(pool)} available"
                        else -> "${scopeLabel(pickedSubjects.size, pickedSystems.size)} · ${"%,d".format(pool)} available"
                    },
                    timed = timed, onTimed = { timed = it },
                    count = count, canMinus = count > 10, canPlus = count < pool,
                    onCount = { wanted = it.coerceIn(10, maxOf(10, pool)) },
                    onStart = { onStart(folder, pickedSubjects, pickedSystems, timed, count) },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

/** Shown on a bank's own screen when it has incorrect answers waiting to be reattempted. */
@Composable
private fun ReviewCard(count: Int, onClick: () -> Unit, scope: String = "in this bank", modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val rose = LocalOsler.current.tones.rose
    Surface(
        onClick, modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = rose.copy(alpha = .10f), border = BorderStroke(1.dp, rose.copy(alpha = .45f)),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).background(rose.copy(alpha = .16f), RoundedCornerShape(14.dp)), Alignment.Center) {
                Icon(Icons.Rounded.Replay, null, tint = rose)
            }
            Column(Modifier.weight(1f)) {
                Text(if (count > 0) "Review needed" else "Review", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    if (count > 0) "$count incorrect question${if (count == 1) "" else "s"} $scope"
                    else "Wrong answers, highlights and notes",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
            }
            Text("Reattempt", style = MaterialTheme.typography.labelLarge, color = rose, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Exports the current question pool as a printable PDF or an Anki deck. */
@Composable
private fun ExportCard(
    count: Int,
    wrongOnly: Boolean,
    wrongCount: Int,
    filtered: Boolean,
    status: String?,
    onWrongOnly: (Boolean) -> Unit,
    onPdf: () -> Unit,
    onAnki: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    HairlineCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconChip(Icons.Rounded.FileDownload, Tone.Teal, size = 42.dp, radius = 14.dp)
            Column(Modifier.weight(1f)) {
                Text("Export questions", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    when {
                        wrongOnly -> "%,d wrong answer%s · whole bank".format(wrongCount, if (wrongCount == 1) "" else "s")
                        filtered -> "%,d question%s · current filters".format(count, if (count == 1) "" else "s")
                        else -> "%,d question%s · whole bank".format(count, if (count == 1) "" else "s")
                    },
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
        }
        if (wrongCount > 0) Row(Modifier.padding(top = 12.dp)) {
            FilterPill("Wrong answers only", wrongOnly) { onWrongOnly(!wrongOnly) }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("PDF", onPdf, Modifier.weight(1f), height = 46.dp)
            PillButton("Anki deck", onAnki, Modifier.weight(1f), tonal = true, height = 46.dp)
        }
        Text(
            "PDF to print · Anki .txt imports with File › Import",
            Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
        )
        if (status != null) {
            Text(status, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = cs.primary)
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
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (checked) cs.primary.copy(alpha = .10f) else cs.surfaceContainerLow,
        border = BorderStroke(if (checked) 1.5.dp else 1.dp, if (checked) cs.primary else cs.outlineVariant),
    ) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            OslerCheck(if (checked) ToggleableState.On else ToggleableState.Off)
            // The subject colour lives only on this small tile, so neighbouring subjects stay distinct.
            InitialsChip(initials(name), tone, Modifier.padding(start = 12.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

/** Floating start bar: summary, Tutor/Timed switch, count stepper and the one accent Start button. */
@Composable
private fun FloatingStartBar(
    summary: String, timed: Boolean, onTimed: (Boolean) -> Unit,
    count: Int, canMinus: Boolean, canPlus: Boolean, onCount: (Int) -> Unit,
    onStart: () -> Unit, modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val x = LocalOsler.current
    val haptic = rememberHaptic()
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp)
            .shadow(x.dockElevation, RoundedCornerShape(28.dp))
            .clip(RoundedCornerShape(28.dp)).background(x.dock).border(1.dp, x.dockBorder, RoundedCornerShape(28.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(summary, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHighest).padding(3.dp)) {
                listOf(false to "Tutor", true to "Timed").forEach { (isTimed, label) ->
                    val on = timed == isTimed
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(13.dp))
                            .background(if (on) cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { haptic(Tick.Select); onTimed(isTimed) },
                        Alignment.Center,
                    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium) }
                }
            }
            Row(Modifier.height(42.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHighest), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ onCount(count - 10) }, Modifier.size(40.dp), enabled = canMinus) { Icon(Icons.Rounded.Remove, "Fewer questions", Modifier.size(18.dp)) }
                Text("$count Q", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                IconButton({ onCount(count + 10) }, Modifier.size(40.dp), enabled = canPlus) { Icon(Icons.Rounded.Add, "More questions", Modifier.size(18.dp)) }
            }
        }
        Button(
            { haptic(Tick.Success); onStart() }, Modifier.fillMaxWidth().height(54.dp), shape = btnShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
        ) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp))
            Text("Start · $count questions", style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
private fun BankIdentityCard(
    pack: com.osler.app.data.PackInfo,
    meta: com.osler.app.data.PackMeta,
    onEdit: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val source = pack.displaySource(meta)
    val group = familyOf(pack, meta)
    HairlineCard(padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Bank identity", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                Text(
                    listOfNotNull(
                        source.takeIf { it.isNotBlank() }?.let { "Source: $it" },
                        pack.version.takeIf { it.isNotBlank() }?.let { "Version: $it" },
                        "Group: $group",
                    ).joinToString(" · "),
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Text(
                    "ID: ${pack.folderName}",
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
            TextButton(onClick = onEdit) { Text("Organize") }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BankOrganizeCard(
    pack: com.osler.app.data.PackInfo,
    meta: com.osler.app.data.PackMeta,
    allPacks: List<com.osler.app.data.CatalogRow>,
    onSave: (com.osler.app.data.PackMeta) -> Unit,
    onReset: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val context = androidx.compose.ui.platform.LocalContext.current
    val metaStore = remember(context) { com.osler.app.data.PackMetaStore(context) }
    var displayName by remember(meta) { mutableStateOf(meta.displayName.ifBlank { pack.title }) }
    var group by remember(meta) { mutableStateOf(meta.group.ifBlank { familyOf(pack, null) }) }
    var sourceLabel by remember(meta) { mutableStateOf(meta.sourceLabel.ifBlank { pack.sourceLabel() }) }
    val knownGroups = remember(allPacks, group) {
        (allPacks
            .filter { it.kind == com.osler.app.data.PackKind.QBank }
            .map { row -> familyOf(row.pack, metaStore.get(row.pack.folderName)) } + group)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sortedBy { it.lowercase() }
    }
    var groupSheet by remember { mutableStateOf(false) }
    if (groupSheet) {
        val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { groupSheet = false },
            sheetState = sheetState,
            // surfaceContainerLow is translucent in Glass mode; sheets must stay readable.
            containerColor = cs.surfaceContainer,
            contentColor = cs.onSurface,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose parent group", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                Text("Select an existing parent/group or type a new one.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                knownGroups.forEach { option ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainerHigh,
                        contentColor = cs.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { group = option; groupSheet = false },
                    ) {
                        Text(option, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
    HairlineCard(padding = 16.dp) {
        Text("Organize this bank", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
        Text(
            "Use this to tell same-name banks apart or keep them in a different group.",
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("Display name") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        OutlinedTextField(
            value = group,
            onValueChange = { group = it },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("Group / parent (e.g. FCPS)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            trailingIcon = {
                if (knownGroups.isNotEmpty()) TextButton(onClick = { groupSheet = true }) { Text("Pick") }
            }
        )
        OutlinedTextField(
            value = sourceLabel,
            onValueChange = { sourceLabel = it },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            label = { Text("Source label (publisher/site)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onReset) { Text("Reset") }
            Spacer(Modifier.weight(1f))
            PillButton("Save", onClick = {
                onSave(com.osler.app.data.PackMeta(group = group, displayName = displayName, sourceLabel = sourceLabel))
            }, modifier = Modifier, height = 44.dp)
        }
    }
}

@Composable
private fun PackHero(d: CatalogRow, tone: Tone, fraction: Float, meta: com.osler.app.data.PackMeta? = null) {
    val cs = MaterialTheme.colorScheme
    val tones = LocalOsler.current.tones
    val accent = cs.primary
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
private fun OslerUiStat(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = color)
    }
}

/** Osler UI bank page header: glowing full-bleed hero with a round back button and a big display title. */
@Composable
private fun OslerUiBankHero(title: String, meta: String, onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val x = LocalOsler.current
    Box(
        Modifier.fillMaxWidth().height(250.dp)
            .then(if (x.glass) Modifier else Modifier.glowBackdrop(cs.primary, if (x.isDark) 1f else .6f)),
    ) {
        Box(Modifier.statusBarsPadding().padding(16.dp)) { RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack) }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 20.dp)) {
            Text(title, style = MaterialTheme.typography.displaySmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(meta, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
        }
    }
}

/** Osler UI start controls: one lime Start pill, a Tutor/Timed pill and a count stepper, inline under the hero. */
@Composable
private fun OslerUiStartControls(
    summary: String, timed: Boolean, onTimed: (Boolean) -> Unit,
    count: Int, canMinus: Boolean, canPlus: Boolean, onCount: (Int) -> Unit, onStart: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val haptic = rememberHaptic()
    Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            { haptic(Tick.Success); onStart() }, Modifier.fillMaxWidth().height(54.dp), shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
        ) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp))
            Text("Start · $count questions", style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(48.dp).clip(CircleShape).background(cs.surfaceContainerHighest).padding(4.dp)) {
                listOf(false to "Tutor", true to "Timed").forEach { (isTimed, label) ->
                    val on = timed == isTimed
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(if (on) cs.primary else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { haptic(Tick.Select); onTimed(isTimed) },
                        Alignment.Center,
                    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onPrimary else cs.onSurfaceVariant) }
                }
            }
            Row(Modifier.height(48.dp).clip(CircleShape).background(cs.surfaceContainerHighest), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ onCount(count - 10) }, Modifier.size(44.dp), enabled = canMinus) { Icon(Icons.Rounded.Remove, "Fewer questions", Modifier.size(18.dp)) }
                Text("$count Q", style = MaterialTheme.typography.labelLarge)
                IconButton({ onCount(count + 10) }, Modifier.size(44.dp), enabled = canPlus) { Icon(Icons.Rounded.Add, "More questions", Modifier.size(18.dp)) }
            }
        }
        Text(summary, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 1)
    }
}
