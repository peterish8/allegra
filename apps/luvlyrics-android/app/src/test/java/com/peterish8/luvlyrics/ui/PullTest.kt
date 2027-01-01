package com.peterish8.luvlyrics.ui

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A page that was pulled down always goes back up. It once stayed hanging when it was touched again on its way. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class PullTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun `a touch on the way back does not leave the page hanging`() {
        var asked = 0; lateinit var pull: Pull
        rule.runOnUiThread { rule.activity.setContent { val list = rememberLazyListState(); pull = rememberPull(list, 200f) { asked++ }
            LazyColumn(Modifier.fillMaxSize().testTag("page").nestedScroll(pull), list) { items(40) { Box(Modifier.fillMaxWidth().height(60.dp)) } } } }
        val page = rule.onNodeWithTag("page"); rule.waitForIdle(); page.assertExists(); rule.mainClock.autoAdvance = false
        page.performTouchInput { down(center); repeat(20) { moveBy(Offset(0f, 40f)); advanceEventTime(16) } }; rule.mainClock.advanceTimeByFrame()
        val far = pull.by.value; assertTrue("pulled $far", far > 60f)
        page.performTouchInput { up() }; rule.mainClock.advanceTimeBy(48); val on = pull.by.value; assertTrue("on its way back at $on of $far", on in 1f..far)
        page.performTouchInput { down(center) }; rule.mainClock.advanceTimeBy(32); page.performTouchInput { up() }
        rule.mainClock.autoAdvance = true; rule.waitForIdle(); assertEquals(0f, pull.by.value, .5f); assertEquals("asked for once", 1, asked)
    }
}
