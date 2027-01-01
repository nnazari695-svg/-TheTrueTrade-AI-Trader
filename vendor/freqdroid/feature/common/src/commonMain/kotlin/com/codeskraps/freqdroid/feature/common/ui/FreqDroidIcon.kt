package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/*
 * The FreqDroid robot (the launcher icon, app/src/main/res/drawable/ic_launcher_foreground.xml)
 * as a one-colour icon for the Bots tab: the eyes and the ₿'s counters are holes rather than black
 * shapes, and the strokes and eyes are thicker so it reads at tab-bar size. iPhone's tab bar uses
 * the same paths as a template image (iosApp/iosApp/Assets.xcassets/BotsTab.imageset/BotsTab.svg);
 * change both together.
 */

internal const val ANTENNAS = "M218,76L196,36M294,76L316,36"
internal const val HEAD = "M168,155Q168,72 256,72Q344,72 344,155L344,172L168,172Z" +
    "M202,125a16,16 0,1 1,32 0a16,16 0,1 1,-32 0Z" +
    "M278,125a16,16 0,1 1,32 0a16,16 0,1 1,-32 0Z"
internal const val EARS = "M149,105A11,11 0,0 1,160 116L160,144A11,11 0,0 1,149 155A11,11 0,0 1,138 144L138,116A11,11 0,0 1,149 105Z" +
    "M363,105A11,11 0,0 1,374 116L374,144A11,11 0,0 1,363 155A11,11 0,0 1,352 144L352,116A11,11 0,0 1,363 105Z"
internal const val RING = "M256,380m-150,0a150,150 0,1 1,300 0a150,150 0,1 1,-300 0"
internal const val COIN_STEM = "M222.4,324l11.2,0l0,112l-11.2,0z" +
    "M222.4,312.8l11.2,0l0,16.8l-11.2,0z" +
    "M250.4,312.8l11.2,0l0,16.8l-11.2,0z" +
    "M222.4,430.4l11.2,0l0,16.8l-11.2,0z" +
    "M250.4,430.4l11.2,0l0,16.8l-11.2,0z"
internal const val COIN_UPPER = "M233.6,329.6L267.2,329.6Q295.2,329.6 295.2,354.8Q295.2,377.2 267.2,377.2L233.6,377.2Z" +
    "M244.8,340.8L261.6,340.8Q278.4,340.8 278.4,353.4Q278.4,366 261.6,366L244.8,366Z"
internal const val COIN_LOWER = "M233.6,377.2L272.8,377.2Q303.6,377.2 303.6,405.2Q303.6,430.4 272.8,430.4L233.6,430.4Z" +
    "M244.8,388.4L267.2,388.4Q284,388.4 284,405.2Q284,419.2 267.2,419.2L244.8,419.2Z"

/** The FreqDroid robot, one colour (tinted by `Icon`), 26 dp tall. */
val FreqDroidIcon: ImageVector by lazy {
    val black = SolidColor(Color.Black)
    ImageVector.Builder(
        name = "FreqDroid",
        defaultWidth = (26f * 340f / 526f).dp,
        defaultHeight = 26.dp,
        viewportWidth = 340f,
        viewportHeight = 526f
    ).group(translationX = -86f, translationY = -24f) {
        addPath(addPathNodes(ANTENNAS), stroke = black, strokeLineWidth = 18f, strokeLineCap = StrokeCap.Round)
        addPath(addPathNodes(HEAD), fill = black, pathFillType = PathFillType.EvenOdd)
        addPath(addPathNodes(EARS), fill = black)
        addPath(addPathNodes(RING), stroke = black, strokeLineWidth = 32f)
        addPath(addPathNodes(COIN_STEM), fill = black)
        addPath(addPathNodes(COIN_UPPER), fill = black, pathFillType = PathFillType.EvenOdd)
        addPath(addPathNodes(COIN_LOWER), fill = black, pathFillType = PathFillType.EvenOdd)
    }.build()
}
