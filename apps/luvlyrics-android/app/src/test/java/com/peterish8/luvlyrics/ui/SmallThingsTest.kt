package com.peterish8.luvlyrics.ui

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The small things a listener looks for on a song or a list, each where they would look for it. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class SmallThingsTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val speaker = com.peterish8.luvlyrics.booth.sound()
    private val app get() = rule.activity.application as App
    @org.junit.After fun quiet() { speaker.destroy() }
    private val songs = List(4) { Song("saavn:$it", "Song $it", "Someone") }
    private fun named(text: String) = SemanticsMatcher("named $text") { n -> n.config.getOrNull(SemanticsActions.OnClick)?.label == text || n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == text } == true }
    private fun there(text: String) = rule.onAllNodes(named(text)).fetchSemanticsNodes().isNotEmpty()
    private fun touch(text: String) { rule.runOnUiThread { rule.onAllNodes(named(text)).fetchSemanticsNodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }() }; rule.waitForIdle() }
    private fun show(what: @Composable () -> Unit) { rule.runOnUiThread { rule.activity.setContent { CompositionLocalProvider(LocalApp provides app) { what() } } }; rule.waitForIdle() }
    private fun queue() = app.player.queue.map { it.song.title }

    @Test fun `the queue is left alone when there is nothing of that kind to put in it`() {
        rule.runOnUiThread { app.player.play(songs, 0, "Test") }; rule.waitForIdle()
        show { Column { Body(Sheet.QueueOptions) } }; touch("Familiar"); assertEquals("No songs like that to add yet", app.note?.text); assertEquals(null, app.note?.undo); assertEquals(songs.map { it.title }, queue())
    }

    @Test fun `a song in the queue is moved or taken out from its own menu`() {
        rule.runOnUiThread { app.player.play(songs, 0, "Test") }; rule.waitForIdle(); val last = app.player.queue.last()
        show { Column { Body(Sheet.SongMenu(last.song, place = last.id)) } }; touch("Play next"); assertEquals("moved, not doubled", listOf("Song 0", "Song 3", "Song 1", "Song 2"), queue())
        show { Column { Body(Sheet.SongMenu(last.song, place = last.id)) } }; touch("Remove from up next"); assertEquals(listOf("Song 0", "Song 1", "Song 2"), queue())
        show { Column { Body(Sheet.SongMenu(songs[1])) } }; assertFalse("only from the queue", there("Remove from up next")); assertFalse(there("Remove from recently played"))
        show { Column { Body(Sheet.SongMenu(songs[1], recent = true)) } }; assertTrue(there("Remove from recently played"))
    }

    @Test fun `several songs are ticked on a page, and one bar acts on them`() {
        show { Songs("page", "Mine", "", "", songs, playlist = "p1") }; assertTrue(there("Play Song 1, Someone")); rule.runOnUiThread { app.nav.choosing = "page" }; rule.waitForIdle()
        touch("Pick Song 1, Someone"); touch("Pick Song 2, Someone"); assertTrue(there("Leave out Song 1, Someone")); assertTrue(there("Remove from this playlist")); touch("Leave out Song 2, Someone")
        touch("Add to playlist"); assertEquals(Sheet.SaveTo(listOf(songs[1])), app.nav.sheet); assertEquals(null, app.nav.choosing); assertTrue("the rows play again", there("Play Song 1, Someone"))
    }

    @Test fun `an album has three dots, and its menu queues all of it`() {
        val album = Place(Kind.Album, "a1", "Record"); show { Songs("page", "Record", "Someone", "", songs, numbered = true) }; touch("More for Record"); assertTrue(app.nav.sheet is Sheet.ListMenu)
        rule.runOnUiThread { app.player.play(songs.take(1), 0, "Test") }; show { Column { Body(Sheet.ListMenu("Record", "Someone", "", songs.drop(1), album)) } }; assertTrue(there("Save to Library")); assertTrue(there("Go to artist")); touch("Add to queue"); rule.waitUntil(5_000) { queue().size == 4 }
        assertEquals(songs.map { it.title }, queue())
    }
}
