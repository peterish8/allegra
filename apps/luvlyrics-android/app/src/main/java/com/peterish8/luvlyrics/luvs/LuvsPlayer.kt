package com.peterish8.luvlyrics.luvs

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.Link
import com.peterish8.luvlyrics.play.PlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How much of one preview was really heard. */
class Watch(val song: Song, val heard: Float, val length: Float)

/**
 * The sound of Luvs: its own small player holding the preview on screen and the one after it. It never touches the queue of
 * the main player, and it is let go shortly after Luvs is left.
 */
class LuvsPlayer private constructor(private val context: Context) : Player.Listener {
    /** Sound is wanted right now. */
    var playing by mutableStateOf(false); private set
    var buffering by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    /** How far through the preview, 0 to 1. */
    var progress by mutableFloatStateOf(0f); private set
    var seconds by mutableFloatStateOf(0f); private set
    var song: Song? = null; private set

    private var exo: ExoPlayer? = null
    private var paused = false
    private var resumeAt = 0L
    private var heardMs = 0L
    private var since = 0L
    private var letGo: Job? = null
    /** Songs whose length the catalog had wrong, so they cannot be cut. */
    private val whole = HashSet<String>()
    private var file: (Song) -> String? = { null }
    private var upNext: Song? = null
    /** Start at the best part of a song, or at its beginning. What is on now stays as it is. */
    var hook = true

    private fun open(): ExoPlayer = exo ?: run {
        val web = DefaultHttpDataSource.Factory().setConnectTimeoutMs(10_000).setReadTimeoutMs(15_000).setUserAgent("LuvLyrics")
        val cached = CacheDataSource.Factory().setCache(PlayService.cache(context)).setUpstreamDataSourceFactory(web).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // Previews are short visits: a little buffered is enough.
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(5_000, 20_000, 500, 1_000).setTargetBufferBytes(4 shl 20).build()
        ExoPlayer.Builder(context).setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(androidx.media3.datasource.ResolvingDataSource.Factory(DefaultDataSource.Factory(context, cached), com.peterish8.luvlyrics.play.PlaybackResolver(context))))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true).build().also {
                it.preloadConfiguration = ExoPlayer.PreloadConfiguration(5_000_000)
                // Looping is done by hand: repeat-one would stop the next preview being prepared.
                it.pauseAtEndOfMediaItems = true
                it.addListener(this); exo = it
            }
    }

    /** The same address and cache key the main player uses, so a full play starts from what the preview fetched. */
    private fun media(s: Song): MediaItem {
        val path = file(s); val kbps = Link.pick(context)
        val item = MediaItem.Builder().setMediaId(s.ref)
        if (path != null) item.setUri(if ("://" in path) Uri.parse(path) else Uri.fromFile(java.io.File(path)))
        else if (s.url.startsWith("js:") || s.url.startsWith("yt:")) item.setUri(Uri.parse(s.url)).setCustomCacheKey(s.ref)
        else item.setUri(Uri.parse(s.url).buildUpon().appendQueryParameter("quality", "$kbps").build()).setCustomCacheKey("${s.ref}@$kbps")
        val start = if (hook) previewStart(s.duration) else 0
        if (start > 0 && s.ref !in whole) item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start * 1000L).build())
        return item.build()
    }

    /**
     * Puts [now] on and gets [next] ready. A new song always starts; the same one carries on only if [mayPlay] and the listener
     * had not paused it. Returns what was heard of the song that was left.
     */
    fun show(now: Song, next: Song?, mayPlay: Boolean, local: (Song) -> String?): Watch? {
        letGo?.cancel(); file = local; upNext = next
        val moved = song?.ref != now.ref
        val left = if (moved) leave() else null
        if (moved) { song = now; paused = false; resumeAt = 0; progress = 0f; seconds = 0f; failed = false }
        val cold = exo == null; val p = open()
        val at = (0 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == now.ref }
        if (at == null) p.setMediaItem(media(now), if (moved) 0 else resumeAt)
        else {
            if (moved) p.seekTo(at, 0)
            if (at > 0) p.removeMediaItems(0, at)
        }
        if (p.mediaItemCount < 2 || p.getMediaItemAt(1).mediaId != next?.ref) {
            if (p.mediaItemCount > 1) p.removeMediaItems(1, p.mediaItemCount)
            if (next != null) p.addMediaItem(media(next))
        }
        if (moved || cold || p.playbackState == Player.STATE_IDLE) p.prepare()
        if (moved || (mayPlay && !paused)) p.play()
        return left
    }

    /** Hands over what was heard and starts the count again. */
    fun leave(): Watch? {
        count(false); val s = song ?: return null
        val length = (exo?.duration?.takeIf { it > 0 } ?: ((s.duration - if (hook) previewStart(s.duration) else 0) * 1000L)) / 1000f
        return Watch(s, heardMs / 1000f, length).also { heardMs = 0 }
    }
    private fun count(on: Boolean) { val now = SystemClock.elapsedRealtime(); if (since > 0) heardMs += now - since; since = if (on) now else 0 }

    fun toggle() { if (playing) pause() else resume() }
    /** The listener's own pause, which coming back does not undo. */
    fun pause() { paused = true; exo?.pause() }
    fun resume() { paused = false; val p = exo ?: return; if (failed) { failed = false; p.prepare() }; p.play() }

    fun seek(to: Float) { val p = exo ?: return; val d = p.duration; if (d > 0) { p.seekTo((to.coerceIn(0f, 1f) * d).toLong().coerceAtMost(d - 500)); tick() } }
    fun tick() { val p = exo ?: return; val d = p.duration; if (d > 0) { seconds = d / 1000f; progress = (p.currentPosition.toFloat() / d).coerceIn(0f, 1f) } }

    /** Luvs is out of sight: quiet now, and given back if they stay away. */
    fun rest(scope: CoroutineScope) {
        count(false); exo?.pause(); letGo?.cancel()
        letGo = scope.launch { delay(5_000); release() }
    }
    private fun release() { val p = exo ?: return; resumeAt = p.currentPosition; p.removeListener(this); p.release(); exo = null; playing = false; buffering = false }

    private fun again() { val p = exo ?: return; p.seekTo(p.currentMediaItemIndex, 0); p.play() }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        playing = playWhenReady
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) again()
    }
    override fun onIsPlayingChanged(isPlaying: Boolean) = count(isPlaying)
    override fun onPlaybackStateChanged(playbackState: Int) {
        buffering = playbackState == Player.STATE_BUFFERING
        if (playbackState == Player.STATE_ENDED && exo?.playWhenReady == true) again()
    }
    override fun onPlayerError(error: PlaybackException) {
        val s = song ?: return; val p = exo ?: return
        // A wrong catalog length makes the cut impossible: play that one from the top.
        if (error.cause is androidx.media3.exoplayer.source.ClippingMediaSource.IllegalClippingException && whole.add(p.currentMediaItem?.mediaId ?: s.ref)) {
            p.setMediaItem(media(s)); upNext?.let { p.addMediaItem(media(it)) }; p.prepare(); return
        }
        failed = true; playing = false; p.pause()
    }

    companion object {
        private var held: LuvsPlayer? = null
        /** One for the whole app, so there is never a second preview. */
        fun of(context: Context): LuvsPlayer = held ?: LuvsPlayer(context.applicationContext).also { held = it }
    }
}
