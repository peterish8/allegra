package com.peterish8.luvlyrics.echo

import androidx.compose.runtime.snapshotFlow
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** This phone's player, as an Echo room uses it. */
class EchoSeat(private val app: App) : EchoPlayer {
    private val p get() = app.player
    override val song: Song? get() = p.ownSong
    override val playing get() = p.sounding
    override val ready get() = p.loaded
    override fun position() = p.ownPosition()
    override fun length() = p.here { length() }
    override fun load(song: Song, second: Float, play: Boolean) { app.scope.launch { p.lay(listOf(song), second.toDouble(), play, "Echo room") } }
    override fun setPlaying(on: Boolean) { if (p.sounding != on) p.here { toggle() } }
    override fun seek(second: Float) { p.here { seek(second) } }
    override fun playNext(song: Song) { p.here { playNext(listOf(song)) } }
    override fun next() { p.here { next() } }
    override fun back() { p.here { back() } }
    override fun setVolume(level: Float) { p.here { changeVolume(level) } }
    override var own: EchoOwn? = null

    init {
        app.scope.launch { snapshotFlow { p.ownSong?.ref }.drop(1).collect { if (it != null) own?.turned() } }
        app.scope.launch { snapshotFlow { p.sounding }.drop(1).collect { own?.played() } }
        app.scope.launch { snapshotFlow { p.volume }.drop(1).collect { own?.volume(it) } }
        p.onSeek = { own?.sought(it) }
    }
}
