package com.draftniga.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp


object Icn {
    private fun icon(
        name: String,
        path: String,
        cap: StrokeCap = StrokeCap.Square,
        join: StrokeJoin = StrokeJoin.Miter,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.75f,
        strokeLineCap = cap,
        strokeLineJoin = join,
    ).build()

    val Add = icon("add", "M12 5V19M5 12H19")
    val Close = icon("close", "M6 6L18 18M18 6L6 18")
    val Back = icon("back", "M15 5L8 12L15 19")
    val ChevronDown = icon("chevronDown", "M6 9L12 15L18 9")
    val Check = icon("check", "M5 12.5L10 17.5L19 7")
    val More = icon("more", "M12 5.5V5.6M12 12V12.1M12 18.4V18.5", cap = StrokeCap.Round)
    val Search = icon("search", "M10.5 4.5A6 6 0 1 0 10.5 16.5A6 6 0 1 0 10.5 4.5M15 15L20 20")
    val Share = icon("share", "M12 15V3M8 7L12 3L16 7M5 13V19H19V13")
    val External = icon("external", "M14 4H20V10M20 4L11 13M18 14V19H5V6H10")
    val Undo = icon("undo", "M8 6L3.5 10.5L8 15M3.5 10.5H14.5A5 5 0 0 1 19.5 15.5V19")
    val Redo = icon("redo", "M16 6L20.5 10.5L16 15M20.5 10.5H9.5A5 5 0 0 0 4.5 15.5V19")
    val Reset = icon("reset", "M5 9A8 8 0 1 1 4.5 15.5M5 4V9H10")
    val Overlay = icon("overlay", "M4 5H20V19H4ZM13 5V19M7 9H10M7 12H10")
    val OffMeta = icon("offmeta", "M12 3L14.6 9.4L21 12L14.6 14.6L12 21L9.4 14.6L3 12L9.4 9.4Z")
}
