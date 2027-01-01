package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.countOf
import kotlinx.coroutines.launch

/** Connecting ListenBrainz in three steps, turning sending on or off, or leaving it. */
@Composable fun BrainzPage(key: String) {
    val app = LocalApp.current; val b = app.brainz; val side = Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp); val tint = Part.Taste.tint; val light = LocalLight.current
    // Never saved with the page: the token is not to be written down anywhere unlocked.
    var token by remember { mutableStateOf("") }; val user = b.name; val there = user != null && !b.needsToken
    LaunchedEffect(Unit) { b.flush() }
    fun connect() { if (b.busy || token.isBlank()) return; app.scope.launch { b.connect(token); if (b.problem == null) { token = ""; app.say("ListenBrainz connected") } } }
    CompositionLocalProvider(LocalTint provides tint) { LazyColumn(Modifier.fillMaxSize().drawBehind { settingsGlow(light.now) }.imePadding(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Crest(Place(Kind.Brainz).key, Glyph.clock, tint, "ListenBrainz", if (there && b.on) "What you play goes to your own profile, $user." else if (there) "Connected as $user. Nothing is sent while the switch is off." else "A free, open place that keeps your listening history. It is yours, and you can take it anywhere.") }
        if (there) {
            item("send") { Slab { Toggle("Send my listens", "One counts after half the song, or after 4 minutes.", b.on) { b.send(it) }
                if (b.waiting > 0) Say("${countOf(b.waiting, "listen")} waiting. They go when you’re online.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 3) } }
            item("profile") { Slab { Act(Glyph.link, "Open my profile", "listenbrainz.org/user/$user", close = false) { app.browse("https://listenbrainz.org/user/${android.net.Uri.encode(user)}/") }
                Act(Glyph.close, "Disconnect", "Forgets the key and anything not sent yet. What is on your profile stays.", danger = true, close = false) { b.disconnect(); app.say("ListenBrainz disconnected") } } }
        } else {
            if (b.needsToken) item("again") { Say("ListenBrainz no longer takes the key you gave. Copy a new one.", Type.row, side, 4) }
            item("steps") { Slab {
                Step(1, "Open your ListenBrainz settings", "Sign in there, or make a free account.") { Pill("Open ListenBrainz", icon = Glyph.link) { app.browse("https://listenbrainz.org/settings/") } }
                Step(2, "Copy your user token", "A long line of letters and numbers. It is the key to your profile, so show it to nobody else.")
                Step(3, "Bring it here", "It stays locked on this phone and goes only to ListenBrainz.") {
                    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth().clip(CircleShape).background(Ink.control).padding(horizontal = 18.dp, vertical = 14.dp)) {
                            if (token.isEmpty()) Say("Your token", type(16, color = Ink.faint))
                            BasicTextField(token, { token = it.take(100) }, Modifier.fillMaxWidth().semantics { contentDescription = "ListenBrainz token" }, textStyle = type(16), singleLine = true, cursorBrush = SolidColor(Ink.text),
                                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { if (token.isEmpty()) Pill("Paste") { val t = app.share.pasted().trim(); if (t.isEmpty()) app.say("There is nothing to paste") else token = t.take(100) }
                            Pill(if (b.busy) "Checking" else "Connect", Modifier.weight(1f), main = true, enabled = !b.busy && token.isNotBlank(), onClick = ::connect) }
                        b.problem?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, 4) }
                    } }
            } }
            if (user != null) item("off") { Slab { Act(Glyph.close, "Disconnect", "Forgets the key and anything not sent yet", danger = true, close = false) { b.disconnect(); app.say("ListenBrainz disconnected") } } }
        }
    } }
}
/** One thing to do, with its number, and the button for it under its words. */
@Composable private fun Step(n: Int, title: String, under: String, body: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 10.dp), Arrangement.spacedBy(14.dp)) { val tint = LocalTint.current
    Box(Modifier.size(32.dp).clip(CircleShape).background(tint.copy(alpha = .18f)), Alignment.Center) { Say("$n", type(15, FontWeight.Bold, tint)) }
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Say(title, Type.row, lines = 3); Say(under, Type.meta, lines = 5); if (body != null) Box(Modifier.padding(top = 8.dp)) { body() } } }
