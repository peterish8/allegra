package com.peterish8.luvlyrics.play

/** Why a song is silent, in words a listener can use. While one of these stands, play tries again. */
enum class Trouble(val title: String, val text: String) {
    Slow("The sound stopped coming", "The connection is weak or the catalogue is busy. The song waits at the same second."),
    Gone("This song isn’t there any more", "The catalogue no longer has it. Another version may still play."),
    Away("LuvLyrics isn’t answering", "It’s not this song, and not your connection. What’s on this phone still plays."),
    Lost("This song’s file is gone", "It was moved or deleted from the phone."),
    Broken("This song won’t play", "Its file is damaged, or a kind this phone can’t play.");

    companion object {
        private val HTTP = Regex("""Response code: (\d{3})""")
        /** What an error of the player means for the listener. Null when it was only the connection: then waiting and trying again helps. */
        fun of(code: Int, message: String?): Trouble? { val http = message?.let(HTTP::find)?.groupValues?.get(1)?.toInt()
            return when {
                // 2000 to 2002: no answer. 2004: an answer that says no; a server that is overloaded says so with one of these.
                code in 2000..2002 || (code == 2004 && http != null && (http >= 500 || http == 408 || http == 429)) -> null
                // The host has switched the whole site off. Every other song would fail the same way.
                code == 2004 && http == 402 -> Away
                code == 2004 -> Gone; code == 2005 || code == 2006 -> Lost; else -> Broken } }
    }
}

/**
 * Notices that wanted sound does not come, and says what to do about it. A tunnel is waited out for as long as it takes; a stall
 * with the network there is loaded again, then fetched afresh in a lighter version, and after that the listener is told.
 * Times are a clock's milliseconds that never jump. Nothing here touches the player, so it can be tested.
 */
class Mend {
    enum class Act { None, Reload, Afresh, Tell }
    private var since = -1L; private var had = -1L; private var tries = 0; private var playing = -1L
    /** When the listener was told, for [again]. */
    private var told = -1L

    /** Sound is wanted and is not there. [loaded] is how far the song has arrived; [dead] means the loader itself has given up. */
    fun wait(now: Long, loaded: Long, dead: Boolean, online: Boolean): Act {
        playing = -1; if (!online || since < 0 || (loaded != had && !dead)) { since = now; had = loaded; return Act.None }
        if (now - since < if (dead) QUICK shl tries else STALL) return Act.None
        since = now; had = loaded; return when (tries++) { 0 -> Act.Reload; 1, 2 -> Act.Afresh; else -> { told = now; tries = 0; since = -1; Act.Tell } }
    }
    /** There is sound. Only a good while of it means that all is well again: a song that dies every few seconds must not try for ever. */
    fun sound(now: Long) { since = -1; if (playing < 0) playing = now else if (now - playing > WELL) tries = 0 }
    /** Another song, or the listener pressed something: a clean slate. */
    fun fresh() { since = -1; had = -1; tries = 0; playing = -1; told = -1 }
    /** The network is back. Music that only it had stopped goes on by itself, unless that was long ago. */
    fun again(now: Long) = told >= 0 && now - told <= WINDOW

    companion object { const val STALL = 14_000L; const val QUICK = 2_000L; const val WELL = 10_000L; const val WINDOW = 600_000L }
}
