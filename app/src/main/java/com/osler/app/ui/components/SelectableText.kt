package com.osler.app.ui.components

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.widget.TextView
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import com.osler.app.R
import com.osler.app.data.HighlightMark
import com.osler.app.ui.theme.Display
import com.osler.app.ui.theme.Figtree
import com.osler.app.ui.theme.Sans
import com.osler.app.ui.theme.Serif
import com.osler.app.ui.theme.fade
import com.osler.app.ui.theme.highlightColorFor

private const val ID_SEARCH = 10001
private const val ID_HIGHLIGHT = 10002

/**
 * Turn the highlight spans Osler paints into real Android spans so a native TextView renders
 * them exactly like the Compose Text it replaces.
 */
private fun AnnotatedString.toSpanned(): Spanned {
    val spannable = SpannableString(this.text)
    spanStyles.forEach { range ->
        val bg = range.item.background
        if (bg != Color.Unspecified) {
            spannable.setSpan(
                BackgroundColorSpan(bg.toArgb()),
                range.start, range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }
    return spannable
}

/**
 * Long-form selectable text backed by a native TextView, using Android's own floating selection
 * toolbar. Search and Highlight are added into that same toolbar and read the selection directly
 * from [TextView.getSelectionStart]/[TextView.getSelectionEnd]. No custom action ever copies to the
 * clipboard: Copy / Select all / Share stay Android's built-in items and are the only way text is
 * copied. This is the same pattern the sister apps use, so choosing Search or Highlight never
 * leaves the selected words on the clipboard.
 *
 * [onHighlight] receives the exact, absolute character range [start, end) that was selected, so a
 * word repeated in the text highlights the occurrence the learner actually touched.
 */
@Composable
fun OslerSelectableText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    marks: Set<HighlightMark> = emptySet(),
    maxLines: Int = Int.MAX_VALUE,
    onSearch: ((String) -> Unit)? = null,
    onHighlight: ((start: Int, end: Int) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val resolvedColor = if (color != Color.Unspecified) color else cs.onSurface
    val selectionTint = cs.primary.fade(.30f)
    val annotated = remember(text, marks, cs.primary) {
        buildAnnotatedString {
            append(text)
            marks.mapNotNull { mark -> HighlightMark.resolve(text, mark)?.let { mark to it } }
                .sortedBy { it.second.first }
                .forEach { (mark, range) ->
                    addStyle(SpanStyle(background = highlightColorFor(mark.colorId, cs.primary)), range.first, range.last + 1)
                }
        }
    }

    // The factory runs once; keep the live text and callbacks in a stable holder so recompositions
    // never leave the platform view holding a stale lambda or stale highlight marks.
    val handler = remember { SelectionHandler() }
    handler.text = text
    handler.marks = marks
    handler.search = onSearch
    handler.highlight = onHighlight
    handler.style = style
    handler.color = resolvedColor
    handler.selectionTint = selectionTint
    handler.maxLines = maxLines

    // Leaving the screen (route change, card flip) must not leave the floating toolbar hanging
    // over the next screen.
    DisposableEffect(handler) {
        onDispose {
            handler.actionMode?.let { runCatching { it.finish() } }
            handler.actionMode = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SelectionAwareTextView(ctx).apply {
                setTextIsSelectable(true)
                onSelectionListener = { _, _ -> handler.actionMode?.invalidate() }
                setCustomSelectionActionModeCallback(object : ActionMode.Callback {
                    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                        handler.actionMode = mode
                        // Android's standard Copy / Select all / Share are already in [menu]. Add
                        // our actions to that same toolbar; never replace or re-invoke Copy.
                        if (handler.search != null) menu.add(Menu.NONE, ID_SEARCH, 100, "Search")
                        if (handler.highlight != null) menu.add(Menu.NONE, ID_HIGHLIGHT, 101, "Highlight")
                        return true
                    }

                    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
                        val start = tvSelectionStart(this@apply).first
                        val end = tvSelectionStart(this@apply).second
                        menu.findItem(ID_HIGHLIGHT)?.title = if (isHighlighted(handler.text, handler.marks, start, end)) {
                            "Remove highlight"
                        } else {
                            "Highlight"
                        }
                        return true
                    }

                    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                        val (start, end) = tvSelectionStart(this@apply)
                        if (start >= end) return false
                        when (item.itemId) {
                            ID_SEARCH -> handler.search?.invoke(handler.text.substring(start, end))
                            ID_HIGHLIGHT -> handler.highlight?.invoke(start, end)
                            else -> return false // Android handles Copy / Select all / Share.
                        }
                        mode.finish()
                        return true
                    }

                    override fun onDestroyActionMode(mode: ActionMode) {
                        handler.actionMode = null
                    }
                })
            }
        },
        update = { tv ->
            if (handler.lastAnnotated != annotated) {
                tv.text = annotated.toSpanned()
                handler.lastAnnotated = annotated
            }
            if (handler.lastMaxLines != handler.maxLines) {
                tv.maxLines = handler.maxLines
                tv.ellipsize = if (handler.maxLines == Int.MAX_VALUE) null else TextUtils.TruncateAt.END
                handler.lastMaxLines = handler.maxLines
            }
            val s = handler.style
            if (s.fontSize.isSpecified && handler.lastTextSize != s.fontSize.value) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, s.fontSize.value)
                handler.lastTextSize = s.fontSize.value
            }
            if (handler.lastColor != handler.color) {
                tv.setTextColor(handler.color.toArgb())
                handler.lastColor = handler.color
            }
            val bold = (s.fontWeight?.weight ?: FontWeight.Normal.weight) >= FontWeight.Bold.weight
            val italic = s.fontStyle == FontStyle.Italic
            val family = s.fontFamily
            val faceKey = Triple(family, bold, italic)
            if (handler.lastFaceKey != faceKey) {
                val tf = typefaceFor(tv.context, family, bold, italic)
                if (tf != null) tv.typeface = tf
                handler.lastFaceKey = faceKey
            }
            val gravity = when (s.textAlign) {
                TextAlign.Center -> Gravity.CENTER
                TextAlign.End, TextAlign.Right -> Gravity.END
                else -> Gravity.START
            }
            if (handler.lastGravity != gravity) {
                tv.gravity = gravity
                handler.lastGravity = gravity
            }
            val spacing = if (s.lineHeight.isSpecified && s.fontSize.isSpecified && s.fontSize.value > 0f) {
                s.lineHeight.value / s.fontSize.value
            } else {
                1.15f
            }
            if (handler.lastLineSpacing != spacing) {
                tv.setLineSpacing(0f, spacing)
                handler.lastLineSpacing = spacing
            }
            if (handler.lastSelectionTint != handler.selectionTint) {
                tv.highlightColor = handler.selectionTint.toArgb()
                handler.lastSelectionTint = handler.selectionTint
            }
        },
    )
}

private fun tvSelectionStart(tv: TextView): Pair<Int, Int> =
    tv.selectionStart.coerceAtLeast(0) to tv.selectionEnd.coerceAtMost(tv.text?.length ?: 0)

/** The exact selected range is already a saved highlight. */
private fun isHighlighted(text: String, marks: Set<HighlightMark>, start: Int, end: Int): Boolean =
    start < end && marks.any { HighlightMark.resolve(text, it)?.let { it.first == start && it.last + 1 == end } == true }

/** Match Osler's bundled families so native selection text keeps the app's typography. */
private fun typefaceFor(context: Context, family: FontFamily?, bold: Boolean, italic: Boolean): Typeface? {
    fun font(res: Int) = runCatching { ResourcesCompat.getFont(context, res) }.getOrNull()
    return when (family) {
        Serif -> when {
            bold -> font(R.font.merriweather_bold)
            italic -> font(R.font.merriweather_italic)
            else -> font(R.font.merriweather_regular)
        }
        Sans -> font(if (bold) R.font.inter_bold else R.font.inter_regular)
        Figtree -> font(if (bold) R.font.figtree_semibold else R.font.figtree_regular)
        Display -> font(R.font.bricolage_bold)
        FontFamily.Serif -> Typeface.SERIF
        FontFamily.SansSerif -> Typeface.SANS_SERIF
        FontFamily.Monospace -> Typeface.MONOSPACE
        else -> null
    }
}

/** Stable holder for the live text, callbacks and ActionMode captured by the native view. */
private class SelectionHandler {
    var text: String = ""
    var marks: Set<HighlightMark> = emptySet()
    var search: ((String) -> Unit)? = null
    var highlight: ((Int, Int) -> Unit)? = null
    var style: TextStyle = TextStyle.Default
    var color: Color = Color.Unspecified
    var selectionTint: Color = Color.Unspecified
    var maxLines: Int = Int.MAX_VALUE
    var actionMode: ActionMode? = null
    var lastAnnotated: AnnotatedString? = null
    var lastMaxLines = -1
    var lastTextSize = -1f
    var lastColor: Color? = null
    var lastFaceKey: Triple<FontFamily?, Boolean, Boolean>? = null
    var lastGravity = -1
    var lastLineSpacing = -1f
    var lastSelectionTint: Color? = null
}

/** TextView that reports selection moves so the toolbar can refresh "Remove highlight". */
private class SelectionAwareTextView(ctx: Context) : TextView(ctx) {
    var onSelectionListener: ((Int, Int) -> Unit)? = null

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        onSelectionListener?.invoke(selStart, selEnd)
    }
}
