package com.osler.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.osler.app.data.HighlightMark
import com.osler.app.ui.theme.fade
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Body text that renders anchored [marks] and, while [editing], lets the learner mark an exact
 * selection: long-press and drag to sweep a range, tap a word to mark it, or tap a highlight to
 * remove it. [onMarks] receives the complete new set of marks for the text.
 *
 * Shared by the article reader and the quiz stem so both behave the same. [style] carries the
 * screen's own typography; the hint line is the only chrome the component adds.
 */
@Composable
fun HighlightableText(
    text: String,
    marks: Set<HighlightMark>,
    editing: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onMarks: (Set<HighlightMark>) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val resolved = remember(text, marks) {
        marks.mapNotNull { mark -> HighlightMark.resolve(text, mark)?.let { mark to it } }
            .sortedBy { it.second.first }
    }
    val saved = remember(resolved) { mergeRanges(resolved.map { it.second }) }
    val tint = cs.primary.fade(.28f)
    val previewTint = cs.primary.fade(.16f)
    val haptic = rememberHaptic()

    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    var preview by remember(text) { mutableStateOf<IntRange?>(null) }

    val styled = remember(text, saved, preview) {
        buildAnnotatedString {
            append(text)
            saved.forEach { addStyle(SpanStyle(background = tint), it.first, it.last + 1) }
            preview?.takeIf { !it.isEmpty() }?.let { addStyle(SpanStyle(background = previewTint), it.first, it.last + 1) }
        }
    }

    Column(modifier) {
        Text(
            styled,
            style = style,
            color = cs.onSurface,
            onTextLayout = { layout = it },
            modifier = Modifier.pointerInput(text, editing, marks) {
                if (!editing) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.isConsumed) return@awaitEachGesture
                    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        waitForUpOrCancellation()
                    }
                    if (up != null) {
                        tapMarks(text, layout, down.position, marks)?.let(onMarks)
                        return@awaitEachGesture
                    }
                    val held = currentEvent.changes.firstOrNull { it.id == down.id }
                    if (held == null || !held.pressed || held.isConsumed) return@awaitEachGesture
                    haptic(Tick.Select)
                    val layoutNow = layout
                    val anchorOffset = offsetAt(text, layoutNow, down.position) ?: return@awaitEachGesture
                    val anchorWord = wordAt(text, anchorOffset)
                    val anchorStart = anchorWord?.first ?: anchorOffset
                    val anchorEnd = (anchorWord?.last ?: anchorOffset) + 1
                    preview = anchorStart until anchorEnd
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        val offset = offsetAt(text, layoutNow, change.position)
                        if (offset != null) {
                            val word = wordAt(text, offset)
                            preview = if (word == null) {
                                anchorStart until anchorEnd
                            } else {
                                minOf(anchorStart, word.first) until maxOf(anchorEnd, word.last + 1)
                            }
                        }
                        if (!change.pressed) break
                    }
                    preview?.let { selection -> addMark(text, marks, selection)?.let(onMarks) }
                    preview = null
                }
            },
        )
        if (editing) {
            Text(
                "Long-press and drag to select; tap a word to mark it, a highlight to remove it.",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = cs.primary,
            )
        }
    }
}

/** Sorted, non-overlapping ranges so adjacent marks read as one continuous bar. */
private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
    val out = mutableListOf<IntRange>()
    ranges.sortedBy { it.first }.forEach { r ->
        if (r.isEmpty()) return@forEach
        val last = out.lastOrNull()
        if (last != null && r.first <= last.last + 1) {
            out[out.lastIndex] = last.first..maxOf(last.last, r.last)
        } else {
            out += r
        }
    }
    return out
}

private fun offsetAt(text: String, layout: TextLayoutResult?, position: Offset): Int? {
    if (text.isEmpty() || layout == null) return null
    return layout.getOffsetForPosition(position).coerceIn(0, text.length - 1)
}

private fun isWordChar(c: Char): Boolean =
    c.isLetterOrDigit() || c == '\'' || c == '’' || c == '-' || c == '_'

/** The word around [offset], searching a short distance over punctuation. */
private fun wordAt(text: String, offset: Int): IntRange? {
    if (text.isEmpty()) return null
    val o = offset.coerceIn(0, text.length - 1)
    var i = o
    if (!isWordChar(text[i])) {
        val left = (o downTo (o - 40).coerceAtLeast(0)).firstOrNull { isWordChar(text[it]) }
        val right = (o..(o + 40).coerceAtMost(text.length - 1)).firstOrNull { isWordChar(text[it]) }
        i = when {
            left == null && right == null -> return null
            left == null -> right!!
            right == null -> left
            o - left <= right - o -> left
            else -> right
        }
    }
    var start = i
    while (start > 0 && isWordChar(text[start - 1])) start--
    var end = i + 1
    while (end < text.length && isWordChar(text[end])) end++
    return start until end
}

private fun sentenceAt(text: String, offset: Int): IntRange? =
    Regex("[^.!?\\n]+[.!?]*").findAll(text).firstOrNull { offset in it.range }?.range

/** A tap inside a mark removes that mark; otherwise it marks the word under the finger. */
private fun tapMarks(
    text: String,
    layout: TextLayoutResult?,
    position: Offset,
    marks: Set<HighlightMark>,
): Set<HighlightMark>? {
    val offset = offsetAt(text, layout, position) ?: return null
    val hit = marks.firstOrNull { mark -> HighlightMark.resolve(text, mark)?.let { offset in it } == true }
    if (hit != null) return marks - hit
    val range = wordAt(text, offset) ?: sentenceAt(text, offset) ?: return null
    return addMark(text, marks, range)
}

/** Adds [range] as one mark, merging any marks it overlaps into the same highlighted span. */
private fun addMark(text: String, marks: Set<HighlightMark>, range: IntRange): Set<HighlightMark>? {
    if (range.isEmpty()) return null
    val clipped = range.first.coerceIn(0, text.length - 1)..range.last.coerceIn(0, text.length - 1)
    val overlapping = marks.filter { mark ->
        HighlightMark.resolve(text, mark)?.let { it.first <= clipped.last && clipped.first <= it.last } == true
    }
    val starts = overlapping.mapNotNull { HighlightMark.resolve(text, it)?.first }
    val ends = overlapping.mapNotNull { HighlightMark.resolve(text, it)?.last }
    val start = minOf(clipped.first, starts.minOrNull() ?: clipped.first)
    val end = maxOf(clipped.last, ends.maxOrNull() ?: clipped.last)
    if (text.substring(start, end + 1).isBlank()) return null
    return (marks - overlapping.toSet()) + HighlightMark.anchor(text, start, end + 1)
}
