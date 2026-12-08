package com.osler.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Bolt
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.ui.theme.LocalOsler

enum class TopDest(val route: String, val label: String, val icon: ImageVector) {
    Shelf("shelf", "Shelf", Icons.AutoMirrored.Rounded.LibraryBooks),
    QBank("qbank", "QBank", Icons.Rounded.Checklist),
    Tools("tools", "Tools", Icons.Rounded.Calculate),
    Settings("settings", "Settings", Icons.Rounded.Tune),
}

val DockHeight = 74.dp
val DockBottomMargin = 12.dp

/**
 * Floating tab bar over the app content: four destinations with a raised primary action in the
 * middle. The bar stays square-ish with generous rounded corners and lifts above the content.
 */
@Composable
fun OslerDock(
    selected: TopDest,
    badges: Map<TopDest, Int>,
    onSelect: (TopDest) -> Unit,
    onQuickStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val x = LocalOsler.current; val cs = MaterialTheme.colorScheme
    Surface(
        modifier.navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = DockBottomMargin).height(DockHeight),
        shape = RoundedCornerShape(28.dp),
        color = x.dock.copy(alpha = .97f),
        border = BorderStroke(1.dp, x.dockBorder),
        shadowElevation = maxOf(x.dockElevation, 12.dp),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            DockItem(TopDest.Shelf, selected, badges[TopDest.Shelf], onSelect, Modifier.weight(1f))
            DockItem(TopDest.QBank, selected, badges[TopDest.QBank], onSelect, Modifier.weight(1f))
            Box(Modifier.weight(1f), Alignment.Center) {
                val haptic = rememberHaptic()
                Surface(
                    { haptic(Tick.Success); onQuickStart() },
                    Modifier.size(54.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = cs.primary,
                    contentColor = cs.onPrimary,
                ) {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Icon(Icons.Rounded.Bolt, "Start questions", Modifier.size(26.dp))
                    }
                }
            }
            DockItem(TopDest.Tools, selected, badges[TopDest.Tools], onSelect, Modifier.weight(1f))
            DockItem(TopDest.Settings, selected, badges[TopDest.Settings], onSelect, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DockItem(dest: TopDest, selected: TopDest, badge: Int?, onSelect: (TopDest) -> Unit, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val on = dest == selected
    val tint = if (on) cs.primary else cs.onSurfaceVariant
    val shape = RoundedCornerShape(15.dp)
    Column(
        modifier.clip(shape).tap(Role.Tab, Tick.Dock) { onSelect(dest) }.padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.height(31.dp).width(52.dp).clip(shape).background(if (on) cs.primaryContainer else androidx.compose.ui.graphics.Color.Transparent),
            Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides tint) {
                if (badge != null) BadgedBox({ Badge { Text("$badge") } }) { Icon(dest.icon, null, Modifier.size(22.dp)) }
                else Icon(dest.icon, null, Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            dest.label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
