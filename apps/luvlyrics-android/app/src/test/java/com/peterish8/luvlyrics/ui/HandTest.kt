package com.peterish8.luvlyrics.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cards of a playlist. A song's card once stood at the left edge when it was leafed to, as wide as the page. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class HandTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun `the card that is leafed to lies in the middle and is as large as the first`() {
        val songs = List(6) { Song(ref = "saavn:$it", title = "Song $it", artist = "Someone", artwork = "https://covers.test/$it.jpg") }
        rule.runOnUiThread { rule.activity.setContent { CompositionLocalProvider(LocalApp provides rule.activity.application as App) { Hand("hand", "https://covers.test/own.jpg", "", songs, 200.dp, { 0f }, Modifier.testTag("hand")) { } } } }
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(2_000); val hand = rule.onNodeWithTag("hand").fetchSemanticsNode(); val middle = hand.boundsInRoot.center.x
        rule.runOnUiThread { hand.config[SemanticsActions.CustomActions].first { it.label == "Next card" }.action() }; rule.mainClock.advanceTimeBy(2_000); rule.waitForIdle()
        val card = rule.onNode(SemanticsMatcher("plays Song 0") { it.config.getOrNull(SemanticsActions.OnClick)?.label?.startsWith("Play from Song 0,") == true }).fetchSemanticsNode(); assertEquals(middle, card.boundsInRoot.center.x, 2f); assertEquals(card.boundsInRoot.height, card.boundsInRoot.width, 2f)
    }
}
