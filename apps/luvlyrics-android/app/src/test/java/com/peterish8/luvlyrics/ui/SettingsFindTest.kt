package com.peterish8.luvlyrics.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsFindTest {
    private val all = listOf("Display size" to "text font big", "Lyrics size" to "text font words", "Vibration" to "haptic buzz", "Streaming quality" to "data mobile size")
    private fun find(q: String) = sought(q, all, { it.first }) { it.second }.map { it.first }

    @Test fun `another name for it finds it`() = assertEquals(listOf("Vibration"), find("Haptic"))
    @Test fun `every word has to fit`() { assertEquals(listOf("Lyrics size"), find(" lyrics  font ")); assertEquals(emptyList<String>(), find("lyrics buzz")) }
    @Test fun `a setting called that comes before one about it`() = assertEquals(listOf("Display size", "Lyrics size", "Streaming quality"), find("size"))
    @Test fun `half a word is enough and nothing finds nothing`() { assertEquals(listOf("Vibration"), find("vib")); assertEquals(emptyList<String>(), find("  ")) }
}
