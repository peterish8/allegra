package com.peterish8.luvlyrics.play

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Another device that is playing instead of this phone. Each call returns true when it took the command. */
interface Remote {
    fun toggle(): Boolean
    fun next(): Boolean
    fun back(): Boolean
    fun seek(second: Float): Boolean
    fun play(songs: List<Song>, at: Int): Boolean
}

/**
 * What is playing and what comes next. This is the only class that talks to [PlayService], and the only owner of the queue:
 * every change goes through [mirror], so this list, ExoPlayer's list and the saved file never disagree.
 *
 * It answers taps before the service has connected (they run the moment it has), and it is never the one to start sound at launch.
 */
class Player(private val context: Context, private val scope: CoroutineScope, private val files: SafeFiles, private val owner: () -> String) {
    var queue by mutableStateOf<List<Item>>(emptyList()); private set
    var index by mutableIntStateOf(0); private set
    /** The listener wants sound. The button follows this, so it answers a tap at once. */
    var playing by mutableStateOf(false); private set
    /** Sound is wanted but has to wait for the network. */
    var waiting by mutableStateOf(false); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableStateOf(Repeat.Off); private set
    var speed by mutableFloatStateOf(1f); private set
    var pitch by mutableFloatStateOf(1f); private set
    /** Where this queue came from, for "Playing from". */
    var from by mutableStateOf(""); private set
    /** Moves four times a second while there is sound, and on every jump. */
    var beat by mutableLongStateOf(0L); private set
    var sleepLeft by mutableLongStateOf(0L); private set
    var pauseAtEnd by mutableStateOf(false); private set
    /** A short sentence for the listener, shown once. */
    var say by mutableStateOf<String?>(null)

    val item get() = queue.getOrNull(index)
    val song get() = item?.song
    val upcoming get() = queue.drop(index + 1)

    /* Set once by the app. */
    /** The file for a song that is on this phone. */
    var local: (Song) -> String? = { null }
    var online: () -> Boolean = { true }
    /** Another song took over. */
    var onTurn: (Song?) -> Unit = {}
    /** The queue is about to run out, or has a new reason to be refilled. */
    var onNeed: () -> Unit = {}
    var remote: Remote? = null
    val ear = Ear({ s, at -> onHeard(s, at) }, { onListen(it) })
    var onHeard: (Song, Long) -> Unit = { _, _ -> }
    var onListen: (Listen) -> Unit = {}

    private var c: MediaController? = null
    private var opening = false
    private val later = ArrayList<(MediaController) -> Unit>()
    private var original: List<String> = emptyList()
    private var lost = 0
    private var stuck = false
    private var sleepJob: Job? = null
    private val disk = Dispatchers.IO.limitedParallelism(1)
    /** Until the player answers, the place it was left at. */
    private var restoredSec = 0f
    private var touched = false

    fun position(): Float = c?.let { if (it.mediaItemCount > 0) it.currentPosition.coerceAtLeast(0) / 1000f else null } ?: restoredSec
    fun length(): Float { val d = c?.duration ?: C.TIME_UNSET; return if (d > 0) d / 1000f else (song?.duration ?: 0).toFloat() }
    fun buffered(): Float = (c?.bufferedPosition ?: 0L) / 1000f

    private fun with(run: (MediaController) -> Unit) { touched = true; c?.let(run) ?: run { later += run; open() } }

    /* ---------- starting ---------- */

    /** The song that was in the mini player, drawn before anything has loaded. */
    fun preview(s: Song, second: Float) { if (queue.isEmpty() && !touched) { queue = listOf(Item("preview", s)); index = 0; restoredSec = second } }

    /** Connects to the service. A queue that is still playing is taken over as it is; a stopped one comes back paused. */
    fun open() {
        if (opening) return; opening = true
        scope.launch {
            val saved = withContext(disk) { files.read(FILE)?.let(::Saved) }?.takeIf { it.owner == owner() && it.items.isNotEmpty() }
            val m = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlayService::class.java))).buildAsync().await()
            m.addListener(Listener(m)); c = m
            if (m.mediaItemCount > 0) {
                val known = saved?.items.orEmpty().associateBy { it.id }
                queue = (0 until m.mediaItemCount).map { i -> m.getMediaItemAt(i).let { known[it.mediaId] ?: read(it) } }; index = m.currentMediaItemIndex
                saved?.let { from = it.from; shuffle = it.shuffle; original = it.original }; repeat = of(m.repeatMode); speed = m.playbackParameters.speed; pitch = m.playbackParameters.pitch
            } else if (saved != null && !touched) {
                queue = saved.items; index = saved.index; from = saved.from; shuffle = saved.shuffle; original = saved.original; restoredSec = saved.second
                m.repeatMode = mode(saved.repeat); repeat = saved.repeat; tune(m, saved.speed, saved.pitch)
                // Laid out, not loaded: no bytes are spent and no sound can start until play is pressed.
                m.setMediaItems(queue.map(::media), index, (saved.second * 1000).toLong())
            } else if (queue.singleOrNull()?.id == "preview") queue = emptyList()
            later.toList().also { later.clear() }.forEach { it(m) }
            sync(m); if (song != null) onTurn(song)
            var tick = 0
            while (true) { delay(250); if (m.isPlaying) { beat++; hear(m); if (++tick % 20 == 0) persist() } }
        }
    }

    private inner class Listener(private val m: MediaController) : P.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) { lost = 0; stuck = false }; sync(m) }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { if (!playWhenReady) { hear(m); ear.leave(Exit.Paused) }; sync(m); persist() }
        override fun onPlaybackStateChanged(state: Int) { if (state == P.STATE_ENDED) { ear.leave(Exit.Ended); pauseAtEnd = false }; sync(m) }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == P.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            ear.leave(Exit.Ended)
            if (reason == P.MEDIA_ITEM_TRANSITION_REASON_AUTO && pauseAtEnd) { pauseAtEnd = false; m.pause() }
            if (m.currentMediaItemIndex != index) { index = m.currentMediaItemIndex; onTurn(song) }
            if (reason == P.MEDIA_ITEM_TRANSITION_REASON_AUTO) song?.let { if (!can(it)) skipUnplayable(m) }
            if (upcoming.size < 5) onNeed()
            sync(m); persist()
        }
        override fun onPlayerError(error: PlaybackException) {
            if (PlayService.isNetwork(error) || !online()) { stuck = true; sync(m); return }
            ear.leave(Exit.Lost); val name = song?.name.orEmpty()
            if (++lost <= 3 && m.hasNextMediaItem()) { say = "$name wouldn’t play, so here’s the next one"; m.seekToNextMediaItem(); m.prepare(); m.play() } else { m.pause(); say = "$name won’t play right now"; sync(m) }
        }
    }

    /** The network is back: carry on from the same second, if sound was still wanted. */
    fun reconnected() { val m = c ?: return; if (stuck && m.playWhenReady) { stuck = false; m.prepare() } }

    /* ---------- playing ---------- */

    /** Plays [songs] from [at]. Choosing the song that is already playing keeps its place and changes only what follows. */
    fun play(songs: List<Song>, at: Int = 0, from: String = "", shuffled: Boolean = false) {
        if (songs.isEmpty()) return
        if (remote?.play(songs, at) == true) return
        val start = at.coerceIn(0, songs.lastIndex); val items = songs.map(::fresh); val same = !shuffled && songs[start].ref == song?.ref && playing
        this.from = from; shuffle = false; original = items.map { it.id }; pauseAtEnd = false
        // The screen answers now; the service follows.
        if (!same) ear.leave(Exit.Switched)
        queue = items; index = start; playing = true; waiting = !same; restoredSec = 0f
        with { m -> m.setMediaItems(items.map(::media), start, if (same) m.currentPosition else 0L); m.prepare(); m.play(); if (shuffled) changeShuffle(true); sync(m); persist() }
        onTurn(song); if (upcoming.size < 5) onNeed()
    }
    fun play(s: Song, from: String = "") = play(listOf(s), 0, from)

    fun toggle() {
        if (remote?.toggle() == true) return
        if (song == null) return
        val on = !playing; playing = on
        with { m ->
            if (on) { if (m.playbackState == P.STATE_ENDED) m.seekTo(0, 0); m.prepare(); m.play() } else m.pause()
            sync(m)
        }
        if (on && upcoming.size < 5) onNeed()
    }
    fun pause() { if (playing) toggle() }
    fun next() {
        if (remote?.next() == true) return
        val k = QueueMath.firstPlayable(queue, index + 1, 1, ::can) ?: if (repeat == Repeat.All) QueueMath.firstPlayable(queue, 0, 1, ::can) else null
        if (k != null) to(k) else say = if (online()) "That’s the end of the queue" else "Nothing else is downloaded"
    }
    /** Past three seconds, back means the start of this song. */
    fun back() { if (remote?.back() == true) return; if (position() > 3 || index == 0) seek(0f) else QueueMath.firstPlayable(queue, index - 1, -1, ::can)?.let(::to) ?: seek(0f) }
    fun to(i: Int) {
        if (i !in queue.indices || i == index) return
        c?.let { hear(it) }; ear.leave(Exit.Skipped); index = i; restoredSec = 0f; playing = true
        with { m -> m.seekTo(i, 0); m.prepare(); m.play(); sync(m); persist() }
        onTurn(song); if (upcoming.size < 5) onNeed()
    }
    /** Jumps inside the song. Whether it is playing does not change. */
    fun seek(second: Float) { if (remote?.seek(second) == true) return; restoredSec = second; with { m -> m.seekTo((second * 1000).toLong()) }; beat++ }

    /* ---------- the queue ---------- */

    fun playNext(songs: List<Song>) { if (queue.isEmpty()) return play(songs); mirror(QueueMath.playNext(queue, index, songs.map(::fresh))) }
    fun addToQueue(songs: List<Song>) { if (queue.isEmpty()) return play(songs); mirror(QueueMath.add(queue, index, songs.map(::fresh))) }
    /** Takes a place out and returns how to put it back. The playing song cannot be taken out. */
    fun remove(id: String): (() -> Unit)? {
        val at = queue.indexOfFirst { it.id == id }; if (at < 0 || at == index) return null
        val was = queue[at]; mirror(QueueMath.remove(queue, index, at)); return { mirror(QueueMath.insert(queue, index, at, listOf(was))) }
    }
    fun move(id: String, to: Int) { val at = queue.indexOfFirst { it.id == id }; if (at >= 0) mirror(QueueMath.move(queue, index, at, to)) }
    fun clearUpcoming(): () -> Unit { val was = upcoming; mirror(QueueMath.Cut(queue.take(index + 1), index)); return { mirror(QueueMath.Cut(queue.take(index + 1) + was, index)) } }
    /** The radio's own places, replaced together. What the listener lined up is never touched. */
    fun radio(songs: List<Song>) {
        val mine = queue.take(index + 1) + upcoming.filter { !it.auto }; val had = upcoming.filter { it.auto }.associateBy { it.song.ref }
        mirror(QueueMath.Cut(mine + songs.map { s -> had[s.ref] ?: fresh(s).copy(auto = true) }, index))
    }

    fun changeShuffle(on: Boolean) { if (on == shuffle) return; shuffle = on; if (on) original = queue.map { it.id }; mirror(if (on) QueueMath.shuffleUpcoming(queue, index) else QueueMath.restoreOrder(queue, index, original)) }
    fun cycleRepeat() { repeat = Repeat.entries[(repeat.ordinal + 1) % 3]; val r = repeat; with { m -> m.repeatMode = mode(r); persist() } }
    /** [tempo] and [pitch] of 1 are the song as it was made. */
    fun changeTempo(tempo: Float, pitch: Float = 1f) { with { m -> tune(m, tempo, pitch); persist() } }
    private fun tune(m: MediaController, tempo: Float, tone: Float) { speed = tempo.coerceIn(.5f, 2f); pitch = tone.coerceIn(.5f, 2f); m.playbackParameters = PlaybackParameters(speed, pitch) }

    /* ---------- sleep ---------- */

    fun sleepIn(minutes: Int) {
        cancelSleep(); val end = SystemClock.elapsedRealtime() + minutes * 60_000L
        sleepJob = scope.launch {
            while (true) { val left = end - SystemClock.elapsedRealtime(); if (left <= 0) break; sleepLeft = left; c?.volume = QueueMath.fade(left); delay(if (left < 6_000) 100 else 1_000) }
            sleepLeft = 0; c?.pause(); c?.volume = 1f; sleepJob = null
        }
    }
    fun sleepAtEnd() { cancelSleep(); pauseAtEnd = true }
    fun cancelSleep() { sleepJob?.cancel(); sleepJob = null; sleepLeft = 0; pauseAtEnd = false; c?.volume = 1f }

    /** Another listener, or none: the sound stops and the queue is gone. */
    fun forget() {
        cancelSleep(); ear.forget(); queue = emptyList(); index = 0; playing = false; waiting = false; from = ""; original = emptyList(); shuffle = false
        c?.run { stop(); clearMediaItems() }; onTurn(null); scope.launch(disk) { files.drop(FILE) }
    }

    /* ---------- inside ---------- */

    /** Online anything plays; offline only what is here. */
    private fun can(s: Song) = online() || s.onPhone || local(s) != null
    private fun skipUnplayable(m: MediaController) {
        val k = QueueMath.firstPlayable(queue, index + 1, 1, ::can)
        // Nothing saved to fall back on: the song keeps its place and starts when the network is back.
        if (k == null) return
        say = "Skipped to a downloaded song"; m.seekTo(k, 0)
    }

    private fun mirror(cut: QueueMath.Cut) {
        val was = queue; val at = index; queue = cut.queue; index = cut.index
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
        playing = m.playWhenReady && m.playbackState != P.STATE_ENDED && (m.playbackState != P.STATE_IDLE || stuck)
        waiting = playing && (m.playbackState == P.STATE_BUFFERING || stuck); beat++
    }
    private fun hear(m: MediaController) { val i = item ?: return; if (m.playWhenReady) ear.hear(i.id, i.song, from, m.currentPosition / 1000.0, SystemClock.elapsedRealtime(), System.currentTimeMillis()) }

    private fun fresh(s: Song) = Item(UUID.randomUUID().toString().take(8), s)
    private fun media(i: Item): MediaItem {
        val s = i.song; val file = local(s)
        return MediaItem.Builder().setMediaId(i.id).apply { if (file != null) setUri(Uri.parse(file)) else { setUri(s.url); if (!s.onPhone) setCustomCacheKey(s.ref) } }
            .setMediaMetadata(MediaMetadata.Builder().setTitle(s.name).setArtist(s.artist).setAlbumTitle(s.album).setArtworkUri(Uri.parse(s.art(500))).setExtras(Bundle().apply { putString("song", s.json().toString()); putBoolean("auto", i.auto) }).build()).build()
    }
    private fun read(m: MediaItem): Item {
        val extras = m.mediaMetadata.extras; val s = runCatching { extras?.getString("song")?.let { Song.restore(JSONObject(it)) } }.getOrNull()
        return Item(m.mediaId, s ?: Song("unknown:${m.mediaId}", m.mediaMetadata.title?.toString().orEmpty(), m.mediaMetadata.artist?.toString().orEmpty()), extras?.getBoolean("auto") == true)
    }

    private fun persist() {
        if (queue.isEmpty()) return
        val o = JSONObject().put("v", 1).put("owner", owner()).put("items", JSONArray().also { a -> queue.forEach { a.put(it.song.json().put("id", it.id).put("auto", it.auto)) } })
            .put("index", index).put("second", position().toDouble()).put("from", from).put("shuffle", shuffle).put("repeat", repeat.name).put("original", JSONArray(original)).put("speed", speed.toDouble()).put("pitch", pitch.toDouble())
        scope.launch(disk) { runCatching { files.write(FILE, o.toString()) } }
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
