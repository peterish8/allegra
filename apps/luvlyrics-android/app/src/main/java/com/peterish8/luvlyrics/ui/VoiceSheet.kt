package com.peterish8.luvlyrics.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.voice.Allegra

/**
 * The microphone, wherever it stands. A tap opens the sheet and listens until there is a pause. Held down, it listens until the
 * finger lifts, for a longer sentence or a noisy room.
 */
@Composable fun MicKey(before: () -> Unit = {}) { val app = LocalApp.current; val a = app.allegra
    Box(Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed }); if (a.holding) a.release() } }.size(Gap.touch).semantics { contentDescription = "Ask Allegra" }
        .press("Ask Allegra", CircleShape, give = .86f, hold = { before(); a.holding = true; app.nav.show(Sheet.Voice) }, holdName = "Talk while you hold") { before(); app.nav.show(Sheet.Voice) }, Alignment.Center) { Icon(Glyph.mic) } }

/** Talking to Allegra: what was heard, what is happening, what she found, and always a way to stop. */
@Composable fun VoiceSheet() {
    val app = LocalApp.current; val a = app.allegra; val permit = LocalPermit.current; var refused by remember { mutableStateOf(false) }; val moves = LocalMoves.current; val up = app.nav.sheet == Sheet.Voice
    fun start() { a.fresh(); if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) a.listen() else permit(Manifest.permission.RECORD_AUDIO) { ok -> a.holding = false; refused = !ok; if (ok) a.listen() } }
    // Closing the sheet is the way to say no, at any moment: nothing she was about to do happens after it.
    LaunchedEffect(up) { if (up) start() else if (a.state != Allegra.State.Idle) a.stop() }
    fun type() { val q = a.ask; app.nav.show(null); app.nav.open(Tab.Search); if (q.isEmpty()) app.search.summon() else app.search.run(q) }
    val card = a.card
    AnimatedContent(card, Modifier.fillMaxWidth().pointerInput(Unit) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); a.stay() } }, { ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = if (moves.calm) null else SizeTransform(false) { _, _ -> moves.open() }) }, Alignment.TopCenter, "voice") { c ->
        if (c != null) Found(c, a.words, ::start) else Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            val on = a.state == Allegra.State.Listening
            Box(Modifier.size(196.dp, 176.dp).heard(a), Alignment.Center) {
                Box(Modifier.size(76.dp).press(if (on) (if (a.words.isEmpty()) "Stop listening" else "That’s all") else "Talk to Allegra", CircleShape, give = .92f) { if (!on) start() else if (a.words.isEmpty()) app.nav.show(null) else a.release() }.drawBehind { drawRect(Ink.text) }, Alignment.Center) { Icon(Glyph.mic, 32.dp, Ink.ground) }
            }
            val over = a.state == Allegra.State.Done || a.state == Allegra.State.Trouble
            val shut = refused && !over
            val line = when { shut -> "LuvLyrics isn’t allowed to use the microphone"; over -> a.reply; a.words.isNotEmpty() -> a.words; a.state == Allegra.State.Working -> "One moment"; a.asked -> "Which song? Say its name"; else -> "What do you want to hear?" }
            Box(Modifier.heightIn(min = 64.dp).semantics { liveRegion = LiveRegionMode.Polite }, Alignment.Center) { Say(line, type(20, FontWeight.SemiBold, if (!over && !shut && a.words.isEmpty()) Ink.soft else Ink.text, 28f, TextAlign.Center), lines = 4) }
            if (shut) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Open settings") { app.openSettings() }; Pill("Type instead") { type() } }
            else if (a.state == Allegra.State.Trouble) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (a.able) Pill("Try again", main = true, icon = Glyph.mic) { start() }; Pill(if (a.ask.isEmpty()) "Type instead" else "Search for it") { type() } }
            else if (!over && a.words.isEmpty()) Say(when (app.settings.voiceLanguage) { "ta" -> "“அனிருத் பாட்டு போடு” · “அடுத்த பாட்டு”"; "hi" -> "“अरिजीत के गाने बजाओ” · “अगला गाना”"; else -> "“Play something calm” · “Anirudh paattu podu” · “Next”" }, Type.meta.copy(textAlign = TextAlign.Center), lines = 3)
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { for ((k, n) in listOf("en" to "English", "ta" to "தமிழ்", "hi" to "हिन्दी")) Tongue(n, app.settings.voiceLanguage == k) { app.settings.voiceLanguage(k); if (!refused) start() } }
        }
    }
}

/** A language to be heard in. The light on this sheet belongs to the voice, so the chosen one is only brighter. */
@Composable private fun Tongue(text: String, on: Boolean, run: () -> Unit) = Box(Modifier.defaultMinSize(minHeight = Gap.touch).semantics { stateDescription = if (on) "Selected" else "" }.press(text, CircleShape, role = androidx.compose.ui.semantics.Role.RadioButton, run = run).then(if (on) Modifier.background(Ink.control).rim(100.dp) else Modifier).padding(horizontal = 18.dp, vertical = 10.dp), Alignment.Center) { Say(text, type(14, FontWeight.SemiBold, if (on) Ink.text else Ink.soft)) }

/** What she found: the song large, what can be done with it, and the next best in case it is another one. */
@Composable private fun Found(c: Allegra.Card, said: String, again: () -> Unit) { val app = LocalApp.current; val a = app.allegra; val s = c.picks.first(); val now = app.player.song?.ref == s.ref; val spot = remember { Spot() }
    val away = { app.nav.show(null) }; fun play(x: Song, from: Spot) { Flight.go(x.art(150), from); app.player.play(x, "Allegra"); away() }
    // As wide as the sheet whatever was found: a single song has nothing else that would hold it in the middle.
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Say("“$said”", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 24.dp), 2)
        Cover(s.art(500), 148.dp, Modifier.padding(top = 14.dp).spot(spot), Bend.card, first = s.art(150))
        Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) { Say(s.name, type(20, FontWeight.Bold, align = TextAlign.Center), Modifier.semantics { heading() }, 2); Say(s.by, Type.meta)
            Say(when (c.did) { Allegra.Did.Plays -> "Playing now"; Allegra.Did.Queued -> "In the queue"; Allegra.Did.Downloads -> if (app.online) "Downloading" else "Downloads when you’re online"; Allegra.Did.Offers -> a.reply }, type(13, FontWeight.SemiBold), Modifier.padding(top = 4.dp)) }
        Strip { val on = now && app.player.playing; Pill(if (on) "Pause" else "Play", main = true, icon = if (on) Glyph.pause else Glyph.play) { if (now) app.player.toggle() else play(s, spot) }
            if (!now) IconKey(Glyph.skip, "Play next") { app.player.playNext(listOf(s)); away(); app.say("${s.name} plays next") }
            if (!s.onPhone && s.ref !in app.library.files && c.did != Allegra.Did.Downloads) IconKey(Glyph.download, "Download") { keepAll(app, listOf(s)); away() }
            IconKey(Glyph.plus, "Add to playlist") { app.nav.show(Sheet.SaveTo(listOf(s))) }; IconKey(Glyph.mic, "Ask again") { again() } }
        if (c.picks.size > 1) { Say(if (c.did == Allegra.Did.Offers) "Or one of these" else "Not this one?", type(13, FontWeight.SemiBold, Ink.soft), Modifier.fillMaxWidth().padding(start = 20.dp, top = 18.dp, bottom = 4.dp).semantics { heading() })
            for (x in c.picks.drop(1)) { val from = remember(x.ref) { Spot() }; Line(x.name, x.by, { play(x, from) }, name = "Play ${x.name}, ${x.by}", cover = { Cover(x.art(150), Gap.cover, Modifier.spot(from)) }) { Icon(Glyph.play, 18.dp, Ink.soft, Modifier.padding(end = 16.dp), fill = true) } } }
    }
}

/**
 * The voice as light. How loud it is now stands at the microphone and travels outwards, so the last second of what was said lies
 * around it as rings. It shows only what the phone really hears; in silence there is one quiet glow. While she looks, the glow breathes.
 */
@Composable private fun Modifier.heard(a: Allegra): Modifier {
    val room = LocalLight.current; val calm = LocalMoves.current.calm; val last = remember { FloatArray(RINGS * STEP) }; var tick by remember { mutableLongStateOf(0L) }; val on = a.state == Allegra.State.Listening; val works = a.state == Allegra.State.Working
    LaunchedEffect(on, works) { if (!on && !works) { last.fill(0f); tick++; return@LaunchedEffect }
        while (true) withFrameNanos { t -> last.copyInto(last, 1, 0, last.size - 1); val to = if (on) a.level else 0f; last[0] += (to - last[0]) * if (to > last[0]) .45f else .16f; tick = t } }
    return drawBehind { val t = tick; val c = lerp(room.main, Color.White, .15f); val core = 38.dp.toPx(); val far = size.minDimension / 2 - core; val now = last[0]
        val rest = if (works && !calm) .5f + .3f * kotlin.math.sin(t / 3.2e8).toFloat() else if (on) .5f else .25f; val r = core * (1.7f + .7f * now)
        drawCircle(Brush.radialGradient(0f to c.copy(alpha = (rest + .4f * now).coerceAtMost(.9f)), .55f to c.copy(alpha = .28f * rest + .3f * now), 1f to Color.Transparent, center = center, radius = r), r)
        // With less motion the loudness is only the size of one light.
        if (!calm) for (i in 0 until RINGS) { val k = last[i * STEP]; if (k < .03f) continue; val out = (i + 1f) / RINGS; drawCircle(c, core + far * out, alpha = (k * (1 - out) * .75f).coerceIn(0f, 1f), style = Stroke((1.dp + 5.dp * k).toPx())) } }
}
private const val RINGS = 12; private const val STEP = 5
