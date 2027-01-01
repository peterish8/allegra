package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerBitsTest {
    @Test fun plainWordsFinishWithTheSong() {
        assertEquals(1f, PlayerBits.plainStep(1000f, 400f, 610f, 1f), .0001f)
        assertEquals(0f, PlayerBits.plainStep(300f, 400f, 200f, 1f), 0f)
    }

    @Test fun soundKindComesFromTheBytes() {
        assertEquals("m4a", PlayerBits.soundKind("\u0000\u0000\u0000 ftypM4A ".toByteArray()).first)
        assertEquals("mp3", PlayerBits.soundKind("ID3".toByteArray()).first)
    }

    @Test fun fileNamesHoldNoSlashes() {
        assertEquals("A B", PlayerBits.fileName("A/B"))
        assertEquals("Ringtone", PlayerBits.fileName("///"))
    }
}
