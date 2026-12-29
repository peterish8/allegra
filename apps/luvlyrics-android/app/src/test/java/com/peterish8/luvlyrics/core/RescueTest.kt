package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RescueTest {
    @Test fun theReportKeepsPlacesAndLeavesMessagesOut() {
        val text = Rescue.report(IllegalStateException("searched: a private thing", RuntimeException("more")), 1, 0L, "2.0", 34)
        assertTrue(text.contains("java.lang.IllegalStateException") && text.contains("Caused by java.lang.RuntimeException"))
        assertFalse(text.contains("private thing"))
        assertEquals(1, Rescue.early(text))
    }

    @Test fun noFileMeansNoEarlyCrashes() {
        assertEquals(0, Rescue.early(null))
        assertEquals(0, Rescue.early("damaged"))
    }
}
