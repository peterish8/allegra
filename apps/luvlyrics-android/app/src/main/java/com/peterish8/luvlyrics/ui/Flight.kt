package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize

/** Where a cover is on the screen, asked only at the moment it is touched. */
class Spot { private var at: LayoutCoordinates? = null
    internal fun put(c: LayoutCoordinates) { at = c }
    /** Null once it has scrolled away: then nothing flies. */
    fun rect(): Rect? = at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }?.takeIf { it.width > 0 && it.height > 0 } }
fun Modifier.spot(s: Spot) = onPlaced(s::put)

/** The way a touched song takes to the player. Whatever list it was in, its cover is the one that lands there. */
object Flight { class Trip(val url: String, val from: Rect); var trip by mutableStateOf<Trip?>(null); internal set
    fun go(url: String, spot: Spot) { if (url.isNotEmpty()) spot.rect()?.let { trip = Trip(url, it) } } }

/** Draws the cover that is on its way to [to], the mini player's own. It is one small picture and moves without laying anything out. */
@Composable fun InFlight(to: () -> Rect) {
    val calm = LocalMoves.current.calm; val t = Flight.trip ?: return; val k = remember(t) { Animatable(0f) }; val size = with(LocalDensity.current) { 48.dp.toPx() }
    LaunchedEffect(t) { if (!calm) k.animateTo(1f, tween(380, easing = Morph)); if (Flight.trip === t) Flight.trip = null }
    if (!calm) Box(Modifier.graphicsLayer { val r = StageMath.mix(t.from, to(), k.value); transformOrigin = TransformOrigin(0f, 0f); scaleX = r.width / size; scaleY = r.height / size; translationX = r.left; translationY = r.top; alpha = ((1 - k.value) * 6f).coerceIn(0f, 1f) }) { Cover(t.url, 48.dp) }
}
