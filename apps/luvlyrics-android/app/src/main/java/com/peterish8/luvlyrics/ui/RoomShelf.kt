package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.live.SavedRoom
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Pal
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextAlign

@Composable internal fun roomList(): List<SavedRoom>? {
    val app = LocalApp.current
    var rooms by remember(app.account.owner) { mutableStateOf<List<SavedRoom>?>(null) }
    DisposableEffect(app.account.owner) {
        val stop = app.room.saved.watch { rooms = it }
        onDispose(stop)
    }
    return rooms
}

@Composable internal fun RoomShelf(friend: String?, list: List<SavedRoom>?, selected: SavedRoom?, inspect: (String) -> Unit, quick: @Composable () -> Unit) {
    val app = LocalApp.current
    var creating by rememberSaveable(friend) { mutableStateOf(friend != null) }
    androidx.activity.compose.BackHandler(creating && app.nav.sheet == null) { creating = false }
    val count = list?.count { it.owned } ?: 0
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Title(when {
                creating -> "Create a room"
                selected != null -> selected.title
                else -> "Your rooms"
            }, Modifier.weight(1f), Type.page)
            if (creating || selected != null) Pill("Back") { creating = false; inspect("") }
            else if (!list.isNullOrEmpty() && count < 6) Pill("New room", main = true) { creating = true }
        }
        when {
            list == null -> Waiting(1, "Opening your rooms")
            selected != null -> RoomPreview(selected) { inspect("") }
            creating && count < 6 -> MakeRoom(friend) { creating = false }
            list.isEmpty() -> { RoomIntro { creating = true }; quick() }
            else -> {
                for (pair in list.chunked(2)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (place in pair) key(place.id) {
                            RoomTile(place, Modifier.weight(1f)) { inspect(place.id) }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                quick()
            }
        }
    }
}

@Composable private fun RoomIntro(create: () -> Unit) {
    val app = LocalApp.current
    Needs(Friends.LIST)
    val friends = app.friends.circle.friends
    Column(Modifier.padding(horizontal = Gap.gutter).fillMaxWidth().frost().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy((-12).dp)) {
            app.self?.let { Initial(it, 58.dp) }
            friends.take(4).forEach { Initial(it, 58.dp) }
        }
        Title("A place to meet again")
        Say("Pick a friend once. Next time, open the same room to listen together.", Type.row, lines = 4)
        if (friends.isEmpty()) Pill("Find friends") { app.nav.push(Place(Kind.Friends)) }
        else Pill("Choose a friend") { create() }
    }
}

@Composable private fun RoomBadge(place: SavedRoom, side: androidx.compose.ui.unit.Dp) {
    Box {
        GlassMark(place.icon, place.colour, side)
        if (place.here.isNotEmpty()) {
            Box(Modifier.align(Alignment.TopEnd).sizeIn(minWidth = 24.dp, minHeight = 24.dp)
                .background(Color.White, androidx.compose.foundation.shape.CircleShape)
                .padding(horizontal = 5.dp, vertical = 2.dp), Alignment.Center) {
                Say(place.here.size.toString(), Type.tiny.copy(color = Color.Black))
            }
        }
    }
}

@Composable private fun RoomTile(place: SavedRoom, modifier: Modifier, preview: () -> Unit) {
    val app = LocalApp.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(142.dp).press("Open ${place.title}", RoundedCornerShape(Bend.card),
            enabled = !app.room.busy && app.online, hold = preview, holdName = "Room details") {
            if (place.here.isEmpty()) app.room.visit(place) else preview()
        }.frost().background(Brush.radialGradient(listOf(roomColours[place.colour].copy(alpha = .26f), Color.Transparent))),
            Alignment.Center) {
            RoomBadge(place, 84.dp)
            IconKey(Glyph.more, "About ${place.title}", Modifier.align(Alignment.TopEnd)) { preview() }
        }
        Say(place.title, Type.rowOn, Modifier.padding(start = 4.dp), 2)
        Say(place.here.ifEmpty { place.friends }.joinToString(", "), Type.meta, Modifier.padding(start = 4.dp), 2)
    }
}

@Composable private fun RoomPreview(place: SavedRoom, back: () -> Unit) {
    val app = LocalApp.current
    val r = app.room
    Needs(Friends.LIST)
    val friends = app.friends.circle.friends
    val tint = roomColours[place.colour]
    val away = place.friends.toMutableList().also { names -> place.here.forEach { names.remove(it) } }
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassMark(place.icon, place.colour, 106.dp)
        Title(if (place.here.isEmpty()) "No one here yet" else "Listening now")
        if (place.here.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(place.here) { name ->
                    Column(Modifier.width(86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.padding(bottom = 6.dp).border(2.dp, tint, androidx.compose.foundation.shape.CircleShape).padding(4.dp)) {
                            Initial(friends.firstOrNull { it.displayName == name } ?: Pal(name, name), 60.dp)
                            Box(Modifier.align(Alignment.BottomEnd).size(16.dp)
                                .background(Color(0xFF67EEA9), androidx.compose.foundation.shape.CircleShape)
                                .border(2.dp, Ink.ground, androidx.compose.foundation.shape.CircleShape))
                        }
                        Say(name, Type.rowOn.copy(textAlign = TextAlign.Center), lines = 2)
                    }
                }
            }
        }
        Pill(if (r.busy) "Joining…" else "Join", Modifier.fillMaxWidth(), main = true,
            enabled = !r.busy && app.online) { r.visit(place) }
        if (away.isNotEmpty()) {
            Say("Also in this room", Type.meta, Modifier.fillMaxWidth())
            for (name in away) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Initial(friends.firstOrNull { it.displayName == name } ?: Pal(name, name), 36.dp)
                Say(name, Type.rowOn, Modifier.weight(1f), 2)
                Say("Away", Type.meta)
            }
        }
        Pill(if (place.owned) "Delete room" else "Leave room") {
            app.nav.show(Sheet.Ask(if (place.owned) "Delete room?" else "Leave room?",
                if (place.owned) "Everyone loses this shortcut." else "It will disappear from your rooms.", "Confirm") {
                r.run { r.saved.remove(place.id); back() }
            })
        }
    }
}

@Composable internal fun RoomStrip(close: () -> Unit) {
    val app = LocalApp.current
    val rooms = roomList()
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = Gap.gutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(rooms.orEmpty(), key = { it.id }) { place ->
            Column(Modifier.width(84.dp).press("Open ${place.title}") {
                if (place.here.isEmpty()) app.room.visit(place) { close(); app.nav.push(Place(Kind.LuvLink)) }
                else { close(); app.nav.push(Place(Kind.LuvLink, "#${place.id}")) }
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                RoomBadge(place, 58.dp)
                Say(place.title, Type.meta)
            }
        }
        item { Box(Modifier.height(78.dp), Alignment.Center) {
            Pill("Rooms") { close(); app.nav.push(Place(Kind.LuvLink)) }
        } }
    }
}

@Composable private fun MakeRoom(first: String?, done: () -> Unit) {
    val app = LocalApp.current
    val r = app.room
    Needs(Friends.LIST)
    val pals = app.friends.circle.friends
    var chosen by rememberSaveable { mutableStateOf(listOfNotNull(first)) }
    var title by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(filled("")) }
    var icon by rememberSaveable { mutableIntStateOf(0) }
    var colour by rememberSaveable { mutableIntStateOf(0) }
    val names = pals.filter { it.name in chosen }
    val suggestion = if (names.size == 1) "With ${names.first().displayName}".take(32) else "Our room"
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth(), Alignment.Center) { GlassMark(icon, colour, 100.dp) }
        Entry(title, { if (it.text.length <= 32) title = it }, suggestion)
        RoomStyles(icon, colour, { icon = it }, { colour = it })
        Section("Friends · ${names.size} of 19")
        if (pals.isEmpty()) Go("Add a friend", "Find them by name") { app.nav.push(Place(Kind.Friends)) }
        else LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pals, key = { it.name }) { pal ->
                val on = pal.name in chosen
                Column(Modifier.width(92.dp).press(if (on) "Remove ${pal.displayName}" else "Add ${pal.displayName}",
                    enabled = on || chosen.size < 19) { chosen = if (on) chosen - pal.name else chosen + pal.name }
                    .then(if (on) Modifier.frost().border(1.dp, roomColours[colour], RoundedCornerShape(Bend.card)) else Modifier).padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Initial(pal, 56.dp)
                    Say(pal.displayName, Type.rowOn, lines = 2)
                }
            }
        }
        Pill("Create and enter", Modifier.fillMaxWidth().padding(horizontal = Gap.gutter), main = true,
            enabled = names.isNotEmpty() && app.online && !r.busy) {
            r.makeRoom(names.map { it.name }, title.text.ifBlank { suggestion }, icon, colour, done)
        }
    }
}
