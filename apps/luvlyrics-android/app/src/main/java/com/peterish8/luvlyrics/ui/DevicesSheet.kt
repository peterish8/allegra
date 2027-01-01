package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.live.Device
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What a device looks like. */
internal enum class Shape3 { Phone, Tablet, Computer, Browser }
/** Tablets are known by their names: the makers say Tab or Pad, and Samsung's own numbers start with SM-T or SM-X. */
private val TABLET = Regex("\\btab|pad\\b|^sm-[tx]\\d", RegexOption.IGNORE_CASE)
internal fun shapeOf(kind: String, name: String) = when {
    kind == "android" && TABLET.containsMatchIn(name) -> Shape3.Tablet
    kind == "desktop" || kind == "windows" || name.contains("windows", true) -> Shape3.Computer
    kind == "web" -> Shape3.Browser
    else -> Shape3.Phone
}

/** A device drawn in hair lines on the box it is given: a phone, a computer on its foot, or a browser's window. [lit] colours its screen. */
internal fun DrawScope.device(what: Shape3, color: Color, lit: Color? = null) {
    val w = size.width; val h = size.height; val line = Stroke(1.6.dp.toPx())
    fun screen(at: Offset, s: Size, r: Float) { val c = CornerRadius(r)
        drawRoundRect(if (lit != null) lit.copy(alpha = .30f) else Color.White.copy(alpha = .05f), at, s, c)
        if (lit != null) drawRoundRect(Brush.radialGradient(listOf(lit.copy(alpha = .55f), Color.Transparent), at + Offset(s.width / 2, s.height), s.maxDimension * .8f), at, s, c)
        drawRoundRect(color, at, s, c, line) }
    when (what) {
        Shape3.Phone -> { val wide = minOf(w, h * .52f); val at = Offset((w - wide) / 2, 0f); screen(at, Size(wide, h), wide * .2f); drawRoundRect(color, Offset(w / 2 - wide * .16f, h * .07f), Size(wide * .32f, 1.6.dp.toPx()), CornerRadius(2f)) }
        Shape3.Tablet -> { val wide = minOf(w, h * 1.38f); val high = wide / 1.38f; val at = Offset((w - wide) / 2, (h - high) / 2); screen(at, Size(wide, high), high * .11f); drawCircle(color, 1.2.dp.toPx(), at + Offset(wide * .045f, high / 2)) }
        Shape3.Computer -> { val wide = minOf(w, h * 1.45f); val x = (w - wide) / 2; screen(Offset(x, h * .04f), Size(wide, h * .72f), h * .08f)
            drawLine(color, Offset(w / 2, h * .76f), Offset(w / 2, h * .94f), 1.6.dp.toPx()); drawLine(color, Offset(w / 2 - wide * .22f, h * .95f), Offset(w / 2 + wide * .22f, h * .95f), 1.6.dp.toPx()) }
        Shape3.Browser -> { val wide = minOf(w, h * 1.45f); val x = (w - wide) / 2; screen(Offset(x, h * .08f), Size(wide, h * .84f), h * .12f)
            drawLine(color, Offset(x, h * .32f), Offset(x + wide, h * .32f), 1.2.dp.toPx()); for (i in 0..2) drawCircle(color, h * .032f, Offset(x + h * .14f + i * h * .11f, h * .20f)) }
    }
}

/** The side bar's way to Devices says what is true now. */
@Composable internal fun DevicesWay(run: () -> Unit) {
    val app = LocalApp.current; val v = app.connect.view; val far = v.far; val sound = if (far) v.now.playing else app.player.playing
    val under = if (far) "Playing on ${v.active?.name}" else if (sound) "Playing on this phone" else "Play on another phone or computer"
    SideWay(Glass.Devices, "Devices", under, run)
}

/** Two drawings side by side, for the states with nothing to choose from: how a second device looks. */
@Composable private fun Pair2(dim: Boolean = false) { val room = LocalLight.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp).heightIn(min = 96.dp).clearAndSetSemantics { }, Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.Bottom) {
            val c = if (dim) Ink.faint else Ink.soft
            Box(Modifier.size(44.dp, 84.dp).drawBehind { device(Shape3.Phone, c, if (dim) null else room.main) })
            Box(Modifier.padding(bottom = 36.dp).size(36.dp, 2.dp).drawBehind { for (i in 0..3) drawCircle(c.copy(alpha = .3f + .2f * i), 1.6.dp.toPx(), Offset(i * size.width / 3, center.y)) })
            Box(Modifier.size(100.dp, 70.dp).drawBehind { device(Shape3.Computer, c) })
        } }
}
private const val HOW_TO = "Open Allegra in a browser, or LuvLyrics on another phone, and sign in with the same account. It appears here by itself."
@Composable private fun HowTo() = Say(HOW_TO, Type.meta.copy(textAlign = TextAlign.Center), Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp), 8)

/** Where the music plays. Choosing a device moves it there from the same second, and a light travels from the one to the other. */
@Composable fun DevicesSheet() {
    val app = LocalApp.current; val c = app.connect; val v = c.view; val run = rememberCoroutineScope(); val moves = LocalMoves.current
    var moving by remember { mutableStateOf<String?>(null) }; var problem by remember { mutableStateOf<String?>(null) }
    if (!app.account.signedIn) { Column(Modifier.verticalScroll(rememberScrollState())) { SheetTitle("Devices", "Sign in to play on your other devices and control them from here."); Pair2()
        Pill("Sign in", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), true) { app.signIn() } }; return }
    val a = v.active; val gone = a != null && !v.here && !v.online
    val on = v.now.song; val playing = v.devices.firstOrNull { v.activeId == it.id && !v.idle }
    val light = Glow.light(on?.art(150)); val lamp = light?.main ?: LocalLight.current.main
    val others = v.devices.filter { it.id != playing?.id }.sortedBy { !c.isMe(it) }
    // Where the light that carries the music starts and ends.
    val spots = remember { HashMap<String, Offset>() }; val home = remember { floatArrayOf(0f, 0f) }; val travel = remember { Animatable(0f) }
    LaunchedEffect(moving, moves.calm) { if (moving != null && !moves.calm) { travel.snapTo(0f); travel.animateTo(1f, infiniteRepeatable(tween(900, easing = LinearEasing))) } else travel.snapTo(0f) }
    fun at(id: String) = Modifier.onPlaced { spots[id] = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }
    Column(Modifier.verticalScroll(rememberScrollState()).onPlaced { val p = it.positionInRoot(); home[0] = p.x; home[1] = p.y }.drawWithContent { drawContent()
        val to = spots[moving]; val from = spots[playing?.id] ?: spots["stage"]
        if (moving != null && to != null && from != null && !moves.calm) { val o = Offset(home[0], home[1]); val s = from - o; val e = to - o
            for (i in 0..6) { val t = (travel.value - i * .05f).coerceIn(0f, 1f); val bend = kotlin.math.sin(t * Math.PI).toFloat() * 36.dp.toPx(); val p = s + (e - s) * t + Offset(bend, 0f); drawCircle(lamp.copy(alpha = 1f - i * .14f), (6 - i * .6f).dp.toPx(), p) } } }) {
        SheetTitle("Devices", when { app.together -> "You’re in a LuvLink, so the music stays with the room."; !v.ready -> if (app.online) "Looking for your devices" else "You’re offline. Your devices show up when you’re back."; gone -> "${a?.name} went offline. Choose this phone to carry on from where it stopped."; a != null && !v.idle -> "Playing on ${if (v.here) "this phone" else a.name}"; else -> "Play something and it shows up on all of them." })
        // The one that plays, large and lit by its song's cover.
        AnimatedContent(playing, Modifier.fillMaxWidth(), { if (moves.calm) ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = null) else ContentTransform(fadeIn(moves.fade()) + scaleIn(moves.settle(), .92f), fadeOut(moves.fade()), sizeTransform = null) }, contentKey = { it?.id }, label = "stage") { d ->
            if (d != null) {
                val name = if (c.isMe(d)) "${d.name} (this phone)" else d.name
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.control)
                    .drawBehind { drawRect(Brush.radialGradient(listOf(lamp.copy(alpha = .34f), Color.Transparent), Offset(size.width / 2, 40.dp.toPx()), size.width * .65f)) }.rim(Bend.card).padding(14.dp)
                    .semantics(true) { stateDescription = if (gone) "Offline" else "Playing here" }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                    Box(at("stage").size(120.dp, 84.dp).drawBehind { device(shapeOf(d.kind, d.name), Ink.text, if (gone) null else lamp) }, Alignment.Center) { if (!gone) Box(Modifier.padding(top = 10.dp)) { Bars(v.now.playing, 22.dp) } }
                    Say(name, type(17, FontWeight.Bold, align = TextAlign.Center), lines = 2)
                    if (on != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(on.art(150), 44.dp); Column(Modifier.weight(1f)) { Say(on.name, Type.rowOn); Say(on.by, Type.meta) } }
                }
            } else Box(Modifier.fillMaxWidth())
        }
        val many = v.together.size
        if (many > 1 || on != null && app.mates().isNotEmpty()) Act(Glyph.devices, if (many > 1) "Playing on $many devices at once" else "Play on both", if (many > 1) "They keep in step with each other" else "The same song here and there, in step", on = many > 1, close = false) { app.nav.show(Sheet.Both) }
        if (v.far && !v.following) { Say("Volume on ${a?.name}", Type.meta, Modifier.padding(start = 20.dp, top = 6.dp).clearAndSetSemantics { })
            Slide("Volume on ${a?.name}", v.now.volume.toFloat(), "Quiet", "Loud", { "${(it * 100).roundToInt()}%" }) { c.volume(it) } }
        if (!v.ready && app.online && v.devices.isEmpty()) Waiting(2)
        if (!v.ready && !app.online) Pair2(true)
        for (d in others) {
            val me = c.isMe(d); val nothing = v.now.song == null; val here = v.activeId == d.id && !v.idle
            val can = d.online && d.canPlay && !here && !app.together && moving == null && (!nothing || me)
            val under = when { moving == d.id -> "Moving the music"; !d.online -> "Offline"; !d.canPlay -> "In a LuvLink"; nothing && v.activeId != null -> "This song can’t travel"; else -> "Ready" }
            Other(d, if (me) "${d.name} (this phone)" else d.name, under, d.online && d.canPlay, moving == d.id, lamp, at(d.id)) {
                if (can) { moving = d.id; problem = null; run.launch { val wrong = c.move(d.id); if (wrong == null) { delay(if (moves.calm) 0 else 700); moving = null; app.nav.show(null) } else { moving = null; problem = wrong } } } }
        }
        (problem ?: v.problem)?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), 3) }
        if (v.ready && v.devices.none { !c.isMe(it) }) { Pair2(); HowTo() }
        Act(Glyph.edit, "Rename this phone", c.myName) { app.nav.push(Place(Kind.Settings, Part.Phone.name)) }
    }
}

/** A device that is quiet. One tap moves the music to it. */
@Composable private fun Other(d: Device, name: String, under: String, up: Boolean, going: Boolean, lamp: Color, spot: Modifier, run: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).semantics { stateDescription = under }.press(name, RoundedCornerShape(Bend.card), give = .985f, run = run).padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(spot.size(56.dp, 40.dp).drawBehind { device(shapeOf(d.kind, d.name), if (up) Ink.soft else Ink.faint.copy(alpha = .5f), if (going) lamp else null) })
        Column(Modifier.weight(1f)) { Say(name, Type.row.copy(color = if (up) Ink.text else Ink.soft), lines = 2); Say(under, Type.meta, lines = 2) }
        if (up) Icon(Glyph.run, 16.dp, Ink.faint) }
