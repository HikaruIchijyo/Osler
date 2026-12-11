package com.osler.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.ui.theme.LocalIconStyle
import com.osler.app.ui.theme.LocalOsler

/** The five top-level destinations. Library has its own route so it never clashes with `library/{folder}`. */
enum class TopDest(val route: String, val label: String) {
    Shelf("shelf", "Home"),
    Library("libhome", "Library"),
    QBank("qbank", "Q-Bank"),
    Tools("tools", "Tools"),
    More("more", "More"),
}

private fun TopDest.iconFor(style: Int): ImageVector = when (this) {
    TopDest.Shelf -> AppIcons.home(style)
    TopDest.Library -> AppIcons.menuBook(style)
    TopDest.QBank -> when (style) { 3 -> AppIcons.cards(style); else -> Icons.Rounded.Checklist }
    TopDest.Tools -> AppIcons.tools(style)
    TopDest.More -> AppIcons.more(style)
}

val DockHeight = 70.dp
val DockBottomMargin = 12.dp

/** Floating icon-only pill: the active destination is an accent circle, the rest are plain icons. */
@Composable
fun OslerDock(
    selected: TopDest,
    onSelect: (TopDest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val x = LocalOsler.current
    if (!x.stream) { ClassicDock(selected, onSelect, modifier); return }
    Surface(
        modifier.navigationBarsPadding().padding(bottom = DockBottomMargin).height(64.dp),
        shape = androidx.compose.foundation.shape.CircleShape,
        color = x.dock,
        border = BorderStroke(1.dp, x.dockBorder),
        shadowElevation = x.dockElevation,
    ) {
        Row(
            Modifier.then(if (x.glass) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .16f), androidx.compose.ui.graphics.Color.Transparent))) else Modifier).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TopDest.entries.forEach { d -> DockItem(d, d == selected, onSelect) }
        }
    }
}

@Composable
private fun DockItem(dest: TopDest, on: Boolean, onSelect: (TopDest) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tint = if (on) cs.onPrimary else cs.onSurface
    val bg by animateColorAsState(if (on) cs.primary else Color.Transparent, label = "dock-bg")
    val style = LocalIconStyle.current
    Box(
        Modifier.size(50.dp).clip(androidx.compose.foundation.shape.CircleShape).background(bg).tap(Role.Tab, Tick.Dock) { onSelect(dest) },
        Alignment.Center,
    ) {
        Icon(dest.iconFor(style), dest.label, Modifier.size(24.dp), tint = tint)
    }
}


/**
 * Floating five-slot bar. The active slot widens into a tinted pill that carries its label;
 * the Q-Bank slot can show a count badge.
 */
@Composable
private fun ClassicDock(
    selected: TopDest,
    onSelect: (TopDest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val x = LocalOsler.current
    Surface(
        modifier.navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = DockBottomMargin).height(DockHeight),
        shape = RoundedCornerShape(26.dp),
        color = x.dock,
        border = BorderStroke(1.dp, x.dockBorder),
        shadowElevation = x.dockElevation,
    ) {
        Row(Modifier.fillMaxSize().then(if (x.glass) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .16f), androidx.compose.ui.graphics.Color.Transparent))) else Modifier).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            TopDest.entries.forEach { d ->
                ClassicDockItem(d, d == selected, onSelect, Modifier.weight(if (d == selected) 1.3f else 1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun ClassicDockItem(dest: TopDest, on: Boolean, onSelect: (TopDest) -> Unit, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val tint = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant
    val bg by animateColorAsState(if (on) cs.primaryContainer else Color.Transparent, label = "dock-bg")
    val style = LocalIconStyle.current
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(bg).tap(Role.Tab, Tick.Dock) { onSelect(dest) },
        Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            CompositionLocalProviderTint(tint) {
                Icon(dest.iconFor(style), dest.label, Modifier.size(24.dp))
            }
            Text(dest.label, color = tint, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        }
    }
}

@Composable
private fun CompositionLocalProviderTint(tint: Color, content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides tint, content = content)
