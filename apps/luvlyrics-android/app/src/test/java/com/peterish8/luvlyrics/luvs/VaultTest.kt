package com.peterish8.luvlyrics.luvs

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class VaultTest {
    private fun song(ref: String) = Song("saavn:$ref", ref, "A", stream = "/api/stream/$ref")
    private fun refs(l: List<Song>) = l.map { it.title }

    @Test fun savingAgainMovesToTheTopWithoutADouble() {
        val list = vaultAdd(vaultAdd(vaultAdd(emptyList(), song("1")), song("2")), song("1"))
        assertEquals(listOf("1", "2"), refs(list))
    }

    @Test fun undoPutsASongBackWhereItWas() {
        val list = listOf(song("1"), song("3"))
        assertEquals(listOf("1", "2", "3"), refs(vaultRestore(list, song("2"), 1)))
        assertEquals(listOf("1", "3"), refs(vaultRestore(list, song("3"), 0)))
    }

    @Test fun anotherListenersFileIsNotShownButAGuestsComesAlong() {
        val mine = vaultJson("me", listOf(song("1")))
        assertEquals(listOf("1"), refs(vaultOf(mine, "me")))
        assertEquals(emptyList<String>(), refs(vaultOf(mine, "you")))
        assertEquals(listOf("1"), refs(vaultOf(vaultJson("", listOf(song("1"))), "me")))
    }
}
