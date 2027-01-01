package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * FreqDroid's app icon (the robot over the ₿ coin on teal), drawn from the launcher icon's vector
 * (`app/src/main/res/drawable/ic_launcher_foreground.xml`, background `#006C88`) as an adaptive
 * icon shows it: the middle two thirds, rounded.
 */
@Composable
fun FreqDroidLogo(size: Dp, modifier: Modifier = Modifier) {
    val logo = remember { freqDroidLogo() }
    Image(logo, contentDescription = "FreqDroid", modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.22f)))
}

/** The launcher icon's background. */
private val LogoTile = Color(0xFF006C88)

private fun freqDroidLogo(): ImageVector {
    // The adaptive icon's 512 x 580 viewport, cropped to what a launcher shows (72 of 108 dp).
    val cropX = 512f / 6f
    val cropY = 580f / 6f
    val mark = SolidColor(Color.White)
    val tile = SolidColor(LogoTile)
    return ImageVector.Builder(
        name = "FreqDroidLogo",
        defaultWidth = 96.dp,
        defaultHeight = 96.dp,
        viewportWidth = 512f - 2 * cropX,
        viewportHeight = 580f - 2 * cropY
    ).apply {
        addPath(addPathNodes("M-200,-200h1000v1000h-1000z"), fill = tile)
        group(translationX = -cropX, translationY = -cropY) {
            group(scaleX = 0.4325517f, scaleY = 0.49f, translationX = 145.26675f, translationY = 147.9f) {
                fun fill(d: String, color: SolidColor) { addPath(addPathNodes(d), fill = color) }
                fun stroke(d: String, width: Float, round: Boolean) {
                    addPath(
                        addPathNodes(d), stroke = mark, strokeLineWidth = width,
                        strokeLineCap = if (round) StrokeCap.Round else StrokeCap.Butt
                    )
                }
                stroke("M218,72L198,38", 8f, round = true)
                stroke("M294,72L314,38", 8f, round = true)
                fill("M168,155Q168,72 256,72Q344,72 344,155L344,172L168,172Z", mark)
                fill("M218,125m-11,0a11,11 0,1 1,22 0a11,11 0,1 1,-22 0", tile)
                fill("M294,125m-11,0a11,11 0,1 1,22 0a11,11 0,1 1,-22 0", tile)
                fill("M149,105L149,105A11,11 0,0 1,160 116L160,144A11,11 0,0 1,149 155L149,155A11,11 0,0 1,138 144L138,116A11,11 0,0 1,149 105z", mark)
                fill("M363,105L363,105A11,11 0,0 1,374 116L374,144A11,11 0,0 1,363 155L363,155A11,11 0,0 1,352 144L352,116A11,11 0,0 1,363 105z", mark)
                stroke("M256,380m-150,0a150,150 0,1 1,300 0a150,150 0,1 1,-300 0", 18f, round = false)
                fill("M222.4,324l11.2,0l0,112l-11.2,0z", mark)
                fill("M222.4,312.8l11.2,0l0,16.8l-11.2,0z", mark)
                fill("M250.4,312.8l11.2,0l0,16.8l-11.2,0z", mark)
                fill("M222.4,430.4l11.2,0l0,16.8l-11.2,0z", mark)
                fill("M250.4,430.4l11.2,0l0,16.8l-11.2,0z", mark)
                fill("M233.6,329.6L267.2,329.6Q295.2,329.6 295.2,354.8Q295.2,377.2 267.2,377.2L233.6,377.2Z", mark)
                fill("M233.6,377.2L272.8,377.2Q303.6,377.2 303.6,405.2Q303.6,430.4 272.8,430.4L233.6,430.4Z", mark)
                fill("M244.8,340.8L261.6,340.8Q278.4,340.8 278.4,353.4Q278.4,366 261.6,366L244.8,366Z", tile)
                fill("M244.8,388.4L267.2,388.4Q284,388.4 284,405.2Q284,419.2 267.2,419.2L244.8,419.2Z", tile)
            }
        }
    }.build()
}
