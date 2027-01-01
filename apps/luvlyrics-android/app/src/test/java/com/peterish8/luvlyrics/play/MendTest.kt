package com.peterish8.luvlyrics.play

import com.peterish8.luvlyrics.play.Mend.Act
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MendTest {
    /** Waits [ms] as the player does, four times a second, and returns what was asked for and when. */
    private fun Mend.run(from: Long, ms: Long, dead: Boolean = false, online: Boolean = true, loaded: (Long) -> Long = { 0 }) = (0..ms step 250).mapNotNull { t -> wait(from + t, loaded(t), dead, online).takeIf { it != Act.None }?.let { it to t } }

    @Test fun `a stall is loaded again, then fetched afresh, and then the listener is told`() = assertEquals(listOf(Act.Reload, Act.Afresh, Act.Afresh, Act.Tell), Mend().run(0, 70_000).map { it.first }.take(4))
    @Test fun `sound that is slow but on its way is left alone`() = assertTrue(Mend().run(0, 120_000) { it / 1000 }.isEmpty())
    @Test fun `a tunnel is waited out for as long as it takes`() { val m = Mend(); assertTrue(m.run(0, 600_000, dead = true, online = false).isEmpty()); assertEquals(Act.Reload to 1_750L, m.run(600_250, 4_000, dead = true).first()) }
    @Test fun `a loader that gave up is asked sooner each time less often`() = assertEquals(listOf(2_000L, 6_000L, 14_000L, 30_000L), Mend().run(0, 31_000, dead = true).map { it.second })
    @Test fun `a second of sound between stalls does not start the count again`() { val m = Mend(); m.run(0, 14_000); m.sound(14_250); m.sound(15_250); assertEquals(Act.Afresh, m.run(15_500, 15_000).first().first) }
    @Test fun `a good while of sound does`() { val m = Mend(); m.run(0, 14_000); m.sound(14_250); m.sound(25_000); assertEquals(Act.Reload, m.run(25_250, 15_000).first().first) }
    @Test fun `music comes back with the network, but not hours later and not after a press`() { val m = Mend(); assertFalse(m.again(0)); m.run(0, 31_000, dead = true); assertTrue(m.again(60_000)); assertFalse(m.again(30_000 + Mend.WINDOW + 1)); m.fresh(); assertFalse(m.again(60_000)) }

    @Test fun `only a lost connection is worth waiting for`() { assertNull(Trouble.of(2001, null)); assertNull(Trouble.of(2004, "Response code: 503")); assertNull(Trouble.of(2004, "Response code: 429")); assertEquals("the whole site is off, the song is not gone", Trouble.Away, Trouble.of(2004, "Response code: 402"))
        assertEquals(Trouble.Gone, Trouble.of(2004, "Response code: 404")); assertEquals(Trouble.Lost, Trouble.of(2005, "gone")); assertEquals(Trouble.Broken, Trouble.of(3003, null)) }
}
