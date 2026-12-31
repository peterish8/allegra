package com.peterish8.luvlyrics.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.peterish8.luvlyrics.voice.Allegra

/** Talking to Allegra: what was heard, what is happening, and always a way to stop. */
@Composable fun VoiceSheet() {
    val app = LocalApp.current; val a = app.allegra; val permit = LocalPermit.current; var refused by remember { mutableStateOf(false) }; val moves = LocalMoves.current
    fun start() { if (ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) a.listen() else permit(Manifest.permission.RECORD_AUDIO) { ok -> refused = !ok; if (ok) a.listen() } }
    LaunchedEffect(Unit) { start() }; DisposableEffect(Unit) { onDispose { if (a.state == Allegra.State.Listening) a.stop() } }
    val loud = remember { Animatable(0f) }; LaunchedEffect(a.level, a.state) { loud.animateTo(if (a.state == Allegra.State.Listening) a.level else 0f, moves.settle()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(132.dp), Alignment.Center) {
            Box(Modifier.size(76.dp).graphicsLayer { val s = if (moves.calm) 1f else 1f + loud.value * .7f; scaleX = s; scaleY = s; alpha = .16f }.drawBehind { drawCircle(Ink.text) })
            Box(Modifier.size(76.dp).press(if (a.state == Allegra.State.Listening) "Stop listening" else "Talk to Allegra", CircleShape, give = .94f) { if (a.state == Allegra.State.Listening) app.nav.show(null) else start() }.drawBehind { drawRect(Ink.text) }, Alignment.Center) { Icon(Glyph.mic, 32.dp, Ink.ground) }
        }
        val line = when { refused -> "LuvLyrics isn’t allowed to use the microphone"; a.state == Allegra.State.Done || a.state == Allegra.State.Trouble -> a.reply; a.words.isNotEmpty() -> a.words; a.state == Allegra.State.Working -> "One moment"; else -> "What do you want to hear?" }
        Box(Modifier.heightIn(min = 64.dp).semantics { liveRegion = LiveRegionMode.Polite }, Alignment.Center) { Say(line, type(20, FontWeight.SemiBold, line = 28f, align = TextAlign.Center), lines = 4) }
        if (refused) Pill("Open settings") { app.openSettings() }
        else if (a.state == Allegra.State.Listening && a.words.isEmpty() || a.state == Allegra.State.Trouble) Say(when (app.settings.voiceLanguage) { "ta" -> "“அனிருத் பாட்டு போடு” · “அடுத்த பாட்டு”"; "hi" -> "“अरिजीत के गाने बजाओ” · “अगला गाना”"; else -> "“Play something calm” · “Anirudh paattu podu” · “Next”" }, Type.meta.copy(textAlign = TextAlign.Center), lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((k, n) in listOf("en" to "English", "ta" to "தமிழ்", "hi" to "हिन्दी")) Chip(n, app.settings.voiceLanguage == k) { app.settings.voiceLanguage(k); if (!refused) start() } }
    }
}
