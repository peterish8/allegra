package com.peterish8.luvlyrics.ui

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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Ranked
import com.peterish8.luvlyrics.core.Span
import com.peterish8.luvlyrics.core.Stats
import com.peterish8.luvlyrics.core.Week
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.lengthWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The numbers of one time, with the sums by hour and day that the pictures stand on. */
private class Told(val s: Stats, val by: StatsMath.Buckets)
@Composable private fun told(span: Span): Told? { val app = LocalApp.current
    return produceState<Told?>(null, span, app.library.owner, app.library.recent.firstOrNull()?.ref) { val all = app.library.history(3650); value = withContext(Dispatchers.Default) { val s = Stats.of(all, span, System.currentTimeMillis()); Told(s, StatsMath.buckets(Stats.joined(all).filter { it.at in s.from..s.to && it.heardSec > 0 })) } }.value }
/** A colour for each part, from the cover of what was heard most in it. A part with nothing takes the one beside it. */
@Composable private fun colours(of: List<StatsMath.Bucket>, else_: Color, round: Boolean): List<Color> { val near = StatsMath.nearest(of.map { it.song != null }, round)
    return List(of.size) { i -> key(i) { Glow.of(of.getOrNull(near[i])?.song?.art(150)) ?: else_ } } }
private val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
/** The last seven days in one sentence, or null when they say nothing. */
@Composable private fun week(): Week? { val app = LocalApp.current
    return produceState<Week?>(null, app.library.owner, app.library.recent.firstOrNull()?.ref) { val all = app.library.history(3650); value = withContext(Dispatchers.Default) { Week.of(all, System.currentTimeMillis()) } }.value }
private fun date(ms: Long, form: String = "d MMM") = SimpleDateFormat(form, Locale.getDefault()).format(Date(ms))

/** What they listened to. It is worked out on this phone, from this phone, and nothing on the page is uploaded. */
@Composable fun StatsPage(key: String) {
    val app = LocalApp.current; var span by rememberSaveable { mutableStateOf(Span.Month) }; val told = told(span); val s = told?.s; val run = rememberCoroutineScope(); val nav = app.nav; val list = nav.list(key); val week = week()
    // A number counts up the first time it is seen, and never again when the listener comes back to it.
    var counted by rememberSaveable { mutableStateOf("") }; val fresh = span.name !in counted; LaunchedEffect(span, s != null) { if (s != null) { delay(1_200); if (span.name !in counted) counted += "${span.name}," } }
    val light = Glow.light(s?.songs?.firstOrNull()?.song?.art(150)) ?: Glow.Light(Color(0xFF9A9A9A), Color(0xFF6E6E6E))
    // Further down, each part is lit by its own covers: the top artist, the top song, what plays at the busiest hour and day.
    val by = told?.by; val busiest = by?.weekdays?.maxByOrNull { it.seconds }; val artist = s?.artists?.firstOrNull()
    val artistLight = Glow.light(artist?.let { app.discover.face(it.name) ?: it.song.art(150) }) ?: light
    val hourLight = Glow.light(s?.peak?.let { by?.hours?.get(it)?.song?.art(150) }) ?: light
    val weekLight = Glow.light(busiest?.song?.art(150)) ?: light
    val moreLight = Glow.light((s?.highlight?.first ?: s?.songs?.getOrNull(1))?.song?.art(150)) ?: artistLight
    val endLight = Glow.light((s?.songs?.getOrNull(2) ?: s?.songs?.lastOrNull())?.song?.art(150)) ?: moreLight
    val lights = mapOf("days" to light, "as" to artistLight, "ss" to light, "clock" to hourLight, "weekdays" to weekLight, "facts" to moreLight, "weeks" to endLight, "own" to endLight)
    val before = app.library.recent.firstOrNull() ?: app.discover.forYou.firstOrNull(); val quiet = Glow.light(before?.art(150)) ?: RoomLight.Plain
    LazyColumn(Modifier.fillMaxSize().drawBehind { if (s != null && s.empty) dawn(quiet, .5f) else if (s != null) { dawn(light, if (list.firstVisibleItemIndex > 2) 0f else (1 - (list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "total" }?.let { 200.dp.toPx() - it.offset } ?: 0f) / 520.dp.toPx()).coerceIn(0f, 1f)); sectionLight(list, lights) } }, list,PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Your listening") { if (s != null && !s.empty) IconKey(Glyph.share, "Share your listening") { run.launch { app.share.file(statsCard(app, s, week), "image/png") } } } }
        item("spans") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Gap.gutter, vertical = 6.dp), Arrangement.spacedBy(8.dp)) { for (r in Span.entries) Chip(r.label, r == span) { span = r } } }
        if (s == null) { item("wait") { Waiting() }; return@LazyColumn }
        if (s.empty || by == null) { item("none") { Nothing(span, quiet) }; return@LazyColumn }
        item("total") { Column(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 40.dp)) { Say("${date(s.from)} – ${date(s.to)}", Type.meta); Figures(s, light, fresh) } }
        if (week != null) item("week") { WeekLine(week, light) }
        item("cards") { Insights(s) }
        item("days") { Section("Minutes a day"); Days(s, by, light) }
        item("as", "h") { Section("Top artists", more = { nav.push(Place(Kind.StatsTop, "artists:${span.name}", "Top artists")) }) }; itemsIndexed(s.artists.take(5), { _, r -> "a:${r.name}" }) { i, r -> Rank(i, r, s.ranked, true, r.seconds / s.artists[0].seconds, span, Place(Kind.Artist, r.name, r.name)) }
        item("ss", "h") { Section("Top songs", more = { nav.push(Place(Kind.StatsTop, "songs:${span.name}", "Top songs")) }) }; itemsIndexed(s.songs.take(5), { _, r -> "s:${r.song.ref}" }) { i, r -> Rank(i, r, s.ranked, false, r.seconds / s.songs[0].seconds, span) { app.player.play(s.songs.map { it.song }, i, "Top songs") } }
        item("clock") { Section("When you listen"); When(s, by, hourLight) }
        item("weekdays") { Section("Through the week"); Weekdays(s, by, weekLight) }
        item("facts") { Section("More")
            Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                Ring(s.finished, "Heard to the end", moreLight.main, "end-${span.name}", Modifier.weight(1f)); Ring(s.skipped, "Skipped early", moreLight.other, "skip-${span.name}", Modifier.weight(1f)) }
            Pane { for ((a, b) in listOf("Songs" to "${s.songCount}, ${s.newSongs} new to you", "Artists" to "${s.artistCount}, ${s.newArtists} new to you", "Plays" to "${s.plays}", "Days in a row" to if (s.streak == s.longest) "${s.streak}, your longest" else "${s.streak}, longest ${s.longest}", "Biggest day" to (s.best?.let { "${date(it.first)}, ${lengthWords(it.second)}" } ?: "–"))) Fact(a, b) } }
        if (s.weeks.size > 1) item("weeks") { Section("Past weeks"); val most = s.weeks.maxOf { it.second }.coerceAtLeast(1.0); val grow = drawnIn("weeks-${span.name}")
            Pane { for ((at, sec) in s.weeks) Column { Fact("Week of ${date(at)}", lengthWords(sec))
                Box(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter).padding(bottom = 6.dp).height(5.dp).drawBehind { val r = CornerRadius(size.height / 2); drawRoundRect(Color.White, cornerRadius = r, alpha = .08f)
                    drawRoundRect(Brush.horizontalGradient(listOf(endLight.other, endLight.main)), size = Size((size.width * (sec / most).toFloat() * grow.value).coerceAtLeast(size.height), size.height), cornerRadius = r) }) } } }
        item("own") { Pane(Modifier.padding(top = 16.dp)) {
            Row(Modifier.fillMaxWidth().press("History settings", RoundedCornerShape(Bend.card)) { nav.push(Place(Kind.Privacy)) }.padding(horizontal = Gap.gutter, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Icon(Glyph.lock, 22.dp, lerp(endLight.main, Color.White, .4f)); Column(Modifier.weight(1f)) { Say("History settings", Type.rowOn, lines = 2); Say("Counted on this phone only.", Type.meta, lines = 3) }; Icon(Glyph.forward, 20.dp, Ink.soft) } } }
    }
}

/** What belongs together, on one pane of dark glass that lets the light of the part through. */
@Composable private fun Pane(modifier: Modifier = Modifier, inside: @Composable () -> Unit) = Column(modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).clip(RoundedCornerShape(Bend.card)).background(Ink.glass).rim(Bend.card).padding(vertical = 6.dp)) { inside() }

/** How long, and what mostly, in words that stay true for a few seconds of music and for none. */
private fun long(seconds: Double) = if (seconds <= 0) "no music" else if (seconds < 60) "under a minute" else lengthWords(seconds)
private fun mostly(b: StatsMath.Bucket, none: String) = b.song?.takeIf { b.seconds > 0 }?.let { "Mostly ${it.name}" } ?: none
/** Every day of the time as a pillar in the colour of its most played song. */
@Composable private fun Days(s: Stats, by: StatsMath.Buckets, light: Glow.Light) {
    val days = s.daily.map { (at, sec) -> StatsMath.Bucket(sec, by.days[at]?.song) }
    Pillars(s.daily.map { it.second }, colours(days, light.main, false), s.daily.map { (at, sec) -> "${date(at, "EEE d MMM")} · ${long(sec)}" }, days.map { mostly(it, "A quiet day") }, days.map { it.song?.art(150).orEmpty() },
        listOf(date(s.daily.first().first), date(s.daily.last().first)), "days-${s.span.name}", "Minutes a day. ${s.best?.let { "Your biggest day was ${date(it.first, "d MMMM")}, ${lengthWords(it.second)}." }.orEmpty()}", "Next day", "Day before")
}

/** The kind of listener, as a small sky, and the hours under it. */
@Composable private fun When(s: Stats, by: StatsMath.Buckets, light: Glow.Light) {
    val peak = s.peak ?: 0; val few = s.plays < 10; val names = by.hours.indices.filter { by.hours[it].seconds >= 60 }
    // Which part of the day wins is judged hour for hour, so the one loudest hour, which the horizon starts on, may stand outside it.
    s.persona?.let { val part = when (it) { "Early bird" -> "Mornings"; "Daytime listener" -> "Daytimes"; "Evening listener" -> "Evenings"; else -> "Late nights" }
        SkyCard(peak, light, if (few) "$it, so far" else it, "$part are your time, most around ${hourWords(peak)}." + if (few) " Only a few plays yet, so this will settle as you listen." else "", s.span.name) }
    val loudest = by.hours.indices.maxByOrNull { by.hours[it].seconds } ?: 0
    Horizon(by.hours, colours(by.hours, light.main, true), s.span.name, "You listen most at ${hourWords(loudest)}. " + names.joinToString { "${hourWords(it)} ${lengthWords(by.hours[it].seconds)}" })
}

@Composable private fun Weekdays(s: Stats, by: StatsMath.Buckets, light: Glow.Light) {
    val days = by.weekdays; val top = days.indices.maxByOrNull { days[it].seconds } ?: 0
    Pillars(days.map { it.seconds }, colours(days, light.main, true), days.mapIndexed { i, d -> "${DAYS[i]} · ${long(d.seconds)}" }, days.map { mostly(it, "Nothing on this day yet") }, days.map { it.song?.art(150).orEmpty() },
        DAYS.map { it.take(1) }, "week-${s.span.name}", "Through the week. You listen most on ${DAYS[top]}s. " + days.indices.filter { days[it].seconds >= 60 }.joinToString { "${DAYS[it]} ${lengthWords(days[it].seconds)}" }, "Next day", "Day before")
}

@Composable fun StatsTopPage(p: Place, key: String) {
    val app = LocalApp.current; val span = Span.entries.firstOrNull { it.name == p.arg.substringAfter(':') } ?: Span.Month; val artists = p.arg.startsWith("artists"); val s = told(span)?.s; val rows = if (artists) s?.artists else s?.songs
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head(p.title); Say(span.label, Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp)) }
        if (rows == null) item("w") { Waiting() } else {
            if (!artists && rows.isNotEmpty()) item("play") { Row(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { Pill("Play", main = true, icon = Glyph.play) { app.player.play(rows.map { it.song }, 0, "Top songs") }; Pill("Save as playlist", icon = Glyph.plus) { val id = app.library.create("Top songs, ${span.label.lowercase()}", rows.map { it.song }); app.nav.push(Place(Kind.Playlist, id, "Top songs")) } } }
            itemsIndexed(rows, { _, r -> r.song.ref + r.name }) { i, r -> Rank(i, r, s?.ranked == true, artists, r.seconds / rows[0].seconds.coerceAtLeast(1.0), span) { if (artists) app.nav.push(Place(Kind.Artist, r.name, r.name)) else app.player.play(rows.map { it.song }, i, "Top songs") } } }
    }
}

/** A place in a list, with a soft bar in the cover's colour as long as its share of the first. The bar and the time count up once. */
@Composable private fun Rank(i: Int, r: Ranked, moved: Boolean, artist: Boolean, share: Double, span: Span, to: Place? = null, run: () -> Unit = {}) { val app = LocalApp.current; val lift = rememberLift(); val art = (if (artist) app.discover.face(r.name) else null) ?: r.song.art(150)
    val move = if (!moved) "" else if (r.before == null) "New" else (r.before - i - 1).let { if (it > 0) "Up $it" else if (it < 0) "Down ${-it}" else "" }
    val grow = drawnIn("rank-${span.name}-$artist-${r.name}"); val time by remember(r) { derivedStateOf { lengthWords(r.seconds * grow.value) } }; val colour = Glow.of(art) ?: Color(0xFF9A9A9A)
    Line(r.name, listOf(if (artist) countOf(r.plays, "play") else r.song.by, time).joinToString(" · "), { if (to != null) lift.open(to, art) else run() }, Modifier.shareBar(share.toFloat(), colour) { grow.value }, hold = if (artist) null else { { app.nav.show(Sheet.SongMenu(r.song)) } }, cover ={ Say("${i + 1}", Type.rowOn, Modifier.width(24.dp)); Cover(art, Gap.cover, Modifier.leaves(lift, to), round = artist) }) { if (move.isNotEmpty()) Say(move, Type.meta, Modifier.padding(horizontal = 12.dp)) } }
@Composable private fun Fact(a: String, b: String) = Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 9.dp), Arrangement.spacedBy(12.dp)) { Say(a, Type.row, Modifier.weight(1f), 2); Say(b, Type.row.copy(color = Ink.soft, textAlign = TextAlign.End), Modifier.weight(1.2f), 2) }
/** No music in this time yet: the same page with its true number, and the way to change it. */
@Composable private fun Nothing(span: Span, light: Glow.Light) { val app = LocalApp.current; val on = app.settings.learning; val songs = app.library.recent.ifEmpty { app.discover.forYou }
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 28.dp), Arrangement.spacedBy(4.dp)) { Say("0 min", type(62, FontWeight.Bold, Ink.soft, 66f)); Say(if (span == Span.All) "Listened so far." else "Listened in this time.", type(28, FontWeight.SemiBold, Color.White.copy(alpha = .62f)), lines = 2)
        Say(if (on) "Every song you hear adds to it." else "Listening history is off, so nothing is counted.", Type.row.copy(color = Ink.soft), Modifier.padding(top = 10.dp, bottom = 18.dp), 4)
        if (!on) Pill("Turn it on", main = true) { app.nav.push(Place(Kind.Privacy)) } else if (songs.isNotEmpty()) Pill("Play something", main = true, icon = Glyph.play) { app.player.play(songs, 0, "Your listening") } }
    SkyCard(hour, light, "Your sky is waiting", "Play a few songs and your hours, artists and colours will show up here.", "empty") }
