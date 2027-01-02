package com.peterish8.luvlyrics.play

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class LateTest {
    private val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "Phone"; private val cable = AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "Phone"

    @Test fun `each output keeps its own number`() {
        assertEquals("speaker", Late.routeOf(listOf(speaker))); assertEquals("wire", Late.routeOf(listOf(speaker, cable)))
        assertEquals("air:Boom", Late.routeOf(listOf(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "Boom")))
    }
    @Test fun `it moves in steps and stays sane`() { assertEquals(20, Late.moved(0, Late.STEP)); assertEquals(-800, Late.moved(-800, -20)); assertEquals(800, Late.moved(790, 20)) }
}
