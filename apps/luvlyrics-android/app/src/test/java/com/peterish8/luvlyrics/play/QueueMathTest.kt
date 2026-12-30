package com.peterish8.luvlyrics.play

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class QueueMathTest {
    private fun item(n: String, auto: Boolean = false) = Item(n, Song("saavn:$n", n, "Artist"), auto)
    private fun queue(names: String) = names.map { item(it.toString()) }
    private fun QueueMath.Cut.names() = queue.joinToString("") { it.id }

    /** Every edit keeps the same song playing, wherever it lands. */
    @Test fun `the playing song survives every edit`() {
        val q = queue("ABCDE")
        for (cur in q.indices) for (a in q.indices) {
            for (b in q.indices) QueueMath.move(q, cur, a, b).let { assertEquals("move $a to $b while $cur", q[cur].id, it.queue[it.index].id) }
            QueueMath.remove(q, cur, a).let { assertEquals(q[cur].id, it.queue[it.index].id) }
            QueueMath.insert(q, cur, a, listOf(item("X"))).let { assertEquals(q[cur].id, it.queue[it.index].id) }
            QueueMath.playNext(q, cur, listOf(q[a])).let { assertEquals(q[cur].id, it.queue[it.index].id) }
            QueueMath.add(q, cur, listOf(q[a])).let { assertEquals(q[cur].id, it.queue[it.index].id) }
            QueueMath.shuffleUpcoming(q, cur, Random(7)).let { assertEquals(q[cur].id, it.queue[it.index].id); assertEquals(5, it.queue.size) }
        }
    }

    @Test fun `play next moves a waiting copy up and does not repeat it`() {
        assertEquals("ABDCE", QueueMath.playNext(queue("ABCDE"), 1, listOf(item("D"))).names())
    }

    @Test fun `added songs come before radio picks`() {
        val q = queue("AB") + item("r", auto = true) + item("s", auto = true)
        assertEquals("ABXrs", QueueMath.add(q, 0, listOf(item("X"))).names())
    }

    @Test fun `the playing song cannot be removed and wrong places change nothing`() {
        val q = queue("ABC")
        assertEquals("ABC", QueueMath.remove(q, 1, 1).names()); assertEquals("ABC", QueueMath.remove(q, 1, 9).names()); assertEquals("ABC", QueueMath.move(q, 1, -1, 2).names())
    }

    @Test fun `shuffle off restores the order and keeps what was added since at the end`() {
        val original = queue("ABCDE").map { it.id }
        assertEquals("ACDEX", QueueMath.restoreOrder(queue("AXEDC"), 0, original).names())
    }

    @Test fun `skipping passes songs that cannot play`() {
        val q = queue("ABCD")
        assertEquals(3, QueueMath.firstPlayable(q, 1, 1) { it.title == "D" }); assertEquals(0, QueueMath.firstPlayable(q, 2, -1) { it.title == "A" }); assertNull(QueueMath.firstPlayable(q, 1, 1) { false })
    }

    @Test fun `quality steps up slowly and down at once`() {
        fun pick(kbps: Int?, stalls: Int = 0, metered: Boolean = false, last: Int? = null) = Quality.pick(QualityChoice.Auto, kbps, stalls, metered, last)
        assertEquals(128, pick(null)); assertEquals(64, pick(null, stalls = 1)); assertEquals(64, pick(9000, stalls = 2)); assertEquals(160, pick(9000)); assertEquals(320, pick(9000, last = 160))
        assertEquals(160, pick(9000, metered = true, last = 160)); assertEquals(64, pick(200, last = 320)); assertEquals(64, pick(40)); assertEquals(320, Quality.pick(QualityChoice.High, 40, 5, true, null))
    }
}
