package com.peterish8.luvlyrics.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlintTest {
    @Test fun `the light goes evenly round the glass and starts again where it began`() {
        assertEquals(0f, Glint.at(0), 0f); assertEquals(.5f, Glint.at(4_500_000_000), .0001f); assertEquals(0f, Glint.at(9_000_000_000), .0001f)
        // However long the phone has been on.
        for (ns in longArrayOf(8_999_999_999, 123_456_789_012_345, Long.MAX_VALUE)) assertTrue(Glint.at(ns) in 0f..1f)
    }
}
