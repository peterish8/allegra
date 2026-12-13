package com.lyricflow.app.services

import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import com.lyricflow.app.playback.ResumingDataSource
import com.lyricflow.app.playback.StreamCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.lyricflow.app.island.IslandPlayback
import com.lyricflow.app.modules.PlayerBridge
import com.lyricflow.app.playback.QueueEngine
import com.lyricflow.app.playback.ResumeOnline
import java.io.File

private const val TAG = "LyrFlow"
private const val MAX_RETRIES = 4
private const val WATCHDOG_MS = 4_000L
private const val STALL_TICKS = 4 // ~16s without progress while buffering
// Reloading in place can't fix a dead link; after this many stall reloads the
// player stops and tells JS, which fetches the song again.
private const val MAX_STALL_RELOADS = 2
private val RETRY_TOKEN = Any()

/**
 * Media3 session-backed playback service.
 *
 * Extending MediaSessionService (rather than a bare Service with a hand-rolled
 * notification) is what gives the app the real system media experience: artwork
 * and transport controls on the lock screen and in the shade, Bluetooth headset
 * buttons, Android Auto, and Wear — all driven by the session rather than by us.
 * Media3 owns the notification and the foreground promotion; we must not call
 * startForeground() ourselves or the two will fight.
 */
// The song cache (CacheDataSource) is one of Media3's unstable APIs.
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var queueEngine: QueueEngine
    private val retryHandler = Handler(Looper.getMainLooper())
    private var retries = 0

    // Stall watchdog: a connection that stops delivering bytes without erroring
    // leaves the player buffering forever. If it wants to play, is buffering and
    // the position hasn't moved for STALL_TICKS checks, reload from where it is.
    //
    // It only has anything to check while the player wants to play and is
    // buffering, so it is armed by those state changes and disarms itself the
    // moment they no longer hold. An idle or paused service posts nothing.
    private var lastPosition = -1L
    private var stalledTicks = 0
    private var stallReloads = 0
    private var watchdogArmed = false
    private val watchdog = object : Runnable {
        override fun run() {
            watchdogArmed = false
            val p = exoPlayer
            val position = p.currentPosition
            val waiting = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING
            if (waiting && position == lastPosition) {
                stalledTicks++
                if (stalledTicks >= STALL_TICKS) {
                    stalledTicks = 0
                    if (stallReloads < MAX_STALL_RELOADS) {
                        stallReloads++
                        Log.w(TAG, "stream stalled at ${position}ms; reloading ($stallReloads)")
                        p.seekTo(position)
                    } else {
                        // Re-seeking every 16s kept the read timeout from ever
                        // firing, so a dead stream buffered forever while the
                        // app said "playing". Stop and hand it to JS.
                        Log.w(TAG, "stream stalled at ${position}ms; giving up")
                        stallReloads = 0
                        p.playWhenReady = false
                        PlayerBridge.emitError("stall")
                    }
                }
            } else {
                stalledTicks = 0
                if (p.isPlaying) stallReloads = 0
            }
            lastPosition = position
            // Keep watching only while there is something to watch.
            if (p.playWhenReady && p.playbackState == Player.STATE_BUFFERING) armWatchdog()
        }
    }

    private fun armWatchdog() {
        if (watchdogArmed) return
        watchdogArmed = true
        retryHandler.postDelayed(watchdog, WATCHDOG_MS)
    }

    /**
     * A dropped connection mid-stream used to leave the player in an error
     * state with playWhenReady still true: the app showed "playing" while the
     * position sat on one second. Network errors now re-prepare in place
     * (1s, 2s, 4s, 8s); if the stream is truly gone the player pauses, so the
     * transport tells the truth and a tap on play tries again.
     */
    private val recovery = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            // Restores and paused queues also prepare. A failure there must never start music.
            if (!exoPlayer.playWhenReady) return
            // The CDN refused the link (streamed links are signed and expire):
            // retrying the same URL can never work, JS has to fetch a new one.
            val refused = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
            if (refused) {
                Log.w(TAG, "playback error ${error.errorCodeName}; link refused")
                exoPlayer.playWhenReady = false
                PlayerBridge.emitError("expired")
                return
            }
            val network = error.errorCode in 2000..2999 || error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT
            if (network && retries < MAX_RETRIES) {
                val delayMs = 1000L shl retries
                retries++
                Log.w(TAG, "playback error ${error.errorCodeName}; retry $retries in ${delayMs}ms")
                retryHandler.postAtTime({
                    if (exoPlayer.playWhenReady && exoPlayer.playerError === error) exoPlayer.prepare()
                }, RETRY_TOKEN, android.os.SystemClock.uptimeMillis() + delayMs)
            } else {
                Log.w(TAG, "playback error ${error.errorCodeName}; giving up")
                exoPlayer.playWhenReady = false
                // A lost connection: play on by itself when it comes back (ResumeOnline), after the pause above.
                if (network) armResumeOnline()
                PlayerBridge.emitError(if (network) "network" else "error")
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) retries = 0
            if (playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady) {
                lastPosition = exoPlayer.currentPosition
                armWatchdog()
            }
        }

        // Healthy playback ends a stall episode (the old always-on watchdog reset
        // this on its next tick).
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                stallReloads = 0
                stalledTicks = 0
                com.lyricflow.app.PerfMarks.playing()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Play pressed (by the listener, a headset, JS's own recovery): the connection's resume is not needed.
            if (playWhenReady) disarmResumeOnline()
            else {
                retryHandler.removeCallbacksAndMessages(RETRY_TOKEN)
                retries = 0
            }
            if (playWhenReady && exoPlayer.playbackState == Player.STATE_BUFFERING) {
                lastPosition = exoPlayer.currentPosition
                armWatchdog()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            retries = 0
            stallReloads = 0
            stalledTicks = 0
            disarmResumeOnline()
            retryHandler.removeCallbacksAndMessages(RETRY_TOKEN)
            // Downloaded songs need only the CPU lock; the Wi-Fi lock that
            // WAKE_MODE_NETWORK adds is for streams that would freeze without it.
            exoPlayer.setWakeMode(wakeModeFor(mediaItem))
        }
    }

    // ── Resume when the connection comes back (ResumeOnline) ──────────────────────────────────────────────
    private var resumeArmedAt: Long? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    /** The connection was really gone during this episode (see [ResumeOnline.shouldResume]). */
    private var resumeSawLoss = false

    private fun armResumeOnline() {
        resumeArmedAt = android.os.SystemClock.elapsedRealtime()
        if (networkCallback != null) return
        val connectivity = getSystemService(ConnectivityManager::class.java) ?: return
        // Gave up with no network at all: the loss already happened. Otherwise (still online) wait for one.
        resumeSawLoss = connectivity.activeNetwork == null
        val callback = object : ConnectivityManager.NetworkCallback() {
            // Android calls these on its own thread; the player lives on the main one.
            override fun onLost(network: Network) {
                retryHandler.post { if (networkCallback === this && resumeArmedAt != null) resumeSawLoss = true }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                // The network already up when the watch starts arrives here too; only a loss first lets it resume.
                val usable = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                retryHandler.post { if (networkCallback === this) resumeIfOnlineAgain(usable) }
            }
        }
        try {
            connectivity.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (e: Exception) {
            Log.w(TAG, "could not watch the connection: ${e.message}")
        }
    }

    private fun resumeIfOnlineAgain(usable: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        val armedAt = resumeArmedAt
        if (ResumeOnline.shouldResume(armedAt, now, exoPlayer.playWhenReady, exoPlayer.currentMediaItem != null, resumeSawLoss, usable)) {
            Log.w(TAG, "connection back; resuming where it stopped")
            disarmResumeOnline()
            retries = 0
            if (exoPlayer.playerError != null || exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
            exoPlayer.play()
        } else if (armedAt == null || ResumeOnline.expired(armedAt, now)) {
            disarmResumeOnline()
        }
    }

    private fun disarmResumeOnline() {
        resumeArmedAt = null
        resumeSawLoss = false
        val callback = networkCallback ?: return
        networkCallback = null
        try {
            getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
        } catch (_: Exception) {
            // Already gone.
        }
    }

    private fun wakeModeFor(mediaItem: MediaItem?): Int {
        val scheme = mediaItem?.localConfiguration?.uri?.scheme?.lowercase()
        return if (scheme == "http" || scheme == "https") C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "PlaybackService.onCreate() start")

        exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            // Pause when headphones are unplugged, as every native player does.
            .setHandleAudioBecomingNoisy(true)
            // Hold a CPU + Wi-Fi lock while playing. Without it the screen-off
            // device lets Wi-Fi doze, the stream stops filling, and playback
            // freezes a few minutes into backgrounding while still "playing".
            .setWakeMode(C.WAKE_MODE_NETWORK)
            // Buffer far ahead (up to 4 min — most of a song, ~10MB at 320kbps)
            // so a patchy connection in the background never drains it.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 240_000, 1_500, 3_000)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build()
            )
            // https streams go through the on-disk song cache (StreamCache), with a resume layer under it that reopens
            // a body that ends early at the byte it stopped at. file:// and content:// never reach this stack.
            // A broken cache file falls back to the network instead of stopping playback.
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    DefaultDataSource.Factory(
                        this,
                        CacheDataSource.Factory()
                            .setCache(StreamCache.get(this))
                            .setUpstreamDataSourceFactory(
                                ResumingDataSource.Factory(
                                    DefaultHttpDataSource.Factory()
                                        .setAllowCrossProtocolRedirects(true)
                                        .setConnectTimeoutMs(15_000)
                                        .setReadTimeoutMs(20_000)
                                )
                            )
                            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    )
                )
            )
            .build()
        // The queue is the engine's: it listens before anything else so a skip, a shuffle or the end of the
        // queue is settled the moment ExoPlayer reports it. Repeat starts on "all", as the screen has always had it.
        queueEngine = QueueEngine(exoPlayer, File(filesDir, "native-queue.json"))
        exoPlayer.repeatMode = Player.REPEAT_MODE_ALL
        exoPlayer.addListener(queueEngine)
        exoPlayer.addListener(recovery)

        val sessionActivity = packageManager
            .getLaunchIntentForPackage(packageName)
            ?.let { launchIntent ->
                PendingIntent.getActivity(
                    this,
                    0,
                    launchIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            }

        // The session drives the notification, so it gets the wrapper whose skip buttons go to the engine.
        // PlayerBridge keeps the raw ExoPlayer for status polling and seeks.
        val sessionPlayer = QueueForwardingPlayer(exoPlayer, queueEngine)
        val session = MediaSession.Builder(this, sessionPlayer)
            .apply { sessionActivity?.let { setSessionActivity(it) } }
            .build()
        mediaSession = session
        // The app starts this service with startService and never binds a
        // MediaController, so onGetSession is never asked for the session and
        // Media3 never tracked it: no media notification, no foreground
        // promotion, and Android stopped the "background" service about a
        // minute after the app left the screen — the music died while the UI
        // still said playing. Adding it here lets Media3 post the notification
        // and hold the foreground while music plays.
        addSession(session)

        PlayerBridge.setPlayer(exoPlayer, this, queueEngine)
        // The system-wide island (island/) drives the same player the notification does.
        IslandPlayback.attach(sessionPlayer)
        Log.d(TAG, "PlaybackService.onCreate() done — media session ready")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away closes it, music included: pause, keep the queue and where it was for next time,
        // then end the service. (It used to stop only when already paused, so music kept playing after a close.)
        // The queue and where it was come back next time the app asks for them.
        if (::queueEngine.isInitialized) queueEngine.saveNow()
        mediaSession?.player?.pause()
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        Log.d(TAG, "PlaybackService.onDestroy()")
        retryHandler.removeCallbacksAndMessages(null)
        disarmResumeOnline()
        exoPlayer.removeListener(recovery)
        exoPlayer.removeListener(queueEngine)
        queueEngine.release()
        // Tell JS the player is gone, so the transport shows play and the next
        // tap reloads the song where it stopped instead of doing nothing.
        PlayerBridge.emitReleased()
        PlayerBridge.clearPlayer()
        mediaSession?.let { IslandPlayback.detach(it.player) }
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
