package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.social.Pal

/**
 * The friends, behind the top of Stream: pull the page and hold, and they come down, just their faces, whoever is listening
 * first. [top] clears the status bar. Back or a swipe up puts them away.
 */
@Composable fun FriendsWall(open: Boolean, pals: List<Pal>, signedIn: Boolean, top: Dp, close: () -> Unit) {
    val app = LocalApp.current; val calm = LocalMoves.current.calm
    // A friend's card lies over the faces, so it goes first.
    BackHandler(open && LocalAwake.current.value && app.nav.sheet == null, close)
    AnimatedVisibility(open, enter = if (calm) fadeIn() else expandVertically(spring(.78f, 300f), Alignment.Bottom) + fadeIn(tween(260)), exit = if (calm) fadeOut() else shrinkVertically(spring(1f, 420f), Alignment.Bottom) + fadeOut(tween(180))) {
        // Friends is only touched once they are pulled down: the first picture must not build it.
        val f = app.friends
        // A song ends without anything changing, so the clock is looked at again while the faces are out.
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(f.hearing, f.moments) { while (true) { now = System.currentTimeMillis(); delay(5_000) } }
        var rooms by remember { mutableStateOf(false) }
        val canSwitch = signedIn && app.online && !app.room.on
        AnimatedContent(rooms && canSwitch, Modifier.fillMaxWidth().padding(top = top + 10.dp, bottom = 2.dp)
            .pointerInput(canSwitch) {
                if (!canSwitch) return@pointerInput
                var travel = 0f
                detectVerticalDragGestures(onDragStart = { travel = 0f }, onDragEnd = {
                    if (travel > 26.dp.toPx()) rooms = true
                    if (travel < -26.dp.toPx()) rooms = false
                }) { change, dy -> change.consume(); travel += dy }
            }, transitionSpec = {
                if (calm) fadeIn() togetherWith fadeOut()
                else {
                    val direction = if (targetState) -1 else 1
                    (slideInVertically { direction * it } + fadeIn()) togetherWith
                        (slideOutVertically { -direction * it } + fadeOut())
                }
            }, label = "Friends and rooms") { showingRooms ->
            if (showingRooms) RoomMotion { RoomStrip(close) }
            else if (pals.isNotEmpty()) FriendRecords(f.inOrder(pals, now), now)
            // Asked for only now, so for a moment there is nothing to show: the room is held.
            else if (signedIn && app.online && !f.listed && !(f.me != null && f.me?.name == null)) Box(Modifier.height(84.dp))
            else Say(if (!app.online) "You’re offline" else if (signedIn) "Add a friend" else "Sign in to see friends", Type.meta, Modifier.press("Friends", RoundedCornerShape(Bend.small)) { if (signedIn) app.nav.push(Place(Kind.Friends)) else app.signIn() }.padding(horizontal = Gap.gutter, vertical = 14.dp))
        }
    }
}
