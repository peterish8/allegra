package com.peterish8.luvlyrics.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DragTest {
    /** The other way round the cover stayed where the finger left it, half one song and half the next. */
    @Test fun `the last movement lands before the gesture finishes`() { val order = ArrayList<String>(); runBlocking { follow { order += "move" }; order += "finish" }; assertEquals(listOf("move", "finish"), order) }
}
