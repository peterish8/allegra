package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Span
import com.peterish8.luvlyrics.core.Stats
import com.peterish8.luvlyrics.core.lengthWords
import kotlin.math.abs
import kotlin.math.roundToInt

/** Light that rises from the foot of a page in the colours of the top song. It goes as the page is scrolled, so lists stay on black. */
fun DrawScope.dawn(l: Glow.Light, k: Float) { if (k <= 0f) return; val w = size.width; val h = size.height
    fun pool(c: Color, x: Float, y: Float, rx: Float, ry: Float, a: Float) = withTransform({ scale(1f, ry / rx, Offset(x, y)) }) { drawCircle(Brush.radialGradient(0f to c.copy(alpha = a * k), .45f to c.copy(alpha = a * .55f * k), 1f to Color.Transparent, center = Offset(x, y), radius = rx), rx, Offset(x, y)) }
    pool(lerp(l.main, Color.Black, .20f), w * .28f, h * .98f, w * 1.05f, h * .62f, .92f); pool(lerp(l.other, Color.Black, .22f), w * .92f, h * 1.02f, w * .8f, h * .40f, .80f) }

/** The three numbers that say it all, large and in the colours of the top song. They count up once, when [fresh]; the figures keep their width, so nothing trembles. */
@Composable fun Figures(s: Stats, l: Glow.Light, fresh: Boolean, modifier: Modifier = Modifier) {
    val moves = LocalMoves.current; val up = remember(s.span) { Animatable(if (fresh && !moves.calm) 0f else 1f) }; LaunchedEffect(s.span) { up.animateTo(1f, moves.count()) }; val k = up.value
    val bright = lerp(l.main, Color.White, .25f); val second = lerp(l.other, Color.White, .35f); val c = s.change; val p = c?.let { (it * 100).roundToInt() }
    Column(modifier) {
        if (p != null && p != 0) One("${(abs(p) * k).roundToInt()}%", bright, if (p > 0) Glyph.run else Glyph.down, if (p > 0) "More than ${before(s.span)}" else "Less than ${before(s.span)}", "${abs(p)}%")
        if (s.average >= 60) One(lengthWords(s.average * k), second, Glyph.clock, "A day, on average", lengthWords(s.average))
        Column(Modifier.padding(top = 34.dp).clearAndSetSemantics { contentDescription = "${lengthWords(s.seconds)} listened, ${s.made()}" }, Arrangement.spacedBy(2.dp)) {
            val big = lengthWords(s.seconds * k); Say(big, type(if (big.length > 10) 50 else 62, FontWeight.Bold, line = 66f).copy(fontFeatureSettings = "tnum", brush = Brush.verticalGradient(listOf(bright, Color.White))))
            Say("Listened,", type(28, FontWeight.SemiBold, Color.White.copy(alpha = .62f)))
            Say(buildAnnotatedString { fun n(v: String, w: String) { withStyle(SpanStyle(Color.White, fontWeight = FontWeight.Bold)) { append(v) }; append(w) }; n("${s.songCount}", if (s.songCount == 1) " song, " else " songs, "); n("${s.artistCount}", if (s.artistCount == 1) " artist" else " artists"); if (s.streak > 1) { append(" and "); n("${s.streak}", " days in a row") } }, type(17, FontWeight.SemiBold, Color.White.copy(alpha = .62f), 27f), Modifier.padding(top = 8.dp), 3) }
    }
}
private fun before(s: Span) = when (s) { Span.Week -> "the week before"; Span.Month -> "the 4 weeks before"; Span.Half -> "the 6 months before"; else -> "the time before" }
@Composable private fun One(n: String, c: Color, icon: Path, text: String, whole: String) = Column(Modifier.padding(top = 18.dp).clearAndSetSemantics { contentDescription = "$whole. $text" }) { Say(n, type(50, FontWeight.Normal, c, 54f).copy(fontFeatureSettings = "tnum"))
    Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(icon, 19.dp, c); Say(text, type(16)) } }
