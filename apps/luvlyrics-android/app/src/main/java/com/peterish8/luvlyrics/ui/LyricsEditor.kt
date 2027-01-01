package com.peterish8.luvlyrics.ui

import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Lyrics
import com.peterish8.luvlyrics.core.Past
import com.peterish8.luvlyrics.core.Score
import com.peterish8.luvlyrics.core.Script
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Written
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.LyricsRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Opens the words of a song to be written, and remembers to come back to the player when that is where it was asked. */
fun App.write(s: Song) { Desk.from = nav.deck; nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) }
private object Desk { var from = Deck.Closed }

/** One page of work: the lines with their times, how the words lie against the song, and where they stand. */
private data class Sheaf(val score: Score = Score(), val shift: Int = 0, val align: String? = null)
/** What is written and what was there before. It outlives a turned phone and is only read from the store once. */
@Stable private class Desktop(kept: JSONObject?) {
    var now by mutableStateOf(Sheaf()); private set; var was = Sheaf(); var row: LyricsRow? = null; var ready by mutableStateOf(false); var done = false; val past = Past<Sheaf>(); var steps by mutableIntStateOf(0); private set
    /** The text as the keyboard sees it: its cursor has to survive every letter. */
    var field by mutableStateOf(TextFieldValue()); private set
    init { if (kept != null) { now = sheaf(kept.getJSONObject("now")); was = sheaf(kept.getJSONObject("was")); ready = true; field = TextFieldValue(now.score.text) } }
    fun open(r: LyricsRow?) { row = r; now = Sheaf(r?.let { Score.of(JSONObject(it.body)) } ?: Score(), r?.shiftMs ?: 0, r?.align); was = now; next = now.score.rows.indexOfFirst { it.at == null && it.text.isNotBlank() }.coerceAtLeast(0); field = TextFieldValue(now.score.text); ready = true }
    fun type(v: TextFieldValue, ms: Long) { if (v.text != field.text) { past.typed(now, ms); now = now.copy(score = now.score.retext(v.text)); steps++ }; field = if (now.score.text == v.text) v else TextFieldValue(now.score.text, TextRange(now.score.text.length)) }
    fun change(to: Sheaf) { if (to == now) return; past.keep(now); now = to; steps++; settle() }
    /** One step back, and the line it was about is the next one again. */
    fun back() { val old = now.score.rows; now = past.back() ?: return; steps++; settle(); val new = now.score.rows; (0 until maxOf(old.size, new.size)).firstOrNull { old.getOrNull(it) != new.getOrNull(it) }?.let { next = it } }
    /** The line that waits for its time. */
    var next by mutableIntStateOf(0)
    private fun settle() { val t = now.score.text; if (t != field.text) field = TextFieldValue(t, TextRange(field.selection.start.coerceAtMost(t.length))) }
    val changed get() = ready && now != was
    fun keep() = JSONObject().put("now", json(now)).put("was", json(was)).toString()
    private fun json(s: Sheaf) = JSONObject().put("shift", s.shift).putOpt("align", s.align).put("rows", JSONArray().also { a -> s.score.rows.forEach { a.put(JSONObject().put("t", it.text).putOpt("at", it.at?.toDouble())) } })
    private fun sheaf(o: JSONObject) = Sheaf(Score(o.optJSONArray("rows").objects().map { Written(it.optString("t"), if (it.has("at")) it.optDouble("at").toFloat() else null) }), o.optInt("shift"), o.text("align"))
}

/** The words of a song, written, pasted, corrected, and set to the music by touching one button as each line begins. Leaving keeps the work, and the note that says so can take it back. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun LyricsEditor(s: Song?) {
    val app = LocalApp.current; if (s == null) return Column { Head("Lyrics") }
    val d = rememberSaveable(s.ref, saver = Saver<Desktop, String>({ it.keep().takeIf { k -> k.length < 60_000 } }, { Desktop(JSONObject(it)) })) { Desktop(null) }; var timing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(d) { val r = app.words.saved(s.ref); if (d.ready) d.row = r else d.open(r) }
    fun leave() { if (d.done || !d.changed) return; d.done = true; val old = d.row; val n = d.now; if (n.score.sung == 0) return
        val body = old?.let { JSONObject(it.body) }; val by = body?.text("source")?.substringBefore(", changed by you"); app.words.choose(s, n.score.json(if (by == null || by == "You") "You" else "$by, changed by you", body), n.shift, n.align)
        app.say("Lyrics saved") { if (old != null) app.words.put(s, old) else app.words.reset(s) } }
    // The page can go in many ways. Whichever it was, the work is kept; a turned phone is not a way of leaving.
    DisposableEffect(d) { onDispose { if (app.nav.stacks().values.none { l -> l.any { it.kind == Kind.LyricsEditor && it.arg == s.ref } }) leave() } }
    fun finish() { leave(); app.nav.back(); if (Desk.from != Deck.Closed && app.player.song?.ref == s.ref) app.nav.deck(Deck.Lyrics); Desk.from = Deck.Closed }
    Column(Modifier.fillMaxSize().imePadding()) { d.steps
        Head("Lyrics") { IconKey(Glyph.again, "Undo", Modifier.semantics { }, enabled = d.past.any) { d.back() }; Pill("Done", main = true) { finish() } }
        Say("${s.name} · ${s.by}", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 2.dp), 2)
        Row(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { Chip("Write", !timing) { timing = false }; Chip("Time", timing) { timing = true } }
        if (!d.ready) return@Column
        if (timing) Timing(s, d, Modifier.weight(1f)) { timing = false } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = LocalEdges.current.bottom)) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 4.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                Pill("Paste") { val got = app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString().orEmpty().replace("\r\n", "\n").trim()
                    if (got.isEmpty()) app.say("There’s nothing to paste") else { val t = d.field; val a = t.selection.min; val b = t.selection.max; val to = if (t.text.isBlank()) got else t.text.replaceRange(a, b, got); d.change(d.now.copy(score = d.now.score.retext(to))) } }
                Pill("Find") { app.nav.show(Sheet.LyricsChoices(s) { o -> d.change(d.now.copy(score = Score.of(o), shift = 0)) }) }
                if (Script.able && Script.foreign(d.now.score.text)) Pill("Latin letters") { d.change(d.now.copy(score = d.now.score.map(Script::latin))) }
                val centre = d.now.align?.let { it == "center" } ?: app.settings.lyricsCentred
                Pill(if (centre) "Move to the side" else "Move to the middle") { d.change(d.now.copy(align = if (centre) "left" else "center")) }
                if (d.row?.picked == true) Pill("Use the original again") { d.done = true; val old = d.row; app.words.reset(s); app.say("The original words are back") { old?.let { app.words.put(s, it) } }; app.nav.back() }
            }
            Entry(d.field, { d.type(it, System.currentTimeMillis()) }, "Type or paste the words, one line each", lines = Int.MAX_VALUE)
            val n = d.now.score; if (n.sung > 0) Say(countOf(n.sung, "line") + when { n.timed < 2 -> ", not in time yet" ; n.rows.all { it.at != null } -> ", all in time"; else -> ", ${n.rows.count { it.at == null && it.text.isNotBlank() }} without a time" }, Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 2)
        }
    }
}

/** Setting words to the music: the song plays, one wide button waits, and each touch puts the next line where the voice is. */
@Composable private fun Timing(s: Song, d: Desktop, modifier: Modifier, write: () -> Unit) {
    val app = LocalApp.current; val p = app.player; val mine = p.song?.ref == s.ref; val score = d.now.score; val rows = score.rows; val list = rememberLazyListState(); val room = LocalLight.current; val moves = LocalMoves.current
    val now by remember(score) { derivedStateOf { p.beat; if (mine) score.at(p.position() + d.now.shift / 1000f) else -1 } }
    if (score.sung == 0) return Column(modifier) { Empty("No words yet", "Write or paste them first. Then every line gets its moment here.", "Write") { write() } }
    BoxWithConstraints(modifier.fillMaxWidth()) { val high = maxHeight
        LaunchedEffect(d.next) { if (list.isScrollInProgress) return@LaunchedEffect; if (moves.calm) list.scrollToItem(d.next.coerceAtMost(rows.size - 1)) else list.animateScrollToItem(d.next.coerceAtMost(rows.size - 1)) }
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = high * .22f, bottom = high * .6f)) { itemsIndexed(rows) { i, r -> val lit by animateFloatAsState(if (i == d.next) 1f else 0f, moves.settle(), label = "next"); val words = r.text.ifBlank { "Music" }
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).drawBehind { if (lit > .01f) drawRoundRect(room.main, cornerRadius = CornerRadius(Bend.card.toPx()), alpha = .20f * lit) }.press(words, RoundedCornerShape(Bend.card), give = .985f) { d.next = i; if (r.at != null) { if (mine) p.seek((r.at - d.now.shift / 1000f - 1f).coerceAtLeast(0f)) } }
                .semantics { stateDescription = listOfNotNull(r.at?.let { "Starts at ${mark(it)}" } ?: "No time yet", if (i == d.next) "Next to be timed" else null).joinToString(". ") }) {
                Row(Modifier.fillMaxWidth().heightIn(min = Gap.row).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Say(r.at?.let(::mark) ?: "–:––", type(14, FontWeight.SemiBold, if (r.at == null) Ink.faint else Ink.soft).copy(fontFeatureSettings = "tnum"), Modifier.widthIn(min = 52.dp)); Say(words, type(17, FontWeight.SemiBold, if (i == now) Color.White else if (i == d.next) Ink.text else Ink.soft), Modifier.weight(1f), 4) }
                if (i == d.next && r.at != null) Row(Modifier.padding(start = 6.dp, bottom = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) { val at = r.at
                    IconKey(Glyph.back, "This line a tenth earlier") { d.change(d.now.copy(score = score.time(i, at - .1f))) }; IconKey(Glyph.skip, "This line a tenth later") { d.change(d.now.copy(score = score.time(i, at + .1f))) }; Pill(if (r.text.isBlank()) "Take out" else "Clear time") { d.change(d.now.copy(score = if (r.text.isBlank()) Score(rows - r) else score.time(i, null))) } }
            } } }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = LocalEdges.current.bottom).padding(horizontal = 12.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.sheet)).background(Ink.raised).rim(Bend.sheet).padding(12.dp), Arrangement.spacedBy(8.dp)) {
            if (!mine) { Say("Play the song and touch the button as each line begins.", Type.meta, Modifier.padding(horizontal = 8.dp), 3); Pill("Play the song", Modifier.fillMaxWidth(), true, icon = Glyph.play) { p.play(listOf(s), 0, "Lyrics"); d.next = 0 } } else {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { IconKey(Glyph.back, "Back 3 seconds") { p.seek((p.position() - 3).coerceAtLeast(0f)) }; IconKey(if (p.playing) Glyph.pause else Glyph.play, if (p.playing) "Pause" else "Play") { p.toggle() }; val at by remember { derivedStateOf { p.beat; mark(p.position()) } }; Digits(at, type(14, FontWeight.SemiBold))
                    Spacer(Modifier.weight(1f)); if (d.next in rows.indices && rows[d.next].at == null) Pill("Break here") { d.change(d.now.copy(score = score.rest(d.next, p.position() + d.now.shift / 1000f))); d.next++ } }
                if (d.next in rows.indices) Pill("This line starts now", Modifier.fillMaxWidth().heightIn(min = 64.dp), true) { val t = p.position() + d.now.shift / 1000f - LATE; d.change(d.now.copy(score = score.stamp(d.next, t))); d.next = score.after(d.next) }
                else Pill("Hear it from the start", Modifier.fillMaxWidth(), true) { d.next = 0; p.seek(0f); if (!p.playing) p.toggle() }
            }
            if (score.timed > 1) Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { IconKey(Glyph.back, "All lines a tenth earlier") { d.change(d.now.copy(shift = d.now.shift + 100)) }; Say(if (d.now.shift == 0) "All lines where you put them" else "All lines %.1f s %s".format(kotlin.math.abs(d.now.shift) / 1000f, if (d.now.shift > 0) "earlier" else "later"), Type.meta.copy(textAlign = TextAlign.Center), Modifier.weight(1f), 2); IconKey(Glyph.skip, "All lines a tenth later") { d.change(d.now.copy(shift = d.now.shift - 100)) } }
        }
    }
}
/** A finger answers a little after the voice. */
private const val LATE = .12f
private fun mark(t: Float) = "%d:%04.1f".format(java.util.Locale.US, t.toInt() / 60, t % 60)

/** Everything about the words of one song: how they are shown, and other ones to put in their place. The name can be corrected before looking, for songs that carry a wrong one. */
@Composable fun WordsSheet(s: Song, take: ((JSONObject) -> Unit)? = null) {
    val app = LocalApp.current; val w = app.words; var title by remember { mutableStateOf(filled(s.title)) }; var artist by remember { mutableStateOf(filled(s.artist)) }; var look by remember { mutableIntStateOf(0) }
    var got by remember { mutableStateOf<List<JSONObject>?>(null) }; var bad by remember { mutableStateOf<String?>(null) }; var open by remember { mutableStateOf<JSONObject?>(null) }; val list = rememberLazyListState()
    // The name to search by waits out of the way until somebody wants to change it.
    var naming by remember { mutableStateOf(false) }
    LaunchedEffect(title.text, artist.text, look, app.online) { got = null; bad = null; if (title.text.isBlank()) { got = emptyList(); return@LaunchedEffect }; if (title.text != s.title || artist.text != s.artist) delay(600)
        try { got = app.api.lyricsChoices(s.copy(title = title.text.trim(), artist = artist.text.trim())) } catch (e: ApiProblem) { bad = if (e.offline) "Connect to the internet to look for lyrics." else e.text } }
    fun use(o: JSONObject) { if (take != null) { take(o); app.nav.show(null); app.say("These words are in the page now"); return }
        app.scope.launch { val old = w.saved(s.ref); w.choose(s, o); app.nav.show(null); app.say("Lyrics changed") { if (old != null) w.put(s, old) else w.reset(s) } } }
    BackHandler(open != null) { open = null }
    val o = open; if (o != null) return Column {
        Row(Modifier.padding(start = 6.dp, end = 20.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) { IconKey(Glyph.chevron, "Back to the list") { open = null }; Column(Modifier.weight(1f)) { Title("These words"); Say(about(o), Type.meta, lines = 2) } }
        LazyColumn(Modifier.weight(1f, false), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)) { items(Lyrics.of(o)?.lines.orEmpty()) { l -> Say(if (l.rest) "· · ·" else l.text, type(17, FontWeight.SemiBold, if (l.rest) Ink.soft else Ink.text), Modifier.padding(vertical = 6.dp), 6) } }
        Pill("Use these words", Modifier.padding(horizontal = 20.dp, vertical = 10.dp).fillMaxWidth(), true) { use(o) }
    }
    Column { SheetTitle(if (take == null) "Lyrics" else "Find lyrics", "${s.name} · ${s.by}")
        LazyColumn(Modifier.weight(1f, false), list, PaddingValues(horizontal = Gap.gutter, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // What can be done with them, side by side.
            item("keys") { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                if (take == null) Key("Write", "Write, correct or time them", Modifier.weight(1f), icon = { Icon(Glyph.edit, 20.dp) }) { app.write(s) }
                Key("Rename", "Search by another name", Modifier.weight(1f), naming, { Icon(Glyph.search, 20.dp) }) { naming = !naming }
                if (take == null && w.of == s.ref && w.foreign) Key("Latin", "Latin letters, shows how the words sound", Modifier.weight(1f), app.settings.latin, { Say("Aa", type(17, FontWeight.Bold)) }) { w.latin(!app.settings.latin) }
            } }
            if (take == null && w.of == s.ref && w.lyrics?.synced == true) item("shift") { Row(Modifier.fillMaxWidth().clip(CircleShape).background(Ink.glass).rim(100.dp).padding(horizontal = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { IconKey(Glyph.back, "Words earlier") { w.nudge(s, .25f) }; Say(if (w.shift == 0f) "In time with the song" else "Words %.2f s %s".format(kotlin.math.abs(w.shift), if (w.shift > 0) "earlier" else "later"), Type.meta.copy(textAlign = TextAlign.Center), Modifier.weight(1f), 2); IconKey(Glyph.skip, "Words later") { w.nudge(s, -.25f) } } }
            if (naming) { item("t") { Box(Modifier.bleed()) { Entry(title, { title = it }, "Song", label = true) } }; item("a") { Box(Modifier.bleed()) { Entry(artist, { artist = it }, "Artist", label = true) } } }
            val all = got
            if (bad != null) item("bad") { Empty("This didn’t load", bad.orEmpty(), "Try again") { look++ } } else if (all == null) item("w") { Waiting(3, "Looking for lyrics") } else if (all.isEmpty()) item("n") { Empty("Nothing found", "Try the name as it is on the album, or write the words yourself.") }
            else items(all) { c -> Found(c) { open = c } }
        } }
}
/** One of the few things to do with a song's words: a pane of glass with its sign over its name. Lit while it is on. */
@Composable private fun Key(text: String, name: String, modifier: Modifier, on: Boolean? = null, icon: @Composable () -> Unit, run: () -> Unit) =
    Column(modifier.heightIn(min = 68.dp).semantics { contentDescription = name; if (on != null) stateDescription = if (on) "On" else "Off" }.press(name, RoundedCornerShape(Bend.card), give = .95f, run = run).background(if (on == true) Color.White.copy(alpha = .18f) else Ink.glass).rim(Bend.card).padding(vertical = 12.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { icon(); Say(text, type(12, FontWeight.SemiBold, if (on == true) Color.White else Ink.soft)) }

/** One set of words somebody has: how it begins, and whether it keeps time with the song. */
@Composable private fun Found(c: JSONObject, open: () -> Unit) {
    val first = c.optJSONArray("lines").objects().map { it.optString("text") }.filter { it.isNotBlank() && it != "♪" && it != "[INSTRUMENTAL]" }.take(2)
    Column(Modifier.fillMaxWidth().press("Look at: ${first.joinToString(" / ")}", RoundedCornerShape(Bend.card), give = .98f, run = open).background(Ink.glass).rim(Bend.card).padding(16.dp), Arrangement.spacedBy(4.dp)) {
        first.forEachIndexed { i, l -> Say(l, type(16, FontWeight.SemiBold, if (i == 0) Ink.text else Ink.soft), lines = 1) }
        Say(about(c), type(12, color = Ink.faint), Modifier.padding(top = 4.dp), 2)
    }
}

/** Out to both edges of a list that keeps a gutter, for a field that has its own. */
private fun Modifier.bleed() = layout { m, c -> val more = Gap.gutter.roundToPx(); val p = m.measure(c.copy(minWidth = c.maxWidth + 2 * more, maxWidth = c.maxWidth + 2 * more)); layout(c.maxWidth, p.height) { p.place(-more, 0) } }

private fun about(o: JSONObject) = listOfNotNull(o.text("source"), if (o.optString("type") == "synced") "In time with the song" else "Words only", countOf(o.optJSONArray("lines").objects().count { l -> l.optString("text").let { it.isNotBlank() && it != "♪" && it != "[INSTRUMENTAL]" } }, "line")).joinToString(" · ")
