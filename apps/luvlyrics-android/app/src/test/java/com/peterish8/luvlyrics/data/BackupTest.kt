package com.peterish8.luvlyrics.data

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupTest {
    private val plain = "my songs ".repeat(500).toByteArray()

    @Test fun `a sealed backup opens with its password and no other`() {
        val sealed = Seal.close(plain, "correct horse".toCharArray()); assertArrayEquals(plain, Seal.open(sealed, "correct horse".toCharArray())); assertFalse(String(sealed, Charsets.ISO_8859_1).contains("my songs"))
        assertThrows(Seal.Wrong::class.java) { Seal.open(sealed, "wrong horse".toCharArray()) }
        assertNotEquals("the same songs never look the same twice", sealed.toList(), Seal.close(plain, "correct horse".toCharArray()).toList())
    }
    @Test fun `a changed or foreign file is refused`() {
        val sealed = Seal.close(plain, "p".toCharArray())
        for (at in listOf(3, 10, 30, sealed.size - 1)) assertThrows(Seal.Wrong::class.java) { Seal.open(sealed.copyOf().also { it[at] = (it[at] + 1).toByte() }, "p".toCharArray()) }
        assertThrows(Seal.Wrong::class.java) { Seal.open("hello".toByteArray(), "p".toCharArray()) }; assertThrows(Seal.Wrong::class.java) { Seal.open(sealed.copyOf(50), "p".toCharArray()) }
    }
    @Test fun `a backup that points inside this app points at nothing`() {
        val own = "file:///data/user/0/com.lyricflow.app/shared_prefs/account.xml"
        val c = Crate.of(JSONObject("""{"songs":[{"ref":"saavn:1","title":"A","artist":"B","stream":"$own","artwork":"$own"},{"ref":"saavn:2","title":"A","artist":"B","stream":"/api/stream/2","artwork":"https://c.test/1.jpg"}],"playlists":[{"id":"p","name":"n","cover":"$own"}],"follows":[{"name":"x","image":"content://com.other/1"}]}"""))
        assertEquals("", c.songs[0].stream); assertEquals("", c.songs[0].artwork); assertEquals("/api/stream/2", c.songs[1].stream); assertEquals("https://c.test/1.jpg", c.songs[1].artwork); assertEquals(null, c.lists.single().cover); assertEquals(null, c.follows.single().image)
    }
    @Test fun `a small file that unfolds without end is refused`() { val bomb = Seal.close(ByteArray(70 shl 20), "p".toCharArray()); org.junit.Assert.assertTrue(bomb.size < 200_000); assertThrows(Seal.Wrong::class.java) { Seal.open(bomb, "p".toCharArray()) } }
    @Test fun `a crate comes out as it went in`() {
        val c = Crate(likes = listOf("saavn:1" to 5L), lists = listOf(Crate.Listed("p1", "Drive", "for the road", null, 7, true, listOf("saavn:1", "gaana:2"))), searches = listOf(SearchRow("", "hukum", "Hukum", 9, 3)))
        val back = Crate.of(JSONObject(c.json().toString())); assertEquals(c.likes, back.likes); assertEquals(c.searches, back.searches); assertEquals(listOf("saavn:1", "gaana:2"), back.lists.single().refs); assertEquals("Drive", back.lists.single().name)
        assertEquals(0, Crate.of(JSONObject()).songs.size)
    }
}
