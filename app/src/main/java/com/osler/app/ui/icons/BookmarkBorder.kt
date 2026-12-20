package com.osler.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

public val LBookmarkBorder: ImageVector
	get() {
		if (_BookmarkBorder != null) {
			return _BookmarkBorder!!
		}
		_BookmarkBorder = ImageVector.Builder(
            name = "bookmark-border",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
			path(
    			fill = null,
    			fillAlpha = 1.0f,
    			stroke = SolidColor(Color(0xFF000000)),
    			strokeAlpha = 1.0f,
    			strokeLineWidth = 2f,
    			strokeLineCap = StrokeCap.Round,
    			strokeLineJoin = StrokeJoin.Round,
    			strokeLineMiter = 1.0f,
    			pathFillType = PathFillType.NonZero
			) {
				moveTo(7f, 4f)
				lineToRelative(10f, 0f)
				lineToRelative(0f, 17f)
				lineToRelative(-10f, 0f)
				close()
			}
		}.build()
		return _BookmarkBorder!!
	}

private var _BookmarkBorder: ImageVector? = null
