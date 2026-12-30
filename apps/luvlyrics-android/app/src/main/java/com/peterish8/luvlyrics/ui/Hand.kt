package com.peterish8.luvlyrics.ui

import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * A playlist as a hand of cards: its own cover in front, and up to six songs behind it. The front one is the picture that was
 * touched to come here; once it has landed the others spread out from under it. Scrolling closes the hand again ([shut], 0 to 1).
 * Touching a card plays from that song.
 */
@Composable fun Hand(page: String, art: String, first: String, songs: List<Song>, side: Dp, shut: () -> Float, modifier: Modifier = Modifier, play: (Song) -> Unit) {
    val behind = remember(songs, art) { songs.filter { it.art(500).isNotEmpty() && it.art(500) != art }.distinctBy { it.art(500) }.take(6) }; val moves = LocalMoves.current; val corner = side * .13f; val playing = LocalApp.current.player.song?.ref
    var been by rememberSaveable(page) { mutableStateOf(false) }; val open = remember { Animatable(if (been) 1f else 0f) }
    LaunchedEffect(behind.isNotEmpty()) { if (behind.isNotEmpty() && !been) { if (moves.calm) open.snapTo(1f) else { delay(200); open.animateTo(1f, spring(.66f, 150f)) }; been = true } }
    // With an uneven number behind it the hand would lean to one side, so the whole of it moves back to the middle.
    val odd = behind.size % 2 == 1; Box(modifier.fillMaxWidth().height(side).graphicsLayer { if (odd) translationX = -side.toPx() * .13f * open.value * (1 - shut()) }, Alignment.Center) {
        // The card that plays stands a little out of the hand.
        for (i in behind.indices.reversed()) { val s = behind[i]; val spot = remember { Spot() }; val up by animateFloatAsState(if (playing == s.ref) 1f else 0f, moves.settle(), label = "up"); val off = (i / 2 + 1) * if (i % 2 == 0) 1 else -1; val far = abs(off)
            // Closed they are not there at all: the front one is still on its way, and a card waiting in its place would be another picture.
            Box(Modifier.graphicsLayer { val k = open.value * (1 - shut()); val px = side.toPx(); alpha = (open.value * 9f).coerceIn(0f, 1f); rotationZ = off * 9.5f * k; translationX = off * px * .285f * k; translationY = (far * far * .032f * k - up * .11f * k) * px; val z = 1 - .075f * far; scaleX = z; scaleY = z }
                .press("Play from ${s.name}, ${s.by}", RoundedCornerShape(corner)) { if (playing != s.ref) Flight.go(s.art(500), spot); play(s) }) { Cover(s.art(500), side, Modifier.spot(spot), corner); Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .16f * far))) } }
        // The front cover stands off the others by its own shadow.
        Box(Modifier.drawBehind { for (n in 1..14) { val g = n * 2.dp.toPx(); drawRoundRect(Color.Black, androidx.compose.ui.geometry.Offset(-g, -g * .5f), androidx.compose.ui.geometry.Size(size.width + 2 * g, size.height + 2 * g), androidx.compose.ui.geometry.CornerRadius(corner.toPx() + g), alpha = .055f) } }
            .then(if (songs.isEmpty()) Modifier else Modifier.press("Play", RoundedCornerShape(corner)) { play(songs.first()) })) { Cover(art, side, Modifier.lands(page), corner, first = first) }
    }
}

/** Where the cards of a hand will lie, in hair lines, while nobody knows yet which they are. */
@Composable fun HandPlaces(side: Dp, modifier: Modifier) { val room = LocalLight.current; val calm = LocalMoves.current.calm; val t = remember { Animatable(0f) }
    LaunchedEffect(calm) { if (!calm) t.animateTo(1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1_500, easing = androidx.compose.animation.core.LinearEasing))) }
    Box(modifier.fillMaxWidth().height(side).drawBehind { val px = side.toPx(); val c = androidx.compose.ui.graphics.lerp(room.main, Color.White, .35f); val r = androidx.compose.ui.geometry.CornerRadius(px * .13f); val line = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()); val lit = if (calm) .3f else kotlin.math.sin(t.value * Math.PI.toFloat()).let { it * it }
        for (off in listOf(-2, 2, -1, 1, 0)) { val far = abs(off); val z = 1 - .075f * far; val at = androidx.compose.ui.geometry.Offset((size.width - px) / 2, 0f); val whole = androidx.compose.ui.geometry.Size(px, px)
            withTransform({ translate(off * px * .285f, far * far * px * .032f); rotate(off * 9.5f, at + androidx.compose.ui.geometry.Offset(px / 2, px / 2)); scale(z, z, at + androidx.compose.ui.geometry.Offset(px / 2, px / 2)) }) { drawRoundRect(Color.Black, at, whole, r); drawRoundRect(c, at, whole, r, line, alpha = (.10f + .22f * lit) / (1 + far * .8f)) } } }) }
