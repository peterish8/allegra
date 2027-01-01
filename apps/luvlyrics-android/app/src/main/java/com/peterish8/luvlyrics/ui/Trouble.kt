package com.peterish8.luvlyrics.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * A page that could not be shown. Compose cannot keep a mistake inside one page, so [com.peterish8.luvlyrics.core.Rescue] puts a
 * fresh room around the same player, and this says what to leave out of it: first whatever lay on top, then the page itself.
 */
class Trouble(private val now: () -> Long = SystemClock::elapsedRealtime) {
    /** The page that is not tried again until the listener asks. */
    var page by mutableStateOf<String?>(null); private set
    private val times = ArrayDeque<Long>()

    /** False when it keeps happening whatever is left out: then the app closes, and opens on the rescue screen if that repeats. */
    fun met(nav: Nav, say: (String) -> Unit): Boolean {
        val at = now(); while (times.isNotEmpty() && at - times.first() > SPAN) times.removeFirst()
        if (times.size >= MOST) return false
        times.addLast(at)
        when {
            nav.sheet != null -> { nav.show(null); say("That didn’t open. Your music plays on.") }
            nav.deck != Deck.Closed -> { nav.deck(Deck.Closed); say("The player had a hiccup. Your music plays on.") }
            else -> page = nav.key
        }
        return true
    }
    /** The listener asks for the page again, or has left it. */
    fun over() { page = null; times.clear() }
    private companion object { const val SPAN = 10_000L; const val MOST = 3 }
}

/** What stands where the page would be. */
@Composable fun TroublePage(again: () -> Unit) { val nav = LocalApp.current.nav; val edges = LocalEdges.current
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = edges.top, bottom = edges.bottom), Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Title("This page tripped", style = Type.page.copy(textAlign = TextAlign.Center))
            Say("Your music plays on and nothing is lost. Try the page again, or carry on somewhere else.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(bottom = 8.dp), 5)
            Pill("Try again", main = true, onClick = again)
            if (nav.canGoBack) Pill("Go back") { nav.back() }
        } } }
