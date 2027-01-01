package com.peterish8.luvlyrics.play

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueMixTest {
    private fun s(id: String, known: Boolean = false) = Song(ref = id, title = (if (known) "Known " else "New ") + id, artist = "Mira")
    private val heard: (Song) -> Boolean = { it.title.startsWith("Known") }
    private fun make(next: List<Song>, pool: List<Song>, familiar: Boolean, done: List<Song> = emptyList()) = QueueMix.make(done, next, pool, familiar, heard)?.map { it.ref }

    @Test fun `familiar keeps what is known and fills the rest`() = assertEquals(listOf("a", "c"), make(listOf(s("a", true), s("b")), listOf(s("x"), s("c", true), s("d", true)), true))
    @Test fun `discover keeps only the unheard`() = assertEquals(listOf("b", "x"), make(listOf(s("a", true), s("b")), listOf(s("c", true), s("x")), false))
    @Test fun `a song that already played does not come back`() = assertEquals(listOf("d"), make(emptyList(), listOf(s("c", true), s("d", true)), true, listOf(s("c", true))))
    @Test fun `nothing to change says so`() = assertNull(make(listOf(s("a", true)), listOf(s("x")), true))
    @Test fun `an empty line-up is filled to twenty`() = assertEquals(QueueMix.FILL, make(emptyList(), List(60) { s("n$it") }, false)?.size)
}
