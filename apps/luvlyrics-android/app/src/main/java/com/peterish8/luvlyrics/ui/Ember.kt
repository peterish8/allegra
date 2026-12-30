package com.peterish8.luvlyrics.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song

/** Light that burns in from the edges of a card, in the cover's own colours: nearly white at the rim, then its colour, then its second one. */
private const val EMBER = """
uniform float2 size; uniform float r; uniform float t; uniform float b; uniform float3 near; uniform float3 far;
half4 main(float2 p) {
  float2 c = p - size * .5; float2 q = abs(c) - size * .5 + r; float d = -(min(max(q.x, q.y), 0.) + length(max(q, 0.)) - r);
  float a = atan(c.y, c.x); float wave = sin(a * 3. + t * .8) * .5 + sin(a * 5. - t * 1.1) * .3 + sin(a * 2. + t * .37) * .4;
  float w = min(size.x, size.y) * (.080 + .028 * wave) * (.55 + .45 * b); float e = exp(-max(d, 0.) / w); float hot = exp(-max(d, 0.) / (w * .26));
  float3 col = mix(far, near, smoothstep(.12, .7, e)); col = mix(col, min(near * 1.25 + .28, float3(1.)), hot * .85); float al = clamp(e * 1.12, 0., 1.) * min(b, 1.1);
  return half4(half3(col * al), half(al));
}"""
@RequiresApi(33) private class Ember { val shader = RuntimeShader(EMBER); val brush = ShaderBrush(shader) }
@RequiresApi(33) private fun DrawScope.burn(e: Ember, l: Glow.Light, corner: Float, t: Float, b: Float) { val s = e.shader; s.setFloatUniform("b", b); s.setFloatUniform("size", size.width, size.height); s.setFloatUniform("r", corner); s.setFloatUniform("t", t); s.setFloatUniform("near", l.main.red, l.main.green, l.main.blue); s.setFloatUniform("far", l.other.red, l.other.green, l.other.blue); drawRect(e.brush) }

/** It moves only while music plays, and rests with the song. Phones without shaders get the same edge standing still. */
@Composable fun Modifier.ember(room: RoomLight, corner: Dp, alive: Boolean): Modifier {
    val new = Build.VERSION.SDK_INT >= 33; val e = remember { if (new) Ember() else null }; var t by remember { mutableFloatStateOf(0f) }
    if (alive && new) LaunchedEffect(Unit) { var last = 0L; while (true) withFrameNanos { if (last != 0L) t += ((it - last) / 1e9f).coerceAtMost(.05f); last = it } }
    return drawWithContent { drawContent(); val light = room.now ?: RoomLight.Plain; val b = room.breath; val c = corner.toPx(); if (e != null && Build.VERSION.SDK_INT >= 33) drawRoundRect(lerp(light.main, Color.White, .3f), cornerRadius = CornerRadius(c), style = Stroke(3.dp.toPx()), alpha = .5f * b.coerceAtMost(1.1f)); if (e != null && Build.VERSION.SDK_INT >= 33) burn(e, light, c, t, b) else for (i in 19 downTo 0) { val far = i / 19f; val w = (3 + far * far * 62).dp.toPx(); drawRoundRect(lerp(lerp(light.main, Color.White, .55f * (1 - far) * (1 - far)), light.other, far * .5f), cornerRadius = CornerRadius(c), style = Stroke(w), alpha = (.045f + .30f * (1 - far) * (1 - far)) * b.coerceAtMost(1.1f)) } }
}

/** The dark foot of a picture that carries white words. Deep enough for a white cover: 4.5 to 1 from where the words begin. */
private val Under = Brush.verticalGradient(.22f to Color.Transparent, .40f to Color.Black.copy(alpha = .10f), .54f to Color.Black.copy(alpha = .32f), .68f to Color.Black.copy(alpha = .58f), .84f to Color.Black.copy(alpha = .76f), 1f to Color.Black.copy(alpha = .86f))

/** Songs as pictures: one large beside two small, then the other way round. */
@Composable fun Mosaic(songs: List<Song>, from: String) { val wide = LocalConfiguration.current.screenWidthDp.coerceAtMost(520).dp; val big = wide * .56f; val gap = 10.dp; val small = (big - gap) / 2
    LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(gap)) { val groups = songs.chunked(3).filter { it.size == 3 }
        items(groups.flatMapIndexed { i, g -> if (i % 2 == 0) listOf(g.take(1), g.drop(1)) else listOf(g.take(2), g.drop(2)) }, { it.first().ref }) { g -> if (g.size == 1) Tile(g[0], big, songs, from) else Column(verticalArrangement = Arrangement.spacedBy(gap)) { for (s in g) Tile(s, small, songs, from) } } }
}
/** The places of the mosaic while today's songs are on their way: hair lines, with the room's light going over them from left to right. */
@Composable fun MosaicPlaces(what: String) { val wide = LocalConfiguration.current.screenWidthDp.coerceAtMost(520).dp; val big = wide * .56f; val gap = 10.dp; val room = LocalLight.current; val calm = LocalMoves.current.calm; val t = remember { Animatable(0f) }; val said = remember { Animatable(0f) }
    LaunchedEffect(calm) { if (!calm) t.animateTo(1f, infiniteRepeatable(tween(1_700, easing = LinearEasing))) }; LaunchedEffect(Unit) { delay(1_200); said.animateTo(1f, tween(400)) }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        Box(Modifier.fillMaxWidth().height(big).drawBehind { val b = big.toPx(); val g = gap.toPx(); val s = (b - g) / 2; val c = lerp(room.main, Color.White, .35f); val at = size.width * (t.value * 1.8f - .4f); var x = Gap.gutter.toPx()
            fun place(o: Offset, side: Float, r: Float) { val near = if (calm) .4f else (1 - kotlin.math.abs(at - (o.x + side / 2)) / (size.width * .4f)).coerceIn(0f, 1f); drawRoundRect(c, o, Size(side, side), CornerRadius(r), Stroke(1.dp.toPx()), .09f + .32f * near * near) }
            for (i in 0..3) if (i % 2 == 0) { place(Offset(x, 0f), b, 30.dp.toPx()); x += b + g } else { place(Offset(x, 0f), s, 22.dp.toPx()); place(Offset(x, s + g), s, 22.dp.toPx()); x += s + g } })
        Say(what, Type.meta, Modifier.padding(start = Gap.gutter, top = 14.dp).graphicsLayer { alpha = said.value }) } }
@Composable private fun Tile(s: Song, size: Dp, songs: List<Song>, from: String) { val app = LocalApp.current; val spot = remember { Spot() }; val large = size > 160.dp; val corner = if (large) 30.dp else 22.dp
    Box(Modifier.size(size).press("${s.name}, ${s.by}", RoundedCornerShape(corner), hold = { app.nav.show(Sheet.SongMenu(s)) }, holdName = "More") { Flight.go(s.art(500), spot); app.player.play(songs, songs.indexOf(s), from) }) {
        Cover(s.art(500), size, Modifier.spot(spot), corner); Box(Modifier.fillMaxSize().drawBehind { drawRect(Under) })
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = if (large) 18.dp else 12.dp, vertical = if (large) 16.dp else 10.dp)) { Say(s.name, type(if (large) 18 else 13, FontWeight.Bold), lines = roomy()); if (large) Say(s.by, type(13, color = Color.White.copy(alpha = .8f))) } } }
