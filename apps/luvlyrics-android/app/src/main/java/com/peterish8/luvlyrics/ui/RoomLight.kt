package com.peterish8.luvlyrics.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** The light belongs to the entire destination, including the fixed header, outside the scrolling content. */
@Composable internal fun Modifier.roomLight(top: Color, side: Color): Modifier {
    val calm = LocalMoves.current.calm
    val spec = if (calm) snap<Color>() else tween<Color>(RoomLight.TURN)
    val sky = animateColorAsState(top, spec, label = "Room sky")
    val edge = animateColorAsState(side, spec, label = "Cover reflection")
    return drawWithCache {
        val w = size.width
        val h = size.height
        val a = sky.value
        val b = edge.value
        val halo = Brush.radialGradient(
            listOf(a.copy(alpha = a.alpha * .50f), Color.Transparent),
            center = Offset(.30f * w, -.04f * h), radius = h * .78f)
        val reflection = Brush.radialGradient(
            listOf(b.copy(alpha = b.alpha * .25f), Color.Transparent),
            center = Offset(w, h * .36f), radius = h * .60f)
        onDrawBehind {
            if (a.alpha > 0f) drawRect(halo)
            if (b.alpha > 0f) drawRect(reflection)
        }
    }
}
