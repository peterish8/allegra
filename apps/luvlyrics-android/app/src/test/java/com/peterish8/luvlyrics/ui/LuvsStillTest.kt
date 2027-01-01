package com.peterish8.luvlyrics.ui

import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.booth.sound
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.luvs.Lane
import com.peterish8.luvlyrics.luvs.LaneKind
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** Swiping through Luvs moves the cover and nothing else: the words and buttons stand where they are. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav")
class LuvsStillTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    private val speaker: org.robolectric.android.controller.ServiceController<com.peterish8.luvlyrics.play.PlayService>
    init { offline(); speaker = sound() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    private val songs = List(3) { Song("saavn:$it", "Song number $it", "Singer $it", "Album", "al", "", "/api/stream/x", 200, "english") }
    private lateinit var lane: Lane

    @After fun quiet() { rule.runOnUiThread { app.player.pause() }; speaker.destroy() }
    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(4); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }

    /** Luvs with one lane of three songs, so nothing has to be asked for. */
    private fun open() {
        rule.mainClock.autoAdvance = false; pass(900)
        lane = Lane(LaneKind.ForYou, "", "For you")
        rule.runOnUiThread {
            app.getSharedPreferences("luvs", 0).edit().putBoolean("shown", true).commit()
            set(lane, "songs", songs); set(app.luvs, "lanes", listOf(lane))
            app.luvs.javaClass.getDeclaredField("who").apply { isAccessible = true }.set(app.luvs, app.library.owner)
            app.nav.open(Tab.Luvs)
        }
        pass(900)
    }

    private fun cover() = rule.onNodeWithContentDescription("Song number 0, Singer 0").fetchSemanticsNode().boundsInRoot
    private fun button() = rule.onNodeWithText("Play whole song").fetchSemanticsNode().boundsInRoot
    private fun bar() = rule.onNodeWithContentDescription("Preview position").fetchSemanticsNode().boundsInRoot

    @Test fun `half a swipe carries the cover and leaves the buttons where they are`() {
        open(); val cover = cover(); val button = button(); val bar = bar()
        rule.onNodeWithContentDescription("Song number 0, Singer 0").performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(0f, -height / 10f)) } }
        pass(200)
        assertNotEquals("the cover did not move", cover, cover())
        assertEquals(button, button()); assertEquals(bar, bar())
    }

    @Test fun `a swipe that starts on the title turns the page, and the end has no buttons`() {
        open()
        for (i in 0..2) {
            rule.onNodeWithText("Song number $i").performTouchInput { down(center); repeat(8) { advanceEventTime(16); moveBy(androidx.compose.ui.geometry.Offset(0f, -60.dp.toPx() / 1f)) }; up() }
            pass(1200)
            if (i < 2) assertEquals(i + 1, lane.at)
        }
        assertEquals(true, lane.over)
        rule.onAllNodesWithText("Play whole song").assertCountEquals(0)
    }

    private val Int.dp get() = androidx.compose.ui.unit.Dp(this.toFloat())

    private fun set(of: Any, name: String, v: Any?) { @Suppress("UNCHECKED_CAST") (of.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }.get(of) as androidx.compose.runtime.MutableState<Any?>).value = v }

    /** Nothing here reaches the internet: the app's one client says there is nothing. */
    private fun offline() {
        val none = Interceptor { c -> Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(404).message("").body("{\"success\":false,\"error\":\"Nothing here\"}".toResponseBody("application/json".toMediaType())).build() }
        val held = Class.forName("com.peterish8.luvlyrics.data.ApiKt").getDeclaredField("http\$delegate").apply { isAccessible = true }.get(null)!!
        held.javaClass.getDeclaredField("_value").apply { isAccessible = true }.set(held, OkHttpClient.Builder().addInterceptor(none).build())
    }
}
