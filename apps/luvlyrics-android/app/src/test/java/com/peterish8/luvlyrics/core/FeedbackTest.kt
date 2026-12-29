package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FeedbackTest {
    @Test fun tooShortOrTooLongIsStopped() {
        assertNotNull(Feedback.problem("  hi  ", ""))
        assertNotNull(Feedback.problem("a".repeat(2001), ""))
        assertNotNull(Feedback.problem("It stopped", "a".repeat(201)))
        assertNull(Feedback.problem("It stopped", ""))
    }

    @Test fun theBodyIsTheOldAppsCall() {
        val body = Feedback.body("  It stopped  ", " ", "2.0", 34)
        assertEquals("feedbacks:send", body.getString("path"))
        val args = body.getJSONObject("args")
        assertEquals("It stopped", args.getString("message"))
        assertEquals("android", args.getString("platform"))
        assertFalse(args.has("contact"))
    }
}
