package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.live.Device
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Where the music plays. Choosing a device moves it there from the same second. */
@Composable fun DevicesSheet() {
    val app = LocalApp.current; val c = app.connect; val v = c.view; val run = rememberCoroutineScope(); var moving by remember { mutableStateOf<String?>(null) }; var problem by remember { mutableStateOf<String?>(null) }
    if (!app.account.signedIn) { SheetTitle("Devices", "Sign in to play on your other devices and control them from here."); Pill("Sign in", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), true) { app.signIn() }; return }
    val a = v.active; val gone = a != null && !v.here && !v.online
    SheetTitle("Devices", when { app.together -> "You’re in a LuvLink, so the music stays with the room."; !v.ready -> if (app.online) "Looking for your devices" else "You’re offline. Your devices show up when you’re back."; gone -> "${a?.name} went offline. Choose this phone to carry on from where it stopped."; a != null && !v.idle -> "Playing on ${if (v.here) "this phone" else a.name}"; else -> "Play something and it shows up on all of them." })
    val on = v.now.song; if (on != null && a != null && !v.idle) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).clip(RoundedCornerShape(Bend.card)).background(Ink.control).rim(Bend.card).padding(10.dp).semantics(true) { }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(on.art(150), 52.dp); Column(Modifier.weight(1f)) { Say(on.name, Type.rowOn); Say(on.by, Type.meta) }; Box(Modifier.padding(end = 8.dp)) { Bars(v.now.playing && !gone) } }
    if (v.far) Say("Volume on ${a?.name}", Type.meta, Modifier.padding(start = 20.dp, top = 6.dp).clearAndSetSemantics { })
    if (v.far) Slide("Volume on ${a?.name}", v.now.volume.toFloat(), "Quiet", "Loud", { "${(it * 100).roundToInt()}%" }) { c.volume(it) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (!v.ready && app.online && v.devices.isEmpty()) Waiting(2)
        for (d in v.devices.sortedBy { !c.isMe(it) }) {
            val me = c.isMe(d); val here = v.activeId == d.id && !v.idle; val nothing = v.now.song == null; val can = d.online && d.canPlay && !here && !app.together && moving == null && (!nothing || me)
            val under = when { moving == d.id -> "Moving the music"; here && d.online -> "Playing here"; !d.online -> "Offline"; !d.canPlay -> "In a LuvLink"; nothing && v.activeId != null -> "This song can’t travel"; else -> "Ready" }
            Line(if (me) "${d.name} (this phone)" else d.name, under, { if (can) { moving = d.id; problem = null; run.launch { val wrong = c.move(d.id); moving = null; if (wrong == null) app.nav.show(null) else problem = wrong } } }, on = here, dim = !d.online || !d.canPlay, cover = { Icon(if (d.kind == "web") Glyph.devices else Glyph.phone, 22.dp, if (here) Ink.text else Ink.soft) }) { if (here) Icon(Glyph.tick, 18.dp, modifier = Modifier.padding(end = 12.dp)) }
        }
        if (v.ready && v.devices.none { !c.isMe(it) }) Say("Open Allegra on a computer or another phone with the same account and it appears here.", Type.meta, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), 3)
        (problem ?: v.problem)?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), 3) }
        Act(Glyph.edit, "Rename this phone", c.myName) { app.nav.push(Place(Kind.Settings, Part.Phone.name)) }
    }
}
