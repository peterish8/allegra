package com.peterish8.luvlyrics.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AnswerCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private var at = 1_700_000_000_000L
    private var asked = 0
    private fun cache() = AnswerCache(folder.root) { at }
    private fun ask(c: AnswerCache, old: Boolean = true, says: () -> String = { "answer ${++asked}" }) = c.get("u", AnswerCache.HOUR, old, says)

    @Test fun `a fresh answer is not asked for again, and an old one is`() {
        val c = cache()
        assertEquals("answer 1", ask(c)); at += AnswerCache.HOUR - 2_000; assertEquals("answer 1", ask(c))
        at += 4_000; assertEquals("answer 2", ask(c)); assertEquals(2, asked)
    }

    @Test fun `an old answer stands in when the server cannot, unless it may not`() {
        val c = cache(); ask(c); at += 2 * AnswerCache.HOUR
        assertEquals("answer 1", ask(c) { error("busy") })
        assertThrows(IllegalStateException::class.java) { ask(c, old = false) { error("busy") } }
    }

    @Test fun `finding nothing is not remembered`() {
        val c = cache(); ask(c) { """{"tracks":[]}""" }
        assertEquals("answer 1", ask(c))
    }
}
