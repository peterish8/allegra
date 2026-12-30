package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as mix
import androidx.core.content.res.ResourcesCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.Stats
import com.peterish8.luvlyrics.core.Week
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.lengthWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The week in one sentence, with the song it is about. A touch plays that song, or opens the artist. */
@Composable fun WeekLine(w: Week, light: Glow.Light) { val app = LocalApp.current; val lift = rememberLift(); val to = w.artist?.let { Place(Kind.Artist, it, it) }; val art = (w.artist?.let { app.discover.face(it) } ?: w.song?.art(500)).orEmpty(); val name = lerp(light.main, Color.White, .45f)
    Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 10.dp).then(if (w.song == null) Modifier else Modifier.press("${w.text} ${if (to != null) "Open ${w.name}" else "Play it"}", RoundedCornerShape(Bend.card)) { if (to != null) lift.open(to, art) else app.player.play(w.song, "Your listening") }).padding(vertical = 6.dp, horizontal = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        if (w.song != null) Cover(art, 72.dp, Modifier.leaves(lift, to), 18.dp, w.artist != null)
        Say(buildAnnotatedString { append(w.before); withStyle(SpanStyle(name, fontWeight = FontWeight.Bold)) { append(w.name) }; append(w.after) }, type(21, FontWeight.SemiBold, line = 27f), Modifier.weight(1f), 6) } }

/* ---------- cards to leaf through ---------- */

private class Insight(val label: String, val title: String, val under: String, val art: String, val says: String, val face: @Composable () -> Unit = {}, val run: (() -> Unit)?)
internal fun hourWords(h: Int) = when (h) { 0 -> "midnight"; 12 -> "noon"; in 1..11 -> "$h am"; else -> "${h - 12} pm" }

/** What stands out, one card at a time, with the next one looking round the corner. */
@Composable fun Insights(s: Stats) { val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current; val pic = if (LocalDensity.current.fontScale > 1.4f) 84.dp else 128.dp; val artist = s.artists.firstOrNull(); val face = artist?.let { app.discover.face(it.name) ?: it.song.art(500) }; val lift = rememberLift()
    val cards = remember(s, face) { listOfNotNull(
        s.songs.firstOrNull()?.let { t -> Insight("Top song", t.name, "${countOf(t.plays, "play")} · ${lengthWords(t.seconds)}", t.song.art(500), "Play ${t.name}") { app.player.play(t.song, "Your listening") } to @Composable { Cover(t.song.art(500), pic, corner = Bend.card, first = t.song.art(150)) } },
        artist?.let { a -> val to = Place(Kind.Artist, a.name, a.name); Insight("Top artist", a.name, "${countOf(a.plays, "play")} · ${lengthWords(a.seconds)}", face.orEmpty(), "Open ${a.name}") { lift.open(to, face.orEmpty()) } to @Composable { Cover(face.orEmpty(), pic, Modifier.leaves(lift, to), round = true) } },
        s.persona?.let { p -> Insight("When you listen", p, "Mostly around ${hourWords(s.peak ?: 0)}", "", "", run = null) to @Composable { Clock(s.clock, pic) } },
        s.highlight?.let { (r, new) -> Insight(if (new) "New to you" else "On repeat", r.name, if (new) "You played it ${r.plays} times" else "You keep coming back to it", r.song.art(500), "Play ${r.name}") { app.player.play(r.song, "Your listening") } to @Composable { Cover(r.song.art(500), pic, corner = Bend.card, first = r.song.art(150)) } },
        s.best?.takeIf { s.daily.size > 1 && it.second >= 600 }?.let { (at, sec) -> val d = Date(at); Insight("Biggest day", lengthWords(sec), SimpleDateFormat("EEEE", Locale.getDefault()).format(d), "", "", run = null) to @Composable { Number(SimpleDateFormat("d", Locale.getDefault()).format(d), SimpleDateFormat("MMM", Locale.getDefault()).format(d), pic) } },
        s.newSongs.takeIf { it > 0 && it < s.songCount }?.let { n -> Insight("Discovered", countOf(n, "new song"), "From ${countOf(s.newArtists, "new artist")}".takeIf { s.newArtists > 0 } ?: "By artists you know", "", "", run = null) to @Composable { Number("$n", if (n == 1) "song" else "songs", pic) } },
    ).map { (i, f) -> Insight(i.label, i.title, i.under, i.art, i.says, f, i.run) } }
    if (cards.isEmpty()) return; val pager = rememberPagerState { cards.size }; val scale = LocalDensity.current.fontScale; val wide = LocalConfiguration.current.screenWidthDp.dp
    val each = (wide - Gap.gutter * 2 - 26.dp).coerceAtMost(420.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.fillMaxWidth(), PaddingValues(horizontal = Gap.gutter), PageSize.Fixed(each), beyondViewportPageCount = 1, pageSpacing = 10.dp, verticalAlignment = Alignment.CenterVertically) { i -> val c = cards[i]; val glow = Glow.of(c.art.ifEmpty { null })
            Box(Modifier.graphicsLayer { val off = abs(pager.currentPage - i + pager.currentPageOffsetFraction).coerceAtMost(1f); if (!moves.calm) { val k = 1 - .05f * off; scaleX = k; scaleY = k }; alpha = 1 - .35f * off }.fillMaxWidth()
                .then(if (c.run != null) Modifier.press("${c.label}: ${c.title}. ${c.says}", RoundedCornerShape(Bend.sheet), give = .985f, run = c.run) else Modifier.clip(RoundedCornerShape(Bend.sheet)).semantics(true) { contentDescription = "${c.label}: ${c.title}. ${c.under}" }).semantics { stateDescription = "${i + 1} of ${cards.size}" }
                .background(Ink.card).drawBehind { glow?.let { val at = Offset(82.dp.toPx(), size.height / 2); val r = size.height * .95f; drawCircle(Brush.radialGradient(0f to it.copy(alpha = .42f), 1f to Color.Transparent, center = at, radius = r), r, at) } }.rim(Bend.sheet)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 168.dp).height((168 * mix(1f, scale, .7f)).dp).padding(horizontal = 18.dp, vertical = 14.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) { c.face()
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) { Say(c.label, Type.meta.copy(color = Color.White.copy(alpha = .72f))); Say(c.title, type(20, FontWeight.Bold, line = 25f), lines = 3); Say(c.under, Type.meta.copy(color = Color.White.copy(alpha = .72f)), lines = 3) } } } }
        Row(Modifier.clearAndSetSemantics { }, Arrangement.spacedBy(6.dp)) { for (i in cards.indices) Box(Modifier.graphicsLayer { val on = 1 - abs(pager.currentPage - i + pager.currentPageOffsetFraction).coerceAtMost(1f); alpha = .3f + .7f * on; val k = 1 + .25f * on; scaleX = k; scaleY = k }.size(6.dp).clip(CircleShape).background(Color.White)) }
    } }

/** The hours of a day in a ring, midnight on top. The longer the ray, the more music. */
@Composable private fun Clock(hours: DoubleArray, wide: Dp) { val top = hours.max().coerceAtLeast(1.0); Box(Modifier.size(wide).drawBehind { val m = Offset(size.width / 2, size.height / 2); val inner = size.width * .24f; val room = size.width * .25f
    for (h in 0..23) { val a = -PI / 2 + h * PI / 12; val k = (hours[h] / top).toFloat(); val d = Offset(cos(a).toFloat(), sin(a).toFloat()); drawLine(Color.White, m + d * inner, m + d * (inner + 3.dp.toPx() + room * k), 5.dp.toPx(), StrokeCap.Round, alpha = if (k >= 1f) 1f else .20f + .5f * k) } }, Alignment.Center) { Icon(Glyph.clock, 24.dp, Color.White.copy(alpha = .7f)) } }
@Composable private fun Number(big: String, small: String, wide: Dp) = Column(Modifier.width(wide).clearAndSetSemantics { }, Arrangement.Center, Alignment.CenterHorizontally) { Say(big, type(if (big.length > 3 || wide < 100.dp) 36 else 64, FontWeight.Bold, line = 68f)); Say(small, Type.row.copy(color = Color.White.copy(alpha = .72f))) }

/* ---------- the numbers as a picture, for sending ---------- */

private suspend fun picture(app: App, url: String): Bitmap? = if (url.isEmpty()) null else (SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(url).size(480).allowHardware(false).build()) as? SuccessResult)?.image?.toBitmap()

/** The page's own look on one picture: the light of the top song from below, the hours, what they were made of. It works without a network, only with fewer covers. */
suspend fun statsCard(app: App, s: Stats, week: Week?): File { val song = s.songs.firstOrNull(); val artist = s.artists.firstOrNull(); val art = song?.song?.art(500).orEmpty(); val light = Glow.seek(app, song?.song?.art(150).orEmpty()) ?: Glow.Light(Color(0xFF9A9A9A), Color(0xFF6E6E6E)); val face = picture(app, artist?.let { app.discover.face(it.name) ?: it.song.art(500) }.orEmpty()); val cover = picture(app, art)
    return withContext(Dispatchers.Default) { val w = 1080f; val h = 1350f; val b = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(android.graphics.Color.BLACK)
        val bold = ResourcesCompat.getFont(app, R.font.geist_bold) ?: Typeface.DEFAULT_BOLD; val half = ResourcesCompat.getFont(app, R.font.geist_semibold) ?: Typeface.DEFAULT_BOLD; val plain = ResourcesCompat.getFont(app, R.font.geist_regular) ?: Typeface.DEFAULT; val p = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        fun pool(col: Color, x: Float, y: Float, rx: Float, ry: Float, a: Float) { p.shader = RadialGradient(0f, 0f, 1f, intArrayOf(col.copy(alpha = a).toArgb(), col.copy(alpha = a * .55f).toArgb(), col.copy(alpha = 0f).toArgb()), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(rx, ry); postTranslate(x, y) }) }; c.drawRect(0f, 0f, w, h, p); p.shader = null }
        pool(lerp(light.main, Color.Black, .20f), w * .28f, h * .98f, w * 1.05f, h * .62f, .92f); pool(lerp(light.other, Color.Black, .22f), w * .92f, h * 1.02f, w * .8f, h * .42f, .80f)
        fun say(t: CharSequence, x: Float, y: Float, size: Float, face: Typeface, color: Int, wide: Float, lines: Int = 1): Float { p.textSize = size; p.typeface = face; p.color = color; val l = StaticLayout.Builder.obtain(t, 0, t.length, p, wide.toInt()).setMaxLines(lines).setEllipsize(android.text.TextUtils.TruncateAt.END).setIncludePad(false).setAlignment(Layout.Alignment.ALIGN_NORMAL).build(); c.save(); c.translate(x, y); l.draw(c); c.restore(); return y + l.height }
        val white = android.graphics.Color.WHITE; val soft = 0xB8FFFFFF.toInt(); val x = 84f; val wide = w - 2 * x; val date = SimpleDateFormat("d MMM", Locale.getDefault())
        say("My listening", x, 84f, 46f, bold, white, wide); say("${s.span.label}, ${date.format(Date(s.from))} – ${date.format(Date(s.to))}", x, 146f, 36f, plain, soft, wide)
        // The hours, as large as they fit, in the colours of the top song.
        val big = lengthWords(s.seconds); p.typeface = bold; p.textSize = 210f; while (p.measureText(big) > wide) p.textSize -= 6f; p.color = white; p.shader = LinearGradient(0f, 250f, 0f, 250f + p.textSize, lerp(light.main, Color.White, .25f).toArgb(), white, Shader.TileMode.CLAMP); val base = 250f + p.textSize * .82f; c.drawText(big, x - 6f, base, p); p.shader = null
        var y = say("Listened,", x, base + 34f, 76f, half, soft, wide); y = say(s.made().toString(), x, y + 14f, 44f, half, white, wide, 2)
        fun tile(bmp: Bitmap?, left: Float, round: Boolean, label: String, name: String) { val side = 270f; val top = 740f; val r = RectF(left, top, left + side, top + side); val corner = if (round) side / 2 else 56f; p.color = 0xFF1C1C1C.toInt(); c.drawRoundRect(r, corner, corner, p)
            if (bmp != null) { p.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { val k = side / minOf(bmp.width, bmp.height); setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(left - (bmp.width * k - side) / 2, top - (bmp.height * k - side) / 2) }) }; p.color = white; c.drawRoundRect(r, corner, corner, p); p.shader = null }
            say(name, left, say(label, left, top + side + 26f, 32f, plain, soft, 420f) + 2f, 42f, bold, white, 420f, 2) }
        if (song != null) tile(cover, x, false, "Top song", song.name); if (artist != null) tile(face, w / 2 + 24f, true, "Top artist", artist.name)
        val foot = 1218f; if (week != null) say(week.text, x, foot, 36f, half, white, wide - 220f, 2); p.textSize = 36f; p.typeface = bold; p.color = white; c.drawText("LuvLyrics", w - x - p.measureText("LuvLyrics"), foot + 36f, p)
        val dir = File(app.cacheDir, "share").apply { mkdirs() }; File(dir, "listening.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() } } }
fun Stats.made(): String = "${countOf(songCount, "song")}, ${countOf(artistCount, "artist")}" + if (streak > 1) " and $streak days in a row" else ""
