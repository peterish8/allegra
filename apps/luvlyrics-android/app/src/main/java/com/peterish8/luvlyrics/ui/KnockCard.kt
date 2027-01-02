package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Knock
import com.peterish8.luvlyrics.social.Knocking
import com.peterish8.luvlyrics.social.answered
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Opens a LuvLink, or uses the one this phone hosts, and hands its code to the knocker. */
fun letIn(app: App, k: Knock) { app.scope.launch {
    val r = app.room
    if (r.on && !r.hosting) return@launch app.say("Leave this LuvLink first, then you can let ${k.who.displayName} in")
    if (!r.on) r.create() else if (r.code == null) r.newCode()
    val code = withTimeoutOrNull(20_000) { snapshotFlow { r.code ?: r.problem?.let { "" } }.filterNotNull().first() }
    if (code.isNullOrEmpty()) app.say(r.problem ?: "The room didn’t open. Try again.")
    else app.friendly({ app.nav.push(Place(Kind.LuvLink)) }) { tell("knocks:letIn", "id" to k.id, "code" to code) }
} }

/** Takes back what this phone asked. The server may have forgotten it already, so nothing is said about that. */
fun stopAsking(app: App) { val k = app.friends.knocking ?: return; app.friends.knocking = null; if (!k.over) app.scope.launch { runCatching { withTimeoutOrNull(15_000) { app.friends.tell("knocks:cancel", "id" to k.id) } } } }

/** What lies over every page: somebody at the door, the knock this phone has out, and the answer to a friend's moment. */
@Composable fun FriendsOverlay(behind: Behind) {
    val app = LocalApp.current; val f = app.friends; val edges = LocalEdges.current
    var put by remember { mutableStateOf(emptySet<String>()) }
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    // A guest in a room cannot let anybody in, so nobody knocks there.
    val at = if (app.room.on && !app.room.hosting) null else f.incoming.firstOrNull { it.endsAt > clock && it.id !in put }
    val out = f.knocking.takeIf { !app.room.on }
    // Inside a room there is nothing left to ask for, whichever way this phone came in.
    LaunchedEffect(app.room.on, f.knocking?.id) { if (app.room.on && f.knocking != null) stopAsking(app) }
    // Time passing is nothing the server says, so it is looked at here while there is something to run out.
    LaunchedEffect(at?.id, out?.id, out?.over) { while (at != null || (out != null && !out.over)) { delay(500); clock = System.currentTimeMillis() } }
    SideEffect { behind.card = at != null }
    if (out != null && !out.over) {
        Needs(Friends.SENT)
        val code = answered(out, f.sent, clock)
        LaunchedEffect(out.id, code) {
            when { code == null -> Unit
                code.isEmpty() -> f.knocking = out.copy(over = true)
                else -> { f.knocking = null; app.room.join(code); app.nav.push(Place(Kind.LuvLink)); app.friendly { tell("knocks:cancel", "id" to out.id) } } }
        }
    }
    LaunchedEffect(out?.id, out?.over) { if (out?.over == true) { delay(4_000); if (f.knocking?.id == out.id) f.knocking = null } }
    val view = LocalView.current
    // Two short pulses, like knuckles on a door.
    LaunchedEffect(at?.id) { if (at != null) { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); delay(160); view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) } }
    Box(Modifier.fillMaxSize().padding(top = edges.top + 8.dp, start = 12.dp, end = 12.dp), Alignment.TopCenter) {
        if (at != null) KnockCard(at, behind, { put = put + at.id; letIn(app, at) }) { put = put + at.id; app.friendly { tell("knocks:later", "id" to at.id) } }
        // Their own card says it too, and better.
        else if (out != null && (app.nav.sheet as? Sheet.Pal)?.name != out.to.name) WaitingCard(out) { stopAsking(app) }
    }
    val opened = f.opened
    if (opened != null && app.player.song?.ref == opened.moment.song.ref && app.nav.sheet == null && app.nav.deck != Deck.Closed) Box(Modifier.fillMaxSize().padding(bottom = edges.bottom), Alignment.BottomCenter) {
        ReplyCard(opened, { emoji -> app.friendly({ f.opened = opened.copy(mine = emoji); app.say("Sent to ${opened.from.displayName}") }) { tell("moments:react", "id" to opened.moment.id, "emoji" to emoji) } },
            { app.nav.show(Sheet.SongBack(opened.moment.id)) }, { f.opened = null }, Modifier.widthIn(max = 520.dp))
    }
}

/** It comes down from the top, or only fades with less motion. */
@Composable private fun arriving(): Modifier { val moves = LocalMoves.current; val k = remember { Animatable(0f) }; LaunchedEffect(Unit) { k.animateTo(1f, moves.open()) }
    return Modifier.graphicsLayer { alpha = k.value.coerceIn(0f, 1f); if (!moves.calm) translationY = (k.value - 1) * 96.dp.toPx() } }

@Composable fun KnockCard(k: Knock, behind: Behind, yes: () -> Unit, no: () -> Unit) {
    var home by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.onGloballyPositioned { home = it.positionInRoot() }) {
        Column(arriving().widthIn(max = 520.dp).fillMaxWidth().frosted(behind, Bend.card) { home }.semantics { liveRegion = LiveRegionMode.Assertive }.padding(14.dp), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Initial(k.who); Say("${k.who.displayName} wants to join you", Type.rowOn, Modifier.weight(1f), 3) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Let in", main = true, onClick = yes); Pill("Later", onClick = no) }
        }
    }
}

@Composable fun WaitingCard(k: Knocking, close: () -> Unit) {
    Row(arriving().widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.raised).rim(Bend.card).semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Say(if (k.over) "No answer this time" else "Waiting for ${k.to.displayName}", Type.rowOn, Modifier.weight(1f), 3)
        IconKey(Glyph.close, if (k.over) "Close" else "Stop asking", color = Ink.soft, onClick = close)
    }
}
