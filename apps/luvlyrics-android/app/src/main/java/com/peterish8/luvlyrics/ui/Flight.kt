package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.sin

/** Where a cover is on the screen, asked only at the moment it is touched. */
class Spot { private var at: LayoutCoordinates? = null
    internal fun put(c: LayoutCoordinates) { at = c }
    /** Null once it has scrolled away: then nothing flies. */
    fun rect(): Rect? = at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }?.takeIf { it.width > 0 && it.height > 0 } }
fun Modifier.spot(s: Spot) = onPlaced(s::put)

/**
 * What travels over the whole app. Three things can be sent, all from the [Spot] that was touched:
 *  - [go]: a cover to the mini player, which catches it. The room's light turns when it lands.
 *  - [fly]: a cover to another place, such as the playlist it was put in or the message about it ([note]).
 *  - [light]: a short light, to the mini player or to a place of your own. For "liked", "kept", "added".
 * With less motion nothing travels, and what would have caught it lights up instead.
 */
object Flight {
    class Trip(val url: String, val from: Rect, val to: (() -> Rect?)?) { val down = CompletableDeferred<Unit>() }
    class Ray(val from: Offset, val to: (() -> Rect?)?, val tint: Color?)
    internal val trips = mutableStateListOf<Trip>(); internal val rays = mutableStateListOf<Ray>()
    /** The cover in the message that is up, for things that fly to it. */
    val note = Spot()
    /** The mini player's own cover while it is there to catch something. The room keeps it. */
    internal var mini: () -> Rect? = { null }
    /** The cover of the side player on a wide tablet, where that stands in for the mini player. */
    internal var side: Rect? = null
    /** What the mini player does when it catches: how far it gives, and the light that runs over it (1 to 0). */
    internal val give = Animatable(0f); internal val lit = Animatable(0f)

    fun go(url: String, spot: Spot) { val r = spot.rect(); if (url.isNotEmpty() && r != null) { trips.removeAll { it.to == null }; trips.add(Trip(url, r, null)) } }
    fun fly(url: String, from: Rect?, to: Spot) { if (url.isNotEmpty() && from != null) trips.add(Trip(url, from) { to.rect() }) }
    fun light(from: Spot, to: Spot? = null, tint: Color? = null) { from.rect()?.let { light(it.center, to, tint) } }
    fun light(from: Offset, to: Spot? = null, tint: Color? = null) { rays.add(Ray(from, to?.let { t -> { t.rect() } }, tint)) }
    /** Waits for a cover that is on its way to the mini player. True when one landed, so the picture is already there. */
    suspend fun landed(): Boolean { val t = trips.lastOrNull { it.to == null } ?: return false; withTimeoutOrNull(900) { t.down.await() }; return true }

    /** Where a thrown cover is at [t]: it keeps going sideways and falls faster and faster, so it has weight. */
    fun way(a: Rect, b: Rect, t: Float): Rect { val x = Morph.transform(t); val fall = if (b.top > a.top) t * t * (1.9f - .9f * t) else Morph.transform(t); val s = Standard.transform(t)
        val w = LightMath.mix(a.width, b.width, s); val h = LightMath.mix(a.height, b.height, s); val c = Offset(LightMath.mix(a.center.x, b.center.x, x), LightMath.mix(a.center.y, b.center.y, fall)); return Rect(Offset(c.x - w / 2, c.y - h / 2), Size(w, h)) }
    /** A light bends on its way, to the side it has more room on. */
    fun bend(a: Offset, b: Offset, t: Float): Offset { val side = if (a.x > b.x) 1f else -1f; val m = Offset((a.x + b.x) / 2 + side * (b - a).getDistance() * .16f, a.y + (b.y - a.y) * .28f); val u = 1 - t; return a * (u * u) + m * (2 * u * t) + b * (t * t) }
    /** Caught: a small dip that springs back, and a light over the card. */
    internal suspend fun catch(weight: Float, calm: Boolean) = kotlinx.coroutines.coroutineScope { launch { lit.snapTo(1f); lit.animateTo(0f, tween(620, easing = Standard)) }; if (!calm) give.animateTo(0f, spring(.42f, 520f), weight) }
}

/** Draws what is on its way, over everything and without laying anything out. Nothing here can be touched. */
@Composable fun Overhead(foot: Dp) {
    val app = LocalApp.current; val calm = LocalMoves.current.calm; val d = LocalDensity.current; val room = LocalLight.current; val box = remember { Spot() }
    val space = LocalSpace.current
    SideEffect { Flight.mini = { if (space.panel > 0.dp) Flight.side?.takeIf { app.nav.deck == Deck.Closed } else box.rect()?.takeIf { app.nav.deck == Deck.Closed }?.let { b -> with(d) { val s = Gap.cover.toPx(); Rect(Offset((space.miniStart + 8.dp).toPx(), b.bottom - (foot + space.bar + 8.dp).toPx() - (Gap.mini.toPx() + s) / 2), Size(s, s)) } } } }
    fun land(weight: Float) { app.scope.launch(app.uiClock) { Flight.catch(weight, calm) } }
    Box(Modifier.fillMaxSize().spot(box)) {
        for (t in Flight.trips) key(t) { Thrown(t, calm) { land(260f) } }
        for (r in Flight.rays) key(r) { Sent(r, calm, room) { land(130f) } }
    }
}
@Composable private fun Thrown(t: Flight.Trip, calm: Boolean, land: () -> Unit) { val k = remember { Animatable(0f) }; val size = with(LocalDensity.current) { 48.dp.toPx() }
    LaunchedEffect(Unit) { try { if (!calm) k.animateTo(1f, tween(430, easing = LinearEasing)); t.down.complete(Unit); if (t.to == null) land(); withFrameNanos { }; withFrameNanos { } } finally { t.down.complete(Unit); Flight.trips.remove(t) } }
    if (!calm) Box(Modifier.graphicsLayer { val to = (t.to ?: Flight.mini)() ?: Flight.mini() ?: t.from; val r = Flight.way(t.from, to, k.value); transformOrigin = TransformOrigin(0f, 0f); val s = r.width / size; scaleX = s; scaleY = s; translationX = r.left; translationY = r.top }
        .graphicsLayer { rotationZ = sin(PI.toFloat() * k.value) * if (t.from.center.x > size * 4) 9f else -9f }
        .drawBehind { val a = sin(PI.toFloat() * k.value); for (n in 1..6) { val g = n * 1.4.dp.toPx(); drawRoundRect(Color.Black, Offset(-g, g * .6f), Size(this.size.width + 2 * g, this.size.height + 2 * g), CornerRadius(12.dp.toPx() + g), alpha = .10f * a) } }) { Cover(t.url, 48.dp) }
}

@Composable private fun Sent(r: Flight.Ray, calm: Boolean, room: RoomLight, land: () -> Unit) { val k = remember { Animatable(0f) }
    LaunchedEffect(Unit) { try { if (!calm) k.animateTo(1f, tween(if ((r.to ?: Flight.mini)() == null) 420 else 520, easing = LinearEasing)); if (r.to == null && Flight.mini() != null) land() } finally { Flight.rays.remove(r) } }
    if (!calm) Box(Modifier.fillMaxSize().drawBehind { val c = lerp(r.tint ?: room.main, Color.White, .35f); val to = (r.to ?: Flight.mini)()?.center; val t = k.value
        // It gathers and opens where the finger was, and only then leaves.
        val burst = (t / .5f).coerceIn(0f, 1f); if (burst < 1f) glowing(r.from, (10 + 34 * burst).dp.toPx(), c, (1 - burst) * .8f)
        if (to == null) return@drawBehind
        for (i in 11 downTo 0) { val at = ((t - .06f) / .94f - i * .022f).coerceIn(0f, 1f); val e = at * at * (3 - 2 * at); if (at <= 0f && i > 0) continue
            val s = 1 - i / 12f; glowing(Flight.bend(r.from, to, e), (5 + 15 * s * (.6f + .4f * sin(PI.toFloat() * at))).dp.toPx(), if (i == 0) lerp(c, Color.White, .5f) else c, (.10f + .5f * s * s) * (at * 8).coerceAtMost(1f)) }
    })
}
private fun DrawScope.glowing(at: Offset, r: Float, c: Color, a: Float) { if (a > 0f) drawCircle(Brush.radialGradient(0f to c.copy(alpha = a), .35f to c.copy(alpha = a * .45f), 1f to Color.Transparent, center = at, radius = r), r, at, blendMode = BlendMode.Plus) }

/** The light that runs over the mini player from its cover when it caught something. [y] is the middle of the card. */
fun DrawScope.caught(at: Offset, wide: Float) { val k = Flight.lit.value; if (k <= 0f) return; val r = wide * (.25f + .95f * (1 - k))
    drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = .30f * k * k), .7f to Color.White.copy(alpha = .16f * k), 1f to Color.Transparent, center = at, radius = r), r, at, blendMode = BlendMode.Plus) }
