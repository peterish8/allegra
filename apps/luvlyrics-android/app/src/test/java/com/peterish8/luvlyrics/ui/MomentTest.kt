package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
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
    init { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1)) }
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
        rule.onNodeWithText("Arun is knocking").assertExists()
        rule.onNodeWithText("Later").performClick(); pass(900)
        rule.onNodeWithText("Arun is knocking").assertDoesNotExist()
        assertEquals("k1", wire.asked.last { it.first == "knocks:later" }.second.getString("id"))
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
