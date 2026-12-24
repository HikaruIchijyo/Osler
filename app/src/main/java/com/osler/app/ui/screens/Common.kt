package com.osler.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import com.osler.app.ui.components.OslerIcons as Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.osler.app.ui.components.RoundIconButton
import com.osler.app.ui.theme.LocalDockInset
import com.osler.app.ui.theme.LocalDockTop

/**
 * Primary-screen scaffold: statusbar padding, 24dp margins, dock padding on whichever edge the
 * bar sits (bottom by default, top when the user moves it there).
 */
@Composable
fun TopLevelScreen(title: String, subtitle: String? = null, eyebrow: String? = null, top: (@Composable () -> Unit)? = null, trailing: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    val dockAtTop = LocalDockTop.current
    val dockInset = LocalDockInset.current
    val hasDock = dockInset > 0.dp
    // With the bar at the bottom the inset already covers the gesture area; hidden or top bars
    // need the navigation-bar padding themselves.
    val edge = when {
        dockAtTop -> Modifier.navigationBarsPadding()
        hasDock -> Modifier.statusBarsPadding()
        else -> Modifier.statusBarsPadding().navigationBarsPadding()
    }
    SelectionContainer {
        LazyColumn(
            Modifier.fillMaxSize().then(edge),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = (if (dockAtTop) dockInset else 0.dp) + 24.dp,
                bottom = (if (dockAtTop) 0.dp else dockInset) + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (top != null) item { top() }
            item {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Top) {
                    Column {
                        if (eyebrow != null) Text(eyebrow.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    trailing()
                }
            }
            content()
        }
    }
}

/** Body text for long-form reading, sized by the Reader text-size setting. */
@Composable
fun readerBody(): androidx.compose.ui.text.TextStyle {
    val size = com.osler.app.ui.theme.LocalOsler.current.readerTextSize
    val family = com.osler.app.ui.theme.LocalContentFont.current
    val base = MaterialTheme.typography.bodyMedium.let { if (family != null) it.copy(fontFamily = family) else it }
    return when (size) {
        2 -> base.copy(fontSize = 18.sp, lineHeight = 27.sp)
        1 -> base.copy(fontSize = 16.sp, lineHeight = 24.sp)
        else -> base
    }
}

/** Secondary-screen top bar. No dock on these screens. */
@Composable
fun BackBar(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    if (com.osler.app.ui.theme.LocalOsler.current.oslerUi) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
            SelectionContainer(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            trailing()
        }
        return
    }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        RoundIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack, outlined = false)
        SelectionContainer(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

@Composable private fun Box44(content: @Composable () -> Unit) = Box(Modifier.size(44.dp), Alignment.Center) { content() }
