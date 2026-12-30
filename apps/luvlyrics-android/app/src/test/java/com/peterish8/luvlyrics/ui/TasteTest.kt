package com.peterish8.luvlyrics.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteTest {
    @Test fun `each of the four marks has a word of its own`() = assertEquals(listOf("Only favourites", "Mostly favourites", "Half and half", "Mostly new"), (0..3).map { how(notch(it / 3f)) })
    @Test fun `a finger lands on the nearest mark and never past the ends`() { assertEquals(0f, notch(.1f)); assertEquals(1 / 3f, notch(.3f)); assertEquals(2 / 3f, notch(.6f)); assertEquals(1f, notch(2f)); assertEquals(0f, notch(-1f)) }
    @Test fun `the knob rests on the mark of the word shown`() { for (v in listOf(0f, .1f, .3f, .5f, .65f, .9f, 1f)) assertEquals(how(v), how(resting(v))) }
    @Test fun `one key press moves one mark, from anywhere`() { assertEquals(2 / 3f, notch(stepped(.3f, 1, 3))); assertEquals(0f, notch(stepped(.3f, -1, 3))); assertEquals(1f, notch(stepped(1f, 1, 3))) }
    @Test fun `short answers stand side by side and long or many ones open from a line`() {
        assertTrue(sideBySide(listOf("Tight", "Normal", "Airy"), false)); assertTrue(sideBySide(listOf("Small", "Normal", "Large", "Largest"), false))
        assertFalse(sideBySide(listOf("Tight", "Normal", "Airy"), true)); assertFalse(sideBySide(listOf("1 s later", "½ s later", "As written", "½ s sooner", "1 s sooner"), false)); assertFalse(sideBySide(listOf("Automatic", "Data saver", "Normal", "High"), false))
    }
}
