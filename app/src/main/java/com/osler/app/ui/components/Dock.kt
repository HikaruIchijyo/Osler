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
import com.osler.app.data.Tone
import com.osler.app.ui.theme.LocalIconStyle
import com.osler.app.ui.theme.LocalOsler

/** Every root screen. Any of them can sit in the bottom bar; the rest stay reachable from More. */
enum class TopDest(val route: String, val label: String) {
    Shelf("shelf", "Home"),
    Library("libhome", "Library"),
    QBank("qbank", "Q-Bank"),
    Tools("tools", "Tools"),
    More("more", "More"),
    Clinical("clinical", "Clinical"),
    Study("study", "Study"),
    Search("search", "Search"),
}

/** Default bar, unchanged from 1.1.x so nobody's layout moves after an update. */
val DockDefault = listOf("shelf", "libhome", "qbank", "tools", "more")

/** A bar with fewer than two slots (or only unknown routes) falls back to the default. */
const val MinDock = 2
const val MaxDock = 5

/** Resolves the saved routes against [TopDest], dropping unknown routes. Home is always included. */
fun dockDests(routes: List<String>): List<TopDest> {
    val picked = routes.mapNotNull { r -> TopDest.entries.firstOrNull { it.route == r } }.distinct()
    val withHome = if (TopDest.Shelf in picked) picked else listOf(TopDest.Shelf) + picked
    val capped = withHome.take(MaxDock)
    return if (capped.size < MinDock) DockDefault.mapNotNull { r -> TopDest.entries.firstOrNull { it.route == r } } else capped
}

fun com.osler.app.ui.theme.AppSettings.dockDests(): List<TopDest> = dockDests(dockRoutes)

/** Icon and tone for a destination shown as a row (Navigation settings), not in the bar itself. */
@Composable
fun TopDest.dockIcon(): ImageVector = iconFor(LocalIconStyle.current)

val TopDest.dockTone: Tone
    get() = when (this) {
        TopDest.Shelf -> Tone.Teal
        TopDest.Library -> Tone.Blue
        TopDest.QBank -> Tone.Violet
        TopDest.Tools -> Tone.Amber
        TopDest.More -> Tone.Green
        TopDest.Clinical -> Tone.Rose
        TopDest.Study -> Tone.Violet
        TopDest.Search -> Tone.Blue
    }

private fun TopDest.iconFor(style: Int): ImageVector = when (this) {
    TopDest.Shelf -> AppIcons.home(style)
    TopDest.Library -> AppIcons.menuBook(style)
    TopDest.QBank -> when (style) { 3 -> AppIcons.cards(style); else -> Icons.Rounded.Checklist }
    TopDest.Tools -> AppIcons.tools(style)
    TopDest.More -> AppIcons.more(style)
    TopDest.Clinical -> Icons.Rounded.MedicalInformation
    TopDest.Study -> Icons.Rounded.School
    TopDest.Search -> Icons.Rounded.Search
}

val DockHeight = 70.dp
val DockBottomMargin = 12.dp

/** Floating icon-only pill: the active destination is an accent circle, the rest are plain icons. */
@Composable
fun OslerDock(
    items: List<TopDest>,
    selected: TopDest,
    onSelect: (TopDest) -> Unit,
    modifier: Modifier = Modifier,
    atTop: Boolean = false,
) {
    val x = LocalOsler.current
    if (items.isEmpty()) return
    if (!x.oslerUi) { ClassicDock(items, selected, onSelect, modifier, atTop); return }
    val edge = if (atTop) Modifier.padding(top = DockBottomMargin) else Modifier.padding(bottom = DockBottomMargin)
    Surface(
        modifier.edgePadding(atTop).then(edge).height(64.dp),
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
            items.forEach { d -> DockItem(d, d == selected, onSelect) }
        }
    }
}

/** Status/navigation-bar padding for whichever edge the bar sits on. */
private fun Modifier.edgePadding(atTop: Boolean): Modifier =
    if (atTop) statusBarsPadding() else navigationBarsPadding()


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
    items: List<TopDest>,
    selected: TopDest,
    onSelect: (TopDest) -> Unit,
    modifier: Modifier = Modifier,
    atTop: Boolean = false,
) {
    val x = LocalOsler.current
    val edge = if (atTop) Modifier.padding(top = DockBottomMargin) else Modifier.padding(bottom = DockBottomMargin)
    Surface(
        modifier.edgePadding(atTop).padding(start = 12.dp, end = 12.dp).then(edge).height(DockHeight),
        shape = RoundedCornerShape(26.dp),
        color = x.dock,
        border = BorderStroke(1.dp, x.dockBorder),
        shadowElevation = x.dockElevation,
    ) {
        Row(Modifier.fillMaxSize().then(if (x.glass) Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .16f), androidx.compose.ui.graphics.Color.Transparent))) else Modifier).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEach { d ->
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
