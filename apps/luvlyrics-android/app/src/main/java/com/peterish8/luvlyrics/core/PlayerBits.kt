package com.peterish8.luvlyrics.core

/** Small rules of the player and the lyrics, kept apart from the screen so they can be tested. */
object PlayerBits {
    /**
     * How far words without timing move in [seconds], so their end arrives with the song's. The first ten seconds are the
     * intro and do not count.
     */
    fun plainStep(content: Float, viewport: Float, duration: Float, seconds: Float): Float {
        val over = content - viewport
        if (over <= 0f || duration <= 0f) return 0f
        return over * seconds / if (duration > 10f) duration - 10f else duration
    }

    /** What a downloaded file really is, from its first bytes: the file's own name does not say. Extension to type. */
    fun soundKind(head: ByteArray): Pair<String, String> {
        fun at(i: Int, s: String) = head.size >= i + s.length && String(head, i, s.length, Charsets.ISO_8859_1) == s
        return when {
            at(4, "ftyp") -> "m4a" to "audio/mp4"
            at(0, "OggS") -> "ogg" to "audio/ogg"
            at(0, "fLaC") -> "flac" to "audio/flac"
            else -> "mp3" to "audio/mpeg"
        }
    }

    /** A song title as a file name. */
    fun fileName(title: String): String = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(60).ifBlank { "Ringtone" }
}
