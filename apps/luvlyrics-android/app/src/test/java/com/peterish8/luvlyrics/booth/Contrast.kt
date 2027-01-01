package com.peterish8.luvlyrics.booth

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.max
import kotlin.math.min

/** How well words can be read on the picture that is really behind them. */
object Contrast {
    fun ratio(a: Color, b: Color): Float { val x = a.luminance(); val y = b.luminance(); return (max(x, y) + .05f) / (min(x, y) + .05f) }
    /** What these words need: 3 when they are large, 4.5 otherwise. */
    fun needed(t: TextLayoutResult): Float { val size = t.layoutInput.style.fontSize.value; return if (size >= 24 || (size >= 18.6f && (t.layoutInput.style.fontWeight?.weight ?: 400) >= 700)) 3f else 4.5f }
    /**
     * The ratio in the worst tenth of what surrounds the words in [box]. A line of type leaves its own box free above and below,
     * so the pixels along those two edges are the ground it stands on.
     */
    fun behind(shot: Bitmap, box: Rect, t: TextLayoutResult): Float? {
        val c = t.layoutInput.style.color.takeIf { it.isSpecified } ?: return null; val l = max(0, box.left.toInt()); val r = min(shot.width - 1, box.right.toInt()); val rows = listOf(box.top.toInt(), box.top.toInt() + 1, box.bottom.toInt() - 1, box.bottom.toInt() - 2).filter { it in 0 until shot.height }
        if (r - l < 8 || rows.isEmpty()) return null
        // Words that are covered by something else, or not drawn yet, are nobody's problem: some of their colour has to be there.
        var ink = 0; var seen = 0; for (y in max(0, box.top.toInt()) until min(shot.height, box.bottom.toInt()) step 3) for (x in l..r step 3) { seen++; val p = Color(shot.getPixel(x, y)); if (kotlin.math.abs(p.red - c.red) + kotlin.math.abs(p.green - c.green) + kotlin.math.abs(p.blue - c.blue) < .35f * 2 - c.alpha * .35f) ink++ }
        if (ink * 60 < seen) return null
        val all = rows.flatMap { y -> (l..r step 3).map { x -> val g = Color(shot.getPixel(x, y)); ratio(c.compositeOver(g), g) } }.sorted(); return all[all.size / 10]
    }
}
