package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.Ranked
import com.peterish8.luvlyrics.core.Span
import com.peterish8.luvlyrics.core.Stats
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.lengthWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable private fun stats(span: Span): Stats? { val app = LocalApp.current
    return produceState<Stats?>(null, span, app.library.owner, app.library.recent.firstOrNull()?.ref) { val all = app.library.history(3650); value = withContext(Dispatchers.Default) { Stats.of(all, span, System.currentTimeMillis()) } }.value }
private fun date(ms: Long, form: String = "d MMM") = SimpleDateFormat(form, Locale.getDefault()).format(Date(ms))

/** What they listened to. It is worked out on this phone, from this phone, and nothing on the page is uploaded. */
@Composable fun StatsPage(key: String) {
    val app = LocalApp.current; var span by rememberSaveable { mutableStateOf(Span.Month) }; val s = stats(span); val run = rememberCoroutineScope(); val nav = app.nav; val list = nav.list(key)
    val light = Glow.light(s?.songs?.firstOrNull()?.song?.art(150)) ?: Glow.Light(Color(0xFF9A9A9A), Color(0xFF6E6E6E))
    LazyColumn(Modifier.fillMaxSize().drawBehind { if (s != null && !s.empty) dawn(light, if (list.firstVisibleItemIndex > 2) 0f else (1 - (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "total" }?.let { 200.dp.toPx() - it.offset } ?: 0f) / 520.dp.toPx()).coerceIn(0f, 1f)) }, list,PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Your listening") { if (s != null && !s.empty) IconKey(Glyph.share, "Share your listening") { run.launch { app.share.file(statsCard(app, s), "image/png") } } } }
        item("spans") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Gap.gutter, vertical = 6.dp), Arrangement.spacedBy(8.dp)) { for (r in Span.entries) Chip(r.label, r == span) { span = r } } }
        if (s == null) { item("wait") { Waiting() }; return@LazyColumn }
        if (s.empty) { item("none") { Empty("Nothing here yet", if (app.settings.learning) "Play some music and your numbers show up here." else "Listening history is off, so nothing is counted.", if (app.settings.learning) null else "Turn it on") { nav.push(Place(Kind.Privacy)) } }; return@LazyColumn }
        item("total") { Column(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 40.dp)) { Say("${date(s.from)} – ${date(s.to)}", Type.meta); Figures(s, light) } }
        item("days") { Chart("Minutes a day", s.daily.map { it.second }, s.daily.first().first.let { date(it) }, s.daily.last().first.let { date(it) }, s.daily.joinToString { "${date(it.first)}: ${lengthWords(it.second)}" }) }
        item("tiles") { Row(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(10.dp)) {
            s.artists.firstOrNull()?.let { a -> Tile("Top artist", a.name, lengthWords(a.seconds), app.discover.face(a.name) ?: a.song.art(300), Modifier.weight(1f), true) { nav.push(Place(Kind.Artist, a.name, a.name)) } }
            s.songs.firstOrNull()?.let { t -> Tile("Top song", t.name, countOf(t.plays, "play"), t.song.art(300), Modifier.weight(1f)) { app.player.play(t.song, "Your listening") } } } }
        s.highlight?.let { (r, new) -> item("high") { Line(r.name, if (new) "New to you, and you played it ${r.plays} times" else "You keep coming back to this", { app.player.play(r.song, "Your listening") }, cover = { Cover(r.song.art(150), Gap.cover) }) } }
        item("as", "h") { Section("Top artists", more = { nav.push(Place(Kind.StatsTop, "artists:${span.name}", "Top artists")) }) }; itemsIndexed(s.artists.take(5), { _, r -> "a:${r.name}" }) { i, r -> Rank(i, r, s.ranked, true, Place(Kind.Artist, r.name, r.name)) }
        item("ss", "h") { Section("Top songs", more = { nav.push(Place(Kind.StatsTop, "songs:${span.name}", "Top songs")) }) }; itemsIndexed(s.songs.take(5), { _, r -> "s:${r.song.ref}" }) { i, r -> Rank(i, r, s.ranked, false) { app.player.play(s.songs.map { it.song }, i, "Top songs") } }
        item("clock") { Section("When you listen"); s.persona?.let { Say(it, Type.rowOn, Modifier.padding(horizontal = Gap.gutter)) }; Chart("By hour", s.clock.toList(), "Midnight", "11 pm", (0..23).joinToString { "$it:00 ${lengthWords(s.clock[it])}" }); Chart("By weekday", s.weekdays.toList(), "Mon", "Sun", listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday").withIndex().joinToString { "${it.value} ${lengthWords(s.weekdays[it.index])}" }) }
        item("facts") { Section("More")
            for ((a, b) in listOf("Songs" to "${s.songCount}, ${s.newSongs} new to you", "Artists" to "${s.artistCount}, ${s.newArtists} new to you", "Plays" to "${s.plays}", "Heard to the end" to "${Math.round(s.finished * 100)}%", "Skipped early" to "${Math.round(s.skipped * 100)}%", "Days in a row" to if (s.streak == s.longest) "${s.streak}, your longest" else "${s.streak}, longest ${s.longest}", "Biggest day" to (s.best?.let { "${date(it.first)}, ${lengthWords(it.second)}" } ?: "–"))) Fact(a, b) }
        if (s.weeks.size > 1) item("weeks") { Section("Past weeks"); for ((at, sec) in s.weeks) Fact("Week of ${date(at)}", lengthWords(sec)) }
        item("own") { Say("Counted on this phone only.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 16.dp)); Row(Modifier.padding(horizontal = Gap.gutter)) { Pill("History settings") { nav.push(Place(Kind.Privacy)) } } }
    }
}

@Composable fun StatsTopPage(p: Place, key: String) {
    val app = LocalApp.current; val span = Span.entries.firstOrNull { it.name == p.arg.substringAfter(':') } ?: Span.Month; val artists = p.arg.startsWith("artists"); val s = stats(span); val rows = if (artists) s?.artists else s?.songs
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head(p.title); Say(span.label, Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp)) }
        if (rows == null) item("w") { Waiting() } else {
            if (!artists && rows.isNotEmpty()) item("play") { Row(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { Pill("Play", main = true, icon = Glyph.play) { app.player.play(rows.map { it.song }, 0, "Top songs") }; Pill("Save as playlist", icon = Glyph.plus) { val id = app.library.create("Top songs, ${span.label.lowercase()}", rows.map { it.song }); app.nav.push(Place(Kind.Playlist, id, "Top songs")) } } }
            itemsIndexed(rows, { _, r -> r.song.ref + r.name }) { i, r -> Rank(i, r, s?.ranked == true, artists) { if (artists) app.nav.push(Place(Kind.Artist, r.name, r.name)) else app.player.play(rows.map { it.song }, i, "Top songs") } } }
    }
}

@Composable private fun Rank(i: Int, r: Ranked, moved: Boolean, artist: Boolean, to: Place? = null, run: () -> Unit = {}) { val app = LocalApp.current; val lift = rememberLift(); val art = (if (artist) app.discover.face(r.name) else null) ?: r.song.art(150)
    val move = if (!moved) "" else if (r.before == null) "New" else (r.before - i - 1).let { if (it > 0) "Up $it" else if (it < 0) "Down ${-it}" else "" }
    Line(r.name, listOf(if (artist) countOf(r.plays, "play") else r.song.by, lengthWords(r.seconds)).joinToString(" · "), { if (to != null) lift.open(to, art) else run() }, hold = if (artist) null else { { app.nav.show(Sheet.SongMenu(r.song)) } }, cover = { Say("${i + 1}", Type.rowOn, Modifier.width(24.dp)); Cover(art, Gap.cover, Modifier.leaves(lift, to), round = artist) }) { if (move.isNotEmpty()) Say(move, Type.meta, Modifier.padding(horizontal = 12.dp)) } }
@Composable private fun Fact(a: String, b: String) = Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 9.dp), Arrangement.spacedBy(12.dp)) { Say(a, Type.row, Modifier.weight(1f)); Say(b, Type.row.copy(color = Ink.soft)) }
@Composable private fun Tile(what: String, name: String, under: String, art: String, modifier: Modifier, round: Boolean = false, run: () -> Unit) =
    Column(modifier.press("$what: $name", RoundedCornerShape(26.dp), run = run).background(Ink.card).rim(26.dp).padding(14.dp), Arrangement.spacedBy(4.dp)) { Say(what, Type.meta); Cover(art, 96.dp, Modifier.padding(vertical = 8.dp), round = round); Say(name, Type.rowOn, lines = 2); Say(under, Type.meta) }

/** Bars that grow in once. A screen reader hears the numbers. */
@Composable private fun Chart(title: String, values: List<Double>, first: String, last: String, words: String) {
    val moves = LocalMoves.current; val grow = remember { Animatable(0f) }; LaunchedEffect(Unit) { grow.animateTo(1f, moves.open()) }; val top = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).clearAndSetSemantics { contentDescription = "$title. $words" }) {
        Box(Modifier.fillMaxWidth().height(84.dp).drawBehind { val step = size.width / values.size; val w = (step * .64f).coerceAtMost(26.dp.toPx())
            values.forEachIndexed { i, v -> val h = (size.height * (v / top).toFloat() * grow.value).coerceAtLeast(2.dp.toPx()); drawRoundRect(if (v == top) Ink.text else Ink.faint, Offset(step * i + (step - w) / 2, size.height - h), Size(w, h), CornerRadius(w / 4), alpha = if (v <= 0) .25f else if (v == top) 1f else .6f) } })
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) { Say(first, Type.meta); Say(last, Type.meta) } }
}

/** A picture of the numbers, for sending. Words only, so it needs no connection. */
private suspend fun statsCard(app: App, s: Stats): File = withContext(Dispatchers.Default) {
    val b = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF000000.toInt()); val bold: Typeface = ResourcesCompat.getFont(app, R.font.geist_bold) ?: Typeface.DEFAULT_BOLD; val plain: Typeface = ResourcesCompat.getFont(app, R.font.geist_regular) ?: Typeface.DEFAULT
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun say(t: String, x: Float, y: Float, size: Float, soft: Boolean = false, face: Typeface = if (soft) plain else bold) { p.textSize = size; p.typeface = face; p.color = if (soft) 0xFFA3A3A3.toInt() else 0xFFF5F5F5.toInt(); var w = t; while (w.length > 1 && p.measureText(w) > 1080 - x - 80) w = w.dropLast(2) + "…"; c.drawText(w, x, y, p) }
    say("My listening", 80f, 150f, 44f); say("${s.span.label}, ${date(s.from)} – ${date(s.to)}", 80f, 206f, 34f, true); say(lengthWords(s.seconds), 80f, 360f, 112f)
    say("Top artists", 80f, 490f, 34f, true); s.artists.take(4).forEachIndexed { i, r -> say("${i + 1}  ${r.name}", 80f, 560f + i * 72, 48f) }; say("Top songs", 80f, 910f, 34f, true); s.songs.take(4).forEachIndexed { i, r -> say("${i + 1}  ${r.name}", 80f, 980f + i * 72, 48f) }; say("LuvLyrics", 80f, 1290f, 32f, true)
    val dir = File(app.cacheDir, "share").apply { mkdirs() }; File(dir, "listening.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() }
}
