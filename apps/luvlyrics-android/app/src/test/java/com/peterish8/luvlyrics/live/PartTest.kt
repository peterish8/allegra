package com.peterish8.luvlyrics.live

import org.junit.Assert.assertEquals
import org.junit.Test

class PartTest {
    @Test fun `remote only is silent, and the one that leads runs on unheard so the queue still moves`() {
        assertEquals(Part.Heard, partOf(speaker = false, leads = false, listens = true, quiet = false))
        assertEquals(Part.Rests, partOf(speaker = false, leads = false, listens = true, quiet = true))
        assertEquals(Part.Unheard, partOf(speaker = false, leads = true, listens = true, quiet = true))
    }
    @Test fun `with one speaker only that phone is heard, whatever was chosen before`() {
        assertEquals(Part.Heard, partOf(speaker = true, leads = true, listens = false, quiet = true)); assertEquals(Part.Rests, partOf(speaker = true, leads = false, listens = true, quiet = false))
    }
}
