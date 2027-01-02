package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TogetherTest {
    @Test fun aSmallGapIsLeftAlone() = assertEquals(1f, Together.rate(.01), 0f)

    @Test fun behindPlaysFasterAheadSlower() {
        assertTrue(Together.rate(.2) > 1f)
        assertTrue(Together.rate(-.2) < 1f)
        assertTrue(Together.rate(.34) <= 1.06f)
    }

    @Test fun aThirdOfASecondClosesInSeconds() {
        var drift = .34; var seconds = 0
        while (abs(drift) >= Together.CLOSE && seconds < 100) { drift -= Together.rate(drift) - 1; seconds++ }
        assertTrue(seconds < 10)
    }

    @Test fun onlyALargeGapJumps() {
        assertTrue(Together.far(1.0))
        assertTrue(!Together.far(.3))
    }

    @Test fun theLeadGrowsByWhatAJumpMissedAndStaysSane() {
        assertEquals(.32, Together.lead(.2, .2), 1e-9)
        assertEquals(0.0, Together.lead(.1, -1.0), 0.0)
        assertEquals(1.0, Together.lead(.9, 1.0), 0.0)
    }
}
