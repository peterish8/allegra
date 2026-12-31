package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.countOf
import kotlinx.coroutines.launch

/** Connect ListenBrainz with a pasted token, turn sending on or off, or disconnect. */
@Composable fun BrainzPage(key: String) {
    val app = LocalApp.current; val b = app.brainz; val side = Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp)
    // Never saved with the page: the token is not to be written down anywhere unlocked.
    var token by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { b.flush() }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("ListenBrainz") }
        item("lead") { Say("Keep a copy of your listening history on your own ListenBrainz profile.", Type.meta, side, 4) }
        val user = b.name
        if (user != null && !b.needsToken) {
            item("send") { Toggle("Send my listens", "Signed in as $user. A listen counts after half the song or 4 minutes.", b.on) { b.send(it) } }
            if (b.waiting > 0) item("waiting") { Say("${countOf(b.waiting, "listen")} waiting. They send when you’re online.", Type.meta, side, 3) }
        } else {
            item("token") {
                Say(if (b.needsToken) "ListenBrainz stopped accepting your token. Paste a new one." else "Copy your token from your ListenBrainz settings page. It stays on this phone and goes only to ListenBrainz.", Type.row, side, 5)
                Box(side.fillMaxWidth().clip(androidx.compose.foundation.shape.CircleShape).background(Ink.control).padding(horizontal = 18.dp, vertical = 14.dp)) {
                    if (token.isEmpty()) Say("Paste token", type(16, color = Ink.faint))
                    BasicTextField(token, { token = it.take(100) }, Modifier.fillMaxWidth().semantics { contentDescription = "ListenBrainz token" }, textStyle = type(16), singleLine = true, cursorBrush = SolidColor(Ink.text),
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
                }
                Pill(if (b.busy) "Checking" else "Connect", side.fillMaxWidth(), main = true, enabled = !b.busy && token.isNotBlank()) { app.scope.launch { b.connect(token); if (b.problem == null) { token = ""; app.say("ListenBrainz connected") } } }
            }
        }
        b.problem?.let { p -> item("problem") { Say(p, Type.meta.copy(color = Ink.danger), side, 4) } }
        item("site") { Box(side) { Pill("Open ListenBrainz", icon = Glyph.link) { app.browse("https://listenbrainz.org/settings/") } } }
        if (user != null) item("off") { Act(Glyph.close, "Disconnect", "Forget the token and anything not yet sent", danger = true, close = false) { b.disconnect(); app.say("ListenBrainz disconnected. Listens already sent stay on your profile.") } }
    }
}
