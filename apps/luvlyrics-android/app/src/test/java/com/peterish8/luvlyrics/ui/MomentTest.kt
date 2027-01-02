package com.peterish8.luvlyrics.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.booth.sound
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.social.FakeWire
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Mom
import com.peterish8.luvlyrics.social.Pal
import com.peterish8.luvlyrics.social.Theirs
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** The real app with a line that says what the test wants: hidden without a server, a guest's page, and answering a moment. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w411dp-h914dp-xhdpi")
class MomentTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    private val speaker = sound()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    private val wire = FakeWire()
    @After fun quiet() { speaker.destroy() }

    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(2); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }
    private fun begin() { rule.mainClock.autoAdvance = false; rule.runOnUiThread { app.wire = wire }; pass(700) }

    @Test fun `without the server's functions there is no way in`() {
        begin()
        rule.runOnUiThread { app.nav.show(Sheet.Create) }; pass(1_200)
        rule.onAllNodesWithText("Friends").assertCountEquals(0)
        rule.runOnUiThread { wire.watched.getValue(Friends.ME)(null) }; pass(900)
        // The More card's tile, and the side bar's row.
        rule.onAllNodesWithText("Friends").assertCountEquals(2)
    }

    @Test fun `somebody at the door is let in or put off`() {
        begin()
        rule.runOnUiThread { app.friends.need(Friends.INCOMING); wire.watched.getValue(Friends.INCOMING)(org.json.JSONArray().put(JSONObject().put("id", "k1").put("from", JSONObject().put("name", "arun").put("displayName", "Arun")).put("createdAt", 1).put("endsAt", Long.MAX_VALUE))) }; pass(1_200)
        rule.onNodeWithText("Arun wants to join you").assertExists()
        rule.onNodeWithText("Later").performClick(); pass(900)
        rule.onNodeWithText("Arun wants to join you").assertDoesNotExist()
        assertEquals("k1", wire.asked.last { it.first == "knocks:later" }.second.getString("id"))
    }

    private val arun = JSONObject().put("name", "arun").put("displayName", "Arun").put("flow", "Aurora")
    /** Arun's card is open and the server has said who Arun is. He listens to nothing. */
    private fun open() { begin(); rule.runOnUiThread { app.nav.show(Sheet.Pal("arun")) }; pass(900); rule.runOnUiThread { wire.watched.getValue(Friends.LIST)(JSONObject().put("friends", org.json.JSONArray().put(arun))) }; pass(600) }

    @Test fun `a friend who listens to nothing can be asked, and asking can be stopped`() {
        open(); wire.reply = { if (it == "knocks:knock") JSONObject().put("id", "k9").put("endsAt", System.currentTimeMillis() + 60_000) else null }
        rule.onNodeWithText("Ask to join").performClick(); pass(900)
        assertEquals("arun", wire.asked.last { it.first == "knocks:knock" }.second.getString("name"))
        // Said once, on his card, and not a second time over it.
        rule.onAllNodesWithText("Waiting for Arun").assertCountEquals(1)
        rule.onNodeWithContentDescription("Stop asking").performClick(); pass(900)
        assertEquals("k9", wire.asked.last { it.first == "knocks:cancel" }.second.getString("id")); rule.onNodeWithText("Ask to join").assertExists()
    }

    @Test fun `a note is read and answered on the friend's own card`() {
        open(); val song = Song("saavn:one", "Twice", "Nobody", duration = 200)
        rule.runOnUiThread { wire.watched.getValue(Friends.THEIRS)(org.json.JSONArray().put(JSONObject().put("from", arun).put("moment", JSONObject().put("id", "m1").put("song", song.snapshot()).put("startSec", 12).put("words", "this one").put("endsAt", Long.MAX_VALUE).put("createdAt", 1)))) }; pass(900)
        rule.onNodeWithText("this one").assertExists(); rule.onNodeWithContentDescription("Fire").performClick(); pass(1_500)
        assertEquals("🔥", wire.asked.last { it.first == "moments:react" }.second.getString("emoji")); rule.onNodeWithText("Sent to Arun").assertExists()
    }

    @Test fun `nobody is asked or waited for inside a room`() {
        begin(); com.peterish8.luvlyrics.booth.People.run(app, "link", "guest", List(20) { Song("saavn:$it", "Song $it", "Nobody", duration = 200) })
        rule.runOnUiThread { app.friends.knocking = com.peterish8.luvlyrics.social.Knocking(Pal("arun", "Arun"), "k1", Long.MAX_VALUE) }; pass(900)
        rule.onNodeWithText("Waiting for Arun").assertDoesNotExist(); assertEquals(null, app.friends.knocking)
    }

    @Test fun `a guest is told what it is and offered sign in`() {
        begin()
        rule.runOnUiThread { app.nav.push(Place(Kind.Friends)) }; pass(1_200)
        rule.onNodeWithText("Your people").assertExists(); rule.onNodeWithText("Sign in").assertExists()
    }

    @Test fun `a sticker is one touch, on a large target with a name`() {
        begin()
        val x = Theirs(Pal("arun", "Arun"), Mom("m1", Song("saavn:one", "Twice", "Nobody", duration = 200), 12.0, "a line", "listen", Long.MAX_VALUE, 1), null)
        rule.runOnUiThread { app.friends.opened = x; app.player.play(x.moment.song); app.nav.deck(Deck.Lyrics) }; pass(1_500)
        rule.onNodeWithText("From Arun").assertExists()
        rule.onNodeWithContentDescription("Fire").performClick(); pass(600)
        val (path, args) = wire.asked.last { it.first == "moments:react" }
        assertEquals("moments:react", path); assertEquals("🔥", args.getString("emoji")); assertEquals("m1", args.getString("id"))
    }
}
