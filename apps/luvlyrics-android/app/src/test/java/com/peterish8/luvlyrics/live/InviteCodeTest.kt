package com.peterish8.luvlyrics.live

import org.junit.Assert.assertEquals
import org.junit.Test

class InviteCodeTest {
    @Test fun `a code is found however it was typed or pasted`() {
        for (t in listOf("ABCD2345", "abcd2345", " abcd 2345 ", "ABCD-2345", "https://allegra.example/luvlink/join/ABCD2345", "Join my LuvLink https://allegra.example/luvlink/join/abcd2345?x=1 now")) assertEquals(t, "ABCD2345", codeIn(t))
        assertEquals("AB", codeIn("ab")); assertEquals("", codeIn("")); assertEquals(CODE, codeIn("ABCDEFGHJKLM").length)
    }
}
