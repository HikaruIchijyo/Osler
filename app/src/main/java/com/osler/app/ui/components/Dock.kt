package com.osler.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.osler.app.ui.theme.LocalOsler

enum class TopDest(val route: String, val label: String, val icon: ImageVector) {
    Shelf("shelf", "Shelf", Icons.AutoMirrored.Rounded.LibraryBooks),
    QBank("qbank", "QBank", Icons.Rounded.Checklist),
    Tools("tools", "Tools", Icons.Rounded.Calculate),
    Settings("settings", "Settings", Icons.Rounded.Tune),
}

val DockHeight = 64.dp
val DockBottomMargin = 16.dp

/** Floating pill dock. Only composed on the four top-level destinations. */
@Composable
fun OslerDock(selected: TopDest, badges: Map<TopDest, Int>, onSelect: (TopDest) -> Unit, modifier: Modifier = Modifier) {
    val x = LocalOsler.current; val cs = MaterialTheme.colorScheme
    Surface(modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = DockBottomMargin).height(DockHeight),
        shape = RoundedCornerShape(28.dp), color = x.dock, border = BorderStroke(1.dp, x.dockBorder), shadowElevation = x.dockElevation) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), Arrangement.SpaceAround, Alignment.CenterVertically) {
            TopDest.entries.forEach { d ->
                val on = d == selected
                Column(Modifier.width(78.dp).height(52.dp).clip(MaterialTheme.shapes.medium).background(if (on) cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .tap(Role.Tab, Tick.Dock) { onSelect(d) }, Arrangement.Center, Alignment.CenterHorizontally) {
                    val icon = @Composable { Icon(d.icon, null, Modifier.size(24.dp)) }
                    val tint = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant
                    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides tint) {
                        val n = badges[d]
                        if (n != null) BadgedBox({ Badge { Text("$n") } }) { icon() } else icon()
                        Text(d.label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
