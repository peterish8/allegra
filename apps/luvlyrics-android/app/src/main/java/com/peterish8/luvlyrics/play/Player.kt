package com.peterish8.luvlyrics.play

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player as P
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import kotlin.math.abs
import com.peterish8.luvlyrics.live.Cue
import com.peterish8.luvlyrics.live.Now
import com.peterish8.luvlyrics.live.QUEUE_LIMIT
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Someone other than this phone's buttons decides what plays: another of the listener's devices, or a room. The buttons then ask it. */
interface Outside {
    val now: Now
    /** "Living room laptop", "Maya's LuvLink". */
    val name: String
    /** True when the sound itself comes from somewhere else. */
    val away: Boolean
    fun position(): Double
    fun send(cue: Cue)
}

/**
 * What is playing and what comes next. This is the only class that talks to [PlayService], and the only owner of the queue:
 * every change goes through [mirror], so this list, ExoPlayer's list and the saved file never disagree.
 *
 * It answers taps before the service has connected (they run the moment it has), and it is never the one to start sound at launch.
 *
 * While [outside] is set, everything a screen reads here is what that other player is doing, and every button is sent to it. This
 * phone's own player is then reached through [here], and its own state through [own].
 */
class Player(private val context: Context, private val scope: CoroutineScope, private val files: SafeFiles, private val owner: () -> String) {
    /* This phone's own player. */
    private var list by mutableStateOf<List<Item>>(emptyList())
    private var spot by mutableIntStateOf(0)
    private var on by mutableStateOf(false)
    private var held by mutableStateOf(false)
    private var mixed by mutableStateOf(false)
    private var loop by mutableStateOf(Repeat.Off)
    private var source by mutableStateOf("")
    private val rest get() = list.drop(spot + 1)
    private val current get() = list.getOrNull(spot)

    var outside by mutableStateOf<Outside?>(null)
    private val theirs by derivedStateOf { outside?.now?.let { n -> val times = HashMap<String, Int>(); listOfNotNull(n.song).plus(n.queue).map { s -> val k = times.merge(s.ref, 1, Int::plus)!!; Item("away:${s.ref}:$k", s) } } }

    /* What a screen shows. */
    val queue: List<Item> get() = theirs ?: list
    val index: Int get() = if (outside != null) 0 else spot
    /** The listener wants sound. The button follows this, so it answers a tap at once. */
    val playing: Boolean get() = outside?.now?.playing ?: on
    /** Sound is wanted but has to wait for the network. */
    val waiting: Boolean get() = outside == null && held
    val shuffle: Boolean get() = outside?.now?.shuffle ?: mixed
    val repeat: Repeat get() = outside?.now?.repeat ?: loop
    /** Where this queue came from, for "Playing from". */
    val from: String get() = outside?.name ?: source
    val item get() = queue.getOrNull(index).takeIf { outside?.let { it.now.song != null } != false }
    val song get() = item?.song
    val upcoming get() = queue.drop(index + 1)

    var speed by mutableFloatStateOf(1f); private set
    var pitch by mutableFloatStateOf(1f); private set
    /** This player's own loudness, 0 to 1, under the phone's volume keys. */
    var volume by mutableFloatStateOf(1f); private set
    /** Moves four times a second while there is sound, and on every jump. */
    var beat by mutableLongStateOf(0L); private set
    var sleepLeft by mutableLongStateOf(0L); private set
    var pauseAtEnd by mutableStateOf(false); private set
    /** How far a calm night has come, 0 to 1. The light of the room goes down with it, and comes back with the next song somebody plays. */
    var night by mutableFloatStateOf(0f); private set
    /** A short sentence for the listener, shown once. */
    var say by mutableStateOf<String?>(null)
    /** Why the song on this phone is silent although it should not be. Play tries it again. */
    var trouble by mutableStateOf<Trouble?>(null); private set

    /* Set once by the app. */
    /** The file for a song that is on this phone. */
    var local: (Song) -> String? = { null }
    var online: () -> Boolean = { true }
    /** Another song took over. */
    var onTurn: (Song?) -> Unit = {}
    /** The listener picked something to hear, here or for another device. */
    var onPick: () -> Unit = {}
    /** The queue is about to run out, or has a new reason to be refilled. */
    var onNeed: () -> Unit = {}
    /** A room moves to the next song itself, so the end of one is only reported. */
    var onEnd: () -> Unit = {}
    /** The listener jumped inside the song on this phone. */
    var onSeek: (Float) -> Unit = {}
    /** Asked before a new pick starts here. True means it was taken elsewhere. */
    var route: (Cue.Start, String) -> Boolean = { _, _ -> false }
    val ear = Ear({ s, at -> onHeard(s, at) }, { onListen(it) })
    var onHeard: (Song, Long) -> Unit = { _, _ -> }
    var onListen: (Listen) -> Unit = {}

    private var c: MediaController? = null
    private var opening = false
    private val later = ArrayList<(MediaController) -> Unit>()
    private var original: List<String> = emptyList()
    private var lost = 0
    private var stuck = false
    private val mend = Mend()
    /** The song is being loaded again. For a moment nothing is loaded at all, and the button must not blink. */
    private var reviving = false
    private var sleepJob: Job? = null
    private val disk = Dispatchers.IO.limitedParallelism(1)
    /** Until the player answers, the place it was left at. */
    private var restoredSec = 0f
    private var touched = false
    private var direct = false
    private var laying: CompletableDeferred<Boolean>? = null
    private var level = 1f

    /** Runs [run] on this phone's own player, whoever is in charge. */
    fun <T> here(run: Player.() -> T): T { val was = direct; direct = true; try { return run() } finally { direct = was } }
    private fun ask(cue: Cue): Boolean { if (direct) return false; val o = outside ?: return false; o.send(cue); return true }

    /** This phone's own player, for the devices and rooms it answers to. */
    fun own() = Now(current?.song?.takeIf { !it.onPhone }, rest.map { it.song }.filter { !it.onPhone }.take(QUEUE_LIMIT), on, ownPosition().toDouble(), volume.toDouble(), mixed, loop)
    val ownSong get() = current?.song
    val ownQueue: List<Item> get() = list
    val ownRest: List<Item> get() = rest
    val ownRepeat get() = loop
    val sounding get() = on
    /** The song is ready to be heard. */
    val loaded get() = c?.playbackState == P.STATE_READY
    fun ownPosition(): Float = c?.let { if (it.mediaItemCount > 0) it.currentPosition.coerceAtLeast(0) / 1000f else null } ?: restoredSec
    /** The second that leaves the speaker now, for playing in step with another device. [late] is what this speaker adds and nothing can measure. */
    fun heardPosition(): Double = (PlayService.spot?.invoke()?.let { it / 1000.0 } ?: ownPosition().toDouble()) + late.shift
    val late = Late(context)
    /** The other player moved on: whatever shows the time draws again. */
    fun pulse() { beat++ }

    fun position(): Float = outside?.position()?.toFloat() ?: ownPosition()
    fun length(): Float { outside?.let { return (it.now.song?.duration ?: 0).toFloat() }; val d = c?.duration ?: C.TIME_UNSET; return if (d > 0) d / 1000f else (current?.song?.duration ?: 0).toFloat() }
    fun buffered(): Float = if (outside != null) 0f else (c?.bufferedPosition ?: 0L) / 1000f

    private fun with(run: (MediaController) -> Unit) { touched = true; c?.let(run) ?: run { later += run; open() } }

    /* ---------- starting ---------- */

    /** The song that was in the mini player, drawn before anything has loaded. */
    fun preview(s: Song, second: Float) { if (list.isEmpty() && !touched) { list = listOf(Item("preview", s)); spot = 0; restoredSec = second } }

    /** The queue the app before this one left on the phone, paused where it was. Not over a queue that is here, nor once a button has been pressed. */
    fun adopt(songs: List<Song>, at: Int, second: Float) {
        if (songs.isEmpty()) return; open()
        val put = { m: MediaController -> if (!touched && m.mediaItemCount == 0) {
            list = songs.map(::fresh); spot = at.coerceIn(0, songs.lastIndex); restoredSec = second
            m.setMediaItems(list.map(::media), spot, (second * 1000).toLong()); sync(m); onTurn(current?.song); persist()
        } }
        // This app's own queue is read first, so it is known whether there is one.
        c?.let(put) ?: run { later += put }
    }

    /** Connects to the service. A queue that is still playing is taken over as it is; a stopped one comes back paused. */
    fun open() {
        if (opening) return; opening = true
        scope.launch {
            val saved = withContext(disk) { files.read(FILE)?.let(::Saved) }?.takeIf { it.owner == owner() && it.items.isNotEmpty() }
            val m = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlayService::class.java))).buildAsync().await()
            m.addListener(Listener(m)); c = m
            if (muted) loud(level)
            if (m.mediaItemCount > 0) {
                val known = saved?.items.orEmpty().associateBy { it.id }
                list = (0 until m.mediaItemCount).map { i -> m.getMediaItemAt(i).let { known[it.mediaId] ?: read(it) } }; spot = m.currentMediaItemIndex
                saved?.let { source = it.from; mixed = it.shuffle; original = it.original }; loop = of(m.repeatMode); speed = m.playbackParameters.speed; pitch = m.playbackParameters.pitch
            } else if (saved != null && !touched) {
                list = saved.items; spot = saved.index; source = saved.from; mixed = saved.shuffle; original = saved.original; restoredSec = saved.second
                m.repeatMode = mode(saved.repeat); loop = saved.repeat; tune(m, saved.speed, saved.pitch)
                // Laid out, not loaded: no bytes are spent and no sound can start until play is pressed.
                m.setMediaItems(list.map(::media), spot, (saved.second * 1000).toLong())
            } else if (list.singleOrNull()?.id == "preview") list = emptyList()
            later.toList().also { later.clear() }.forEach { it(m) }
            sync(m); if (current != null) onTurn(current?.song)
            var tick = 0
            while (true) { delay(250); if (m.isPlaying) { beat++; hear(m); mend.sound(SystemClock.elapsedRealtime()); if (++tick % 20 == 0) persist() } else if (m.playWhenReady && laying == null && (stuck || m.playbackState == P.STATE_BUFFERING)) nurse(m) }
        }
    }

    /** Sound is wanted and is not there: load it again, fetch it afresh, or say so. */
    private fun nurse(m: MediaController) { when (mend.wait(SystemClock.elapsedRealtime(), m.bufferedPosition, stuck, online())) {
        Mend.Act.None -> Unit
        Mend.Act.Reload -> { reviving = true; if (!stuck) m.stop(); stuck = false; m.prepare() }
        // What was kept of the song may itself be the trouble, and a lighter version has a better chance.
        Mend.Act.Afresh -> { reviving = true; stuck = false; Link.stalled(); PlayService.reload?.invoke() ?: m.prepare() }
        Mend.Act.Tell -> { stuck = false; m.pause(); trouble = Trouble.Slow; sync(m) }
    } }
    private fun calm() { mend.fresh(); trouble = null; reviving = false }

    private inner class Listener(private val m: MediaController) : P.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) { lost = 0; stuck = false; trouble = null; if (sleepJob == null) night = 0f }; sync(m) }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { if (!playWhenReady) { hear(m); ear.leave(Exit.Paused) }; sync(m); persist() }
        override fun onPlaybackStateChanged(state: Int) { if (state == P.STATE_READY) { laying?.complete(true); reviving = false }; if (state == P.STATE_ENDED) { ear.leave(Exit.Ended); if (pauseAtEnd) night = 1f; pauseAtEnd = false; onEnd() }; sync(m) }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == P.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            ear.leave(Exit.Ended); calm()
            if (reason == P.MEDIA_ITEM_TRANSITION_REASON_AUTO && pauseAtEnd) { pauseAtEnd = false; night = 1f; m.pause() }
            if (m.currentMediaItemIndex != spot) { spot = m.currentMediaItemIndex; onTurn(current?.song) }
            if (reason == P.MEDIA_ITEM_TRANSITION_REASON_AUTO) current?.song?.let { if (!can(it)) skipUnplayable(m) }
            if (rest.size < 5) onNeed()
            sync(m); persist()
        }
        override fun onPlayerError(error: PlaybackException) { reviving = false
            // Whoever asked for this song is told; it is theirs to decide what comes instead.
            laying?.let { it.complete(false); m.pause(); sync(m); return }
            val why = Trouble.of(error.errorCode, error.cause?.message); if (why == null || (!online() && current?.song?.onPhone != true)) { stuck = true; sync(m); return }
            // Going on to the next one would blame each song in turn for a server that is off.
            if (why == Trouble.Away) { m.pause(); trouble = why; sync(m); return }
            ear.leave(Exit.Lost); val name = current?.song?.name.orEmpty()
            if (++lost <= 3 && m.hasNextMediaItem()) { say = "$name wouldn’t play, so here’s the next one"; m.seekToNextMediaItem(); m.prepare(); m.play() } else { m.pause(); trouble = why; sync(m) }
        }
    }

    /** The network is back: carry on from the same second, if sound was still wanted. */
    fun reconnected() { val m = c ?: return
        if (stuck && m.playWhenReady) { stuck = false; m.prepare() } else if (trouble == Trouble.Slow && !m.playWhenReady && mend.again(SystemClock.elapsedRealtime())) { calm(); m.prepare(); m.play(); sync(m) } }
    /** The listener asks for the same song again. What was kept of it is thrown away first: it may be what does not play. */
    fun retry() { if (current == null) return; calm(); reviving = true; lost = 0; stuck = false; on = true; held = true; with { m -> if (current?.song?.onPhone != true) PlayService.reload?.invoke(); m.prepare(); m.play(); sync(m) } }

    /* ---------- playing ---------- */

    /** Plays [songs] from [at]. Choosing the song that is already playing keeps its place and changes only what follows. */
    fun play(songs: List<Song>, at: Int = 0, from: String = "", shuffled: Boolean = false) {
        if (songs.isEmpty()) return
        val start = at.coerceIn(0, songs.lastIndex); if (!direct) onPick()
        if (!direct) { val cue = Cue.Start(songs[start], if (shuffled) (songs - songs[start]).shuffled() else songs.drop(start + 1)); if (route(cue, from) || ask(cue)) return }
        val items = songs.map(::fresh); val same = !shuffled && songs[start].ref == current?.song?.ref && on
        source = from; mixed = false; original = items.map { it.id }; pauseAtEnd = false; if (!same) calm()
        // The screen answers now; the service follows.
        if (!same) ear.leave(Exit.Switched)
        list = items; spot = start; on = true; held = !same; restoredSec = 0f
        with { m -> m.setMediaItems(items.map(::media), start, if (same) m.currentPosition else 0L); m.prepare(); m.play(); if (shuffled) here { changeShuffle(true) }; sync(m); persist() }
        onTurn(current?.song); if (rest.size < 5) onNeed()
    }
    fun play(s: Song, from: String = "") = play(listOf(s), 0, from)

    /** Loads [songs] at [second] for another device or a room, and says whether the first one can be heard here. */
    suspend fun lay(songs: List<Song>, second: Double, play: Boolean, from: String = ""): Boolean {
        val first = songs.first(); if (!can(first)) return false
        val same = first.ref == current?.song?.ref && c?.playbackState == P.STATE_READY; val items = songs.map(::fresh); val ok = CompletableDeferred<Boolean>()
        if (!same) ear.leave(Exit.Switched); laying?.complete(false); laying = ok; source = from; mixed = false; original = items.map { it.id }; pauseAtEnd = false
        list = items; spot = 0; on = play; held = play && !same; restoredSec = second.toFloat()
        with { m -> m.setMediaItems(items.map(::media), 0, (second * 1000).toLong()); m.playWhenReady = play; m.prepare(); if (m.playbackState == P.STATE_READY) ok.complete(true); sync(m); persist() }
        onTurn(first); val heard = withTimeoutOrNull(15_000) { ok.await() } == true; if (laying === ok) laying = null
        if (heard && play && rest.size < 5) onNeed(); return heard
    }

    fun toggle() {
        if (!direct) outside?.let { return it.send(if (it.now.playing) Cue.Pause else Cue.Play) }
        if (current == null) return
        val go = !on; if (go && trouble != null) return retry(); mend.fresh(); on = go
        with { m ->
            if (go) { if (m.playbackState == P.STATE_ENDED) m.seekTo(0, 0); m.prepare(); m.play() } else m.pause()
            sync(m)
        }
        if (go && rest.size < 5) onNeed()
    }
    fun pause() { if (playing) toggle() }
    /** Stops the sound of this phone only, whoever is in charge. */
    fun hush() = here { if (on) toggle() }
    /** Returns once this phone has really stopped, or false when it has not in time. */
    suspend fun silence(): Boolean { hush(); return withTimeoutOrNull(1_800) { while (c?.isPlaying == true) delay(20); true } == true }
    fun next() {
        if (ask(Cue.Next)) return
        val k = QueueMath.firstPlayable(list, spot + 1, 1, ::can) ?: if (loop == Repeat.All) QueueMath.firstPlayable(list, 0, 1, ::can) else null
        if (k != null) turn(k) else say = if (online()) "That’s the end of the queue" else "Nothing else is downloaded"
    }
    /** Past three seconds, back means the start of this song. */
    fun back() { if (ask(Cue.Back)) return; if (!direct && (ownPosition() > 3 || spot == 0)) onSeek(0f); here { if (ownPosition() > 3 || spot == 0) seek(0f) else QueueMath.firstPlayable(list, spot - 1, -1, ::can)?.let(::turn) ?: seek(0f) } }
    fun to(i: Int) {
        if (i !in queue.indices || i == index) return
        if (outside != null && !direct) { ask(Cue.Start(queue[i].song, queue.drop(i + 1).map { it.song })); return }
        turn(i)
    }
    private fun turn(i: Int) {
        if (i !in list.indices) return
        c?.let { hear(it) }; ear.leave(Exit.Skipped); calm(); spot = i; restoredSec = 0f; on = true
        with { m -> m.seekTo(i, 0); m.prepare(); m.play(); sync(m); persist() }
        onTurn(current?.song); if (rest.size < 5) onNeed()
    }
    /** Jumps inside the song. Whether it is playing does not change. */
    /** The place is named together with its song: a jump inside a song that is still loading would be ignored. */
    fun seek(second: Float) { if (ask(Cue.Seek(second.toDouble()))) { beat++; return }; if (!direct) onSeek(second); restoredSec = second; with { m -> m.seekTo(m.currentMediaItemIndex, (second * 1000).toLong()) }; beat++ }
    fun changeVolume(to: Float) { if (ask(Cue.Volume(to.coerceIn(0f, 1f).toDouble()))) return; volume = to.coerceIn(0f, 1f); loud(level) }
    private fun loud(k: Float) { level = k; c?.volume = if (muted) 0f else volume * k }
    private var muted = false
    /** Plays on unheard. The listener's own loudness stays what it was. */
    fun mute(on: Boolean) { if (muted != on) { muted = on; loud(level) } }

    /* ---------- the queue ---------- */

    fun playNext(songs: List<Song>) { if (songs.isEmpty() || ask(Cue.Add(songs, true))) return; if (list.isEmpty()) return play(songs); mirror(QueueMath.playNext(list, spot, songs.map(::fresh))) }
    fun addToQueue(songs: List<Song>) { if (songs.isEmpty() || ask(Cue.Add(songs))) return; if (list.isEmpty()) return play(songs); mirror(QueueMath.add(list, spot, songs.map(::fresh))) }
    /** Takes a place out and returns how to put it back. The playing song cannot be taken out. */
    fun remove(id: String): (() -> Unit)? {
        if (outside != null && !direct) { val at = upcoming.indexOfFirst { it.id == id }; if (at >= 0) ask(Cue.Remove(at, upcoming[at].song.ref)); return null }
        val at = list.indexOfFirst { it.id == id }; if (at < 0 || at == spot) return null
        val was = list[at]; mirror(QueueMath.remove(list, spot, at)); return { mirror(QueueMath.insert(list, spot, at, listOf(was))) }
    }
    fun move(id: String, to: Int) {
        if (outside != null && !direct) { val at = upcoming.indexOfFirst { it.id == id }; if (at >= 0) ask(Cue.Move(at, to - index - 1, upcoming[at].song.ref)); return }
        val at = list.indexOfFirst { it.id == id }; if (at >= 0) mirror(QueueMath.move(list, spot, at, to))
    }
    /** Puts [songs] in place of everything that was going to play next. Returns the way back. */
    fun lineUp(songs: List<Song>): () -> Unit { val back = clearUpcoming(); addToQueue(songs); return back }
    fun clearUpcoming(): () -> Unit {
        if (outside != null && !direct) { val was = upcoming.map { it.song }; ask(Cue.Clear); return { ask(Cue.Add(was)) } }
        val was = rest; mirror(QueueMath.Cut(list.take(spot + 1), spot)); return { mirror(QueueMath.Cut(list.take(spot + 1) + was, spot)) }
    }
    /** The radio's own places, replaced together. What the listener lined up is never touched. */
    fun radio(songs: List<Song>) {
        val mine = list.take(spot + 1) + rest.filter { !it.auto }; val had = rest.filter { it.auto }.associateBy { it.song.ref }
        mirror(QueueMath.Cut(mine + songs.map { s -> had[s.ref] ?: fresh(s).copy(auto = true) }, spot))
    }
    /** What follows, as another device wants it. Songs already waiting keep their place in memory; ones only this phone has stay at the end. */
    fun follow(songs: List<Song>) {
        val had = rest.toMutableList(); val next = songs.map { s -> had.firstOrNull { it.song.ref == s.ref }?.also { had -= it } ?: fresh(s) }
        val beyond = if (songs.isEmpty()) emptyList() else rest.filter { !it.song.onPhone }.drop(QUEUE_LIMIT).filter { it in had } + had.filter { it.song.onPhone }
        mirror(QueueMath.Cut(list.take(spot + 1) + next + beyond, spot))
    }

    fun changeShuffle(to: Boolean) { if (to == shuffle && !direct || ask(Cue.Shuffle(to)) || to == mixed) return; mixed = to; if (to) original = list.map { it.id }; mirror(if (to) QueueMath.shuffleUpcoming(list, spot) else QueueMath.restoreOrder(list, spot, original)) }
    fun cycleRepeat() = changeRepeat(Repeat.entries[(repeat.ordinal + 1) % 3])
    fun changeRepeat(to: Repeat) { if (ask(Cue.Repeats(to))) return; loop = to; with { m -> m.repeatMode = mode(to); persist() } }
    /** [tempo] and [pitch] of 1 are the song as it was made. */
    fun changeTempo(tempo: Float, pitch: Float = 1f) { with { m -> tune(m, tempo, pitch); persist() } }
    /** A shared room's own speed change: never shown or saved as the listener's. */
    fun nudge(rate: Float) { val m = c ?: return; if (abs(m.playbackParameters.speed - rate) > .001f) m.playbackParameters = PlaybackParameters(rate, pitch) }
    private fun tune(m: MediaController, tempo: Float, tone: Float) { speed = tempo.coerceIn(.5f, 2f); pitch = tone.coerceIn(.5f, 2f); m.playbackParameters = PlaybackParameters(speed, pitch) }

    /* ---------- sleep ---------- */

    fun sleepIn(minutes: Int) {
        cancelSleep(); val end = SystemClock.elapsedRealtime() + minutes * 60_000L
        sleepJob = scope.launch {
            while (true) { val left = end - SystemClock.elapsedRealtime(); if (left <= 0) break; if (left / 1000 != sleepLeft / 1000) sleepLeft = left; night = QueueMath.dusk(left, minutes * 60_000L); loud(QueueMath.fade(left)); delay(if (left < QueueMath.DRIFT + 1_000) 100 else 1_000) }
            sleepLeft = 0; night = 1f; pause(); hush(); loud(1f); sleepJob = null
        }
    }
    /** Pauses after this song. Its own ending is left as it was made; only the light goes down with it. */
    fun sleepAtEnd() { cancelSleep(); pauseAtEnd = true; val total = ((length() - position()) * 1000).toLong()
        sleepJob = scope.launch { while (pauseAtEnd) { night = QueueMath.dusk(((length() - position()) * 1000).toLong(), total); delay(1_000) }; sleepJob = null } }
    fun cancelSleep() { sleepJob?.cancel(); sleepJob = null; sleepLeft = 0; pauseAtEnd = false; night = 0f; loud(1f) }

    /** Another listener, or none: the sound stops and the queue is gone. */
    fun forget() {
        cancelSleep(); calm(); ear.forget(); list = emptyList(); spot = 0; on = false; held = false; source = ""; original = emptyList(); mixed = false
        c?.run { stop(); clearMediaItems() }; onTurn(null); scope.launch(disk) { files.drop(FILE) }
    }

    /* ---------- inside ---------- */

    /** Online anything plays; offline only what is here. */
    private fun can(s: Song) = online() || s.onPhone || local(s) != null
    private fun skipUnplayable(m: MediaController) {
        val k = QueueMath.firstPlayable(list, spot + 1, 1, ::can)
        // Nothing saved to fall back on: the song keeps its place and starts when the network is back.
        if (k == null) return
        say = "Skipped to a downloaded song"; m.seekTo(k, 0)
    }

    private fun mirror(cut: QueueMath.Cut) {
        val was = list; val at = spot; list = cut.queue; spot = cut.index
        with { m ->
            val keepsFront = cut.index == at && cut.queue.take(at + 1).map { it.id } == was.take(at + 1).map { it.id } && m.mediaItemCount == was.size
            if (keepsFront) {
                // Places that did not change keep the bytes they have loaded.
                val same = was.drop(at + 1).zip(cut.queue.drop(at + 1)).takeWhile { it.first.id == it.second.id }.size; val start = at + 1 + same
                m.replaceMediaItems(start, Int.MAX_VALUE, cut.queue.drop(start).map(::media))
            } else m.setMediaItems(cut.queue.map(::media), cut.index, m.currentPosition)
            persist()
        }
    }

    private fun sync(m: MediaController) {
        on = m.playWhenReady && m.playbackState != P.STATE_ENDED && (m.playbackState != P.STATE_IDLE || stuck || reviving)
        held = on && (m.playbackState == P.STATE_BUFFERING || stuck || reviving); beat++
    }
    private fun hear(m: MediaController) { val i = current ?: return; if (m.playWhenReady) ear.hear(i.id, i.song, source, m.currentPosition / 1000.0, SystemClock.elapsedRealtime(), System.currentTimeMillis()) }

    private fun fresh(s: Song) = Item(UUID.randomUUID().toString().take(8), s)
    /** A song that has a new name or a new picture shows it wherever it stands in the queue. The sound goes on: only what is told about it changes. */
    fun renew(s: Song) { if (list.none { it.song.ref == s.ref }) return; val at = list.indices.filter { list[it].song.ref == s.ref }; list = list.map { if (it.song.ref == s.ref) it.copy(song = it.song.copy(title = s.title, artist = s.artist, album = s.album, artwork = s.artwork, web = s.web)) else it }
        with { m -> if (m.mediaItemCount == list.size) for (k in at) m.replaceMediaItem(k, media(list[k], uris[list[k].id])); persist(); uris.keys.retainAll(list.map { it.id }.toSet()) } }
    /** Where the sound of each place comes from, as it was handed over. */
    private val uris = HashMap<String, String>()
    private fun media(i: Item, uri: String? = null): MediaItem {
        val s = i.song; val file = if (uri != null) uri.takeIf { it != s.url } else local(s); uris[i.id] = file ?: s.url
        return MediaItem.Builder().setMediaId(i.id).apply { if (file != null) setUri(Uri.parse(file)) else { setUri(s.url); if (!s.onPhone) setCustomCacheKey(s.ref) } }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(s.name).setArtist(s.artist).setAlbumTitle(s.album).setArtworkUri(Uri.parse(s.art(500))).setExtras(Bundle().apply { putString("song", s.json().toString()); putBoolean("auto", i.auto) }).build()).build()
    }
    private fun read(m: MediaItem): Item {
        val extras = m.mediaMetadata.extras; val s = runCatching { extras?.getString("song")?.let { Song.restore(JSONObject(it)) } }.getOrNull()
        return Item(m.mediaId, s ?: Song("unknown:${m.mediaId}", m.mediaMetadata.title?.toString().orEmpty(), m.mediaMetadata.artist?.toString().orEmpty()), extras?.getBoolean("auto") == true)
    }

    private fun persist() {
        if (list.isEmpty()) return
        // Only looked at here. A long queue takes a while to write out, and a pause waits for this thread.
        val o = JSONObject().put("v", 1).put("owner", owner()).put("index", spot).put("second", ownPosition().toDouble()).put("from", source).put("shuffle", mixed).put("repeat", loop.name).put("speed", speed.toDouble()).put("pitch", pitch.toDouble()); val all = list; val order = original
        scope.launch(disk) { runCatching { o.put("original", JSONArray(order)).put("items", JSONArray().also { a -> all.forEach { a.put(it.song.json().put("id", it.id).put("auto", it.auto)) } }); files.write(FILE, o.toString()) } }
    }
    private class Saved(o: JSONObject) {
        val owner: String = o.optString("owner")
        val items = o.optJSONArray("items").objects().mapNotNull { x -> Song.restore(x)?.let { Item(x.optString("id"), it, x.optBoolean("auto")) } }.filter { it.id.isNotEmpty() }
        val index = o.optInt("index").coerceIn(0, (items.size - 1).coerceAtLeast(0)); val second = o.optDouble("second", 0.0).toFloat(); val from: String = o.optString("from"); val shuffle = o.optBoolean("shuffle")
        val repeat = Repeat.entries.firstOrNull { it.name == o.optString("repeat") } ?: Repeat.Off; val original = o.optJSONArray("original").strings()
        val speed = o.optDouble("speed", 1.0).toFloat(); val pitch = o.optDouble("pitch", 1.0).toFloat()
    }
    private fun mode(r: Repeat) = when (r) { Repeat.Off -> P.REPEAT_MODE_OFF; Repeat.All -> P.REPEAT_MODE_ALL; Repeat.One -> P.REPEAT_MODE_ONE }
    private fun of(mode: Int) = when (mode) { P.REPEAT_MODE_ALL -> Repeat.All; P.REPEAT_MODE_ONE -> Repeat.One; else -> Repeat.Off }
    private companion object { const val FILE = "queue.json" }
}
