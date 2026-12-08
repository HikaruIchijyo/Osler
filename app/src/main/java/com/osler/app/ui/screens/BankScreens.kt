package com.osler.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osler.app.data.BankGroup
import com.osler.app.data.PackStore
import com.osler.app.data.SubBank
import com.osler.app.data.Tone
import com.osler.app.data.of
import com.osler.app.ui.components.*

/** Level 1 — Banks list. Each row is a parent bank (USMLE, AMBOSS, …). */
@Composable
fun QBankScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val packs = remember { PackStore(context).installedPacks() }
    val groups = remember(packs) {
        if (packs.isNotEmpty()) packs.map { BankGroup(it.title.take(2).uppercase(), it.title, Tone.Teal, listOf(SubBank(it.id, it.title, 0, 0f))) }
        else emptyList()
    }
    if (groups.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            BackBar("QBank", onBack)
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 52.dp, radius = 18.dp)
                Text("No question banks", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text("Import a resource pack to add question banks.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        BackBar("QBank", onBack, "${groups.size} banks · ${groups.sumOf { it.total }} questions")
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(groups) { i, g -> BankRow(g, { onOpen(g.subs.first().id) }, Modifier.stagger(i)) }
        }
    }
}

@Composable
private fun BankRow(group: BankGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    HairlineCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoAvatar(group.initials, group.tone, 48.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(group.name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text("${group.subs.size} banks · ${group.total} questions", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = cs.onSurfaceVariant)
        }
    }
}

/** Level 2 — Sub-banks inside a parent bank. */
@Composable
fun SubBankScreen(groupId: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val packs = remember { PackStore(context).installedPacks() }
    val group = remember(packs, groupId) {
        val match = packs.find { it.id == groupId }
        if (match != null) BankGroup(match.title.take(2).uppercase(), match.title, Tone.Teal, listOf(SubBank(match.id, match.title, 0, 0f)))
        else null
    }
    if (group == null) {
        Column(Modifier.fillMaxSize()) { BackBar("Bank", onBack); Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Bank not found", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        return
    }
    Column(Modifier.fillMaxSize()) {
        BackBar(group.name, onBack, "${group.subs.size} banks")
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(group.subs) { i, s -> SubBankRow(s, { onOpen(s.id) }, Modifier.stagger(i)) }
        }
    }
}

@Composable
private fun SubBankRow(sub: SubBank, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme; val t = LocalOsler.current.tones
    val track = if (LocalOsler.current.isDark) t.track else cs.surfaceVariant
    HairlineCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(sub.name, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text("${sub.questions}", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator({ sub.progress }, Modifier.fillMaxWidth().height(5.dp), color = t.teal, trackColor = track)
        Text(if (sub.questions > 0) "${(sub.progress * 100).toInt()}% complete" else "No questions yet", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

/** Level 3 — Subjects inside a sub-bank + Start solving. */
@Composable
fun SubjectsScreen(subId: String, onBack: () -> Unit, onStart: () -> Unit) {
    val context = LocalContext.current
    val packs = remember { PackStore(context).installedPacks() }
    val sub = remember(packs, subId) {
        val match = packs.find { it.id == subId }
        if (match != null) SubBank(match.id, match.title, 0, 0f) else SubBank(subId, "Question bank", 0, 0f)
    }
    val subjects = remember { emptyList<com.osler.app.data.Subject>() }
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 0.dp, bottom = 110.dp)) {
            item { BackBar(sub.name, onBack) }
            if (subjects.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        IconChip(Icons.AutoMirrored.Rounded.MenuBook, Tone.Teal, size = 52.dp, radius = 18.dp)
                        Text("No subjects available", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                        Text("This pack doesn't include question subjects yet.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
