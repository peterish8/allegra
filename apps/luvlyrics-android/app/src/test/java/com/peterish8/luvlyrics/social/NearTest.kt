package com.peterish8.luvlyrics.social

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearTest {
    @Test fun `a token goes into sixteen bytes and comes back`() {
        val token = "000f7f80ff0102030405060708090a0b"
        val bytes = Near.tokenBytes(token)!!
        assertEquals(16, bytes.size); assertArrayEquals(byteArrayOf(0, 15, 127, -128, -1), bytes.copyOf(5)); assertEquals(token, Near.tokenHex(bytes))
    }
    @Test fun `anything else is not a token`() {
        assertNull(Near.tokenBytes("abc")); assertNull(Near.tokenBytes("g".repeat(32))); assertNull(Near.tokenHex(null)); assertNull(Near.tokenHex(ByteArray(15)))
    }
    @Test fun `closeness stays between the edge and beside`() {
        assertEquals(0f, Near.closeness(-120)); assertEquals(1f, Near.closeness(-20))
    }
    @Test fun `old Android asks for location, new for Bluetooth`() {
        assertEquals(listOf("android.permission.ACCESS_FINE_LOCATION"), Near.permissions(30)); assertEquals(2, Near.permissions(31).size)
    }
}
