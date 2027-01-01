package com.peterish8.luvlyrics.ui

import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.data.SpotifyLink
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** A Spotify import shows where it stands: the step, the honest count, and the count of playlists done. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav")
class SpotifyStepsTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    private val speaker: org.robolectric.android.controller.ServiceController<com.peterish8.luvlyrics.play.PlayService>
    init { offline(); speaker = com.peterish8.luvlyrics.booth.sound() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    @After fun quiet() { speaker.destroy() }
    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(4); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }

    @Test fun `while playlists come over the page says which step it is and how many songs are in`() {
        rule.mainClock.autoAdvance = false; pass(900)
        rule.runOnUiThread { set(app.account, "owner", "someone"); app.nav.push(Place(Kind.Import, "spotify", "spotify")) }
        pass(900)
        rule.runOnUiThread {
            val rows = listOf("Liked Songs", "Late drive home", "Gym").mapIndexed { i, n -> SpotifyLink.Source("p$i", n, 40, false, null, i == 0, false) }
            set(app.spotify, "status", SpotifyLink.Status(true, true, false, emptyMap()))
            set(app.spotify, "sources", rows); set(app.spotify, "selected", rows.mapTo(HashSet()) { it.id })
            set(app.spotify, "runs", mapOf("p0" to SpotifyLink.Run(SpotifyLink.State.Done, 38), "p1" to SpotifyLink.Run(SpotifyLink.State.Syncing, 4), "p2" to SpotifyLink.Run(SpotifyLink.State.Waiting)))
            set(app.spotify, "syncing", true)
        }
        pass(900)
        rule.onNodeWithContentDescription("Step 2 of 3: Match").assertExists()
        rule.onNodeWithContentDescription("42 songs added so far").assertExists()    }

    private fun set(of: Any, name: String, v: Any?) { @Suppress("UNCHECKED_CAST") (of.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }.get(of) as androidx.compose.runtime.MutableState<Any?>).value = v }

    /** Nothing here reaches the internet: the app's one client says there is nothing. */
    private fun offline() {
        val none = Interceptor { c -> Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(404).message("").body("{\"success\":false,\"error\":\"Nothing here\"}".toResponseBody("application/json".toMediaType())).build() }
        val held = Class.forName("com.peterish8.luvlyrics.data.ApiKt").getDeclaredField("http\$delegate").apply { isAccessible = true }.get(null)!!
        held.javaClass.getDeclaredField("_value").apply { isAccessible = true }.set(held, OkHttpClient.Builder().addInterceptor(none).build())
    }
}
