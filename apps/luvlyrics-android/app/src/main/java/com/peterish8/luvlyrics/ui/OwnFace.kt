package com.peterish8.luvlyrics.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.data.Covers
import kotlinx.coroutines.launch

/** The colours that can flow through the listener's own glass: [main] in the middle, [other] under it. Song has none: it follows what plays. */
enum class Tide(val label: String, val main: Color, val other: Color) {
    Song("Follow the song", Color.Transparent, Color.Transparent),
    Emerald("Emerald", Color(0xFF22C58B), Color(0xFF22A9C5)), Ocean("Ocean", Color(0xFF2F7BFF), Color(0xFF37D5F2)), Violet("Violet", Color(0xFF7A4DFF), Color(0xFFD65CFF)),
    Rose("Rose", Color(0xFFF0397F), Color(0xFFFF8A6B)), Ember("Ember", Color(0xFFF4511E), Color(0xFFFFB13B)), Gold("Gold", Color(0xFFD98A12), Color(0xFFF7D65A)),
    Dusk("Dusk", Color(0xFF4B3FD1), Color(0xFFFF6FA3)), Aurora("Aurora", Color(0xFF12A594), Color(0xFF9B6BFF)), Silver("Silver", Color(0xFF7E8794), Color(0xFFC9D1DC))
}

/** The glass pictures leave a little room round the lens; this takes it away, so the lens is as wide as the circle it lies in. */
private const val LENS = 28f / 26f
private const val STEPS = 18

/**
 * The listener, wherever the app shows them: their picture, or a round of clear glass with their colours flowing in it under
 * their letter. Somebody who has not signed in is the glass person. [awake] is false where it is built but cannot be seen.
 */
@Composable internal fun OwnFace(size: Dp, modifier: Modifier = Modifier, awake: Boolean = true) { val app = LocalApp.current; val a = app.account
    val picture = app.self?.picture; val first = if (a.signedIn) a.name?.trim()?.firstOrNull()?.uppercase() else null
    if (a.signedIn && picture != null) return Cover(picture, size, modifier, round = true)
    val glint = rememberGlint(R.drawable.glass_you_light, STEPS); val person = painterResource(R.drawable.glass_you)
    Box(modifier.size(size).clip(CircleShape), Alignment.Center) {
        FlowWash(app.settings.flow, Modifier.matchParentSize(), awake)
        Box(Modifier.matchParentSize().drawBehind { scale(LENS) { with(glint) { light(0, .5f) }; if (first == null) { with(person) { draw(this@drawBehind.size) }; with(glint) { light(STEPS) } } } })
        if (first != null) Say(first, type((size.value * .4f).toInt(), FontWeight.SemiBold)) }
}

/** What flows, to choose from. The chosen one moves here as it will move there. */
@Composable internal fun FlowPick(app: App) { val now = app.settings.flow
    Column { Say("Your colours", Type.row, Modifier.padding(start = Gap.gutter, top = 8.dp)); Say("They flow in your profile circle when it has no picture, and friends see them too", Type.meta, Modifier.padding(start = Gap.gutter, end = Gap.gutter, top = 2.dp), 3)
        LazyRow(Modifier.selectableGroup(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { items(Tide.entries, { it.name }) { f -> val on = f == now
            Box(Modifier.size(56.dp).semantics { selected = on }.press(f.label, CircleShape, role = Role.RadioButton, give = .92f) { app.settings.flow(f) }, Alignment.Center) {
                if (on) Box(Modifier.size(54.dp).border(2.dp, Ink.text, CircleShape))
                Box(Modifier.size(44.dp).clip(CircleShape), Alignment.Center) {
                    if (on || f == Tide.Song) FlowWash(f, Modifier.fillMaxSize(), on) else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xFF0E1013), .55f to f.main, .85f to f.other, 1f to Color.White)))
                    if (f == Tide.Song) Solid(Ion.radio, 18.dp, Ink.text) } } } }
        Say(now.label, Type.meta, Modifier.padding(start = Gap.gutter, bottom = 8.dp)) }
}

/** The profile picture: put one up, change it or take it away. Friends see it, so it needs a friend name first. */
@Composable internal fun PictureWays(app: App) { val f = app.friends; val me = f.me; var busy by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) app.scope.launch { busy = true
        try { val jpeg = Covers.face(app, uri); if (jpeg == null) app.say("That picture couldn’t be read") else app.friendly({ app.say("Your picture is up") }) { picture(jpeg) }.join() } finally { busy = false } } }
    if (me?.pictures != true) return
    if (me.name == null) return Act(Glyph.edit, "Add a picture", "Choose your friend name first, so friends know it’s you", close = false) { app.nav.push(Place(Kind.Friends)) }
    Act(Glyph.edit, if (busy) "Putting your picture up" else if (me.picture == null) "Add a picture" else "Change your picture", "Your friends see it beside your name", close = false) { if (!busy) runCatching { ask.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { app.say("There is no photo picker on this phone") } }
    if (me.picture != null) Act(Glyph.trash, "Remove your picture", "Your colours come back", close = false) { app.friendly({ app.say("Your picture is gone") }) { tell("faces:remove") } }
}
