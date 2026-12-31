package com.peterish8.luvlyrics.ui

import android.content.pm.PackageManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.live.Refused
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Near
import com.peterish8.luvlyrics.social.Pal
import com.peterish8.luvlyrics.social.Read
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

private class Seen(val rssi: Int, val at: Long)

/** Friends who are beside you. It looks and is seen only while this page is on screen. */
@Composable fun NearPage(key: String) {
    val app = LocalApp.current; val context = LocalContext.current; val permit = LocalPermit.current; val edges = LocalEdges.current
    Needs(Friends.ME)
    val named = app.friends.me?.name != null
    fun granted() = Near.permissions().all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var allowed by remember { mutableStateOf(granted()) }; var refused by remember { mutableStateOf(false) }; var trouble by remember { mutableStateOf<String?>(null) }; var round by remember { mutableStateOf(0) }
    val seen = remember { mutableStateMapOf<String, Seen>() }; val whose = remember { mutableStateMapOf<String, Pal>() }
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    // Back from the phone's own settings with the permission, or with Bluetooth on: look again.
    LifecycleResumeEffect(Unit) { allowed = granted(); round++; onPauseOrDispose { } }
    fun ask(left: List<String>) { val next = left.firstOrNull() ?: run { allowed = granted(); round++; return }; permit(next) { yes -> if (yes) ask(left.drop(1)) else refused = true } }
    if (named && allowed) {
        Needs(Friends.INCOMING)
        LifecycleResumeEffect(round) {
            var stop = {}
            val job = app.scope.launch {
                trouble = Near.trouble(context); if (trouble != null) return@launch
                while (true) {
                    val o = try { withTimeoutOrNull(15_000) { app.friends.tell("nearby:open") as? JSONObject } } catch (e: Refused) { null }
                    if (o == null) { trouble = "Nearby didn’t start. Check your connection and try again."; return@launch }
                    trouble = null; stop()
                    stop = Near.start(context, o.optString("token"), { token, rssi -> seen[token] = Seen(rssi, System.currentTimeMillis()) }) { trouble = "This phone can’t look for others right now." }
                    // A new token shortly before the old one runs out.
                    delay((o.optLong("expiresAt") - System.currentTimeMillis() - 10_000).coerceIn(30_000, 170_000))
                }
            }
            onPauseOrDispose { job.cancel(); stop(); seen.clear(); whose.clear(); app.friendly { tell("nearby:close") } }
        }
        LaunchedEffect(Unit) {
            val asked = HashSet<String>()
            while (true) {
                delay(2_000); clock = System.currentTimeMillis()
                val new = seen.keys.filter { it !in asked }.take(8)
                if (new.isEmpty()) continue
                try {
                    val a = withTimeoutOrNull(10_000) { app.friends.tell("nearby:who", "tokens" to JSONArray(new)) } as? JSONArray
                    if (a != null) { asked += new; for (o in a.objects()) Read.pal(o.optJSONObject("from"))?.let { whose[o.optString("token")] = it } }
                } catch (e: CancellationException) { throw e } catch (e: Refused) { }
            }
        }
    }
    val here = whose.entries.mapNotNull { (token, pal) -> seen[token]?.takeIf { clock - it.at < 12_000 }?.let { Triple(token, pal, it.rssi) } }.sortedByDescending { it.third }.distinctBy { it.second.name }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = edges.bottom)) {
        item("head") { Head("Nearby") }
        if (!app.account.signedIn) item("guest") { Empty("Friends beside you", "You need an account so a friend knows it’s you.", "Sign in") { app.signIn() } }
        else if (app.friends.me == null) item("wait") { Waiting(2, "Getting your friends") }
        else if (!named) item("name") { NameForm() }
        else if (!allowed) item("ask") { Empty("Find friends beside you", if (refused) "Bluetooth wasn’t allowed. You can allow it in the phone’s settings, or send a friend your name." else "Your phone says it is here with a code that changes every few minutes. Only friends can tell it is you, and only while this page is open. " + if (android.os.Build.VERSION.SDK_INT < 31) "This version of Android calls it location. Nothing reads where you are." else "", if (refused) "Open settings" else "Allow Bluetooth") { if (refused) { refused = false; app.openSettings() } else ask(Near.permissions()) } }
        else {
            trouble?.let { t -> item("trouble") { Column { Notice(t); Pill("Try again", Modifier.padding(horizontal = Gap.gutter)) { trouble = null; round++ } } } }
            if (here.isEmpty()) item("none") { if (trouble == null) Empty("Looking", "Ask your friend to open Nearby too.") }
            items(here, { it.second.name }) { (token, pal, rssi) -> NearFriend(pal, Near.closeness(rssi), pal.name == here.first().second.name) { app.friendly { knock(pal, token) } } }
        }
        item("code") { Go("Use your name instead", "Send it to a friend and they can ask you") { app.nav.push(Place(Kind.Friends)) } }
    }
}

/** A light that comes in from the edge and nearer as the signal grows. Only the nearest one glows. With less motion it stays put. */
@Composable fun NearFriend(pal: Pal, close: Float, glows: Boolean, jam: () -> Unit) {
    val moves = LocalMoves.current; val light = LocalLight.current
    val at by animateFloatAsState(close, if (moves.calm) snap() else moves.settle(), label = "near")
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 10.dp)) {
        val far = if (moves.calm) 0f else with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth / 3).toPx() }
        Row(Modifier.graphicsLayer { translationX = far * (1 - at); alpha = .55f + .45f * at }.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).drawBehind { if (glows) drawCircle(Brush.radialGradient(listOf(light.main.copy(alpha = .55f), Color.Transparent))) }, Alignment.Center) { Initial(pal) }
            Say("${pal.displayName} is here. Jam?", Type.row, Modifier.weight(1f).widthIn(min = 80.dp), 4)
            Pill("Jam", main = true, onClick = jam)
        }
    }
}
