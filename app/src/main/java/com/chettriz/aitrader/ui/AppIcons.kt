package com.chettriz.aitrader.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.unit.dp

/**
 * Hand-drawn navigation/action icons (24dp grid). The project has no
 * material-icons dependency, so these vectors are drawn in code and tinted
 * by the Icon composable like normal Material icons.
 */
private fun filledIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(pathData = PathBuilder().apply(block).nodes, fill = SolidColor(Color.Black))
        .build()

private fun strokedIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = PathBuilder().apply(block).nodes,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

/** Small circle dot centred at (cx, cy) with radius r, as two arcs. */
private fun PathBuilder.dot(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, false, true, cx + r, cy)
    arcTo(r, r, 0f, false, true, cx - r, cy)
    close()
}

val HomeIcon: ImageVector = filledIcon("Home") {
    moveTo(12f, 3f)
    lineTo(21f, 12f); lineTo(18.2f, 12f); lineTo(18.2f, 21f)
    lineTo(13.2f, 21f); lineTo(13.2f, 15.5f); lineTo(10.8f, 15.5f); lineTo(10.8f, 21f)
    lineTo(5.8f, 21f); lineTo(5.8f, 12f); lineTo(3f, 12f); close()
}

val ListIcon: ImageVector = filledIcon("List") {
    moveTo(8f, 6f); horizontalLineTo(21f); verticalLineTo(8f); horizontalLineTo(8f); close()
    moveTo(8f, 11f); horizontalLineTo(21f); verticalLineTo(13f); horizontalLineTo(8f); close()
    moveTo(8f, 16f); horizontalLineTo(21f); verticalLineTo(18f); horizontalLineTo(8f); close()
    dot(5f, 7f, 1.2f)
    dot(5f, 12f, 1.2f)
    dot(5f, 17f, 1.2f)
}

val TrendIcon: ImageVector = strokedIcon("Trend") {
    moveTo(3f, 17.5f); lineTo(8.5f, 11.5f); lineTo(12.5f, 14.5f); lineTo(20f, 6.5f)
}

val TrendArrowIcon: ImageVector = ImageVector.Builder(
    name = "TrendArrow", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).addPath(
    pathData = PathBuilder().apply {
        moveTo(3f, 17.5f); lineTo(8.5f, 11.5f); lineTo(12.5f, 14.5f); lineTo(20f, 6.5f)
        moveTo(14.5f, 6f); lineTo(20.2f, 6.2f); lineTo(20f, 12f)
    }.nodes,
    stroke = SolidColor(Color.Black),
    strokeLineWidth = 2.2f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
).build()

val StarIcon: ImageVector = filledIcon("Star") {
    val pts = listOf(
        12f to 2.5f, 14.8f to 8.6f, 21.3f to 9.1f, 16.3f to 13.3f, 17.8f to 19.7f,
        12f to 16.4f, 6.2f to 19.7f, 7.7f to 13.3f, 2.7f to 9.1f, 9.2f to 8.6f,
    )
    moveTo(pts[0].first, pts[0].second)
    for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
    close()
}

val MoreIcon: ImageVector = filledIcon("More") {
    dot(5f, 12f, 2f)
    dot(12f, 12f, 2f)
    dot(19f, 12f, 2f)
}

val SettingsIcon: ImageVector = strokedIcon("Settings") {
    dot(12f, 12f, 6.5f)
    dot(12f, 12f, 3f)
    moveTo(18.5f, 12f); lineTo(21.5f, 12f)
    moveTo(16.6f, 16.6f); lineTo(18.7f, 18.7f)
    moveTo(12f, 18.5f); lineTo(12f, 21.5f)
    moveTo(7.4f, 16.6f); lineTo(5.3f, 18.7f)
    moveTo(5.5f, 12f); lineTo(2.5f, 12f)
    moveTo(7.4f, 7.4f); lineTo(5.3f, 5.3f)
    moveTo(12f, 5.5f); lineTo(12f, 2.5f)
    moveTo(16.6f, 7.4f); lineTo(18.7f, 5.3f)
}

val SearchIcon: ImageVector = strokedIcon("Search") {
    moveTo(17f, 10.5f)
    arcTo(6.5f, 6.5f, 0f, false, true, 4f, 10.5f)
    arcTo(6.5f, 6.5f, 0f, false, true, 17f, 10.5f)
    moveTo(15.2f, 15.2f); lineTo(20.5f, 20.5f)
}

val PlusIcon: ImageVector = filledIcon("Plus") {
    moveTo(11f, 5f); horizontalLineTo(13f); verticalLineTo(11f); horizontalLineTo(19f)
    verticalLineTo(13f); horizontalLineTo(13f); verticalLineTo(19f); horizontalLineTo(11f)
    verticalLineTo(13f); horizontalLineTo(5f); verticalLineTo(11f); horizontalLineTo(11f); close()
}

val TrashIcon: ImageVector = filledIcon("Trash") {
    moveTo(9f, 3f); horizontalLineTo(15f); verticalLineTo(5f); horizontalLineTo(9f); close()
    moveTo(4f, 7f); horizontalLineTo(20f); verticalLineTo(9f); horizontalLineTo(4f); close()
    moveTo(6f, 10f); horizontalLineTo(18f); lineTo(17f, 20f); horizontalLineTo(7f); close()
}

val SendIcon: ImageVector = filledIcon("Send") {
    moveTo(3.5f, 20f); verticalLineTo(14.5f)
    lineTo(10.5f, 12f); lineTo(3.5f, 9.5f); verticalLineTo(4f)
    lineTo(21f, 12f); close()
}

val BackIcon: ImageVector = filledIcon("Back") {
    moveTo(20f, 11f); horizontalLineTo(7.8f)
    lineTo(13.4f, 5.4f); lineTo(12f, 4f); lineTo(4f, 12f); lineTo(12f, 20f); lineTo(13.4f, 18.6f)
    lineTo(7.8f, 13f); horizontalLineTo(20f); close()
}

val BellIcon: ImageVector = filledIcon("Bell") {
    // clapper
    moveTo(10f, 20.8f)
    arcTo(2f, 1.3f, 0f, false, true, 14f, 20.8f)
    arcTo(2f, 1.3f, 0f, false, true, 10f, 20.8f)
    close()
    // bell body
    moveTo(18f, 16f); verticalLineTo(11f)
    curveTo(18f, 8f, 16.4f, 5.5f, 13.8f, 4.9f)
    verticalLineTo(4f)
    curveTo(13.8f, 3.2f, 13.1f, 2.5f, 12.2f, 2.5f)
    curveTo(11.3f, 2.5f, 10.6f, 3.2f, 10.6f, 4f)
    verticalLineTo(4.9f)
    curveTo(7.9f, 5.6f, 6.2f, 8f, 6.2f, 11f)
    verticalLineTo(16f); lineTo(4.5f, 18f); verticalLineTo(19.2f); horizontalLineTo(19.5f); verticalLineTo(18f); close()
}

val CloseIcon: ImageVector = filledIcon("Close") {
    moveTo(6.4f, 5f); lineTo(12f, 10.6f); lineTo(17.6f, 5f); lineTo(19f, 6.4f)
    lineTo(13.4f, 12f); lineTo(19f, 17.6f); lineTo(17.6f, 19f); lineTo(12f, 13.4f); lineTo(6.4f, 19f); lineTo(5f, 17.6f)
    lineTo(10.6f, 12f); lineTo(5f, 6.4f); close()
}
