package com.peterish8.luvlyrics.play

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommands
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.R
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Owns the sound. It outlives the screen, and the lock screen and earphones talk to it directly.
 *
 * Who may control it: this app (everything); the system's own controllers, such as the notification, Bluetooth and Android Auto
 * (transport buttons, never what is queued); anyone else is refused.
 */
class PlayService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        Thread({ runCatching { CacheKeeper.evict(applicationContext, cache(this)) } }, "cache-ttl").start()
        val meter = DefaultBandwidthMeter.getSingletonInstance(this).also { it.addEventListener(Handler(Looper.getMainLooper()), Link) }
        val web = DefaultHttpDataSource.Factory().setConnectTimeoutMs(10_000).setReadTimeoutMs(15_000).setTransferListener(meter).setUserAgent("LuvLyrics")
        // What was heard is read back from the phone; downloads and the phone's own files are read directly.
        val cached = CacheDataSource.Factory().setCache(cache(this)).setUpstreamDataSourceFactory(web).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val source: DataSource.Factory = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, cached), Versions(this))
        val small = getSystemService(ActivityManager::class.java).isLowRamDevice
        // One to two and a half minutes ahead carry through a tunnel. More than that is paid for by whoever skips: every byte counts on both ends.
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(60_000, 150_000, 700, 2_000)
            .setTargetBufferBytes(if (small) 8 shl 20 else 24 shl 20).setBackBuffer(20_000, true).build()
        val player = ExoPlayer.Builder(this).setLoadControl(load).setBandwidthMeter(meter)
            .setMediaSourceFactory(DefaultMediaSourceFactory(source).setLoadErrorHandlingPolicy(Patient))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_NETWORK).build()
        player.preloadConfiguration = ExoPlayer.PreloadConfiguration(10_000_000)
        player.addListener(object : Player.Listener {
            private var ready = false
            override fun onPlaybackStateChanged(state: Int) {
                // Waiting after the sound had started, with nobody seeking, means the link could not keep up.
                if (state == Player.STATE_BUFFERING && ready && player.playWhenReady) Link.stalled()
                ready = state == Player.STATE_READY
            }
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) { if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) ready = false }
        })
        // An equalizer attaches to the sound by its session number, so it is told when there is one.
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) { effects(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION); audioSession = audioSessionId; effects(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION) }
        })
        audioSession = player.audioSessionId; effects(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
        spot = { player.currentPosition }
        reload = { player.currentMediaItem?.let { item ->
            val at = player.currentPosition; player.stop()
            // What was kept of this song is thrown away, so it is fetched afresh.
            item.localConfiguration?.customCacheKey?.let { ref -> chosen.remove(ref); listOf(320, 160, 128, 64).forEach { runCatching { cache(this).removeResource(key(ref, it)) } } }
            player.seekTo(at); player.prepare()
        } }
        // Android 12 and later may refuse a start from the background. A tap on the widget, the notification or earphones is allowed; anything
        // else would be sound that Android cuts off without a word, so it pauses instead and every button says so.
        setListener(object : Listener { override fun onForegroundServiceStartNotAllowedException() = player.pause() })
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply { setSmallIcon(R.drawable.ic_note) })
        session = MediaSession.Builder(this, player).setCallback(Access(packageName))
            .setSessionActivity(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setAction(MainActivity.OPEN_PLAYER), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session
    override fun onTaskRemoved(rootIntent: Intent?) { if (session?.player?.isPlaying != true) stopSelf() }
    override fun onDestroy() { effects(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION); audioSession = 0; reload = null; spot = null; DefaultBandwidthMeter.getSingletonInstance(this).removeEventListener(Link); session?.run { player.release(); release() }; session = null; super.onDestroy() }

    private fun effects(action: String) { if (audioSession > 0) sendBroadcast(Intent(action).putExtra(AudioEffect.EXTRA_AUDIO_SESSION, audioSession).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName).putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)) }

    /** A dropped connection is waited out rather than given up on: a tunnel is not the end of the song. An answer that says no is one. */
    private object Patient : DefaultLoadErrorHandlingPolicy(8) {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            (info.exception as? HttpDataSource.InvalidResponseCodeException)?.let { if (it.responseCode in 400..499 && it.responseCode != 408 && it.responseCode != 429) return C.TIME_UNSET }
            val base = super.getRetryDelayMsFor(info); return if (base == C.TIME_UNSET) base else minOf(1_000L * info.errorCount, 5_000L)
        }
    }

    /**
     * Turns our stream address into the version to fetch: decided the first time a song is opened, then the same for every seek
     * and retry of it. A version that is already whole on the phone wins, because it cannot stall.
     */
    private class Versions(private val context: Context) : ResolvingDataSource.Resolver {
        private val playback = PlaybackResolver(context)
        override fun resolveDataSpec(spec: androidx.media3.datasource.DataSpec): androidx.media3.datasource.DataSpec {
            val address = spec.uri.toString()
            if (MusicResolver.keyOf(address) != null) return playback.resolveDataSpec(spec)
            if (!address.startsWith("${BuildConfig.API_URL}/api/stream/")) return spec
            val ref = spec.key ?: address
            val kbps = chosen.getOrPut(ref) { whole(context, ref) ?: Link.pick(context) }
            return spec.buildUpon().setUri(spec.uri.buildUpon().appendQueryParameter("quality", "$kbps").build()).setKey(key(ref, kbps)).build()
        }
    }

    private class Access(private val pkg: String) : MediaSession.Callback {
        private val transport = Player.Commands.Builder().addAll(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP, Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_METADATA, Player.COMMAND_GET_AUDIO_ATTRIBUTES).build()

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult = when {
            ours(controller) -> super.onConnect(session, controller)
            controller.isTrusted -> MediaSession.ConnectionResult.accept(SessionCommands.EMPTY, transport)
            else -> MediaSession.ConnectionResult.reject()
        }
        override fun onAddMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(if (ours(controller)) items else mutableListOf())
        override fun onSetMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo, items: MutableList<MediaItem>, index: Int, positionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            Futures.immediateFuture(if (ours(controller)) MediaSession.MediaItemsWithStartPosition(items, index, positionMs) else MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET))
        private fun ours(c: MediaSession.ControllerInfo) = c.uid == Process.myUid() && c.packageName == pkg
    }

    companion object {
        private val chosen = ConcurrentHashMap<String, Int>()
        private var held: SimpleCache? = null
        /** The sound's session number, 0 while there is none. */
        var audioSession = 0; private set
        /** Loads the current song again from where it is. Null while nothing owns the sound. */
        var reload: (() -> Unit)? = null; private set
        /** Where the sound itself is, in milliseconds. What a controller says is a guess that goes wrong with every change of speed. */
        var spot: (() -> Long)? = null; private set
        private fun key(ref: String, kbps: Int) = "$ref@$kbps"

        /** The version a song is playing in, once it has started loading. */
        fun version(ref: String): Int? = chosen[ref]
        /** Forgets the versions of songs that are not playing, so a new choice applies from the next one. */
        fun rechoose(playing: String?) { chosen.keys.removeAll { it != playing } }

        @Synchronized fun cache(context: Context): SimpleCache = held ?: SimpleCache(File(context.applicationContext.cacheDir, "songs"),
            LeastRecentlyUsedCacheEvictor(context.getSharedPreferences("play", MODE_PRIVATE).getInt("cacheMb", 300).toLong() shl 20), StandaloneDatabaseProvider(context.applicationContext)).also { held = it }
        /** The version of a streamed song that is on the phone from its first to its last second, so it plays without a connection. */
        fun whole(context: Context, ref: String): Int? = listOf(320, 160, 128, 64).firstOrNull { kbps ->
            val length = cache(context).getContentMetadata(key(ref, kbps)).get(ContentMetadata.KEY_CONTENT_LENGTH, -1L)
            length > 0 && cache(context).isCached(key(ref, kbps), 0, length)
        }
        /** Empties the streaming cache. Downloads are elsewhere and stay. */
        fun clearCache(context: Context) { val c = cache(context); c.keys.toList().forEach { c.removeResource(it) } }
        fun cacheBytes(context: Context): Long = cache(context).cacheSpace
    }
}
