package com.osler.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import java.util.concurrent.ConcurrentHashMap

/**
 * The two extra icon styles, ported from the user's other apps.
 *
 * - **Line** (5) is Baton's vocabulary: one 2 dp stroke on the same 24 pt grid, round caps and
 *   joins, no fills. It is drawn from the filled silhouette of whichever family the getter picked,
 *   so every Osler icon keeps the same weight (Baton only ever draws five dock icons, so its grid
 *   and stroke are reused rather than its five shapes).
 * - **Glyph** (6) is Sleeve's vocabulary: thin typographic marks (`‹`, `✓`, `✕`, `+`, `−`) as open
 *   strokes on a 24 pt grid, with Line as the fallback where no glyph exists.
 *
 * Both are pure vector work, so they cost nothing at runtime beyond a small cache.
 */
internal fun pick(name: String, line: ImageVector, base: ImageVector): ImageVector =
    when (IconStyle.current) {
        4 -> line
        5 -> baton(base)
        6 -> glyph(name) ?: baton(base)
        else -> base
    }

private val batonCache = ConcurrentHashMap<ImageVector, ImageVector>()

/** Baton's stroke: 2 dp, round cap, round join, drawn on the source's own 24 pt grid. */
internal fun baton(src: ImageVector, width: Float = 2f): ImageVector = batonCache.getOrPut(src) {
    val b = ImageVector.Builder(
        name = "${src.name}-baton",
        defaultWidth = src.defaultWidth,
        defaultHeight = src.defaultHeight,
        viewportWidth = src.viewportWidth,
        viewportHeight = src.viewportHeight,
        autoMirror = src.autoMirror,
    )
    b.rebuildAsStroke(src.root, width, "${src.name}-baton")
    b.build()
}

/**
 * Copies [group] into the builder with every fill turned into the same round stroke, keeping the
 * group transforms and clip so rotated/scaled icons stay put. Material's icons reach their shapes
 * through `ImageVector.root` (there is no flat path list), so this walks the tree.
 */
private fun ImageVector.Builder.rebuildAsStroke(group: VectorGroup, width: Float, prefix: String) {
    group.forEachIndexed { i, node ->
        when (node) {
            is VectorGroup -> {
                addGroup(
                    name = node.name,
                    rotation = node.rotation,
                    pivotX = node.pivotX,
                    pivotY = node.pivotY,
                    scaleX = node.scaleX,
                    scaleY = node.scaleY,
                    translationX = node.translationX,
                    translationY = node.translationY,
                    clipPathData = node.clipPathData,
                )
                rebuildAsStroke(node, width, "$prefix-$i")
                clearGroup()
            }
            is VectorPath -> addPath(
                pathData = node.pathData,
                pathFillType = node.pathFillType,
                name = "$prefix-$i",
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }
}

private val glyphCache = ConcurrentHashMap<String, ImageVector>()

private fun glyph(name: String): ImageVector? {
    glyphCache[name]?.let { return it }
    val d = GlyphPaths[name] ?: return null
    // Hand-authored paths: a malformed one must never take the UI down, so it falls back to Line.
    val nodes = runCatching { PathParser().parsePathString(d).toNodes() }.getOrNull() ?: return null
    val v = ImageVector.Builder(
        name = "glyph-$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = nodes,
        name = "glyph-$name",
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()
    glyphCache[name] = v
    return v
}

/**
 * Sleeve's marks. Every path is a single-stroke drawing on a 24 pt grid, open wherever a letter
 * would be open: no enclosing boxes, rounded terminals, and the marks lean on `‹  ✓  ✕  +  −`.
 */
private val GlyphPaths: Map<String, String> = mapOf(
    "Add" to "M12 5v14M5 12h14",
    "Archive" to "M4 8h16M6 8v11h12V8M9 8V5h6v3M9 12h6",
    "ArrowBack" to "M14 6l-6 6 6 6",
    "AutoAwesome" to "M12 4v4M12 16v4M4 12h4M16 12h4M7 7l2.5 2.5M14.5 14.5L17 17M17 7l-2.5 2.5M9.5 14.5L7 17",
    "AutoStories" to "M4 6h6a2 2 0 0 1 2 2v11a2 2 0 0 0 -2 -2H4zM20 6h-6a2 2 0 0 0 -2 2v11a2 2 0 0 1 2 -2h6z",
    "Bookmark" to "M7 4h10v17l-5-4-5 4z",
    "BookmarkBorder" to "M7 4h10v17l-5-4-5 4z",
    "BookmarkCheck" to "M7 4h10v17l-5-4-5 4zM9.5 10l1.8 1.8 3.2-3.2",
    "Calculate" to "M6 4h12v16H6zM9 8h6M9 12h.01M12 12h.01M15 12h.01M9 16h.01M12 16h.01M15 16h.01",
    "Chart" to "M5 20V11M12 20V5M19 20v-6",
    "Check" to "M5 13l4 4 10-10",
    "CheckCircle" to "M4 12a8 8 0 1 0 16 0 8 8 0 1 0 -16 0M8.5 12l2.5 2.5 5-5",
    "Checklist" to "M4 7l2 2 3-3M4 14l2 2 3-3M13 8h7M13 15h7",
    "ChevronLeft" to "M14 7l-5 5 5 5",
    "ChevronRight" to "M10 7l5 5-5 5",
    "Circle" to "M4 12a8 8 0 1 0 16 0 8 8 0 1 0 -16 0",
    "Close" to "M6 6l12 12M18 6L6 18",
    "Copy" to "M9 9h10v11H9zM5 15V4h10",
    "Dashboard" to "M4 4h7v7H4zM13 4h7v4h-7zM13 10h7v10h-7zM4 13h7v7H4z",
    "Delete" to "M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13M10 11v6M14 11v6",
    "DeleteOutline" to "M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13M10 11v6M14 11v6",
    "Description" to "M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6",
    "EditNote" to "M4 5h10M4 10h8M4 15h6M19 10l-7 7-3 1 1-3 7-7z",
    "ExpandLess" to "M7 14l5-5 5 5",
    "ExpandMore" to "M7 10l5 5 5-5",
    "Feather" to "M20 4c-8 1-12 6-14 14M20 4c0 8-6 12-14 14M8 14h6",
    "FileDownload" to "M12 4v11M8 11l4 4 4-4M5 19h14",
    "FilterList" to "M4 7h16M7 12h10M10 17h4",
    "Folder" to "M4 7h6l2 2h8v10H4z",
    "Help" to "M9 9a3 3 0 1 1 5 2c-1.5 1-2 1.5-2 3M12 18h.01",
    "Highlight" to "M9 14l-4 5h6M11 12l5 5 4-9-2-2-7 6z",
    "History" to "M5 12a7 7 0 1 0 7-7c-3 0-5 1-6 3M5 5v4h4M12 9v4l3 2",
    "Home" to "M4 11l8-7 8 7M6 10v10h12V10",
    "Info" to "M4 12a8 8 0 1 0 16 0 8 8 0 1 0 -16 0M12 11v6M12 8h.01",
    "Insights" to "M4 19l6-7 4 3 6-8M4 19h16",
    "KeyboardArrowRight" to "M10 7l5 5-5 5",
    "LibraryBooks" to "M4 5h5v15H4zM11 5h4v15h-4zM16 6l4-1 3 14",
    "Lightbulb" to "M12 4a5 5 0 0 1 3 9v3H9v-3a5 5 0 0 1 3-9M9 19h6M10 21h4",
    "ManageSearch" to "M11 4a5 5 0 1 0 0 10 5 5 0 1 0 0-10M15 14l5 5M8 6.5h6M8 9.5h4",
    "MedicalInformation" to "M6 4v6a4 4 0 0 0 8 0V4M6 4h2M12 4h2M14 13v3a4 4 0 0 0 8 0",
    "Medication" to "M8 4h8v16H8zM8 10h8M8 15h8",
    "Menu" to "M4 7h16M4 12h16M4 17h16",
    "MenuBook" to "M4 6h6a2 2 0 0 1 2 2v11a2 2 0 0 0 -2 -2H4zM20 6h-6a2 2 0 0 0 -2 2v11a2 2 0 0 1 2 -2h6z",
    "Monitor" to "M4 5h16v11H4zM9 20h6M12 16v4",
    "Moon" to "M15 4a8 8 0 1 0 0 15 6 6 0 0 1 0-15",
    "MoreHoriz" to "M6 12h.01M12 12h.01M18 12h.01",
    "Palette" to "M12 4a8 8 0 0 0 0 16c1.5 0 1.5-2 0-2s-2-1-2-2 1-2 2-2h2a3 3 0 0 0 3-3c0-4-3-7-5-7M8 9h.01M8 12h.01M12 7h.01",
    "PlayArrow" to "M8 5l11 7-11 7z",
    "Quiz" to "M4 12a8 8 0 1 0 16 0 8 8 0 1 0 -16 0M9.5 9.5a2.5 2.5 0 0 1 5 0c0 1.5-1.5 2-2 2.5v1M12 17h.01",
    "Remove" to "M5 12h14",
    "Replay" to "M12 5a7 7 0 1 0 7 7M12 5v4M12 5l4 3",
    "Schedule" to "M4 12a8 8 0 1 0 16 0 8 8 0 1 0 -16 0M12 8v4l3 2",
    "School" to "M3 9l9-4 9 4-9 4zM7 11v4c0 1 2 2 5 2s5-1 5-2v-4M21 9v5",
    "Search" to "M11 5a6 6 0 1 0 0 12 6 6 0 1 0 0-12M15.5 15.5L20 20",
    "Settings" to "M4 7h7M13 7h7M4 12h3M9 12h11M4 17h7M13 17h7M11 5v4M7 10v4M11 15v4",
    "Share" to "M8 12l8-5M8 12l8 5M6 9a3 3 0 1 0 0 6 3 3 0 1 0 0-6M18 4a3 3 0 1 0 0 6 3 3 0 1 0 0-6M18 14a3 3 0 1 0 0 6 3 3 0 1 0 0-6",
    "Shuffle" to "M4 7h4l8 10h4M4 17h4l8-10h4M17 4l3 3-3 3M17 14l3 3-3 3",
    "Star" to "M12 4l2.5 5 5.5.8-4 3.9 1 5.5-5-2.7-5 2.7 1-5.5-4-3.9 5.5-.8z",
    "Style" to "M12 4l8 4-8 4-8-4zM4 12l8 4 8-4M4 16l8 4 8-4",
    "Sun" to "M8 12a4 4 0 1 0 8 0 4 4 0 1 0 -8 0M12 3v2M12 19v2M3 12h2M19 12h2M6 6l1.5 1.5M16.5 16.5L18 18M18 6l-1.5 1.5M7.5 16.5L6 18",
    "TaskAlt" to "M4 12a8 8 0 1 0 16 0 8 8 0 1 0 -16 0M8 12l3 3 5-5",
    "Timelapse" to "M4 12a8 8 0 1 0 16 0 8 8 0 1 0 -16 0M12 8v4l3 2",
    "Timer" to "M6 12a6 6 0 1 0 12 0 6 6 0 1 0 -12 0M12 9v3l2 1M9 3h6M12 3v3",
    "Trophy" to "M8 4h8v4a4 4 0 0 1-8 0zM8 6H5v2a3 3 0 0 0 3 3M16 6h3v2a3 3 0 0 1-3 3M12 12v4M9 20h6M10 16h4",
    "Tune" to "M4 8h16M4 16h16M9 5v6M15 13v6",
    "Type" to "M5 6h14M12 6v13M9 19h6",
    "Upload" to "M12 20V9M8 12l4-4 4 4M5 4h14",
)
