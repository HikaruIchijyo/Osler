package com.osler.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import com.osler.app.ui.theme.LocalDockInset
import com.osler.app.ui.theme.LocalOsler
import com.osler.app.ui.theme.glowBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Style
import androidx.compose.ui.graphics.compositeOver
import com.osler.app.data.ProgressStore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.data.CatalogRow
import com.osler.app.data.PackCatalog
import com.osler.app.data.PackKind
import com.osler.app.data.PackStore
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Home: resume card, progress, study shortcuts and the packs you are furthest into. */
@Composable
fun ShelfScreen(
    onOpenPack: (CatalogRow) -> Unit,
    onImport: () -> Unit,
    onResume: (String) -> Unit,
    onReview: () -> Unit,
    onFlashcards: () -> Unit,
    onQBank: () -> Unit = {},
    onQotd: (QotdLaunch) -> Unit = {},
    onQotdReport: () -> Unit = {},
    onOpenQotd: () -> Unit = {},
    onDoctordle: () -> Unit = {},
    onAi: () -> Unit = {},
) {
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { com.osler.app.data.AppLog.d("Shelf", "Home screen opened") }
    // The catalog is cached after the first scan, so returning home never re-measures every pack.
    val loaded by produceState<HomeData?>(null) {
        value = withContext(Dispatchers.IO) {
            val rows = PackCatalog.rows(context)
            val progress = ProgressStore(context)
            val store = PackStore(context)
            HomeData(
                rows = rows,
                last = progress.last(),
                toRedo = rows.filter { it.kind == PackKind.QBank }.sumOf { progress.activeIncorrect(it.pack.folderName).size },
                icons = rows.associate { it.pack.folderName to store.iconFile(it.pack) },
            )
        }
    }
    val data = loaded
    if (data == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding(), Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(34.dp), strokeWidth = 3.dp)
        }
        return
    }
    val rows = data.rows
    if (rows.isEmpty()) { EmptyShelf(onImport); return }

    val banks = rows.filter { it.kind == PackKind.QBank }
    val resume = banks.firstOrNull { it.pack.folderName == data.last } ?: banks.maxByOrNull { it.done }
    val answered = banks.sumOf { it.done }
    val total = banks.sumOf { it.total }
    val correct = banks.sumOf { it.correct }
    val cards = rows.filter { it.kind == PackKind.Flashcards }.sumOf { it.total }
    val greeting = remember { greeting() }
    val today = remember { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date()) }
    val cs = MaterialTheme.colorScheme
    val showIcons = LocalOsler.current.packIcons
    val iconOf: (CatalogRow) -> File? = { if (showIcons) data.icons[it.pack.folderName] else null }

    if (LocalOsler.current.oslerUi) {
        OslerUiHome(
            rows, banks, resume, data.last, data.toRedo, answered, total, correct, cards, greeting, today,
            onOpenPack, onImport, onResume, onReview, onFlashcards, onQBank, onQotd, onQotdReport, onOpenQotd, onDoctordle, onAi, iconOf,
        )
        return
    }
    TopLevelScreen(greeting, subtitle = today, top = { BrandBar(onImport) }) {
        if (resume != null) item { ResumeCard(resume, iconOf(resume), Modifier.stagger(0)) { onResume(resume.pack.folderName) } }
        if (total > 0) item {
            HairlineCard(Modifier.stagger(1)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val fraction = answered.toFloat() / total
                    ProgressRing(fraction, size = 72.dp, stroke = 7.dp, color = cs.primary) {
                        Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                    }
                    Row(Modifier.weight(1f)) {
                        HomeStat("Answered", "%,d".format(answered), cs.onSurface, Modifier.weight(1f))
                        HomeStat("Correct", if (answered == 0) "–" else "${correct * 100 / answered}%", cs.primary, Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().stagger(2), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeTile(Icons.Rounded.Replay, "Review", if (data.toRedo == 0) "Nothing to redo" else "${data.toRedo} to redo", Modifier.weight(1f), onReview)
                HomeTile(Icons.Rounded.Style, "Flashcards", if (cards == 0) "No decks yet" else "%,d cards".format(cards), Modifier.weight(1f), onFlashcards)
            }
        }
        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            val store = remember { com.osler.app.data.SettingsStore(context) }
            val settings by store.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
            if (settings.qotdEnabled) Box(Modifier.padding(horizontal = 24.dp)) { QotdCard(onStart = onQotd, onReport = onQotdReport) }
        }
        item { SectionHeader("Continue", Modifier.padding(top = 8.dp)) }
        items2(rows.sortedByDescending { it.done }.take(4)) { i, p ->
            ShelfCard(p, iconOf(p), Modifier.stagger(i + 3)) { onOpenPack(p) }
        }
    }
}

/** Osler UI Home: hero with Resume, today tiles and editable sections. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun OslerUiHome(
    rows: List<CatalogRow>, banks: List<CatalogRow>, resume: CatalogRow?, last: String?, toRedo: Int,
    answered: Int, total: Int, correct: Int, cards: Int, greeting: String, today: String,
    onOpenPack: (CatalogRow) -> Unit, onImport: () -> Unit, onResume: (String) -> Unit,
    onReview: () -> Unit, onFlashcards: () -> Unit, onQBank: () -> Unit, onQotd: (QotdLaunch) -> Unit,
    onQotdReport: () -> Unit,
    onOpenQotd: () -> Unit = {},
    onDoctordle: () -> Unit = {},
    onAi: () -> Unit = {},
    iconOf: (CatalogRow) -> File?,
) {
    val cs = MaterialTheme.colorScheme
    val heroBanks = remember(banks, last) { (listOfNotNull(resume) + banks.filter { it !== resume }.sortedByDescending { it.done }).take(3) }
    var heroIdx by rememberSaveable { mutableIntStateOf(0) }
    val current = heroBanks.getOrNull(heroIdx.coerceIn(0, (heroBanks.size - 1).coerceAtLeast(0)))
    val context = androidx.compose.ui.platform.LocalContext.current
    val metaStore = remember { com.osler.app.data.PackMetaStore(context) }
    val families = remember(banks) { banks.map { familyOf(it.pack, metaStore.get(it.pack.folderName)) }.distinct() }
    val tints = LocalOsler.current.tints
    val settingsStore = remember { com.osler.app.data.SettingsStore(context) }
    val settings by settingsStore.settings.collectAsState(initial = com.osler.app.ui.theme.AppSettings())
    val layout = remember(settings.homeLayoutJson) { com.osler.app.data.HomeLayout.parse(settings.homeLayoutJson) }
    var showEdit by remember { androidx.compose.runtime.mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val dockInset = LocalDockInset.current
    val dockAtTop = com.osler.app.ui.theme.LocalDockTop.current
    val progressVisible = layout.firstOrNull { it.id == com.osler.app.data.HomeLayout.PROGRESS }?.visible != false
    val homeOslerDb = remember { com.osler.app.data.OslerDb(context) }
    val dbStreak = rememberDbState(settings.qotdHistoryJson, settings.qotdLastAnsweredEpochDay) {
        homeOslerDb.importLegacyQotdHistory(settings.qotdHistoryJson)
        homeOslerDb.qotdStreak(com.osler.app.data.StudyInsights.todayEpochDay())
    }
    val homeStreak = dbStreak ?: com.osler.app.data.StudyInsights.streakFromHistory(
        com.osler.app.data.StudyInsights.qotdHistory(settings).keys,
        com.osler.app.data.StudyInsights.todayEpochDay(),
    )
    val progressLine = if (progressVisible && total > 0) "%,d answered · %d%% correct · %d day streak".format(answered, if (answered == 0) 0 else (correct * 100 / answered), homeStreak) else null

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = if (dockAtTop) dockInset else 0.dp,
            bottom = if (dockAtTop) 24.dp else dockInset + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "hero") {
            HomeHero(current, greeting, today, heroBanks.size, heroIdx, { heroIdx = it }, onImport, onEdit = { showEdit = true }, progressLine = progressLine) {
                current?.let { onResume(it.pack.folderName) }
            }
        }
        layout.forEach { section ->
            if (!section.visible) return@forEach
            when (section.id) {
                com.osler.app.data.HomeLayout.TODAY -> item(key = "today") {
                    TodayRow(settings = settings, onQotd = onQotd, onQotdReport = onQotdReport, onOpenQotd = onOpenQotd, onDoctordle = onDoctordle, onAi = onAi)
                }
                com.osler.app.data.HomeLayout.PROGRESS -> { /* rendered inside hero */ }
                com.osler.app.data.HomeLayout.CATEGORIES -> item(key = "categories") {
                    Column(Modifier.padding(top = 8.dp)) {
                        Text("Categories", Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                        LazyRow(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            item { CategoryTile("Review", if (toRedo == 0) "Nothing to redo" else "${toRedo} to redo", 3, Icons.Rounded.Replay, onReview) }
                            if (cards > 0) item { CategoryTile("Flashcards", "%,d cards".format(cards), 4, Icons.Rounded.Style, onFlashcards) }
                            itemsIndexed(families) { i, name -> CategoryTile(name, null, i, Icons.Rounded.Checklist, onQBank) }
                        }
                    }
                }
                com.osler.app.data.HomeLayout.CONTINUE -> {
                    item(key = "continue_header") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text("Continue", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                            Text("View more", Modifier.clickable(onClick = onQBank).padding(vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                        }
                    }
                    item(key = "continue_row") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(rows.sortedByDescending { it.done }.take(6)) { i, r -> PosterCard(r, i, tints, iconOf(r)) { onOpenPack(r) } }
                        }
                    }
                }
            }
        }
    }

    if (showEdit) {
        EditHomeSheet(
            initial = layout,
            onDismiss = { showEdit = false },
            onSave = { next ->
                showEdit = false
                scope.launch { settingsStore.update(settings.copy(homeLayoutJson = com.osler.app.data.HomeLayout.serialize(next))) }
            }
        )
    }
}

@Composable
private fun TodayRow(
    settings: com.osler.app.ui.theme.AppSettings,
    onQotd: (QotdLaunch) -> Unit,
    onQotdReport: () -> Unit,
    onOpenQotd: () -> Unit,
    onDoctordle: () -> Unit,
    onAi: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val tints = LocalOsler.current.tints
    val context = LocalContext.current
    val today = com.osler.app.data.StudyInsights.todayEpochDay()
    val oslerDb = remember { com.osler.app.data.OslerDb(context) }
    val dbQotd = rememberDbState(today, settings.qotdHistoryJson, settings.qotdLastAnsweredEpochDay) {
        oslerDb.importLegacyQotdHistory(settings.qotdHistoryJson)
        val history = oslerDb.qotdHistoryDays()
        if (history.containsKey(today)) true to (history[today] == true) else null
    }
    val qotdAnswered = dbQotd?.first ?: com.osler.app.data.StudyInsights.isQotdAnswered(settings, today)
    val qotdCorrect = dbQotd?.second ?: settings.qotdLastCorrect
    val qotdState = if (!settings.qotdEnabled) "Off in Settings" else if (qotdAnswered) {
        if (qotdCorrect) "Done · Correct" else "Done · Incorrect"
    } else "Not attempted"
    val dbDoctordle = rememberDbState(settings.doctordleLastAnsweredEpochDay, settings.doctordleHistoryJson) {
        oslerDb.importLegacyDoctordleHistory(settings.doctordleHistoryJson)
        oslerDb.doctordleToday(today)
    }
    val doctordleGuesses = com.osler.app.data.DoctordleDaily.parseGuesses(settings.doctordleGuessesJson).size
    val doctordleAnswered = (settings.doctordleDateEpochDay == today && (settings.doctordleSolved || doctordleGuesses >= 6)) || (dbDoctordle != null)
    val doctordleSolved = (settings.doctordleDateEpochDay == today && settings.doctordleSolved) || (dbDoctordle?.solved == true)
    val doctordleState = when {
        !settings.doctordleEnabled -> "Off in Settings"
        doctordleSolved -> "Solved"
        doctordleAnswered -> "Revealed"
        settings.doctordleDateEpochDay == today && doctordleGuesses > 0 -> "$doctordleGuesses of 6 guesses"
        else -> "New case today"
    }
    Column(Modifier.padding(horizontal = 24.dp)) {
        Text("Today", Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TodayTile("Question of the day", qotdState, Icons.Rounded.Quiz, tints.bg(0), tints.fg(0), Modifier.weight(1f)) {
                onOpenQotd()
            }
            TodayTile("Doctordle", doctordleState, Icons.Rounded.Lightbulb, tints.bg(2), tints.fg(2), Modifier.weight(1f), onDoctordle)
            TodayTile("Ask AI", "Explain, quiz me", Icons.Rounded.AutoAwesome, tints.bg(4), tints.fg(4), Modifier.weight(1f), onAi)
        }
    }
}

@Composable
private fun TodayTile(title: String, state: String, icon: androidx.compose.ui.graphics.vector.ImageVector, bg: Color, fg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = modifier.height(112.dp), shape = MaterialTheme.shapes.large, color = bg, contentColor = cs.onSurface) {
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(state, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ProgressStrip(answered: Int, correct: Int, total: Int, streak: Int) {
    val cs = MaterialTheme.colorScheme
    val pct = if (answered == 0) 0 else (correct * 100 / answered)
    Text(
        "%,d answered · %d%% correct · %d day streak".format(answered, pct, streak),
        Modifier.padding(horizontal = 24.dp),
        style = MaterialTheme.typography.labelLarge,
        color = cs.onSurfaceVariant,
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun EditHomeSheet(
    initial: List<com.osler.app.data.HomeSection>,
    onDismiss: () -> Unit,
    onSave: (List<com.osler.app.data.HomeSection>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var items by remember { androidx.compose.runtime.mutableStateOf(initial.toList()) }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = cs.surfaceContainer,
        contentColor = cs.onSurface,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Edit home", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text("Show, hide, and reorder sections. Resume hero stays fixed.", Modifier.padding(top = 4.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            items.forEachIndexed { index, section ->
                val label = when (section.id) {
                    com.osler.app.data.HomeLayout.TODAY -> "Today tiles"
                    com.osler.app.data.HomeLayout.PROGRESS -> "Progress strip"
                    com.osler.app.data.HomeLayout.CATEGORIES -> "Categories"
                    com.osler.app.data.HomeLayout.CONTINUE -> "Continue"
                    else -> section.id
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Menu, contentDescription = "Reorder $label", tint = cs.onSurfaceVariant)
                    Text(label, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                    TextButton(onClick = { if (index > 0) items = items.toMutableList().also { val m = it.removeAt(index); it.add(index - 1, m) } }, enabled = index > 0) { Text("Up") }
                    TextButton(onClick = { if (index < items.lastIndex) items = items.toMutableList().also { val m = it.removeAt(index); it.add(index + 1, m) } }, enabled = index < items.lastIndex) { Text("Down") }
                    Switch(checked = section.visible, onCheckedChange = { checked -> items = items.toMutableList().also { it[index] = it[index].copy(visible = checked) } })
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Reset to default", { items = com.osler.app.data.HomeLayout.default }, height = 44.dp, filled = false)
                Spacer(Modifier.weight(1f))
                PillButton("Done", { onSave(items) }, height = 44.dp)
            }
        }
    }
}
/** Full-bleed hero: soft glow, big display title, one accent Resume pill and a dot pager. */
@Composable
private fun HomeHero(
    row: CatalogRow?, greeting: String, today: String, count: Int, index: Int, onIndex: (Int) -> Unit,
    onImport: () -> Unit, onEdit: () -> Unit = {}, progressLine: String? = null, onResume: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val x = LocalOsler.current
    Box(
        Modifier.fillMaxWidth().height(372.dp)
            .then(if (x.glass) Modifier else Modifier.glowBackdrop(cs.primary, if (x.isDark) 1f else .6f)),
    ) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Surface(Modifier.height(44.dp), shape = CircleShape, color = cs.surfaceContainerHighest) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(cs.primary))
                    Text("Osler", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(Icons.Rounded.EditNote, "Edit home", onEdit)
                RoundIconButton(Icons.Rounded.FileDownload, "Import packs", onImport)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp, vertical = 24.dp)) {
            Text("$greeting · $today", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            Text(
                row?.pack?.title ?: greeting, Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.displaySmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (row != null) {
                Text(
                    if (row.total <= 0) "No questions yet" else "${"%,d".format(row.done)} of ${"%,d".format(row.total)} answered",
                    Modifier.padding(top = 8.dp, bottom = if (progressLine == null) 18.dp else 8.dp), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant,
                )
            }
            if (progressLine != null) {
                Text(progressLine, Modifier.padding(bottom = 18.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            }
            if (row != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onResume, Modifier.height(52.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 26.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp))
                        Text("Resume", style = MaterialTheme.typography.titleMedium)
                    }
                    if (count > 1) Row(Modifier.padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(count) { i ->
                            val on = i == index
                            Box(
                                Modifier.height(9.dp).width(if (on) 30.dp else 9.dp).clip(CircleShape)
                                    .background(if (on) cs.primary else cs.onSurface.copy(alpha = .25f))
                                    .clickable { onIndex(i) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CategoryTile(name: String, meta: String?, tint: Int, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tints = LocalOsler.current.tints
    Column(
        Modifier.width(140.dp).height(if (icon != null) 98.dp else 82.dp).clip(MaterialTheme.shapes.large).background(tints.bg(tint)).clickable(onClick = onClick).padding(horizontal = 16.dp),
        Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(bottom = 6.dp).size(22.dp), tint = tints.fg(tint))
        Text(name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (meta != null) Text(meta, style = MaterialTheme.typography.bodySmall, color = tints.fg(tint), maxLines = 1)
    }
}

@Composable
private fun PosterCard(row: CatalogRow, i: Int, tints: com.osler.app.ui.theme.Tints, icon: File?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val slot = (row.pack.folderName.hashCode() and Int.MAX_VALUE) % 6
    Column(Modifier.width(224.dp).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(126.dp).clip(MaterialTheme.shapes.large).background(tints.bg(slot)), Alignment.Center) {
            if (icon == null) Icon(
                when (row.kind) { PackKind.Library -> Icons.Rounded.MenuBook; PackKind.Flashcards -> Icons.Rounded.Style; else -> Icons.Rounded.Checklist },
                null, Modifier.size(46.dp), tint = tints.fg(slot),
            )
            if (icon != null) {
                AsyncImage(
                    model = icon,
                    contentDescription = row.pack.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f)))))
            }
            if (row.total > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(fractionOf(row).coerceAtLeast(.02f)).height(5.dp).background(cs.primary))
        }
        Text(row.pack.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(shelfMeta(row), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


private data class HomeData(val rows: List<CatalogRow>, val last: String?, val toRedo: Int, val icons: Map<String, File?>)

@Composable
private fun HomeStat(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge, color = color)
    }
}

@Composable
private fun HomeTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, meta: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Icon(icon, null, tint = cs.primary)
        Text(title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Text(meta, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

/** Resume card in the MedOS style: tinted surface, bank name, one round play button. */
@Composable
private fun ResumeCard(row: CatalogRow, icon: File?, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick, modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = cs.primary.copy(alpha = .12f).compositeOver(cs.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (icon != null) {
                AsyncImage(
                    model = icon,
                    contentDescription = row.pack.title,
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.weight(1f)) {
                Text("Resume", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (row.total <= 0) "No questions yet" else "${row.done} of ${"%,d".format(row.total)} answered",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
            }
            FilledIconButton(onClick, colors = IconButtonDefaults.filledIconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary)) {
                Icon(Icons.Rounded.PlayArrow, "Resume")
            }
        }
    }
}

private fun kindName(kind: PackKind): String = when (kind) {
    PackKind.QBank -> "Question bank"
    PackKind.Flashcards -> "Flashcards"
    PackKind.Library -> "Library"
    PackKind.Other -> "Resource"
}

private fun kindIcon(kind: PackKind) = when (kind) {
    PackKind.Library -> Icons.Rounded.AutoStories
    PackKind.Flashcards -> Icons.Rounded.Style
    else -> Icons.AutoMirrored.Rounded.LibraryBooks
}

private fun fractionOf(row: CatalogRow): Float =
    if (row.total <= 0) 0f else (row.done.toFloat() / row.total).coerceIn(0f, 1f)

private fun shelfMeta(row: CatalogRow): String {
    val name = kindName(row.kind)
    return when {
        row.kind == PackKind.Library -> name
        row.kind == PackKind.Flashcards -> "$name · ${"%,d".format(row.total)} cards"
        row.total <= 0 -> name
        row.done <= 0 -> "$name · ${"%,d".format(row.total)} questions"
        else -> "$name · ${row.done} of ${"%,d".format(row.total)} answered"
    }
}

private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> "Good morning"
        hour < 17 -> "Good afternoon"
        hour < 21 -> "Good evening"
        else -> "Good night"
    }
}

private fun <T> androidx.compose.foundation.lazy.LazyListScope.items2(list: List<T>, row: @Composable (Int, T) -> Unit) =
    list.forEachIndexed { i, r -> item { row(i, r) } }

@Composable
private fun MiniStat(label: String, value: String, tone: Tone, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val fg = com.osler.app.ui.theme.LocalOsler.current.tones.of(tone)
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerLow, border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Box(Modifier.size(8.dp).background(fg, RoundedCornerShape(4.dp)))
            Text(value, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun ContinueCard(row: CatalogRow, modifier: Modifier, onResume: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // Same treatment as the QBank totals card: a soft primary wash over the surface, hairline border.
    val brush = Brush.linearGradient(listOf(cs.primary.copy(alpha = .16f), cs.primary.copy(alpha = .03f)))
    val shape = RoundedCornerShape(22.dp)
    val fraction = fractionOf(row)
    Surface(
        modifier.fillMaxWidth(),
        shape = shape,
        color = cs.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Box(Modifier.background(brush).padding(18.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (row.kind == PackKind.Library) "CONTINUE READING" else "CONTINUE STUDYING",
                        style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                    )
                    Text(row.pack.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleLarge, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            row.kind == PackKind.Library -> "Reference articles and notes"
                            row.kind == PackKind.Flashcards -> "${"%,d".format(row.total)} cards ready"
                            row.total <= 0 -> "No questions in this pack yet"
                            row.done <= 0 -> "${"%,d".format(row.total)} questions ready"
                            row.done >= row.total -> "All ${"%,d".format(row.total)} questions answered"
                            else -> "${row.done} of ${"%,d".format(row.total)} answered"
                        },
                        Modifier.padding(top = 2.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    )
                    val haptic = rememberHaptic()
                    Surface(
                        { haptic(Tick.Success); onResume() },
                        Modifier.height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = cs.primary,
                        contentColor = cs.onPrimary,
                    ) {
                        Box(Modifier.padding(horizontal = 22.dp), Alignment.Center) {
                            Text(
                                when {
                                    row.kind == PackKind.Library -> "Open"
                                    row.kind == PackKind.Flashcards -> "Review"
                                    row.done <= 0 -> "Start"
                                    else -> "Continue"
                                },
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                ProgressRing(fraction, size = 88.dp, stroke = 7.dp, color = cs.primary, track = cs.primary.copy(alpha = .14f)) {
                    Text(if (row.kind == PackKind.Library) "LIB" else "${(fraction * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ShelfCard(row: CatalogRow, icon: File?, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier, onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                AsyncImage(
                    model = icon,
                    contentDescription = row.pack.title,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop,
                )
            } else {
                InitialsChip(row.pack.title.take(2).uppercase(), Tone.Teal)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(row.pack.title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(shelfMeta(row), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(34.dp).background(cs.primaryContainer, RoundedCornerShape(12.dp)), Alignment.Center) {
                Icon(kindIcon(row.kind), null, Modifier.size(18.dp), tint = cs.onPrimaryContainer)
            }
        }
        if (row.total > 0 && row.kind != PackKind.Library) {
            ProgressHairline(fractionOf(row), Modifier.padding(top = 14.dp), height = 5.dp)
        }
    }
}

@Composable
private fun EmptyShelf(onImport: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    IconChip(Icons.AutoMirrored.Rounded.LibraryBooks, Tone.Teal, size = 68.dp, radius = 24.dp)
    Text("Your shelf is empty", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleLarge)
    Text("Import a resource pack to add questions, flashcards, notes and calculators.", Modifier.padding(top = 4.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    PillButton("Import a resource", onImport, Modifier.fillMaxWidth())
}

@Composable
private fun BrandBar(onImport: () -> Unit) = Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        BrandMark(size = 34.dp)
        Column {
            Text("Osler", style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold))
            Text("Clinical study companion", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    RoundIconButton(Icons.Rounded.FileDownload, "Import resource", onImport)
}
