package com.peterish8.luvlyrics.ui

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * The light in the app's glass: the mark and the side bar's icons. Each has a picture of itself with the light at a number of
 * places around it, six to a row (`.planning/luvlyrics-android/logo` makes them), and is drawn on its way from one to the next.
 * It is light alone, on black, so it is added to what lies below. Every phone can do that; a shader would leave the older ones out.
 */
internal class Glint(private val steps: Int) {
    var sheet by mutableStateOf<ImageBitmap?>(null); internal set
    /** How far round the light is, from 0 to 1. */
    var round by mutableFloatStateOf(0f); internal set
    /** Counts the times it was really drawn: a page that is kept but hidden never is. */
    var drawn = 0; private set

    /** The piece whose steps begin at [first]. */
    fun DrawScope.light(first: Int = 0, strong: Float = 1f) { drawn++; val s = sheet ?: return; val side = s.width / ROW; val at = round * steps; val i = at.toInt(); val f = at - i
        fun step(n: Int, share: Float) { val c = first + n % steps; if (share > 0f) drawImage(s, IntOffset(c % ROW * side, c / ROW * side), IntSize(side, side), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = share * strong, blendMode = BlendMode.Plus, filterQuality = FilterQuality.Medium) }
        step(i, 1 - f); step(i + 1, f) }

    companion object { private const val ROW = 6; private const val ROUND = 9_000_000_000L; internal val sheets = ConcurrentHashMap<Int, ImageBitmap>()
        /** Everything of glass is lit from the same side at the same time. */
        fun at(nanos: Long) = (nanos % ROUND).toFloat() / ROUND }
}

/** The light of [picture], going slowly round for as long as it can be seen. With less motion it stands still. */
@Composable internal fun rememberGlint(@DrawableRes picture: Int, steps: Int): Glint { val context = LocalContext.current; val calm = LocalMoves.current.calm
    val g = remember(picture) { Glint(steps).also { it.sheet = Glint.sheets[picture] } }
    LaunchedEffect(g) { if (g.sheet == null) g.sheet = withContext(Dispatchers.IO) { BitmapFactory.decodeResource(context.resources, picture)?.asImageBitmap()?.also { Glint.sheets[picture] = it } } }
    LaunchedEffect(g, calm) { if (calm) { g.round = 0f; return@LaunchedEffect }
        // While hidden it only looks now and then whether it is back.
        var seen = -1; while (true) { withInfiniteAnimationFrameNanos { g.round = Glint.at(it) }; val hidden = g.drawn == seen; seen = g.drawn; delay(if (hidden) 400 else 33) } }
    return g
}
