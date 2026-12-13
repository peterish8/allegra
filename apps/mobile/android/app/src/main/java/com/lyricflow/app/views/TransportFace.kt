package com.lyricflow.app.views

/**
 * What the app's play button shows and says, decided from the player (pure, JVM-tested).
 *
 * [showsPlaying] is `playback/PlayerResume.showsPlaying`: a player held back by another app's audio focus shows Play,
 * so a tap resumes it instead of pausing music nobody can hear. While it wants to play but has no sound yet (Media3
 * buffering, or the app still fetching the song) it shows Loading: the same pause action, announced as loading.
 */
enum class TransportFace(val label: String, val showsPause: Boolean, val loading: Boolean) {
    PLAY("Play", false, false),
    PAUSE("Pause", true, false),
    LOADING("Loading. Pause", true, true);

    companion object {
        fun of(showsPlaying: Boolean, buffering: Boolean, appLoading: Boolean): TransportFace = when {
            !showsPlaying -> PLAY
            buffering || appLoading -> LOADING
            else -> PAUSE
        }
    }
}
