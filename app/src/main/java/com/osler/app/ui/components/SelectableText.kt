package com.osler.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import com.osler.app.ui.theme.fade

/**
 * Native text selection with Android's floating selection tooltip.
 * Adds Search / Highlight / Add note actions when callbacks are provided. The selection is
 * captured by copying it (the only way to read a selection here); the clipboard is restored to
 * its exact previous ClipData afterward, so using an action never leaves the clipboard changed.
 */
@Composable
fun OslerSelectionContainer(
    onSearch: ((String) -> Unit)? = null,
    onHighlight: ((String) -> Unit)? = null,
    onAddNote: ((String) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val inner = LocalTextToolbar.current
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val platformClipboard = remember(context) {
        context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    val toolbar = remember(inner, view, clipboard, onSearch, onHighlight, onAddNote, platformClipboard) {
        OslerTextToolbar(
            view = view,
            inner = inner,
            readClipboard = { clipboard.getText()?.text.orEmpty() },
            writeClipboard = { text -> clipboard.setText(androidx.compose.ui.text.AnnotatedString(text)) },
            onSearch = onSearch,
            onHighlight = onHighlight,
            onAddNote = onAddNote,
            platformClipboard = platformClipboard,
        )
    }
    // Leaving the container (route change, screen pop) must not leave the floating action mode
    // visible over the next screen.
    DisposableEffect(toolbar) {
        onDispose { toolbar.hide() }
    }
    val colors = TextSelectionColors(
        handleColor = MaterialTheme.colorScheme.primary,
        backgroundColor = MaterialTheme.colorScheme.primary.fade(0.30f),
    )
    CompositionLocalProvider(LocalTextToolbar provides toolbar, LocalTextSelectionColors provides colors) {
        SelectionContainer(content = content)
    }
}

private fun ClipData?.firstItemText(context: android.content.Context): String =
    if (this != null && itemCount > 0) getItemAt(0).coerceToText(context).toString() else ""

private class OslerTextToolbar(
    private val view: View,
    private val inner: TextToolbar,
    private val readClipboard: () -> String,
    private val writeClipboard: (String) -> Unit,
    private val onSearch: ((String) -> Unit)?,
    private val onHighlight: ((String) -> Unit)?,
    private val onAddNote: ((String) -> Unit)?,
    private val platformClipboard: ClipboardManager?,
) : TextToolbar {
    /** The floating ActionMode this toolbar started, so it can be finished on hide/destroy. */
    private var actionMode: ActionMode? = null

    override val status: TextToolbarStatus get() = inner.status
    override fun hide() {
        inner.hide()
        finishActionMode()
    }

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        fun captureSelection(): String {
            // Remember the exact previous ClipData, copy the selection through, then restore it.
            val cm = platformClipboard
            val previous = cm?.primaryClip
            val previousText = previous.firstItemText(view.context)
            onCopyRequested?.invoke()
            val selected = cm?.primaryClip.firstItemText(view.context)
                .takeIf { it.isNotBlank() }
                ?: readClipboard().ifBlank { previousText }
            if (cm != null) {
                view.post {
                    runCatching {
                        if (previous != null) {
                            cm.setPrimaryClip(previous)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            cm.clearPrimaryClip()
                        } else {
                            cm.setPrimaryClip(ClipData.newPlainText("", ""))
                        }
                    }
                }
            }
            return selected
        }
        val callback = object : ActionMode.Callback2() {
            override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                onCopyRequested?.let { menu.add(Menu.NONE, ID_COPY, 0, android.R.string.copy) }
                onSelectAllRequested?.let { menu.add(Menu.NONE, ID_SELECT_ALL, 1, android.R.string.selectAll) }
                onSearch?.let { menu.add(Menu.NONE, ID_SEARCH, 2, "Search") }
                onHighlight?.let { menu.add(Menu.NONE, ID_HIGHLIGHT, 3, "Highlight") }
                onAddNote?.let { menu.add(Menu.NONE, ID_NOTE, 4, "Add note") }
                onCutRequested?.let { menu.add(Menu.NONE, ID_CUT, 5, android.R.string.cut) }
                onPasteRequested?.let { menu.add(Menu.NONE, ID_PASTE, 6, android.R.string.paste) }
                return true
            }
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                val handled = when (item.itemId) {
                    ID_COPY -> { onCopyRequested?.invoke(); true }
                    ID_SELECT_ALL -> { onSelectAllRequested?.invoke(); true }
                    ID_CUT -> { onCutRequested?.invoke(); true }
                    ID_PASTE -> { onPasteRequested?.invoke(); true }
                    ID_SEARCH -> { val t = captureSelection(); if (t.isNotBlank()) onSearch?.invoke(t); true }
                    ID_HIGHLIGHT -> { val t = captureSelection(); if (t.isNotBlank()) onHighlight?.invoke(t); true }
                    ID_NOTE -> { val t = captureSelection(); if (t.isNotBlank()) onAddNote?.invoke(t); true }
                    else -> false
                }
                if (handled) mode.finish()
                return handled
            }
            override fun onDestroyActionMode(mode: ActionMode) {
                actionMode = null
            }
            override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
                outRect.set(rect.left.toInt(), rect.top.toInt(), rect.right.toInt(), rect.bottom.toInt())
            }
        }
        val started = view.startActionMode(callback, ActionMode.TYPE_FLOATING)
        if (started != null) actionMode = started
    }

    private fun finishActionMode() {
        actionMode?.let { mode ->
            actionMode = null
            runCatching { mode.finish() }
        }
    }

    private companion object {
        const val ID_COPY = 1
        const val ID_SELECT_ALL = 2
        const val ID_SEARCH = 3
        const val ID_HIGHLIGHT = 4
        const val ID_NOTE = 5
        const val ID_CUT = 6
        const val ID_PASTE = 7
    }
}
