package com.lyricflow.app.views

import org.junit.Assert.assertEquals
import org.junit.Test

class TransportFaceTest {

    @Test
    fun `a paused player offers Play whatever the app thinks is loading`() {
        assertEquals(TransportFace.PLAY, TransportFace.of(showsPlaying = false, buffering = false, appLoading = true))
        assertEquals(TransportFace.PLAY, TransportFace.of(showsPlaying = false, buffering = true, appLoading = false))
    }

    @Test
    fun `music held back by another app shows Play so a tap resumes it`() {
        // showsPlaying is false while playback is suppressed, even though the player still wants to play.
        assertEquals("Play", TransportFace.of(showsPlaying = false, buffering = false, appLoading = false).label)
    }

    @Test
    fun `waiting for sound is announced as loading and still pauses`() {
        val face = TransportFace.of(showsPlaying = true, buffering = true, appLoading = false)
        assertEquals(TransportFace.LOADING, face)
        assertEquals("Loading. Pause", face.label)
        assertEquals(true, face.showsPause)
        assertEquals(TransportFace.LOADING, TransportFace.of(showsPlaying = true, buffering = false, appLoading = true))
    }

    @Test
    fun `audible playback offers Pause`() {
        assertEquals(TransportFace.PAUSE, TransportFace.of(showsPlaying = true, buffering = false, appLoading = false))
    }
}
