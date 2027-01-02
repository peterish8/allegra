package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.peterish8.luvlyrics.social.Pal

private val Rose = Color(0xFFB5246A); private val Violet = Color(0xFF6A2FC9); private val Sea = Color(0xFF14589E)

/** A person asking, on a card whose colours drift: who they are, what they want and the two answers. */
@Composable internal fun Invitation(who: Pal, says: String, yes: String, modifier: Modifier = Modifier, accept: () -> Unit, no: String? = null, decline: () -> Unit = {}, more: (() -> Unit)? = null) {
    val calm = LocalMoves.current.calm; val drift = remember { Animatable(0f) }
    LaunchedEffect(calm) { if (!calm) drift.animateTo(1f, infiniteRepeatable(tween(5_000, easing = LinearEasing), RepeatMode.Reverse)) }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Bend.card)).drawBehind {
            val shift = size.width * drift.value
            drawRect(Brush.linearGradient(listOf(Rose, Violet, Sea, Violet), Offset(shift - size.width, 0f), Offset(shift + size.width, size.height)))
        }.rim(Bend.card).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // A touch on the person opens what else can be done, blocking among it.
        Row(if (more == null) Modifier else Modifier.press("More about ${who.displayName}", run = more), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Initial(who, 56.dp)
            Column(Modifier.weight(1f)) { Say(who.displayName, type(20, FontWeight.Bold), lines = 2); Say(says, type(13, color = Color.White), lines = 3) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(yes, Modifier.weight(1f), main = true, onClick = accept)
            if (no != null) Pill(no, Modifier.weight(1f), onClick = decline)
        }
    }
}

/** A friend request, wherever the listener is in the app. The Friends page shows its own. */
@Composable fun InviteCard() {
    val app = LocalApp.current; if (app.nav.top?.kind == Kind.Friends || app.nav.deck != Deck.Closed) return
    val ask = app.friends.circle.asks.firstOrNull() ?: return
    val moves = LocalMoves.current; val k = remember(ask.name) { Animatable(0f) }
    LaunchedEffect(ask.name) { k.animateTo(1f, if (moves.calm) moves.fade() else moves.open()) }
    Box(Modifier.fillMaxWidth().padding(top = LocalEdges.current.top + 10.dp, start = 12.dp, end = 12.dp), Alignment.TopCenter) {
        Invitation(ask, "@${ask.name} wants to be friends", "Accept",
            Modifier.widthIn(max = 520.dp).graphicsLayer { alpha = k.value.coerceIn(0f, 1f); if (!moves.calm) translationY = (k.value - 1) * size.height },
            { app.friendly({ app.say("You and ${ask.displayName} are friends") }) { tell("friends:answer", "name" to ask.name, "yes" to true) } },
            "Not now", { app.friendly { tell("friends:answer", "name" to ask.name, "yes" to false) } }) { app.nav.show(Sheet.PalMenu(ask.name)) }
    }
}

/** The squares of a QR code for [text], without its quiet border. */
internal fun qrSquares(text: String): BitMatrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))

/** [text] as a code any camera reads: deep colours on white, so the gradient never costs it its contrast. */
@Composable internal fun QrCode(text: String, said: String, modifier: Modifier = Modifier) {
    val squares = remember(text) { qrSquares(text) }
    Box(modifier.clip(RoundedCornerShape(Bend.card)).background(Color.White).padding(18.dp).semantics { contentDescription = said }) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val n = squares.width; val cell = size.width / n
            val ink = Brush.linearGradient(listOf(Rose, Violet, Sea), Offset.Zero, Offset(size.width, size.height))
            // Squares touch, with only their corners softened: a scanner must read them as one shape.
            for (y in 0 until n) for (x in 0 until n) if (squares.get(x, y)) drawRoundRect(ink, Offset(x * cell, y * cell), Size(cell + .5f, cell + .5f), CornerRadius(cell * .2f))
        }
    }
}
