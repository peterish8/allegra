package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.live.Device
import com.peterish8.luvlyrics.live.TOGETHER
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** The listener's other phones and tablets that are here now and could sound with this one. */
internal fun App.mates(): List<Device> = if (together || !account.signedIn) emptyList() else connect.view.devices.filter { !connect.isMe(it) && it.online && it.canPlay && (it.protocol >= TOGETHER || it.kind == "android") }

/**
 * The listener's own devices, sounding as one. It asks, and a tap starts them all at the same second. Two lights run between the
 * devices, each in its own time, and fall into one when the sound has.
 */
@Composable internal fun BothSheet() {
    val app = LocalApp.current; val c = app.connect; val v = c.view; val run = rememberCoroutineScope()
    val mates = app.mates(); val on = v.together.size > 1; var left by remember { mutableStateOf(emptySet<String>()) }
    var going by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }
    val song = v.now.song ?: app.player.song; val light = Glow.light(song?.art(150)); val lamp = light?.main ?: LocalLight.current.main
    val chosen = if (on) v.devices.filter { it.id in v.together && !c.isMe(it) } else mates.filter { it.id !in left }
    val names = chosen.joinToString(" and ") { it.name }; val one = on && v.inStep
    fun ask(ids: Set<String>) { if (going) return; going = true; problem = null; run.launch { try { problem = c.together(ids) } finally { going = false } } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
        SheetTitle(if (one) "Playing as one" else if (on || going) "Getting in step" else "Play on both?",
            when { mates.isEmpty() && !on -> "Open LuvLyrics on your other phone or tablet, signed in to the same account."; on -> "This device and $names"; song == null -> "Play something first."; chosen.isEmpty() -> "Choose a device."; else -> "The same song, at the same second, here and on $names." })
        InStep(chosen.firstOrNull(), if (one) 1f else 0f, on || going, lamp, light?.other ?: Color.White)
        Say(if (one) "In step" else if (on || going) "Listening for each other" else "", type(15, FontWeight.SemiBold, if (one) Ink.text else Ink.soft, align = TextAlign.Center), Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
        if (!on && mates.size > 1) for (d in mates) Toggle(d.name, if (d.protocol < TOGETHER) "Needs the newest LuvLyrics" else "Ready", d.id !in left) { left = if (it) left - d.id else left + d.id }
        if (on) LateRow()
        problem?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), 3) }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
            if (on) { Pill("Stop", Modifier.weight(1f), enabled = !going) { ask(emptySet()) }; Pill("Done", Modifier.weight(1f), true) { app.nav.show(null) } }
            else { Pill("Not now", Modifier.weight(1f)) { app.nav.show(null) }; Pill("Play on both", Modifier.weight(1f), true, enabled = song != null && chosen.isNotEmpty() && !going) { c.myId?.let { me -> ask(chosen.map { it.id }.toSet() + me) } } }
        }
    }
}

/** For what no phone can measure: how long its own speaker takes. The listener moves this device's sound until the two meet, see [com.peterish8.luvlyrics.play.Late]. */
@Composable internal fun LateRow() { val late = LocalApp.current.player.late; val ms = late.ms
    androidx.compose.runtime.DisposableEffect(late) { val stop = late.observe(); onDispose(stop) }
    Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Say("Still hear an echo?", Type.row, lines = 2); Say(if (ms == 0) "Move this device’s sound until they meet" else "This device plays ${kotlin.math.abs(ms)} ms ${if (ms > 0) "later" else "earlier"}", Type.meta, Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite }, 3) }
        IconKey(Glyph.chevron, "A little earlier") { late.change(-com.peterish8.luvlyrics.play.Late.STEP) }; IconKey(Glyph.forward, "A little later") { late.change(com.peterish8.luvlyrics.play.Late.STEP) } }
}

/** This device and the other, with a light from each running between them. [one] is 1 when they sound as one. */
@Composable private fun InStep(other: Device?, one: Float, awake: Boolean, main: Color, second: Color) {
    val moves = LocalMoves.current; val near = remember { Animatable(one) }; val ring = remember { Animatable(1f) }; var t by remember { mutableFloatStateOf(0f) }; val wide = LocalSpace.current.tablet
    LaunchedEffect(one) { if (moves.calm) { near.snapTo(one); return@LaunchedEffect }; near.animateTo(one, tween(if (one > 0) 1_100 else 400, easing = Standard)); if (one > 0) { ring.snapTo(0f); ring.animateTo(1f, tween(1_200, easing = Standard)) } }
    if (!moves.calm) LaunchedEffect(awake) { var last = 0L; while (true) withFrameNanos { if (last != 0L) t += ((it - last) / 1e9f).coerceAtMost(.05f) * if (awake) 1f else .45f; last = it } }
    val a = if (wide) Shape3.Tablet else Shape3.Phone; val b = other?.let { shapeOf(it.kind, it.name) } ?: if (wide) Shape3.Phone else Shape3.Tablet
    val path = remember { Path() }
    Box(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 10.dp).clearAndSetSemantics { }) { Canvas(Modifier.fillMaxWidth().height(112.dp)) {
        val k = near.value; val tall = size.height; val box = 104.dp.toPx().coerceAtMost(size.width * .34f); val mid = tall / 2
        fun put(what: Shape3, x: Float, lit: Color) { val h = if (what == Shape3.Phone) tall * .78f else tall * .84f; inset(x, (tall - h) / 2, size.width - x - box, (tall - h) / 2) { device(what, Ink.text, lit) } }
        val from = box * .5f; val to = size.width - box * .5f
        // A ring leaves both at the same moment: the sound has met.
        if (ring.value < 1f) for (x in listOf(from, to)) drawCircle(main, tall * (.35f + ring.value * .55f), Offset(x, mid), (1 - ring.value) * .5f, Stroke(2.dp.toPx()))
        val l = box * .92f; val r = size.width - box * .92f
        wave(path, l, r, mid, tall * .16f, t * 3.2f, lerp(main, Color.White, .25f), 1f)
        wave(path, l, r, mid, tall * (.16f - .05f * (1 - k)), t * (3.2f) + (1 - k) * (2.2f + sin(t * .8f) * .9f), lerp(second, lerp(main, Color.White, .25f), k), 1f - k * .5f)
        put(a, 0f, main); put(b, size.width - box, lerp(second, main, k))
    } }
}

/** One light from [l] to [r]: still at both ends, where the devices are, and moving between them. */
private fun DrawScope.wave(path: Path, l: Float, r: Float, mid: Float, high: Float, at: Float, color: Color, strong: Float) {
    path.rewind(); val n = 40
    for (i in 0..n) { val u = i / n.toFloat(); val y = mid + high * sin(u * PI.toFloat()) * sin(u * 3.2f * PI.toFloat() - at); val x = l + (r - l) * u; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    drawPath(path, color, strong * .16f, Stroke(11.dp.toPx(), cap = StrokeCap.Round)); drawPath(path, color, strong * .95f, Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
}

/** Two screens overlapping, the small sign for playing on both. Filled while they do. */
internal fun DrawScope.bothSign(color: Color, on: Boolean) { val u = size.width / 24f; val line = Stroke(1.8f * u); val round = androidx.compose.ui.geometry.CornerRadius(2.6f * u)
    fun screen(x: Float, y: Float, w: Float, h: Float) = drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), round, if (on) androidx.compose.ui.graphics.drawscope.Fill else line)
    screen(2.5f, 4f, 11f, 16f); screen(16.5f, 8f, 5.5f, 12f) }
