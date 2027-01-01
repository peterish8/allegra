package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song

/** The head of the side player, over its cover. */
internal val SideHead = 52.dp

/**
 * The player at rest on a wide tablet: a pane beside the page with the song, its buttons, and what comes next or the words. It is
 * the same object as the mini player, so its glass and its cover are drawn by [PlayerSheet]; [cover] is the room that cover takes.
 */
@Composable internal fun SidePlayer(s: Song, stage: Stage, cover: Dp, modifier: Modifier) {
    val app = LocalApp.current; val nav = app.nav; val scrub = remember { Scrub() }; var words by rememberSaveable { mutableStateOf(false) }; val both = app.connect.view.together.size > 1
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(SideHead).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Say(if (app.player.outside?.away == true) "On ${app.player.outside?.name}" else "Playing", type(15, FontWeight.SemiBold, Over.second), Modifier.weight(1f).semantics { heading() })
            if (both || app.mates().isNotEmpty()) Box(Modifier.size(Gap.touch).semantics { contentDescription = "Play on both" }.press("Play on both", CircleShape, give = .9f) { nav.show(Sheet.Both) }, Alignment.Center) { Box(Modifier.size(22.dp).drawBehind { bothSign(if (both) Ink.text else Over.quiet, both) }) }
            if (app.connect.view.far) Box(Modifier.size(Gap.touch).semantics { contentDescription = "Devices" }.press("Devices", CircleShape, give = .9f) { nav.show(Sheet.Devices) }, Alignment.Center) { Solid(Ion.devices, 20.dp) }
            IconKey(Glyph.close, "Hide the side player", size = 18.dp) { app.settings.sidePlayer(false) }
        }
        Box(Modifier.align(Alignment.CenterHorizontally).size(cover).press("Open the player, ${s.name}, ${s.by}", RoundedCornerShape(Bend.card), give = 1f, hold = { nav.show(Sheet.SongMenu(s)) }, holdName = "More") { nav.deck(Deck.Player) })
        TitleRow(s, { 0f }, Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp))
        Seek(s, scrub, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), { 0f })
        Transport(Modifier.padding(horizontal = 8.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).selectableGroup(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Chip("Up next", !words, Modifier.heightIn(min = Gap.touch)) { words = false }; Chip("Lyrics", words, Modifier.heightIn(min = Gap.touch)) { words = true }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { if (words) LyricsPage(s, Modifier.fillMaxSize(), scrub) else UpNext(stage, Modifier.fillMaxSize(), 0.dp, set = true) { } }
    }
}
