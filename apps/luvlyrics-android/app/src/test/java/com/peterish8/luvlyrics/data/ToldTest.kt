package com.peterish8.luvlyrics.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The site was switched off by its host once, and a page showed {"code":"402","message":"Payment required"}. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) class ToldTest {
    @Test fun `codes of the host are never shown`() {
        val off = told(402, JSONObject("""{"error":{"code":"402","message":"Payment required"}}""")); assertFalse(off, '{' in off || "402" in off); assertEquals(off, told(503, null))
        for (on in listOf(true, false)) { Net.on = on; assertEquals("only the phone's own network makes it offline", !on, ApiProblem(0, "").offline) }; Net.on = true; assertFalse(ApiProblem(402, "").offline); assertEquals(true, ApiProblem(402, "").away); assertFalse(ApiProblem(404, "").away)
        assertEquals("That didn’t load. Try again.", told(404, JSONObject())); assertEquals("This album isn’t here any more.", told(404, JSONObject("""{"success":false,"error":"This album isn’t here any more."}""")))
    }
}
