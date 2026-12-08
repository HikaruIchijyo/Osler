package com.osler.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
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
enum class TopDest(val route: String, val label: String, val icon: ImageVector) {
    Shelf("shelf", "Home", Icons.Rounded.Home),
    Library("libhome", "Library", Icons.Rounded.AutoStories),
    QBank("qbank", "Q-Bank", Icons.Rounded.Checklist),
    Tools("tools", "Tools", Icons.Rounded.Calculate),
    More("more", "More", Icons.Rounded.MoreHoriz),
}

private fun TopDest.iconFor(style: Int): ImageVector = when (this) {
    TopDest.Shelf -> AppIcons.home(style)
    TopDest.Library -> AppIcons.menuBook(style)
    TopDest.QBank -> when (style) { 3 -> AppIcons.cards(style); else -> Icons.Rounded.Checklist }
    TopDest.Tools -> AppIcons.tools(style)
    TopDest.More -> AppIcons.more(style)
}

val DockHeight = 68.dp
val DockBottomMargin = 10.dp

/**
 * Floating five-slot bar. The active slot widens into a tinted pill that carries its label;
 * the Q-Bank slot can show a count badge.
 */
@Composable
fun OslerDock(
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
        Row(Modifier.fillMaxSize().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            TopDest.entries.forEach { d ->
                DockItem(d, d == selected, onSelect, Modifier.weight(if (d == selected) 1.3f else 1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun DockItem(dest: TopDest, on: Boolean, onSelect: (TopDest) -> Unit, modifier: Modifier) {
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
